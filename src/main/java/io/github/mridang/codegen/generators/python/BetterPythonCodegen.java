package io.github.mridang.codegen.generators.python;


import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.BarrelFileEmitter;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ImportPlanner;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import com.google.common.base.Splitter;
import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.io.File;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Python 3.10+ API client that uses urllib3 for
 * HTTP transport and Pydantic v2 for model serialization.
 * All identifiers follow snake_case conventions enforced by
 * the Ruff formatter. Variable names, operation IDs, and
 * filenames all use {@code SNAKE_CASE} naming.
 */
@SuppressWarnings("unused")
public class BetterPythonCodegen extends AbstractBetterCodegen implements BarrelFileEmitter {

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterPythonCodegen.class);


    /** An identifier inside a Python type annotation (dotted names kept whole). */
    private static final String OPTION_REPOSITORY_URL = "repositoryUrl";
    private static final String OPTION_HOMEPAGE_URL = "homepageUrl";
    private static final String OPTION_AUTHORS = "authors";
    private static final String OPTION_DOCUMENTATION_URL = "documentationUrl";
    private static final String OPTION_ISSUE_TRACKER_URL = "issueTrackerUrl";


    /**
     * Whether a type name can name a generated model module and class. A composite type such as
     * {@code anyOf<range_query_specs,long>} is not a class name, so it can never be imported; an
     * import of it is a syntax error in the options module.
     *
     * @param name the type name; null when the parameter has none
     * @return true when the name is a plain Python identifier
     */
    static boolean isImportableTypeName(@Nullable final String name) {
        return name != null && PLAIN_TYPE_NAME.matcher(name).matches();
    }

    private static final Pattern PLAIN_TYPE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** The library imports the api template writes itself, so a signature type adds no second one. */
    private static final Set<String> API_HEADER_IMPORTS = Set.of(
            "from typing import Any", "from typing import Dict", "from typing import List",
            "from typing import Optional", "from pydantic import AwareDatetime",
            "from pydantic import StrictBool", "from pydantic import StrictFloat",
            "from pydantic import StrictInt", "from pydantic import StrictStr");


    protected String packageName = "openapi_client";
    protected String packageVersion = "1.0.0";

    /** The typed response-header classes written so far (D168), exported by the options barrel. */
    private final Set<String> responseHeadersClasses = new TreeSet<>();

    /**
     * Initializes the Python codegen with type mappings,
     * language primitives, and reserved words. Clears
     * inherited defaults and configures the template
     * directory for Python-specific Mustache templates.
     */
    public BetterPythonCodegen() {
        outputFolder = "generated-code/python";
        embeddedTemplateDir = templateDir = "templates/python";

        modelTemplateFiles.put("models/model.mustache", ".py");
        apiTemplateFiles.put("api/api.mustache", ".py");

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated package (default: 1.0.0).").defaultValue("1.0.0"));
        cliOptions.add(CliOption.newString(OPTION_REPOSITORY_URL,
                "Source repository URL, written to the manifest and README."));
        cliOptions.add(CliOption.newString(OPTION_HOMEPAGE_URL,
                "Project homepage URL, written to the manifest and README."));
        cliOptions.add(CliOption.newString(OPTION_AUTHORS,
                "Comma-separated author names, written to the manifest."));
        cliOptions.add(CliOption.newString(OPTION_DOCUMENTATION_URL,
                "Documentation URL, written to the manifest and README (optional)."));
        cliOptions.add(CliOption.newString(OPTION_ISSUE_TRACKER_URL,
                "Issue tracker URL, written to the manifest and README (optional)."));
    }

    /** The Python model descriptor. */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return PythonModelDescriptor.DESCRIPTOR;
    }

    /** The generated per-scheme authenticators that read an environment variable, for the unit test. */
    private final List<Map<String, Object>> perSchemeAuthEntries = new ArrayList<>();

    /** Python ships the OpenTelemetry call hook adapter, built on the optional {@code opentelemetry-api} package. */
    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    /** The names the generated operations add to their own signature, which a path or body parameter must not reuse (F1055). */
    @Override
    protected Set<String> getInjectedArgumentNames() {
        return Set.of(
                "self", "options", "server", "request_content_type", "timeout", "headers", "max_retries",
                "raw_query");
    }

    /** A parameter named like an injected argument gets this suffix, snake-cased like the rest. */
    @Override
    protected String getInjectedArgumentSuffix() {
        return "_param";
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "python-plus";
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Python client with pydantic models.";
    }

    /** {@inheritDoc} */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.PYTHON;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "spec";
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getOperationIdCasing() {
        return NamingConvention.SNAKE_CASE;
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "python:3-slim@sha256:c845af9399020c7e562969a13689e929074a10fd057acd1b1fad06a2fb068e97";
    }

    /**
     * {@inheritDoc}
     *
     * <p>The import-pruning pass is what lets the model, API and errors
     * modules ship without a {@code # ruff: noqa: F401, F811} pragma. Those
     * modules emit a fixed import block — every strict scalar, every typing
     * container, every referenced model — because a Mustache template cannot
     * know which of them a given schema actually uses, and the footer
     * {@code imports} block re-imports names the header already brought in.
     * Rather than guess the set in Java (and risk a NameError when the guess
     * is short), the block is emitted wide and ruff deletes exactly the names
     * nothing in the rendered file references. Ruff resolves deferred
     * annotations, so a name used only inside a {@code from __future__ import
     * annotations} annotation is kept.
     *
     * <p>{@code --exit-zero} so a finding ruff cannot fix does not abort
     * generation before {@code ruff format} runs; the linting spec is the gate
     * that fails on anything left over.
     */
    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            "PIP_CACHE_DIR=/cache/pip pip install --quiet \"ruff>=0.15,<0.16\"",
            "ruff check --select F401,F811 --fix --exit-zero --quiet .",
            /* A model module header is assembled from several sources, so it is sorted and merged. */
            "ruff check --select I --fix --exit-zero --quiet --extend-exclude __init__.py */models/",
            "ruff format ."
        };
    }

    /**
     * Derives the per-operation {@code hasMultipleConsumes} signal that the api
     * template uses to decide whether to emit the optional request-content-type
     * selector.
     *
     * <p>An operation may declare more than one request {@code Content-Type}
     * (e.g. {@code setPetAvatar} declares {@code image/jpeg}, {@code image/png}
     * and {@code application/json}). The generated method historically pinned the
     * request header to {@code effectiveConsumes} — the first declared type — so
     * the remaining declared types were unreachable. When more than one type is
     * declared, the template exposes an OPTIONAL {@code request_content_type}
     * keyword argument that overrides the header; when it is omitted the method
     * keeps sending the first declared type unchanged, so existing call sites
     * compile and behave exactly as before.
     *
     * <p>Mustache cannot test "{@code consumes} has more than one element", so we
     * derive that boolean here, mirroring the language-scoped pattern used by the
     * Go generator. This is a plain vendor-extension flag (not an {@code x-*}
     * extension and not a shared cross-language decorator), scoped to the Python
     * generator only.
     *
     * @param objs the operations map for the current api file
     * @param allModels every model referenced by the operations
     * @return the (possibly mutated) operations map, after delegating to the
     *     superclass post-processing
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> operations =
                (Map<String, Object>) objs.get("operations");
        final Set<String> scalarImports = new TreeSet<>();
        if (operations != null) {
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    if (op.vendorExtensions == null) {
                        op.vendorExtensions = new HashMap<>();
                    }
                    addSchemeLiterals(op);
                    final boolean hasMultipleConsumes = offersRequestContentTypeSelector(op);
                    op.vendorExtensions.put(
                            "hasMultipleConsumes", hasMultipleConsumes);
                    markBinaryUpload(op);
                    markMultipartFileParts(op);
                }
            }
        }
        final OperationsMap processed =
                super.postProcessOperationsWithModels(objs, allModels);
        /* After the shared pass: it is the one that fills the operation decorators. */
        if (operations != null) {
            final List<CodegenOperation> marked = (List<CodegenOperation>) operations.get("operation");
            if (marked != null) {
                for (final CodegenOperation op : marked) {
                    markBinaryStream(op);
                    writeResponseHeadersFile(op);
                }
                /* The types the signatures print, after every pass that rewrites them. */
                final List<String> signatureTypes = new ArrayList<>();
                marked.forEach(op -> signatureTypes.addAll(signatureTypes(op)));
                planImportsOf(signatureTypes).libraryLines().stream()
                        .filter(line -> !API_HEADER_IMPORTS.contains(line))
                        .forEach(scalarImports::add);
            }
        }
        if (hasBinaryStream(operations)) {
            scalarImports.add("from " + packageName + ".byte_stream import ByteStream");
        }
        addPagedImports(operations, scalarImports);
        if (hasBinaryUpload(operations)) {
            scalarImports.add("from " + packageName + ".body_source import BodySource");
        }
        if (hasStream(operations, "streamsSse")) {
            scalarImports.add("from " + packageName + ".sse_stream import SseStream");
        }
        if (hasStream(operations, "streamsJsonLines")) {
            scalarImports.add("from " + packageName + ".json_lines_stream import JsonLinesStream");
        }
        if (hasStream(operations, "streamsSse") || hasStream(operations, "streamsJsonLines")) {
            scalarImports.add("from " + packageName + ".stream_options import StreamOptions");
            addStreamItemImports(operations, scalarImports);
        }
        // Added after super, whose cleanupBadImports pass drops an import of a lowercase name such as
        // date. Deduped against the imports the model machinery already added.
        final List<Map<String, String>> imports =
                (List<Map<String, String>>) processed.get("imports");
        if (imports != null) {
            for (final String scalarImport : scalarImports) {
                final boolean alreadyPresent = imports.stream()
                        .anyMatch(m -> scalarImport.equals(m.get("import")));
                if (!alreadyPresent) {
                    final Map<String, String> entry = new HashMap<>();
                    entry.put("import", scalarImport);
                    imports.add(entry);
                }
            }
        }
        return processed;
    }

    /**
     * A raw binary request body is a {@code BodySource}: the operation takes it, in every
     * signature, instead of {@code bytes}. It runs before the shared pass, which copies the body
     * type into the signature arguments. Multipart and every other body kind keep the type the
     * spec maps.
     */
    static void markBinaryUpload(final CodegenOperation op) {
        final CodegenParameter body = op.bodyParam;
        if (body == null
                || !body.isBinary
                || op.isMultipart
                || (op.formParams != null && !op.formParams.isEmpty())) {
            return;
        }
        body.dataType = "BodySource";
        body.baseType = "BodySource";
        body.datatypeWithEnum = "BodySource";
        if (op.allParams != null) {
            for (final CodegenParameter p : op.allParams) {
                if (p.isBodyParam) {
                    p.dataType = "BodySource";
                    p.baseType = "BodySource";
                    p.datatypeWithEnum = "BodySource";
                }
            }
        }
        op.vendorExtensions.put("uploadsBodySource", true);
    }

    /**
     * A multipart file part is a {@code BodySource}, the type a raw binary body takes: a source is
     * read as the body is sent, so a large file is never held whole in memory, and bytes are wrapped
     * with {@code BodySource.of}. The annotation becomes {@code BodySource}, or
     * {@code List[BodySource]} for an array.
     */
    static void markMultipartFileParts(final CodegenOperation op) {
        if (!op.isMultipart || op.formParams == null) {
            return;
        }
        for (final CodegenParameter p : op.formParams) {
            if ((p.isBinary || p.isFile || (p.items != null && (p.items.isBinary || p.items.isFile)))
                    && p.dataType != null
                    && !p.dataType.contains("BodySource")) {
                p.dataType = p.dataType.replaceAll("\\bbytes\\b", "BodySource");
                p.datatypeWithEnum = p.dataType;
            }
        }
    }

    /**
     * What the {@code <op>_pages} methods of an api file need: the {@code Paginator}, the item
     * model (the operation's own imports cover the page model, not the model of its items) and
     * {@code dataclasses.replace}, which gives each cursor page its own cursor and drops the raw
     * query from a page that follows a next URL.
     */
    @SuppressWarnings("unchecked")
    private void addPagedImports(
            @Nullable final Map<String, Object> operations, final Set<String> imports) {
        if (operations == null || !(operations.get("operation") instanceof List)) {
            return;
        }
        for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
            final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
            if (!(decorators instanceof Map)
                    || !Boolean.TRUE.equals(((Map<String, Object>) decorators).get("hasPagesMethod"))) {
                continue;
            }
            imports.add("from " + packageName + ".paginator import Paginator");
            final Object pagination = ((Map<String, Object>) decorators).get("pagination");
            if (!(pagination instanceof Map)) {
                continue;
            }
            final Map<String, Object> p = (Map<String, Object>) pagination;
            imports.add("from dataclasses import replace as _replace_options");
            final Object model = p.get("itemModel");
            if (model != null) {
                imports.add("from " + modelPackage + "." + modelFileOfClass(model.toString())
                        + " import " + model);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean hasBinaryUpload(@Nullable final Map<String, Object> operations) {
        if (operations == null || !(operations.get("operation") instanceof List)) {
            return false;
        }
        for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
            if (op.vendorExtensions != null
                    && Boolean.TRUE.equals(op.vendorExtensions.get("uploadsBodySource"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A binary success response is returned as a {@code ByteStream} by the one operation method
     * (D119), so the return type becomes {@code ByteStream} and the decorator {@code streamsBinary}
     * tells {@code api.mustache} to call {@code _invoke_api_for_stream}.
     */
    @SuppressWarnings("unchecked")
    static void markBinaryStream(final CodegenOperation op) {
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        final Object kind = d.get("streamKind");
        final boolean binary = "binary".equals(kind);
        final boolean sse = "sse".equals(kind) && Boolean.TRUE.equals(d.get("streamOnly"));
        final boolean jsonLines = "jsonlines".equals(kind) && Boolean.TRUE.equals(d.get("streamOnly"));
        d.put("streamsBinary", binary);
        d.put("streamsSse", sse);
        d.put("streamsJsonLines", jsonLines);
        if (binary) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        }
        if (sse || jsonLines) {
            final boolean text = sse && Boolean.TRUE.equals(d.get("streamEventIsText"));
            final Object declared = d.get("streamItemType");
            final String item = text || declared == null ? "str" : declared.toString();
            final boolean typed = !"str".equals(item) && !"StrictStr".equals(item);
            d.put("streamTyped", typed);
            d.put("streamItemPython", typed ? item : "str");
            d.put("streamMethodPython", op.operationId + "_stream");
            op.returnType = (sse ? "SseStream[" : "JsonLinesStream[") + (typed ? item : "str") + "]";
            op.returnBaseType = sse ? "SseStream" : "JsonLinesStream";
        }
    }

    @SuppressWarnings("unchecked")
    private void addStreamItemImports(
            @Nullable final Map<String, Object> operations, final Set<String> imports) {
        if (operations == null || !(operations.get("operation") instanceof List)) {
            return;
        }
        final List<String> items = new ArrayList<>();
        for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
            final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
            if (decorators instanceof Map
                    && Boolean.TRUE.equals(((Map<String, Object>) decorators).get("streamTyped"))) {
                items.add((String) ((Map<String, Object>) decorators).get("streamItemPython"));
            }
        }
        imports.addAll(planImportsOf(items).lines());
    }

    @SuppressWarnings("unchecked")
    private static boolean hasBinaryStream(@Nullable final Map<String, Object> operations) {
        return hasStream(operations, "streamsBinary");
    }

    @SuppressWarnings("unchecked")
    private static boolean hasStream(
            @Nullable final Map<String, Object> operations, final String flag) {
        if (operations == null || !(operations.get("operation") instanceof List)) {
            return false;
        }
        for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
            final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
            if (decorators instanceof Map
                    && Boolean.TRUE.equals(((Map<String, Object>) decorators).get(flag))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Hands the README and SKILLS the first operation that returns a {@code ByteStream}, as
     * {@code binaryStreamOperation} (with {@code binaryStreamGroup}, its operations map,
     * {@code hasBinaryStreamOperation} and {@code binaryStreamExample}, the imports, typed
     * parameters and call arguments of a function that calls it), so the Streaming example calls a
     * real operation of the spec under generation. Nothing is rendered when the spec has none.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final String[] flags = {"streamsBinary", "streamsSse", "streamsJsonLines", "hasPagesMethod"};
        final String[] names = {"binaryStream", "sseStream", "jsonLinesStream", "paged"};
        for (int kind = 0; kind < flags.length; kind++) {
            CodegenOperation found = null;
            Object group = null;
            final Object apiInfo = objs.get("apiInfo");
            if (apiInfo instanceof Map) {
                final Object apis = ((Map<String, Object>) apiInfo).get("apis");
                if (apis instanceof List) {
                    for (final Object api : (List<Object>) apis) {
                        final Object operations = ((Map<String, Object>) api).get("operations");
                        if (!(operations instanceof Map)) {
                            continue;
                        }
                        final Object list = ((Map<String, Object>) operations).get("operation");
                        if (!(list instanceof List)) {
                            continue;
                        }
                        for (final Object candidate : (List<Object>) list) {
                            final CodegenOperation op = (CodegenOperation) candidate;
                            final Object decorators =
                                    op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
                            if (found == null
                                    && decorators instanceof Map
                                    && Boolean.TRUE.equals(
                                            ((Map<String, Object>) decorators).get(flags[kind]))) {
                                found = op;
                                group = operations;
                            }
                        }
                    }
                }
            }
            final String name = names[kind];
            final String cap = Character.toUpperCase(name.charAt(0)) + name.substring(1);
            objs.put("has" + cap + "Operation", found != null);
            if (found != null) {
                objs.put(name + "Operation", found);
                objs.put(name + "Group", group);
                objs.put(name + "Example", binaryStreamExample(found));
            }
        }
        return super.postProcessSupportingFileData(objs);
    }

    /**
     * The pieces of the Streaming example for {@code op}: the import lines its parameter types
     * need ({@code imports}), the typed parameters of the function ({@code parameters}) and the
     * arguments of the call ({@code arguments}). Only what the caller must pass is included: the
     * path parameters, a required body and a required Options object.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> binaryStreamExample(final CodegenOperation op) {
        final Object decorators = op.vendorExtensions.get("op");
        final Object args =
                decorators instanceof Map
                        ? ((Map<String, Object>) decorators).get("signatureArgsNoServer")
                        : null;
        final TreeSet<String> imports = new TreeSet<>();
        final List<String> types = new ArrayList<>();
        final List<String> parameters = new ArrayList<>();
        final List<String> arguments = new ArrayList<>();
        final List<Map<String, Object>> signature =
                args instanceof List ? (List<Map<String, Object>>) args : List.of();
        for (final Map<String, Object> arg : signature) {
            if (Boolean.TRUE.equals(arg.get("nullable"))) {
                continue;
            }
            final String dataType = (String) arg.get("dataType");
            final String name = (String) arg.get("paramName");
            parameters.add(name + ": " + dataType);
            arguments.add(name);
            if (Boolean.TRUE.equals(arg.get("isOptions"))) {
                imports.add("from " + packageName + ".api.options import " + dataType);
                continue;
            }
            types.add(dataType);
        }
        imports.addAll(planImportsOf(types).lines());
        final Map<String, Object> example = new HashMap<>();
        example.put("imports", new ArrayList<>(imports));
        example.put("parameters", String.join(", ", parameters));
        example.put("arguments", String.join(", ", arguments));
        example.put("hasParameters", !parameters.isEmpty());
        return example;
    }

    /**
     * Adds {@code schemeLiteral} (the scheme id ready for a double-quoted literal) to every entry
     * of the operation's ordered security schemes (F857), so the generated call can name them.
     */
    @SuppressWarnings("unchecked")
    private static void addSchemeLiterals(final CodegenOperation op) {
        final Object decorator = op.vendorExtensions.get("op");
        if (!(decorator instanceof Map)) {
            return;
        }
        final Object order = ((Map<String, Object>) decorator).get("securitySchemeOrder");
        if (!(order instanceof List)) {
            return;
        }
        for (final Object entry : (List<Object>) order) {
            final Map<String, Object> scheme = (Map<String, Object>) entry;
            scheme.put(
                    "schemeLiteral",
                    pythonStringBody(Objects.requireNonNull((String) scheme.get("schemeId"))));
        }
        final Object alternatives = ((Map<String, Object>) decorator).get("securityAlternatives");
        if (alternatives instanceof List) {
            for (final Object alternative : (List<Object>) alternatives) {
                final Object schemes = ((Map<String, Object>) alternative).get("schemes");
                if (!(schemes instanceof List)) {
                    continue;
                }
                for (final Object entry : (List<Object>) schemes) {
                    final Map<String, Object> scheme = (Map<String, Object>) entry;
                    scheme.put(
                            "schemeLiteral",
                            pythonStringBody(
                                    Objects.requireNonNull((String) scheme.get("schemeId"))));
                }
            }
        }
    }

    /**
     * Every operation gets an Options object, so even one with no parameters and no security
     * has the slot for the per-call timeout, headers and retry budget (F827).
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    /**
     * Takes the environment-variable prefix the shared pass computed, so the client's own
     * variables and those of the per-scheme authenticators share one prefix (F862).
     */
    @Override
    public void processOpenAPI(OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        final Object shared = additionalProperties.get("envVarPrefix");
        if (shared != null && !shared.toString().isBlank()) {
            additionalProperties.put("envPrefix", shared.toString());
        }
        additionalProperties.put("clientSchemes", pythonClientSchemes(sharedClientSchemes()));
    }

    /** The shared per-scheme data of the client (F857), as the shared pass recorded it. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> sharedClientSchemes() {
        final Object schemes = additionalProperties.get("clientSchemes");
        return schemes == null ? List.of() : (List<Map<String, Object>>) schemes;
    }

    /**
     * Names the client's per-scheme credentials the Python way (F857): the keyword argument is
     * the scheme id in snake case, and gets a trailing underscore when it is a Python keyword
     * or would shadow one of the client's own arguments, and two ids that read the same in snake
     * case stay apart. {@code schemeLiteral} is the id ready for a double-quoted literal.
     *
     * @param shared the shared entries ({@code schemeId}, {@code paramName}, {@code className})
     * @return the same entries with the Python {@code paramName} and a {@code schemeLiteral}
     */
    List<Map<String, Object>> pythonClientSchemes(final List<Map<String, Object>> shared) {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Set<String> taken = new HashSet<>();
        for (final Map<String, Object> scheme : shared) {
            final Map<String, Object> entry = new LinkedHashMap<>(scheme);
            final String schemeId = Objects.requireNonNull((String) scheme.get("schemeId"));
            String paramName = schemeParamName(schemeId);
            while (!taken.add(paramName)) {
                paramName = paramName + "_";
            }
            entry.put("paramName", paramName);
            entry.put("schemeLiteral", pythonStringBody(schemeId));
            out.add(entry);
        }
        return out;
    }

    /** The builtins a signature annotation names, which a method of the same name would hide in the class. */
    private static final Set<String> ANNOTATION_BUILTINS = Set.of("object", "str", "int", "float", "bool", "bytes");

    @Override
    protected boolean isReservedOperationName(final String cased) {
        return super.isReservedOperationName(cased) || ANNOTATION_BUILTINS.contains(cased);
    }

    /** The client arguments a scheme credential must not shadow. */
    private static final Set<String> CLIENT_ARGUMENT_NAMES =
            Set.of("self", "authenticator", "transport_options", "pool_manager", "call_hook");

    /**
     * The keyword argument that carries the credential of a security scheme.
     *
     * @param schemeId the scheme id in the spec
     * @return the id as a Python identifier in snake case, with a trailing underscore when it is
     *     reserved or taken
     */
    String schemeParamName(final String schemeId) {
        String snake = NamingConvention.SNAKE_CASE.apply(schemeId).replaceAll("[^A-Za-z0-9_]", "_");
        if (snake.isEmpty() || Character.isDigit(snake.charAt(0))) {
            snake = "scheme_" + snake;
        }
        return isReservedWord(snake) || CLIENT_ARGUMENT_NAMES.contains(snake) ? snake + "_" : snake;
    }

    /**
     * Resolves user-supplied options and registers all
     * supporting files for the Python package structure.
     * Sets up the package layout including models, API
     * classes, exceptions, auth, and configuration modules.
     */
    @Override
    protected List<SupportingFileSpec> getSupportingFileSpecs() {
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        final String packagePath = pkg.replace('.', File.separatorChar);
        final String apiPath = Path.of(packagePath, "api").toString();
        final String modelPath = Path.of(packagePath, "models").toString();
        final String errorsPath = Path.of(packagePath, "errors").toString();
        final String authPath = Path.of(packagePath, "auth").toString();
        final List<SupportingFileSpec> specs = new ArrayList<>(List.of(
            new SupportingFileSpec("readme.mustache", "", "README.md"),
            new SupportingFileSpec("skills.mustache", "", "SKILLS.md"),
            new SupportingFileSpec("models/__init__.mustache", modelPath, "__init__.py"),
            new SupportingFileSpec("api/__init__.mustache", apiPath, "__init__.py"),
            new SupportingFileSpec("__init__.mustache", packagePath, "__init__.py"),
            new SupportingFileSpec("py_typed.mustache", packagePath, "py.typed"),
            new SupportingFileSpec("api_client.mustache", packagePath, "api_client.py"),
            new SupportingFileSpec("default_api_client.mustache", packagePath, "default_api_client.py"),
            new SupportingFileSpec("api_response.mustache", packagePath, "api_http_response.py"),
            new SupportingFileSpec("api_result.mustache", packagePath, "api_result.py"),
            new SupportingFileSpec("api_stream_response.mustache", packagePath, "api_stream_response.py"),
            new SupportingFileSpec("body_source.mustache", packagePath, "body_source.py"),
            new SupportingFileSpec(
                    "cancellation_token.mustache", packagePath, "cancellation_token.py"),
            new SupportingFileSpec("paginator.mustache", packagePath, "paginator.py"),
            new SupportingFileSpec("page.mustache", packagePath, "page.py"),
            new SupportingFileSpec("link_header.mustache", packagePath, "link_header.py"),
            new SupportingFileSpec("byte_stream.mustache", packagePath, "byte_stream.py"),
            new SupportingFileSpec("event_stream.mustache", packagePath, "event_stream.py"),
            new SupportingFileSpec("server_sent_event.mustache", packagePath, "server_sent_event.py"),
            new SupportingFileSpec("stream_options.mustache", packagePath, "stream_options.py"),
            new SupportingFileSpec("json_lines_stream.mustache", packagePath, "json_lines_stream.py"),
            new SupportingFileSpec("sse_stream.mustache", packagePath, "sse_stream.py"),
            new SupportingFileSpec("base_api.mustache", apiPath, "base_api.py"),
            new SupportingFileSpec("configuration.mustache", packagePath, "configuration.py"),
            new SupportingFileSpec("errors.mustache", errorsPath, "__init__.py"),
            new SupportingFileSpec("errors/client_exception.mustache", errorsPath, "client_exception.py"),
            new SupportingFileSpec("errors/server_exception.mustache", errorsPath, "server_exception.py"),
            new SupportingFileSpec("errors/bad_request_exception.mustache", errorsPath, "bad_request_exception.py"),
            new SupportingFileSpec("errors/unauthorized_exception.mustache", errorsPath, "unauthorized_exception.py"),
            new SupportingFileSpec("errors/forbidden_exception.mustache", errorsPath, "forbidden_exception.py"),
            new SupportingFileSpec("errors/not_found_exception.mustache", errorsPath, "not_found_exception.py"),
            new SupportingFileSpec("errors/conflict_exception.mustache", errorsPath, "conflict_exception.py"),
            new SupportingFileSpec("errors/payment_required_exception.mustache", errorsPath, "payment_required_exception.py"),
            new SupportingFileSpec("errors/method_not_allowed_exception.mustache", errorsPath, "method_not_allowed_exception.py"),
            new SupportingFileSpec("errors/request_timeout_exception.mustache", errorsPath, "request_timeout_exception.py"),
            new SupportingFileSpec("errors/gone_exception.mustache", errorsPath, "gone_exception.py"),
            new SupportingFileSpec("errors/payload_too_large_exception.mustache", errorsPath, "payload_too_large_exception.py"),
            new SupportingFileSpec("errors/unsupported_media_type_exception.mustache", errorsPath, "unsupported_media_type_exception.py"),
            new SupportingFileSpec("errors/locked_exception.mustache", errorsPath, "locked_exception.py"),
            new SupportingFileSpec("errors/not_implemented_exception.mustache", errorsPath, "not_implemented_exception.py"),
            new SupportingFileSpec("errors/bad_gateway_exception.mustache", errorsPath, "bad_gateway_exception.py"),
            new SupportingFileSpec("errors/service_unavailable_exception.mustache", errorsPath, "service_unavailable_exception.py"),
            new SupportingFileSpec("errors/gateway_timeout_exception.mustache", errorsPath, "gateway_timeout_exception.py"),
            new SupportingFileSpec("errors/unprocessable_entity_exception.mustache", errorsPath, "unprocessable_entity_exception.py"),
            new SupportingFileSpec("errors/too_many_requests_exception.mustache", errorsPath, "too_many_requests_exception.py"),
            new SupportingFileSpec("errors/internal_server_error_exception.mustache", errorsPath, "internal_server_error_exception.py"),
            new SupportingFileSpec("errors/network_exception.mustache", errorsPath, "network_exception.py"),
            new SupportingFileSpec("errors/network_timeout_exception.mustache", errorsPath, "network_timeout_exception.py"),
            new SupportingFileSpec("errors/stream_exception.mustache", errorsPath, "stream_exception.py"),
            new SupportingFileSpec("errors/response_too_large_exception.mustache", errorsPath, "response_too_large_exception.py"),
            new SupportingFileSpec("errors/pagination_exception.mustache", errorsPath, "pagination_exception.py"),
            new SupportingFileSpec("errors/serialization_exception.mustache", errorsPath, "serialization_exception.py"),
            new SupportingFileSpec("errors/oauth2_server_exception.mustache", errorsPath, "oauth2_server_exception.py"),
            new SupportingFileSpec("errors/oauth2_token_exception.mustache", errorsPath, "oauth2_token_exception.py"),
            new SupportingFileSpec("clock.mustache", packagePath, "clock.py"),
            new SupportingFileSpec("_duration.mustache", packagePath, "_duration.py"),
            new SupportingFileSpec("_types.mustache", packagePath, "_types.py"),
            new SupportingFileSpec("_constraint_validator.mustache", packagePath, "_constraint_validator.py"),
            new SupportingFileSpec("object_serializer.mustache", packagePath, "object_serializer.py"),
            new SupportingFileSpec("value_serializer.mustache", packagePath, "value_serializer.py"),
            new SupportingFileSpec("header_selector.mustache", packagePath, "header_selector.py"),
            new SupportingFileSpec("trace_context_util.mustache", packagePath, "trace_context_util.py"),
            new SupportingFileSpec("call_hook.mustache", packagePath, "call_hook.py"),
            new SupportingFileSpec("opentelemetry_call_hook.mustache", packagePath, "opentelemetry_call_hook.py"),
            new SupportingFileSpec("transport_options.mustache", packagePath, "transport_options.py"),
            new SupportingFileSpec("server_configuration.mustache", packagePath, "server_configuration.py"),
            new SupportingFileSpec("servers.mustache", packagePath, "servers.py"),
            new SupportingFileSpec("auth/__init__.mustache", authPath, "__init__.py"),
            new SupportingFileSpec("authenticator.mustache", authPath, "authenticator.py"),
            new SupportingFileSpec("auth/base_authenticator.mustache", authPath, "base_authenticator.py"),
            new SupportingFileSpec("pyproject_toml.mustache", "", "pyproject.toml"),
            new SupportingFileSpec("makefile.mustache", "", "Makefile"),
            new SupportingFileSpec("editorconfig.mustache", "", ".editorconfig"),
            new SupportingFileSpec("gitignore.mustache", "", ".gitignore")
        ));
        if (generateExamples) {
            specs.add(new SupportingFileSpec("examples/quickstart.mustache", "examples", "quickstart.py"));
        }
        return specs;
    }

    @Override
    public void processOpts() {
        super.processOpts();

        packageName = getPropertyOrDefault("packageName", packageName);
        packageVersion =
                versionFromOptionOrSpec(
                        CodegenConstants.PACKAGE_VERSION, packageVersion, AbstractBetterCodegen::isPep440);
        /* The product token is the published PyPI distribution name (the
         * pyproject name), not the import package, so the UA names what users
         * install. */
        final String distributionName = getPropertyOrDefault("projectName", packageName);
        additionalProperties.put(
                "userAgentDefault", distributionName + "/" + packageVersion + " (python)");

        /* The environment-variable prefix of the credentials the client reads
         * once at construction ({PREFIX}_TOKEN, {PREFIX}_BASE_URL). The shared
         * prefix (the envVarPrefix option, else the API title) replaces this fallback in
         * processOpenAPI, so the client and every per-scheme authenticator agree. */
        additionalProperties.put(
                "envPrefix", NamingConvention.SNAKE_CASE.apply(distributionName).toUpperCase(Locale.ROOT));
        additionalProperties.put("perSchemeAuthEntries", perSchemeAuthEntries);

        /* Package metadata options: the manifest and the README show only the
         * ones that were given. */
        final List<Map<String, String>> authorsList = new ArrayList<>();
        final Object authorsOption = additionalProperties.get(OPTION_AUTHORS);
        if (authorsOption != null) {
            for (final String author : Splitter.on(',').split(String.valueOf(authorsOption))) {
                if (!author.trim().isEmpty()) {
                    authorsList.add(Map.of("name", author.trim().replace("\\", "\\\\").replace("\"", "\\\"")));
                }
            }
        }
        additionalProperties.put("authorsList", authorsList);
        additionalProperties.put("hasAuthors", !authorsList.isEmpty());
        boolean hasProjectUrls = false;
        for (final String urlOption : new String[] {
            OPTION_REPOSITORY_URL, OPTION_HOMEPAGE_URL, OPTION_DOCUMENTATION_URL, OPTION_ISSUE_TRACKER_URL}) {
            final Object value = additionalProperties.get(urlOption);
            if (value != null && !String.valueOf(value).trim().isEmpty()) {
                hasProjectUrls = true;
            } else {
                additionalProperties.remove(urlOption);
            }
        }
        additionalProperties.put("hasProjectUrls", hasProjectUrls);

        modelPackage = packageName + ".models";
        apiPackage = packageName + ".api";

        final String packagePath = packageName.replace('.', File.separatorChar);

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        supportingFiles.add(
                new SupportingFile("client.mustache", packagePath, clientClassFile + ".py"));

        // Spec-independent unit tests: they reference only runtime plumbing
        // (serializer, transport, header-selector, configuration, client), never
        // spec-derived models or APIs, so they compile against any generated SDK.
        // Emitted for the full golden suite and for real clients that opt in via
        // generateUnitTests.
        if (emitUnitTests()) {
            // The dev-dependency manifest: one line per dependency an emitted test
            // imports. Every client keep-lists its own package manifest, so this
            // generator-owned file is the only thing keeping the two in step.
            supportingFiles.add(
                    new SupportingFile(
                            "dev_dependencies.mustache",
                            ".openapi-generator",
                            "DEV-DEPENDENCIES"));
            supportingFiles.add(new SupportingFile("test/conftest.py", "", "conftest.py"));
            supportingFiles.add(
                    new SupportingFile("test/tests_init.py", "test", "__init__.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_default_api_client_unit.mustache",
                            "test",
                            "test_default_api_client_unit.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_event_stream.mustache", "test", "test_event_stream.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_transport_options.mustache",
                            "test",
                            "test_transport_options.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_header_selector.mustache",
                            "test",
                            "test_header_selector.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_value_serializer.mustache",
                            "test",
                            "test_value_serializer.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_trace_context_util.mustache",
                            "test",
                            "test_trace_context_util.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_call_hook.mustache",
                            "test",
                            "test_call_hook.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_opentelemetry_call_hook.mustache",
                            "test",
                            "test_opentelemetry_call_hook.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_configuration.mustache",
                            "test",
                            "test_configuration.py"));
            // ServerConfiguration/ServerVariable/ApiResult are spec-independent
            // runtime plumbing (server_configuration.py, api_result.py), so their
            // tests compile against any generated SDK and ship alongside the other
            // unit tests.
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_server_configuration.mustache",
                            "test",
                            "test_server_configuration.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_server_variable.mustache",
                            "test",
                            "test_server_variable.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_api_result.mustache",
                            "test",
                            "test_api_result.py"));
        }

        // Petstore-coupled tests: they import spec-derived models/APIs
        // (Category, OrderStatusEnum, EdgeCases, PetApi, …) that exist only in
        // the petstore golden, so they are emitted only for the generator's own
        // golden validation, never shipped into real clients.
        if (generateTests) {
            final String testApiPath = Path.of("test", "api").toString();
            supportingFiles.add(
                    new SupportingFile("test/api_init.py", testApiPath, "__init__.py"));
            // Chasm/squid container transport integration test — needs the
            // generator's fixture harness (openapi.yaml, certs, squid.conf)
            // written by writeTestFixtures(), so it is golden-only.
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_default_api_client.mustache",
                            "test",
                            "test_default_api_client.py"));
            // Exercises every generated authenticator (ApiKey/Bearer/OAuth2…)
            // whose set varies by the spec's security schemes — golden-only.
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_client.mustache",
                            "test",
                            "test_client.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/test_pet_api.mustache",
                            testApiPath,
                            "test_pet_api.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/test_store_api.mustache",
                            testApiPath,
                            "test_store_api.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_object_serializer.mustache",
                            "test",
                            "test_object_serializer.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_base_api.mustache",
                            "test",
                            "test_base_api.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_metadata.mustache",
                            "test",
                            "test_metadata.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_composed_schema.mustache",
                            "test",
                            "test_composed_schema.py"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/test_api_error.mustache",
                            "test",
                            "test_api_error.py"));
        }
    }

    /**
     * Returns the output directory for API source files by
     * combining the output folder and the API package
     * converted to a directory path.
     */
    @Override
    public String apiFileFolder() {
        return Path.of(outputFolder, apiPackage.replace('.', '/')).toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "";
    }

    /**
     * Overrides the base class to skip the PascalCase camelize
     * that DefaultCodegen applies, since Python API class names
     * need snake_case-friendly tags. Cannot be standardized
     * because other languages want PascalCase tag names.
     */
    @Override
    public String sanitizeTag(String tag) {
        return sanitizeName(tag);
    }

    /** {@inheritDoc} */
    @Override
    protected char getQuoteChar() {
        return '\'';
    }

    /** {@inheritDoc} */
    @Override
    protected boolean shouldEscapeQuotationMark() {
        return false;
    }

    /**
     * Keeps spec prose verbatim. Python has no block comments, so the base
     * class's comment-close rule does not apply, and every docstring the
     * templates emit is double-quoted while escapeText already turns each
     * double quote into an escaped one, so no prose sequence can close a
     * docstring early. A triple single quote is therefore harmless and must
     * not be rewritten.
     *
     * @param input the escaped prose
     * @return the prose unchanged
     */
    @Override
    public String escapeUnsafeCharacters(String input) {
        return input;
    }

    /** The comment marker (see {@link #docComment}); docstrings use none, see {@code pyDocstring}. */
    @Override
    protected String docCommentPrefix() {
        return "# ";
    }

    /** A one-line python context sits in a docstring or a comment, so a triple quote is escaped here too. */
    @Override
    protected String singleLineText(String text) {
        return super.singleLineText(text).replace("\"\"\"", "\\\"\\\"\\\"");
    }

    /** Escapes a triple quote, which would end a docstring early, in one line of prose. */
    @Override
    protected String escapeDocCommentLine(String line) {
        return line.replace("\"\"\"", "\\\"\\\"\\\"");
    }

    /**
     * Registers the {@code rstText} Mustache lambda, which escapes reStructuredText
     * inline markup in spec prose so that Sphinx, run with warnings as errors by
     * {@code make docs}, reads a tag description or link text as plain words.
     *
     * @return the base lambdas plus {@code rstText}
     */
    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "pyDocstring",
                        (fragment, writer) ->
                                writer.write(
                                        docComment(fragment.execute(), "")
                                                .replace("*", "\\\\*")))
                .put(
                        "pyStar",
                        (fragment, writer) ->
                                writer.write(fragment.execute().replace("*", "\\\\*")))
                .put("rstText", (fragment, writer) -> writer.write(toRstText(fragment.execute())))
                .put(
                        "hashComment",
                        (fragment, writer) ->
                                writer.write(
                                        docComment(fragment.execute(), "# ")
                                                .replace("\\\"\\\"\\\"", "\"\"\"")));
    }

    /**
     * Backslash-escapes the characters that reStructuredText reads as inline markup
     * (emphasis and strong stars, interpreted-text backquotes, substitution bars and
     * the trailing underscore of a reference), so spec text such as {@code /pets/**}
     * renders as written.
     *
     * @param text the raw spec prose
     * @return the prose with every markup character escaped
     */
    static String toRstText(String text) {
        return text.replaceAll("([\\\\*`|_])", "\\\\$1");
    }

    /**
     * Keeps the spec pattern as written. The upstream default wraps it in
     * Perl-style slash delimiters, which Python's re treats as literal
     * characters, so no value could ever match.
     *
     * @param pattern the spec pattern
     * @return the pattern unchanged
     */
    @Override
    public String toRegularExpression(String pattern) {
        return pattern;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean sanitizesExampleValues() {
        return true;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Replaces each model's import list with what its printed types need. The library lines go in the
     * header ({@code typeImports}); the lines of the other models stay below the class, because two models
     * that refer to each other would otherwise be an import cycle. A date default is evaluated in the class
     * body, so its module is a header line too.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(final Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        final List<String> dateDefault = modelDescriptor().imports(ModelDescriptor.ImportRole.DATE_DEFAULT);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (!(model.vendorExtensions.get("decided") instanceof DecidedModel)) {
                    continue;
                }
                final ImportPlanner.Plan plan =
                        planModelImports((DecidedModel) model.vendorExtensions.get("decided"));
                final Set<String> header = new TreeSet<>(plan.libraryLines());
                dateDefault.stream().filter(model.imports::contains).forEach(header::add);
                // A typed default names its module, which no printed type of the model does.
                for (final CodegenProperty property : model.vars) {
                    for (final String module : List.of("datetime", "ipaddress")) {
                        if (property.defaultValue != null && property.defaultValue.startsWith(module + ".")) {
                            header.add("import " + module);
                        }
                    }
                }
                model.vendorExtensions.put("typeImports", new ArrayList<>(header));
                model.imports.clear();
                model.imports.addAll(plan.modelLines());
            }
        }
        return result;
    }

    @Override
    protected String runtimePackage() {
        return packageName;
    }

    /**
     * A classic allOf child imports its base at the top of the module, because
     * the class statement needs it; the generic bottom-of-file import list
     * must not repeat it.
     */
    @Override
    protected Set<String> importedOutsideTheFileBody(final CodegenModel model) {
        final Object view = model.vendorExtensions.get("decided");
        if (view instanceof DecidedModel && ((DecidedModel) view).composesBase()) {
            return Set.of(((DecidedModel) view).parent());
        }
        return Set.of();
    }

    /** {@inheritDoc} */
    @Override
    protected boolean emitsBaseAuthenticator() {
        return false;
    }

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return Path.of(packageName.replace('.', File.separatorChar), "auth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".py";
    }

    /** {@inheritDoc} */
    @Override
    protected void registerAuthSupportingFiles() {
        super.registerAuthSupportingFiles();
        // Standalone authenticator tests, emitted only when the spec's security
        // schemes produce the corresponding authenticator. Registered here, not
        // in processOpts: the scheme flags are only set once the spec is parsed.
        if (Boolean.TRUE.equals(additionalProperties.get("hasSecuritySchemeEnvVars"))) {
            supportingFiles.add(
                    new SupportingFile("auth/_credentials.mustache", getAuthDir(), "_credentials.py"));
            if (generateTests) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/test_credentials.mustache", "test", "test_credentials.py"));
                supportingFiles.add(
                        new SupportingFile(
                                "test/test_scheme_authenticators.mustache",
                                "test",
                                "test_scheme_authenticators.py"));
            }
        }
        if (generateTests) {
            if (hasBearerAuth) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/test_bearer_authenticator.mustache",
                                "test",
                                "test_bearer_authenticator.py"));
            }
            if (hasApiKeyAuth) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/test_api_key_authenticator.mustache",
                                "test",
                                "test_api_key_authenticator.py"));
            }
        }

        // Python needs an explicit __init__.py for the oauth sub-package.
        if (hasAnyOAuth2 || hasOpenIdConnect) {
            supportingFiles.add(
                    new SupportingFile(
                            "auth/oauth/__init__.mustache", getOAuthDir(), "__init__.py"));
        }
    }

    /** {@inheritDoc} */
    @Override
    protected List<OAuthTestFileSpec> getOAuthTestFileSpecs() {
        return List.of(
                new OAuthTestFileSpec("test/test_basic_authenticator.mustache", "test", "test_basic_authenticator.py", OAuthTestCondition.BASIC),
                new OAuthTestFileSpec("test/test_oauth2_token_manager.mustache", "test", "test_oauth2_token_manager.py", OAuthTestCondition.ANY_OAUTH2_OR_OIDC),
                new OAuthTestFileSpec("test/test_oauth2_auth_code_authenticator.mustache", "test", "test_oauth2_authorization_code_authenticator.py", OAuthTestCondition.AUTH_CODE),
                new OAuthTestFileSpec("test/test_oauth2_implicit_authenticator.mustache", "test", "test_oauth2_implicit_authenticator.py", OAuthTestCondition.IMPLICIT),
                new OAuthTestFileSpec("test/test_oauth2_client_credentials_authenticator.mustache", "test", "test_oauth2_client_credentials_authenticator.py", OAuthTestCondition.CLIENT_CREDENTIALS),
                new OAuthTestFileSpec("test/test_oauth2_password_authenticator.mustache", "test", "test_oauth2_password_authenticator.py", OAuthTestCondition.PASSWORD),
                new OAuthTestFileSpec("test/test_openid_connect_authenticator.mustache", "test", "test_openid_connect_authenticator.py", OAuthTestCondition.OIDC));
    }

    /** {@inheritDoc} */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("imports", buildPythonImports(spec));
        final List<Map<String, Object>> constructorParams = buildPythonConstructorParams(spec, ctx);
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", buildPythonSuperArgs(spec));
        final boolean bearer = "BearerAuthenticator".equals(spec.baseClass());
        ctx.put("isBearer", bearer);
        if (spec.isPrimary()) {
            recordSchemeAuthenticator(spec, constructorParams, bearer);
        }
        recordOAuth2MetadataUrl(spec, ctx);
        if (spec.isPrimary()) {
            recordDeviceAuthorizationScheme(spec, String.valueOf(ctx.get("className")));
        }
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /** The per-scheme authenticators of a device authorization flow, for the test template (D191). */
    private final List<Map<String, Object>> deviceAuthorizationSchemes = new ArrayList<>();

    /**
     * Lists a device authorization scheme under {@code deviceAuthorizationSchemes} with its module,
     * spec URLs and scopes (bodies of double-quoted strings), so the generated test checks that
     * the wrapper passes them (D191).
     */
    private void recordDeviceAuthorizationScheme(SchemeAuthSpec spec, String className) {
        if (!"OAuth2DeviceAuthorizationAuthenticator".equals(spec.baseClass())) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", className);
        entry.put("module", packageName + ".auth.oauth." + NamingConvention.SNAKE_CASE.apply(className));
        entry.put("deviceAuthorizationUrlLiteral",
                pythonStringBody(Objects.toString(spec.authorizationUrl(), "")));
        entry.put("tokenUrlLiteral", pythonStringBody(Objects.toString(spec.tokenUrl(), "")));
        entry.put("scopeLiteral", pythonStringBody(spec.scopes() == null
                ? "" : String.join(" ", spec.scopes().keySet())));
        deviceAuthorizationSchemes.add(entry);
        additionalProperties.put("deviceAuthorizationSchemes", deviceAuthorizationSchemes);
    }

    /** The per-scheme authenticators that declare an oauth2MetadataUrl, for the test template (D190). */
    private final List<Map<String, Object>> oauth2MetadataUrlSchemes = new ArrayList<>();

    /**
     * Adds the escaped {@code oauth2MetadataUrlLiteral} (the body of a double-quoted string) to a
     * scheme context that declares a metadata URL, for every flow's class (the template reads it
     * there), and lists only the primary authenticator of the scheme under
     * {@code oauth2MetadataUrlSchemes} for the generated test (D190).
     */
    private void recordOAuth2MetadataUrl(SchemeAuthSpec spec, Map<String, Object> ctx) {
        if (!Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))) {
            return;
        }
        final String literal = String.valueOf(ctx.get("oauth2MetadataUrl"))
                .replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
        ctx.put("oauth2MetadataUrlLiteral", literal);
        if (!spec.isPrimary()) {
            return;
        }
        final String className = String.valueOf(ctx.get("className"));
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", className);
        entry.put("module", packageName + (spec.isOAuth() ? ".auth.oauth." : ".auth.")
                + NamingConvention.SNAKE_CASE.apply(className));
        entry.put("oauth2MetadataUrlLiteral", literal);
        oauth2MetadataUrlSchemes.add(entry);
        additionalProperties.put("oauth2MetadataUrlSchemes", oauth2MetadataUrlSchemes);
    }

    /**
     * Remembers a generated per-scheme authenticator, with the environment variable of each
     * credential it reads, so that the generated unit test covers every one of them (F862).
     */
    private void recordSchemeAuthenticator(
            SchemeAuthSpec spec, List<Map<String, Object>> constructorParams, boolean bearer) {
        final String className = spec.schemeClass() + spec.oauthSuffix() + "Authenticator";
        final List<Map<String, Object>> envParams = new ArrayList<>();
        for (final Map<String, Object> param : constructorParams) {
            if (Boolean.TRUE.equals(param.get("hasEnv"))) {
                envParams.add(param);
            }
        }
        if (envParams.isEmpty()) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", className);
        entry.put("module", packageName + (spec.isOAuth() ? ".auth.oauth." : ".auth.")
                + NamingConvention.SNAKE_CASE.apply(className));
        entry.put("envParams", envParams);
        entry.put("firstEnvName", envParams.get(0).get("envName"));
        entry.put("isBearer", bearer);
        entry.put("isBasic", "BasicAuthenticator".equals(spec.baseClass()));
        entry.put("isApiKey", "ApiKeyAuthenticator".equals(spec.baseClass()));
        entry.put("flow", oauthFlow(spec.baseClass()));
        perSchemeAuthEntries.add(entry);
    }

    /** The OAuth flow a per-scheme authenticator wraps, or {@code none} for any other scheme. */
    private static String oauthFlow(String baseClass) {
        if ("OAuth2ClientCredentialsAuthenticator".equals(baseClass)) {
            return "client_credentials";
        }
        if ("OAuth2PasswordAuthenticator".equals(baseClass)) {
            return "password";
        }
        if ("OAuth2AuthorizationCodeAuthenticator".equals(baseClass)) {
            return "authorization_code";
        }
        if ("OAuth2ImplicitAuthenticator".equals(baseClass)) {
            return "implicit";
        }
        return "none";
    }

    /**
     * Maps base-class names whose snake_case derivation would be wrong (OAuth2* → o_auth2_*,
     * OpenIdConnect* → open_id_connect_*) to the actual module filenames used in the templates.
     */
    private static final Map<String, String> PYTHON_MODULE_LOOKUP = Map.of(
            "OAuth2TokenManager",                     "oauth2_token_manager",
            "OAuth2ClientCredentialsAuthenticator",   "oauth2_client_credentials_authenticator",
            "OAuth2PasswordAuthenticator",            "oauth2_password_authenticator",
            "OAuth2AuthorizationCodeAuthenticator",   "oauth2_authorization_code_authenticator",
            "OAuth2ImplicitAuthenticator",            "oauth2_implicit_authenticator",
            "OAuth2DeviceAuthorizationAuthenticator", "oauth2_device_authorization_authenticator",
            "OpenIdConnectAuthenticator",             "openid_connect_authenticator"
    );

    private static List<Map<String, String>> buildPythonImports(SchemeAuthSpec spec) {
        final String bc = spec.baseClass();
        final String stem = PYTHON_MODULE_LOOKUP.getOrDefault(bc, NamingConvention.SNAKE_CASE.apply(bc));
        final String moduleFile = "." + stem;
        final List<Map<String, String>> imports = new ArrayList<>();
        final Map<String, String> imp = new HashMap<>();
        imp.put("module", moduleFile);
        imp.put("classNames", bc);
        imports.add(imp);
        if ("ApiKeyAuthenticator".equals(bc)) {
            final Map<String, String> loc = new HashMap<>();
            loc.put("module", ".api_key_location");
            loc.put("classNames", "ApiKeyLocation");
            imports.add(loc);
        }
        return imports;
    }

    /**
     * The constructor parameters of a per-scheme authenticator. Every credential field takes its
     * environment variable (from the shared {@code envVars} of the scheme context) so the
     * parameter is optional and a missing one fails at construction (F862); {@code host} is the
     * one parameter that has none.
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> buildPythonConstructorParams(
            SchemeAuthSpec spec, Map<String, Object> schemeContext) {
        final List<Map<String, Object>> envVars =
                (List<Map<String, Object>>) schemeContext.getOrDefault("envVars", List.of());
        final List<Map<String, Object>> params = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, Object> param = new HashMap<>();
            final String snake = NamingConvention.SNAKE_CASE.apply(name);
            param.put("name", snake);
            param.put("type", "str");
            param.put("hasEnv", false);
            for (final Map<String, Object> envVar : envVars) {
                if (name.equals(envVar.get("field"))) {
                    param.put("hasEnv", true);
                    param.put("envName", envVar.get("envName"));
                    break;
                }
            }
            params.add(param);
        }
        return params;
    }

    /**
     * Escapes text for the inside of a double-quoted Python string literal, so
     * an apiKey scheme name holding a quote, a backslash or a control
     * character cannot break the generated authenticator wrapper.
     *
     * @param text the raw text
     * @return the text with backslashes, quotes and control characters escaped
     */
    static String pythonStringBody(final String text) {
        final StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == '"') {
                out.append("\\\"");
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c < 0x20) {
                out.append("\\x");
                if (c < 0x10) {
                    out.append('0');
                }
                out.append(Integer.toHexString(c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    @SuppressWarnings("StringConcatenationMissingWhitespace")
    private static List<String> buildPythonSuperArgs(SchemeAuthSpec spec) {
        final String scopes = formatPythonScopes(spec.scopes());
        if ("BasicAuthenticator".equals(spec.baseClass())
                || "DigestAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "username", "password");
        }
        if ("BearerAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "token");
        }
        if ("ApiKeyAuthenticator".equals(spec.baseClass())) {
            return List.of(
                    "host",
                    "\"" + pythonStringBody(Objects.toString(spec.keyParamName(), "")) + "\"",
                    "api_key",
                    "ApiKeyLocation." + spec.keyIn());
        }
        if ("OAuth2ClientCredentialsAuthenticator".equals(spec.baseClass())) {
            return List.of(
                    "host", "client_id", "client_secret", "\"" + spec.tokenUrl() + "\"", scopes);
        }
        if ("OAuth2PasswordAuthenticator".equals(spec.baseClass())) {
            final String refreshArg =
                    spec.refreshUrl() != null ? "\"" + spec.refreshUrl() + "\"" : "None";
            return List.of(
                    "host",
                    "client_id",
                    "client_secret",
                    "\"" + spec.tokenUrl() + "\"",
                    "username",
                    "password",
                    scopes,
                    refreshArg);
        }
        if ("OAuth2AuthorizationCodeAuthenticator".equals(spec.baseClass())) {
            final String refreshArg =
                    spec.refreshUrl() != null ? "\"" + spec.refreshUrl() + "\"" : "None";
            return List.of(
                    "host",
                    "client_id",
                    "client_secret",
                    "\"" + spec.authorizationUrl() + "\"",
                    "\"" + spec.tokenUrl() + "\"",
                    "redirect_uri",
                    scopes,
                    refreshArg);
        }
        if ("OAuth2ImplicitAuthenticator".equals(spec.baseClass())) {
            return List.of(
                    "host", "client_id", "\"" + spec.authorizationUrl() + "\"", scopes);
        }
        if ("OAuth2DeviceAuthorizationAuthenticator".equals(spec.baseClass())) {
            final String refreshArg =
                    spec.refreshUrl() != null ? "\"" + spec.refreshUrl() + "\"" : "None";
            return List.of(
                    "host",
                    "client_id",
                    "\"" + spec.authorizationUrl() + "\"",
                    "\"" + spec.tokenUrl() + "\"",
                    scopes,
                    refreshArg);
        }
        if ("OpenIdConnectAuthenticator".equals(spec.baseClass())) {
            return List.of(
                    "host",
                    "\"" + spec.openIdConnectUrl() + "\"",
                    "client_id",
                    "client_secret",
                    "redirect_uri",
                    "[]");
        }
        return List.of();
    }

    private static String formatPythonScopes(@Nullable Map<String, String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return "[]";
        }
        return "[\"" + String.join("\", \"", scopes.keySet()) + "\"]";
    }

    /** {@inheritDoc} */
    @Override
    protected List<FileContentFixup> getFileContentFixups() {
        return List.of(new FileContentFixup(
                ".py",
                Pattern.compile("\\{ ('.*?') }"),
                "{$1}"));
    }

    private static final Pattern PYTHON_FROM_IMPORT =
            Pattern.compile("^from (\\S+) import (\\S.*?)\\s*$");

    /** One {@code from} statement per module, in module order, after the plain {@code import} statements. */
    static List<String> mergeImports(final Collection<String> statements) {
        final SortedSet<String> plain = new TreeSet<>();
        final Map<String, SortedSet<String>> names = new TreeMap<>();
        for (final String statement : statements) {
            final Matcher from = PYTHON_FROM_IMPORT.matcher(statement);
            if (from.matches()) {
                names.computeIfAbsent(from.group(1), k -> new TreeSet<>())
                        .addAll(Splitter.on(", ").splitToList(from.group(2)));
            } else {
                plain.add(statement);
            }
        }
        final List<String> out = new ArrayList<>(plain);
        names.forEach((module, imported) ->
                out.add("from " + module + " import " + String.join(", ", imported)));
        return out;
    }

    /** {@inheritDoc} */
    @Override
    protected String generateOptionsFileContent(
            CodegenOperation op, List<CodegenParameter> optionsParams, String className) {
        final ImportPlanner.Plan plan = planImportsOf(
                optionsParams.stream().map(p -> p.dataType).collect(Collectors.toList()));
        /* The template prints the per-call settings, which are Optional and a Mapping (F827). */
        final List<String> imports = new ArrayList<>(plan.lines());
        imports.add("from dataclasses import dataclass");
        imports.add("from typing import Mapping, Optional");

        /* The shared pass that attaches the examples to the parameters runs after
         * the options files are written, so attach them here for the doc comments. */
        capturePluralExamplesForParameters(optionsParams);
        final List<Map<String, Object>> requiredParams = new ArrayList<>();
        final List<Map<String, Object>> optionalParams = new ArrayList<>();
        for (final CodegenParameter p : optionsParams) {
            final Map<String, Object> param = new HashMap<>();
            param.put("paramName", p.paramName);
            param.put("dataType", p.dataType);
            param.put("deprecated", p.isDeprecated);
            param.put("vendorExtensions", p.vendorExtensions);
            if (p.required) {
                requiredParams.add(param);
            } else {
                optionalParams.add(param);
            }
        }

        final Map<String, Object> context = new HashMap<>();
        context.put("className", className);
        context.put("operationId", op.operationId);
        context.put("imports", mergeImports(imports));
        context.put("requiredParams", requiredParams);
        context.put("optionalParams", optionalParams);
        return renderOptionsTemplate("api/options.mustache", context);
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_exception.mustache";
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(
                        outputFolder,
                        packageName.replace('.', '/'),
                        "errors",
                        NamingConvention.SNAKE_CASE.apply(className) + ".py")
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected void decorateErrorSchema(Map<String, Object> schema) {
        final String className = Objects.requireNonNull((String) schema.get("className"));
        final String parentClassName = Objects.requireNonNull((String) schema.get("parentClassName"));
        final boolean parentIsApi = "ApiException".equals(parentClassName);
        schema.put("classFileName", NamingConvention.SNAKE_CASE.apply(className));
        schema.put("parentIsApi", parentIsApi);
        schema.put(
                "parentImport",
                parentIsApi
                        ? packageName + ".errors"
                        : packageName + ".errors." + NamingConvention.SNAKE_CASE.apply(parentClassName));
        schema.put("modelFileName", toModelFilename(Objects.requireNonNull((String) schema.get("schemaName"))));
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        return Path.of(
                        outputFolder,
                        packageName.replace('.', '/'),
                        "api",
                        "options",
                        fileName + ".py")
                .toString();
    }

    /**
     * Writes the typed response-header class of an operation whose success response declares
     * headers (D168), next to its Options class, from {@code api/response_headers.mustache}.
     *
     * @param op the operation, after the shared pass filled its decorators
     */
    @SuppressWarnings("unchecked")
    private void writeResponseHeadersFile(CodegenOperation op) {
        final Object decorator = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        if (!(decorator instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorator;
        if (!Boolean.TRUE.equals(d.get("hasResponseHeaders"))) {
            return;
        }
        final String className = Objects.requireNonNull((String) d.get("responseHeadersClassName"));
        final Map<String, Object> context = new HashMap<>();
        context.put("className", className);
        context.put("operationId", op.operationId);
        context.put("responseHeaders", d.get("responseHeaders"));
        final Object rows = d.get("responseHeaders");
        context.put("hasDateTime", rows instanceof List && ((List<Map<String, Object>>) rows).stream()
                .anyMatch(row -> Boolean.TRUE.equals(row.get("isDateTime"))));
        final String content = renderOptionsTemplate("api/response_headers.mustache", context);
        final String filePath = getOptionsFilePath(op.operationId, className);
        writeFile(filePath, content);
        postProcessFile(Path.of(filePath).toFile(), "source");
        responseHeadersClasses.add(className);
    }

    /** {@inheritDoc} */
    @Override
    public void emitBarrelFiles(List<Map<String, String>> optionsFiles) {
        final List<Map<String, String>> exports = new ArrayList<>();
        final List<Map<String, String>> all = new ArrayList<>(optionsFiles);
        for (final Map<String, String> meta : all) {
            final String className =
                    Objects.requireNonNull(meta.get("optionsClassName"));
            final Map<String, String> export = new HashMap<>();
            export.put("className", className);
            export.put("moduleName", NamingConvention.SNAKE_CASE.apply(className));
            exports.add(export);
        }
        for (final String className : responseHeadersClasses) {
            final Map<String, String> export = new HashMap<>();
            export.put("className", className);
            export.put("moduleName", NamingConvention.SNAKE_CASE.apply(className));
            exports.add(export);
        }
        final Map<String, Object> context = new HashMap<>();
        context.put("exports", exports);
        final String content = renderOptionsTemplate("api/options_init.mustache", context);
        final String initPath =
                Path.of(
                                outputFolder,
                                packageName.replace('.', '/'),
                                "api",
                                "options",
                                "__init__.py")
                        .toString();
        writeFile(initPath, content);
    }
}

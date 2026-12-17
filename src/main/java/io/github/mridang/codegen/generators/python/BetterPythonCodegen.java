package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.files.FileCondition;


import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.PresenceSyntax;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.stream.Stream;
import io.github.mridang.codegen.generators.operation.ArgumentSyntax;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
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
import java.io.File;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.ArrayList;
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
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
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
                    if (DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource")) {
                        op.vendorExtensions.put("uploadsBodySource", true);
                    }
                    MultipartFileParts.replacePrintedWord(op, "bytes", "BodySource");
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
                    printStreamReturn(op, decidedOperation(op).stream());
                    spellCall(op);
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

    /** Gives an operation and its parameters the Python text of what was decided about them. */
    @SuppressWarnings("unchecked")
    static void spellCall(final CodegenOperation op) {
        final DecidedCall call = (DecidedCall) Objects.requireNonNull(op.vendorExtensions.get("decidedCall"));
        op.vendorExtensions.put("pythonAuthenticator", authenticatorExpression(call));
        op.vendorExtensions.put("pythonContentType", contentTypeExpression(op, call));
        op.vendorExtensions.put("pythonInvoker", invokerName(call));
        op.vendorExtensions.put("pythonStreamItems", call.callStreamsSse() ? "server-sent events" : "JSON Lines items");
        final Object pagination = call.callPagination();
        if (pagination instanceof Map) {
            spellPagination((Map<String, Object>) pagination);
        }
        Stream.of(op.allParams, op.queryParams, op.formParams)
                .flatMap(List::stream)
                .filter(parameter -> parameter.vendorExtensions.get("decided") instanceof DecidedParameter)
                .forEach(parameter -> spellParameter(
                        parameter, (DecidedParameter) parameter.vendorExtensions.get("decided")));
    }

    private static String authenticatorExpression(final DecidedCall call) {
        if (call.callAnonymous()) {
            return "NO_AUTH";
        }
        if (!call.callNamesSchemes()) {
            return "None";
        }
        if (call.callCombinesSchemes()) {
            return "self._requirement_authenticator(" + schemeMaps(call.callSecurityAlternatives())
                    .map(alternative -> schemeMaps(alternative.get("schemeIds"))
                            .map(scheme -> "\"" + scheme.get("schemeLiteral") + "\",")
                            .collect(Collectors.joining(" ", "(", ")")))
                    .collect(Collectors.joining(", ")) + ")";
        }
        return schemeMaps(call.callSchemeOrder())
                .map(scheme -> "\"" + scheme.get("schemeLiteral") + "\"")
                .collect(Collectors.joining(", ", "self._scheme_authenticator(", ")"));
    }

    @SuppressWarnings("unchecked")
    private static Stream<Map<String, Object>> schemeMaps(@Nullable final Object list) {
        return list instanceof List ? ((List<Map<String, Object>>) list).stream() : Stream.empty();
    }

    private static String contentTypeExpression(final CodegenOperation op, final DecidedCall call) {
        if (Boolean.TRUE.equals(call.callContentTypeChoice())) {
            return "content_type";
        }
        final Object decorators = op.vendorExtensions.get("op");
        final Object consumes = decorators instanceof Map ? ((Map<?, ?>) decorators).get("effectiveConsumes") : null;
        return "'" + Objects.toString(consumes, "") + "'";
    }

    private static String invokerName(final DecidedCall call) {
        if (call.callStreamsSse()) {
            return "sse";
        }
        if (call.callStreamsJsonLines()) {
            return "json_lines";
        }
        return call.callStreamsBinary() ? "stream" : "result";
    }

    static void spellPagination(final Map<String, Object> pagination) {
        String cursor = "None";
        if (Boolean.TRUE.equals(pagination.get("isToken")) || Boolean.TRUE.equals(pagination.get("isId"))) {
            cursor = String.valueOf(pagination.get("cursorType"));
        } else if (Boolean.TRUE.equals(pagination.get("isOffset")) || Boolean.TRUE.equals(pagination.get("isPage"))) {
            cursor = "int";
        }
        pagination.put("pythonCursorType", cursor);
        final Object hasMore = pagination.get("hasMorePropertyName");
        pagination.put("pythonHasMoreArgument", hasMore == null ? "None" : "lambda page: page." + hasMore);
    }

    static void spellParameter(final CodegenParameter parameter, final DecidedParameter decided) {
        parameter.vendorExtensions.put("pythonAllowReserved", pythonBoolean(decided.allowReserved()));
        parameter.vendorExtensions.put(
                "pythonFormAllowReserved", pythonBoolean(Boolean.TRUE.equals(decided.valueFormAllowReserved())));
        parameter.vendorExtensions.put("pythonCollectionFormat", quotedOrNone(decided.valueCollectionFormat()));
        String value = "options." + parameter.paramName;
        if (Boolean.TRUE.equals(decided.valueFormAllowReserved())) {
            value = "ValueSerializer.maybe_allow_reserved(" + value + ", True)";
        }
        if (Boolean.TRUE.equals(decided.valuePartEncoded())) {
            final String headers = schemeMaps(decided.valuePartHeaders())
                    .map(header -> "'" + header.get("name") + "': '" + header.get("value") + "'")
                    .collect(Collectors.joining(", "));
            value = "ValueSerializer.encoded_part(" + value + ", " + quotedOrNone(decided.valuePartContentType())
                    + ", { " + headers + " })";
        }
        parameter.vendorExtensions.put("pythonFormValue", value);
    }

    private static String pythonBoolean(final boolean value) {
        return value ? "True" : "False";
    }

    private static String quotedOrNone(@Nullable final Object value) {
        return value == null || value.toString().isEmpty() ? "None" : "'" + value + "'";
    }

    @Override
    protected PresenceSyntax parameterSyntax() {
        return new PresenceSyntax()
                .form("formGuard", "required", "if options is not None:")
                .form("formGuard", "optional", "if options is not None and options.%{name} is not None:");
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
            final DecidedPagination paged = pagedBy(op);
            if (paged == null) {
                continue;
            }
            imports.add("from " + packageName + ".paginator import Paginator");
            imports.add("from dataclasses import replace as _replace_options");
            final String model = paged.itemModel();
            if (model != null) {
                imports.add("from " + modelPackage + "." + modelFileOfClass(model) + " import " + model);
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

    @Override
    protected String streamTextType() {
        return "str";
    }

    @Override
    protected String streamItemType(DecidedStream stream) {
        final String item = super.streamItemType(stream);
        return "StrictStr".equals(item) ? "str" : item;
    }

    @Override
    protected String streamMethodName(DecidedStream stream) {
        return stream.events() ? stream.suffixedMethodName() : stream.methodName();
    }

    /** A streamed success response is returned as the stream type that carries it (D119). */
    @SuppressWarnings("unchecked")
    static void printStreamReturn(final CodegenOperation op, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else if (stream.events()) {
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
            op.returnType = op.returnBaseType + "[" + d.get("streamItem") + "]";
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
                items.add((String) ((Map<String, Object>) decorators).get("streamItem"));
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
     * The Streaming and Pagination examples are functions that call the operation, so each one also gets the
     * imports, typed parameters and call arguments of that function, as {@code <name>Example}.
     */
    @Override
    protected void describeExampleOperation(Map<String, Object> objs, String name, CodegenOperation op) {
        objs.put(name + "Example", binaryStreamExample(op));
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
        example.put("parametersLeading", parameters.isEmpty() ? "" : ", " + String.join(", ", parameters));
        example.put("parametersTrailing", parameters.isEmpty() ? "" : String.join(", ", parameters) + ", ");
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
            entry.put("moduleName", NamingConvention.SNAKE_CASE.apply(String.valueOf(scheme.get("className"))));
            out.add(entry);
        }
        return out;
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
    protected void planFiles() {
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        final String packagePath = pkg.replace('.', File.separatorChar);
        final String apiPath = Path.of(packagePath, "api").toString();
        final String modelPath = Path.of(packagePath, "models").toString();
        final String errorsPath = Path.of(packagePath, "errors").toString();
        final String authPath = Path.of(packagePath, "auth").toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("models/__init__.mustache", modelPath, "__init__.py");
            filePlan.add("api/__init__.mustache", apiPath, "__init__.py");
            filePlan.add("__init__.mustache", packagePath, "__init__.py");
            filePlan.add("py_typed.mustache", packagePath, "py.typed");
            filePlan.add("api_client.mustache", packagePath, "api_client.py");
            filePlan.add("default_api_client.mustache", packagePath, "default_api_client.py");
            filePlan.add("api_response.mustache", packagePath, "api_http_response.py");
            filePlan.add("api_result.mustache", packagePath, "api_result.py");
            filePlan.add("api_stream_response.mustache", packagePath, "api_stream_response.py");
            filePlan.add("body_source.mustache", packagePath, "body_source.py");
            filePlan.add(
                    "cancellation_token.mustache", packagePath, "cancellation_token.py");
            filePlan.add("paginator.mustache", packagePath, "paginator.py");
            filePlan.add("page.mustache", packagePath, "page.py");
            filePlan.add("link_header.mustache", packagePath, "link_header.py");
            filePlan.add("byte_stream.mustache", packagePath, "byte_stream.py");
            filePlan.add("event_stream.mustache", packagePath, "event_stream.py");
            filePlan.add("server_sent_event.mustache", packagePath, "server_sent_event.py");
            filePlan.add("stream_options.mustache", packagePath, "stream_options.py");
            filePlan.add("json_lines_stream.mustache", packagePath, "json_lines_stream.py");
            filePlan.add("sse_stream.mustache", packagePath, "sse_stream.py");
            filePlan.add("base_api.mustache", apiPath, "base_api.py");
            filePlan.add("configuration.mustache", packagePath, "configuration.py");
            filePlan.add("errors.mustache", errorsPath, "__init__.py");
            filePlan.add("errors/client_exception.mustache", errorsPath, "client_exception.py");
            filePlan.add("errors/server_exception.mustache", errorsPath, "server_exception.py");
            filePlan.add("errors/bad_request_exception.mustache", errorsPath, "bad_request_exception.py");
            filePlan.add("errors/unauthorized_exception.mustache", errorsPath, "unauthorized_exception.py");
            filePlan.add("errors/forbidden_exception.mustache", errorsPath, "forbidden_exception.py");
            filePlan.add("errors/not_found_exception.mustache", errorsPath, "not_found_exception.py");
            filePlan.add("errors/conflict_exception.mustache", errorsPath, "conflict_exception.py");
            filePlan.add("errors/payment_required_exception.mustache", errorsPath, "payment_required_exception.py");
            filePlan.add("errors/method_not_allowed_exception.mustache", errorsPath, "method_not_allowed_exception.py");
            filePlan.add("errors/request_timeout_exception.mustache", errorsPath, "request_timeout_exception.py");
            filePlan.add("errors/gone_exception.mustache", errorsPath, "gone_exception.py");
            filePlan.add("errors/payload_too_large_exception.mustache", errorsPath, "payload_too_large_exception.py");
            filePlan.add("errors/unsupported_media_type_exception.mustache", errorsPath, "unsupported_media_type_exception.py");
            filePlan.add("errors/locked_exception.mustache", errorsPath, "locked_exception.py");
            filePlan.add("errors/not_implemented_exception.mustache", errorsPath, "not_implemented_exception.py");
            filePlan.add("errors/bad_gateway_exception.mustache", errorsPath, "bad_gateway_exception.py");
            filePlan.add("errors/service_unavailable_exception.mustache", errorsPath, "service_unavailable_exception.py");
            filePlan.add("errors/gateway_timeout_exception.mustache", errorsPath, "gateway_timeout_exception.py");
            filePlan.add("errors/unprocessable_entity_exception.mustache", errorsPath, "unprocessable_entity_exception.py");
            filePlan.add("errors/too_many_requests_exception.mustache", errorsPath, "too_many_requests_exception.py");
            filePlan.add("errors/internal_server_error_exception.mustache", errorsPath, "internal_server_error_exception.py");
            filePlan.add("errors/network_exception.mustache", errorsPath, "network_exception.py");
            filePlan.add("errors/network_timeout_exception.mustache", errorsPath, "network_timeout_exception.py");
            filePlan.add("errors/stream_exception.mustache", errorsPath, "stream_exception.py");
            filePlan.add("errors/response_too_large_exception.mustache", errorsPath, "response_too_large_exception.py");
            filePlan.add("errors/pagination_exception.mustache", errorsPath, "pagination_exception.py");
            filePlan.add("errors/serialization_exception.mustache", errorsPath, "serialization_exception.py");
            filePlan.add("errors/oauth2_server_exception.mustache", errorsPath, "oauth2_server_exception.py");
            filePlan.add("errors/oauth2_token_exception.mustache", errorsPath, "oauth2_token_exception.py");
            filePlan.add("clock.mustache", packagePath, "clock.py");
            filePlan.add("_duration.mustache", packagePath, "_duration.py");
            filePlan.add("_types.mustache", packagePath, "_types.py");
            filePlan.add("_constraint_validator.mustache", packagePath, "_constraint_validator.py");
            filePlan.add("object_serializer.mustache", packagePath, "object_serializer.py");
            filePlan.add("value_serializer.mustache", packagePath, "value_serializer.py");
            filePlan.add("header_selector.mustache", packagePath, "header_selector.py");
            filePlan.add("trace_context_util.mustache", packagePath, "trace_context_util.py");
            filePlan.add("call_hook.mustache", packagePath, "call_hook.py");
            filePlan.add("opentelemetry_call_hook.mustache", packagePath, "opentelemetry_call_hook.py");
            filePlan.add("transport_options.mustache", packagePath, "transport_options.py");
            filePlan.add("server_configuration.mustache", packagePath, "server_configuration.py");
            filePlan.add("servers.mustache", packagePath, "servers.py");
            filePlan.add("auth/__init__.mustache", authPath, "__init__.py");
            filePlan.add("authenticator.mustache", authPath, "authenticator.py");
            filePlan.add("auth/base_authenticator.mustache", authPath, "base_authenticator.py");
            filePlan.add("pyproject_toml.mustache", "", "pyproject.toml");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.py");
        });
    }

    @Override
    public void processOpts() {
        super.processOpts();

        packageName = getPropertyOrDefault("packageName", packageName);
        packageVersion =
                versionFromOptionOrSpec(
                        CodegenConstants.PACKAGE_VERSION, packageVersion, io.github.mridang.codegen.generators.files.PackageVersions::isPep440);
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
        filePlan.add("client.mustache", packagePath, clientClassFile + ".py");

        // Spec-independent unit tests: they reference only runtime plumbing
        // (serializer, transport, header-selector, configuration, client), never
        // spec-derived models or APIs, so they compile against any generated SDK.
        // Emitted for the full golden suite and for real clients that opt in via
        // generateUnitTests.
        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            // The dev-dependency manifest: one line per dependency an emitted test
            // imports. Every client keep-lists its own package manifest, so this
            // generator-owned file is the only thing keeping the two in step.
            filePlan.add(
                            "dev_dependencies.mustache",
                            ".openapi-generator",
                            "DEV-DEPENDENCIES");
            filePlan.add("test/conftest.py", "", "conftest.py");
            filePlan.add("test/tests_init.py", "test", "__init__.py");
            filePlan.add(
                            "test/test_default_api_client_unit.mustache",
                            "test",
                            "test_default_api_client_unit.py");
            filePlan.add(
                            "test/test_event_stream.mustache", "test", "test_event_stream.py");
            filePlan.add(
                            "test/test_transport_options.mustache",
                            "test",
                            "test_transport_options.py");
            filePlan.add(
                            "test/test_header_selector.mustache",
                            "test",
                            "test_header_selector.py");
            filePlan.add(
                            "test/test_value_serializer.mustache",
                            "test",
                            "test_value_serializer.py");
            filePlan.add(
                            "test/test_trace_context_util.mustache",
                            "test",
                            "test_trace_context_util.py");
            filePlan.add(
                            "test/test_call_hook.mustache",
                            "test",
                            "test_call_hook.py");
            filePlan.add(
                            "test/test_opentelemetry_call_hook.mustache",
                            "test",
                            "test_opentelemetry_call_hook.py");
            filePlan.add(
                            "test/test_configuration.mustache",
                            "test",
                            "test_configuration.py");
            // ServerConfiguration/ServerVariable/ApiResult are spec-independent
            // runtime plumbing (server_configuration.py, api_result.py), so their
            // tests compile against any generated SDK and ship alongside the other
            // unit tests.
            filePlan.add(
                            "test/test_server_configuration.mustache",
                            "test",
                            "test_server_configuration.py");
            filePlan.add(
                            "test/test_server_variable.mustache",
                            "test",
                            "test_server_variable.py");
            filePlan.add(
                            "test/test_api_result.mustache",
                            "test",
                            "test_api_result.py");
        });

        // Petstore-coupled tests: they import spec-derived models/APIs
        // (Category, OrderStatusEnum, EdgeCases, PetApi, …) that exist only in
        // the petstore golden, so they are emitted only for the generator's own
        // golden validation, never shipped into real clients.
        filePlan.when(FileCondition.TESTS, () -> {
            final String testApiPath = Path.of("test", "api").toString();
            filePlan.add("test/api_init.py", testApiPath, "__init__.py");
            // Chasm/squid container transport integration test — needs the
            // generator's fixture harness (openapi.yaml, certs, squid.conf)
            // written by writeTestFixtures(), so it is golden-only.
            filePlan.add(
                            "test/test_default_api_client.mustache",
                            "test",
                            "test_default_api_client.py");
            // Exercises every generated authenticator (ApiKey/Bearer/OAuth2…)
            // whose set varies by the spec's security schemes — golden-only.
            filePlan.add(
                            "test/test_client.mustache",
                            "test",
                            "test_client.py");
            filePlan.add(
                            "test/api/test_pet_api.mustache",
                            testApiPath,
                            "test_pet_api.py");
            filePlan.add(
                            "test/api/test_store_api.mustache",
                            testApiPath,
                            "test_store_api.py");
            filePlan.add(
                            "test/test_object_serializer.mustache",
                            "test",
                            "test_object_serializer.py");
            filePlan.add(
                            "test/test_base_api.mustache",
                            "test",
                            "test_base_api.py");
            filePlan.add(
                            "test/test_metadata.mustache",
                            "test",
                            "test_metadata.py");
            filePlan.add(
                            "test/test_composed_schema.mustache",
                            "test",
                            "test_composed_schema.py");
            filePlan.add(
                            "test/test_api_error.mustache",
                            "test",
                            "test_api_error.py");
        });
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
                .put("rstText", (fragment, writer) -> writer.write(toRstText(fragment.execute())));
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
        return DocText.Escape.RST.apply(text);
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
                model.vendorExtensions.put("classDocstring", classDocstring(model));
                if (!(model.vendorExtensions.get("decided") instanceof DecidedModel)) {
                    continue;
                }
                final ImportPlanner.Plan plan =
                        planModelImports((DecidedModel) model.vendorExtensions.get("decided"));
                final Set<String> header = new TreeSet<>(plan.libraryLines());
                if (model.vars.stream().anyMatch(property -> buildsDateDefault(modelDescriptor(), property))) {
                    header.addAll(dateDefault);
                }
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
    public Map<String, Object> postProcessSupportingFileData(final Map<String, Object> objs) {
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        final Object models = data.get("models");
        if (models instanceof List) {
            for (final Object entry : (List<?>) models) {
                spellExample(((ModelMap) entry).getModel(), packageName);
            }
        }
        return data;
    }

    /** Gives a model the text of the SKILLS.md example that builds it from its required properties. */
    static void spellExample(final CodegenModel model, final String packageNameOf) {
        final List<CodegenProperty> required = model.requiredVars;
        model.vendorExtensions.put("pythonExampleImports", required.stream()
                .filter(property -> property.isModel)
                .map(property -> "\nfrom " + packageNameOf + ".models import " + property.dataType)
                .collect(Collectors.joining()));
        model.vendorExtensions.put("pythonExampleValue", model.classname + "(" + required.stream()
                .map(property -> property.name + "=" + exampleValue(property, true))
                .collect(Collectors.joining(", ")) + ")");
        model.vendorExtensions.put("pythonExamplePrint",
                required.isEmpty() ? "" : "\n    print(model." + required.get(0).name + ")");
    }

    private static String exampleValue(final CodegenProperty property, final boolean fillModel) {
        if (property.isString) {
            return "\"example\"";
        }
        if (property.isInteger || property.isLong) {
            return "1";
        }
        if (property.isBoolean) {
            return "True";
        }
        if (property.isArray) {
            return "[]";
        }
        if (property.isMap) {
            return "{}";
        }
        if (!property.isModel) {
            return "None";
        }
        if (!fillModel) {
            return property.dataType + "()";
        }
        return property.dataType + "(" + property.getRequiredVars().stream()
                .map(nested -> nested.name + "=" + exampleValue(nested, false))
                .collect(Collectors.joining(", ")) + ")";
    }

    @Override
    protected String runtimePackage() {
        return packageName;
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
    protected void planAuthFiles() {
        super.planAuthFiles();
        // Standalone authenticator tests, emitted only when the spec's security
        // schemes produce the corresponding authenticator. Registered here, not
        // in processOpts: the scheme flags are only set once the spec is parsed.
        filePlan.when(FileCondition.SCHEME_ENV_VARS, () -> {
            filePlan.add("auth/_credentials.mustache", getAuthDir(), "_credentials.py");
            filePlan.when(FileCondition.TESTS, () -> {
                filePlan.add(
                                "test/test_credentials.mustache", "test", "test_credentials.py");
                filePlan.add(
                                "test/test_scheme_authenticators.mustache",
                                "test",
                                "test_scheme_authenticators.py");
            });
        });
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.when(FileCondition.BEARER, () -> {
                filePlan.add(
                                "test/test_bearer_authenticator.mustache",
                                "test",
                                "test_bearer_authenticator.py");
            });
            filePlan.when(FileCondition.API_KEY, () -> {
                filePlan.add(
                                "test/test_api_key_authenticator.mustache",
                                "test",
                                "test_api_key_authenticator.py");
            });
        });

        // Python needs an explicit __init__.py for the oauth sub-package.
        filePlan.when(FileCondition.ANY_OAUTH_OR_OPENID, () -> {
            filePlan.add(
                            "auth/oauth/__init__.mustache", getOAuthDir(), "__init__.py");
        });
    }

    /** {@inheritDoc} */
    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(FileCondition.BASIC, "test/test_basic_authenticator.mustache", "test", "test_basic_authenticator.py");
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "test/test_oauth2_token_manager.mustache", "test", "test_oauth2_token_manager.py");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/test_oauth2_auth_code_authenticator.mustache", "test", "test_oauth2_authorization_code_authenticator.py");
            filePlan.add(FileCondition.IMPLICIT, "test/test_oauth2_implicit_authenticator.mustache", "test", "test_oauth2_implicit_authenticator.py");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "test/test_oauth2_client_credentials_authenticator.mustache", "test", "test_oauth2_client_credentials_authenticator.py");
            filePlan.add(FileCondition.PASSWORD, "test/test_oauth2_password_authenticator.mustache", "test", "test_oauth2_password_authenticator.py");
            filePlan.add(FileCondition.OPENID_CONNECT, "test/test_openid_connect_authenticator.mustache", "test", "test_openid_connect_authenticator.py");
        });
    }

    /** {@inheritDoc} */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("imports", buildPythonImports(spec));
        final List<Map<String, Object>> constructorParams = buildPythonConstructorParams(spec, ctx);
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", PythonSchemeArguments.SUPER.of(spec));
        final boolean bearer = spec.kind() == SchemeKind.BEARER;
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
        if (spec.kind() != SchemeKind.DEVICE_AUTHORIZATION) {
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
        final String className = spec.className();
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
        entry.put("isBasic", spec.kind() == SchemeKind.BASIC);
        entry.put("isApiKey", spec.kind() == SchemeKind.API_KEY);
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

    static String formatPythonScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                scope -> "\"" + pythonStringBody(scope) + "\"");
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
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        final ImportPlanner.Plan plan = planImportsOf(
                optionsParams.stream().map(p -> p.dataType).collect(Collectors.toList()));
        /* The template prints the per-call settings, which are Optional and a Mapping (F827). */
        final List<String> imports = new ArrayList<>(plan.lines());
        imports.add("from dataclasses import dataclass");
        imports.add("from typing import Mapping, Optional");
        context.put("imports", mergeImports(imports));
        for (int i = 0; i < optionsParams.size(); i++) {
            options.rows().get(i).put("vendorExtensions", optionsParams.get(i).vendorExtensions);
            options.rows().get(i).remove("description");
        }
        return true;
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
        context.put("decided", DecidedClient.of(context, additionalProperties));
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

    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.NONE, (kind, declared) -> responseHeaderValue(kind))
                .fields((item, list) -> list ? "Optional[List[" + item + "]]" : "Optional[" + item + "]");
    }

    private static ResponseHeaderDialect.Value responseHeaderValue(ResponseHeaderDialect.Kind kind) {
        switch (kind) {
            case INTEGER:
            case LONG:
                return ResponseHeaderDialect.Value.of("int", ResponseHeaderDialect.Parser.NONE, "_to_int");
            case NUMBER:
                return ResponseHeaderDialect.Value.of("float", ResponseHeaderDialect.Parser.NONE, "_to_float");
            case BOOLEAN:
                return ResponseHeaderDialect.Value.of("bool", ResponseHeaderDialect.Parser.NONE, "_to_bool");
            case DATE_TIME:
                return ResponseHeaderDialect.Value.of(
                        "datetime.datetime", ResponseHeaderDialect.Parser.DATE_TIME, "_to_datetime");
            default:
                return ResponseHeaderDialect.Value.of("str", ResponseHeaderDialect.Parser.NONE, "_to_str");
        }
    }

    @Override
    protected void responseHeadersWritten(String className) {
        responseHeadersClasses.add(className);
    }


    /** The docstring of a model class: its description, or its name when it has none. */
    String classDocstring(final CodegenModel model) {
        if (model.description == null || model.description.isEmpty()) {
            return model.classname;
        }
        return docBlockText(model.description);
    }


    /** How the constraint validator of the language is written. */
    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkOpen", "", "")
                .rule("checkOperand", "minLength", "isinstance(field_value, str) and len(field_value) < %{limit}")
                .rule("checkOperand", "maxLength", "isinstance(field_value, str) and len(field_value) > %{limit}")
                .rule("checkOperand", "pattern", "isinstance(field_value, str) and not _matches(field_value, %{literal})")
                .rule("checkOperand", "minimum", "_is_number(field_value) and field_value < %{limit}")
                .rule("checkOperand", "maximum", "_is_number(field_value) and field_value > %{limit}")
                .rule("checkOperand", "exclusiveMinimum", "_is_number(field_value) and field_value <= %{limit}")
                .rule("checkOperand", "exclusiveMaximum", "_is_number(field_value) and field_value >= %{limit}")
                .rule("checkOperand", "multipleOf", "_is_number(field_value) and not _is_multiple_of(field_value, %{limit})")
                .rule("checkOperand", "minItems", "0 <= _size(field_value) < %{limit}")
                .rule("checkOperand", "maxItems", "_size(field_value) > %{limit}")
                .rule("checkOperand", "minProperties", "0 <= _size(field_value) < %{limit}")
                .rule("checkOperand", "maxProperties", "_size(field_value) > %{limit}")
                .literal(modelDescriptor()::stringLiteral);
    }

    /** {@inheritDoc} */
    @Override
    protected String headerCommentText(final String text) {
        return docText().comment(text, "# ", DocText.Escape.NONE);
    }


    /** {@inheritDoc} */
    @Override
    protected String docProseText(final String text) {
        return DocText.Escape.RST_STAR.apply(text);
    }

    /** {@inheritDoc} */
    @Override
    protected String docBlockText(final String text) {
        return DocText.Escape.RST_STAR.apply(docText().comment(text, ""));
    }

    /** {@inheritDoc} */
    @Override
    protected String docLineText(final String text) {
        return DocText.Escape.RST_STAR.apply(docText().singleLine(text));
    }

    /** {@inheritDoc} */
    @Override
    protected String tagLineText(final String text) {
        return DocText.Escape.RST.apply(docText().singleLine(text));
    }


    @Override
    protected ArgumentSyntax argumentSyntax() {
        return new ArgumentSyntax()
                .form("parameter", "*", "%{name}: %{type}")
                .form("parameter", "*?", "%{name}: Optional[%{type}] = None")
                .form("parameter", "server", "%{name}: Optional['%{type}'] = None")
                .form("forward", "*", "%{name}=%{name}")
                .form("forward", "path", "%{name}")
                .form("forward", "options", "options=options")
                .form("reportParameter", "*", "%{name}: %{type}")
                .form("reportParameter", "body?", "%{name}: Optional[%{type}]")
                .form("reportParameter", "*?", "%{name}: Optional[%{type}] = None")
                .form("reportArgument", "*", "%{name}=%{name}, ")
                .form("reportArgument", "path", "%{name}, ")
                .form("reportArgument", "options", "%{name}=%{name}");
    }

    @Override
    protected String serverEnumValueSuffix() {
        return ".value";
    }
}

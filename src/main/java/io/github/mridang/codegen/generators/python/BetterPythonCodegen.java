package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.function.UnaryOperator;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.files.FileCondition;


import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.PresenceSyntax;
import io.github.mridang.codegen.generators.operation.ArgumentSyntax;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.BarrelFileEmitter;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ImportPlanner;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import com.google.common.base.Splitter;
import com.samskivert.mustache.Mustache;
import io.swagger.v3.oas.models.OpenAPI;
import java.io.File;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;

/**
 * Generates a Python 3.10+ API client that uses urllib3 for
 * HTTP transport and Pydantic v2 for model serialization.
 * All identifiers follow snake_case conventions enforced by
 * the Ruff formatter. Variable names, operation IDs, and
 * filenames all use {@code SNAKE_CASE} naming.
 */
@SuppressWarnings("unused")
public class BetterPythonCodegen extends AbstractBetterCodegen implements BarrelFileEmitter {

    /** A character a Python name cannot hold. */
    private static final Pattern NOT_A_WORD_CHARACTER = Pattern.compile("[^A-Za-z0-9_]");

    /** The library imports the api template writes itself, so a signature type adds no second one. */
    private static final Set<String> API_HEADER_IMPORTS = Set.of(
            "from typing import Any", "from typing import Dict", "from typing import List",
            "from typing import Optional", "from pydantic import AwareDatetime",
            "from pydantic import StrictBool", "from pydantic import StrictFloat",
            "from pydantic import StrictStr");


    protected String packageName = "openapi_client";
    protected String packageVersion = "1.0.0";

    /** The typed response-header classes written so far (D168), exported by the options barrel. */
    private final Set<String> responseHeadersClasses = new TreeSet<>();

    private static final Pattern PLAIN_KEY = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");

    private final PythonDictTypes dictTypes = new PythonDictTypes();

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

        cliOptions.add(CliOption.newString("projectName",
                "Name of the published distribution, which also starts the default User-Agent (default: packageName)."));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated package (default: 1.0.0).").defaultValue("1.0.0"));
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

    @Override
    public String getName() {
        return "python-plus";
    }

    @Override
    public String getHelp() {
        return "Generates a minimal Python client with pydantic models.";
    }

    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.PYTHON;
    }

    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    @Override
    protected String getSpecDir() {
        return "spec";
    }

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
                    acceptDictForms(op, scalarImports);
                    attachTemplateViews(op);
                }
                /* The types the signatures print, after every pass that rewrites them. */
                final List<String> signatureTypes = new ArrayList<>();
                marked.forEach(op -> signatureTypes.addAll(signatureTypes(op).stream()
                        .map(type -> declaredType(op, type))
                        .toList()));
                planImportsOf(signatureTypes).libraryLines().stream()
                        .filter(line -> !API_HEADER_IMPORTS.contains(line))
                        .forEach(scalarImports::add);
            }
        }
        if (operations != null) {
            processed.put("pyFile", new PythonApiFileView(processed, operations, this::tagLineText));
        }
        if (hasBinaryStream(operations) || hasStream(operations, "hasStreamingResponse")) {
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
     * Lets an argument of the operation that takes a model also take its dict form (D1124): the
     * signature types are widened, and the call converts the value before it reads it. The type the
     * argument had is kept under {@code modelType}.
     */
    @SuppressWarnings("unchecked")
    private void acceptDictForms(final CodegenOperation op, final Set<String> imports) {
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Set<String> used = new TreeSet<>();
        final Map<String, String> conversions = new LinkedHashMap<>();
        for (final Object list : ((Map<String, Object>) decorators).values()) {
            if (!(list instanceof List)) {
                continue;
            }
            for (final Object element : (List<?>) list) {
                if (!(element instanceof Map) || !"body".equals(((Map<?, ?>) element).get("kind"))
                        || ((Map<?, ?>) element).containsKey("modelType")) {
                    continue;
                }
                final Map<String, Object> argument = (Map<String, Object>) element;
                final Object type = argument.get("dataType");
                if (type == null) {
                    continue;
                }
                final String widened = dictTypes.widen(type.toString(), false, used);
                if (!widened.equals(type.toString())) {
                    argument.put("modelType", type);
                    argument.put("dataType", widened);
                    final String name = String.valueOf(argument.get("paramName"));
                    conversions.put(name, name + " = as_model(" + type + ", " + name + ")");
                }
            }
        }
        if (!conversions.isEmpty()) {
            op.vendorExtensions.put("dictConversions", new ArrayList<>(conversions.values()));
            imports.addAll(dictImports(used));
            imports.add("from " + packageName + ".object_serializer import as_model");
        }
    }

    /** The type an argument had before its dict form was added to it. */
    @SuppressWarnings("unchecked")
    private static String declaredType(final CodegenOperation op, final String printed) {
        final Object decorators = op.vendorExtensions.get("op");
        if (decorators instanceof Map
                && ((Map<String, Object>) decorators).get("signatureArgs") instanceof List<?> arguments) {
            for (final Object element : arguments) {
                if (element instanceof Map<?, ?> argument && Objects.equals(printed, argument.get("dataType"))
                        && argument.get("modelType") != null) {
                    return String.valueOf(argument.get("modelType"));
                }
            }
        }
        return printed;
    }

    /** The import lines a file needs for the widened types that name the dicts of these models. */
    private List<String> dictImports(final Set<String> used) {
        final List<String> lines = new ArrayList<>();
        lines.add("import typing");
        lines.add("from typing import Union");
        for (final String model : used) {
            lines.add("from " + modelPackage + "." + modelFileOfClass(model) + " import "
                    + Objects.requireNonNull(dictTypes.nameOf(model)));
        }
        return lines;
    }

    /** Gives the operation and each of its parameters the view the logicless api templates read. */
    @SuppressWarnings("unchecked")
    private void attachTemplateViews(final CodegenOperation op) {
        final Object decorators = op.vendorExtensions.get("op");
        op.vendorExtensions.put(
                "py",
                new PythonOperationView(
                        op,
                        decorators instanceof Map ? (Map<String, Object>) decorators : Map.of(),
                        additionalProperties,
                        text -> docText().singleLine(text)));
        final List<CodegenParameter> parameters = new ArrayList<>();
        for (final List<CodegenParameter> list : List.of(
                op.allParams, op.bodyParams, op.pathParams, op.queryParams, op.headerParams,
                op.formParams, op.cookieParams, op.requiredParams, op.optionalParams)) {
            parameters.addAll(list);
        }
        if (op.bodyParam != null) {
            parameters.add(op.bodyParam);
        }
        for (final CodegenParameter parameter : parameters) {
            parameter.vendorExtensions.put(
                    "py", new PythonParameterView(parameter, text -> docText().comment(text)));
        }
    }

    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        view.put("cursorTypeArgument", paged.cursorTypeArgument("int", "None"));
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
            final Object decorators = op.vendorExtensions.get("op");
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
            final Object decorators = op.vendorExtensions.get("op");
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
            final String dataType = (String) arg.getOrDefault("modelType", arg.get("dataType"));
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
                    PythonModelDescriptor.DESCRIPTOR.stringBody(Objects.requireNonNull((String) scheme.get("schemeId")), '"'));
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
                            PythonModelDescriptor.DESCRIPTOR.stringBody(
                                    Objects.requireNonNull((String) scheme.get("schemeId")), '"'));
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
            entry.put("schemeLiteral", PythonModelDescriptor.DESCRIPTOR.stringBody(schemeId, '"'));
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
        String snake = NOT_A_WORD_CHARACTER.matcher(NamingConvention.SNAKE_CASE.apply(schemeId)).replaceAll("_");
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
            filePlan.add("reference.mustache", "", "REFERENCE.md");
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
            filePlan.add("built_request.mustache", packagePath, "built_request.py");
            filePlan.add("byte_stream.mustache", packagePath, "byte_stream.py");
            filePlan.add("secret_string.mustache", packagePath, "secret_string.py");
            filePlan.add("event_stream.mustache", packagePath, "event_stream.py");
            filePlan.add("server_sent_event.mustache", packagePath, "server_sent_event.py");
            filePlan.add("stream_options.mustache", packagePath, "stream_options.py");
            filePlan.add("request_options.mustache", packagePath, "request_options.py");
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
            filePlan.add("_httpx_api_client.mustache", packagePath, "_httpx_api_client.py");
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
            filePlan.add("gitattributes.mustache", "", ".gitattributes");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.py");
        });
    }

    @Override
    protected String httpInfoSuffix() {
        return "_with_http_info";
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
        putUserAgentDefault(distributionName, packageVersion);

        /* The environment-variable prefix of the credentials the client reads
         * once at construction ({PREFIX}_TOKEN, {PREFIX}_BASE_URL). The shared
         * prefix (the envVarPrefix option, else the API title) replaces this fallback in
         * processOpenAPI, so the client and every per-scheme authenticator agree. */
        additionalProperties.put(
                "envPrefix", NamingConvention.SNAKE_CASE.apply(distributionName).toUpperCase(Locale.ROOT));
        additionalProperties.put("perSchemeAuthEntries", perSchemeAuthEntries);
        additionalProperties.put(
                "pyHeader",
                new PythonFileHeader(
                        additionalProperties, text -> docText().comment(text), this::headerCommentText));

        putPackageMetadata(true);

        modelPackage = packageName + ".models";
        additionalProperties.put("modelPackage", modelPackage);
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
            filePlan.add("test/test_httpx_api_client.mustache", "test", "test_httpx_api_client.py");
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
            filePlan.add("test/test_secret_string.mustache", "test", "test_secret_string.py");
            filePlan.add(
                            "test/test_object_serializer.mustache",
                            "test",
                            "test_object_serializer.py");
            filePlan.add(
                            "test/test_base_api.mustache",
                            "test",
                            "test_base_api.py");
            filePlan.add("test/test_paginator.mustache", "test", "test_paginator.py");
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
                            "test_api_exception.py");
        });
    }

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
        dictTypes.decide(result.values().stream()
                .flatMap(modelsMap -> modelsMap.getModels().stream())
                .map(modelMap -> modelMap.getModel().vendorExtensions.get("decided"))
                .filter(DecidedModel.class::isInstance)
                .map(DecidedModel.class::cast)
                .toList());
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                model.vendorExtensions.put("classDocstring", classDocstring(model));
                attachTemplateViews(model);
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
                    for (final String module : List.of("datetime", "ipaddress", "uuid")) {
                        if (property.defaultValue != null && property.defaultValue.startsWith(module + ".")) {
                            header.add("import " + module);
                        }
                    }
                }
                model.vendorExtensions.put("typeImports", new ArrayList<>(header));
                model.imports.clear();
                model.imports.addAll(plan.modelLines());
                final Map<String, Object> dicts = dictTypes.declarations(
                        (DecidedModel) model.vendorExtensions.get("decided"),
                        text -> modelDescriptor().stringLiteral(text),
                        name -> modelPackage + "." + modelFileOfClass(name));
                if (dicts != null) {
                    model.vendorExtensions.put("dicts", dicts);
                    model.vendorExtensions.put("dictName", dictTypes.nameOf(model.classname));
                }
            }
        }
        return result;
    }

    /** Gives the model and each of its properties the view the logicless model template reads. */
    private void attachTemplateViews(final CodegenModel model) {
        final UnaryOperator<String> memberDoc =
                text -> docText().line(toRstText(DocText.Unescape.DOUBLE_QUOTED.apply(text)));
        model.vendorExtensions.put(
                "py", new PythonModelView(model, memberDoc, text -> docText().singleLine(text), modelPackage));
        for (final CodegenProperty property : model.vars) {
            property.vendorExtensions.put(
                    "py",
                    new PythonPropertyView(
                            property,
                            text -> docText().comment(text),
                            memberDoc,
                            text -> modelDescriptor().stringLiteral(text),
                            model.classname));
        }
    }

    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        data.put("pySdk", new PythonSdkView(
                data,
                text -> modelDescriptor().stringLiteral(text)));
        data.put("pyGuide", new PythonGuideView(data, text -> docText().singleLine(text)));
        data.put("dictExample", dictExample(data));
        return data;
    }

    /**
     * The model the README shows in both of its forms, as no item or one: the first with a dict
     * whose required properties are all plain strings, integers or booleans, so the two literals
     * type-check in any document.
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> dictExample(final Map<String, Object> data) {
        final Object models = data.get("models");
        if (!(models instanceof List)) {
            return List.of();
        }
        for (final Object item : (List<?>) models) {
            final CodegenModel model = (CodegenModel) ((Map<?, ?>) item).get("model");
            if (model == null || !model.vendorExtensions.containsKey("dictName") || model.requiredVars.isEmpty()
                    || !model.requiredVars.stream().allMatch(BetterPythonCodegen::isLiteralProperty)) {
                continue;
            }
            final List<String> arguments = new ArrayList<>();
            final List<String> entries = new ArrayList<>();
            final List<String> misspelled = new ArrayList<>();
            for (final CodegenProperty property : model.requiredVars) {
                final String value = PythonGuideView.exampleValue(property, false);
                final String key = property.baseName;
                arguments.add(key + "=" + value);
                entries.add("\"" + key + "\": " + value);
                misspelled.add(misspelled.isEmpty()
                        ? "\"" + key.charAt(1) + key.charAt(0) + key.substring(2) + "\": " + value
                        : "\"" + key + "\": " + value);
            }
            final String first = model.requiredVars.getFirst().baseName;
            return List.of(Map.of(
                    "classname", model.classname,
                    "dictName", model.vendorExtensions.get("dictName"),
                    "arguments", String.join(", ", arguments),
                    "entries", String.join(", ", entries),
                    "misspelled", String.join(", ", misspelled),
                    "key", first,
                    "typo", "" + first.charAt(1) + first.charAt(0) + first.substring(2)));
        }
        return List.of();
    }

    /** Whether a literal of the property reads the same in a constructor call and in a dict. */
    private static boolean isLiteralProperty(final CodegenProperty property) {
        final String key = property.baseName;
        return !property.isEnum && !property.isEnumRef
                && (property.isString || property.isInteger || property.isLong || property.isBoolean)
                && key.length() > 1 && key.charAt(0) != key.charAt(1) && PLAIN_KEY.matcher(key).matches()
                && !KEYWORDS.contains(key);
    }

    @Override
    protected String manifestDescriptionText(String description) {
        return doubleQuotedBodyOf(description);
    }

    @Override
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        context.put("pyOne", new PythonSchemeFileView(context));
        return super.renderOptionsTemplate(templateName, context);
    }

    @Override
    protected String runtimePackage() {
        return packageName;
    }

    @Override
    protected boolean emitsBaseAuthenticator() {
        return false;
    }

    @Override
    protected String getAuthDir() {
        return Path.of(packageName.replace('.', File.separatorChar), "auth").toString();
    }

    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".py";
    }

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
        recordOAuth2MetadataUrl(ctx, spec.isPrimary(), BetterPythonCodegen::doubleQuotedBodyOf, c -> Map.of(
                "className", String.valueOf(c.get("className")),
                "module", packageName + (spec.isOAuth() ? ".auth.oauth." : ".auth.")
                        + NamingConvention.SNAKE_CASE.apply(String.valueOf(c.get("className")))));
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
                PythonModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(spec.authorizationUrl(), ""), '"'));
        entry.put("tokenUrlLiteral", PythonModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(spec.tokenUrl(), ""), '"'));
        entry.put("scopeLiteral", PythonModelDescriptor.DESCRIPTOR.stringBody(spec.scopes() == null
                ? "" : String.join(" ", spec.scopes().keySet()), '"'));
        deviceAuthorizationSchemes.add(entry);
        additionalProperties.put("deviceAuthorizationSchemes", deviceAuthorizationSchemes);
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
        entry.put("firstEnvName", envParams.getFirst().get("envName"));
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
        /* Only the basic, bearer and API key authenticators hold their credential as a secret. */
        final boolean holdsSecret = spec.kind() == SchemeKind.BASIC
                || spec.kind() == SchemeKind.BEARER
                || spec.kind() == SchemeKind.API_KEY;
        for (final String name : spec.paramNames()) {
            final Map<String, Object> param = new HashMap<>();
            final String snake = NamingConvention.SNAKE_CASE.apply(name);
            param.put("name", snake);
            // A credential is given as the plain string or as the secret type (D288).
            final boolean secret = holdsSecret
                    && ("password".equals(snake) || "token".equals(snake) || "api_key".equals(snake));
            param.put("type", secret ? "Union[str, " + SensitiveValues.TYPE_NAME + "]" : "str");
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

    @SuppressWarnings("StringConcatenationMissingWhitespace")

    static String formatPythonScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                scope -> "\"" + PythonModelDescriptor.DESCRIPTOR.stringBody(scope, '"') + "\"");
    }

    @Override
    protected List<FileContentFixup> getFileContentFixups() {
        return CONTENT_FIXUPS;
    }

    /** Built once, because every written file asks for them. */
    private static final List<FileContentFixup> CONTENT_FIXUPS =
            List.of(new FileContentFixup(".py", Pattern.compile("\\{ ('.*?') }"), "{$1}"));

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

    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        final ImportPlanner.Plan plan = planImportsOf(
                optionsParams.stream().map(p -> p.dataType).toList());
        /* The template prints the per-call settings, which are Optional, a Mapping, an Any, a Sequence and a Callable
         * (F827, D405, D961, D1101). */
        final List<String> imports = new ArrayList<>(plan.lines());
        imports.add("from dataclasses import dataclass");
        imports.add("from typing import Any, Callable, Mapping, Optional, Sequence");
        final Set<String> used = new TreeSet<>();
        final List<String> conversions = new ArrayList<>();
        for (int i = 0; i < optionsParams.size(); i++) {
            final Map<String, Object> row = options.rows().get(i);
            final String type = optionsParams.get(i).dataType;
            final String widened = dictTypes.widen(type, false, used);
            if (!widened.equals(type)) {
                row.put("dataType", widened);
                conversions.add("object.__setattr__(self, '" + row.get("paramName") + "', as_model(" + type + ", self."
                        + row.get("paramName") + "))");
            }
        }
        if (!conversions.isEmpty()) {
            imports.addAll(dictImports(used));
            imports.add("from " + packageName + ".object_serializer import as_model");
            context.put("pyDictConversions", conversions);
        }
        context.put("imports", mergeImports(imports));
        for (int i = 0; i < optionsParams.size(); i++) {
            completeOptionsRow(options.rows().get(i));
            options.rows().get(i).put("vendorExtensions", optionsParams.get(i).vendorExtensions);
            options.rows().get(i).remove("description");
        }
        final List<Map<String, Object>> described = options.rows().stream()
                .filter(row -> row.containsKey("pyDescription"))
                .toList();
        context.put(
                "pyAttributeSections",
                described.isEmpty() ? List.of() : List.of(Map.of("pyAttributes", described)));
        return true;
    }

    /** Adds to a field of an Options class the blocks it gets in the logicless template. */
    void completeOptionsRow(final Map<String, Object> row) {
        row.put(
                "pyExamples",
                PythonParameterView.examplesOf(row.get("pluralExamples"), text -> docText().comment(text)));
        row.put("pyDeprecations", OptionalBlock.when(Boolean.TRUE.equals(row.get("deprecated"))));
        final Object description = row.get("description");
        if (OptionalBlock.isSet(description)) {
            row.put(
                    "pyDescription",
                    docText().line(tagLineText(DocText.Unescape.DOUBLE_QUOTED.apply(String.valueOf(description)))));
        }
        final boolean nullable = Boolean.TRUE.equals(row.get("requiredNullable"));
        row.put("pyNullableTypes", OptionalBlock.when(nullable));
        row.put("pyPlainTypes", OptionalBlock.when(!nullable));
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("pyDateTimes", OptionalBlock.when(headers.usesDateTime()));
        context.put(
                "pyFields",
                headers.headers().stream()
                        .map(header -> new PythonResponseHeaderView(header, text -> docText().comment(text)))
                        .toList());
        return super.responseHeadersFiles(op, headers, context);
    }

    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_exception.mustache";
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(
                        outputFolder,
                        packageName.replace('.', '/'),
                        "errors",
                        NamingConvention.SNAKE_CASE.apply(className) + ".py")
                .toString();
    }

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

    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.NONE, (kind, declared) -> responseHeaderValue(kind))
                .fields((item, list) -> list ? "Optional[List[" + item + "]]" : "Optional[" + item + "]");
    }

    private static ResponseHeaderDialect.Value responseHeaderValue(ResponseHeaderDialect.Kind kind) {
        return switch (kind) {
            case INTEGER, LONG ->
                    ResponseHeaderDialect.Value.of(
                            "int", ResponseHeaderDialect.Parser.NONE, "_to_int");
            case NUMBER ->
                    ResponseHeaderDialect.Value.of(
                            "float", ResponseHeaderDialect.Parser.NONE, "_to_float");
            case BOOLEAN ->
                    ResponseHeaderDialect.Value.of(
                            "bool", ResponseHeaderDialect.Parser.NONE, "_to_bool");
            case DATE_TIME ->
                    ResponseHeaderDialect.Value.of(
                            "datetime.datetime",
                            ResponseHeaderDialect.Parser.DATE_TIME,
                            "_to_datetime");
            default ->
                    ResponseHeaderDialect.Value.of(
                            "str", ResponseHeaderDialect.Parser.NONE, "_to_str");
        };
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
                .rule("checkOperand", "multipleOf", "not _is_multiple_of(field_value, %{limit})")
                .rule("checkOperand", "minItems", "0 <= _size(field_value) < %{limit}")
                .rule("checkOperand", "maxItems", "_size(field_value) > %{limit}")
                .rule("checkOperand", "minProperties", "0 <= _size(field_value) < %{limit}")
                .rule("checkOperand", "maxProperties", "_size(field_value) > %{limit}")
                .literal(modelDescriptor()::stringLiteral);
    }

    @Override
    protected String headerCommentText(final String text) {
        return docText().comment(text, "# ", DocText.Escape.NONE);
    }


    @Override
    protected String docProseText(final String text) {
        return DocText.Escape.RST_STAR.apply(text);
    }

    @Override
    protected String deprecationDocText(final String text) {
        return docBlockText(text);
    }

    @Override
    protected String docBlockText(final String text) {
        return DocText.Escape.RST_STAR.apply(docText().comment(text, "", DocText.Escape.DOCSTRING_TEXT));
    }

    @Override
    protected String docLineText(final String text) {
        return DocText.Escape.RST_STAR.apply(docText().singleLine(text));
    }

    @Override
    protected String tagLineText(final String text) {
        return DocText.Escape.RST.apply(docText().singleLine(text));
    }


    @Override
    protected PresenceSyntax parameterSyntax() {
        return new PresenceSyntax()
                .form("formGuard", "required", "if options is not None:")
                .form("formGuard", "optional", "if options is not None and options.%{name} is not None:");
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

    /** The scopes of a call are written into double-quoted literals. */
    @Override
    protected String scopeStringLiteral(final String name) {
        return stringLiteralBody(name, '"');
    }

    @Override
    protected String interfaceName(String className) {
        return className + "Protocol";
    }

    @Override
    protected ReferenceSyntax referenceSyntax() {
        return new ReferenceSyntax()
                .argument("*", "%{value}")
                .argument("options", "%{name}=%{value}")
                .argument("*?", "")
                .parameter("*", "%{name}: %{type}")
                .options("%{type}(%{fields})", "%{name}=%{value}")
                .types(text -> ReferenceSyntax.rename(text, name -> name.startsWith("Strict"),
                        name -> name.substring("Strict".length()).toLowerCase(java.util.Locale.ROOT)))
                .imports(this::referenceImports);
    }

    /** A model takes its properties by their names on the wire, which a type checker reads from the alias. */
    @Override
    @Nullable
    protected String modelArgumentName(String property) {
        final boolean identifier = !property.isEmpty() && property.chars().allMatch(Character::isJavaIdentifierPart)
                && !Character.isDigit(property.charAt(0)) && property.indexOf('$') < 0;
        return identifier && !KEYWORDS.contains(property) ? property : null;
    }

    private static final Set<String> KEYWORDS = Set.of("False", "None", "True", "and", "as", "assert", "async", "await",
            "break", "class", "continue", "def", "del", "elif", "else", "except", "finally", "for", "from", "global", "if",
            "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try", "while", "with", "yield");

    /** The import lines of an example: the models, the Options classes and the library types it names. */
    private List<String> referenceImports(List<String> values, List<String> types) {
        final List<String> code = new ArrayList<>(values);
        code.addAll(types);
        final Set<String> models = generatedModelNames();
        final List<String> named = ReferenceSyntax.namesIn(code, name -> true);
        final List<String> lines = new ArrayList<>();
        for (final String name : named) {
            final String owner = enumOwner(name);
            if (models.contains(name)) {
                lines.add("from " + packageName + ".models import " + name);
            } else if (List.of("datetime", "uuid", "ipaddress").contains(name)) {
                lines.add("import " + name);
            } else if (owner != null) {
                lines.add("from " + packageName + ".models." + toModelFilename(owner) + " import " + name);
            } else if (List.of("List", "Set", "Dict", "Any", "Union", "Optional").contains(name)) {
                lines.add("from typing import " + name);
            } else if ("SecretString".equals(name)) {
                lines.add("from " + packageName + ".secret_string import SecretString");
            } else if ("Decimal".equals(name)) {
                lines.add("from decimal import Decimal");
            } else if ("BodySource".equals(name)) {
                lines.add("from " + packageName + " import BodySource");
            } else if (name.endsWith("Options") && types.contains(name)) {
                lines.add("from " + packageName + ".api.options import " + name);
            }
        }
        return lines;
    }
}

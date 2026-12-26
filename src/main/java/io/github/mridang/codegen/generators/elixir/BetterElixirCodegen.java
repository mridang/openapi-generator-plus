package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import io.github.mridang.codegen.generators.files.PackageOptions;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.operation.DecidedOperation;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;

/**
 * Generates an Elixir API client that uses Req for HTTP transport
 * and Jason for JSON serialization. Module names use PascalCase,
 * function and variable names use snake_case per Elixir convention.
 * Filenames use snake_case. The formatter pass invokes mix format
 * inside Docker to enforce canonical Elixir formatting.
 */
@SuppressWarnings("unused")
public class BetterElixirCodegen extends AbstractBetterCodegen {

    /** A line break. */
    private static final Pattern LINE_BREAK = Pattern.compile("\\r?\\n");

    @Override
    protected String errorTextLiteral(@Nullable String text) {
        return text == null ? "nil" : modelDescriptor().stringLiteral(text);
    }

    /** A run of white space. */
    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");

    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_error.mustache";
    }

    /**
     * After the shared pass, marks the operations whose success response is binary: the decorator
     * {@code streamsBinary} tells the templates to call the stream invoker, and the return type
     * becomes {@code <module>.ByteStream.t()} (D119).
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                model.vendorExtensions.put("ex", List.of(new ElixirModelBlocks(model, moduleName, text -> docText().singleLine(text))));
            }
        }
        return result;
    }

    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> early = (Map<String, Object>) objs.get("operations");
        if (early != null && early.get("operation") != null) {
            for (final CodegenOperation op : (List<CodegenOperation>) early.get("operation")) {
                DecidedBody.retypeStreamedUpload(
                        op, moduleName + ".BodySource.t()", moduleName + ".BodySource.t()");
                MultipartFileParts.retype(op, MultipartFileParts.Rule.FILE, moduleName + ".BodySource.t()", "[" + moduleName + ".BodySource.t()]", null);
            }
        }
        final OperationsMap processed = super.postProcessOperationsWithModels(objs, allModels);
        final Map<String, Object> operations = (Map<String, Object>) processed.get("operations");
        if (operations != null) {
            decideGroup(operations);
            processed.put("elixirGroups", List.of(operations));
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    printStreamReturn(op, moduleName, decidedOperation(op).stream());
                    spellParameterValues(op);
                    op.vendorExtensions.put("elixirText", operationText(op, decidedOperation(op)));
                    op.vendorExtensions.put("ex", operationBlocks(op, decidedOperation(op)));
                }
            }
        }
        return processed;
    }

    /**
     * The argument lists of an operation's functions, which depend on its signature.
     */
    private Map<String, String> operationText(CodegenOperation op, DecidedOperation decided) {
        final Object ops = op.vendorExtensions.get("op");
        final Map<?, ?> decorators = ops instanceof Map ? (Map<?, ?>) ops : Map.of();
        final Object pagination = decorators.get("pagination");
        final Object cursor = pagination instanceof Map ? ((Map<?, ?>) pagination).get("requestParamName") : null;
        final List<SignatureArgument> arguments = new ArrayList<>();
        for (final DecidedOperation.Argument argument : decided.arguments()) {
            arguments.add(new SignatureArgument(argument.role(), String.valueOf(argument.name()),
                    argument.type() == null ? "" : argument.type().text(), argument.optional()));
        }
        return argumentText(arguments, moduleName, String.valueOf(decorators.get("optionsClassName")),
                optionsRequired(op), cursor == null ? "" : cursor.toString());
    }

    private static boolean optionsRequired(CodegenOperation op) {
        final Object view = op.vendorExtensions.get("decided");
        return view instanceof DecidedOperationView decidedOperationView
                && Boolean.TRUE.equals(decidedOperationView.opOptionsParamRequired());
    }

    private ElixirOperationBlocks operationBlocks(CodegenOperation op, DecidedOperation decided) {
        String optionsName = null;
        for (final DecidedOperation.Argument argument : decided.arguments()) {
            if (argument.role() == DecidedOperation.Argument.Role.OPTIONS) {
                optionsName = String.valueOf(argument.name());
            }
        }
        final DecidedOperationView view =
                (DecidedOperationView) Objects.requireNonNull(op.vendorExtensions.get("decided"));
        return new ElixirOperationBlocks(op, view, moduleName, additionalProperties,
                text -> docText().line(text), optionsName, optionsRequired(op));
    }

    /** Decides the blocks of an API group's header: its tag documentation and its server types. */
    @SuppressWarnings("unchecked")
    private void decideGroup(Map<String, Object> operations) {
        operations.put("elixirTagSummaries", tagLines(operations.get("tagSummary")));
        operations.put("elixirTagDescriptions", tagLines(operations.get("tagDescription")));
        operations.put("elixirTagParents", tagLines(operations.get("tagParent")));
        final Object docs = operations.get("tagExternalDocs");
        operations.put("elixirTagDocs", docs instanceof Map
                ? List.of(Map.of(
                        "description", docText().singleLine(String.valueOf(((Map<?, ?>) docs).get("description"))),
                        "url", String.valueOf(((Map<?, ?>) docs).get("url"))))
                : List.of());
        final Object typeDefs = operations.get("serverTypeDefs");
        for (final Object typeDef : typeDefs instanceof List ? (List<?>) typeDefs : List.of()) {
            for (final Object variant : (List<?>) Objects.requireNonNull(((Map<?, ?>) typeDef).get("variants"))) {
                decideServerVariant((Map<String, Object>) variant,
                        text -> modelDescriptor().stringLiteral(text));
            }
        }
    }

    private List<String> tagLines(@Nullable Object value) {
        return OptionalBlock.of(OptionalBlock.isSet(value) ? docText().singleLine(String.valueOf(value)) : null);
    }

    /**
     * Decides the blocks and separators of one server variant of an operation.
     *
     * @param variant the variant, to which the blocks are added
     * @param literal how a text is written as a string literal
     */
    @SuppressWarnings("unchecked")
    static void decideServerVariant(Map<String, Object> variant, UnaryOperator<String> literal) {
        final boolean described = OptionalBlock.isSet(variant.get("hasDescription"));
        variant.put("elixirModuleDoc", described
                ? literal.apply(String.valueOf(variant.get("description")))
                : "\"" + variant.get("variantName") + " server variant.\"");
        final boolean variables = OptionalBlock.isSet(variant.get("hasVariables"));
        variant.put("elixirStructs", OptionalBlock.when(variables));
        variant.put("elixirPlainUrls", OptionalBlock.of(variables ? null : "\"" + variant.get("urlLiteral") + "\""));
        variant.put("urlArgument", variables ? "%__MODULE__{} = server" : "_server");
        final List<Map<String, Object>> vars = variant.get("serverVariables") instanceof List
                ? (List<Map<String, Object>>) variant.get("serverVariables") : List.of();
        putSeparators(vars);
        for (final Map<String, Object> variable : vars) {
            variable.put("elixirEnums", OptionalBlock.when(OptionalBlock.isSet(variable.get("hasEnumValues"))));
            if (variable.get("enumValues") instanceof List) {
                putSeparators((List<Map<String, Object>>) variable.get("enumValues"));
            }
        }
    }

    private static void putSeparators(List<Map<String, Object>> items) {
        for (int i = 0; i < items.size(); i++) {
            final boolean last = i + 1 == items.size();
            items.get(i).put("elixirSep", last ? "" : ",");
            items.get(i).put("elixirSpacedSep", last ? "" : ", ");
        }
    }

    /** One argument of an operation's functions: its role, name, printed type and optionality. */
    record SignatureArgument(DecidedOperation.Argument.Role role, String name, String type, boolean optional) {}

    /**
     * The argument lists of an operation's functions, without the server argument, each entry led by
     * a comma.
     *
     * @param arguments the decided signature arguments
     * @param moduleName the root module of the SDK
     * @param optionsClass the name of the operation's Options module
     * @param optionsRequired whether the Options struct must be passed
     * @param cursorParam the Options field a paginator sets for each page
     * @return the texts by name
     */
    static Map<String, String> argumentText(List<SignatureArgument> arguments, String moduleName,
            String optionsClass, boolean optionsRequired, String cursorParam) {
        final StringBuilder types = new StringBuilder();
        final StringBuilder params = new StringBuilder();
        final StringBuilder names = new StringBuilder();
        final StringBuilder cursor = new StringBuilder();
        final StringBuilder page = new StringBuilder();
        final StringBuilder fakeParams = new StringBuilder();
        final StringBuilder fakePathArgs = new StringBuilder();
        final String options = moduleName + ".Api.Options." + optionsClass;
        for (final SignatureArgument argument : arguments) {
            if (argument.role == DecidedOperation.Argument.Role.SERVER) {
                continue;
            }
            final String name = argument.name;
            final String type = toModuleTypespec(argument.type, moduleName);
            names.append(", ").append(name);
            switch (argument.role) {
                case OPTIONS -> {
                    types.append(", ")
                            .append(options)
                            .append(optionsRequired ? ".t()" : ".t() | nil");
                    params.append(", ").append(name).append(optionsRequired ? "" : " \\\\ nil");
                    fakeParams.append(", _").append(name).append(optionsRequired ? "" : " \\\\ nil");
                    cursor.append(", %{page_options | ").append(cursorParam).append(": cursor}");
                    page.append(", page_options");
                    continue;
                }
                case BODY -> {
                    fakeParams
                            .append(", _")
                            .append(name)
                            .append(argument.optional ? " \\\\ nil" : "");
                    types.append(", ").append(type).append(argument.optional ? " | nil" : "");
                    params.append(", ").append(name).append(argument.optional ? " \\\\ nil" : "");
                }
                default -> {
                    types.append(", ").append(type);
                    params.append(", ").append(name);
                    fakeParams.append(", ").append(name);
                    fakePathArgs.append(name).append(", ");
                }
            }
            cursor.append(", ").append(name);
            page.append(", ").append(name);
        }
        return Map.of("argTypes", types.toString(), "argParams", params.toString(), "argNames", names.toString(),
                "argCursor", cursor.toString(), "argPage", page.toString(), "fakeParams", fakeParams.toString(),
                "fakePathArgs", fakePathArgs.toString());
    }

    private void spellParameterValues(CodegenOperation op) {
        if (op.bodyParam != null) {
            op.bodyParam.vendorExtensions.put("ex", new ElixirParameterBlocks(op.bodyParam, text -> docText().comment(text)));
        }
        for (final List<CodegenParameter> params : List.of(
                op.allParams, op.pathParams, op.queryParams, op.headerParams, op.cookieParams, op.formParams)) {
            for (final CodegenParameter param : params) {
                param.vendorExtensions.put(
                        "optionValue", encodedValue(param, moduleName, "options." + param.paramName));
                param.vendorExtensions.put("elixirText", parameterText(param, moduleName));
                param.vendorExtensions.put("ex", new ElixirParameterBlocks(param, text -> docText().comment(text)));
            }
        }
    }

    /**
     * The texts an API function writes for one parameter, decided by where the parameter is sent and
     * how it is serialized.
     *
     * @param param the parameter, with its decided view and wire spelling
     * @param moduleName the root module of the SDK
     * @return the texts by name
     */
    static Map<String, String> parameterText(CodegenParameter param, String moduleName) {
        final Object view = param.vendorExtensions.get("decided");
        if (!(view instanceof DecidedParameter decided)) {
            return Map.of();
        }
        final Object wire = param.vendorExtensions.get("wireLiteral");
        final String values = moduleName + ".ValueSerializer";
        final String option = "options." + param.paramName;
        final String styled = values + ".serialize_styled(\"" + wire + "\", ";
        final String tail = ", \"" + param.style + "\", " + param.isExplode + ")";
        final Map<String, String> text = new HashMap<>();
        if (param.isPathParam) {
            text.put("value", decided.queryContent()
                    ? values + ".encode_path_segment(" + moduleName + ".ObjectSerializer.serialize("
                            + param.paramName + "))"
                    : styled + encodedValue(param, moduleName, param.paramName) + ", :path, \"" + decided.schemaTag()
                            + "\", nil" + tail + " |> to_string()"
                            + (decided.pathAllowReserved() ? " |> " + values + ".allow_reserved_in_path()" : ""));
        } else if (param.isHeaderParam) {
            text.put("value", decided.queryContent()
                    ? moduleName + ".ObjectSerializer.serialize(" + option + ")"
                    : styled + encodedValue(param, moduleName, option) + ", :header, \"" + decided.schemaTag()
                            + "\", nil" + tail + " |> to_string()");
        } else if (param.isCookieParam) {
            text.put("value", decided.queryContent()
                    ? values + ".encode_content_cookie(" + moduleName + ".ObjectSerializer.serialize(" + option + "))"
                    : styled + encodedValue(param, moduleName, option) + ", :cookie, \"" + decided.schemaTag()
                            + "\", nil" + tail);
        } else if (param.isQueryParam) {
            final String format = param.collectionFormat == null || param.collectionFormat.isEmpty()
                    ? "nil" : ":" + param.collectionFormat;
            text.put("value", values + ".maybe_allow_reserved(" + styled
                    + encodedValue(param, moduleName, option) + ", :query, \"" + decided.schemaTag() + "\", " + format
                    + tail + ", " + decided.allowReserved() + ")");
            text.put("nilGuard", decided.queryRequiredNullable() ? "" : " or is_nil(" + option + ")");
        } else if (param.isFormParam) {
            text.put("formValue", formValue(param, decided, moduleName, String.valueOf(wire)));
        }
        return text;
    }

    /** The value of one form field or multipart part of the request body. */
    private static String formValue(CodegenParameter param, DecidedParameter decided, String moduleName, String wire) {
        final String values = moduleName + ".ValueSerializer";
        final String option = "options." + param.paramName;
        final String raw;
        if (param.isArray) {
            raw = param.items != null && param.items.isFile ? "Enum.map(" + option + ", &{:raw, &1})" : option;
        } else {
            raw = decided.paramFile() ? "{:raw, " + option + "}" : option;
        }
        String value = raw;
        if (decided.formStyled()) {
            value = values + ".serialize_styled(\"" + wire + "\", " + value + ", :query, \"" + decided.schemaTag()
                    + "\", nil, \"" + param.style + "\", " + param.isExplode + ")";
        }
        if (decided.formAllowReserved()) {
            value = values + ".maybe_allow_reserved(" + value + ", true)";
        }
        if (decided.partEncoded()) {
            final Object contentType = decided.partContentType();
            final List<String> headers = new ArrayList<>();
            final Object declared = decided.partHeaders();
            if (declared instanceof List) {
                for (final Object header : (List<?>) declared) {
                    final Map<?, ?> entry = (Map<?, ?>) header;
                    headers.add("{\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.get("name"))) + "\", \""
                            + ElixirModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.get("value"))) + "\"}");
                }
            }
            final String name = ElixirModelDescriptor.DESCRIPTOR.stringBody(param.baseName);
            final DecidedParameter typeOption = decided.partTypeOption();
            final String type;
            if (typeOption != null) {
                final List<String> choices = new ArrayList<>();
                for (final String choice : decided.partChoices()) {
                    choices.add("\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(choice) + "\"");
                }
                type = values + ".part_content_type(\"" + name + "\", options." + typeOption.getterName() + ", ["
                        + String.join(", ", choices) + "])";
            } else {
                type = contentType == null || contentType.toString().isEmpty()
                        ? "nil" : "\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "\"";
            }
            final List<DecidedParameter.PartHeaderOption> supplied = decided.partHeaderOptions();
            final String headerList;
            if (supplied.isEmpty()) {
                headerList = "[" + String.join(", ", headers) + "]";
            } else {
                final List<String> given = new ArrayList<>();
                for (final DecidedParameter.PartHeaderOption header : supplied) {
                    given.add("{\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(header.name()) + "\", options."
                            + header.option().getterName() + "}");
                }
                headerList = values + ".part_headers(\"" + name + "\", [" + String.join(", ", headers) + "], ["
                        + String.join(", ", given) + "])";
            }
            final Object nested = decided.partNested();
            value = values + ".encoded_part(" + value + ", " + type + ", " + headerList
                    + (nested == null ? "" : ", " + ElixirOperationBlocks.nestedExpression(nested)) + ")";
        }
        return value;
    }

    /**
     * The expression that hands a parameter's value to the value serializer: binary data and UUIDs
     * pass through their encoder first, whether the parameter is one or a list of them.
     *
     * @param param the parameter
     * @param moduleName the root module of the SDK
     * @param value the expression that reads the value
     * @return the value, encoded where its type needs it
     */
    static String encodedValue(CodegenParameter param, String moduleName, String value) {
        final boolean itemsBinary = param.items != null && param.items.isByteArray;
        if (param.isByteArray || itemsBinary) {
            return moduleName + ".ObjectSerializer.encode_base64_param(" + value + ")";
        }
        if (param.isUuid || (param.items != null && param.items.isUuid)) {
            return moduleName + ".ObjectSerializer.encode_uuid_param(" + value + ")";
        }
        return value;
    }

    @Override
    protected boolean isStreamTyped(DecidedStream stream) {
        return stream.decodedItemType() != null;
    }

    /** A streamed success response is returned as the stream type that carries it (D119). */
    @SuppressWarnings("unchecked")
    static void printStreamReturn(final CodegenOperation op, final String moduleName, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        if (!stream.binary() && !stream.events()) {
            return;
        }
        final String carrier = stream.binary() ? ".ByteStream.t()"
                : stream.sse() ? ".SseStream.t()" : ".JsonLinesStream.t()";
        op.returnType = moduleName + carrier;
        op.returnBaseType = op.returnType;
    }

    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        putGroupOperations(objs, "PetApi", "petGroup");
        objs.putAll(constraintHelperUse(objs.get("constraintModels")));
        objs.putAll(firstSchemeText(additionalProperties.get("clientSchemes")));
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        data.put("ex", new ElixirClientBlocks(data, new ElixirClientBlocks.Spelling(
                text -> modelDescriptor().stringLiteral(text),
                text -> ElixirModelDescriptor.DESCRIPTOR.stringBody(text),
                text -> docText().singleLine(text),
                text -> docText().comment(text))));
        return data;
    }

    /**
     * The keyword and the spec name of the client's first scheme credential, which the examples and
     * tests of a client with scheme credentials are written with.
     */
    static Map<String, String> firstSchemeText(@Nullable Object clientSchemes) {
        if (!(clientSchemes instanceof List) || ((List<?>) clientSchemes).isEmpty()) {
            return Map.of();
        }
        final Map<?, ?> first = (Map<?, ?>) ((List<?>) clientSchemes).getFirst();
        return Map.of("elixirFirstSchemeName", String.valueOf(first.get("snakeName")),
                "elixirFirstSchemeId", String.valueOf(first.get("schemeId")));
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        return Path.of(
                        outputFolder,
                        "lib",
                        pkg,
                        "errors",
                        org.openapitools.codegen.utils.StringUtils.underscore(className) + ".ex")
                .toString();
    }

    /**
     * The generated per-scheme authenticators that read an environment variable, with the
     * variable of each credential, for the generated unit test (F862).
     */
    private final List<Map<String, Object>> perSchemeAuthEntries = new ArrayList<>();

    protected String packageName = "openapi_client";
    protected String packageVersion = "1.0.0";
    protected String moduleName = "OpenApiClient";

    /**
     * Initializes type mappings, template paths, and reserved
     * words for the Elixir language. Type mappings convert OpenAPI
     * types to their Elixir equivalents (e.g. integer to integer,
     * string to String.t()). Reserved words are loaded from a
     * bundled word-list.
     */
    public BetterElixirCodegen() {
        outputFolder = Path.of("generated-code", "elixir").toString();
        embeddedTemplateDir = templateDir = "templates/elixir";

        modelTemplateFiles.put("models/model.mustache", ".ex");
        apiTemplateFiles.put("api/api.mustache", ".ex");

        modelPackage = "models";
        apiPackage = "api";

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.MODULE_NAME,
                CodegenConstants.MODULE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated Elixir package (default: 1.0.0).").defaultValue("1.0.0"));
    }

    @Override
    public String getName() {
        return "elixir-plus";
    }

    @Override
    public String getHelp() {
        return "Generates a minimal Elixir client with Req and Jason.";
    }

    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.ELIXIR;
    }

    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    @Override
    protected String getSpecDir() {
        return "test/spec";
    }

    @Override
    protected ModelDescriptor modelDescriptor() {
        return ElixirModelDescriptor.DESCRIPTOR;
    }

    @Override
    protected String getFormatterDockerImage() {
        return "elixir:1.19@sha256:4c0f76111c8224e6cd2e3f2733a38dbac31c1609a79bce1d1242a1c4acffd4d9";
    }

    @Override
    protected String[] getFormatterCommands() {
        /* Twice, and with the inputs named rather than left to
         * `.formatter.exs`: a super call that ends in a keyword option is not
         * a fixed point of one pass — `mix format` emits `[], refresh_url:
         * "..."` on one line and `--check-formatted` then rejects it — and a
         * bare `mix format` consults its own manifest and skips the file it
         * just wrote. The spec runs `--check-formatted` over the committed
         * output, so it has to be settled here. */
        final String inputs = generateExamples
                ? "'{mix,.formatter}.exs' '{config,lib,test,examples}/**/*.{ex,exs}'"
                : "'{mix,.formatter}.exs' '{config,lib,test}/**/*.{ex,exs}'";
        return new String[] {"mix format " + inputs, "mix format " + inputs};
    }

    /** The line limit Credo's MaxLineLength check enforces in .credo.exs. */
    @Override
    protected int maxLineLength() {
        return 120;
    }

    /**
     * Marks a line that Credo would flag with a {@code credo:disable-for-next-line} comment above it.
     * Credo checks {@code lib/} and {@code test/} only, so those are the files claimed; mix.exs and the rest
     * are left as they are.
     */
    @Override
    @Nullable
    protected List<String> markLongLine(String relativePath, List<String> lines, int index) {
        if (!(relativePath.startsWith("lib/") || relativePath.startsWith("test/"))
                || !(relativePath.endsWith(".ex") || relativePath.endsWith(".exs"))) {
            return null;
        }
        // The heredoc check reads the file from its first line, so it comes last.
        if (withoutStringsOrSigils(lines.get(index)).length() <= maxLineLength()
                || (index > 0 && lines.get(index - 1).trim().equals(CREDO_MAX_LINE_LENGTH_DISABLE))
                || insideHeredoc(lines, index)) {
            return lines;
        }
        final List<String> marked = new ArrayList<>(lines);
        if (index > 0 && KEYWORD_ONLY.matcher(lines.get(index - 1)).matches()) {
            /* mix format moves a comment out from between a keyword (do:, else:) and its value, so the
             * mark goes above the keyword and covers both lines. */
            final String keyword = lines.get(index - 1);
            final String indent = keyword.substring(0, keyword.length() - keyword.stripLeading().length());
            if (index > 1 && lines.get(index - 2).trim().equals(CREDO_MAX_LINE_LENGTH_DISABLE_TWO)) {
                return marked;
            }
            marked.add(index - 1, indent + CREDO_MAX_LINE_LENGTH_DISABLE_TWO);
            return marked;
        }
        final String line = lines.get(index);
        final String indent = line.substring(0, line.length() - line.stripLeading().length());
        marked.add(index, indent + CREDO_MAX_LINE_LENGTH_DISABLE);
        return marked;
    }

    /**
     * The line without its string and sigil literals. Credo's MaxLineLength leaves strings, sigils and
     * heredocs out of the length it measures (its ignore_strings, ignore_sigils and ignore_heredocs
     * defaults), so a line is only marked when it is still too long without them. This is a single
     * scan, not a regular expression: Java's regex recurses once per character of a literal, so a long
     * description or example overflows the stack. A quote or sigil with no closing mark is plain text,
     * as it was to the regular expression.
     */
    static String withoutStringsOrSigils(String line) {
        final StringBuilder kept = new StringBuilder(line.length());
        int i = 0;
        while (i < line.length()) {
            final char c = line.charAt(i);
            int end = -1;
            if (c == '"') {
                end = closingIndex(line, i + 1, '"');
            } else if (c == '~' && i + 2 < line.length() && isAsciiLetter(line.charAt(i + 1))
                    && line.charAt(i + 2) == '(') {
                end = closingIndex(line, i + 3, ')');
            }
            if (end < 0) {
                kept.append(c);
                i++;
            } else {
                i = end;
            }
        }
        return kept.toString();
    }

    /** The index just past the first unescaped {@code close} at or after {@code from}, or -1 if there is none. */
    private static int closingIndex(String line, int from, char close) {
        for (int j = from; j < line.length(); j++) {
            final char c = line.charAt(j);
            if (c == '\\') {
                if (j + 1 >= line.length()) {
                    return -1;
                }
                j++;
            } else if (c == close) {
                return j + 1;
            }
        }
        return -1;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** Whether line {@code index} sits between the opening and the closing {@code """} of a heredoc. */
    private static boolean insideHeredoc(List<String> lines, int index) {
        boolean inside = false;
        for (int line = 0; line < index; line++) {
            final String text = lines.get(line);
            // The bounds of the trimmed line, without making it: every line above every long line is read here.
            int start = 0;
            int end = text.length();
            while (end > start && text.charAt(end - 1) <= ' ') {
                end--;
            }
            while (start < end && text.charAt(start) <= ' ') {
                start++;
            }
            if (inside) {
                inside = !(end - start >= HEREDOC.length() && text.startsWith(HEREDOC, start));
            } else {
                inside = end - start > HEREDOC.length() && text.startsWith(HEREDOC, end - HEREDOC.length());
            }
        }
        return inside;
    }

    private static final String HEREDOC = "\"\"\"";

    private static final String CREDO_MAX_LINE_LENGTH_DISABLE_TWO =
            "# credo:disable-for-lines:2 Credo.Check.Readability.MaxLineLength";

    /** A line that holds only a keyword whose value starts on the next line, such as {@code do:}. */
    private static final Pattern KEYWORD_ONLY = Pattern.compile("^\\s*[a-z_]+:$");

    private static final String CREDO_MAX_LINE_LENGTH_DISABLE =
            "# credo:disable-for-next-line Credo.Check.Readability.MaxLineLength";

    /**
     * Resolves user-supplied options and registers all supporting
     * files for the Elixir mix project structure. Sets up the
     * source layout with models, api, errors, auth, and supporting
     * infrastructure in the lib/ directory.
     */
    @Override
    protected void planFiles() {
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        final String libDir = Path.of("lib", pkg).toString();
        final String apiDir = Path.of(libDir, "api").toString();
        final String modelsDir = Path.of(libDir, "models").toString();
        final String errorsDir = Path.of(libDir, "errors").toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("reference.mustache", "", "REFERENCE.md");
            filePlan.add("api_module.mustache", apiDir, "api_module.ex");
            filePlan.add("models_module.mustache", modelsDir, "models_module.ex");
            filePlan.add("configuration.mustache", libDir, "configuration.ex");
            filePlan.add("transport_options.mustache", libDir, "transport_options.ex");
            filePlan.add("server_configuration.mustache", libDir, "server_configuration.ex");
            filePlan.add("servers.mustache", libDir, "servers.ex");
            filePlan.add("errors/api_exception.mustache", errorsDir, "api_exception.ex");
            filePlan.add("errors/serialization_error.mustache", errorsDir, "serialization_exception.ex");
            filePlan.add("errors/oauth2_server_error.mustache", errorsDir, "oauth2_server_exception.ex");
            filePlan.add("errors/oauth2_token_error.mustache", errorsDir, "oauth2_token_exception.ex");
            filePlan.add("errors/client_error.mustache", errorsDir, "client_exception.ex");
            filePlan.add("errors/server_error.mustache", errorsDir, "server_exception.ex");
            filePlan.add("errors/bad_request_error.mustache", errorsDir, "bad_request_exception.ex");
            filePlan.add("errors/unauthorized_error.mustache", errorsDir, "unauthorized_exception.ex");
            filePlan.add("errors/forbidden_error.mustache", errorsDir, "forbidden_exception.ex");
            filePlan.add("errors/not_found_error.mustache", errorsDir, "not_found_exception.ex");
            filePlan.add("errors/conflict_error.mustache", errorsDir, "conflict_exception.ex");
            filePlan.add("errors/payment_required_error.mustache", errorsDir, "payment_required_exception.ex");
            filePlan.add("errors/method_not_allowed_error.mustache", errorsDir, "method_not_allowed_exception.ex");
            filePlan.add("errors/request_timeout_error.mustache", errorsDir, "request_timeout_exception.ex");
            filePlan.add("errors/gone_error.mustache", errorsDir, "gone_exception.ex");
            filePlan.add("errors/payload_too_large_error.mustache", errorsDir, "payload_too_large_exception.ex");
            filePlan.add("errors/unsupported_media_type_error.mustache", errorsDir, "unsupported_media_type_exception.ex");
            filePlan.add("errors/locked_error.mustache", errorsDir, "locked_exception.ex");
            filePlan.add("errors/not_implemented_error.mustache", errorsDir, "not_implemented_exception.ex");
            filePlan.add("errors/bad_gateway_error.mustache", errorsDir, "bad_gateway_exception.ex");
            filePlan.add("errors/service_unavailable_error.mustache", errorsDir, "service_unavailable_exception.ex");
            filePlan.add("errors/gateway_timeout_error.mustache", errorsDir, "gateway_timeout_exception.ex");
            filePlan.add("errors/unprocessable_entity_error.mustache", errorsDir, "unprocessable_entity_exception.ex");
            filePlan.add("errors/too_many_requests_error.mustache", errorsDir, "too_many_requests_exception.ex");
            filePlan.add("errors/internal_server_error.mustache", errorsDir, "internal_server_error_exception.ex");
            filePlan.add("errors/network_error.mustache", errorsDir, "network_exception.ex");
            filePlan.add("errors/network_timeout_error.mustache", errorsDir, "network_timeout_exception.ex");
            filePlan.add("errors/stream_error.mustache", errorsDir, "stream_exception.ex");
            filePlan.add("errors/cancelled_error.mustache", errorsDir, "cancelled_exception.ex");
            filePlan.add("errors/response_too_large_error.mustache", errorsDir, "response_too_large_exception.ex");
            filePlan.add("errors/pagination_error.mustache", errorsDir, "pagination_exception.ex");
            filePlan.add("errors/root_error.mustache", errorsDir, errorPrefixSnake() + "_exception.ex");
            filePlan.add("header_selector.mustache", libDir, "header_selector.ex");
            filePlan.add("object_serializer.mustache", libDir, "object_serializer.ex");
            filePlan.add("value_serializer.mustache", libDir, "value_serializer.ex");
            filePlan.add("constraint_validator.mustache", libDir, "constraint_validator.ex");
            filePlan.add("trace_context_util.mustache", libDir, "trace_context_util.ex");
            filePlan.add("cancellation_token.mustache", libDir, "cancellation_token.ex");
            filePlan.add("request_options.mustache", libDir, "request_options.ex");
            filePlan.add("clock.mustache", libDir, "clock.ex");
            filePlan.add("security_requirement.mustache", libDir, "security_requirement.ex");
            filePlan.add("operation_metadata.mustache", libDir, "operation_metadata.ex");
            filePlan.add("call_info.mustache", libDir, "call_info.ex");
            filePlan.add("call_outcome.mustache", libDir, "call_outcome.ex");
            filePlan.add("retry_info.mustache", libDir, "retry_info.ex");
            filePlan.add("call_hook.mustache", libDir, "call_hook.ex");
            filePlan.add("logging_call_hook.mustache", libDir, "logging_call_hook.ex");
            filePlan.add("api_response.mustache", libDir, "api_http_response.ex");
            filePlan.add("api_result.mustache", libDir, "api_result.ex");
            filePlan.add("built_request.mustache", libDir, "built_request.ex");
            filePlan.add("api_stream_response.mustache", libDir, "api_stream_response.ex");
            filePlan.add("body_source.mustache", libDir, "body_source.ex");
            filePlan.add("byte_stream.mustache", libDir, "byte_stream.ex");
            filePlan.add("secret_string.mustache", libDir, "secret_string.ex");
            filePlan.add(FileCondition.THREE_STATE, "patch_value.mustache", libDir, "patch_value.ex");
            filePlan.add("stream_body.mustache", libDir, "stream_body.ex");
            filePlan.add("event_stream.mustache", libDir, "event_stream.ex");
            filePlan.add("server_sent_event.mustache", libDir, "server_sent_event.ex");
            filePlan.add("sse_stream.mustache", libDir, "sse_stream.ex");
            filePlan.add("json_lines_stream.mustache", libDir, "json_lines_stream.ex");
            filePlan.add("paginator.mustache", libDir, "paginator.ex");
            filePlan.add("page.mustache", libDir, "page.ex");
            filePlan.add("api_client.mustache", libDir, "api_client.ex");
            filePlan.add("default_api_client.mustache", libDir, "default_api_client.ex");
            filePlan.add("response_headers.mustache", libDir, "response_headers.ex");
            filePlan.add("base_api.mustache", Path.of(libDir, "api").toString(), "base_api.ex");
            filePlan.add("authenticator.mustache", Path.of(libDir, "auth").toString(), "authenticator.ex");
            filePlan.add("main_module.mustache", "lib", pkg + ".ex");
            filePlan.add("mix_exs.mustache", "", "mix.exs");
            filePlan.add("coveralls_json.mustache", "", "coveralls.json");
            filePlan.add("formatter_exs.mustache", "", ".formatter.exs");
            filePlan.add("credo_exs.mustache", "", ".credo.exs");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add("gitattributes.mustache", "", ".gitattributes");
            filePlan.add(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* examples/ sits outside elixirc_paths, so the package never compiles or ships it;
             * `make examples` compiles it with elixirc against the built package. */
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.ex");
        });
    }

    @Override
    protected String streamMethodName(DecidedStream stream) {
        return stream.suffixedMethodName();
    }

    @Override
    protected String httpInfoSuffix() {
        return "_with_http_info";
    }

    @Override
    public void processOpts() {
        super.processOpts();

        packageName = getPropertyOrDefault("packageName", packageName);
        moduleName = getPropertyOrDefault("moduleName", moduleName);
        packageVersion = versionFromOptionOrSpec("packageVersion", packageVersion, io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageName", packageName);
        additionalProperties.put("moduleName", moduleName);
        putUserAgentDefault(packageName, packageVersion);
        additionalProperties.put("perSchemeAuthEntries", perSchemeAuthEntries);
        additionalProperties.put(
                "elixirView", new ElixirTemplateView(additionalProperties, text -> docText().comment(text)));
        putManifestProperties();

        final String libDir = Path.of("lib", packageName).toString();

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        filePlan.add("client.mustache", libDir, clientClassFile + ".ex");

        // Spec-independent unit tests exercise infrastructure modules
        // (value serializer, header selector, configuration, transport
        // options and trace-context util) that exist in every generated client regardless of the
        // OpenAPI spec. These ship to real clients when unit tests are
        // requested. Everything else below stays golden-only because it
        // is petstore-coupled or depends on the container test harness.
        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            filePlan.add(
                            "test/test_helper.mustache", "test", "test_helper.exs");
            filePlan.add(
                            "test/value_serializer_test.mustache",
                            "test",
                            "value_serializer_test.exs");
            filePlan.add(
                            "test/event_stream_test.mustache", "test", "event_stream_test.exs");
            filePlan.add(
                            "test/header_selector_test.mustache",
                            "test",
                            "header_selector_test.exs");
            filePlan.add(
                            "test/configuration_test.mustache",
                            "test",
                            "configuration_test.exs");
            filePlan.add(
                            "test/transport_options_test.mustache",
                            "test",
                            "transport_options_test.exs");
            filePlan.add(
                            "test/trace_context_util_test.mustache",
                            "test",
                            "trace_context_util_test.exs");
            filePlan.add(
                            "test/call_hook_test.mustache",
                            "test",
                            "call_hook_test.exs");
            filePlan.add(
                            "test/call_hook_recipe_test.mustache",
                            "test",
                            "call_hook_recipe_test.exs");
            filePlan.add(
                            "test/server_configuration_test.mustache",
                            "test",
                            "server_configuration_test.exs");
            filePlan.add(
                            "test/server_variable_test.mustache",
                            "test",
                            "server_variable_test.exs");
            filePlan.add(
                            "test/api_result_test.mustache", "test", "api_result_test.exs");
            filePlan.add(
                            "test/response_headers_test.mustache",
                            "test",
                            "response_headers_test.exs");
            filePlan.add(
                            "test/body_source_test.mustache", "test", "body_source_test.exs");
            filePlan.add(
                            "test/main_module_test.mustache",
                            "test",
                            Optional.ofNullable((String) additionalProperties.get("packageName"))
                                            .orElse(packageName)
                                    + "_test.exs");
            filePlan.add(
                            "test/page_test.mustache", "test", "page_test.exs");
            filePlan.add(
                            "test/paginator_unit_test.mustache",
                            "test",
                            "paginator_unit_test.exs");
        });

        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(
                            "test/default_api_client_unit_test.mustache",
                            "test",
                            "default_api_client_unit_test.exs");
            filePlan.add(
                            "test/api/pet_api_test.mustache", "test", "pet_api_test.exs");
            filePlan.add(
                            "test/api/store_api_test.mustache",
                            "test",
                            "store_api_test.exs");
            filePlan.add(
                            "test/default_api_client_test.mustache",
                            "test",
                            "default_api_client_test.exs");
            filePlan.add(
                            "test/object_serializer_test.mustache",
                            "test",
                            "object_serializer_test.exs");
            filePlan.add(
                            "test/base_api_test.mustache", "test", "base_api_test.exs");
            filePlan.add("test/paginator_test.mustache", "test", "paginator_test.exs");
            filePlan.add(
                            "test/client_test.mustache",
                            "test",
                            "client_test.exs");
            filePlan.add(
                            "test/api_exception_test.mustache", "test", "api_exception_test.exs");
            filePlan.add(
                            "test/metadata_test.mustache", "test", "metadata_test.exs");
            filePlan.add("test/readme_test.mustache", "test", "readme_test.exs");
            filePlan.add(
                            "test/composed_schema_test.mustache",
                            "test",
                            "composed_schema_test.exs");
        });
    }

    /**
     * Derives the manifest values the templates read from the {@code authors},
     * {@code repositoryUrl}, {@code homepageUrl}, {@code documentationUrl} and
     * {@code issueTrackerUrl} options: the author list (each name as text and as
     * an Elixir literal), the Hex {@code links} map literal and the two docs
     * URLs. Every spec value is written through {@link ElixirModelDescriptor}.
     */
    private void putManifestProperties() {
        final List<Map<String, String>> authorList = new ArrayList<>();
        for (final String name : PackageOptions.authorNames(additionalProperties)) {
            final Map<String, String> author = new HashMap<>();
            author.put("text", name);
            author.put("literal", ElixirModelDescriptor.DESCRIPTOR.stringLiteral(name));
            authorList.add(author);
        }
        additionalProperties.put("authorList", authorList);
        additionalProperties.put("hasAuthors", !authorList.isEmpty());

        final List<Map<String, String>> links = new ArrayList<>();
        addManifestLink(links, "Repository", "repositoryUrl");
        addManifestLink(links, "Homepage", "homepageUrl");
        addManifestLink(links, "Documentation", "documentationUrl");
        addManifestLink(links, "Issues", "issueTrackerUrl");
        additionalProperties.put("manifestLinks", links);
        for (final String option : new String[] {"repositoryUrl", "homepageUrl"}) {
            final String literal = manifestUrlLiteral(option);
            if (literal != null) {
                additionalProperties.put(option + "Literal", literal);
            }
        }
    }

    private void addManifestLink(final List<Map<String, String>> links, final String label, final String option) {
        final String url = manifestUrlLiteral(option);
        if (url != null) {
            links.add(Map.of("label", ElixirModelDescriptor.DESCRIPTOR.stringLiteral(label), "url", url));
        }
    }

    @Nullable
    private String manifestUrlLiteral(final String option) {
        final Object value = additionalProperties.get(option);
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        return ElixirModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(value).trim());
    }

    /**
     * Says which private helpers of the constraint validator (D189) the checks call: the pattern
     * matcher, the multipleOf test and the minimum and maximum length or size tests. The validator
     * defines each only when it is called, since {@code mix compile --warnings-as-errors} fails on
     * an unused private function.
     *
     * @param constraintModels the {@code constraintModels} additional property, a list of models
     * @return the flags {@code elixirConstraintHasPattern}, {@code elixirConstraintHasMultipleOf},
     *     {@code elixirConstraintHasMinSize} and {@code elixirConstraintHasMaxSize}
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> constraintHelperUse(@Nullable Object constraintModels) {
        boolean pattern = false;
        boolean multipleOf = false;
        boolean minSize = false;
        boolean maxSize = false;
        if (constraintModels instanceof List) {
            for (final Object model : (List<Object>) constraintModels) {
                final Object props = ((CodegenModel) model).vendorExtensions.get("constraintProps");
                if (!(props instanceof List)) {
                    continue;
                }
                for (final Object entry : (List<Object>) props) {
                    final Object checks = ((Map<String, Object>) entry).get("checks");
                    if (!(checks instanceof List)) {
                        continue;
                    }
                    for (final Object check : (List<Object>) checks) {
                        final Map<String, Object> c = (Map<String, Object>) check;
                        pattern |= Boolean.TRUE.equals(c.get("isPattern"));
                        multipleOf |= Boolean.TRUE.equals(c.get("isMultipleOf"));
                        minSize |= Boolean.TRUE.equals(c.get("isMinLength"))
                                || Boolean.TRUE.equals(c.get("isMinItems"))
                                || Boolean.TRUE.equals(c.get("isMinProperties"));
                        maxSize |= Boolean.TRUE.equals(c.get("isMaxLength"))
                                || Boolean.TRUE.equals(c.get("isMaxItems"))
                                || Boolean.TRUE.equals(c.get("isMaxProperties"));
                    }
                }
            }
        }
        final Map<String, Object> flags = new HashMap<>();
        flags.put("elixirConstraintHasPattern", pattern);
        flags.put("elixirConstraintHasMultipleOf", multipleOf);
        flags.put("elixirConstraintHasMinSize", minSize);
        flags.put("elixirConstraintHasMaxSize", maxSize);
        return flags;
    }

    @Override
    protected String getSourceFolder() {
        return "lib";
    }

    /**
     * Every operation takes an options struct (F827), so each call has a slot for the per-call
     * {@code timeout}, {@code headers} and {@code max_retries}, even an operation with no query,
     * header, form or cookie parameter and no security.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            param.put("name", NamingConvention.SNAKE_CASE.apply(p.paramName));
            param.put("typespec", toElixirTypespec(p, moduleName));
            param.put("exExamples", toExampleDocs(p));
            param.put("exDeprecations",
                    OptionalBlock.of(p.isDeprecated ? "# @deprecated This parameter is deprecated." : null));
        }

        context.put("moduleName", moduleName);
        context.put("packageName", packageName);
        context.put("exCallSettingsOnlyNotes", OptionalBlock.when(optionsParams.isEmpty()));
        return true;
    }

    /**
     * Returns the named examples of an optional parameter as heredoc-safe
     * summary and value pairs, so the options module documents them the way
     * the operation function documents the examples of a required parameter.
     */
    static List<Map<String, Object>> toExampleDocs(CodegenParameter p) {
        final List<Map<String, Object>> docs = new ArrayList<>();
        /* The options files are written before the shared pass copies the examples
           into the vendor extensions, so the examples are read from the parameter
           itself when that copy is not there yet. */
        Object plural = p.vendorExtensions.get("pluralExamples");
        if (!(plural instanceof List) && p.examples != null && !p.examples.isEmpty()) {
            plural = io.github.mridang.codegen.generators.model.DocExamples.named(p.examples);
        }
        if (!(plural instanceof List)) {
            return docs;
        }
        final List<?> entries = (List<?>) plural;
        for (final Object entry : entries) {
            if (entry instanceof Map) {
                final Map<?, ?> example = (Map<?, ?>) entry;
                final Map<String, Object> doc = new HashMap<>();
                doc.put("summary", io.github.mridang.codegen.generators.model.DocText.heredoc(
                        io.github.mridang.codegen.generators.model.DocExamples.label(example)));
                doc.put("value", io.github.mridang.codegen.generators.model.DocText.heredoc(Objects.toString(example.get("value"), "")));
                docs.add(doc);
            }
        }
        return docs;
    }

    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        return Path.of(
                        getOutputDir(), "lib", packageName, "api", "options", fileName + ".ex")
                .toString();
    }

    @Override
    protected String getAuthDir() {
        return Path.of("lib", packageName, "auth").toString();
    }

    @Override
    protected String getOAuthDir() {
        return Path.of("lib", packageName, "auth", "oauth").toString();
    }

    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".ex";
    }

    /**
     * Registers the Basic, Bearer and API-key authenticator tests. They must be
     * added here rather than in processOpts: the security-scheme flags are only
     * set once the spec has been read, so a check in processOpts always saw
     * them false and the tests were never generated.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.SCHEME_ENV_VARS, () -> {
            filePlan.add(
                            "test/scheme_authenticator_test.mustache",
                            "test",
                            "scheme_authenticator_test.exs");
        });});
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add("test/secret_string_test.mustache", "test", "secret_string_test.exs");
        });
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.BASIC, () -> {
            filePlan.add(
                            "test/basic_authenticator_test.mustache",
                            "test",
                            "basic_authenticator_test.exs");
        });});
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                            "test/bearer_authenticator_test.mustache",
                            "test",
                            "bearer_authenticator_test.exs");
        });});
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                            "test/api_key_authenticator_test.mustache",
                            "test",
                            "api_key_authenticator_test.exs");
        });});
    }

    /**
     * The OAuth2 and OpenID Connect tests, each gated on the scheme it
     * exercises. Like the Basic, Bearer and API-key tests they are registered
     * once the spec has been read, never from processOpts.
     */
    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "test/oauth2_token_manager_test.mustache", "test", "oauth2_token_manager_test.exs");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/oauth2_auth_code_authenticator_test.mustache", "test", "oauth2_authorization_code_authenticator_test.exs");
            filePlan.add(FileCondition.IMPLICIT, "test/oauth2_implicit_authenticator_test.mustache", "test", "oauth2_implicit_authenticator_test.exs");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "test/oauth2_client_credentials_authenticator_test.mustache", "test", "oauth2_client_credentials_authenticator_test.exs");
            filePlan.add(FileCondition.PASSWORD, "test/oauth2_password_authenticator_test.mustache", "test", "oauth2_password_authenticator_test.exs");
            filePlan.add(FileCondition.OPENID_CONNECT, "test/openid_connect_authenticator_test.mustache", "test", "openid_connect_authenticator_test.exs");
        });
    }

    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("package", moduleName + (spec.isOAuth() ? ".Auth.OAuth" : ".Auth"));
        ctx.put("imports", List.of());
        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> envVars =
                Objects.requireNonNull((List<Map<String, Object>>) ctx.get("envVars"));
        final List<Map<String, Object>> constructorParams = new ArrayList<>();
        final List<Map<String, Object>> credentials = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, Object> param = new HashMap<>();
            param.put("name", NamingConvention.SNAKE_CASE.apply(name));
            param.put("type", "String.t()");
            for (final Map<String, Object> env : envVars) {
                if (name.equals(env.get("field"))) {
                    param.put("isCredential", true);
                    param.put("fieldSnake", env.get("fieldSnake"));
                    param.put("envName", env.get("envName"));
                    credentials.add(param);
                    break;
                }
            }
            constructorParams.add(param);
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", ElixirSchemeArguments.SUPER.of(spec));
        final Object metadataUrl = ctx.get("oauth2MetadataUrl");
        if (metadataUrl != null) {
            ctx.put("metadataUrlLiteral", ElixirModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(metadataUrl)));
        }
        recordRevocationUrl(ctx, spec.isPrimary(), ElixirModelDescriptor.DESCRIPTOR::stringLiteral,
                c -> Map.of("className", spec.className()));
        if (!credentials.isEmpty()) {
            final String className = spec.className();
            final Map<String, Object> entry = new HashMap<>();
            entry.put("className", className);
            entry.put("module", ctx.get("package") + "." + className);
            entry.put("schemeName", spec.schemeName());
            entry.put("credentials", credentials);
            entry.put("firstEnvName", credentials.getFirst().get("envName"));
            entry.put("isBearer", spec.kind() == SchemeKind.BEARER);
            entry.put("isBasic", spec.kind() == SchemeKind.BASIC);
            entry.put("isApiKey", spec.kind() == SchemeKind.API_KEY);
            /* D190: authscheme700 reads the metadata URL of the first scheme that declares one. */
            entry.put(
                    "metadataUrlTest",
                    metadataUrl != null
                            && claimFirstScheme("metadata_url", spec));
            entry.put("metadataUrlLiteral", ctx.get("metadataUrlLiteral"));
            /* authscheme701 revokes through the first scheme that declares a revocation URL. */
            if (ctx.get("revocationUrlLiteral") != null && claimFirstScheme("revocation_url", spec)) {
                final List<String> arguments = new ArrayList<>();
                for (final Map<String, Object> param : constructorParams) {
                    final String name = String.valueOf(param.get("name"));
                    arguments.add("host".equals(name) ? "\"https://api.example.com\"" : "\"explicit-" + name + "\"");
                }
                entry.put("revocationUrlTests", List.of(Map.of(
                        "literal", ctx.get("revocationUrlLiteral"), "arguments", String.join(", ", arguments))));
            }
            /* D191: authoauthtwodevice706 builds the first device authorization wrapper. */
            final boolean device = spec.kind() == SchemeKind.DEVICE_AUTHORIZATION;
            entry.put(
                    "deviceTest",
                    device && claimFirstScheme("device", spec));
            if (device) {
                entry.put("deviceAuthorizationUrlLiteral", ElixirModelDescriptor.DESCRIPTOR.stringLiteral(spec.authorizationUrl()));
                entry.put("deviceTokenUrlLiteral", ElixirModelDescriptor.DESCRIPTOR.stringLiteral(spec.tokenUrl()));
                entry.put("deviceScopes", formatElixirScopes(spec.scopes()));
            }
            if (spec.isPrimary()) {
                perSchemeAuthEntries.add(entry);
            }
        }
        putSchemeBlocks(ctx);
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /** Adds the blocks and the separated lists the logicless scheme authenticator template loops over. */
    static void putSchemeBlocks(final Map<String, Object> ctx) {
        ctx.put("exDeprecations", OptionalBlock.of(OptionalBlock.isSet(ctx.get("schemeDeprecated"))
                ? "Deprecated: the API marks the security scheme '" + ctx.get("schemeName") + "' as deprecated." : null));
        ctx.put("exEnvironments", OptionalBlock.when(OptionalBlock.isSet(ctx.get("hasEnvVars"))));
        ctx.put("exRevocationUrls", OptionalBlock.of(ctx.get("revocationUrlLiteral")));
        ctx.put("exMetadataUrls", OptionalBlock.isSet(ctx.get("hasOAuth2MetadataUrl"))
                ? OptionalBlock.of(ctx.get("metadataUrlLiteral")) : List.of());
        final List<Map<String, Object>> parameters =
                ElixirClientBlocks.separated((List<?>) Objects.requireNonNull(ctx.get("constructorParams")));
        final List<Map<String, Object>> credentials = new ArrayList<>();
        for (final Map<String, Object> parameter : parameters) {
            final boolean credential = OptionalBlock.isSet(parameter.get("isCredential"));
            final String name = String.valueOf(parameter.get("name"));
            parameter.put("paramText", credential ? name + " \\\\ nil" : name);
            if (credential) {
                credentials.add(parameter);
            }
        }
        ctx.put("constructorParams", parameters);
        ctx.put("exCredentials", credentials);
        final List<Map<String, Object>> arguments = new ArrayList<>();
        for (final Object argument : (List<?>) Objects.requireNonNull(ctx.get("superArgs"))) {
            arguments.add(Map.of("text", argument));
        }
        ctx.put("exSuperArguments", ElixirClientBlocks.separated(arguments));
    }

    static String formatElixirScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                ElixirModelDescriptor.DESCRIPTOR::stringLiteral);
    }


    /**
     * The shared codegen emits a model/operation data type as a bare module ALIAS
     * (e.g. {@code Category}, {@code [Tag]}, {@code Order}). A bare alias is not a
     * valid type in typespec position — Elixir's compiler and Dialyzer flag it as an
     * undefined/unknown type. The signature spelling rewrites any bare model alias into the
     * fully-qualified struct type {@code <ModuleName>.Models.<Name>.t()},
     * recursing through list wrappers ({@code [Tag]} becomes
     * {@code [<ModuleName>.Models.Tag.t()]}). Stdlib/primitive descriptors
     * (anything already carrying {@code (}, a {@code %{...}} map, {@code nil},
     * or {@code term()}) pass through unchanged so {@code integer()},
     * {@code String.t()}, {@code DateTime.t()}, {@code MapSet.t(...)},
     * {@code %{String.t() => any()}} and the like are left intact.
     */
    @Override
    protected String signatureTypeSpelling(String type) {
        return toModuleTypespec(type, moduleName);
    }

    @Override
    protected String headerCommentText(String text) {
        return toLineComment(text);
    }

    @Override
    protected String enumWireToken(String literal) {
        return toEnumWireToken(literal);
    }

    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkCondition", "minLength", "shorter?(length(String.to_charlist(field)), %{limit})")
                .rule("checkCondition", "maxLength", "longer?(length(String.to_charlist(field)), %{limit})")
                .rule("checkCondition", "pattern", "mismatch?(%{literal}, field)")
                .rule("checkCondition", "minimum", "field < %{limit}")
                .rule("checkCondition", "maximum", "field > %{limit}")
                .rule("checkCondition", "exclusiveMinimum", "field <= %{limit}")
                .rule("checkCondition", "exclusiveMaximum", "field >= %{limit}")
                .rule("checkCondition", "multipleOf", "not multiple_of?(field, %{limitDouble})")
                .rule("checkCondition", "minItems", "shorter?(length(field), %{limit})")
                .rule("checkCondition", "maxItems", "longer?(length(field), %{limit})")
                .rule("checkCondition", "minProperties", "shorter?(map_size(field), %{limit})")
                .rule("checkCondition", "", "longer?(map_size(field), %{limit})")
                .literal(pattern -> "\"" + ElixirModelDescriptor.DESCRIPTOR.stringBody(pattern) + "\"");
    }

    @Override
    protected String docProseText(String text) {
        return io.github.mridang.codegen.generators.model.DocText.heredoc(text);
    }

    @Override
    protected String docBlockText(String text) {
        return io.github.mridang.codegen.generators.model.DocText.heredoc(text);
    }

    @Override
    protected String docLineText(String text) {
        return docText().singleLine(io.github.mridang.codegen.generators.model.DocText.heredoc(io.github.mridang.codegen.generators.model.DocText.Unescape.DOUBLE_QUOTED.apply(text)));
    }

    /** Gives the error of a schema the separated lists its logicless template loops over. */
    @Override
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        putErrorSchemaLists(context);
        return super.renderOptionsTemplate(templateName, context);
    }

    static void putErrorSchemaLists(final Map<String, Object> context) {
        for (final String key : List.of("statuses", "ancestorClassNames")) {
            final Object values = context.get(key);
            if (!(values instanceof List)) {
                continue;
            }
            final List<?> items = (List<?>) values;
            final List<Map<String, Object>> rows = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                final boolean last = i == items.size() - 1;
                rows.add(Map.of("text", items.get(i), "spacedComma", last ? "" : ", ", "pipe", last ? "" : " | "));
            }
            context.put("ex" + Character.toUpperCase(key.charAt(0)) + key.substring(1) + "Separated", rows);
        }
    }

    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "elixirString",
                        (fragment, writer) ->
                                writer.write(ElixirModelDescriptor.DESCRIPTOR.stringBody(fragment.execute())));
    }

    /**
     * Neutralises the hash-brace interpolation opener as well as the shared
     * comment-closer rule. Text that went through escapeText lands in
     * interpolating double-quoted literals and heredocs (an operation's
     * {@code @doc}, a oneOf {@code @moduledoc}), where a description that
     * contains a hash-brace sequence would otherwise interpolate an undefined
     * variable and fail compilation.
     */
    @Override
    public String escapeUnsafeCharacters(String input) {
        return super.escapeUnsafeCharacters(input).replace("#{", "\\#{");
    }

    /**
     * Turns an inline enum member's Elixir literal (a quoted, escaped string
     * or a bare number) into the token the inline-enum descriptor of
     * {@code openapi_types/0} carries after each member name. A string becomes
     * its raw wire value percent-encoded (every byte outside letters, digits
     * and {@code -_.~} is written as {@code %XX}), so the descriptor
     * separators, quotes and interpolation openers never appear inside it; a
     * number is prefixed with {@code #}, which a percent-encoded string never
     * starts with.
     */
    static String toEnumWireToken(@Nullable String literal) {
        if (literal == null) {
            return "";
        }
        final String t = literal.trim();
        if (t.length() < 2 || t.charAt(0) != '"' || t.charAt(t.length() - 1) != '"') {
            return "#" + t;
        }
        final String body = t.substring(1, t.length() - 1);
        final StringBuilder raw = new StringBuilder(body.length());
        for (int i = 0; i < body.length(); i++) {
            final char c = body.charAt(i);
            if (c == '\\' && i + 1 < body.length()) {
                i++;
                final char n = body.charAt(i);
                if (n == 'n') {
                    raw.append('\n');
                } else if (n == 'r') {
                    raw.append('\r');
                } else if (n == 't') {
                    raw.append('\t');
                } else {
                    raw.append(n);
                }
            } else {
                raw.append(c);
            }
        }
        final StringBuilder out = new StringBuilder();
        for (final byte b : raw.toString().getBytes(StandardCharsets.UTF_8)) {
            final int u = b & 0xFF;
            if ((u >= 'a' && u <= 'z') || (u >= 'A' && u <= 'Z') || (u >= '0' && u <= '9')
                    || u == '-' || u == '_' || u == '.' || u == '~') {
                out.append((char) u);
            } else {
                out.append('%').append(String.format(Locale.ROOT, "%02X", u));
            }
        }
        return out.toString();
    }

    /** Widest comment line Credo's MaxLineLength (120) accepts, prefix included. */
    private static final int COMMENT_WIDTH = 120;

    /**
     * Renders spec prose as a block of {@code #} line comments. The string-literal
     * escaping the shared codegen applies (a quote or backslash preceded by a
     * backslash) is reversed, each source line becomes its own comment line, and
     * a line longer than Credo's 120-column limit is word-wrapped onto further
     * comment lines.
     */
    static String toLineComment(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return "#";
        }
        final String raw = text.replace("\\\"", "\"").replace("\\#{", "#{")
                .replace("\\\\", "\\");
        final List<String> out = new ArrayList<>();
        for (final String line : LINE_BREAK.split(raw.strip(), -1)) {
            final String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                out.add("#");
                continue;
            }
            final StringBuilder current = new StringBuilder("#");
            for (final String word : WHITE_SPACE.split(trimmed, -1)) {
                if (current.length() > 1 && current.length() + 1 + word.length() > COMMENT_WIDTH) {
                    out.add(current.toString());
                    current.setLength(1);
                }
                current.append(' ').append(word);
            }
            out.add(current.toString());
        }
        return String.join("\n", out);
    }

    /** A bare PascalCase name in a typespec: not a qualified call ({@code String.t()}) and not an atom. */
    private static final Pattern BARE_MODEL =
            Pattern.compile("(?<![\\w.:\"])([A-Z][A-Za-z0-9_]*)(?![\\w.(\"])");

    /**
     * Qualifies every bare model name of a typespec text the shared model generator printed
     * ({@code [Pet]}, {@code MapSet.t(Pet)}, {@code %{String.t() => Pet}}) to the struct typespec
     * {@code <moduleName>.Models.<Name>.t()}. The module name of the generated SDK is known only at
     * run time, so the descriptor cannot spell it. An empty fragment yields the empty string.
     */
    static String toModuleTypespec(@Nullable String rawType, String moduleName) {
        if (rawType == null) {
            return "";
        }
        final String t = rawType.trim();
        if (t.isEmpty()) {
            return "";
        }
        return BARE_MODEL.matcher(t).replaceAll(
                m -> java.util.regex.Matcher.quoteReplacement(
                        moduleName + ".Models." + m.group(1) + ".t()"));
    }

    /**
     * Maps a CodegenParameter to an Elixir typespec string suitable for
     * {@code @type t :: %__MODULE__{...}}. Optional fields are unioned with
     * {@code nil} so Dialyzer and editor tooling pick up the real shape.
     */
    private static String toElixirTypespec(CodegenParameter p, String moduleName) {
        final String base = elixirBaseType(p, moduleName);
        return p.required && !isRequiredNullableQuery(p) ? base : base + " | nil";
    }

    private static String elixirBaseType(CodegenParameter p, String moduleName) {
        if (p.isMap) {
            return "map()";
        }
        if (p.dataType == null || p.dataType.isEmpty()) {
            return "any()";
        }
        final String dt = p.dataType;
        // Elixir array container is rendered as [Inner] by the codegen.
        if (p.isArray && dt.startsWith("[") && dt.endsWith("]")) {
            return "list(" + elementTypespec(dt.substring(1, dt.length() - 1), moduleName) + ")";
        }
        if (p.isArray && dt.startsWith("MapSet.t(")) {
            return toModuleTypespec(dt, moduleName);
        }
        if (p.isArray) {
            return "list()";
        }
        // typeMapping already returns Elixir-shaped strings for primitives
        // (String.t(), integer(), boolean(), float(), binary(), MapSet.t(),
        // map(), any()). Anything else is a model name — render it as the
        // fully-qualified Model.t(), which is the only form Dialyzer resolves.
        if (dt.endsWith(")") || "list".equals(dt)) {
            return "list".equals(dt) ? "list()" : dt;
        }
        return toModuleTypespec(dt, moduleName);
    }

    private static String elementTypespec(String inner, String moduleName) {
        final String t = inner.trim();
        if (t.isEmpty()) {
            return "any()";
        }
        return toModuleTypespec(t, moduleName);
    }


    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS,
                        (kind, declared) -> {
                            return switch (kind) {
                                case INTEGER, LONG ->
                                        ResponseHeaderDialect.Value.of(
                                                "integer()",
                                                ResponseHeaderDialect.Parser.INTEGER,
                                                "parse_integer");
                                case NUMBER ->
                                        ResponseHeaderDialect.Value.of(
                                                "float()",
                                                ResponseHeaderDialect.Parser.DOUBLE,
                                                "parse_number");
                                case BOOLEAN ->
                                        ResponseHeaderDialect.Value.of(
                                                "boolean()",
                                                ResponseHeaderDialect.Parser.BOOLEAN,
                                                "parse_boolean");
                                case DATE_TIME ->
                                        ResponseHeaderDialect.Value.of(
                                                "DateTime.t()",
                                                ResponseHeaderDialect.Parser.DATE_TIME,
                                                "parse_date_time");
                                default ->
                                        ResponseHeaderDialect.Value.of(
                                                "String.t()",
                                                ResponseHeaderDialect.Parser.NONE,
                                                "parse_string");
                            };
                        })
                .fields((item, list) -> list ? "[" + item + "]" : item)
                .fieldNames((wireName, varName) -> NamingConvention.SNAKE_CASE.apply(varName));
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("moduleName", moduleName);
        context.put("elixirHeaders",
                new ElixirResponseHeaderBlocks(headers, moduleName, text -> docText().comment(text)));
        return Map.of("api/response_headers.mustache", Path.of(getOutputDir(), "lib", packageName, "api",
                "response_headers", NamingConvention.SNAKE_CASE.apply(headers.className()) + ".ex").toString());
    }

    @Override
    protected String interfaceName(String className) {
        return className + "Behaviour";
    }

    @Override
    protected ReferenceSyntax referenceSyntax() {
        return new ReferenceSyntax()
                .argument("*", "%{value}")
                .argument("*?", "nil")
                .parameter("*", "%{name}")
                .options("%" + additionalProperties.get("moduleName") + ".Api.Options.%{type}{%{fields}}",
                        "%{name}: %{value}");
    }
}

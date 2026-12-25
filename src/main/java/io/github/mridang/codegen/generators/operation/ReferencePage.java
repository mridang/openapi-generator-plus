package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * The reference page of an SDK (D970): every operation of every API group with a call of it that
 * passes what a caller must pass. A deprecated operation is listed without a call, because an example
 * must not teach one.
 */
public final class ReferencePage {

    /** The key an operation's decorators hold its declaration under, until the page is made. */
    public static final String DECLARATION = "declaration";

    @Nullable
    private final OpenAPI document;
    private final ReferenceSyntax syntax;
    private final BiFunction<Schema<?>, Object, String> literals;

    /**
     * Creates the page of one SDK.
     *
     * @param document the document
     * @param syntax how the language writes a call
     * @param literals the literal of a value of a schema, or null when the language writes none
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "the document and the syntax are only read")
    public ReferencePage(@Nullable OpenAPI document, ReferenceSyntax syntax,
            BiFunction<Schema<?>, Object, String> literals) {
        this.document = document;
        this.syntax = syntax;
        this.literals = literals;
    }

    /**
     * The groups of the page, in the order the SDK declares them.
     *
     * @param apis the api files of the supporting file data
     * @return one row per group with its {@code property}, {@code classname} and {@code entries}
     */
    public List<Map<String, Object>> groups(List<?> apis) {
        final List<Map<String, Object>> groups = new ArrayList<>();
        for (final Object api : apis) {
            final Object operations = ((Map<?, ?>) api).get("operations");
            if (!(operations instanceof Map<?, ?> group) || !(group.get("operation") instanceof List<?> declared)) {
                continue;
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("property", Objects.toString(group.get("clientPropertyName"), ""));
            row.put("baseName", Objects.toString(group.get("baseName") == null
                    ? ((Map<?, ?>) api).get("baseName") : group.get("baseName"), ""));
            row.put("classname", Objects.toString(group.get("classname"), ""));
            final List<Map<String, Object>> entries = new ArrayList<>();
            for (final Object each : declared) {
                entries.add(entry((CodegenOperation) each));
            }
            row.put("entries", entries);
            groups.add(row);
        }
        return groups;
    }

    private Map<String, Object> entry(CodegenOperation op) {
        final Map<?, ?> decorators = op.vendorExtensions.get("op") instanceof Map<?, ?> found ? found : Map.of();
        final boolean streams = OptionalBlock.isSet(decorators.get("streamOnly"));
        final Map<String, Object> row = new HashMap<>();
        final String method = streams ? String.valueOf(decorators.get("streamMethodName")) : op.operationId;
        row.put("method", method);
        row.put("operationId", op.operationId);
        row.put("typeStem", typeStem(decorators) + (streams && !method.equals(op.operationId) ? "Stream" : ""));
        row.put("httpMethod", op.httpMethod);
        row.put("path", op.path);
        row.put("vendorExtensions", op.vendorExtensions);
        // The summary of the generated operation is escaped for code, and Java makes one up when there is none.
        final String summary = decorators.get(DECLARATION) instanceof Operation declared ? declared.getSummary() : null;
        row.put("summaries", OptionalBlock.of(summary == null || summary.isBlank() ? null : oneLine(summary)));
        row.put("deprecations", OptionalBlock.of(op.isDeprecated
                ? "Deprecated: " + DecidedOperationView.of(op).deprecationMessage() : null));
        final boolean returns = streams || op.returnType != null;
        row.put("returning", OptionalBlock.when(returns));
        row.put("voiding", OptionalBlock.when(!returns));
        row.put("calls", op.isDeprecated ? List.of() : List.of(call(op, decorators, streams)));
        return row;
    }

    /** The stem of the operation's type names, which is a type name of its own in every language. */
    private static String typeStem(Map<?, ?> decorators) {
        final String options = Objects.toString(decorators.get("optionsClassName"), "");
        return options.endsWith("Options") ? options.substring(0, options.length() - "Options".length()) : options;
    }

    private static String oneLine(String text) {
        return String.join(" ", text.strip().lines().map(String::strip).toList());
    }

    private Map<String, Object> call(CodegenOperation op, Map<?, ?> decorators, boolean streams) {
        final Operation declaration = decorators.get(DECLARATION) instanceof Operation found ? found : new Operation();
        final List<String> passed = new ArrayList<>();
        final List<String> parameters = new ArrayList<>();
        final List<String> values = new ArrayList<>();
        final List<String> types = new ArrayList<>();
        int omitted = 0;
        final Object signature = decorators.get("signatureArgs");
        final List<Object> slots = new ArrayList<>(signature instanceof List<?> list ? list : List.of());
        slots.sort(java.util.Comparator.comparingInt(slot -> syntax.place(((Map<?, ?>) slot).get("kind"))));
        for (final Object each : slots) {
            final Map<?, ?> argument = (Map<?, ?>) each;
            final String kind = String.valueOf(argument.get("kind"));
            final String name = Objects.toString(argument.get("paramName"), "");
            final String declared = Objects.toString(argument.get("dataType"), "");
            final boolean file = "body".equals(kind) && op.bodyParam != null && (op.bodyParam.isBinary || op.bodyParam.isFile);
            final String type = "options".equals(kind) ? declared
                    : syntax.type(file ? syntax.fieldType(op.bodyParam) : declared);
            if (OptionalBlock.isSet(argument.get("nullable"))) {
                passed.add(syntax.argument(kind, true, name, ""));
                omitted++;
                continue;
            }
            omitted = 0;
            final String value;
            if ("options".equals(kind)) {
                value = options(op, declaration, type, parameters, values, types);
                types.add(type);
            } else {
                final String literal = "body".equals(kind) ? bodyLiteral(op, declaration) : pathLiteral(op, declaration, name);
                value = literal == null ? syntax.named(own(name)) : syntax.passing(type, literal);
                if (literal == null) {
                    parameters.add(syntax.parameter(kind, false, own(name), type));
                    types.add(type);
                } else {
                    values.add(literal);
                }
            }
            passed.add(syntax.argument(kind, false, name, value));
        }
        if (syntax.dropsTrailing(streams, OptionalBlock.isSet(decorators.get("optionsParamRequired")))) {
            passed.subList(passed.size() - omitted, passed.size()).clear();
        }
        if (streams) {
            passed.add(syntax.streamTail());
        }
        if (OptionalBlock.isSet(decorators.get("hasMultipleConsumes"))) {
            passed.add(syntax.mediaTypeTail());
        }
        final Map<String, Object> call = new HashMap<>();
        call.put("arguments", String.join(", ", passed.stream().filter(text -> !text.isEmpty()).toList()));
        call.put("enclosedArguments", passed.stream().allMatch(String::isEmpty) ? "" : "(" + call.get("arguments") + ")");
        call.put("leadingArguments", lead(passed));
        call.put("parameters", lead(parameters));
        call.put("imports", syntax.imports(values, types));
        call.put("names", syntax.names(values, types));
        final boolean downloads = !streams && OptionalBlock.isSet(decorators.get("streamsBinary"));
        final Map<String, Object> written = Map.of("arguments", call.get("arguments"),
                "leadingArguments", call.get("leadingArguments"), "enclosedArguments", call.get("enclosedArguments"));
        call.put("plainCalls", streams || downloads ? List.of() : List.of(written));
        call.put("feedCalls", streams ? List.of(written) : List.of());
        call.put("downloadCalls", downloads ? List.of(written) : List.of());
        call.put("printImports", streams || downloads ? syntax.printImports() : List.of());
        call.put("streamClass", OptionalBlock.isSet(decorators.get("streamsSse")) ? "SseStream" : "JsonLinesStream");
        call.put("streamReader", OptionalBlock.isSet(decorators.get("streamsSse")) ? "events" : "items");
        call.put("returning", OptionalBlock.when(streams || op.returnType != null));
        call.put("voiding", OptionalBlock.when(!streams && op.returnType == null));
        return call;
    }

    /** The name of a parameter of the example's function, apart from the two the function has already. */
    private static String own(String name) {
        return "client".equals(name) || "ctx".equals(name) ? name + "_" : name;
    }

    private static String lead(List<String> texts) {
        final StringBuilder out = new StringBuilder();
        texts.stream().filter(text -> !text.isEmpty()).forEach(text -> out.append(", ").append(text));
        return out.toString();
    }

    private String options(CodegenOperation op, Operation declaration, String type, List<String> parameters,
            List<String> values, List<String> types) {
        final List<String> fields = new ArrayList<>();
        for (final List<CodegenParameter> group : List.of(op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            for (final CodegenParameter parameter : group) {
                if (!parameter.required) {
                    continue;
                }
                final String literal = !syntax.fieldTakesValue(parameter) ? null : parameter.isFormParam ? formLiteral(declaration, parameter)
                        : parameterLiteral(declaration, parameter);
                if (literal == null) {
                    final String fieldType = syntax.type(syntax.fieldType(parameter));
                    parameters.add(syntax.parameter("field", false, own(parameter.paramName), fieldType));
                    types.add(fieldType);
                    fields.add(syntax.argumentField(parameter, syntax.named(own(parameter.paramName))));
                } else {
                    values.add(literal);
                    fields.add(syntax.field(parameter, literal));
                }
            }
        }
        final String value = syntax.options(type, fields);
        values.add(value);
        return value;
    }

    @Nullable
    private String literal(@Nullable Schema<?> schema, List<Object> declared) {
        final Object value = new ExampleValues(document).of(schema, declared);
        final String literal = schema == null || value == null ? null : literals.apply(schema, value);
        return literal == null ? null : syntax.literal(literal);
    }

    @Nullable
    private String pathLiteral(CodegenOperation op, Operation declaration, String name) {
        for (final CodegenParameter parameter : op.pathParams) {
            if (name.equals(parameter.paramName)) {
                return parameterLiteral(declaration, parameter);
            }
        }
        return null;
    }

    @Nullable
    private String parameterLiteral(Operation declaration, CodegenParameter wanted) {
        for (final Parameter each : declaration.getParameters() == null ? List.<Parameter>of() : declaration.getParameters()) {
            final Parameter parameter = each.get$ref() == null ? each : ModelUtils.getReferencedParameter(document, each);
            if (wanted.baseName.equals(parameter.getName()) && place(wanted).equals(parameter.getIn())) {
                final MediaType content = first(parameter.getContent());
                return literal(content == null ? parameter.getSchema() : content.getSchema(), examples(parameter));
            }
        }
        return null;
    }

    /** The examples of a parameter, its single one first. */
    private static List<Object> examples(Parameter parameter) {
        final List<Object> examples = new ArrayList<>();
        examples.add(parameter.getExample());
        if (parameter.getExamples() != null) {
            parameter.getExamples().values().forEach(each -> examples.add(each == null ? null : each.getValue()));
        }
        return examples;
    }

    private static String place(CodegenParameter parameter) {
        return parameter.isPathParam ? "path" : parameter.isHeaderParam ? "header" : parameter.isCookieParam ? "cookie" : "query";
    }

    @Nullable
    private String formLiteral(Operation declaration, CodegenParameter wanted) {
        final Schema<?> body = bodySchema(declaration);
        return body == null || body.getProperties() == null
                ? null : literal(body.getProperties().get(wanted.baseName), List.of());
    }

    @Nullable
    private String bodyLiteral(CodegenOperation op, Operation declaration) {
        final Schema<?> written = writtenBodySchema(declaration);
        return op.bodyParam == null || op.bodyParam.isBinary || op.bodyParam.isFile ? null : literal(written, List.of());
    }

    @Nullable
    private Schema<?> bodySchema(Operation declaration) {
        final Schema<?> written = writtenBodySchema(declaration);
        return written == null ? null : ModelUtils.getReferencedSchema(document, written);
    }

    @Nullable
    private Schema<?> writtenBodySchema(Operation declaration) {
        final RequestBody body = declaration.getRequestBody() == null ? null
                : ModelUtils.getReferencedRequestBody(document, declaration.getRequestBody());
        final MediaType content = body == null ? null : first(body.getContent());
        return content == null ? null : content.getSchema();
    }

    @Nullable
    private static MediaType first(@Nullable Content content) {
        return content == null || content.isEmpty() ? null : content.values().iterator().next();
    }
}

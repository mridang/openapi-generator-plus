package io.github.mridang.codegen.generators.swift;

import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import org.openapitools.codegen.CodegenParameter;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;

/**
 * What the Swift API templates print for one operation, decided for logicless templates: every
 * optional part is a list of no items or one, and every item of a list carries its own separator.
 */
public final class SwiftOperationView {

    private static final String SEPARATOR = ", ";

    private final CodegenOperation operation;
    private final Map<String, Object> decorators;

    @SuppressWarnings("unchecked")
    SwiftOperationView(CodegenOperation operation) {
        this.operation = operation;
        final Object decorator = operation.vendorExtensions.get("op");
        this.decorators = decorator instanceof Map ? (Map<String, Object>) decorator : Map.of();
    }

    /** Whether a template engine would have opened a section on the value. */
    static boolean truthy(@Nullable Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        return value != null && !value.toString().isEmpty();
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(truthy(decorators.get(key)));
    }

    /** One item when the operation is deprecated. */
    public List<Boolean> deprecations() {
        return OptionalBlock.when(operation.isDeprecated);
    }

    /** One item when the operation is only offered as a stream of events. */
    public List<Boolean> streams() {
        return when("streamOnly");
    }

    /** One item when the operation answers with one result. */
    public List<Boolean> calls() {
        return OptionalBlock.when(!truthy(decorators.get("streamOnly")));
    }

    /** One item when the operation has a paged method. */
    public List<Boolean> pages() {
        return when("hasPagesMethod");
    }

    /** One item when the caller chooses the request content type. */
    public List<Boolean> contentTypeChoices() {
        return when("hasMultipleConsumes");
    }

    /** One item when the operation declares error responses. */
    public List<Boolean> errorResponseHeadings() {
        return when("hasErrorResponses");
    }

    /** The return type, as a block of no items when the operation returns nothing. */
    public List<String> returns() {
        final String type = operation.returnType;
        return OptionalBlock.of(type == null || type.isEmpty() ? null : type);
    }

    /** The arguments of the full signature, each with the separator that follows it. */
    public List<Item> signature() {
        final Object call = operation.vendorExtensions.get("decidedCall");
        final List<DecidedCall.Argument> arguments = ((DecidedCall) Objects.requireNonNull(call)).callSignature();
        return items(arguments, argument -> argument::get);
    }

    /** What separates the signature from an argument that follows it: nothing when it is empty. */
    public String afterSignature() {
        return signature().isEmpty() ? "" : SEPARATOR;
    }

    /** The required arguments of the signature, each with the separator that follows it. */
    public List<Item> requiredSignature() {
        final Object required = decorators.get("signatureArgsRequired");
        final List<?> arguments = required instanceof List ? (List<?>) required : List.of();
        return items(arguments, argument -> ((Map<?, ?>) argument)::get);
    }


    private List<SwiftRequestParameter> rowsOf(List<CodegenParameter> parameters) {
        final List<SwiftRequestParameter> rows = new ArrayList<>();
        for (final CodegenParameter parameter : parameters) {
            rows.add(new SwiftRequestParameter(parameter, Boolean.TRUE.equals(decorators.get("optionsParamRequired"))));
        }
        return rows;
    }

    /** The path parameters as the request template writes them. */
    public List<SwiftRequestParameter> pathParameters() {
        return rowsOf(operation.pathParams);
    }

    /** The query parameters as the request template writes them. */
    public List<SwiftRequestParameter> queryParameters() {
        return rowsOf(operation.queryParams);
    }

    /** The header parameters as the request template writes them. */
    public List<SwiftRequestParameter> headerParameters() {
        return rowsOf(operation.headerParams);
    }

    /** The form fields as the request template writes them. */
    public List<SwiftRequestParameter> formParameters() {
        return rowsOf(operation.formParams);
    }

    /** The cookie parameters as the request template writes them. */
    public List<SwiftRequestParameter> cookieParameters() {
        return rowsOf(operation.cookieParams);
    }

    /** One item when the operation sends cookies. */
    public List<Boolean> cookies() {
        return OptionalBlock.when(!operation.cookieParams.isEmpty());
    }

    /** One item when the operation sends form fields. */
    public List<Boolean> forms() {
        return OptionalBlock.when(operation.getHasFormParams());
    }

    private boolean hasServers() {
        return operation.servers != null && !operation.servers.isEmpty();
    }

    /** One item when the caller can send the operation to another server. */
    public List<Boolean> serverOverrides() {
        return OptionalBlock.when(hasServers());
    }

    /** Whether the path is declared as a constant or a variable. */
    public String pathKeyword() {
        return operation.pathParams.isEmpty() && !hasServers() ? "let" : "var";
    }

    /** Whether the query is declared as a constant or a variable. */
    public String queryKeyword() {
        return operation.queryParams.isEmpty() ? "let" : "var";
    }

    /** Whether the headers are declared as a constant or a variable. */
    public String headerKeyword() {
        return operation.headerParams.isEmpty() && operation.cookieParams.isEmpty() ? "let" : "var";
    }

    /** The declared request content types, each with the separator that follows it. */
    public List<Item> consumedTypes() {
        return mapItems(operation.consumes);
    }

    /** The declared response content types, each with the separator that follows it. */
    public List<Item> producedTypes() {
        return mapItems(operation.produces);
    }

    private static List<Item> mapItems(@Nullable Object rows) {
        final List<?> values = rows instanceof List ? (List<?>) rows : List.of();
        return items(values, row -> ((Map<?, ?>) row)::get);
    }

    /** One item when only a declared request content type is accepted. */
    public List<Boolean> exactContentTypes() {
        return OptionalBlock.when(!truthy(decorators.get("hasMediaRangeConsumes")));
    }

    /** One item when a declared request content type is a media range. */
    public List<Boolean> rangedContentTypes() {
        return when("hasMediaRangeConsumes");
    }

    /** The prefixes of the declared media ranges, each with the separator that follows it. */
    public List<Item> mediaRangePrefixes() {
        return mapItems(decorators.get("mediaRangePrefixes"));
    }

    /** The one request content type, when the caller does not choose it. */
    public List<String> fixedContentTypes() {
        return OptionalBlock.of(truthy(decorators.get("hasMultipleConsumes"))
                ? null
                : Objects.toString(decorators.get("effectiveConsumes"), ""));
    }

    /** One item when the request has neither a body nor form fields. */
    public List<Boolean> bodylessRequests() {
        return OptionalBlock.when(!operation.getHasFormParams() && operation.bodyParam == null);
    }

    /** The name of the body argument, when the request has one and no form fields. */
    public List<String> bodyRequests() {
        return OptionalBlock.of(
                operation.getHasFormParams() || operation.bodyParam == null ? null : operation.bodyParam.paramName);
    }

    /** One item when the request body is always the form fields. */
    public List<Boolean> formRequests() {
        return OptionalBlock.when(operation.getHasFormParams() && !truthy(decorators.get("hasMultipleConsumes")));
    }

    /** One item when the caller chooses between the form fields and a raw binary body. */
    public List<Boolean> formOrBinaryRequests() {
        return OptionalBlock.when(operation.getHasFormParams() && truthy(decorators.get("hasMultipleConsumes")));
    }

    /** The binary form fields, each with the way its options value is reached. */
    public List<Map<String, Object>> binaryFields() {
        final List<Map<String, Object>> fields = new ArrayList<>();
        for (final CodegenParameter p : operation.formParams) {
            if (p.isBinary) {
                final DecidedParameter decided = (DecidedParameter) Objects.requireNonNull(
                        p.vendorExtensions.get("decided"));
                fields.add(Map.of(
                        "name", p.paramName,
                        "optionsMember", Boolean.TRUE.equals(decided.optionsMayBeAbsent()) ? "options?." : "options."));
            }
        }
        return fields;
    }

    private boolean urlPaged() {
        final Object pagination = decorators.get("pagination");
        return pagination instanceof Map && truthy(((Map<?, ?>) pagination).get("isUrlPaged"));
    }

    /** One item when the request goes to the path of the operation. */
    public List<Boolean> plainRequests() {
        return OptionalBlock.when(!urlPaged());
    }

    /** One item when the request may go to the URL a page named. */
    public List<Boolean> pageRequests() {
        return OptionalBlock.when(urlPaged());
    }

    private List<Boolean> auths(boolean printed) {
        return OptionalBlock.when(printed);
    }

    /** One item when the operation is declared to send no credentials. */
    public List<Boolean> noAuths() {
        return auths(!truthy(decorators.get("hasSecuritySchemes")) && truthy(decorators.get("securityNone")));
    }

    /** One item when the operation says nothing about credentials. */
    public List<Boolean> nilAuths() {
        return auths(!truthy(decorators.get("hasSecuritySchemes")) && !truthy(decorators.get("securityNone")));
    }

    /** The scheme names as literals, when any one of them authenticates the operation. */
    public List<String> schemeAuths() {
        return OptionalBlock.of(truthy(decorators.get("hasSecuritySchemes")) && !truthy(decorators.get("hasAllOfGroup"))
                ? schemeIds(decorators.get("securitySchemeOrder"))
                : null);
    }

    /** The requirement alternatives, when one of them needs several schemes together. */
    public List<Map<String, Object>> requirementAuths() {
        if (!truthy(decorators.get("hasSecuritySchemes")) || !truthy(decorators.get("hasAllOfGroup"))) {
            return List.of();
        }
        final List<Map<String, Object>> alternatives = new ArrayList<>();
        final List<?> rows = listOf(decorators.get("securityAlternatives"));
        for (int i = 0; i < rows.size(); i++) {
            alternatives.add(Map.of(
                    "ids", schemeIds(((Map<?, ?>) rows.get(i)).get("schemeIds")),
                    "separator", i == rows.size() - 1 ? "" : SEPARATOR));
        }
        return List.of(Map.of("alternatives", alternatives));
    }

    private static List<?> listOf(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static String schemeIds(@Nullable Object value) {
        return listOf(value).stream()
                .map(row -> "\"" + ((Map<?, ?>) row).get("schemeId") + "\"")
                .collect(Collectors.joining(SEPARATOR));
    }

    /** The operation id as the inside of a string literal. */
    public String operationIdLiteral() {
        return BetterSwiftCodegen.escapeSwiftString(
                operation.operationIdOriginal == null || operation.operationIdOriginal.isEmpty()
                        ? operation.operationId
                        : operation.operationIdOriginal);
    }

    /** The path template as the inside of a string literal. */
    public String pathLiteral() {
        return BetterSwiftCodegen.escapeSwiftString(Objects.toString(operation.path, ""));
    }

    /** One item when the request body is sent as raw bytes. */
    public List<Boolean> rawBodies() {
        return OptionalBlock.when(operation.bodyParam != null && operation.bodyParam.isBinary);
    }

    /** How a field of the options argument is reached, when the signature has the argument. */
    public List<Map<String, Object>> optionsArguments() {
        return truthy(decorators.get("hasOptionsObject")) ? List.of(Map.of("optionsMember", optionsMember())) : List.of();
    }

    /** How a field of the options argument is reached. */
    public String optionsMember() {
        return truthy(decorators.get("optionsParamRequired")) ? "options." : "options?.";
    }

    /** One item when some error response has a schema. */
    public List<Boolean> errorSchemaBlocks() {
        return when("hasErrorSchemaResponses");
    }

    /** The error responses that have a schema, each with what follows it in the dictionary. */
    public List<Map<String, Object>> errorSchemas() {
        final List<Map<String, Object>> schemas = new ArrayList<>();
        for (final Object row : listOf(decorators.get("errorSchemaResponses"))) {
            final Map<?, ?> values = (Map<?, ?>) row;
            schemas.add(Map.of(
                    "status", Objects.toString(values.get("status"), ""),
                    "schemaClassName", Objects.toString(values.get("schemaClassName"), ""),
                    "lineSeparator", truthy(values.get("isLast")) ? "" : ","));
        }
        return schemas;
    }

    static <T> List<Item> items(List<T> values, Function<T, Function<String, Object>> reader) {
        final List<Item> items = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            items.add(new Item(reader.apply(values.get(i)), i == values.size() - 1 ? "" : SEPARATOR));
        }
        return items;
    }

    /** One entry of a printed list: the entries of the value it wraps, and the separator after it. */
    public static final class Item implements Mustache.CustomContext {

        private final Function<String, Object> values;
        private final String separator;

        Item(Function<String, Object> values, String separator) {
            this.values = values;
            this.separator = separator;
        }

        @Override
        @Nullable
        public Object get(String name) {
            return "separator".equals(name) ? separator : values.apply(name);
        }
    }
}

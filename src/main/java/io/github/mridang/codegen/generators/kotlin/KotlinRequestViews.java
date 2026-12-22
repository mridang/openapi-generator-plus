package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * Prepares what the logicless Kotlin request prelude prints: the checks of the required values and,
 * per parameter, which lines write it into the path, the query, the headers, the cookies or the form
 * body. The lines themselves are in the templates.
 */
final class KotlinRequestViews {

    private KotlinRequestViews() {}

    /**
     * The view of the request of one operation.
     *
     * @param op the operation, after its parameters carry their decisions and option reads
     * @param classname the API class the operation is declared in
     * @return the lists the prelude loops over, by name
     */
    static Map<String, Object> of(CodegenOperation op, String classname) {
        final String call = classname + "." + op.operationId;
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("checks", checks(op, call));
        final List<Map<String, Object>> path = List.of(Map.of("path", op.path == null ? "" : op.path));
        out.put("fixedPaths", op.pathParams.isEmpty() ? path : List.of());
        out.put("templatedPaths", op.pathParams.isEmpty() ? List.of() : path);
        out.put("paths", map(op.pathParams, KotlinRequestViews::path));
        out.put("queries", map(op.queryParams, KotlinRequestViews::query));
        out.put("headers", map(op.headerParams, KotlinRequestViews::header));
        out.put("cookies", map(op.cookieParams, KotlinRequestViews::cookie));
        out.put("forms", map(op.formParams, KotlinRequestViews::form));
        return out;
    }

    private interface View {
        Map<String, Object> of(DecidedParameter decided, CodegenParameter param);
    }

    private static List<Map<String, Object>> map(List<CodegenParameter> params, View view) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final CodegenParameter param : params) {
            out.add(view.of(decisions(param), param));
        }
        return out;
    }

    private static DecidedParameter decisions(CodegenParameter param) {
        return (DecidedParameter) Objects.requireNonNull(param.vendorExtensions.get("decided"));
    }

    private static List<Map<String, Object>> checks(CodegenOperation op, String call) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final CodegenParameter param : op.pathParams) {
            if (param.required) {
                out.add(required(decisions(param), param.paramName, "", call));
            }
        }
        if (op.bodyParam != null && op.bodyParam.required) {
            out.add(check(op.bodyParam.paramName, "", call, true, false, false));
        }
        for (final CodegenParameter param : op.queryParams) {
            if (!param.required) {
                continue;
            }
            final DecidedParameter decided = decisions(param);
            if (!decided.queryRequiredNullable()) {
                out.add(required(decided, param.paramName, "options.", call));
            } else if (decided.stringTyped()) {
                out.add(check(param.paramName, "options.", call, false, false, true));
            }
        }
        Stream.of(op.headerParams, op.formParams, op.cookieParams)
                .flatMap(List::stream)
                .filter(param -> param.required)
                .forEach(param -> out.add(required(decisions(param), param.paramName, "options.", call)));
        return out;
    }

    private static Map<String, Object> required(DecidedParameter decided, String name, String owner, String call) {
        return check(name, owner, call, true, decided.stringTyped(), false);
    }

    private static Map<String, Object> check(
            String name, String owner, String call, boolean present, boolean nonEmpty, boolean nonEmptyIfSet) {
        final Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", name);
        row.put("owner", owner);
        row.put("call", call);
        row.put("present", OptionalBlock.when(present));
        row.put("nonEmpty", OptionalBlock.when(nonEmpty));
        row.put("nonEmptyIfSet", OptionalBlock.when(nonEmptyIfSet));
        return row;
    }

    private static Map<String, Object> common(CodegenParameter param) {
        final Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", param.paramName);
        row.put("wire", String.valueOf(param.vendorExtensions.get("wireLiteral")));
        row.put("dataType", String.valueOf(param.dataType));
        row.put("style", String.valueOf(param.style));
        row.put("explode", String.valueOf(param.isExplode));
        row.put("read", String.valueOf(param.vendorExtensions.get("optionRead")));
        row.put("guards", param.required ? List.of() : List.of(Map.of(
                "probe", String.valueOf(param.vendorExtensions.get("optionProbe")))));
        return row;
    }


    private static Map<String, Object> path(DecidedParameter decided, CodegenParameter param) {
        final Map<String, Object> row = common(param);
        row.put("valueExpression", pathValue(
                decided.queryContent(),
                String.valueOf(param.vendorExtensions.get("wireLiteral")),
                param.paramName,
                String.valueOf(param.dataType),
                String.valueOf(param.style),
                String.valueOf(param.isExplode)));
        row.put("reservedOpen", reservedOpen(decided.pathAllowReserved()));
        row.put("reservedClose", reservedClose(decided.pathAllowReserved()));
        return row;
    }

    /**
     * The opening of the reserved-characters wrapper around a path value.
     *
     * @param reserved whether the path parameter allows reserved characters
     * @return the opening, or nothing
     */
    static String reservedOpen(boolean reserved) {
        return reserved ? "ValueSerializer.allowReservedInPath(" : "";
    }

    /**
     * The closing of the reserved-characters wrapper around a path value.
     *
     * @param reserved whether the path parameter allows reserved characters
     * @return the closing, or nothing
     */
    static String reservedClose(boolean reserved) {
        return reserved ? ")" : "";
    }

    private static Map<String, Object> query(DecidedParameter decided, CodegenParameter param) {
        final Map<String, Object> row = common(param);
        final String kind = queryKind(decided.query());
        if (kind.equals("emptyForNull") || kind.equals("styledAllowEmpty")) {
            row.put("guards", List.of());
        }
        for (final String name : List.of("queryString", "deepObject", "content", "emptyForNull", "styledAllowEmpty", "styled")) {
            row.put(name, OptionalBlock.when(name.equals(kind)));
        }
        final boolean joined = OptionalBlock.isSet(decided.paramCollectionFormat());
        row.put("collectionArgument", collectionArgument(joined, String.valueOf(param.collectionFormat)));
        row.put("reserved", String.valueOf(decided.allowReserved()));
        row.put("queryStrings", decided.queryStrings());
        return row;
    }

    /**
     * The collection format argument of a serializer call: the quoted format for a joined collection, null otherwise.
     *
     * @param joined whether the collection is joined into one value
     * @param collectionFormat the spec's collection format, as written
     * @return the Kotlin argument text
     */
    static String collectionArgument(boolean joined, String collectionFormat) {
        return joined ? "\"" + collectionFormat + "\"" : "null";
    }

    /**
     * The serializer call that writes a header or cookie value, as a Kotlin expression without the trailing cast.
     *
     * @param where the location the value is written to, such as header or cookie
     * @param content whether the parameter is serialized as content (a media type) rather than with a style
     * @param wire the wire name, already escaped for a string literal
     * @param read the Kotlin expression that reads the value
     * @param dataType the spec data type
     * @param style the parameter style
     * @param explode whether the parameter explodes, as the literal true or false
     * @return the expression text
     */
    static String serializedValue(
            String where, boolean content, String wire, String read, String dataType, String style, String explode) {
        if (content) {
            return "ValueSerializer.serializeContent(\"" + wire + "\", " + read + ", \"" + where + "\")";
        }
        return "ValueSerializer.serializeStyled(\"" + wire + "\", " + read + ", \"" + where + "\", \"" + dataType
                + "\", null, \"" + style + "\", " + explode + ")";
    }

    /**
     * The expression that writes a path value: the serializer call cast to a string.
     *
     * @param content whether the parameter is serialized as content (a media type) rather than with a style
     * @param wire the wire name, already escaped for a string literal
     * @param name the Kotlin name of the parameter
     * @param dataType the spec data type
     * @param style the parameter style
     * @param explode whether the parameter explodes, as the literal true or false
     * @return the expression text
     */
    static String pathValue(
            boolean content, String wire, String name, String dataType, String style, String explode) {
        return serializedValue(
                        "path", content, wire, com.samskivert.mustache.Escapers.HTML.escape(String.valueOf(name)),
                        dataType, style, explode)
                + " as String";
    }

    /**
     * The expression that writes a form value, with reserved characters allowed when the parameter asks for it.
     *
     * @param reserved whether reserved characters are allowed in the value
     * @param value the Kotlin expression that reads the value
     * @return the expression text
     */
    static String formValueExpression(boolean reserved, String value) {
        return reserved ? "ValueSerializer.maybeAllowReserved(" + value + ", true)" : value;
    }

    static String queryKind(DecidedParameter.Query query) {
        switch (query) {
            case QUERY_STRING:
                return "queryString";
            case DEEP_OBJECT:
                return "deepObject";
            case CONTENT:
                return "content";
            case REQUIRED_NULLABLE:
                return "emptyForNull";
            case STYLED_ALLOW_EMPTY:
                return "styledAllowEmpty";
            default:
                return "styled";
        }
    }

    private static Map<String, Object> header(DecidedParameter decided, CodegenParameter param) {
        final Map<String, Object> row = common(param);
        row.put("valueExpression", serializedWrite("header", decided, param));
        return row;
    }

    private static String serializedWrite(String where, DecidedParameter decided, CodegenParameter param) {
        return KotlinRequestViews.serializedValue(
                where,
                decided.queryContent(),
                String.valueOf(param.vendorExtensions.get("wireLiteral")),
                String.valueOf(param.vendorExtensions.get("optionRead")),
                String.valueOf(param.dataType),
                String.valueOf(param.style),
                String.valueOf(param.isExplode));
    }

    private static Map<String, Object> cookie(DecidedParameter decided, CodegenParameter param) {
        final Map<String, Object> row = header(decided, param);
        row.put("valueExpression", serializedWrite("cookie", decided, param));
        row.put("always", OptionalBlock.when(param.required));
        row.put("pairs", OptionalBlock.when(decided.cookieStyle()));
        row.put("validated", OptionalBlock.when(!decided.cookieStyle()));
        return row;
    }

    private static Map<String, Object> form(DecidedParameter decided, CodegenParameter param) {
        final Map<String, Object> row = common(param);
        final boolean nullableOptions = OptionalBlock.isSet(decided.optionsMayBeAbsent());
        row.put("guards", param.required ? List.of() : List.of(Map.of(
                "probe", "options" + (nullableOptions ? "?." : ".") + param.paramName)));
        row.put("indent", param.required ? "        " : "            ");
        row.put("value", (param.required || !nullableOptions ? "options." : "options!!.") + param.paramName);
        final boolean reserved = OptionalBlock.isSet(decided.formAllowReserved());
        row.put("reserved", String.valueOf(reserved));
        final boolean styled = OptionalBlock.isSet(decided.formStyled());
        final boolean encoded = !styled && OptionalBlock.isSet(decided.partEncoded());
        row.put("styled", OptionalBlock.when(styled));
        row.put("encoded", OptionalBlock.when(encoded));
        row.put("plain", OptionalBlock.when(!styled && !encoded));
        final String access = param.required || !nullableOptions ? "options." : "options!!.";
        row.put("valueExpression", formValueExpression(reserved, access + param.paramName));
        row.put("typeExpression", typeExpression(param, decided, access));
        row.put("headersExpression", headersExpression(param, decided, access));
        final Object nested = decided.partNested();
        row.put("nestedArguments", nested == null ? List.of() : List.of(BetterKotlinCodegen.nestedExpression(nested)));
        return row;
    }

    /** The Content-Type of a part: the caller's pick among the types its encoding lists (D297), or the declared one. */
    private static String typeExpression(
            final CodegenParameter part, final DecidedParameter decided, final String access) {
        final DecidedParameter option = decided.partTypeOption();
        if (option == null) {
            final Object contentType = decided.partContentType();
            return OptionalBlock.isSet(contentType)
                    ? "\"" + BetterKotlinCodegen.escapeKotlinString(String.valueOf(contentType)) + "\"" : "null";
        }
        final StringBuilder allowed = new StringBuilder();
        for (final String type : decided.partChoices()) {
            allowed.append(allowed.length() == 0 ? "" : ", ").append('"')
                    .append(BetterKotlinCodegen.escapeKotlinString(type)).append('"');
        }
        return "ValueSerializer.partContentType(\"" + BetterKotlinCodegen.escapeKotlinString(part.baseName) + "\", "
                + access + option.getterName() + ", listOf(" + allowed + "))";
    }

    /** The headers of a part: those the document fixes, then those the caller supplies (D298). */
    private static String headersExpression(
            final CodegenParameter part, final DecidedParameter decided, final String access) {
        final StringBuilder fixed = new StringBuilder("linkedMapOf(");
        for (final Map<String, Object> header : partHeaders(decided.partHeaders())) {
            fixed.append(header.get("separator")).append('"').append(header.get("name")).append("\" to \"")
                    .append(header.get("value")).append('"');
        }
        fixed.append(')');
        final List<DecidedParameter.PartHeaderOption> supplied = decided.partHeaderOptions();
        if (supplied.isEmpty()) {
            return fixed.toString();
        }
        final StringBuilder out = new StringBuilder("ValueSerializer.partHeaders(\"")
                .append(BetterKotlinCodegen.escapeKotlinString(part.baseName)).append("\", ").append(fixed);
        for (final DecidedParameter.PartHeaderOption header : supplied) {
            out.append(", \"").append(BetterKotlinCodegen.escapeKotlinString(header.name())).append("\" to ")
                    .append(access).append(header.option().getterName());
        }
        return out.append(')').toString();
    }

    static List<Map<String, Object>> partHeaders(@Nullable Object headers) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (headers instanceof List) {
            for (final Object item : (List<?>) headers) {
                final Map<?, ?> header = (Map<?, ?>) item;
                out.add(Map.of(
                        "separator", out.isEmpty() ? "" : ", ",
                        "name", BetterKotlinCodegen.escapeKotlinString(String.valueOf(header.get("name"))),
                        "value", BetterKotlinCodegen.escapeKotlinString(String.valueOf(header.get("value")))));
            }
        }
        return out;
    }
}

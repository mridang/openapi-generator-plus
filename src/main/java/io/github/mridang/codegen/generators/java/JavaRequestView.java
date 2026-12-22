package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * The lists the logicless Java templates loop over to put the parameters of one operation on a
 * request, read as {@code vendorExtensions.javaRequest}. Each parameter comes as one item that holds
 * it under the name of the case that prints it, so the parameters keep their order.
 */
public final class JavaRequestView {

    /** The key the view is kept under in the vendor extensions. */
    static final String KEY = "javaRequest";

    private final CodegenOperation operation;

    JavaRequestView(CodegenOperation operation) {
        this.operation = operation;
    }

    private static DecidedParameter decided(CodegenParameter parameter) {
        return (DecidedParameter) Objects.requireNonNull(parameter.vendorExtensions.get("decided"));
    }

    private static List<Map<String, Object>> cases(
            @Nullable List<CodegenParameter> parameters, Function<CodegenParameter, String> kind) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (parameters != null) {
            for (final CodegenParameter parameter : parameters) {
                out.add(Map.of(kind.apply(parameter), List.of(parameter)));
            }
        }
        return out;
    }

    private static List<CodegenParameter> required(@Nullable List<CodegenParameter> parameters) {
        final List<CodegenParameter> out = new ArrayList<>();
        if (parameters != null) {
            parameters.stream().filter(p -> p.required).forEach(out::add);
        }
        return out;
    }

    private static String check(CodegenParameter parameter) {
        return decided(parameter).stringTyped() ? "stringCheck" : "plainCheck";
    }

    /** The required path parameters, each under the check that refuses it. */
    public List<Map<String, Object>> pathChecks() {
        return cases(required(operation.pathParams), JavaRequestView::check);
    }

    /** The request body, when it is required. */
    public List<CodegenParameter> bodyChecks() {
        return operation.bodyParam != null && operation.bodyParam.required
                ? List.of(operation.bodyParam)
                : List.of();
    }

    /** The required query parameters, each under the check that refuses it. */
    public List<Map<String, Object>> queryChecks() {
        return cases(required(operation.queryParams), p -> {
            if (!decided(p).queryRequiredNullable()) {
                return check(p);
            }
            return decided(p).stringTyped() ? "nullableStringCheck" : "nullableCheck";
        });
    }

    /** The required header parameters, each under the check that refuses it. */
    public List<Map<String, Object>> headerChecks() {
        return cases(required(operation.headerParams), JavaRequestView::check);
    }

    /** The required form fields, each under the check that refuses it. */
    public List<Map<String, Object>> formChecks() {
        return cases(required(operation.formParams), JavaRequestView::check);
    }

    /** The required cookie parameters, each under the check that refuses it. */
    public List<Map<String, Object>> cookieChecks() {
        return cases(required(operation.cookieParams), JavaRequestView::check);
    }

    /** The assignment of the path to its template when the path has no parameters, or nothing otherwise. */
    public String literalPathAssignment() {
        return literalPath() ? " = \"" + urlTemplate() + "\";" : "";
    }

    private boolean literalPath() {
        return operation.pathParams == null || operation.pathParams.isEmpty();
    }

    private String urlTemplate() {
        return ((DecidedOperationView) Objects.requireNonNull(operation.vendorExtensions.get("decided")))
                .opUrlTemplate();
    }

    /** One item when the path template has parameters to fill in. */
    public boolean templatedPath() {
        return operation.pathParams != null && !operation.pathParams.isEmpty();
    }

    /** The path parameters, each under the way its value is written into the path, with its placeholder. */
    public List<Map<String, Object>> pathValues() {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (operation.pathParams != null) {
            for (final CodegenParameter p : operation.pathParams) {
                final String kind;
                if (decided(p).queryContent()) {
                    kind = "contentValue";
                } else {
                    kind = decided(p).pathAllowReserved() ? "reservedValue" : "styledValue";
                }
                out.add(Map.of(kind, List.of(p),
                        "pathPlaceholder", "\"{\" + " + wireLiteral(p) + " + \"}\""));
            }
        }
        return out;
    }

    /** The wire name of a parameter as a quoted Java literal, as the templates print it. */
    private static String wireLiteral(CodegenParameter parameter) {
        return "\"" + Objects.toString(parameter.vendorExtensions.get("wireLiteral"), "") + "\"";
    }

    /** The query parameters, each under the way it is put on the query. */
    public List<Map<String, Object>> queryValues() {
        return cases(operation.queryParams, p -> {
            final DecidedParameter d = decided(p);
            final String format = d.paramCollectionFormat();
            final String suffix = format == null || format.isEmpty() ? "" : "Formatted";
            if (d.queryString()) {
                return "queryStringValue";
            }
            if (d.queryDeepObject()) {
                return "deepObjectQuery";
            }
            if (d.queryContent()) {
                return "contentQuery";
            }
            if (d.queryRequiredNullable()) {
                return "nullableQuery" + suffix;
            }
            if (d.queryStyledAllowEmpty() || d.queryStyled()) {
                return "styledQuery" + suffix;
            }
            return "unsent";
        });
    }

    /** The header parameters, each under the way its value is written. */
    public List<Map<String, Object>> headerValues() {
        return cases(operation.headerParams, p -> decided(p).queryContent() ? "contentHeader" : "styledHeader");
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(operation, this);
    }


    /**
     * The cookie parameters, each under the way its value is written, with the names of the variables
     * the block declares and the {@code name=value} pair it adds to the Cookie header.
     */
    public List<Map<String, Object>> cookieValues() {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (operation.cookieParams != null) {
            for (final CodegenParameter p : operation.cookieParams) {
                final String kind;
                if (decided(p).cookieStyle()) {
                    kind = "styleCookie";
                } else {
                    kind = decided(p).queryContent() ? "contentCookie" : "styledCookie";
                }
                final String name = p.paramName;
                out.add(Map.of(kind, List.of(p),
                        "cookiePairsName", name + "CookiePairs",
                        "cookieValueName", name + "CookieValue",
                        "cookieAssignment", "\"" + Objects.toString(p.vendorExtensions.get("wireLiteral"), "")
                                + "=\" + " + name + "CookieValue"));
            }
        }
        return out;
    }

    /** One item when the operation has form fields. */
    public boolean formFlag() {
        return operation.getHasFormParams();
    }


    /** The form fields, each under the way it is put into the form, with the literals of an encoded part. */
    public List<Map<String, Object>> formValues() {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (operation.formParams == null) {
            return out;
        }
        for (final CodegenParameter p : operation.formParams) {
            final DecidedParameter d = decided(p);
            final String kind;
            final Map<String, Object> item = new HashMap<>();
            if (OptionalBlock.isSet(d.formStyled())) {
                kind = "StyledField";
            } else if (OptionalBlock.isSet(d.partEncoded())) {
                kind = OptionalBlock.isSet(d.partContentType()) ? "TypedPart" : "UntypedPart";
                final Object param = p.vendorExtensions.get("param");
                item.put("partContentTypeLiteral", JavaModelDescriptor.DESCRIPTOR.stringBody(
                        param instanceof Map ? Objects.toString(((Map<?, ?>) param).get("partContentType"), "") : ""));
                item.put("partTypeExpression", typeExpression(p, d));
                item.put("partHeadersExpression", headersExpression(p, d));
                item.put("partNestedLiteral", JavaOperationView.nestedExpression(d.partNested()));
            } else {
                kind = OptionalBlock.isSet(d.formAllowReserved()) ? "ReservedField" : "PlainField";
            }
            item.put((p.required ? "required" : "optional") + kind, List.of(p));
            out.add(item);
        }
        return out;
    }

    /** The content type of a part: the choice the caller made among those the encoding lists, or none. */
    private static String typeExpression(final CodegenParameter part, final DecidedParameter decided) {
        final DecidedParameter option = decided.partTypeOption();
        if (option == null) {
            return "null";
        }
        final StringBuilder allowed = new StringBuilder();
        for (final String type : decided.partChoices()) {
            allowed.append(allowed.length() == 0 ? "" : ", ").append('"')
                    .append(JavaModelDescriptor.DESCRIPTOR.stringBody(type)).append('"');
        }
        return "ValueSerializer.partContentType(\"" + JavaModelDescriptor.DESCRIPTOR.stringBody(part.baseName)
                + "\", options." + option.getterName() + "(), java.util.List.of(" + allowed + "))";
    }

    /** The headers of a part: those the document fixes, then those the caller supplies. */
    private static String headersExpression(final CodegenParameter part, final DecidedParameter decided) {
        final StringBuilder fixed = new StringBuilder("java.util.List.of(");
        for (final Map<String, String> header : headerLiterals(decided.partHeaders())) {
            fixed.append(header.get("lead")).append("java.util.Map.entry(\"").append(header.get("name"))
                    .append("\", \"").append(header.get("value")).append("\")");
        }
        fixed.append(')');
        final List<DecidedParameter.PartHeaderOption> supplied = decided.partHeaderOptions();
        if (supplied.isEmpty()) {
            return fixed.toString();
        }
        final StringBuilder out = new StringBuilder("ValueSerializer.partHeaders(\"")
                .append(JavaModelDescriptor.DESCRIPTOR.stringBody(part.baseName)).append("\", ").append(fixed);
        for (final DecidedParameter.PartHeaderOption header : supplied) {
            out.append(", ValueSerializer.partHeader(\"").append(JavaModelDescriptor.DESCRIPTOR.stringBody(header.name()))
                    .append("\", options.").append(header.option().getterName()).append("())");
        }
        return out.append(')').toString();
    }

    private static List<Map<String, String>> headerLiterals(@Nullable Object headers) {
        final List<Map<String, String>> out = new ArrayList<>();
        if (headers instanceof List) {
            for (final Object row : (List<?>) headers) {
                final Map<?, ?> header = (Map<?, ?>) row;
                out.add(Map.of("lead", out.isEmpty() ? "" : ", ",
                        "name", JavaModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(header.get("name"), "")),
                        "value", JavaModelDescriptor.DESCRIPTOR.stringBody(Objects.toString(header.get("value"), ""))));
            }
        }
        return out;
    }
}

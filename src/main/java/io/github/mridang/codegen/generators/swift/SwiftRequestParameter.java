package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenParameter;

/**
 * How one parameter is written into its request, decided for the logicless request templates. The
 * statements are in the partials; this class says which of them a parameter takes and holds the
 * values they print. Every choice is a list of no items or one.
 */
public final class SwiftRequestParameter {

    private final CodegenParameter parameter;
    private final String operationLabel;
    private final boolean checksOptions;

    /**
     * @param parameter the parameter
     * @param checksOptions whether the operation's options argument must be passed, so that a required
     *     field of it is checked
     */
    SwiftRequestParameter(CodegenParameter parameter, boolean checksOptions, String operationLabel) {
        this.parameter = parameter;
        this.checksOptions = checksOptions;
        this.operationLabel = operationLabel;
    }

    private DecidedParameter decided() {
        return (DecidedParameter) Objects.requireNonNull(parameter.vendorExtensions.get("decided"));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private boolean content() {
        return Boolean.TRUE.equals(parameter.vendorExtensions.get("swiftContent"));
    }

    private boolean optionsRequired() {
        return Boolean.TRUE.equals(decided().paramOptionsRequired());
    }

    private boolean mayBeAbsent() {
        return Boolean.TRUE.equals(decided().optionsMayBeAbsent());
    }

    private boolean direct() {
        return optionsRequired() && parameter.required;
    }

    /** The name of the argument or options field. */
    public String name() {
        return parameter.paramName;
    }

    /** The name of the parameter on the wire, as the inside of a string literal. */
    public String wire() {
        return Objects.toString(parameter.vendorExtensions.get("wireLiteral"), "");
    }

    /** The name a message gives the parameter, as the inside of a string literal. */
    public String missingName() {
        return Objects.toString(parameter.vendorExtensions.get("missingName"), "");
    }

    /** The refusal of a call without the parameter, as the inside of a string literal. */
    public String missingMessage() {
        return Objects.toString(parameter.vendorExtensions.get("missingMessage"), "");
    }

    /** The declared serialization style, empty when there is none. */
    public String style() {
        return Objects.toString(parameter.style, "");
    }

    /** Whether items are serialized separately. */
    public boolean explode() {
        return parameter.isExplode;
    }

    /** The collection format, empty when there is none. */
    public String collectionFormat() {
        return Objects.toString(parameter.collectionFormat, "");
    }

    /** The type the value serializer is told. */
    public String schemaType() {
        return decided().schemaTag();
    }

    /** The declared type of the parameter. */
    public String dataType() {
        return parameter.dataType;
    }

    /** Whether reserved characters are left as they are. */
    public boolean allowReserved() {
        return decided().allowReserved();
    }

    /** The variable that holds the value where it is written. */
    public String value() {
        return direct() ? "options." + parameter.paramName : "val";
    }

    /** The check of a required text or date path value, when the parameter is one. */
    public List<String> pathGuardLines() {
        return parameter.required && (parameter.isString || parameter.isDate)
                ? List.of("try ValueSerializer.requirePathParam(\"" + missingName() + "\", " + name()
                        + ", operation: \"" + operationLabel + "\")")
                : List.of();
    }

    /** The condition of each emptiness check: a nullable value is refused only when it is empty text. */
    public String emptyGuardCondition() {
        return emptyGuardCondition(decided().queryRequiredNullable(), parameter.paramName);
    }

    static String emptyGuardCondition(boolean nullable, String name) {
        return nullable ? "options." + name + "?.isEmpty != true" : "!options." + name + ".isEmpty";
    }

    /** One item for each emptiness check of a required options value. */
    public List<Boolean> emptyGuards() {
        final boolean checked = checksOptions && parameter.required;
        final int count = (checked && Boolean.TRUE.equals(decided().emptyTextGuard()) ? 1 : 0)
                + (checked && parameter.isDate ? 1 : 0);
        return java.util.Collections.nCopies(count, true);
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided(), this);
    }



    /** The expression of a path value declared with content, which is serialized as a document. */
    public List<String> contentPathValues() {
        return OptionalBlock.of(content()
                ? "ValueSerializer.encodeStyledPathValue(try ObjectSerializer.serialize(" + name() + "))" : null);
    }

    /** The statement that sets a header declared with content, which is serialized as a document. */
    public List<String> contentHeaderLines() {
        return OptionalBlock.of(content()
                ? "headerParams[\"" + wire() + "\"] = try ObjectSerializer.serialize(" + value() + ")" : null);
    }

    /** One item when the value is serialized with its style. */
    public List<Boolean> styledValues() {
        return when(!content());
    }

    /** The call that keeps the reserved characters of a path value, written before the value; nothing otherwise. */
    public String reservedValueOpen() {
        return decided().pathAllowReserved() ? "ValueSerializer.allowReservedInPath(" : "";
    }

    /** The closing parenthesis of the call that keeps the reserved characters of a path value; nothing otherwise. */
    public String reservedValueClose() {
        return decided().pathAllowReserved() ? ")" : "";
    }



    private boolean plainQuery() {
        return !decided().queryRequiredNullable();
    }

    /** One item when the query value is read from options that may be absent. */
    public boolean absentOptionsQueries() {
        return plainQuery() && !optionsRequired();
    }

    /** One item when the query value is read from required options and is itself required. */
    public boolean requiredQueries() {
        return plainQuery() && direct();
    }

    /** One item when the query value is an optional field of required options. */
    public boolean optionalQueries() {
        return plainQuery() && optionsRequired() && !parameter.required;
    }

    /** One item when the query value is written as a deep object. */
    public List<Boolean> deepObjectQueries() {
        return when(plainQuery() && decided().queryDeepObject());
    }

    /** One item when the query value is the whole query. */
    public List<Object> queryStrings() {
        return decided().queryStrings();
    }

    /** One item when the query value is written as a document. */
    public List<Boolean> contentQueries() {
        return when(plainQuery() && !decided().queryDeepObject()
                && decided().queryContent());
    }

    /** One item when the query value is written with its style. */
    public List<Boolean> styledQueries() {
        return when(plainQuery() && !decided().queryDeepObject()
                && !decided().queryContent() && !decided().queryString());
    }

    /** One item when a header or cookie is written without unwrapping anything. */
    public boolean directWrites() {
        return direct();
    }

    /** One item when a header or cookie is an optional field of required options. */
    public List<Boolean> optionalWrites() {
        return when(!direct() && optionsRequired());
    }

    /** One item when a header or cookie is read from options that may be absent. */
    public boolean absentOptionsWrites() {
        return !optionsRequired();
    }

    /** One item when a cookie parameter is written as its style says. */
    public List<Boolean> cookieStyleBlocks() {
        return when(decided().cookieStyle());
    }

    /** One item when a cookie parameter is checked as the cookie octet set. */
    public List<Boolean> plainCookieBlocks() {
        return when(!decided().cookieStyle());
    }

    public List<String> contentCookieLines() {
        return !decided().cookieStyle() && content()
                ? List.of("let " + name() + "CookieValue = ValueSerializer.encodeCookieValue(try ObjectSerializer.serialize("
                        + value() + "))")
                : List.of();
    }

    /** One item when a cookie is written as one styled value. */
    public List<Boolean> styledCookies() {
        return when(!decided().cookieStyle() && !content());
    }


    /** The variable that holds a form field where it is written. */
    public String formValue() {
        return parameter.required ? "options." + parameter.paramName : "val";
    }

    /**
     * The expression that writes a form field: the serializer calls its style, reserved characters and
     * part encoding choose, around the value, or the value itself when none of them applies.
     */
    public String formValueExpression() {
        final String value = formValue();
        final boolean encoded = decided().partEncoded();
        final boolean reserved = decided().formAllowReserved();
        final StringBuilder out = new StringBuilder();
        if (encoded) {
            out.append("ValueSerializer.encodedPart(");
        }
        if (reserved) {
            out.append("ValueSerializer.maybeAllowReserved(");
        }
        if (decided().formStyled()) {
            out.append("ValueSerializer.serializeStyled(\"").append(wire()).append("\", value: ").append(value)
                    .append(", location: \"query\", schemaType: \"").append(schemaType()).append("\", collectionFormat: \"\", style: \"")
                    .append(style()).append("\", explode: ").append(explode()).append(')');
        }
        if (dateFields()) {
            out.append("ValueSerializer.calendarDateValue(").append(value).append(", schemaType: \"date\")");
        }
        if (plainFieldsFlag()) {
            out.append(value);
        }
        if (reserved) {
            out.append(", allowReserved: true)");
        }
        if (encoded) {
            out.append(", contentType: ");
            if (checkedPartsFlag()) {
                out.append(checkedContentType());
            }
            if (uncheckedParts()) {
                for (final Object type : partContentTypes()) {
                    out.append('"').append(type).append('"');
                }
                if (untypedParts()) {
                    out.append("nil");
                }
            }
            out.append(", headers: ");
            if (checkedPartsFlag()) {
                out.append(checkedHeaders());
            }
            if (uncheckedParts()) {
                out.append('[');
                for (final SwiftOperationView.Item header : partHeaders()) {
                    out.append("(name: \"").append(header.get("name")).append("\", value: \"")
                            .append(header.get("value")).append("\")").append(header.get("separator"));
                }
                out.append(']');
            }
            out.append(nestedArgument()).append(')');
        }
        return out.toString();
    }

    /** One item when a form field is written without unwrapping anything. */
    public boolean directFields() {
        return parameter.required && !mayBeAbsent();
    }

    /** One item when a required form field is read from options that may be absent. */
    public boolean requiredAbsentFields() {
        return parameter.required && mayBeAbsent();
    }

    /** One item when an optional form field is a field of required options. */
    public List<Boolean> optionalFields() {
        return when(!parameter.required && !mayBeAbsent());
    }

    /** One item when an optional form field is read from options that may be absent. */
    public boolean optionalAbsentFields() {
        return !parameter.required && mayBeAbsent();
    }


    /** One item when a form field is a calendar date. */
    public boolean dateFields() {
        return !decided().formStyled() && parameter.isDate;
    }

    /** One item when a form field is passed on as it is. */
    public boolean plainFieldsFlag() {
        return !decided().formStyled() && !parameter.isDate;
    }



    /** The declared content type of the part, when it has one. */
    public List<Object> partContentTypes() {
        return OptionalBlock.of(declaredPartContentType());
    }

    /** The nested argument of the part's encoding (OpenAPI 3.2, #69), or nothing when it has no nested encoding. */
    public String nestedArgument() {
        final Object nested = decided().partNested();
        return nested == null ? "" : ", nested: " + SwiftOperationView.nestedExpression(nested);
    }

    /** One item when the part declares no content type. */
    public boolean untypedParts() {
        return declaredPartContentType() == null;
    }

    @Nullable
    private Object declaredPartContentType() {
        final Object type = decided().partContentType();
        return type == null || Boolean.FALSE.equals(type) || "".equals(type) ? null : type;
    }

    /** The declared headers of the part, each with the separator that follows it. */
    public List<SwiftOperationView.Item> partHeaders() {
        final Object headers = decided().partHeaders();
        final List<?> rows = headers instanceof List ? (List<?>) headers : List.of();
        return SwiftOperationView.items(rows, row -> ((Map<?, ?>) row)::get);
    }

    /** One item when the part takes a chosen content type or supplied headers (D297, D298), so they are checked. */
    public boolean checkedPartsFlag() {
        return checked();
    }

    /** One item when the part is written as before the options (D297, D298). */
    public boolean uncheckedParts() {
        return !checked();
    }

    private boolean checked() {
        return partTypeOption() != null || !partSuppliedHeaders().isEmpty();
    }

    /** The Options field that carries the content type chosen for the part (D297), or null when there is no choice. */
    @Nullable
    private CodegenParameter partTypeOption() {
        final Object option = parameter.vendorExtensions.get("partTypeOption");
        return option instanceof CodegenParameter codegenParameter ? codegenParameter : null;
    }

    /** The headers the caller supplies (D298): each row holds the header name and the Options field of its value. */
    private List<Map<?, ?>> partSuppliedHeaders() {
        final Object rows = parameter.vendorExtensions.get("partHeaderOptions");
        final List<Map<?, ?>> out = new java.util.ArrayList<>();
        if (rows instanceof List) {
            for (final Object row : (List<?>) rows) {
                out.add((Map<?, ?>) row);
            }
        }
        return out;
    }

    /** The content type argument of a checked part: the caller's choice, checked against the listed types (D297). */
    public String checkedContentType() {
        final CodegenParameter option = partTypeOption();
        if (option == null) {
            final Object declared = declaredPartContentType();
            return declared == null ? "nil" : "\"" + declared + "\"";
        }
        final StringBuilder allowed = new StringBuilder();
        for (final String type : decided().partChoices()) {
            allowed.append(allowed.length() == 0 ? "" : ", ").append('"').append(SwiftModelDescriptor.DESCRIPTOR.stringBody(type)).append('"');
        }
        return "try ValueSerializer.partContentType(\"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(parameter.baseName) + "\", chosen: options."
                + option.paramName + ", allowed: [" + allowed + "])";
    }

    /** The headers argument of a checked part: the fixed headers, then those the caller supplies (D298). */
    public String checkedHeaders() {
        final StringBuilder fixed = new StringBuilder();
        final Object headers = decided().partHeaders();
        if (headers instanceof List) {
            for (final Object row : (List<?>) headers) {
                final Map<?, ?> header = (Map<?, ?>) row;
                final String value = "\"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "\"";
                fixed.append(fixed.length() == 0 ? "" : ", ").append(tuple(String.valueOf(header.get("name")), value));
            }
        }
        final StringBuilder supplied = new StringBuilder();
        for (final Map<?, ?> row : partSuppliedHeaders()) {
            final CodegenParameter option = (CodegenParameter) Objects.requireNonNull(row.get("param"));
            supplied.append(supplied.length() == 0 ? "" : ", ").append(tuple(
                    String.valueOf(row.get("name")), "options." + option.paramName));
        }
        return "try ValueSerializer.partHeaders(\"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(parameter.baseName) + "\", fixed: [" + fixed
                + "], supplied: [" + supplied + "])";
    }

    private static String tuple(String name, String value) {
        return "(name: \"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(name) + "\", value: " + value + ")";
    }
}

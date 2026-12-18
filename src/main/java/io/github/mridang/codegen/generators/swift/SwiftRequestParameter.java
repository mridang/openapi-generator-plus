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
    private final boolean checksOptions;

    /**
     * @param parameter the parameter
     * @param checksOptions whether the operation's options argument must be passed, so that a required
     *     field of it is checked
     */
    SwiftRequestParameter(CodegenParameter parameter, boolean checksOptions) {
        this.parameter = parameter;
        this.checksOptions = checksOptions;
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
        return parameter.isDate ? "date" : parameter.dataType;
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

    /** The extra indentation of the statements that write the value. */
    public String indent() {
        return direct() ? "" : "    ";
    }

    /** One item when a required text path value is checked. */
    public List<Boolean> textPathGuards() {
        return when(parameter.required && parameter.isString);
    }

    /** One item when a required date path value is checked. */
    public List<Boolean> datePathGuards() {
        return when(parameter.required && parameter.isDate);
    }

    /** One item for each emptiness check of a required options value. */
    public List<Boolean> emptyGuards() {
        final boolean checked = checksOptions && parameter.required;
        final int count = (checked && Boolean.TRUE.equals(decided().emptyTextGuard()) ? 1 : 0)
                + (checked && parameter.isDate ? 1 : 0);
        return java.util.Collections.nCopies(count, true);
    }

    /** One item when the checked value may be null. */
    public List<Boolean> nullableGuards() {
        return when(decided().queryRequiredNullable());
    }

    /** One item when the checked value is never null. */
    public List<Boolean> presentGuards() {
        return when(!decided().queryRequiredNullable());
    }

    /** One item when a path value declared with content is serialized as a document. */
    public List<Boolean> contentValues() {
        return when(content());
    }

    /** One item when the value is serialized with its style. */
    public List<Boolean> styledValues() {
        return when(!content());
    }

    /** One item when a path value keeps its reserved characters. */
    public List<Boolean> reservedPaths() {
        return when(decided().pathAllowReserved());
    }

    /** One item when the query parameter is required and may be null. */
    public List<Boolean> nullableQueries() {
        return when(decided().queryRequiredNullable());
    }

    private boolean plainQuery() {
        return !decided().queryRequiredNullable();
    }

    /** One item when the query value is read from options that may be absent. */
    public List<Boolean> absentOptionsQueries() {
        return when(plainQuery() && !optionsRequired());
    }

    /** One item when the query value is read from required options and is itself required. */
    public List<Boolean> requiredQueries() {
        return when(plainQuery() && direct());
    }

    /** One item when the query value is an optional field of required options. */
    public List<Boolean> optionalQueries() {
        return when(plainQuery() && optionsRequired() && !parameter.required);
    }

    /** One item when the query value may be sent empty. */
    public List<Boolean> emptyValueQueries() {
        return when(plainQuery() && parameter.isAllowEmptyValue);
    }

    /** One item when the query value is written as a deep object. */
    public List<Boolean> deepObjectQueries() {
        return when(plainQuery() && !parameter.isAllowEmptyValue && decided().queryDeepObject());
    }

    /** One item when the query value is written as a document. */
    public List<Boolean> contentQueries() {
        return when(plainQuery() && !parameter.isAllowEmptyValue && !decided().queryDeepObject()
                && decided().queryContent());
    }

    /** One item when the query value is written with its style. */
    public List<Boolean> styledQueries() {
        return when(plainQuery() && !parameter.isAllowEmptyValue && !decided().queryDeepObject()
                && !decided().queryContent());
    }

    /** One item when a header or cookie is written without unwrapping anything. */
    public List<Boolean> directWrites() {
        return when(direct());
    }

    /** One item when a header or cookie is an optional field of required options. */
    public List<Boolean> optionalWrites() {
        return when(!direct() && optionsRequired());
    }

    /** One item when a header or cookie is read from options that may be absent. */
    public List<Boolean> absentOptionsWrites() {
        return when(!optionsRequired());
    }

    /** One item when a cookie is written as the pairs of its style. */
    public List<Boolean> pairCookies() {
        return when(decided().cookieStyle());
    }

    /** One item when a cookie is written as one value declared with content. */
    public List<Boolean> contentCookies() {
        return when(!decided().cookieStyle() && content());
    }

    /** One item when a cookie is written as one styled value. */
    public List<Boolean> styledCookies() {
        return when(!decided().cookieStyle() && !content());
    }

    /** One item when a cookie is written as one checked value. */
    public List<Boolean> valueCookies() {
        return when(!decided().cookieStyle());
    }

    /** The variable that holds a form field where it is written. */
    public String formValue() {
        return parameter.required ? "options." + parameter.paramName : "val";
    }

    /** One item when a form field is written without unwrapping anything. */
    public List<Boolean> directFields() {
        return when(parameter.required && !mayBeAbsent());
    }

    /** One item when a required form field is read from options that may be absent. */
    public List<Boolean> requiredAbsentFields() {
        return when(parameter.required && mayBeAbsent());
    }

    /** One item when an optional form field is a field of required options. */
    public List<Boolean> optionalFields() {
        return when(!parameter.required && !mayBeAbsent());
    }

    /** One item when an optional form field is read from options that may be absent. */
    public List<Boolean> optionalAbsentFields() {
        return when(!parameter.required && mayBeAbsent());
    }

    /** One item when a form field is serialized with its style. */
    public List<Boolean> styledFields() {
        return when(decided().formStyled());
    }

    /** One item when a form field is a calendar date. */
    public List<Boolean> dateFields() {
        return when(!decided().formStyled() && parameter.isDate);
    }

    /** One item when a form field is passed on as it is. */
    public List<Boolean> plainFields() {
        return when(!decided().formStyled() && !parameter.isDate);
    }

    /** One item when a form field keeps its reserved characters. */
    public List<Boolean> reservedFields() {
        return when(decided().formAllowReserved());
    }

    /** One item when a form field is wrapped with the encoding of its part. */
    public List<Boolean> encodedParts() {
        return when(decided().partEncoded());
    }

    /** The declared content type of the part, when it has one. */
    public List<Object> partContentTypes() {
        return OptionalBlock.of(declaredPartContentType());
    }

    /** One item when the part carries a nested encoding (OpenAPI 3.2, #69). */
    public List<Boolean> nestedOpen() {
        return OptionalBlock.when(decided().valuePartNested() != null);
    }

    /** The Swift NestedEncoding of the part's nested encoding, or nil. */
    public String nestedLiteral() {
        return SwiftOperationView.nestedExpression(decided().valuePartNested());
    }

    /** One item when the part declares no content type. */
    public List<Boolean> untypedParts() {
        return when(declaredPartContentType() == null);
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
}

package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenParameter;

/**
 * What the logicless api templates read of one parameter, as {@code vendorExtensions.py}: which of
 * the blocks the parameter gets (each a list of no items or one) and the values printed in them. It
 * reads the parameter when a template asks, after every pass that decorates it.
 */
public final class PythonParameterView {

    private final CodegenParameter parameter;
    private final UnaryOperator<String> comment;

    PythonParameterView(CodegenParameter parameter, UnaryOperator<String> comment) {
        this.parameter = parameter;
        this.comment = comment;
    }

    /** Whether a template value counts as present: not null, false, empty text or an empty list. */
    static boolean present(@Nullable Object value) {
        if (value == null || Boolean.FALSE.equals(value)) {
            return false;
        }
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return !(value instanceof String) || !((String) value).isEmpty();
    }

    /** The named examples of a parameter or a field, each with its description made safe for a comment. */
    static List<Map<String, Object>> examplesOf(@Nullable Object examples, UnaryOperator<String> comment) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (examples instanceof List) {
            for (final Object entry : (List<?>) examples) {
                final Map<String, Object> row = new HashMap<>();
                ((Map<?, ?>) entry).forEach((key, value) -> row.put(String.valueOf(key), value));
                final Object description = row.get("description");
                row.put("pyComment", description == null ? "" : comment.apply(description.toString()));
                out.add(row);
            }
        }
        return out;
    }

    private boolean decided(Predicate<DecidedParameter> question) {
        final Object view = parameter.vendorExtensions.get("decided");
        return view instanceof DecidedParameter && question.test((DecidedParameter) view);
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    public List<Boolean> required() {
        return when(parameter.required);
    }

    public List<Boolean> stringChecks() {
        return when(parameter.isString);
    }

    public List<Boolean> deprecations() {
        return when(parameter.isDeprecated);
    }

    public List<Map<String, Object>> examples() {
        return examplesOf(parameter.vendorExtensions.get("pluralExamples"), comment);
    }

    public List<Boolean> requiredNullableChecks() {
        return when(parameter.required && decided(DecidedParameter::queryRequiredNullable));
    }

    public List<Boolean> requiredValueChecks() {
        return when(parameter.required && !decided(DecidedParameter::queryRequiredNullable));
    }

    public List<Boolean> content() {
        return when(decided(DecidedParameter::queryContent));
    }

    public List<Boolean> styledValue() {
        return when(!decided(DecidedParameter::queryContent));
    }

    public List<Boolean> pathReserved() {
        return when(!decided(DecidedParameter::queryContent) && decided(DecidedParameter::pathAllowReserved));
    }

    public List<Boolean> pathPlain() {
        return when(!decided(DecidedParameter::queryContent) && !decided(DecidedParameter::pathAllowReserved));
    }

    public List<Boolean> deepObject() {
        return when(decided(DecidedParameter::queryDeepObject));
    }

    public List<Boolean> requiredNullable() {
        return when(decided(DecidedParameter::queryRequiredNullable));
    }

    public List<Boolean> styledAllowEmpty() {
        return when(decided(DecidedParameter::queryStyledAllowEmpty));
    }

    public List<Boolean> styled() {
        return when(decided(DecidedParameter::queryStyled));
    }

    public List<Boolean> collectionFormats() {
        return when(decided(d -> present(d.valueCollectionFormat())));
    }

    public List<Boolean> noCollectionFormat() {
        return when(!decided(d -> present(d.valueCollectionFormat())));
    }

    /** Whether reserved characters stay literal. */
    public List<Boolean> reservedAllowed() {
        return when(decided(DecidedParameter::allowReserved));
    }

    public List<Boolean> reservedEncoded() {
        return when(!decided(DecidedParameter::allowReserved));
    }

    /** Whether reserved characters of the form field stay literal. */
    public List<Boolean> formReservedAllowed() {
        return when(decided(d -> present(d.valueFormAllowReserved())));
    }

    public List<Boolean> formReservedEncoded() {
        return when(!decided(d -> present(d.valueFormAllowReserved())));
    }

    public List<Boolean> cookieStyle() {
        return when(decided(DecidedParameter::cookieStyle));
    }

    public List<Boolean> cookieValue() {
        return when(!decided(DecidedParameter::cookieStyle));
    }

    public List<Boolean> formStyled() {
        return when(decided(d -> present(d.valueFormStyled())));
    }

    public List<Boolean> formField() {
        return when(!decided(d -> present(d.valueFormStyled())));
    }

    public List<Boolean> partEncoded() {
        return when(decided(d -> present(d.valuePartEncoded())));
    }

    public List<Boolean> formReservedValue() {
        return when(decided(d -> present(d.valueFormAllowReserved())));
    }

    public List<Boolean> formPlainValue() {
        return when(!decided(d -> present(d.valueFormAllowReserved())));
    }

    public List<Boolean> partTyped() {
        return when(decided(d -> present(d.valuePartContentType())));
    }

    public List<Boolean> partUntyped() {
        return when(!decided(d -> present(d.valuePartContentType())));
    }

    /** The Python expression of the nested encoding of a multipart part, or {@code None} when it declares none (#69). */
    public String partNestedLiteral() {
        final Object view = parameter.vendorExtensions.get("decided");
        return PythonOperationView.nestedExpression(
                view instanceof DecidedParameter ? ((DecidedParameter) view).valuePartNested() : null);
    }

    /** The fixed headers of a multipart part, each with the separator that follows it. */
    public List<Map<String, Object>> partHeaders() {
        final Object view = parameter.vendorExtensions.get("decided");
        return PythonOperationView.separated(
                view instanceof DecidedParameter ? ((DecidedParameter) view).valuePartHeaders() : null, ", ");
    }
}

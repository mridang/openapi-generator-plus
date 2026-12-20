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

    public boolean stringChecks() {
        return parameter.isString;
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    public List<Boolean> deprecations() {
        return when(parameter.isDeprecated);
    }

    public List<Map<String, Object>> examples() {
        return examplesOf(parameter.vendorExtensions.get("pluralExamples"), comment);
    }

    public boolean requiredNullableChecks() {
        return parameter.required && decided(DecidedParameter::queryRequiredNullable);
    }

    public boolean requiredValueChecks() {
        return parameter.required && !decided(DecidedParameter::queryRequiredNullable);
    }

    public List<Boolean> content() {
        return when(decided(DecidedParameter::queryContent));
    }

    public List<Boolean> styledValue() {
        return when(!decided(DecidedParameter::queryContent));
    }

    public boolean pathReserved() {
        return !decided(DecidedParameter::queryContent) && decided(DecidedParameter::pathAllowReserved);
    }

    public boolean pathPlain() {
        return !decided(DecidedParameter::queryContent) && !decided(DecidedParameter::pathAllowReserved);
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
        return when(decided(d -> OptionalBlock.isSet(d.paramCollectionFormat())));
    }

    public boolean noCollectionFormat() {
        return !decided(d -> OptionalBlock.isSet(d.paramCollectionFormat()));
    }

    /** Whether reserved characters stay literal. */
    public boolean reservedAllowed() {
        return decided(DecidedParameter::allowReserved);
    }

    public boolean reservedEncoded() {
        return !decided(DecidedParameter::allowReserved);
    }

    /** Whether reserved characters of the form field stay literal. */
    public boolean formReservedAllowed() {
        return decided(d -> OptionalBlock.isSet(d.formAllowReserved()));
    }

    public boolean formReservedEncoded() {
        return !decided(d -> OptionalBlock.isSet(d.formAllowReserved()));
    }

    public List<Boolean> cookieStyle() {
        return when(decided(DecidedParameter::cookieStyle));
    }

    public List<Boolean> cookieValue() {
        return when(!decided(DecidedParameter::cookieStyle));
    }

    public List<Boolean> formStyled() {
        return when(decided(d -> OptionalBlock.isSet(d.formStyled())));
    }

    public boolean formField() {
        return !decided(d -> OptionalBlock.isSet(d.formStyled())) && !chosenPart();
    }

    /** Whether the part takes a content type or part headers the caller supplies (D297, D298). */
    private boolean chosenPart() {
        return OptionalBlock.isSet(parameter.vendorExtensions.get("partTypeOption"))
                || OptionalBlock.isSet(parameter.vendorExtensions.get("partHeaderOptions"));
    }

    /** As {@code dynamicPart}: a multipart part whose content type or headers the caller may supply (D297, D298). */
    public boolean dynamicPart() {
        return chosenPart();
    }

    /**
     * The Python expression of the content type of a multipart part that the caller may choose (D297): the checked
     * choice, or {@code None} for the SDK's default. A type the document fixes is written as its literal.
     */
    public String partTypeExpression() {
        final Object option = parameter.vendorExtensions.get("partTypeOption");
        if (option instanceof CodegenParameter) {
            final List<String> allowed = new ArrayList<>();
            for (final Object choice : partChoices()) {
                allowed.add("'" + PythonOperationView.escapePythonLiteral(String.valueOf(choice)) + "'");
            }
            return "ValueSerializer.part_content_type('" + PythonOperationView.escapePythonLiteral(parameter.baseName)
                    + "', options." + ((CodegenParameter) option).paramName + ", [" + String.join(", ", allowed) + "])";
        }
        final Object type = decidedView() == null ? null : decidedView().partContentType();
        return type == null ? "None" : "'" + PythonOperationView.escapePythonLiteral(String.valueOf(type)) + "'";
    }

    /**
     * The Python expression of the headers of a multipart part that the caller may supply headers for (D298): the
     * fixed headers as a dict, with each supplied header appended after them in declaration order.
     */
    public String partHeadersExpression() {
        final List<String> fixed = new ArrayList<>();
        final DecidedParameter decided = decidedView();
        if (decided != null && decided.partHeaders() instanceof List) {
            for (final Object row : (List<?>) decided.partHeaders()) {
                final Map<?, ?> header = (Map<?, ?>) row;
                fixed.add("'" + PythonOperationView.escapePythonLiteral(String.valueOf(header.get("name"))) + "': '"
                        + PythonOperationView.escapePythonLiteral(String.valueOf(header.get("value"))) + "'");
            }
        }
        final String fixedLiteral = "{" + String.join(", ", fixed) + "}";
        final Object supplied = parameter.vendorExtensions.get("partHeaderOptions");
        if (!(supplied instanceof List) || ((List<?>) supplied).isEmpty()) {
            return fixedLiteral;
        }
        final List<String> pairs = new ArrayList<>();
        for (final Object row : (List<?>) supplied) {
            final Map<?, ?> entry = (Map<?, ?>) row;
            pairs.add("('" + PythonOperationView.escapePythonLiteral(String.valueOf(entry.get("name")))
                    + "', options."
                    + java.util.Objects.requireNonNull((CodegenParameter) entry.get("param")).paramName + ")");
        }
        return "ValueSerializer.part_headers('" + PythonOperationView.escapePythonLiteral(parameter.baseName) + "', "
                + fixedLiteral + ", [" + String.join(", ", pairs) + "])";
    }

    private List<String> partChoices() {
        final Object choices = parameter.vendorExtensions.get("partChoices");
        final List<String> out = new ArrayList<>();
        if (choices instanceof List) {
            for (final Object choice : (List<?>) choices) {
                out.add(String.valueOf(choice));
            }
        }
        return out;
    }

    @javax.annotation.Nullable
    private DecidedParameter decidedView() {
        final Object view = parameter.vendorExtensions.get("decided");
        return view instanceof DecidedParameter ? (DecidedParameter) view : null;
    }

    public List<Boolean> partEncoded() {
        return when(decided(d -> OptionalBlock.isSet(d.partEncoded())));
    }

    public boolean formReservedValue() {
        return decided(d -> OptionalBlock.isSet(d.formAllowReserved()));
    }

    public boolean formPlainValue() {
        return !decided(d -> OptionalBlock.isSet(d.formAllowReserved()));
    }

    public boolean partTyped() {
        return decided(d -> OptionalBlock.isSet(d.partContentType()));
    }

    public boolean partUntyped() {
        return !decided(d -> OptionalBlock.isSet(d.partContentType()));
    }

    /** The Python expression of the nested encoding of a multipart part, or {@code None} when it declares none (#69). */
    public String partNestedLiteral() {
        final Object view = parameter.vendorExtensions.get("decided");
        return PythonOperationView.nestedExpression(
                view instanceof DecidedParameter ? ((DecidedParameter) view).partNested() : null);
    }

    /** The fixed headers of a multipart part, each with the separator that follows it. */
    public List<Map<String, Object>> partHeaders() {
        final Object view = parameter.vendorExtensions.get("decided");
        return PythonOperationView.separated(
                view instanceof DecidedParameter ? ((DecidedParameter) view).partHeaders() : null, ", ");
    }
}

package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
        return view instanceof DecidedParameter decidedParameter && question.test(decidedParameter);
    }

    public boolean requiredFlag() {
        return parameter.required;
    }

    public boolean stringChecks() {
        return parameter.isString;
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    public boolean deprecations() {
        return parameter.isDeprecated;
    }

    /** The words a deprecated parameter adds to the end of its documentation line, or none. */
    public String deprecatedText() {
        return deprecations() ? " (deprecated)" : "";
    }

    /** The named examples of the parameter, each as the lines the docstring of its operation prints. */
    public List<Map<String, Object>> examples() {
        final List<Map<String, Object>> rows = examplesOf(parameter.vendorExtensions.get("pluralExamples"), comment);
        for (final Map<String, Object> row : rows) {
            row.put("summaryLine", PythonOperationView.docstringText("# " + PythonOperationView.text(row, "summary")));
            row.put("descriptionLine",
                    PythonOperationView.docstringText("# " + PythonOperationView.text(row, "description")));
            row.put("valueLine", PythonOperationView.docstringText("# >>> " + PythonOperationView.text(row, "value")));
        }
        return rows;
    }

    public boolean requiredNullableChecks() {
        return parameter.required && decided(DecidedParameter::queryRequiredNullable);
    }

    public boolean requiredValueChecks() {
        return parameter.required && !decided(DecidedParameter::queryRequiredNullable);
    }

    public boolean contentFlag() {
        return decided(DecidedParameter::queryContent);
    }

    public boolean styledValue() {
        return !decided(DecidedParameter::queryContent);
    }

    public boolean pathReserved() {
        return !decided(DecidedParameter::queryContent) && decided(DecidedParameter::pathAllowReserved);
    }

    public boolean pathPlain() {
        return !decided(DecidedParameter::queryContent) && !decided(DecidedParameter::pathAllowReserved);
    }

    public boolean deepObject() {
        return decided(DecidedParameter::queryDeepObject);
    }

    public boolean requiredNullableFlag() {
        return decided(DecidedParameter::queryRequiredNullable);
    }

    public boolean styledAllowEmpty() {
        return decided(DecidedParameter::queryStyledAllowEmpty);
    }

    public boolean styled() {
        return decided(DecidedParameter::queryStyled);
    }

    public boolean collectionFormatsFlag() {
        return decided(d -> OptionalBlock.isSet(d.paramCollectionFormat()));
    }

    /** The argument that names the collection format of a styled query value, or None when it has none. */
    public String collectionFormatArgument() {
        return collectionFormatsFlag() ? "'" + parameter.collectionFormat + "'" : "None";
    }

    /** The Python boolean that says whether reserved characters stay literal in a query value. */
    public String reservedText() {
        return decided(DecidedParameter::allowReserved) ? "True" : "False";
    }

    /** The Python boolean that says whether reserved characters stay literal in a form value. */
    public String formReservedText() {
        return decided(d -> OptionalBlock.isSet(d.formAllowReserved())) ? "True" : "False";
    }

    public boolean cookieStyleFlag() {
        return decided(DecidedParameter::cookieStyle);
    }

    public boolean cookieValue() {
        return !decided(DecidedParameter::cookieStyle);
    }

    public boolean formStyledFlag() {
        return decided(d -> OptionalBlock.isSet(d.formStyled()));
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
        if (option instanceof CodegenParameter codegenParameter) {
            final List<String> allowed = new ArrayList<>();
            for (final Object choice : partChoices()) {
                allowed.add("'" + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(choice)) + "'");
            }
            return "ValueSerializer.part_content_type('" + PythonModelDescriptor.DESCRIPTOR.stringBody(parameter.baseName)
                    + "', options." + codegenParameter.paramName + ", [" + String.join(", ", allowed) + "])";
        }
        final Object type = decidedView() == null ? null : decidedView().partContentType();
        return type == null ? "None" : "'" + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(type)) + "'";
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
                fixed.add("'" + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "': '"
                        + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "'");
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
            pairs.add("('" + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.get("name")))
                    + "', options."
                    + java.util.Objects.requireNonNull((CodegenParameter) entry.get("param")).paramName + ")");
        }
        return "ValueSerializer.part_headers('" + PythonModelDescriptor.DESCRIPTOR.stringBody(parameter.baseName) + "', "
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
        return view instanceof DecidedParameter decidedParameter ? decidedParameter : null;
    }

    public boolean partEncodedFlag() {
        return decided(d -> OptionalBlock.isSet(d.partEncoded()));
    }

    /** The path argument of a parameter that is sent as a content value, as one line or none. */
    public List<String> pathContentLines() {
        final String wire = vext("wireLiteral");
        return OptionalBlock.of(contentFlag()
                ? "path = path.replace('{' + '" + wire + "' + '}', ValueSerializer.encode_content('" + wire
                        + "', self._object_serializer.serialize(" + parameter.paramName + "), 'path'))"
                : null);
    }

    /** The path replacement of a parameter that allows reserved characters, as one line or none. */
    public List<String> pathReservedLines() {
        final String wire = vext("wireLiteral");
        return OptionalBlock.of(pathReserved()
                ? "path = path.replace('{' + '" + wire + "' + '}', ValueSerializer.allow_reserved_in_path(str("
                        + "ValueSerializer.serialize_styled('" + wire + "', " + parameter.paramName + ", 'path', '"
                        + schemaTag() + "', None, '" + style() + "', " + vext("isExplodeStrCap") + "))))"
                : null);
    }

    /** The path replacement of a parameter with plain characters, as one line or none. */
    public List<String> pathPlainLines() {
        final String wire = vext("wireLiteral");
        return OptionalBlock.of(pathPlain()
                ? "path = path.replace('{' + '" + wire + "' + '}', str(ValueSerializer.serialize_styled('" + wire
                        + "', " + parameter.paramName + ", 'path', '" + schemaTag() + "', None, '" + style()
                        + "', " + vext("isExplodeStrCap") + ")))"
                : null);
    }

    /** The cookie value of a parameter that is sent as a content value, as one line or none. */
    public List<String> cookieContentLines() {
        return OptionalBlock.of(contentFlag()
                ? "cookie_value = ValueSerializer.encode_content(\"" + vext("wireLiteralDouble")
                        + "\", self._object_serializer.serialize(options." + parameter.paramName + "), \"cookie\")"
                : null);
    }

    /** The cookie value of a parameter in a styled form, as one line or none. */
    public List<String> cookieStyledLines() {
        return OptionalBlock.of(styledValue()
                ? "cookie_value = str(ValueSerializer.serialize_styled(\"" + vext("wireLiteralDouble")
                        + "\", options." + parameter.paramName + ", \"cookie\", \"" + schemaTag() + "\", None, \""
                        + style() + "\", " + vext("isExplodeStrCap") + "))"
                : null);
    }

    /**
     * The end of the form line of a multipart part written through {@code ValueSerializer.encoded_part}: the content
     * type, the headers and the nested encoding of the part, or nothing for a part that is not encoded that way.
     */
    public String partEncodedSuffix() {
        if (!partEncodedFlag()) {
            return "";
        }
        final StringBuilder headers = new StringBuilder();
        for (final Map<String, Object> header : partHeaders()) {
            headers.append('\'').append(Objects.toString(header.get("name"), "")).append("': '")
                    .append(Objects.toString(header.get("value"), "")).append('\'')
                    .append(Objects.toString(header.get("separator"), ""));
        }
        return ", " + formPartTypeArgument() + ", { " + headers + " }, " + partNestedLiteral() + ")";
    }

    /** A value that the vendor extensions of the parameter hold, or empty text when they hold none. */
    private String vext(String key) {
        return Objects.toString(parameter.vendorExtensions.get(key), "");
    }

    /** The style of the parameter, or empty text when it has none. */
    private String style() {
        return Objects.toString(parameter.style, "");
    }

    /** The schema tag of the parameter as the decided view has it, or empty text when there is no view. */
    private String schemaTag() {
        final DecidedParameter decidedParameter = decidedView();
        return decidedParameter == null ? "" : decidedParameter.schemaTag();
    }

    /** The check that a required string parameter adds to its None check, or nothing. */
    public String emptyCheck() {
        return stringChecks() ? " or " + parameter.paramName + " == ''" : "";
    }

    /** The same check on the options object that carries the parameter, or nothing. */
    public String optionEmptyCheck() {
        return stringChecks() ? " or options." + parameter.paramName + " == ''" : "";
    }

    /** The expression that a form value is sent as: its reserved-character form, or the value itself. */
    public String formValueText() {
        return decided(d -> OptionalBlock.isSet(d.formAllowReserved()))
                ? "ValueSerializer.maybe_allow_reserved(options." + parameter.paramName + ", True)"
                : "options." + parameter.paramName;
    }

    /**
     * The call that a multipart part's form value is wrapped in (D166), or nothing for a part with no declared type or
     * headers.
     */
    public String formPartOpen() {
        return partEncodedFlag() ? "ValueSerializer.encoded_part(" : "";
    }

    /**
     * The content-type argument of a multipart part written through {@code ValueSerializer.encoded_part}: the type the
     * document declares as a literal, or {@code None} when it declares none. Nothing for a value that is not such a
     * part.
     */
    public String formPartTypeArgument() {
        final DecidedParameter decided = decidedView();
        if (decided == null || !decided.partEncoded()) {
            return "";
        }
        return OptionalBlock.isSet(decided.partContentType())
                ? "'" + String.valueOf(decided.partContentType()) + "'"
                : "None";
    }

    /** The Python expression of the nested encoding of a multipart part, or {@code None} when it declares none (#69). */
    public String partNestedLiteral() {
        final Object view = parameter.vendorExtensions.get("decided");
        return PythonOperationView.nestedExpression(
                view instanceof DecidedParameter decidedParameter ? decidedParameter.partNested() : null);
    }

    /** The fixed headers of a multipart part, each with the separator that follows it. */
    public List<Map<String, Object>> partHeaders() {
        final Object view = parameter.vendorExtensions.get("decided");
        return PythonOperationView.separated(
                view instanceof DecidedParameter decidedParameter ? decidedParameter.partHeaders() : null, ", ");
    }
}

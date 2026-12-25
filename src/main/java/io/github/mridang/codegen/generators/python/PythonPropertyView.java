package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.model.ModelProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the logicless model template reads of one property, as {@code vendorExtensions.py}: the parts
 * of the field's declaration that are printed, each a list of no items or one. It reads the decided
 * field when the template asks.
 */
public final class PythonPropertyView {

    private final CodegenProperty property;
    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> memberDoc;
    private final UnaryOperator<String> literal;
    private final String classname;

    PythonPropertyView(
            CodegenProperty property,
            UnaryOperator<String> comment,
            UnaryOperator<String> memberDoc,
            UnaryOperator<String> literal,
            String classname) {
        this.property = property;
        this.comment = comment;
        this.memberDoc = memberDoc;
        this.literal = literal;
        this.classname = classname;
    }

    private boolean field(Predicate<DecidedModel.Field> question) {
        final Object view = property.vendorExtensions.get("decided");
        return view instanceof DecidedModel.Field field && question.test(field);
    }

    private boolean when(Predicate<DecidedModel.Field> question) {
        return field(question);
    }

    /** The flags of this view, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    private static boolean defaulted(DecidedModel.Field field) {
        return OptionalBlock.isSet(field.defaultText());
    }

    /** The decided field, as the context its declaration is written in. */
    public List<DecidedModel.Field> fields() {
        final Object view = property.vendorExtensions.get("decided");
        return view instanceof DecidedModel.Field field ? List.of(field) : List.of();
    }

    /** The enum class declared for the property, as no item or one. */
    public List<Map<String, Object>> inlineEnums() {
        final Object view = property.vendorExtensions.get("decidedEnum");
        if (!(view instanceof DecidedModel enumeration)) {
            return List.of();
        }
        final Map<String, Object> row = new HashMap<>();
        row.put("typeName", enumeration.typeName());
        row.put("enumClause", enumeration.enumClause());
        row.put("members", PythonModelView.membersOf(enumeration, memberDoc));
        return List.of(row);
    }

    /** The example of the property as a comment, as no line or one. */
    public List<String> exampleComments() {
        final String example = property.example;
        return OptionalBlock.of(example == null || example.isEmpty() ? null : comment.apply(example));
    }

    public List<Map<String, Object>> examples() {
        return PythonParameterView.examplesOf(property.vendorExtensions.get("pluralExamples"), comment);
    }

    public List<String> descriptions() {
        final StringJoiner text = new StringJoiner(" ");
        if (property.description != null && !property.description.isEmpty()) {
            text.add(property.description);
        }
        if (when(DecidedModel.Field::notedReadOnly)) {
            text.add(ModelProse.READ_ONLY);
        }
        if (when(DecidedModel.Field::notedWriteOnly)) {
            text.add(ModelProse.WRITE_ONLY);
        }
        return OptionalBlock.of(text.length() == 0 ? null : text.toString());
    }

    /** The further arguments of the field declaration. */
    public List<String> annotationLines() {
        final Object view = property.vendorExtensions.get("decided");
        return view instanceof DecidedModel.Field field ? field.annotationLines() : List.of();
    }

    public boolean deprecations() {
        return when(DecidedModel.Field::deprecated);
    }

    private boolean noneDefaults() {
        return when(f -> !defaulted(f) && !f.required());
    }

    /**
     * The default argument of the field declaration, with its comma: a factory for a default that
     * builds a value, the value for a plain default, {@code None} for an optional field without one,
     * and nothing for a required field.
     */
    public String defaultArgText() {
        final Object view = property.vendorExtensions.get("decided");
        if (!(view instanceof DecidedModel.Field field)) {
            return "";
        }
        if (defaulted(field)) {
            return field.deferredDefault()
                    ? "default_factory=lambda: " + field.defaultText() + ", "
                    : "default=" + field.defaultText() + ", ";
        }
        return noneDefaults() ? "default=None, " : "";
    }

    /** The json_schema_extra argument for a read-only, write-only or read-write-only field, or nothing. */
    public String jsonSchemaExtraText() {
        if (readOnlyOnly()) {
            return ", json_schema_extra={\"readOnly\": True}";
        }
        if (readAndWriteOnly()) {
            return ", json_schema_extra={\"readOnly\": True, \"writeOnly\": True}";
        }
        if (writeOnlyOnly()) {
            return ", json_schema_extra={\"writeOnly\": True}";
        }
        return "";
    }

    /** The deprecated argument of a deprecated field, naming the field and its model, or nothing. */
    public String deprecatedArgText() {
        final Object view = property.vendorExtensions.get("decided");
        if (!deprecations() || !(view instanceof DecidedModel.Field field)) {
            return "";
        }
        return ", deprecated=\"field '" + field.name() + "' on " + classname
                + " is deprecated\"";
    }

    public boolean readOnlyOnly() {
        return when(f -> f.readOnly() && !f.writeOnly());
    }

    public boolean readAndWriteOnly() {
        return when(f -> f.readOnly() && f.writeOnly());
    }

    public boolean writeOnlyOnly() {
        return when(f -> !f.readOnly() && f.writeOnly());
    }

    public boolean writesNull() {
        return when(DecidedModel.Field::writesNull);
    }

    /** True when absent, null and a value of the property are three states (D460). */
    private boolean threeState() {
        return when(DecidedModel.Field::threeState);
    }

    /** The comment that marks a deprecated property, as one item or none. */
    public List<Boolean> deprecatedNoteLines() {
        return OptionalBlock.when(deprecations());
    }

    /**
     * The statement that writes a null of the field as an explicit null, or none: always for a required nullable
     * field, and for a three-state one when the caller or the payload set it (D460).
     */
    public List<String> writesNullLines() {
        final String condition = threeState() ? "if " + nameLiteral() + " in self.model_fields_set: " : "";
        return OptionalBlock.of(writesNull() || threeState()
                ? condition + "data.setdefault('" + Objects.toString(property.vendorExtensions.get("wireLiteral"), "")
                        + "' if info.by_alias else " + nameLiteral() + ", None)"
                : null);
    }

    /** The attribute name of the field, as a string literal. */
    public String nameLiteral() {
        final Object view = property.vendorExtensions.get("decided");
        return view instanceof DecidedModel.Field field ? literal.apply(field.name()) : "";
    }
}

package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        return view instanceof DecidedModel.Field && question.test((DecidedModel.Field) view);
    }

    private boolean when(Predicate<DecidedModel.Field> question) {
        return field(question);
    }

    /** The flags of this view, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    private static boolean defaulted(DecidedModel.Field field) {
        return OptionalBlock.isSet(field.defaultText());
    }

    /** The decided field, as the context its declaration is written in. */
    public List<DecidedModel.Field> fields() {
        final Object view = property.vendorExtensions.get("decided");
        return view instanceof DecidedModel.Field ? List.of((DecidedModel.Field) view) : List.of();
    }

    /** The enum class declared for the property, as no item or one. */
    public List<Map<String, Object>> inlineEnums() {
        final Object view = property.vendorExtensions.get("decidedEnum");
        if (!(view instanceof DecidedModel)) {
            return List.of();
        }
        final DecidedModel enumeration = (DecidedModel) view;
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
        final String description = property.description;
        return OptionalBlock.of(description == null || description.isEmpty() ? null : description);
    }

    /** The further arguments of the field declaration. */
    public List<String> annotationLines() {
        final Object view = property.vendorExtensions.get("decided");
        return view instanceof DecidedModel.Field ? ((DecidedModel.Field) view).annotationLines() : List.of();
    }

    public boolean deprecations() {
        return when(DecidedModel.Field::deprecated);
    }

    public boolean deferredDefaults() {
        return when(f -> defaulted(f) && f.deferredDefault());
    }

    public boolean plainDefaults() {
        return when(f -> defaulted(f) && !f.deferredDefault());
    }

    public boolean noneDefaults() {
        return when(f -> !defaulted(f) && !f.required());
    }

    /**
     * The default argument of the field declaration, with its comma: a factory for a default that
     * builds a value, the value for a plain default, {@code None} for an optional field without one,
     * and nothing for a required field.
     */
    public String defaultArgText() {
        final Object view = property.vendorExtensions.get("decided");
        if (!(view instanceof DecidedModel.Field)) {
            return "";
        }
        final DecidedModel.Field field = (DecidedModel.Field) view;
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
        if (!deprecations() || !(view instanceof DecidedModel.Field)) {
            return "";
        }
        return ", deprecated=\"field '" + ((DecidedModel.Field) view).name() + "' on " + classname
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

    /** The attribute name of the field, as a string literal. */
    public String nameLiteral() {
        final Object view = property.vendorExtensions.get("decided");
        return view instanceof DecidedModel.Field ? literal.apply(((DecidedModel.Field) view).name()) : "";
    }
}

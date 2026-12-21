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

    PythonPropertyView(
            CodegenProperty property,
            UnaryOperator<String> comment,
            UnaryOperator<String> memberDoc,
            UnaryOperator<String> literal) {
        this.property = property;
        this.comment = comment;
        this.memberDoc = memberDoc;
        this.literal = literal;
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

    /** The default argument of a field that is optional and has none, or none. */
    public String noneDefaultText() {
        return noneDefaults() ? "default=None, " : "";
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

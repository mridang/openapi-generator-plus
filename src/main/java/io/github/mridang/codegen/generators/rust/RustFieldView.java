package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the logicless model template loops over for one property, as {@code vendorExtensions.rust}. A
 * list of booleans has one item when its text is printed and none otherwise.
 */
public final class RustFieldView {

    private final CodegenProperty property;
    private final DocText docText;

    RustFieldView(CodegenProperty property, DocText docText) {
        this.property = property;
        this.docText = docText;
    }

    private DecidedModel.Field field() {
        return (DecidedModel.Field) Objects.requireNonNull(property.vendorExtensions.get("decided"));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private Shape shape() {
        return Objects.requireNonNull(field().shape());
    }

    private boolean defaulted() {
        return OptionalBlock.isSet(field().defaultText());
    }

    private boolean enumShaped() {
        return shape().enumeration();
    }

    private boolean bytes() {
        return OptionalBlock.isSet(field().bytesKind());
    }

    /** The decisions of the property, as the one context its block is written in. */
    public List<DecidedModel.Field> decided() {
        return List.of(field());
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(field(), shape());
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(field(), shape());
    }

    public List<Boolean> plain() {
        return when(!field().holdsDiscriminator());
    }

    public List<Boolean> enumShape() {
        return when(enumShaped());
    }

    public List<Boolean> valueShape() {
        return when(!enumShaped());
    }

    private boolean serdeDefault() {
        return !field().holdsDiscriminator() && !field().required() && defaulted();
    }

    public List<Boolean> enumSerdeDefault() {
        return when(serdeDefault() && enumShaped());
    }

    public List<Boolean> valueSerdeDefault() {
        return when(serdeDefault() && !enumShaped());
    }

    public List<String> descriptions() {
        return OptionalBlock.of(
                OptionalBlock.isSet(property.description) ? docText.comment(RustTexts.text(property.description)) : null);
    }

    public List<String> examples() {
        return OptionalBlock.of(
                OptionalBlock.isSet(property.example) ? docText.comment(RustTexts.text(property.example)) : null);
    }



    public List<Map<String, Object>> namedExamples() {
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object example : RustTexts.items(property.vendorExtensions.get("pluralExamples"))) {
            final Map<String, Object> row = RustTexts.copy(example);
            row.put("descriptionDoc", docText.comment(RustTexts.text(row.get("description"))));
            examples.add(row);
        }
        return examples;
    }

    public List<Boolean> deprecations() {
        return when(field().deprecated());
    }

    public List<Boolean> requiredDiscriminator() {
        return when(field().required() && field().holdsDiscriminator());
    }

    public List<Boolean> requiredPlain() {
        return when(field().required() && !field().holdsDiscriminator());
    }

    public List<Boolean> optionalDiscriminator() {
        return when(!field().required() && field().holdsDiscriminator());
    }

    public List<Boolean> optionalSeeded() {
        return when(serdeDefault());
    }

    public List<Boolean> optionalSeededEnum() {
        return when(serdeDefault() && enumShaped());
    }

    public List<Boolean> optionalEmpty() {
        return when(!field().required() && !field().holdsDiscriminator() && !defaulted());
    }

    /** The type a wither takes: an optional field is set to a value, never to None. */
    public String witherType() {
        return field().required() ? field().typeText() : field().bareType();
    }

    public List<Boolean> requiredNullable() {
        return when(field().required() && field().nullable());
    }

    public List<Boolean> requiredValue() {
        return when(field().required() && !field().nullable());
    }

    public List<Boolean> optional() {
        return when(!field().required());
    }

    public List<Boolean> nullableDeserializer() {
        final Shape shape = shape();
        final Shape item = shape.item();
        return when(!bytes()
                && !shape.duration()
                && !shape.time()
                && !shape.uri()
                && !shape.declaredDecimal()
                && !(item != null && item.declaredDecimal()));
    }

    public List<Boolean> sortedSet() {
        return when(shape().unique() && !bytes());
    }

    public List<Boolean> sortedListSet() {
        return when(shape().uniqueAsList() && !bytes());
    }

    public List<Boolean> sortedMap() {
        return when(shape().map() && !shape().freeForm() && !bytes());
    }


    public List<Boolean> uuidWithoutDefault() {
        return when(shape().uuid() && !defaulted());
    }

    public List<Boolean> namedDefault() {
        return when(defaulted());
    }

    public List<Boolean> withoutDefault() {
        return when(!defaulted());
    }

}

package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.model.ModelProse;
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

    /** The note on a read-only property. */
    public List<String> readOnlyNotes() {
        return ModelProse.readOnly(field().notedReadOnly());
    }

    /** The note on a write-only property. */
    public List<String> writeOnlyNotes() {
        return ModelProse.writeOnly(field().notedWriteOnly());
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(field(), shape(), this);
    }

    public boolean plain() {
        return !field().holdsDiscriminator();
    }

    private boolean serdeDefault() {
        return !field().holdsDiscriminator() && !field().required() && defaulted();
    }

    public boolean enumSerdeDefault() {
        return serdeDefault() && enumShaped();
    }

    public boolean valueSerdeDefault() {
        return serdeDefault() && !enumShaped();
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

    public boolean deprecations() {
        return field().deprecated();
    }

    public boolean requiredDiscriminator() {
        return field().required() && field().holdsDiscriminator();
    }

    public boolean requiredPlain() {
        return field().required() && !field().holdsDiscriminator();
    }

    public boolean optionalDiscriminator() {
        return !field().required() && field().holdsDiscriminator();
    }

    public boolean optionalSeeded() {
        return serdeDefault();
    }

    public boolean optionalSeededEnum() {
        return serdeDefault() && enumShaped();
    }

    public boolean optionalEmpty() {
        return !field().required() && !field().holdsDiscriminator() && !defaulted();
    }

    /**
     * The type a wither takes: an optional field is set to a value, never to None, and a three-state one to a
     * value or to null (D460).
     */
    public String witherType() {
        if (field().threeState()) {
            return "Option<" + field().bareType() + ">";
        }
        return field().required() ? field().typeText() : field().bareType();
    }

    public boolean requiredNullableFlag() {
        return field().required() && field().nullable();
    }

    public boolean requiredValue() {
        return field().required() && !field().nullable();
    }

    public boolean optionalFlag() {
        return !field().required();
    }

    public boolean nullableDeserializer() {
        final Shape shape = shape();
        final Shape item = shape.item();
        return (!bytes()
                && !shape.duration()
                && !shape.time()
                && !shape.uri()
                && !holdsFloat32()
                && !shape.declaredDecimal()
                && !(item != null && item.declaredDecimal()));
    }

    public boolean sortedSet() {
        return shape().unique() && !bytes();
    }

    public boolean sortedListSet() {
        return shape().uniqueAsList() && !bytes();
    }

    public boolean sortedMap() {
        return shape().map() && !shape().freeForm() && !bytes();
    }


    /** True for a 32-bit float and for a container of them at any depth. */
    private boolean holdsFloat32() {
        final Shape leaf = shape().leaf();
        return leaf.floating() && RustTexts.text(leaf.typeText()).contains("f32");
    }

    public boolean uuidWithoutDefault() {
        return shape().uuid() && !defaulted();
    }

    public boolean namedDefault() {
        return defaulted();
    }

    public boolean withoutDefault() {
        return !defaulted();
    }


    private static final String SORTED_SET_OPTION =
            ", serialize_with = \"crate::object_serializer::sorted_set::option\"";
    private static final String SORTED_SET_SERIALIZE =
            ", serialize_with = \"crate::object_serializer::sorted_set::serialize\"";
    private static final String SORTED_MAP_OPTION =
            ", serialize_with = \"crate::object_serializer::sorted_map::option\"";
    private static final String SORTED_MAP_SERIALIZE =
            ", serialize_with = \"crate::object_serializer::sorted_map::serialize\"";
    private static final String UUID_DESERIALIZE =
            ", deserialize_with = \"crate::object_serializer::canonical_uuid::deserialize\"";
    private static final String UUID_OPTION =
            ", deserialize_with = \"crate::object_serializer::canonical_uuid::option\"";

    private static final String FINITE_FLOAT =
            ", deserialize_with = \"crate::object_serializer::finite_float::deserialize\"";

    /** The expression one rule set writes the field with, empty when the shape has none. */
    private String coded(String set) {
        return RustTexts.text(field().coded().get(set));
    }

    /** The serde options after the rename of a required nullable field: deserializer, codec and sorted adapters. */
    public String requiredNullableSerdeTail() {
        return (nullableDeserializer()
                        ? ", deserialize_with = \"crate::object_serializer::required_nullable::deserialize\""
                        : "")
                + (holdsFloat32() ? FINITE_FLOAT : "")
                + coded("serdeNullable")
                + (sortedSet() ? SORTED_SET_OPTION : "")
                + (sortedListSet() ? SORTED_SET_OPTION : "")
                + (sortedMap() ? SORTED_MAP_OPTION : "");
    }

    /** The serde attribute that renames a required field that is not nullable to its wire name, when it is one. */
    public List<String> requiredValueSerdeLines() {
        return OptionalBlock.of(requiredValue()
                ? "#[serde(rename = \"" + field().wireLiteral() + "\"" + requiredValueSerdeTail() + ")]" : null);
    }

    /** The serde options after the rename of a required field: codec, sorted adapters and UUID reader. */
    public String requiredValueSerdeTail() {
        return coded("serde")
                + (sortedSet() ? SORTED_SET_SERIALIZE : "")
                + (sortedListSet() ? SORTED_SET_SERIALIZE : "")
                + (sortedMap() ? SORTED_MAP_SERIALIZE : "")
                + (shape().uuid() ? UUID_DESERIALIZE : "")
                + (holdsFloat32() ? FINITE_FLOAT : "");
    }

    /** The serde options after the rename of an optional field: default, skip, codec, sorted and UUID adapters. */
    public String optionalSerdeTail() {
        if (field().threeState()) {
            final String reader = heldSerdeLines().isEmpty()
                    ? ", deserialize_with = \"crate::object_serializer::three_state::deserialize\""
                    : ", serialize_with = \"write_" + field().fieldBareName() + "\", deserialize_with = \"read_"
                            + field().fieldBareName() + "\"";
            return ", default, skip_serializing_if = \"Option::is_none\"" + reader;
        }
        return (namedDefault() ? ", default = \"default_" + field().fieldBareName() + "\"" : "")
                + (field().writesNull() ? "" : ", skip_serializing_if = \"Option::is_none\"")
                + (namedDefault() ? coded("serdeSeeded") : "")
                + (withoutDefault() ? coded("serdeOptional") : "")
                + (sortedSet() ? SORTED_SET_OPTION : "")
                + (sortedListSet() ? SORTED_SET_OPTION : "")
                + (sortedMap() ? SORTED_MAP_OPTION : "")
                + (uuidWithoutDefault() ? ", default" : "")
                + (holdsFloat32() && withoutDefault() ? ", default" : "")
                + (shape().uuid() ? UUID_OPTION : "")
                + (holdsFloat32() ? FINITE_FLOAT : "");
    }

    /** The name of the private type that reads and writes the value of a three-state field (D460). */
    public String heldTypeName() {
        return "Held" + io.github.mridang.codegen.generators.NamingConvention.PASCAL_CASE.apply(field().fieldBareName());
    }

    /**
     * The serde attribute of the value a three-state field holds: the codecs of a nullable value, which the
     * reader and the writer of the field apply inside its outer Option (D460). None when it has no codec.
     */
    public List<String> heldSerdeLines() {
        if (!field().threeState()) {
            return List.of();
        }
        final String options = coded("serdeNullable")
                + (sortedSet() || sortedListSet() ? SORTED_SET_OPTION : "")
                + (sortedMap() ? SORTED_MAP_OPTION : "")
                + (shape().uuid() ? UUID_OPTION : "")
                + (holdsFloat32() ? FINITE_FLOAT : "");
        return OptionalBlock.of(options.isEmpty() ? null : "#[serde(" + options.substring(2) + ")]");
    }

    /** The type a discriminator field is declared with: String for an enum shape, else its value type. */
    public String discriminatorTypeText() {
        return enumShaped() ? "String" : RustTexts.text(field().valueTypeText());
    }

    /** The doc attribute that marks a deprecated property, printed when the property is deprecated. */
    public List<String> deprecationLines() {
        return OptionalBlock.of(deprecations() ? "#[deprecated(note = \"This property is deprecated.\")]" : null);
    }

    /** The parameter of the constructor for a plain property, none for a discriminator. */
    public List<String> plainParameters() {
        return OptionalBlock.of(plain() ? field().fieldText().get("constructorParameter") : null);
    }

    /** The name of a required property that is not a discriminator, which the constructor and the default set. */
    public List<String> requiredPlainNames() {
        return OptionalBlock.of(requiredPlain() ? field().name() : null);
    }

    /** The initialiser of an optional property with a schema default, which is seeded with that default. */
    public List<String> seededFieldLines() {
        return OptionalBlock.of(optionalSeeded() ? field().name() + ": " + field().fieldOptionalDefault() + "," : null);
    }

    /** The initialiser of an optional property with no default, which starts as None. */
    public List<String> emptyFieldLines() {
        return OptionalBlock.of(optionalEmpty() ? field().name() + ": None," : null);
    }
}

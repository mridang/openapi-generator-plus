package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the Go model templates print for one model, as prepared lists. The templates read it as
 * {@code vendorExtensions.go} and only loop: a block that is printed or not is a list of one item or
 * none, and a choice between two texts is two lists of which one is empty.
 */
public final class GoModelView {

    private final CodegenModel model;
    private final DecidedModel decided;
    private final DocText doc;

    GoModelView(CodegenModel model, DecidedModel decided, DocText doc) {
        this.model = model;
        this.decided = decided;
        this.doc = doc;
    }

    private boolean plainObject() {
        return !decided.positional() && decided.object() && !decided.discriminatedBase();
    }

    /** One item when the model is a tuple written with a generic tuple type. */
    public List<Boolean> genericTuples() {
        return OptionalBlock.when(isSet(decided.genericArity()));
    }

    /** One item when the model is a tuple written as a struct. */
    public List<Boolean> structTuples() {
        return OptionalBlock.when(decided.positional() && !isSet(decided.genericArity()));
    }

    /** The elements of a generic tuple, each with the separator that follows its type. */
    public List<Element> elements() {
        final List<Element> elements = new ArrayList<>();
        final List<DecidedModel.Field> fields = decided.fields();
        for (int i = 0; i < fields.size(); i++) {
            elements.add(new Element(fields.get(i).valueTypeText(), i + 1 < fields.size()));
        }
        return elements;
    }

    /** One item when the model is an enumeration. */
    public List<Boolean> enums() {
        return OptionalBlock.when(!decided.positional() && decided.enumeration());
    }

    /** One item when the model is a struct. */
    public List<Boolean> objects() {
        return OptionalBlock.when(plainObject());
    }

    /** One item when the model is a oneOf union. */
    public List<Boolean> exclusiveUnions() {
        return OptionalBlock.when(!decided.positional() && decided.exclusiveUnion());
    }

    /** One item when the model is the union of the subtypes of a discriminated base. */
    public List<Boolean> bases() {
        return OptionalBlock.when(!decided.positional() && decided.discriminatedBase());
    }

    /** One item when the model is an anyOf union. */
    public List<Boolean> inclusiveUnions() {
        return OptionalBlock.when(!decided.positional() && decided.inclusiveUnion());
    }

    /** The description of the model as a comment, when it has one. */
    public List<String> descriptions() {
        return OptionalBlock.of(isSet(model.description) ? doc.comment(model.description) : null);
    }

    /** One item when the model has no description, for the generated sentence. */
    public List<Boolean> undescribed() {
        return OptionalBlock.when(!isSet(model.description));
    }

    /** One item when the model is noted as deprecated. */
    public List<Boolean> deprecations() {
        return OptionalBlock.when(decided.notedDeprecated());
    }

    /** The external documentation of the model, when it declares some. */
    public List<Map<String, Object>> externalDocs() {
        return GoOperationView.externalDocs(model.externalDocumentation, doc);
    }

    /** The members of an enumeration. */
    public List<Member> members() {
        return members(decided, doc);
    }

    static List<Member> members(DecidedModel enumeration, DocText doc) {
        final List<Member> members = new ArrayList<>();
        for (final DecidedModel.Member member : enumeration.members()) {
            members.add(new Member(member.name(), member.literal(), member.doc(), doc));
        }
        return members;
    }

    /** The variants of a union. */
    public List<Variant> variants() {
        final List<Variant> variants = new ArrayList<>();
        for (final DecidedModel.Variant variant : decided.variants()) {
            variants.add(new Variant(variant, doc));
        }
        return variants;
    }

    /** The distinct types of the variants of a union, each with the separator that follows it. */
    public List<Element> variantTypes() {
        final List<Element> types = new ArrayList<>();
        final List<String> distinct = decided.distinctVariantTypes();
        for (int i = 0; i < distinct.size(); i++) {
            types.add(new Element(distinct.get(i), i + 1 < distinct.size()));
        }
        return types;
    }

    /** The wire name of the property that selects the variant of a union. */
    public String discriminatorProperty() {
        return Objects.toString(decided.discriminator(), "");
    }

    /** One item when the union selects its variant by a discriminator value. */
    public List<Boolean> mappedDecoding() {
        return OptionalBlock.when(decided.discriminatedByMapping());
    }

    /** One item when the union tries its variants in order. */
    public List<Boolean> trialDecoding() {
        return OptionalBlock.when(!decided.discriminatedByMapping());
    }

    /** The variant a missing or unlisted discriminator value selects, when there is one. */
    public List<String> defaultVariants() {
        final String fallback = decided.discriminatorDefault();
        return OptionalBlock.of(isSet(fallback) ? fallback : null);
    }

    /** One item when a missing or unlisted discriminator value is an error. */
    public List<Boolean> strictDiscriminators() {
        return OptionalBlock.when(!isSet(decided.discriminatorDefault()));
    }

    /** One item when the model keeps undeclared keys. */
    public List<Boolean> open() {
        return OptionalBlock.when(decided.openProperties());
    }

    /** One item when the model does not keep undeclared keys. */
    public List<Boolean> notOpen() {
        return OptionalBlock.when(!decided.openProperties());
    }

    /** One item when the model refuses undeclared keys. */
    public List<Boolean> closed() {
        return OptionalBlock.when(decided.closed());
    }

    /** One item when the model skips undeclared keys. */
    public List<Boolean> skipping() {
        return OptionalBlock.when(!decided.openProperties() && !decided.closed());
    }

    /** One item when the decoder reads no member at all. */
    public List<Boolean> unread() {
        return OptionalBlock.when(decided.fields().isEmpty() && !decided.openProperties() && !decided.closed());
    }

    /** One item when an extra property refuses null. */
    public List<Boolean> nonNullExtras() {
        return OptionalBlock.when(decided.openProperties() && decided.typedAdditionalProperties()
                && !decided.additionalNullable());
    }

    /** One item when an extra property holds base64 data. */
    public List<Boolean> byteExtras() {
        return OptionalBlock.when(decided.typedAdditionalProperties() && decided.additionalBytes());
    }

    /** One item when an extra property holds durations. */
    public List<Boolean> durationExtras() {
        return OptionalBlock.when(decided.additionalDurations());
    }

    /** One item when an absent optional key takes its schema default on decoding. */
    public List<Boolean> defaultingNotes() {
        return OptionalBlock.when(decided.defaultsOptionalFields());
    }

    /** One item when the model masks secrets when printed. */
    public List<Boolean> maskedStrings() {
        return OptionalBlock.when(decided.hasSecrets());
    }

    /** One item when the model prints itself as it is. */
    public List<Boolean> plainStrings() {
        return OptionalBlock.when(!decided.hasSecrets());
    }

    /** The fields that are masked when the model is printed. */
    public List<DecidedModel.Field> maskedFields() {
        final List<DecidedModel.Field> masked = new ArrayList<>(decided.fields());
        masked.removeIf(field -> !field.redacted());
        return masked;
    }

    /** The fields of the model as the With, Without and UnmarshalJSON blocks need them. */
    public List<Field> fieldViews() {
        final List<Field> fields = new ArrayList<>();
        final List<DecidedModel.Field> declared = decided.fields();
        for (int i = 0; i < declared.size(); i++) {
            fields.add(new Field(declared.get(i), decided.defaultsOptionalFields(), false));
        }
        return fields;
    }

    /** One item when the model has a constructor. */
    public List<Boolean> constructors() {
        return OptionalBlock.when(decided.hasFields());
    }

    /** The parameters of the constructor, each with the separator that follows it. */
    public List<Field> constructorArguments() {
        final List<Field> arguments = new ArrayList<>();
        final List<DecidedModel.Field> declared = decided.constructorFields();
        for (int i = 0; i < declared.size(); i++) {
            arguments.add(new Field(declared.get(i), false, i + 1 < declared.size()));
        }
        return arguments;
    }

    /**
     * The fields an unset value gives their schema default when the model is written. An optional nullable
     * field with a default is among them: it is a {@code Nullable[T]} whose unset state is the zero value, so
     * unset writes the default and null writes null (D289). Only a required field is left out, as it is always
     * written.
     */
    public List<DecidedModel.Field> seededFields() {
        final List<DecidedModel.Field> seeded = new ArrayList<>(decided.presetFields());
        seeded.removeIf(DecidedModel.Field::required);
        return seeded;
    }

    /** One item when some field is rewritten as a duration. */
    public List<Boolean> durations() {
        return OptionalBlock.when(decided.hasDurations());
    }

    /** The fields that hold a duration. */
    public List<DecidedModel.Field> durationFields() {
        final List<DecidedModel.Field> fields = new ArrayList<>(decided.fields());
        fields.removeIf(field -> !field.holdsDuration());
        return fields;
    }

    /** One item when some field is rewritten as an exact decimal. */
    public List<Boolean> decimals() {
        return OptionalBlock.when(decided.hasDecimals());
    }

    /** The fields that hold a decimal. */
    public List<Field> decimalFields() {
        final List<Field> fields = new ArrayList<>();
        for (final DecidedModel.Field field : decided.fields()) {
            if (field.holdsDecimal()) {
                fields.add(new Field(field, false, false));
            }
        }
        return fields;
    }

    /** One item when some field holds a secret that is written as its value. */
    public List<Boolean> secrets() {
        return OptionalBlock.when(decided.hasSecretFields());
    }

    /** The fields that hold a secret. */
    public List<Field> secretFields() {
        final List<Field> fields = new ArrayList<>();
        for (final DecidedModel.Field field : decided.fields()) {
            if (field.holdsSecret()) {
                fields.add(new Field(field, false, false));
            }
        }
        return fields;
    }

    /** One item when the JSON of the struct is rewritten after it is encoded. */
    public List<Boolean> rewritten() {
        return OptionalBlock.when(decided.rewritesFields());
    }

    /** One item when the JSON of the struct is returned as it is encoded. */
    public List<Boolean> direct() {
        return OptionalBlock.when(!decided.rewritesFields());
    }

    /** A printed type, with the separator that follows it in a list. */
    public static final class Element {
        private final String type;
        private final String separator;

        Element(String type, boolean more) {
            this.type = type;
            this.separator = more ? ", " : "";
        }

        public String type() {
            return type;
        }

        public String separator() {
            return separator;
        }
    }

    /** One member of an enumeration. */
    public static final class Member {
        private final String name;
        private final String literal;
        private final List<String> docs;

        Member(String name, String literal, @javax.annotation.Nullable String text, DocText doc) {
            this.name = name;
            this.literal = literal;
            this.docs = OptionalBlock.of(isSet(text)
                    ? doc.line(DocText.Unescape.DOUBLE_QUOTED.apply(Objects.requireNonNull(text))) : null);
        }

        public String name() {
            return name;
        }

        public String literal() {
            return literal;
        }

        /** The description of the member as one line of a comment, when it has one. */
        public List<String> docs() {
            return java.util.Collections.unmodifiableList(docs);
        }

        /** One item when the member has no description, for the generated sentence. */
        public List<Boolean> undocumented() {
            return OptionalBlock.when(docs.isEmpty());
        }
    }

    /** One variant of a union. */
    public static final class Variant {
        private final DecidedModel.Variant variant;
        private final DocText doc;

        Variant(DecidedModel.Variant variant, DocText doc) {
            this.variant = variant;
            this.doc = doc;
        }

        public String name() {
            return variant.name();
        }

        public String typeText() {
            return variant.typeText();
        }

        public String typeComment() {
            return doc.comment(variant.typeText());
        }

        public String localName() {
            return Objects.toString(variant.localName(), "");
        }
    }

    /** One field of a struct, with the blocks its presence, nullability and default select. */
    public static final class Field {
        private final DecidedModel.Field field;
        private final boolean defaultsOptional;
        private final String separator;

        Field(DecidedModel.Field field, boolean defaultsOptional, boolean more) {
            this.field = field;
            this.defaultsOptional = defaultsOptional;
            this.separator = more ? ", " : "";
        }

        public String name() {
            return field.name();
        }

        public String argName() {
            return field.argName();
        }

        public String typeText() {
            return field.typeText();
        }

        public String valueTypeText() {
            return field.valueTypeText();
        }

        public String wireLiteral() {
            return field.wireLiteral();
        }

        public Map<String, String> fieldText() {
            return field.fieldText();
        }

        public String separator() {
            return separator;
        }

        /** One item when the field is required and may be set to null. */
        public List<Boolean> nulling() {
            return OptionalBlock.when(field.required() && field.nullable());
        }

        /** One item when the field may be left unset. */
        public List<Boolean> unsetting() {
            return OptionalBlock.when(!field.required());
        }

        /** One item when a null under the key is an error. */
        public List<Boolean> nullRefusals() {
            return OptionalBlock.when(field.required() && !field.nullable());
        }

        /** The name of the check the value on the wire must pass, when it has one. */
        public List<String> wireChecks() {
            return OptionalBlock.of(isSet(field.wireCheck()) ? field.wireCheck() : null);
        }

        /** One item when the value is decoded without a check of its own. */
        public List<Boolean> unchecked() {
            return OptionalBlock.when(!isSet(field.wireCheck()));
        }

        /** One item when a missing key is an error. */
        public List<Boolean> missingRefusals() {
            return OptionalBlock.when(field.required() && !isSet(field.defaultText()));
        }

        /** The default a missing required key takes, when it has one. */
        public List<String> requiredDefaults() {
            return OptionalBlock.of(field.required() && !field.nullable() && isSet(field.defaultText())
                    ? field.defaultText() : null);
        }

        /** The default a missing optional key takes, when decoding gives it one. */
        public List<String> optionalDefaults() {
            return OptionalBlock.of(!field.required() && defaultsOptional && isSet(field.defaultText())
                    ? field.defaultText() : null);
        }

        /** One item when a decimal field is written as a quoted string. */
        public List<Boolean> quoted() {
            return OptionalBlock.when(field.holdsDecimalString());
        }
    }

    /**
     * What the model template prints for one property of a struct beside its decided field. The
     * template reads it as {@code vendorExtensions.go}.
     */
    public static final class Property {
        private final CodegenProperty property;
        private final DocText doc;

        Property(CodegenProperty property, DocText doc) {
            this.property = property;
            this.doc = doc;
        }

        /** The inline enum the property declares, when it declares one. */
        public List<Object> inlineEnums() {
            final Object declared = property.vendorExtensions.get("decidedEnum");
            return isSet(declared) ? List.of(Objects.requireNonNull(declared)) : List.of();
        }

        /** The members of the inline enum the property declares. */
        public List<Member> members() {
            final Object declared = property.vendorExtensions.get("decidedEnum");
            return declared instanceof DecidedModel ? GoModelView.members((DecidedModel) declared, doc) : List.of();
        }

        /** The description of the property, when it has one. */
        public List<String> descriptions() {
            return OptionalBlock.of(isSet(property.description)
                    ? DocText.Unescape.DOUBLE_QUOTED.apply(property.description) : null);
        }

        /** The example of the property as a comment, when it has one. */
        public List<String> examples() {
            return OptionalBlock.of(isSet(property.example) ? doc.comment(property.example) : null);
        }

        /** The decided field of the property, when it has one. */
        public List<Object> fields() {
            final Object field = property.vendorExtensions.get("decided");
            return isSet(field) ? List.of(Objects.requireNonNull(field)) : List.of();
        }

        private DecidedModel.Field field() {
            return (DecidedModel.Field) Objects.requireNonNull(property.vendorExtensions.get("decided"), property.name);
        }

        /** One item when the property is deprecated. */
        public List<Boolean> deprecations() {
            return OptionalBlock.when(field().deprecated());
        }

        /** One item when only the server sets the property. */
        public List<Boolean> readOnlyNotes() {
            return OptionalBlock.when(field().readOnly());
        }

        /** One item when the server never returns the property. */
        public List<Boolean> writeOnlyNotes() {
            return OptionalBlock.when(field().writeOnly());
        }

        /** One item when the key is left out of the JSON while the field is unset. */
        public List<Boolean> omitted() {
            return OptionalBlock.when(!field().required() && !field().writesNull());
        }
    }
}

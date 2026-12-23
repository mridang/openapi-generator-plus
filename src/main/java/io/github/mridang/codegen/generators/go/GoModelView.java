package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelSentence;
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
    public boolean genericTuples() {
        return isSet(decided.genericArity());
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** One item when the model is a tuple written as a struct. */
    public boolean structTuples() {
        return decided.positional() && !isSet(decided.genericArity());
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
    public boolean enums() {
        return !decided.positional() && decided.enumeration();
    }

    /** One item when the model is a struct. */
    public boolean objects() {
        return plainObject();
    }

    /** One item when the model is a oneOf union. */
    public boolean exclusiveUnions() {
        return !decided.positional() && decided.exclusiveUnion();
    }

    /** One item when the model is the union of the subtypes of a discriminated base. */
    public boolean bases() {
        return !decided.positional() && decided.discriminatedBase();
    }

    /** One item when the model is an anyOf union. */
    public boolean inclusiveUnions() {
        return !decided.positional() && decided.inclusiveUnion();
    }

    /** What the comment of the model says: its description after its name, or the sentence of its kind. */
    public String docLine() {
        return isSet(model.description) ? model.classname + " " + doc.comment(model.description)
                : (bases() ? ModelSentence.ONE_OF : ModelSentence.of(decided)).about(model.classname);
    }

    /** The comment lines that say what the model does with keys it does not declare, in the order they are printed. */
    public List<String> undeclaredNotes() {
        final List<String> notes = new java.util.ArrayList<>();
        if (open()) {
            notes.add("// An undeclared key is kept in AdditionalProperties.");
        }
        if (decided.closed()) {
            notes.add("// An undeclared key is rejected (unevaluatedProperties:false).");
        }
        if (skipping()) {
            notes.add("// An undeclared key is skipped.");
        }
        return notes;
    }

    /** One item when the model is noted as deprecated. */
    public boolean deprecations() {
        return decided.notedDeprecated();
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

    /** The variant a missing or unlisted discriminator value selects, when there is one. */
    public List<String> defaultVariants() {
        final String fallback = decided.discriminatorDefault();
        return OptionalBlock.of(isSet(fallback) ? fallback : null);
    }

    /** One item when a missing or unlisted discriminator value is an error. */
    public boolean strictDiscriminators() {
        return !isSet(decided.discriminatorDefault());
    }

    /** One item when the model keeps undeclared keys. */
    public boolean open() {
        return decided.openProperties();
    }

    /** One item when the model keeps undeclared keys, which its struct then holds in a map. */
    public List<Boolean> openFieldLines() {
        return OptionalBlock.when(decided.openProperties());
    }

    /** The String method of a model that masks a secret: it prints a copy with every secret replaced. */
    public List<Boolean> secretStringLines() {
        return OptionalBlock.when(decided.hasSecrets());
    }

    /** The String method of a model with no secret: it prints the model as JSON. */
    public List<Boolean> plainStringLines() {
        return OptionalBlock.when(!decided.hasSecrets());
    }

    /** The marshal function of a model that keeps no undeclared keys. */
    public List<Boolean> closedJsonLines() {
        return OptionalBlock.when(!decided.openProperties());
    }

    /** The marshal function of a model whose fields are rewritten before they are encoded. */
    public List<Boolean> rewritesFieldLines() {
        return OptionalBlock.when(decided.rewritesFields());
    }

    /** The marshal function of a model whose fields are encoded as they are. */
    public List<Boolean> plainAliasLines() {
        return OptionalBlock.when(!decided.rewritesFields());
    }

    /** The decoder of a union that reads its discriminator and decodes the variant it names. */
    public List<Boolean> discriminatedLines() {
        return OptionalBlock.when(decided.discriminatedByMapping());
    }

    /** The decoder of a union that tries each variant in declaration order. */
    public List<Boolean> oneOfTryLines() {
        return OptionalBlock.when(!decided.discriminatedByMapping());
    }



    /** One item when the model skips undeclared keys. */
    public boolean skipping() {
        return !decided.openProperties() && !decided.closed();
    }

    /** One item when the decoder reads no member at all. */
    public boolean unread() {
        return decided.fields().isEmpty() && !decided.openProperties() && !decided.closed();
    }

    /** One item when an extra property refuses null. */
    public boolean nonNullExtras() {
        return decided.openProperties() && decided.typedAdditionalProperties()
                && !decided.additionalNullable();
    }

    /** One item when an extra property holds base64 data. */
    public boolean byteExtras() {
        return decided.typedAdditionalProperties() && decided.additionalBytes();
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


    /** The fields that hold a duration. */
    public List<DecidedModel.Field> durationFields() {
        final List<DecidedModel.Field> fields = new ArrayList<>(decided.fields());
        fields.removeIf(field -> !field.holdsDuration());
        return fields;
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
        private final String valueNote;

        Member(String name, String literal, @javax.annotation.Nullable String text, DocText doc) {
            this.name = name;
            this.literal = literal;
            this.docs = OptionalBlock.of(isSet(text)
                    ? doc.line(DocText.Unescape.DOUBLE_QUOTED.apply(Objects.requireNonNull(text))) : null);
            final String sentence = ModelSentence.aboutValue(DocText.Escape.BLOCK_END.apply(literal));
            this.valueNote = Character.toLowerCase(sentence.charAt(0)) + sentence.substring(1);
        }

        /** What the block comment of a member without a description says after its name. */
        public String valueNote() {
            return valueNote;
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

        /** Each form as a block of one line, or none when the form is empty. */
        public Map<String, List<String>> fieldLines() {
            return OptionalBlock.lines(fieldText());
        }

        public Map<String, String> fieldText() {
            return field.fieldText();
        }

        public String separator() {
            return separator;
        }

        /** One item when the field is required and may be set to null. */
        public boolean nulling() {
            return field.required() && field.nullable();
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        /** One item when the field may be left unset. */
        public boolean unsetting() {
            return !field.required();
        }

        /** One item when a null under the key is an error. */
        public boolean nullRefusals() {
            return field.required() && !field.nullable();
        }

        /** The name of the check the value on the wire must pass, when it has one. */
        @javax.annotation.Nullable
        public String wireChecks() {
            return isSet(field.wireCheck()) ? field.wireCheck() : null;
        }

        /** The values of this view by name, as blocks of one item or none. */
        public java.util.Map<String, List<Object>> opt() {
            return io.github.mridang.codegen.generators.DecidedFlags.value(this);
        }

        /** One item when the value is decoded without a check of its own. */
        public List<Boolean> unchecked() {
            return OptionalBlock.when(!isSet(field.wireCheck()));
        }

        /** One item when a missing key is an error. */
        public boolean missingRefusals() {
            return field.required() && !isSet(field.defaultText());
        }

        /** The default a missing required key takes, when it has one. */
        @javax.annotation.Nullable
        public String requiredDefaults() {
            return field.required() && !field.nullable() && isSet(field.defaultText())
                    ? field.defaultText() : null;
        }

        /** The default a missing optional key takes, when decoding gives it one. */
        @javax.annotation.Nullable
        public String optionalDefaults() {
            return !field.required() && defaultsOptional && isSet(field.defaultText())
                    ? field.defaultText() : null;
        }

        /** One item when a decimal field is written as a quoted string. */
        public boolean quoted() {
            return field.holdsDecimalString();
        }

        /** The option that writes a decimal field as a quoted string, or nothing. */
        public String quotedSuffix() {
            return quoted() ? ", Quoted: true" : "";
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
            return declared instanceof DecidedModel decidedModel ? GoModelView.members(decidedModel, doc) : List.of();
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
        public boolean deprecations() {
            return field().deprecated();
        }

        /** The flags of the shared views this view reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this, field());
        }



        /** One item when the key is left out of the JSON while the field is unset. */
        public boolean omitted() {
            return !field().required() && !field().writesNull();
        }

        /** The tag option that leaves the key out of the JSON while the field is unset, or nothing. */
        public String omitEmpty() {
            return omitted() ? ",omitempty" : "";
        }
    }
}

package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelSentence;
import io.github.mridang.codegen.generators.model.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.openapitools.codegen.CodegenModel;

/**
 * What the logicless model template loops over for one model, as {@code vendorExtensions.rust}. A list
 * of booleans has one item when its text is printed and none otherwise.
 */
public final class RustModelView {

    private final CodegenModel model;
    private final DocText docText;

    RustModelView(CodegenModel model, DocText docText) {
        this.model = model;
        this.docText = docText;
    }

    DecidedModel model() {
        return (DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided"));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    /** The decisions of the model, as the one context its file is written in. */
    public List<DecidedModel> decided() {
        final Object decided = model.vendorExtensions.get("decided");
        return decided instanceof DecidedModel decidedModel ? List.of(decidedModel) : List.of();
    }

    public boolean importsFlag() {
        return OptionalBlock.isSet(model.vendorExtensions.get("hasModelImportLines"));
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(model(), this);
    }

    /** The fields of a tuple as the items of its type. */
    public List<Map<String, Object>> tupleItems() {
        final List<Map<String, Object>> items = new ArrayList<>();
        final List<DecidedModel.Field> fields = model().fields();
        for (int i = 0; i < fields.size(); i++) {
            items.add(Map.of("typeText", fields.get(i).typeText(), "separator", i + 1 < fields.size() ? ", " : ""));
        }
        return items;
    }

    public List<RustEnumView> nestedEnums() {
        final List<RustEnumView> enums = new ArrayList<>();
        final DecidedModel decided = model();
        if (decided.positional() || (decided.object() && !decided.discriminatedBase())) {
            decided.nestedEnums().forEach(nested -> enums.add(new RustEnumView(nested, model, docText)));
        }
        return enums;
    }

    public List<RustEnumView> enumerations() {
        final DecidedModel decided = model();
        return !decided.positional() && decided.enumeration()
                ? List.of(new RustEnumView(decided, model, docText))
                : List.of();
    }

    public boolean struct() {
        final DecidedModel decided = model();
        return !decided.positional() && decided.object() && !decided.discriminatedBase();
    }

    public boolean mappedUnion() {
        final DecidedModel decided = model();
        return !decided.positional() && decided.exclusiveUnion() && decided.discriminatedByMapping();
    }

    public boolean plainUnion() {
        final DecidedModel decided = model();
        return !decided.positional() && decided.exclusiveUnion() && !decided.discriminatedByMapping();
    }

    public boolean exclusiveUnionShape() {
        final DecidedModel decided = model();
        return !decided.positional() && decided.exclusiveUnion();
    }

    public boolean baseUnion() {
        final DecidedModel decided = model();
        return !decided.positional() && decided.discriminatedBase();
    }

    public boolean inclusiveUnionShape() {
        final DecidedModel decided = model();
        return !decided.positional() && decided.inclusiveUnion();
    }

    /** What the comment of the model says: its description after its name, or the sentence of its kind. */
    public String docLine() {
        if (OptionalBlock.isSet(model.description)) {
            return model.classname + " " + docText.comment(RustTexts.text(model.description));
        }
        return (baseUnion() ? ModelSentence.ONE_OF : ModelSentence.of(model())).about(model.classname);
    }

    public List<Map<String, Object>> externalDocs() {
        if (model.externalDocumentation == null) {
            return List.of();
        }
        return List.of(Map.of(
                "url", RustTexts.text(model.externalDocumentation.getUrl()),
                "descriptionLine", docText.line(RustTexts.text(model.externalDocumentation.getDescription()))));
    }

    public boolean deprecations() {
        return model().notedDeprecated();
    }



    public boolean defaultDerive() {
        return !model().seedsDefaults() && model().defaultable();
    }



    private boolean additionalBytes() {
        final Shape shape = model().additionalShape();
        return shape != null && shape.bytes();
    }

    public boolean additionalBytesAttribute() {
        return additionalBytes();
    }

    /**
     * The deserializer of open additional properties, which reports a failure at its key. Properties of any
     * JSON value cannot fail and take none.
     */
    public String additionalPropertiesDeserializer() {
        if (additionalBytesAttribute()) {
            return ", deserialize_with = \"crate::object_serializer::extras::deserialize_base64\"";
        }
        final Shape additional = model().additionalShape();
        final boolean anyJson = additional == null || RustTexts.text(additional.typeText()).endsWith("JsonValue");
        return anyJson ? "" : ", deserialize_with = \"crate::object_serializer::extras::deserialize\"";
    }

    /** The Eq and Hash derives, written only when the model is hashable. */
    public String hashDerives() {
        return model().hashable() ? "Eq, Hash, " : "";
    }

    /** The derive list of a struct: Debug unless it holds a secret, Default when it is defaultable. */
    public String modelDerives() {
        return (model().hasSecrets() ? "" : "Debug, ")
                + "Clone, PartialEq, "
                + hashDerives()
                + (defaultDerive() ? "Default, " : "")
                + "serde::Serialize, serde::Deserialize";
    }

    public boolean openBytes() {
        return model().openProperties() && additionalBytes();
    }

    public boolean openPlain() {
        return model().openProperties() && !additionalBytes();
    }


    /**
     * The fields of a hand-written Debug impl, each shown or masked. The label is the name without the raw
     * identifier mark, as the derived Debug prints it.
     */
    public List<Map<String, Object>> debugFields() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedModel.Field field : model().fields()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("label", field.fieldBareName());
            row.put("value", debugValue(field));
            rows.add(row);
        }
        return rows;
    }

    /**
     * The value a hand-written Debug impl shows for a field: a plain one as it is, a redacted one that is set
     * as the mask and a redacted optional one that is not set as None.
     */
    static String debugValue(DecidedModel.Field field) {
        if (!field.redacted()) {
            return "&self." + field.name();
        }
        if (field.threeState()) {
            return "&self." + field.name() + ".as_ref().map(|held| held.as_ref().map(|_| \"***\"))";
        }
        return field.typeText().startsWith("Option<")
                ? "&self." + field.name() + ".as_ref().map(|_| \"***\")"
                : "&\"***\"";
    }

    public List<DecidedModel.Field> declaredFields() {
        return model().fields();
    }


    public boolean writtenDefault() {
        return model().hasFields() && model().seedsDefaults() && model().defaultable();
    }

    /** The variant a missing or unlisted discriminator value decodes as, when the schema names one. */
    public List<String> defaultVariants() {
        final String variant = model().discriminatorDefault();
        return OptionalBlock.of(OptionalBlock.isSet(variant) ? variant : null);
    }


    /** The variants of an undiscriminated oneOf, each with how its value is decoded. */
    public List<Map<String, Object>> decodedVariants() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedModel.Variant variant : model().variants()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("name", variant.name());
            row.put("typeText", variant.typeText());
            row.put("serdeLines", OptionalBlock.of(variant.bytesScalar() ? "#[serde(with = \"super::base64_serde\")]"
                    : variant.bytesList() ? "#[serde(with = \"super::base64_serde::vec\")]" : null));
            row.put("bytesScalar", when(variant.bytesScalar()));
            row.put("bytesList", when(variant.bytesList()));
            row.put("plain", when(!OptionalBlock.isSet(variant.bytesKind())));
            rows.add(row);
        }
        return rows;
    }

    /**
     * The {@code match_with} method of a union (D1103), as a list of the one map of its cases, empty
     * for a model that is no union. Rust tests every variant exactly, so every union has it. The
     * closure of a boxed variant is given the value inside the box.
     */
    public List<Map<String, Object>> matches() {
        if (!(exclusiveUnionShape() || inclusiveUnionShape()) || model().variants().isEmpty()) {
            return List.of();
        }
        final List<Map<String, Object>> cases = new ArrayList<>();
        for (final DecidedModel.Variant variant : model().variants()) {
            final String type = variant.typeText();
            cases.add(Map.of(
                    "name", variant.name(),
                    "snakeName", variant.snakeName(),
                    "handler", "on_" + variant.snakeName(),
                    "typeText", type.startsWith("Box<") ? type.substring(4, type.length() - 1) : type));
        }
        return List.of(Map.of("matchCases", cases));
    }

    /** The deprecation attribute of a schema, printed when the schema is deprecated. */
    public List<String> schemaDeprecationLines() {
        return OptionalBlock.of(deprecations() ? "#[deprecated(note = \"This schema is deprecated.\")]" : null);
    }

    /** The serialize call of an open schema that holds plain values, printed when it is open and holds no bytes. */
    public List<String> openPlainLines() {
        return OptionalBlock.of(openPlain() ? "crate::object_serializer::serialize_extras(value, DECLARED, serializer)" : null);
    }

    /** The debug field of the open properties, printed when the schema has open properties. */
    public List<String> additionalPropertiesDebugLines() {
        return OptionalBlock.of(model().openProperties() ? ".field(\"additional_properties\", &self.additional_properties)" : null);
    }

    /** The empty map of the open properties, printed when the schema has open properties. */
    public List<String> additionalPropertiesInitLines() {
        return OptionalBlock.of(model().openProperties() ? "additional_properties: std::collections::HashMap::new()," : null);
    }

    /** One item when the schema has no default variant for its discriminator, which prints the error arms. */
    public List<Boolean> discriminatorErrorBlock() {
        return OptionalBlock.when(!OptionalBlock.isSet(model().discriminatorDefault()));
    }
}

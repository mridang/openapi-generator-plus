package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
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

    private DecidedModel model() {
        return (DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided"));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    /** The decisions of the model, as the one context its file is written in. */
    public List<DecidedModel> decided() {
        final Object decided = model.vendorExtensions.get("decided");
        return decided instanceof DecidedModel ? List.of((DecidedModel) decided) : List.of();
    }

    public List<Boolean> imports() {
        return when(OptionalBlock.isSet(model.vendorExtensions.get("hasModelImportLines")));
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(model());
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(model());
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

    public List<Boolean> struct() {
        final DecidedModel decided = model();
        return when(!decided.positional() && decided.object() && !decided.discriminatedBase());
    }

    public List<Boolean> mappedUnion() {
        final DecidedModel decided = model();
        return when(!decided.positional() && decided.exclusiveUnion() && decided.discriminatedByMapping());
    }

    public List<Boolean> plainUnion() {
        final DecidedModel decided = model();
        return when(!decided.positional() && decided.exclusiveUnion() && !decided.discriminatedByMapping());
    }

    public List<Boolean> exclusiveUnion() {
        final DecidedModel decided = model();
        return when(!decided.positional() && decided.exclusiveUnion());
    }

    public List<Boolean> baseUnion() {
        final DecidedModel decided = model();
        return when(!decided.positional() && decided.discriminatedBase());
    }

    public List<Boolean> inclusiveUnion() {
        final DecidedModel decided = model();
        return when(!decided.positional() && decided.inclusiveUnion());
    }

    public List<String> descriptions() {
        return OptionalBlock.of(
                OptionalBlock.isSet(model.description) ? docText.comment(RustTexts.text(model.description)) : null);
    }

    public List<Boolean> undescribed() {
        return when(!OptionalBlock.isSet(model.description));
    }

    public List<Map<String, Object>> externalDocs() {
        if (model.externalDocumentation == null) {
            return List.of();
        }
        return List.of(Map.of(
                "url", RustTexts.text(model.externalDocumentation.getUrl()),
                "descriptionLine", docText.line(RustTexts.text(model.externalDocumentation.getDescription()))));
    }

    public List<Boolean> deprecations() {
        return when(model().notedDeprecated());
    }



    public List<Boolean> defaultDerive() {
        return when(!model().seedsDefaults() && model().defaultable());
    }



    private boolean additionalBytes() {
        final Shape shape = model().additionalShape();
        return shape != null && shape.bytes();
    }

    public List<Boolean> additionalBytesAttribute() {
        return when(additionalBytes());
    }

    public List<Boolean> openBytes() {
        return when(model().openProperties() && additionalBytes());
    }

    public List<Boolean> openPlain() {
        return when(model().openProperties() && !additionalBytes());
    }


    /** The fields of a hand-written Debug impl, each shown or masked. */
    public List<Map<String, Object>> debugFields() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedModel.Field field : model().fields()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("name", field.name());
            row.put("masked", when(field.redacted()));
            row.put("shown", when(!field.redacted()));
            rows.add(row);
        }
        return rows;
    }

    public List<DecidedModel.Field> declaredFields() {
        return model().fields();
    }


    public List<Boolean> writtenDefault() {
        return when(model().hasFields() && model().seedsDefaults() && model().defaultable());
    }

    /** The property that selects the variant of a mapped union. */
    public String tagKey() {
        return RustTexts.text(model().discriminator());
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
            row.put("bytesScalar", when(variant.bytesScalar()));
            row.put("bytesList", when(variant.bytesList()));
            row.put("plain", when(!OptionalBlock.isSet(variant.bytesKind())));
            rows.add(row);
        }
        return rows;
    }
}

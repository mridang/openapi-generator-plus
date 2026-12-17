package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * One Swift model as the logicless model templates print it: which declaration it becomes, its
 * documentation, and its fields, members and variants as rows. Every choice is a list of no items or
 * one.
 */
public final class SwiftModelView {

    private final CodegenModel model;
    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> line;

    SwiftModelView(CodegenModel model, UnaryOperator<String> comment, UnaryOperator<String> line) {
        this.model = model;
        this.comment = comment;
        this.line = line;
    }

    @Nullable
    private DecidedModel decided() {
        final Object decided = model.vendorExtensions.get("decided");
        return decided instanceof DecidedModel ? (DecidedModel) decided : null;
    }

    private DecidedModel required() {
        return Objects.requireNonNull(decided());
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private List<SwiftModelView> self(boolean printed) {
        return printed ? List.of(this) : List.of();
    }

    /** This model, when it is declared as an enum. */
    public List<SwiftModelView> enumerations() {
        final DecidedModel d = decided();
        return self(d != null && d.enumeration());
    }

    /** This model, when it is declared as a struct or a tuple. */
    public List<SwiftModelView> objects() {
        final DecidedModel d = decided();
        return self(d != null && d.object() && !d.discriminatedBase());
    }

    /** This model, when it is declared as a union of exactly one variant at a time. */
    public List<SwiftModelView> oneOfs() {
        final DecidedModel d = decided();
        return self(d != null && ((d.object() && d.discriminatedBase()) || d.exclusiveUnion()));
    }

    /** This model, when it is declared as a union that keeps every variant that matches. */
    public List<SwiftModelView> anyOfs() {
        final DecidedModel d = decided();
        return self(d != null && d.inclusiveUnion());
    }

    /** The name of the Swift type. */
    public String classname() {
        return model.classname;
    }

    private boolean described() {
        return SwiftOperationView.truthy(model.description);
    }

    /** The description as comment text, when the schema has one. */
    public List<String> descriptions() {
        return OptionalBlock.of(described() ? comment.apply(model.description) : null);
    }

    /** One item when the schema has no description, for the default sentence. */
    public List<Boolean> undescribed() {
        return when(!described());
    }

    /** One item when the schema is deprecated. */
    public List<Boolean> deprecations() {
        return when(required().notedDeprecated());
    }

    /** The external documentation of the schema, when it has any. */
    public List<Map<String, Object>> externalDocs() {
        if (model.externalDocumentation == null) {
            return List.of();
        }
        return List.of(Map.of(
                "url", Objects.toString(model.externalDocumentation.getUrl(), ""),
                "description", line.apply(DocText.Unescape.DOUBLE_QUOTED.apply(
                        Objects.toString(model.externalDocumentation.getDescription(), "")))));
    }

    /** The enum the model is declared as. */
    public SwiftEnumView enumBody() {
        return new SwiftEnumView(required(), line);
    }

    /** The enums declared for properties of the model. */
    public List<SwiftEnumView> nestedEnums() {
        final List<SwiftEnumView> enums = new ArrayList<>();
        for (final DecidedModel nested : required().nestedEnums()) {
            enums.add(new SwiftEnumView(nested, line));
        }
        return enums;
    }

    /** This model, when it is a tuple. */
    public List<SwiftModelView> tupleTypes() {
        return self(required().positional());
    }

    /** This model, when it is a struct. */
    public List<SwiftModelView> structs() {
        return self(!required().positional());
    }

    /** The declared properties as they are stored, with their documentation. */
    public List<Map<String, Object>> properties() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final CodegenProperty var : model.vars) {
            rows.add(property(var, comment, line));
        }
        return rows;
    }

    static Map<String, Object> property(
            CodegenProperty var, UnaryOperator<String> comment, UnaryOperator<String> line) {
        final DecidedModel.Field field =
                (DecidedModel.Field) Objects.requireNonNull(var.vendorExtensions.get("decided"));
        final List<Map<String, Object>> examples = new ArrayList<>();
        final Object plural = var.vendorExtensions.get("pluralExamples");
        if (plural instanceof List) {
            for (final Object entry : (List<?>) plural) {
                final Map<?, ?> example = (Map<?, ?>) entry;
                examples.add(Map.of(
                        "summary", line.apply(Objects.toString(example.get("summary"), "")),
                        "description", line.apply(Objects.toString(example.get("description"), "")),
                        "value", Objects.toString(example.get("value"), "")));
            }
        }
        return Map.of(
                "descriptions", OptionalBlock.of(
                        SwiftOperationView.truthy(var.description) ? comment.apply(var.description) : null),
                "examples", OptionalBlock.of(
                        SwiftOperationView.truthy(var.example) ? comment.apply(var.example) : null),
                "pluralExamples", examples,
                "readOnlyNotes", when(field.notedReadOnly()),
                "writeOnlyNotes", when(field.notedWriteOnly()),
                "deprecations", when(field.deprecated()),
                "boxed", when(field.boxed()),
                "constants", when(!field.boxed()),
                "name", field.name(),
                "typeText", field.typeText());
    }

    private static List<SwiftFieldView> rows(List<DecidedModel.Field> fields) {
        final List<SwiftFieldView> rows = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            rows.add(new SwiftFieldView(fields.get(i), i, i == fields.size() - 1));
        }
        return rows;
    }

    /** The stored fields, in declaration order. */
    public List<SwiftFieldView> storedFields() {
        return rows(required().fields());
    }

    /** The stored fields, the required ones first. */
    public List<SwiftFieldView> requiredThenOptional() {
        return rows(required().requiredThenOptional());
    }

    /** One item when a stored field is a tuple, so equality is written out. */
    public List<Boolean> tupleFields() {
        return when(required().hasTupleField());
    }

    /** One item when the model declares properties. */
    public List<Boolean> keyed() {
        return when(required().hasFields());
    }

    /** One item when the model reads and writes itself. */
    public List<Boolean> coded() {
        return when(required().coded());
    }

    /** One item when a property is a password. */
    public List<Boolean> passwords() {
        return when(required().hasPassword());
    }

    private boolean open() {
        return required().openProperties();
    }

    /** One item when the model keeps undeclared keys and refuses none. */
    public List<Boolean> openModels() {
        return when(open());
    }

    /** One item when undeclared keys are refused. */
    public List<Boolean> closedModels() {
        return when(!open() && required().closed());
    }

    /** One item when undeclared keys are ignored. */
    public List<Boolean> ignoringModels() {
        return when(!open() && !required().closed());
    }

    /** The additional properties of the model, when it keeps them. */
    public List<Map<String, Object>> additionals() {
        if (!open()) {
            return List.of();
        }
        final DecidedModel d = required();
        final var shape = d.additionalShape();
        return List.of(additional(
                d.hasFields(), shape == null ? null : shape.typeText() + (d.additionalNullable() ? "?" : "")));
    }

    static Map<String, Object> additional(boolean hasFields, @Nullable String valueType) {
        return Map.of(
                "type", valueType == null ? "AnyCodable" : valueType,
                "lead", hasFields ? ", " : "",
                "declaredKeys", when(hasFields),
                "noKeys", when(!hasFields));
    }

    /** The types a union can be built from without naming the variant, each with its comment text. */
    public List<Map<String, Object>> distinctTypes() {
        final List<Map<String, Object>> types = new ArrayList<>();
        for (final String type : required().distinctVariantTypes()) {
            types.add(Map.of("type", type, "doc", comment.apply(type)));
        }
        return types;
    }

    /** The variants of a union. */
    public List<Map<String, Object>> variants() {
        final List<Map<String, Object>> variants = new ArrayList<>();
        for (final var variant : required().variants()) {
            variants.add(Map.of(
                    "name", variant.name(),
                    "typeText", variant.typeText(),
                    "tuples", when(variant.tuple()),
                    "singles", when(!variant.tuple())));
        }
        return variants;
    }

    /** One item when a variant of the union is a tuple. */
    public List<Boolean> tupleVariants() {
        return when(required().hasTupleVariant());
    }

    /** One item when no variant of the union is a tuple. */
    public List<Boolean> plainVariants() {
        return when(!required().hasTupleVariant());
    }

    /** The discriminator the union is read by, when it declares a mapping. */
    public List<Map<String, Object>> mappings() {
        final DecidedModel d = required();
        if (!d.discriminatedByMapping()) {
            return List.of();
        }
        final String fallback = d.discriminatorDefault();
        final boolean defaulted = SwiftOperationView.truthy(fallback);
        final List<Map<String, Object>> cases = new ArrayList<>();
        for (final var mapping : d.discriminatorMapping()) {
            cases.add(Map.of("value", mapping.value(), "typeName", mapping.typeName()));
        }
        return List.of(Map.of(
                "discriminator", Objects.toString(d.discriminator(), ""),
                "discriminatorMapping", cases,
                "defaults", OptionalBlock.of(defaulted ? fallback : null),
                "undefaulted", when(!defaulted)));
    }

    /** One item when the union is read by trying each variant. */
    public List<Boolean> unmapped() {
        return when(!required().discriminatedByMapping());
    }
}

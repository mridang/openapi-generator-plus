package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * How one model record is built when it is decoded: its constructor and the setter of each property.
 *
 * <p>The source generator of System.Text.Json passes every {@code init} property through an object
 * initializer, which overwrites the default of a property the payload leaves out and refuses the
 * dictionary of undeclared properties. The shape names each {@code init} accessor instead, so a model is
 * built by its parameterless constructor and only the properties that arrived are set.
 */
public final class CSharpJsonShape {

    /**
     * One property the decoder sets.
     *
     * @param name the property
     * @param wireLiteral the name on the wire, escaped for a string literal
     * @param typeText the qualified type
     * @param ownerText the qualified record that declares the property, which a derived record inherits it from
     */
    public record Property(String name, String wireLiteral, String typeText, String ownerText) {
    }

    /**
     * The dictionary of undeclared properties of a model.
     *
     * @param name the property that holds it
     * @param typeText the qualified type
     * @param ownerText the qualified record that declares it
     */
    public record Extension(String name, String typeText, String ownerText) {
    }

    /**
     * The typed dictionary of undeclared properties, which the raw one is converted from and to.
     *
     * @param valueText the qualified type of its values
     * @param nullableText whether a null value is accepted, as a C# literal
     */
    public record Typed(String valueText, String nullableText) {
    }

    private final String modelName;
    private final String typeText;
    private final boolean built;
    private final List<Property> properties;
    private final List<Property> declared;
    private final List<Extension> extensions;
    private final List<Extension> declaredExtensions;
    private final List<Typed> typed;

    private CSharpJsonShape(Builder from, DecidedModel view) {
        this.modelName = from.model.classname;
        this.typeText = from.types.modelText(modelName);
        this.built = !view.discriminatedBase();
        this.properties = List.copyOf(from.properties);
        this.declared = List.copyOf(
                from.properties.stream().filter(property -> property.ownerText().equals(typeText)).toList());
        this.extensions = List.copyOf(from.extensions);
        this.declaredExtensions = List.copyOf(
                from.extensions.stream().filter(extension -> extension.ownerText().equals(typeText)).toList());
        this.typed = List.copyOf(from.typed);
    }

    /** The class name of the model, which the methods of its shape are named after. */
    public String modelName() {
        return modelName;
    }

    /** The qualified name of the model. */
    public String typeText() {
        return typeText;
    }

    /** One item when the decoder builds the model itself; a discriminated base is decoded as one of its subtypes. */
    public List<Boolean> builds() {
        return OptionalBlock.when(built);
    }

    /** Every property the decoder sets, the inherited ones included. */
    public List<Property> properties() {
        return properties;
    }

    /** The properties this model declares, whose accessors belong to it. */
    public List<Property> declared() {
        return declared;
    }

    /** The dictionary of undeclared properties, at most one, inherited or not. */
    public List<Extension> extensions() {
        return extensions;
    }

    /** The dictionary of undeclared properties this model declares, at most one. */
    public List<Extension> declaredExtensions() {
        return declaredExtensions;
    }

    /** The typed dictionary of undeclared properties, at most one. */
    public List<Typed> typed() {
        return typed;
    }

    private static final class Builder {
        private final CodegenModel model;
        private final CSharpJsonTypes types;
        private final List<Property> properties = new ArrayList<>();
        private final List<Extension> extensions = new ArrayList<>();
        private final List<Typed> typed = new ArrayList<>();

        Builder(CodegenModel model, CSharpJsonTypes types) {
            this.model = model;
            this.types = types;
        }
    }

    private static DecidedModel decided(CodegenModel model) {
        return Objects.requireNonNull((DecidedModel) model.vendorExtensions.get("decided"));
    }

    /** The enums a model can name without a qualifier, its own before those of its bases, each with its owner. */
    static Map<String, String> nestedEnums(CodegenModel model, Function<String, CodegenModel> byName) {
        final Map<String, String> out = new HashMap<>();
        for (CodegenModel at = model; at != null; at = parent(at, byName)) {
            /* Only a record prints the enums of its properties; a union names those of its variants. */
            if (decided(at).object()) {
                for (final DecidedModel nested : decided(at).nestedEnums()) {
                    out.putIfAbsent(nested.typeName(), at.classname);
                }
            }
        }
        return out;
    }

    @Nullable
    private static CodegenModel parent(CodegenModel model, Function<String, CodegenModel> byName) {
        final String parent = decided(model).parent();
        return parent == null ? null : byName.apply(parent.substring(parent.lastIndexOf('.') + 1));
    }

    /**
     * The shape of a model, or null for one that is no record of properties: an enum or a union, which its
     * own converter reads.
     *
     * @param model the model
     * @param byName finds a model by its class name
     * @param types the types of the context, which gain the types of the properties
     * @param literal escapes a text for a string literal
     */
    @Nullable
    static CSharpJsonShape of(CodegenModel model, Function<String, CodegenModel> byName, CSharpJsonTypes types,
            UnaryOperator<String> literal) {
        final DecidedModel view = decided(model);
        if (!view.object()) {
            return null;
        }
        final Builder out = new Builder(model, types);
        final Map<String, String> taken = new HashMap<>();
        for (CodegenModel at = model; at != null; at = parent(at, byName)) {
            final DecidedModel owner = decided(at);
            /* A union is a base with no member of its own: each variant declares every property it has. */
            if (!owner.object()) {
                continue;
            }
            final Map<String, String> nested = nestedEnums(at, byName);
            for (final DecidedModel.Field field : owner.fields()) {
                if (!field.inherited() && taken.putIfAbsent(field.wireName(), field.name()) == null) {
                    out.properties.add(new Property(field.name(), literal.apply(field.wireName()),
                            qualified(types, field.typeText(), nested), types.modelText(at.classname)));
                }
            }
            if (owner.openProperties() && out.extensions.isEmpty()) {
                addExtension(out, owner, at, nested);
            }
        }
        return new CSharpJsonShape(out, view);
    }

    private static void addExtension(Builder out, DecidedModel owner, CodegenModel at, Map<String, String> nested) {
        final String map = qualified(out.types, Objects.requireNonNull(owner.additionalPropertiesMapType()), nested);
        if (!owner.typedAdditionalProperties()) {
            out.extensions.add(new Extension("AdditionalProperties", map, out.types.modelText(at.classname)));
            return;
        }
        out.extensions.add(new Extension("AdditionalPropertiesWire",
                qualified(out.types, "Dictionary<string, JsonElement>", Map.of()), out.types.modelText(at.classname)));
        final String value = map.substring(map.indexOf('<') + 1, map.length() - 1);
        out.typed.add(new Typed(CSharpJsonTypes.split(value).getLast(), owner.additionalNullable() ? "true" : "false"));
    }

    /** The type as the shapes write it: qualified when the serializer handles it, else as the model prints it. */
    private static String qualified(CSharpJsonTypes types, String text, Map<String, String> nested) {
        final CSharpJsonTypes.Resolved resolved = types.add(text, nested);
        return resolved == null ? text : resolved.text();
    }
}

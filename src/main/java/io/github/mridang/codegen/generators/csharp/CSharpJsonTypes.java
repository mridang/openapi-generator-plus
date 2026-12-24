package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * The closed set of types the generated {@code JsonSerializerContext} describes.
 *
 * <p>The source generator of System.Text.Json works on the types a context names, and Native AOT has no
 * reflection to fall back to, so every type that can reach the serializer is listed: each model and nested
 * enum, each type a property, parameter or response is printed as, and every element type inside one.
 * Each type is written fully qualified, because a model may share its name with a type of the base class
 * library, and has a property name of its own, because the source generator names a type by its simple name
 * and two models may each declare a {@code StatusEnum}.
 */
final class CSharpJsonTypes {

    /** The scalars the type mapping prints, by the name it prints and the qualified name. */
    private static final Map<String, String> VALUE_SCALARS = Map.ofEntries(
            Map.entry("bool", "bool"), Map.entry("byte", "byte"), Map.entry("sbyte", "sbyte"),
            Map.entry("short", "short"), Map.entry("ushort", "ushort"), Map.entry("int", "int"),
            Map.entry("uint", "uint"), Map.entry("long", "long"), Map.entry("ulong", "ulong"),
            Map.entry("float", "float"), Map.entry("double", "double"), Map.entry("decimal", "decimal"),
            Map.entry("char", "char"), Map.entry("Guid", "global::System.Guid"),
            Map.entry("DateTime", "global::System.DateTime"),
            Map.entry("DateTimeOffset", "global::System.DateTimeOffset"),
            Map.entry("DateOnly", "global::System.DateOnly"), Map.entry("TimeOnly", "global::System.TimeOnly"),
            Map.entry("TimeSpan", "global::System.TimeSpan"),
            Map.entry("JsonElement", "global::System.Text.Json.JsonElement"));

    private static final Map<String, String> REFERENCE_SCALARS = Map.of(
            "string", "string", "object", "object", "byte[]", "byte[]",
            "string[]", "string[]", "object[]", "object[]",
            "Uri", "global::System.Uri", "IPAddress", "global::System.Net.IPAddress",
            "JsonNode", "global::System.Text.Json.Nodes.JsonNode",
            "JsonObject", "global::System.Text.Json.Nodes.JsonObject",
            "JsonArray", "global::System.Text.Json.Nodes.JsonArray");

    private static final Map<String, String> CONTAINERS = Map.of(
            "List", "global::System.Collections.Generic.List",
            "Dictionary", "global::System.Collections.Generic.Dictionary",
            "SortedDictionary", "global::System.Collections.Generic.SortedDictionary",
            "HashSet", "global::System.Collections.Generic.HashSet");

    /** The free-form values a caller can put where the document allows any value. */
    private static final List<String> FREE_FORM = List.of(
            "object", "string", "bool", "byte", "sbyte", "short", "ushort", "int", "uint", "long", "ulong",
            "float", "double", "decimal", "char", "byte[]", "Guid", "DateTime", "DateTimeOffset", "DateOnly",
            "TimeOnly", "TimeSpan", "Uri", "IPAddress", "JsonElement", "JsonNode", "JsonObject", "JsonArray",
            "object[]", "string[]", "List<object>", "List<string>", "Dictionary<string, object>", "Dictionary<string, string>",
            "Dictionary<string, JsonElement>", "SortedDictionary<string, object>");

    /**
     * One type as C# writes it.
     *
     * @param text the qualified text, with no mark on a nullable reference
     * @param label the words of the type, joined, from which its property name is made
     * @param valueType whether it is a value type, so its nullable form is a type of its own
     */
    record Resolved(String text, String label, boolean valueType) {
    }

    /**
     * One row of the context.
     *
     * @param typeText the qualified type
     * @param propertyNames the name of its property, or none for a scalar, whose converter the source
     *     generator finds by the name it gives the property itself
     */
    public record Entry(String typeText, List<String> propertyNames) {
        public Entry {
            propertyNames = List.copyOf(propertyNames);
        }
    }

    /** One item type of a list, set or map the serializer rebuilds or converts. */
    public record Item(String typeText) {
    }

    private final String rootNamespace;
    private final String secretType;
    private final Set<String> models;
    private final Predicate<String> valueModel;
    private final Map<String, Resolved> found = new TreeMap<>();
    private final Set<String> lists = new TreeSet<>();
    private final Set<String> maps = new TreeSet<>();
    private final Set<String> sets = new TreeSet<>();
    private final Set<String> patchValues = new TreeSet<>();

    /**
     * Starts the set with the free-form values.
     *
     * @param rootNamespace the namespace of the SDK
     * @param secretType the name of the type that holds a secret text
     * @param models the class names of every model
     * @param valueModel tells a model that is an enum from one that is a class
     */
    CSharpJsonTypes(String rootNamespace, String secretType, Collection<String> models, Predicate<String> valueModel) {
        this.rootNamespace = rootNamespace;
        this.secretType = secretType;
        this.models = new HashSet<>(models);
        this.valueModel = valueModel;
        FREE_FORM.forEach(text -> add(text, Map.of()));
        add(secretType, Map.of());
    }

    /**
     * Adds a printed type and every type inside it. A type that is not JSON, such as a stream, adds only
     * what it is made of.
     *
     * @param text the type as a model or an operation prints it
     * @param nested the enums in scope that a model declares inline, by name, each with that model's name
     * @return the type written out in full, or null when it is not one the serializer handles
     */
    @Nullable
    Resolved add(String text, Map<String, String> nested) {
        String type = text.strip();
        if (type.startsWith("global::")) {
            type = type.substring("global::".length());
        }
        if (type.endsWith("?")) {
            final Resolved inner = add(type.substring(0, type.length() - 1), nested);
            return inner == null || !inner.valueType() ? inner
                    : keep(new Resolved(inner.text() + "?", "Nullable" + inner.label(), true));
        }
        if (type.startsWith("(") && type.endsWith(")")) {
            return tuple(split(type.substring(1, type.length() - 1)), nested);
        }
        final int open = type.indexOf('<');
        if (open < 0 || !type.endsWith(">")) {
            final Resolved named = named(type, nested);
            return named == null ? null : keep(named);
        }
        final List<String> arguments = split(type.substring(open + 1, type.length() - 1));
        final String generic = type.substring(type.lastIndexOf('.', open) + 1, open);
        if ("ValueTuple".equals(generic)) {
            return tuple(arguments, nested);
        }
        return container(generic, arguments, nested);
    }

    @Nullable
    private Resolved container(String generic, List<String> arguments, Map<String, String> nested) {
        final List<Resolved> resolved = resolve(arguments, nested);
        if (resolved == null) {
            return null;
        }
        if (ModelDescriptor.THREE_STATE_TYPE.equals(generic)) {
            patchValues.add(texts(resolved));
            return keep(new Resolved("global::" + rootNamespace + "." + generic + "<" + texts(resolved) + ">",
                    generic + labels(resolved), true));
        }
        final String qualified = CONTAINERS.get(generic);
        if (qualified == null) {
            return null;
        }
        final String item = resolved.getLast().text();
        switch (generic) {
            case "List" -> lists.add(item);
            case "Dictionary" -> maps.add(item);
            case "HashSet" -> {
                /* A set is read and written through a list of the same items. */
                sets.add(item);
                lists.add(item);
                keep(new Resolved(CONTAINERS.get("List") + "<" + item + ">",
                        "List" + resolved.getLast().label(), false));
            }
            default -> {
                /* The other containers are only written. */
            }
        }
        return keep(new Resolved(qualified + "<" + texts(resolved) + ">", generic + labels(resolved), false));
    }

    @Nullable
    private Resolved tuple(List<String> items, Map<String, String> nested) {
        final List<Resolved> resolved = resolve(items, nested);
        if (resolved == null) {
            return null;
        }
        /* The literal form nests the eighth item and those after it by itself, but cannot spell one item. */
        return keep(new Resolved(
                resolved.size() == 1 ? "global::System.ValueTuple<" + texts(resolved) + ">" : "(" + texts(resolved) + ")",
                "Tuple" + labels(resolved), true));
    }

    /** Every argument resolved, or null when one of them is no JSON type; the others are still added. */
    @Nullable
    private List<Resolved> resolve(List<String> arguments, Map<String, String> nested) {
        final List<Resolved> out = new ArrayList<>();
        boolean complete = true;
        for (final String argument : arguments) {
            final Resolved resolved = add(argument, nested);
            if (resolved == null) {
                complete = false;
            } else {
                out.add(resolved);
            }
        }
        return complete ? out : null;
    }

    @Nullable
    private Resolved named(String type, Map<String, String> nested) {
        final String owner = nested.get(type);
        if (owner != null) {
            return new Resolved(modelText(owner) + "." + type, owner + type, true);
        }
        final String simple = type.substring(type.lastIndexOf('.') + 1);
        final boolean qualifiedModel = type.equals("Models." + simple)
                || type.equals(rootNamespace + ".Models." + simple);
        if (models.contains(simple) && (qualifiedModel || type.equals(simple))) {
            return new Resolved(modelText(simple), simple, valueModel.test(simple));
        }
        if (type.equals(secretType)) {
            return new Resolved("global::" + rootNamespace + "." + secretType, secretType, false);
        }
        if (VALUE_SCALARS.containsKey(simple)) {
            return new Resolved(VALUE_SCALARS.get(simple), capital(simple), true);
        }
        if (REFERENCE_SCALARS.containsKey(simple)) {
            return new Resolved(REFERENCE_SCALARS.get(simple), capital(simple.replace("[]", "Array")), false);
        }
        return null;
    }

    /** The qualified name of a model. */
    String modelText(String classname) {
        return "global::" + rootNamespace + ".Models." + classname;
    }

    private Resolved keep(Resolved type) {
        found.putIfAbsent(type.text(), type);
        return type;
    }

    /** The types of the context in the order of their text, each compound one with a property name no other one has. */
    List<Entry> entries() {
        final List<Entry> out = new ArrayList<>();
        final Set<String> taken = new HashSet<>();
        for (final Resolved type : found.values()) {
            if (VALUE_SCALARS.containsValue(type.text()) || REFERENCE_SCALARS.containsValue(type.text())) {
                out.add(new Entry(type.text(), List.of()));
                continue;
            }
            String name = type.label() + "Json";
            for (int next = 2; !taken.add(name); next++) {
                name = type.label() + "Json" + next;
            }
            out.add(new Entry(type.text(), List.of(name)));
        }
        return out;
    }

    /** The item types of every list. */
    List<Item> listItems() {
        return lists.stream().map(Item::new).toList();
    }

    /** The value types of every map with text keys. */
    List<Item> mapValues() {
        return maps.stream().map(Item::new).toList();
    }

    /** The item types of every set. */
    List<Item> setItems() {
        return sets.stream().map(Item::new).toList();
    }

    /** The value types of every property that keeps absent, null and a value apart. */
    List<Item> patchValues() {
        return patchValues.stream().map(Item::new).toList();
    }

    private static String texts(List<Resolved> types) {
        return String.join(", ", types.stream().map(Resolved::text).toList());
    }

    private static String labels(List<Resolved> types) {
        return String.join("", types.stream().map(Resolved::label).toList());
    }

    private static String capital(String word) {
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    /** The parts of a list of type arguments, split at the commas that are not inside another type. */
    static List<String> split(String text) {
        final List<String> out = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '<' || c == '(') {
                depth++;
            } else if (c == '>' || c == ')') {
                depth--;
            } else if (c == ',' && depth == 0) {
                out.add(text.substring(start, i).strip());
                start = i + 1;
            }
        }
        out.add(text.substring(start).strip());
        return out;
    }
}

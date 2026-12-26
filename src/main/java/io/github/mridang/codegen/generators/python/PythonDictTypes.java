package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.model.DecidedModel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * The {@code TypedDict} form of the models (D1125). An object model has a dict of its wire names, a
 * union has the dicts of its variants, and a discriminated base has its own dict and those of its
 * subtypes. A printed type that names one of them is widened so that the dict is accepted too.
 */
final class PythonDictTypes {

    private static final String SUFFIX = "Dict";
    private static final String LONG_SUFFIX = "TypedDict";

    private final Map<String, DecidedModel> models = new LinkedHashMap<>();
    private final Map<String, String> names = new HashMap<>();

    /** Forgets every model of an earlier run and names the dict of each model that has one. */
    void decide(Collection<DecidedModel> decided) {
        models.clear();
        names.clear();
        final Set<String> taken = new LinkedHashSet<>();
        for (final DecidedModel model : decided) {
            models.put(model.typeName(), model);
            taken.add(model.typeName());
            model.nestedEnums().forEach(nested -> taken.add(nested.typeName()));
        }
        final Set<String> having = new LinkedHashSet<>();
        models.values().stream()
                .filter(model -> !model.enumeration() && !model.positional())
                .filter(DecidedModel::object)
                .forEach(model -> having.add(model.typeName()));
        /* A union has a dict once one of its variants has one, and a union may hold another. */
        boolean grew = true;
        while (grew) {
            grew = false;
            for (final DecidedModel model : models.values()) {
                if (isUnion(model) && !having.contains(model.typeName())
                        && model.variants().stream().anyMatch(variant -> having.contains(variant.typeText()))) {
                    having.add(model.typeName());
                    grew = true;
                }
            }
        }
        for (final String model : having) {
            String name = model + SUFFIX;
            if (taken.contains(name)) {
                name = model + LONG_SUFFIX;
            }
            while (taken.contains(name)) {
                name += "_";
            }
            taken.add(name);
            names.put(model, name);
        }
    }

    private static boolean isUnion(DecidedModel model) {
        return !model.enumeration() && !model.positional() && (model.exclusiveUnion() || model.inclusiveUnion());
    }

    /** The name of the dict of the model, or null when it has none. */
    @Nullable
    String nameOf(String model) {
        return names.get(model);
    }

    /**
     * A printed type with every model that has a dict widened to {@code Union[Model, ModelDict]}, and the
     * containers around it made covariant, so that a list or map of dicts, models or both is accepted.
     * A type that names no such model is returned as it is, unless it is a field of a dict, where a set
     * also takes a list, which is what a literal writes.
     *
     * @param type the printed type
     * @param field whether it is the type of a key of a dict
     * @param used receives the models whose dict the result names
     */
    String widen(String type, boolean field, Set<String> used) {
        final String text = type.strip();
        final int open = text.indexOf('[');
        if (open < 0) {
            final String dict = names.get(text);
            if (dict == null) {
                return text;
            }
            used.add(text);
            return "Union[" + text + ", " + dict + "]";
        }
        final String head = text.substring(0, open);
        final List<String> arguments = split(text.substring(open + 1, text.length() - 1));
        final List<String> widened = new ArrayList<>(arguments);
        switch (head) {
            case "Optional", "Union", "List", "Set" -> widened.replaceAll(argument -> widen(argument, field, used));
            case "Dict" -> widened.set(1, widen(arguments.get(1), field, used));
            default -> {
                return text;
            }
        }
        final boolean changed = !widened.equals(arguments);
        final String inner = String.join(", ", widened);
        return switch (head) {
            case "List" -> changed ? "typing.Sequence[" + inner + "]" : text;
            case "Dict" -> changed ? "typing.Mapping[" + inner + "]" : text;
            case "Set" -> changed ? "Union[Set[" + String.join(", ", arguments) + "], typing.Sequence[" + inner + "]]"
                    : field ? "Union[Set[" + inner + "], List[" + inner + "]]" : text;
            default -> head + "[" + inner + "]";
        };
    }

    private static List<String> split(String arguments) {
        final List<String> out = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < arguments.length(); i++) {
            final char c = arguments.charAt(i);
            if (c == '[' || c == '(') {
                depth++;
            } else if (c == ']' || c == ')') {
                depth--;
            } else if (c == ',' && depth == 0) {
                out.add(arguments.substring(start, i).strip());
                start = i + 1;
            }
        }
        out.add(arguments.substring(start).strip());
        return out;
    }

    /**
     * What the model template prints for the dict of the model, or null when it has none: the
     * {@code TypedDict} declarations, the class that joins a required and an optional one, the alias of
     * a union or a base, and the dicts of other models the file imports for the type checker.
     *
     * @param model the model
     * @param literal writes a text as a Python string literal
     * @param moduleOf the module of a model
     */
    @Nullable
    Map<String, Object> declarations(DecidedModel model, UnaryOperator<String> literal, UnaryOperator<String> moduleOf) {
        final String type = model.typeName();
        final String name = names.get(type);
        if (name == null) {
            return null;
        }
        final Set<String> used = new LinkedHashSet<>();
        final List<Map<String, Object>> typedDicts = new ArrayList<>();
        final List<Map<String, String>> combined = new ArrayList<>();
        final List<String> members = new ArrayList<>();
        String aliasName = null;
        if (isUnion(model)) {
            aliasName = name;
            for (final DecidedModel.Variant variant : model.variants()) {
                final String dict = names.get(variant.typeText());
                if (dict != null) {
                    used.add(variant.typeText());
                    members.add(literal.apply(dict));
                }
            }
        } else {
            final List<String> subtypes = new ArrayList<>();
            if (model.discriminatedBase()) {
                model.discriminatorMapping().stream()
                        .map(DecidedModel.Mapping::typeName)
                        .filter(subtype -> !subtype.equals(type) && names.containsKey(subtype))
                        .distinct()
                        .forEach(subtypes::add);
            }
            final String own = subtypes.isEmpty() ? name : "_" + name + "Fields";
            final List<Map<String, String>> required = new ArrayList<>();
            final List<Map<String, String>> optional = new ArrayList<>();
            for (final DecidedModel.Field field : model.fields()) {
                (field.required() ? required : optional)
                        .add(entry(field.wireName(), widen(field.typeText(), true, used), literal));
            }
            if (model.openProperties()) {
                final String value = model.typedAdditionalProperties()
                        ? widen(String.valueOf(model.additionalPropertiesType()), true, used) : "Any";
                if (model.fields().isEmpty()) {
                    aliasName = own;
                    members.add(literal.apply("typing.Mapping[str, " + value + "]"));
                } else {
                    optional.add(entry("additional_properties", "typing.Mapping[str, " + value + "]", literal));
                }
            }
            if (aliasName == null) {
                if (!required.isEmpty() && !optional.isEmpty()) {
                    typedDicts.add(typedDict("_" + name + "Required", required, false));
                    typedDicts.add(typedDict("_" + name + "Optional", optional, true));
                    combined.add(Map.of("name", own, "model", type,
                            "bases", "_" + name + "Required, _" + name + "Optional"));
                } else {
                    typedDicts.add(typedDict(own, required.isEmpty() ? optional : required, required.isEmpty()));
                }
            }
            if (!subtypes.isEmpty()) {
                aliasName = name;
                members.clear();
                members.add(literal.apply(own));
                for (final String subtype : subtypes) {
                    used.add(subtype);
                    members.add(literal.apply(Objects.requireNonNull(names.get(subtype))));
                }
            }
        }
        final Map<String, Object> out = new HashMap<>();
        out.put("typedDicts", typedDicts);
        out.put("combined", combined);
        out.put("aliases", aliasName == null
                ? List.of() : List.of(Map.of("name", aliasName, "members", String.join(", ", members))));
        final List<String> imports = used.stream()
                .filter(other -> !other.equals(type))
                .map(other -> "from " + moduleOf.apply(other) + " import " + names.get(other))
                .sorted()
                .collect(Collectors.toList());
        out.put("typeCheckingBlocks", imports.isEmpty() ? List.of() : List.of(Map.of("imports", imports)));
        return out;
    }

    private static Map<String, String> entry(String key, String type, UnaryOperator<String> literal) {
        return Map.of("key", literal.apply(key), "type", literal.apply(type));
    }

    private static Map<String, Object> typedDict(String name, List<Map<String, String>> entries, boolean partial) {
        return Map.of("name", name, "entries", entries, "partialLines", partial ? List.of("total=False,") : List.of());
    }
}

package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.files.GenerationPool;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * Every fact that depends on the whole graph, computed once: the type, file, field, member and
 * variant names; the equality and hashing closure; and the recursive edges that need boxing. No
 * template and no language class computes any of these again.
 */
public final class ModelDecisions {

    /** A character that is not part of a word. */
    private static final Pattern NOT_A_WORD_CHARACTER = Pattern.compile("[^A-Za-z0-9_]");

    /** The symbols in front of the first letter of a name. */
    private static final Pattern LEADING_SYMBOLS = Pattern.compile("^[^\\p{L}\\p{N}]+(?=\\p{L})");

    /** The base name of a variant whose type text has no letter or digit, as the codegen names it. */
    private static final String EMPTY_VARIANT = "Value";

    private final Map<ModelId, String> typeNames;
    private Map<ModelId, String> aliasSuffixes = Collections.emptyMap();
    private final Map<ModelId, String> fileNames;
    private final Map<ModelId, List<String>> fieldNames;
    private final Map<ModelId, List<String>> memberNames;
    private final Map<ModelId, List<String>> variantNames;
    private final Set<ModelId> equatable;
    private final Set<ModelId> hashable;
    private Set<ModelId> defaultable = Collections.emptySet();
    private final Set<String> boxedEdges;
    private final Set<ModelId> nested;
    private java.util.function.UnaryOperator<String> layout = java.util.function.UnaryOperator.identity();

    /** Builds decisions from already decided parts; {@link #decide} is the only production caller. */
    ModelDecisions(Map<ModelId, String> typeNames, Map<ModelId, String> fileNames,
            Map<ModelId, List<String>> fieldNames, Map<ModelId, List<String>> memberNames,
            Map<ModelId, List<String>> variantNames, Set<ModelId> equatable, Set<ModelId> hashable,
            Set<String> boxedEdges) {
        this(typeNames, fileNames, fieldNames, memberNames, variantNames, equatable, hashable, boxedEdges,
                Collections.<ModelId>emptySet());
    }

    ModelDecisions(Map<ModelId, String> typeNames, Map<ModelId, String> fileNames,
            Map<ModelId, List<String>> fieldNames, Map<ModelId, List<String>> memberNames,
            Map<ModelId, List<String>> variantNames, Set<ModelId> equatable, Set<ModelId> hashable,
            Set<String> boxedEdges, Set<ModelId> nested) {
        this.typeNames = typeNames;
        this.fileNames = fileNames;
        this.fieldNames = fieldNames;
        this.memberNames = memberNames;
        this.variantNames = variantNames;
        this.equatable = equatable;
        this.hashable = hashable;
        this.boxedEdges = boxedEdges;
        this.nested = nested;
    }

    /** Decides every graph-wide fact of {@code graph} for {@code descriptor} with the default input. */
    public static ModelDecisions decide(ModelGraph graph, ModelDescriptor descriptor) {
        return decide(graph, descriptor, PipelineInput.DEFAULT);
    }

    /** Decides every graph-wide fact of {@code graph} for {@code descriptor} and one run's input. */
    public static ModelDecisions decide(ModelGraph graph, ModelDescriptor descriptor, PipelineInput input) {
        return decide(graph, descriptor, input, nameTypes(graph, descriptor, input));
    }

    /** The first step of {@link #decide}: the type and the file name of every model, which need no other decision. */
    static final class TypeNames {
        private final Map<ModelId, String> typeNames;
        private final Map<ModelId, String> fileNames;
        private final Set<ModelId> nested;

        TypeNames(Map<ModelId, String> typeNames, Map<ModelId, String> fileNames, Set<ModelId> nested) {
            this.typeNames = typeNames;
            this.fileNames = fileNames;
            this.nested = nested;
        }

        /** The type name of a model, or null when the graph holds no such model. */
        @Nullable
        String typeName(ModelId id) {
            return typeNames.get(id);
        }
    }

    /** Names the type and the file of every model of {@code graph}. */
    static TypeNames nameTypes(ModelGraph graph, ModelDescriptor descriptor, PipelineInput input) {
        List<String> typeBases = new ArrayList<>();
        List<ModelId> typeOrder = new ArrayList<>();
        Map<String, String> fileCandidates = new HashMap<>();
        // An inline enum is a type nested in its owner (its name is relative to the owner), so it is
        // outside the global scope and unique only among the enums of its owner.
        Set<ModelId> nested = new HashSet<>();
        Map<String, List<ModelId>> nestedByOwner = new LinkedHashMap<>();
        if (descriptor.inlineEnumName() != null) {
            for (ModelId id : graph.declaredOrder()) {
                int cut = id.key().lastIndexOf('#');
                if (cut > 0 && graph.models().get(id) instanceof EnumModel) {
                    nested.add(id);
                    nestedByOwner.computeIfAbsent(id.key().substring(0, cut), k -> new ArrayList<>()).add(id);
                }
            }
        }
        for (ModelId id : graph.declaredOrder()) {
            if (nested.contains(id)) {
                continue;
            }
            typeOrder.add(id);
            typeBases.add(NamePipeline.typeName(rawTypeName(id, graph.models().get(id), descriptor), descriptor, input));
        }
        List<String> typeKeys = new ArrayList<>(typeOrder.size());
        for (ModelId id : typeOrder) {
            typeKeys.add(id.key());
        }
        List<String> uniqueTypes = NamePipeline.uniqueTypes(typeBases, typeKeys);
        Map<String, String> resolvedTypes = new HashMap<>();
        for (int i = 0; i < uniqueTypes.size(); i++) {
            resolvedTypes.put(typeOrder.get(i).key(), uniqueTypes.get(i));
        }
        for (List<ModelId> group : nestedByOwner.values()) {
            List<String> bases = new ArrayList<>(group.size());
            for (ModelId id : group) {
                bases.add(inlineEnumName(id, descriptor));
            }
            List<String> unique = NamePipeline.resolveInOrder(bases, descriptor, false);
            for (int i = 0; i < group.size(); i++) {
                resolvedTypes.put(group.get(i).key(), unique.get(i));
            }
        }
        for (ModelId id : graph.models().keySet()) {
            if (nested.contains(id)) {
                continue;
            }
            String raw = rawTypeName(id, graph.models().get(id), descriptor);
            fileCandidates.put(id.key(), NamePipeline.apply(raw, CasingKind.FILE,
                    descriptor, id.key()));
        }
        Map<String, String> resolvedFiles = NamePipeline.resolveCollisions(fileCandidates, descriptor,
                !descriptor.caseSensitiveFiles());
        Map<ModelId, String> typeNames = new LinkedHashMap<>();
        Map<ModelId, String> fileNames = new LinkedHashMap<>();
        for (ModelId id : graph.models().keySet()) {
            if (!nested.contains(id)) {
                typeNames.put(id, resolvedTypes.get(id.key()));
                fileNames.put(id, resolvedFiles.get(id.key()));
            }
        }
        for (ModelId id : graph.models().keySet()) {
            if (nested.contains(id)) {
                // A nested inline enum is declared in the file of the model that owns it.
                typeNames.put(id, resolvedTypes.get(id.key()));
                fileNames.put(id, fileNames.get(ownerOf(id)));
            }
        }
        return new TypeNames(typeNames, fileNames, nested);
    }

    /** Decides the rest of the graph-wide facts once the types are named. */
    static ModelDecisions decide(ModelGraph graph, ModelDescriptor descriptor, PipelineInput input, TypeNames named) {
        Map<ModelId, String> typeNames = named.typeNames;
        Map<ModelId, String> fileNames = named.fileNames;
        TypePrinter printer = new TypePrinter(typeNames, descriptor);
        Map<ModelId, List<String>> fieldNames = new HashMap<>();
        Map<ModelId, List<String>> memberNames = new HashMap<>();
        Map<ModelId, List<String>> variantNames = new HashMap<>();
        List<Map.Entry<ModelId, Model>> models = new ArrayList<>(graph.models().entrySet());
        Set<ModelId> extending = descriptor.unionMembers().isEmpty() ? Set.of() : discriminatedVariants(graph);
        List<List<String>> names = GenerationPool.shared().map(models,
                e -> partNames(e.getKey(), e.getValue(), typeNames, printer, descriptor, input,
                        extending.contains(e.getKey()) ? descriptor.unionMembers() : Set.of()));
        for (int i = 0; i < models.size(); i++) {
            Model m = models.get(i).getValue();
            Map<ModelId, List<String>> target = m instanceof ObjectModel ? fieldNames
                    : m instanceof EnumModel ? memberNames : m instanceof UnionModel ? variantNames : null;
            if (target != null) {
                target.put(models.get(i).getKey(), names.get(i));
            }
        }

        if (descriptor.enumMembersShareTypeScope()) {
            freeEnumMembers(typeNames, memberNames);
        }

        Set<ModelId> equatable = closure(graph, descriptor.equality() != ModelDescriptor.Equality.NONE);
        Set<ModelId> hashable = closure(graph, descriptor.hashing() != ModelDescriptor.Hashing.NONE);
        removeUnhashable(graph, descriptor, hashable);
        Set<String> boxed = descriptor.boxing() == ModelDescriptor.Boxing.INDIRECTION
                ? recursiveEdges(graph, descriptor) : Collections.<String>emptySet();
        ModelDecisions decided = new ModelDecisions(typeNames, fileNames, fieldNames, memberNames, variantNames,
                Collections.unmodifiableSet(equatable), Collections.unmodifiableSet(hashable),
                Collections.unmodifiableSet(boxed), Collections.unmodifiableSet(named.nested));
        decided.layout = input::layout;
        decided.aliasSuffixes = aliasSuffixes(graph, typeNames);
        decided.defaultable = defaultable(graph, descriptor);
        return decided;
    }

    /**
     * Renames an enum member that, written behind the name of its enum, takes the name of a model or of a
     * member of an earlier enum. It takes the suffix {@code Value}, then a number.
     */
    private static void freeEnumMembers(Map<ModelId, String> typeNames, Map<ModelId, List<String>> memberNames) {
        Set<String> taken = new HashSet<>(typeNames.values());
        for (Map.Entry<ModelId, String> type : typeNames.entrySet()) {
            List<String> members = memberNames.get(type.getKey());
            if (members == null) {
                continue;
            }
            List<String> free = new ArrayList<>(members);
            for (int i = 0; i < free.size(); i++) {
                String name = free.get(i);
                for (int n = 1; (!name.equals(members.get(i)) && members.contains(name))
                        || !taken.add(type.getValue() + name); n++) {
                    name = members.get(i) + "Value" + (n == 1 ? "" : String.valueOf(n));
                }
                free.set(i, name);
            }
            memberNames.put(type.getKey(), Collections.unmodifiableList(free));
        }
    }

    /** The models that are a variant of a {@code oneOf} with a discriminator, which a language may make their base. */
    private static Set<ModelId> discriminatedVariants(ModelGraph graph) {
        Set<ModelId> variants = new HashSet<>();
        for (Model model : graph.models().values()) {
            if (model instanceof UnionModel union && union.discriminator() != null && !union.inclusive()) {
                for (Model.Variant variant : union.variants()) {
                    if (variant.type() instanceof TypeNode.Ref ref) {
                        variants.add(ref.target());
                    }
                }
            }
        }
        return variants;
    }

    /**
     * The names of the parts of one model: the fields of an object, the members of an enum or the variants
     * of a union. They depend on that model and the type names alone, so the models are named in parallel.
     */
    private static List<String> partNames(ModelId id, Model m, Map<ModelId, String> typeNames, TypePrinter printer,
            ModelDescriptor descriptor, PipelineInput input, Set<String> unionMembers) {
        if (m instanceof ObjectModel objectModel) {
            List<Model.Field> fields = objectModel.fields();
            List<String> bases = new ArrayList<>(fields.size());
            for (Model.Field f : fields) {
                bases.add(NamePipeline.fieldName(f.wireName(), descriptor, input));
            }
            if (!descriptor.memberMayShareTypeName()) {
                // A member named like its enclosing type is refused (CS0542): it takes the suffix Value.
                String typeName = typeNames.get(id);
                for (int i = 0; i < bases.size(); i++) {
                    if (bases.get(i).equals(typeName)) {
                        bases.set(i, typeName + "Value");
                    }
                }
            }
            bases.replaceAll(base -> unionMembers.contains(base) ? base + "Value" : base);
            List<String> composed = new ArrayList<>();
            for (String name : descriptor.composedNamesClaimFields()
                    ? objectModel.composedNames() : Collections.<String>emptyList()) {
                composed.add(NamePipeline.fieldName(name, descriptor, input));
            }
            List<Boolean> inherited = new ArrayList<>(fields.size());
            for (Model.Field f : fields) {
                inherited.add(objectModel.inheritedWires().contains(f.wireName()));
            }
            return NamePipeline.resolveFields(bases, inherited, composed, descriptor);
        }
        if (m instanceof EnumModel en) {
            return NamePipeline.enumMembers(en.members(), en.numeric(), descriptor, input);
        }
        if (m instanceof UnionModel unionModel) {
            List<Model.Variant> variants = unionModel.variants();
            List<String> bases = new ArrayList<>(variants.size());
            for (Model.Variant v : variants) {
                if (descriptor.variantNaming() == ModelDescriptor.VariantNaming.TYPE_TEXT) {
                    String base = descriptor.variantBaseName(printer.text(v.type()));
                    bases.add(base.isEmpty() ? EMPTY_VARIANT : base);
                } else {
                    bases.add(NamePipeline.apply(v.wireName(), CasingKind.TYPE,
                            descriptor, id.key() + "." + v.wireName()));
                }
            }
            return NamePipeline.resolveInOrder(bases, descriptor, false);
        }
        return List.of();
    }

    /**
     * The suffix of the type alias a union may declare beside itself ({@code PetType}), claimed after every
     * model's name so that a schema of that name keeps it and the alias takes the next free one. It is a
     * suffix because the class it follows is not yet named here for every document.
     */
    private static Map<ModelId, String> aliasSuffixes(ModelGraph graph, Map<ModelId, String> typeNames) {
        List<String> bases = new ArrayList<>(typeNames.values());
        List<ModelId> unions = new ArrayList<>();
        for (Map.Entry<ModelId, String> e : typeNames.entrySet()) {
            if (graph.models().get(e.getKey()) instanceof UnionModel) {
                unions.add(e.getKey());
                bases.add(e.getValue() + "Type");
            }
        }
        List<String> unique = NamePipeline.uniqueTypes(bases);
        Map<ModelId, String> aliases = new HashMap<>();
        for (int i = 0; i < unions.size(); i++) {
            String name = Objects.requireNonNull(typeNames.get(unions.get(i)), "no type name");
            aliases.put(unions.get(i), unique.get(typeNames.size() + i).substring(name.length()));
        }
        return aliases;
    }

    /** The suffix of the type alias of a union, or null when the model is not a union. */
    @Nullable
    public String aliasSuffix(ModelId id) {
        return aliasSuffixes.get(id);
    }

    /**
     * The name of an inline enum from its location: the field it types, cased as a type, without the
     * {@code Item} a list's item location carries, filled into the descriptor's pattern.
     */
    private static String inlineEnumName(ModelId id, ModelDescriptor descriptor) {
        String key = id.key();
        String location = withoutLeadingSymbols(key.substring(key.lastIndexOf('#') + 1));
        while (location.length() > 4 && location.endsWith("Item")) {
            location = location.substring(0, location.length() - 4);
        }
        // The pattern is filled before the name is cased, so a reserved or shadowing word (class, object)
        // is checked on the whole name (ClassEnum) and not on the fragment.
        String pattern = descriptor.inlineEnumName();
        // Punctuation in a wire name (ui:control) separates words like an underscore does, so the casing
        // splits there; left in, the name would keep an underscore after the casing (Ui_control).
        location = NOT_A_WORD_CHARACTER.matcher(location).replaceAll("_");
        String whole = pattern == null ? location : pattern.replace("{0}", location);
        return NamePipeline.apply(whole, CasingKind.TYPE, descriptor, key);
    }

    /** True when the model is an inline enum nested in its owner, named relative to it. */
    public boolean nested(ModelId id) {
        return nested.contains(id);
    }

    /** The model a nested inline enum is declared in, or null when the enum is not nested. */
    @Nullable
    public ModelId nestedOwner(ModelId id) {
        return nested.contains(id) ? ownerOf(id) : null;
    }

    private static ModelId ownerOf(ModelId id) {
        return ModelId.of(id.key().substring(0, id.key().lastIndexOf('#')));
    }

    private static boolean noLowerCase(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLowerCase(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * The name a model's type is cased from. An inline enum of a language that suffixes them is its
     * owner's name, its field's name and the suffix, the name a list field's item enum shares with
     * the list; any other model is its key.
     */
    private static String rawTypeName(ModelId id, @Nullable Model model, ModelDescriptor descriptor) {
        String key = id.key();
        int hash = key.indexOf('#');
        if (hash > 0 && model instanceof EnumModel && descriptor.inlineEnumTypeSuffix() != null) {
            String location = withoutLeadingSymbols(key.substring(hash + 1));
            while (location.endsWith("Item") && location.length() > 4) {
                location = location.substring(0, location.length() - 4);
            }
            // A location written in capitals (STATUS) is a word, not an acronym: it is cased like a field.
            if (descriptor.wordedInlineEnumLocations() && noLowerCase(location)) {
                StringBuilder lowered = new StringBuilder(location.length());
                for (int i = 0; i < location.length(); i++) {
                    lowered.append(Character.toLowerCase(location.charAt(i)));
                }
                location = lowered.toString();
            }
            return capitalize(key.substring(0, hash).replace('.', '_')) + capitalize(location)
                    + descriptor.inlineEnumTypeSuffix();
        }
        return key.replace('.', '_');
    }

    /**
     * A field's wire name without the symbols it starts with ({@code $template}, {@code _links}), so
     * the enum named after it starts with a letter: a type name that starts with an underscore is a
     * variable in Elixir, is not a class name in RBS and is refused by ktlint.
     */
    private static String withoutLeadingSymbols(String location) {
        return LEADING_SYMBOLS.matcher(location).replaceFirst("");
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String indexKey(ModelId id, int index) {
        return id.key() + "#" + index;
    }

    /** The key of a boxed-edge entry for a field, kept apart from the variant entries. */
    private static String fieldEdge(ModelId owner, int index) {
        return "field " + indexKey(owner, index);
    }

    /** The key of a boxed-edge entry for a union variant. */
    private static String variantEdge(ModelId owner, int index) {
        return "variant " + indexKey(owner, index);
    }

    /**
     * The greatest set of models for which every reachable type supports the capability. A cycle
     * of models supports it when nothing in the cycle breaks it, so the fixed point starts full and
     * removes models until nothing changes.
     */
    private static Set<ModelId> closure(ModelGraph graph, boolean enabled) {
        Set<ModelId> set = new HashSet<>();
        if (!enabled) {
            return set;
        }
        set.addAll(graph.models().keySet());
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
                if (set.contains(e.getKey()) && !supported(e.getValue(), set)) {
                    set.remove(e.getKey());
                    changed = true;
                }
            }
        }
        return set;
    }

    /**
     * The subtypes of a discriminated base the language declares as their union, or an empty list for
     * any other object. Such a base holds its subtypes, not its own fields.
     */
    private static List<ModelId> unionFamily(ModelGraph graph, ObjectModel base, ModelDescriptor descriptor) {
        List<ModelId> family = new ArrayList<>();
        if (descriptor.parentForm() != ModelDescriptor.ParentForm.UNION || base.parent() != null
                || base.discriminator() == null) {
            return family;
        }
        for (Model m : graph.models().values()) {
            ModelId parent = m instanceof ObjectModel objectModel ? objectModel.parent() : null;
            if (parent != null && base.id().equals(parent)) {
                family.add(m.id());
            }
        }
        return family;
    }

    /** Removes from {@code set} every model that holds a type the language cannot hash. */
    private static void removeUnhashable(ModelGraph graph, ModelDescriptor descriptor, Set<ModelId> set) {
        if (descriptor.unhashableScalars().isEmpty() && descriptor.unhashableContainers().isEmpty()) {
            return;
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
                if (set.contains(e.getKey()) && !hashes(graph, e.getValue(), descriptor, set)) {
                    set.remove(e.getKey());
                    changed = true;
                }
            }
        }
    }

    private static boolean hashes(ModelGraph graph, Model m, ModelDescriptor descriptor, Set<ModelId> set) {
        if (m instanceof ObjectModel o) {
            List<ModelId> family = unionFamily(graph, o, descriptor);
            if (!family.isEmpty()) {
                return set.containsAll(family);
            }
            // Additional properties are a map.
            return (o.additionalProperties() == null
                    || !descriptor.unhashableContainers().contains(ModelDescriptor.Container.MAP))
                    && o.fields().stream().allMatch(f -> hashable(f.type(), descriptor, set));
        }
        return !(m instanceof UnionModel unionModel)
                || unionModel.variants().stream().allMatch(v -> hashable(v.type(), descriptor, set));
    }

    /** True when a value of the type can be hashed, given the models {@code set} holds. */
    static boolean hashable(TypeNode t, ModelDescriptor descriptor, Set<ModelId> set) {
        return switch (t) {
            case TypeNode.Scalar scalar -> {
                // A number with no format is declared as the language's number, whatever it is parsed as.
                TypeNode.ScalarKind kind = scalar.origin() == TypeNode.Origin.UNFORMATTED_NUMBER
                        && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)
                                ? TypeNode.ScalarKind.NUMBER : scalar.kind();
                yield !descriptor.unhashableScalars().contains(kind);
            }
            case TypeNode.Ref ref -> set.contains(ref.target());
            // A set of an unhashable item is printed as a list, so only its item decides then.
            case TypeNode.ListOf list -> hashable(list.item(), descriptor, set)
                    && !(list.unique() && descriptor.unhashableContainers().contains(ModelDescriptor.Container.SET));
            case TypeNode.MapOf map -> !descriptor.unhashableContainers().contains(ModelDescriptor.Container.MAP)
                    && hashable(map.value(), descriptor, set);
            case TypeNode.Tuple tuple ->
                    tuple.items().stream().allMatch(item -> hashable(item, descriptor, set));
        };
    }

    /**
     * The models that have a default value. A union has none, nor does an object that requires a value
     * without one (a scalar of {@link ModelDescriptor#scalarsWithoutZeroValue()} or such a model).
     */
    private static Set<ModelId> defaultable(ModelGraph graph, ModelDescriptor descriptor) {
        Set<ModelId> set = new HashSet<>(graph.models().keySet());
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
                if (set.contains(e.getKey()) && !hasZeroValue(graph, e.getValue(), descriptor, set)) {
                    set.remove(e.getKey());
                    changed = true;
                }
            }
        }
        return set;
    }

    private static boolean hasZeroValue(ModelGraph graph, Model m, ModelDescriptor descriptor, Set<ModelId> set) {
        if (m instanceof UnionModel
                || (m instanceof ObjectModel objectModel && !unionFamily(graph, objectModel, descriptor).isEmpty())) {
            return false;
        }
        if (!(m instanceof ObjectModel objectModel)) {
            return true;
        }
        for (Model.Field f : objectModel.fields()) {
            if (f.presence() != Presence.REQUIRED) {
                continue;
            }
            TypeNode t = f.type();
            if (t instanceof TypeNode.Scalar scalar
                    && descriptor.scalarsWithoutZeroValue().contains(scalar.kind())) {
                return false;
            }
            if (t instanceof TypeNode.Ref ref && !set.contains(ref.target())) {
                return false;
            }
        }
        return true;
    }

    private static boolean supported(Model m, Set<ModelId> set) {
        return switch (m) {
            case ObjectModel o -> o.fields().stream().allMatch(f -> typeSupported(f.type(), set))
                    && (o.additionalProperties() == null || typeSupported(o.additionalProperties(), set));
            case UnionModel u -> u.variants().stream().allMatch(v -> typeSupported(v.type(), set));
            case EnumModel _ -> true;
        };
    }

    private static boolean typeSupported(TypeNode t, Set<ModelId> set) {
        return switch (t) {
            case TypeNode.Ref ref -> set.contains(ref.target());
            case TypeNode.ListOf list -> typeSupported(list.item(), set);
            case TypeNode.MapOf map -> typeSupported(map.value(), set);
            case TypeNode.Tuple tuple -> tuple.items().stream().allMatch(item -> typeSupported(item, set));
            case TypeNode.Scalar _ -> true;
        };
    }

    /**
     * The recursive edges: a field or a union variant whose type is a direct reference to a model
     * that reaches back to the owner through direct references. An object field and a union variant
     * both move the value into the cycle, so both are successors; containers break a cycle, so they
     * are not edges. Each edge is named by its owner and index.
     */
    private static Set<String> recursiveEdges(ModelGraph graph, ModelDescriptor descriptor) {
        Map<ModelId, Set<ModelId>> succ = new HashMap<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            // A union that stores its value behind an indirection of its own cannot make a type infinite.
            succ.put(e.getKey(), e.getValue() instanceof UnionModel && descriptor.unionsBreakRecursion()
                    ? new HashSet<>() : directSuccessors(graph, e.getValue(), descriptor));
        }
        Set<String> boxed = new HashSet<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            ModelId owner = e.getKey();
            if (e.getValue() instanceof ObjectModel) {
                List<Model.Field> fields = ((ObjectModel) e.getValue()).fields();
                for (int i = 0; i < fields.size(); i++) {
                    if (isEdgeInto(succ, fields.get(i).type(), owner)) {
                        boxed.add(fieldEdge(owner, i));
                    }
                }
            } else if (e.getValue() instanceof UnionModel && !descriptor.unionsBreakRecursion()) {
                List<Model.Variant> variants = ((UnionModel) e.getValue()).variants();
                for (int i = 0; i < variants.size(); i++) {
                    if (isEdgeInto(succ, variants.get(i).type(), owner)) {
                        boxed.add(variantEdge(owner, i));
                    }
                }
            }
        }
        return boxed;
    }

    /**
     * The models a model holds directly: its field types and its variant types, not through containers.
     * A discriminated base declared as a union holds its subtypes by value and none of its own fields.
     */
    static Set<ModelId> directSuccessors(ModelGraph graph, Model m, ModelDescriptor descriptor) {
        Set<ModelId> out = new HashSet<>();
        if (m instanceof ObjectModel objectModel && !descriptor.unionsBreakRecursion()) {
            List<ModelId> family = unionFamily(graph, objectModel, descriptor);
            if (!family.isEmpty()) {
                out.addAll(family);
                return out;
            }
        }
        if (m instanceof ObjectModel objectModel) {
            for (Model.Field f : objectModel.fields()) {
                addDirect(f.type(), out);
            }
        } else if (m instanceof UnionModel unionModel) {
            for (Model.Variant v : unionModel.variants()) {
                addDirect(v.type(), out);
            }
        }
        return out;
    }

    private static void addDirect(TypeNode t, Set<ModelId> out) {
        if (t instanceof TypeNode.Ref ref) {
            out.add(ref.target());
        }
    }

    private static boolean isEdgeInto(Map<ModelId, Set<ModelId>> succ, TypeNode t, ModelId owner) {
        return t instanceof TypeNode.Ref ref && reaches(succ, ref.target(), owner);
    }

    private static boolean reaches(Map<ModelId, Set<ModelId>> succ, ModelId from, ModelId to) {
        Set<ModelId> seen = new HashSet<>();
        List<ModelId> stack = new ArrayList<>();
        stack.add(from);
        while (!stack.isEmpty()) {
            ModelId cur = stack.removeLast();
            if (cur.equals(to)) {
                return true;
            }
            if (seen.add(cur)) {
                stack.addAll(succ.getOrDefault(cur, Collections.<ModelId>emptySet()));
            }
        }
        return false;
    }

    /** The pattern with the layout placeholders of the run filled. */
    public String layout(String pattern) {
        return layout.apply(pattern);
    }

    /** Returns the type name of a model. */
    public String typeName(ModelId id) {
        return Objects.requireNonNull(typeNames.get(id), "no type name for " + id);
    }

    /** Returns the file base name of a model (without its extension pattern). */
    public String fileName(ModelId id) {
        return Objects.requireNonNull(fileNames.get(id), "no file name for " + id);
    }

    /** Returns the name of the field at {@code index} of an object. */
    public String fieldName(ModelId owner, int index) {
        return names(fieldNames, owner).get(index);
    }

    /** Returns the name of the member at {@code index} of an enum. */
    public String memberName(ModelId owner, int index) {
        return names(memberNames, owner).get(index);
    }

    /** Returns the name of the variant at {@code index} of a union. */
    public String variantName(ModelId owner, int index) {
        return names(variantNames, owner).get(index);
    }

    private static List<String> names(Map<ModelId, List<String>> table, ModelId owner) {
        return Objects.requireNonNull(table.get(owner), "no names for " + owner);
    }

    /** True when the model may derive equality. */
    public boolean equatable(ModelId id) {
        return equatable.contains(id);
    }

    /** True when the model has a default value. */
    public boolean defaultable(ModelId id) {
        return defaultable.contains(id);
    }

    /** True when a value of the type can be hashed. */
    boolean hashable(TypeNode type, ModelDescriptor descriptor) {
        return hashable(type, descriptor, hashable);
    }

    /** True when the model may derive hashing. */
    public boolean hashable(ModelId id) {
        return hashable.contains(id);
    }

    /** True when the field at {@code index} of {@code owner} is a recursive edge that is boxed. */
    public boolean boxed(ModelId owner, int index) {
        return boxedEdges.contains(fieldEdge(owner, index));
    }

    /** True when the union variant at {@code index} of {@code owner} is a recursive edge that is boxed. */
    public boolean boxedVariant(ModelId owner, int index) {
        return boxedEdges.contains(variantEdge(owner, index));
    }
}

package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Every fact that depends on the whole graph, computed once: the type, file, field, member and
 * variant names; the equality and hashing closure; and the recursive edges that need boxing. No
 * template and no language class computes any of these again.
 */
public final class ModelDecisions {

    private final Map<ModelId, String> typeNames;
    private final Map<ModelId, String> fileNames;
    private final Map<ModelId, List<String>> fieldNames;
    private final Map<ModelId, List<String>> memberNames;
    private final Map<ModelId, List<String>> variantNames;
    private final Set<ModelId> equatable;
    private final Set<ModelId> hashable;
    private final Set<String> boxedEdges;

    /** Builds decisions from already decided parts; {@link #decide} is the only production caller. */
    ModelDecisions(Map<ModelId, String> typeNames, Map<ModelId, String> fileNames,
            Map<ModelId, List<String>> fieldNames, Map<ModelId, List<String>> memberNames,
            Map<ModelId, List<String>> variantNames, Set<ModelId> equatable, Set<ModelId> hashable,
            Set<String> boxedEdges) {
        this.typeNames = typeNames;
        this.fileNames = fileNames;
        this.fieldNames = fieldNames;
        this.memberNames = memberNames;
        this.variantNames = variantNames;
        this.equatable = equatable;
        this.hashable = hashable;
        this.boxedEdges = boxedEdges;
    }

    /** Decides every graph-wide fact of {@code graph} for {@code descriptor}. */
    public static ModelDecisions decide(ModelGraph graph, ModelDescriptor descriptor) {
        Map<String, String> typeCandidates = new HashMap<>();
        Map<String, String> fileCandidates = new HashMap<>();
        for (ModelId id : graph.models().keySet()) {
            String raw = id.key().replace('.', '_');
            typeCandidates.put(id.key(), NamePipeline.apply(raw, descriptor.casing(CasingKind.TYPE),
                    descriptor, id.key()));
            fileCandidates.put(id.key(), NamePipeline.apply(raw, descriptor.casing(CasingKind.FILE),
                    descriptor, id.key()));
        }
        Map<String, String> resolvedTypes = NamePipeline.resolveCollisions(typeCandidates, descriptor, false);
        Map<String, String> resolvedFiles = NamePipeline.resolveCollisions(fileCandidates, descriptor,
                !descriptor.caseSensitiveFiles());
        Map<ModelId, String> typeNames = new LinkedHashMap<>();
        Map<ModelId, String> fileNames = new LinkedHashMap<>();
        for (ModelId id : graph.models().keySet()) {
            typeNames.put(id, resolvedTypes.get(id.key()));
            fileNames.put(id, resolvedFiles.get(id.key()));
        }

        Map<ModelId, List<String>> fieldNames = new HashMap<>();
        Map<ModelId, List<String>> memberNames = new HashMap<>();
        Map<ModelId, List<String>> variantNames = new HashMap<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            ModelId id = e.getKey();
            Model m = e.getValue();
            if (m instanceof ObjectModel) {
                List<Model.Field> fields = ((ObjectModel) m).fields();
                Map<String, String> cand = new HashMap<>();
                for (int i = 0; i < fields.size(); i++) {
                    String wire = fields.get(i).wireName();
                    cand.put(indexKey(id, i), NamePipeline.apply(wire, descriptor.casing(CasingKind.FIELD),
                            descriptor, id.key() + "." + wire));
                }
                fieldNames.put(id, namesInOrder(cand, id, fields.size(), descriptor));
            } else if (m instanceof EnumModel) {
                List<Model.Member> members = ((EnumModel) m).members();
                Map<String, String> cand = new HashMap<>();
                for (int i = 0; i < members.size(); i++) {
                    String wire = members.get(i).wireValue();
                    cand.put(indexKey(id, i), NamePipeline.apply(wire,
                            descriptor.casing(CasingKind.ENUM_MEMBER), descriptor, id.key() + "." + wire));
                }
                memberNames.put(id, namesInOrder(cand, id, members.size(), descriptor));
            } else if (m instanceof UnionModel) {
                List<Model.Variant> variants = ((UnionModel) m).variants();
                Map<String, String> cand = new HashMap<>();
                for (int i = 0; i < variants.size(); i++) {
                    String wire = variants.get(i).wireName();
                    cand.put(indexKey(id, i), NamePipeline.apply(wire, descriptor.casing(CasingKind.TYPE),
                            descriptor, id.key() + "." + wire));
                }
                variantNames.put(id, namesInOrder(cand, id, variants.size(), descriptor));
            }
        }

        Set<ModelId> equatable = closure(graph, descriptor.equality() != ModelDescriptor.Equality.NONE);
        Set<ModelId> hashable = closure(graph, descriptor.hashing() != ModelDescriptor.Hashing.NONE);
        Set<String> boxed = descriptor.boxing() == ModelDescriptor.Boxing.INDIRECTION
                ? recursiveEdges(graph) : Collections.<String>emptySet();
        return new ModelDecisions(typeNames, fileNames, fieldNames, memberNames, variantNames,
                Collections.unmodifiableSet(equatable), Collections.unmodifiableSet(hashable),
                Collections.unmodifiableSet(boxed));
    }

    private static String indexKey(ModelId id, int index) {
        return id.key() + "#" + index;
    }

    /** Resolves the collisions of one scope and returns the names in declared order. */
    private static List<String> namesInOrder(Map<String, String> candidates, ModelId id, int count,
            ModelDescriptor descriptor) {
        Map<String, String> resolved = NamePipeline.resolveCollisions(candidates, descriptor, false);
        List<String> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(resolved.get(indexKey(id, i)));
        }
        return Collections.unmodifiableList(out);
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

    private static boolean supported(Model m, Set<ModelId> set) {
        if (m instanceof ObjectModel) {
            ObjectModel o = (ObjectModel) m;
            for (Model.Field f : o.fields()) {
                if (!typeSupported(f.type(), set)) {
                    return false;
                }
            }
            return o.additionalProperties() == null || typeSupported(o.additionalProperties(), set);
        }
        if (m instanceof UnionModel) {
            for (Model.Variant v : ((UnionModel) m).variants()) {
                if (!typeSupported(v.type(), set)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean typeSupported(TypeNode t, Set<ModelId> set) {
        if (t instanceof TypeNode.Ref) {
            return set.contains(((TypeNode.Ref) t).target());
        }
        if (t instanceof TypeNode.ListOf) {
            return typeSupported(((TypeNode.ListOf) t).item(), set);
        }
        if (t instanceof TypeNode.MapOf) {
            return typeSupported(((TypeNode.MapOf) t).value(), set);
        }
        return true;
    }

    /**
     * The recursive edges: a field whose type is a direct reference to a model that reaches back to
     * the owner through direct references. Containers break a cycle, so they are not edges. Each
     * such edge is named by its owner and field index.
     */
    private static Set<String> recursiveEdges(ModelGraph graph) {
        Map<ModelId, Set<ModelId>> succ = new HashMap<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            Set<ModelId> out = new HashSet<>();
            if (e.getValue() instanceof ObjectModel) {
                for (Model.Field f : ((ObjectModel) e.getValue()).fields()) {
                    if (f.type() instanceof TypeNode.Ref) {
                        out.add(((TypeNode.Ref) f.type()).target());
                    }
                }
            }
            succ.put(e.getKey(), out);
        }
        Set<String> boxed = new HashSet<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            if (!(e.getValue() instanceof ObjectModel)) {
                continue;
            }
            List<Model.Field> fields = ((ObjectModel) e.getValue()).fields();
            for (int i = 0; i < fields.size(); i++) {
                if (fields.get(i).type() instanceof TypeNode.Ref) {
                    ModelId target = ((TypeNode.Ref) fields.get(i).type()).target();
                    if (reaches(succ, target, e.getKey())) {
                        boxed.add(indexKey(e.getKey(), i));
                    }
                }
            }
        }
        return boxed;
    }

    private static boolean reaches(Map<ModelId, Set<ModelId>> succ, ModelId from, ModelId to) {
        Set<ModelId> seen = new HashSet<>();
        List<ModelId> stack = new ArrayList<>();
        stack.add(from);
        while (!stack.isEmpty()) {
            ModelId cur = stack.remove(stack.size() - 1);
            if (cur.equals(to)) {
                return true;
            }
            if (seen.add(cur)) {
                stack.addAll(succ.getOrDefault(cur, Collections.<ModelId>emptySet()));
            }
        }
        return false;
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

    /** True when the model may derive hashing. */
    public boolean hashable(ModelId id) {
        return hashable.contains(id);
    }

    /** True when the field at {@code index} of {@code owner} is a recursive edge that is boxed. */
    public boolean boxed(ModelId owner, int index) {
        return boxedEdges.contains(indexKey(owner, index));
    }
}

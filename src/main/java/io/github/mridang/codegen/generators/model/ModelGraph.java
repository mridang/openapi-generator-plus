package io.github.mridang.codegen.generators.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The resolved type tree of a document: every declared model keyed by its canonical id, in
 * canonical order, and the diagnostics of every construct that was skipped or ambiguous.
 */
public final class ModelGraph {

    private final Map<ModelId, Model> models;
    private final List<String> diagnostics;
    private final List<ModelId> declaredOrder;
    private final Map<String, TypeNode.Tuple> tuples;

    private ModelGraph(Map<ModelId, Model> models, List<String> diagnostics, List<ModelId> declaredOrder,
            Map<String, TypeNode.Tuple> tuples) {
        this.tuples = Collections.unmodifiableMap(tuples);
        this.models = Collections.unmodifiableMap(models);
        this.diagnostics = Collections.unmodifiableList(diagnostics);
        this.declaredOrder = Collections.unmodifiableList(declaredOrder);
    }

    /**
     * Builds a graph. Two models with the same id are an error, because an id names one model.
     */
    public static ModelGraph of(Collection<? extends Model> declared, List<String> diagnostics) {
        return of(declared, diagnostics, List.of());
    }

    /**
     * Builds a graph whose declared order lists the models of {@code componentOrder} first, in that
     * order, and every other model after them in canonical order.
     *
     * @param componentOrder the document's component keys, in the order the document declares them
     */
    public static ModelGraph of(Collection<? extends Model> declared, List<String> diagnostics,
            List<String> componentOrder) {
        return of(declared, diagnostics, componentOrder, Map.of());
    }

    /**
     * Builds a graph that also holds the named tuples of the document: the components that are a
     * positional tuple and so have no model, by name, in the order of {@code componentOrder}.
     */
    public static ModelGraph of(Collection<? extends Model> declared, List<String> diagnostics,
            List<String> componentOrder, Map<String, TypeNode.Tuple> tuples) {
        Map<ModelId, Model> byId = new TreeMap<>();
        for (Model m : Objects.requireNonNull(declared, "declared")) {
            if (byId.put(m.id(), m) != null) {
                throw new IllegalArgumentException("duplicate model id " + m.id());
            }
        }
        Set<ModelId> order = new LinkedHashSet<>();
        for (String key : componentOrder) {
            ModelId id = ModelId.of(key);
            if (byId.containsKey(id)) {
                order.add(id);
            }
        }
        order.addAll(byId.keySet());
        return new ModelGraph(byId, new ArrayList<>(Objects.requireNonNull(diagnostics, "diagnostics")),
                new ArrayList<>(order), new java.util.LinkedHashMap<>(tuples));
    }

    /** The tuple components of the document by name, in component order; each has no model. */
    public Map<String, TypeNode.Tuple> tuples() {
        return tuples;
    }

    /**
     * Returns every model id in declared order: the document's components as it declares them,
     * then every other model in canonical order. A clash between two names is settled in this
     * order, so the first declared keeps its name.
     */
    public List<ModelId> declaredOrder() {
        return declaredOrder;
    }

    /** Returns every declared model in canonical id order. */
    public Map<ModelId, Model> models() {
        return models;
    }

    /** Returns the model with the given id, if declared. */
    public Optional<Model> model(ModelId id) {
        return Optional.ofNullable(models.get(id));
    }

    /** Returns one diagnostic per skipped or ambiguous construct, in the order produced. */
    public List<String> diagnostics() {
        return diagnostics;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof ModelGraph)) {
            return false;
        }
        ModelGraph g = (ModelGraph) o;
        return g.models.equals(models) && g.diagnostics.equals(diagnostics);
    }

    @Override
    public int hashCode() {
        return Objects.hash(models, diagnostics);
    }
}

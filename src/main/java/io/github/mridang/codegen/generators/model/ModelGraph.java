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

    private ModelGraph(Map<ModelId, Model> models, List<String> diagnostics, List<ModelId> declaredOrder) {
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
                new ArrayList<>(order));
    }

    /**
     * Returns every model id in declared order: the document's components as it declares them,
     * then every other model in canonical order. A clash between two names is settled in this
     * order, so the first declared keeps its name.
     */
    public List<ModelId> declaredOrder() {
        return declaredOrder;
    }

    /**
     * This graph with each discriminated base replaced by the union of the subtypes its discriminator
     * maps to, for a language whose structs cannot be subclassed: the base decodes to the one subtype
     * its discriminator names. A subtype stays an object. Any other model is kept as it is.
     */
    public ModelGraph withBasesAsUnions() {
        List<Model> out = new ArrayList<>();
        for (Model m : models.values()) {
            if (m instanceof ObjectModel && ((ObjectModel) m).discriminator() != null
                    && !((ObjectModel) m).mapped().isEmpty()) {
                ObjectModel base = (ObjectModel) m;
                List<Model.Variant> variants = new ArrayList<>();
                for (Map.Entry<String, ModelId> e : base.mapped().entrySet()) {
                    variants.add(new Model.Variant(e.getValue().key(), e.getKey(), new TypeNode.Ref(e.getValue())));
                }
                out.add(new UnionModel(base.id(), base.doc(), variants, base.discriminator()));
            } else {
                out.add(m);
            }
        }
        List<String> order = new ArrayList<>();
        for (ModelId id : declaredOrder) {
            order.add(id.key());
        }
        return of(out, diagnostics, order);
    }

    /**
     * This graph with each required field of an unconstrained type (a schema that names no type) made
     * nullable, for a language whose any-type holds null: the value may be sent as null.
     */
    public ModelGraph withUntypedFieldsNullable() {
        List<Model> out = new ArrayList<>();
        for (Model m : models.values()) {
            if (m instanceof ObjectModel) {
                ObjectModel o = (ObjectModel) m;
                List<Model.Field> fields = new ArrayList<>();
                for (Model.Field f : o.fields()) {
                    boolean untyped = f.type() instanceof TypeNode.Scalar
                            && ((TypeNode.Scalar) f.type()).kind() == TypeNode.ScalarKind.ANY;
                    fields.add(untyped && f.presence() == Presence.REQUIRED
                            ? f.withPresence(Presence.REQUIRED_NULLABLE) : f);
                }
                out.add(o.withFields(fields));
            } else {
                out.add(m);
            }
        }
        List<String> order = new ArrayList<>();
        for (ModelId id : declaredOrder) {
            order.add(id.key());
        }
        return of(out, diagnostics, order);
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

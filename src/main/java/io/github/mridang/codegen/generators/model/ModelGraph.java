package io.github.mridang.codegen.generators.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The resolved type tree of a document: every declared model keyed by its canonical id, in
 * canonical order, and the diagnostics of every construct that was skipped or ambiguous.
 */
public final class ModelGraph {

    private final Map<ModelId, Model> models;
    private final List<String> diagnostics;

    private ModelGraph(Map<ModelId, Model> models, List<String> diagnostics) {
        this.models = Collections.unmodifiableMap(models);
        this.diagnostics = Collections.unmodifiableList(diagnostics);
    }

    /**
     * Builds a graph. Two models with the same id are an error, because an id names one model.
     */
    public static ModelGraph of(Collection<? extends Model> declared, List<String> diagnostics) {
        Map<ModelId, Model> byId = new TreeMap<>();
        for (Model m : Objects.requireNonNull(declared, "declared")) {
            if (byId.put(m.id(), m) != null) {
                throw new IllegalArgumentException("duplicate model id " + m.id());
            }
        }
        return new ModelGraph(byId, new ArrayList<>(Objects.requireNonNull(diagnostics, "diagnostics")));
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

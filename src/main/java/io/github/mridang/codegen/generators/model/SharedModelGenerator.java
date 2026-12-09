package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The entry point of the shared model pipeline: resolve, decide, check, render. It is pure: the
 * same components and the same descriptor give the same result on every run. No language calls it
 * yet; a language is wired in by its own migration step.
 */
public final class SharedModelGenerator {

    private SharedModelGenerator() {
    }

    /** The decided models of one generation and the diagnostics of the resolver. */
    public static final class Result {
        private final Map<ModelId, DecidedModel> models;
        private final List<String> diagnostics;

        Result(Map<ModelId, DecidedModel> models, List<String> diagnostics) {
            this.models = Collections.unmodifiableMap(models);
            this.diagnostics = Collections.unmodifiableList(diagnostics);
        }

        public Map<ModelId, DecidedModel> models() {
            return models;
        }

        public List<String> diagnostics() {
            return diagnostics;
        }
    }

    /**
     * Generates the decided models of {@code components} for {@code descriptor}.
     *
     * @throws IllegalStateException when an invariant is violated; the message names the model
     */
    public static Result generate(Map<String, Schema<?>> components, ModelDescriptor descriptor) {
        return generate(components, descriptor, PipelineInput.DEFAULT);
    }

    /**
     * Generates the decided models of {@code components} for {@code descriptor} and the input of
     * one generator run.
     *
     * @throws IllegalStateException when an invariant is violated; the message names the model
     */
    public static Result generate(Map<String, Schema<?>> components, ModelDescriptor descriptor,
            PipelineInput input) {
        ModelGraph graph = ModelResolver.resolve(components);
        if (descriptor.parentForm() == ModelDescriptor.ParentForm.UNION) {
            graph = realiseParentsAsUnions(graph, components);
        }
        ModelDecisions decisions = ModelDecisions.decide(graph, descriptor, input);
        ModelInvariants.check(graph, decisions, descriptor);
        Map<ModelId, DecidedModel> models = ModelRenderer.render(graph, decisions, descriptor);
        return new Result(models, graph.diagnostics());
    }

    /**
     * Turns a discriminated parent into the union of its subtypes, for a language whose objects cannot be
     * subclassed. The variants are the subtypes the discriminator maps, in mapping order, then the
     * components that name the parent in their allOf and are not mapped, in declared order. A parent
     * with no subtype stays an object.
     */
    private static ModelGraph realiseParentsAsUnions(ModelGraph graph, Map<String, Schema<?>> components) {
        List<Model> out = new java.util.ArrayList<>();
        for (Model m : graph.models().values()) {
            Model replaced = m;
            Schema<?> schema = components.get(m.id().key());
            if (m instanceof ObjectModel && schema != null && schema.getDiscriminator() != null
                    && schema.getDiscriminator().getPropertyName() != null) {
                java.util.LinkedHashMap<String, String> valueByTarget = new java.util.LinkedHashMap<>();
                Map<String, String> mapping = schema.getDiscriminator().getMapping();
                if (mapping != null) {
                    for (Map.Entry<String, String> e : mapping.entrySet()) {
                        String target = e.getValue().substring(e.getValue().lastIndexOf('/') + 1);
                        valueByTarget.putIfAbsent(target, e.getKey());
                    }
                }
                for (ModelId id : graph.declaredOrder()) {
                    Schema<?> candidate = components.get(id.key());
                    if (candidate != null && candidate.getAllOf() != null) {
                        for (Object member : candidate.getAllOf()) {
                            String ref = ((Schema<?>) member).get$ref();
                            if (ref != null && ref.endsWith("/" + m.id().key())) {
                                valueByTarget.putIfAbsent(id.key(), id.key());
                            }
                        }
                    }
                }
                List<Model.Variant> variants = new java.util.ArrayList<>();
                for (Map.Entry<String, String> e : valueByTarget.entrySet()) {
                    ModelId target = ModelId.of(e.getKey());
                    if (graph.models().containsKey(target)) {
                        variants.add(new Model.Variant(e.getKey(), e.getValue(), new TypeNode.Ref(target)));
                    }
                }
                if (!variants.isEmpty()) {
                    replaced = new UnionModel(m.id(), m.doc(), variants,
                            schema.getDiscriminator().getPropertyName());
                }
            }
            out.add(replaced);
        }
        List<String> order = new java.util.ArrayList<>();
        for (ModelId id : graph.declaredOrder()) {
            order.add(id.key());
        }
        return ModelGraph.of(out, graph.diagnostics(), order);
    }
}

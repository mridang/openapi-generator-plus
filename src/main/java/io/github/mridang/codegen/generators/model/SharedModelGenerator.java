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
        private final Map<String, DecidedTuple> tuples;
        private final OperationTypes operationTypes;

        Result(Map<ModelId, DecidedModel> models, List<String> diagnostics, Map<String, DecidedTuple> tuples,
                OperationTypes operationTypes) {
            this.operationTypes = operationTypes;
            this.tuples = Collections.unmodifiableMap(tuples);
            this.models = Collections.unmodifiableMap(models);
            this.diagnostics = Collections.unmodifiableList(diagnostics);
        }

        public Map<ModelId, DecidedModel> models() {
            return models;
        }

        /** The decision of the types an operation prints, made with the same graph, names and descriptor as the models. */
        public OperationTypes operationTypes() {
            return operationTypes;
        }

        /** The tuple components of the document by name, in component order; none has a model. */
        public Map<String, DecidedTuple> tuples() {
            return tuples;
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
        ModelResolver resolver = ModelResolver.run(components, descriptor);
        ModelGraph graph = resolver.graph();
        ModelDecisions decisions = ModelDecisions.decide(graph, descriptor, input);
        ModelInvariants.check(graph, decisions, descriptor);
        Map<ModelId, DecidedModel> models = ModelRenderer.render(graph, decisions, descriptor, input.tokens(),
                input.discriminatorDefaults());
        Map<String, DecidedTuple> tuples = descriptor.tuplePattern() == null ? Map.of()
                : ModelRenderer.renderTuples(graph, decisions, descriptor, input.tokens(), input);
        return new Result(models, graph.diagnostics(), tuples,
                new OperationTypes(resolver, decisions, descriptor, input.tokens()));
    }
}

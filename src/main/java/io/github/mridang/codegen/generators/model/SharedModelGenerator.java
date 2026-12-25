package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * The entry point of the shared model pipeline: resolve, decide, check, render. It is pure: the
 * same components and the same descriptor give the same result on every run. No language calls it
 * yet; a language is wired in by its own migration step.
 */
public final class SharedModelGenerator {

    private SharedModelGenerator() {
    }

    /**
     * The decided models of one generation and the diagnostics of the resolver. The graph is resolved from the
     * document at once and never changes, so each later stage (the type names, the decisions, the checked and
     * rendered models) runs when it is first asked for and gives what it would have given at the start.
     */
    public static final class Result {
        private final ModelResolver resolver;
        private final ModelDescriptor descriptor;
        private final PipelineInput input;
        @Nullable
        private volatile ModelDecisions.TypeNames typeNames;
        @Nullable
        private volatile ModelDecisions decisions;
        @Nullable
        private volatile Map<ModelId, DecidedModel> models;
        @Nullable
        private volatile Map<String, DecidedModel> modelsByTypeName;
        @Nullable
        private volatile Map<String, DecidedTuple> tuples;
        @Nullable
        private volatile ModelRenderer operationPrinter;
        @Nullable
        private volatile ModelRenderer headerPrinter;

        Result(ModelResolver resolver, ModelDescriptor descriptor, PipelineInput input) {
            this.resolver = resolver;
            this.descriptor = descriptor;
            this.input = input;
        }

        private synchronized ModelDecisions.TypeNames typeNames() {
            ModelDecisions.TypeNames named = typeNames;
            if (named == null) {
                named = ModelDecisions.nameTypes(resolver.graph(), descriptor, input);
                typeNames = named;
            }
            return named;
        }

        private synchronized ModelDecisions decisions() {
            ModelDecisions decided = decisions;
            if (decided == null) {
                decided = ModelDecisions.decide(resolver.graph(), descriptor, input, typeNames());
                decisions = decided;
            }
            return decided;
        }

        /**
         * The type name a model is declared under, which needs no rendered model.
         *
         * @param id the model
         * @return the name, or null when the generation declares no such model
         */
        @Nullable
        public String typeName(ModelId id) {
            final ModelDecisions.TypeNames named = typeNames;
            return (named == null ? typeNames() : named).typeName(id);
        }

        /**
         * The models, checked and rendered on the first call.
         *
         * @return the models by id
         * @throws IllegalStateException when an invariant is violated; the message names the model
         */
        public Map<ModelId, DecidedModel> models() {
            final Map<ModelId, DecidedModel> rendered = models;
            return rendered == null ? renderModels() : rendered;
        }

        private synchronized Map<ModelId, DecidedModel> renderModels() {
            Map<ModelId, DecidedModel> rendered = models;
            if (rendered == null) {
                final ModelGraph graph = resolver.graph();
                ModelInvariants.check(graph, decisions(), descriptor);
                rendered = Collections.unmodifiableMap(ModelRenderer.render(graph, decisions(), descriptor,
                        input.tokens(), input.discriminatorDefaults()));
                models = rendered;
            }
            return rendered;
        }

        /**
         * The models by the name of their type, collected on the first call. A generator asks for a model by name for
         * every operation, and a document has thousands of both.
         *
         * @return the models by type name; of two models with one name, the later one in the order of {@link #models}
         */
        public Map<String, DecidedModel> modelsByTypeName() {
            final Map<String, DecidedModel> collected = modelsByTypeName;
            return collected == null ? collectModelsByTypeName() : collected;
        }

        private synchronized Map<String, DecidedModel> collectModelsByTypeName() {
            Map<String, DecidedModel> collected = modelsByTypeName;
            if (collected == null) {
                final Map<String, DecidedModel> byName = new HashMap<>();
                models().values().forEach(model -> byName.put(model.typeName(), model));
                collected = Collections.unmodifiableMap(byName);
                modelsByTypeName = collected;
            }
            return collected;
        }

        /**
         * Resolves a schema in operation position against the aliases and models of this generation. The resolver
         * keeps its place in fields, so one schema is resolved at a time.
         *
         * @param schema the schema
         * @param diagnostics receives what was lost resolving it
         * @return the structural type
         */
        public synchronized TypeNode resolveOperationType(Schema<?> schema, List<String> diagnostics) {
            return resolver.resolveOperationType(schema, diagnostics);
        }

        /**
         * Whether a model is a model of this generation.
         *
         * @param id the model
         * @return true when the graph holds it
         */
        public boolean declares(ModelId id) {
            return resolver.graph().model(id).isPresent();
        }

        /**
         * Prints a type in operation position, with the names and the descriptor of the models.
         *
         * @param node the structural type
         * @param header whether it is printed as the type of a response header
         * @return the printed type
         */
        public TypeRef printOperationType(TypeNode node, boolean header) {
            final ModelRenderer printer = header ? headerPrinter : operationPrinter;
            return (printer == null ? makePrinter(header) : printer).operationTypeRef(node);
        }

        private synchronized ModelRenderer makePrinter(boolean header) {
            final ModelRenderer printer = header
                    ? ModelRenderer.forHeaders(resolver.graph(), decisions(), descriptor, input.tokens())
                    : ModelRenderer.forOperations(resolver.graph(), decisions(), descriptor, input.tokens());
            if (header) {
                headerPrinter = printer;
            } else {
                operationPrinter = printer;
            }
            return printer;
        }

        /** The tuple components of the document by name, in component order; none has a model. */
        public Map<String, DecidedTuple> tuples() {
            final Map<String, DecidedTuple> rendered = tuples;
            return rendered == null ? renderTuples() : rendered;
        }

        private synchronized Map<String, DecidedTuple> renderTuples() {
            Map<String, DecidedTuple> rendered = tuples;
            if (rendered == null) {
                rendered = descriptor.tuplePattern() == null ? Map.of()
                        : Collections.unmodifiableMap(ModelRenderer.renderTuples(
                                resolver.graph(), decisions(), descriptor, input.tokens(), input));
                tuples = rendered;
            }
            return rendered;
        }

        public List<String> diagnostics() {
            return Collections.unmodifiableList(resolver.graph().diagnostics());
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
        final Result result = resolve(components, descriptor, input);
        result.models();
        return result;
    }

    /**
     * Resolves {@code components} and leaves the decisions, the check and the rendering to the first call that
     * needs them. A caller that only asks which models are declared, or how they are named, never pays for them.
     *
     * @param components the component schemas, resolved here
     * @param descriptor the language
     * @param input the input of one generator run
     * @return the result, whose stages run on demand
     */
    public static Result resolve(Map<String, Schema<?>> components, ModelDescriptor descriptor, PipelineInput input) {
        return new Result(ModelResolver.run(components, descriptor, input.partialSchemas()), descriptor, input);
    }
}

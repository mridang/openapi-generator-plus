package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Decides the type of a schema in operation position (a parameter, a request body, a response, a header, or a
 * schema inline in one of them) with the pipeline and the descriptor the models use, so an operation prints the
 * type the model graph decided and imports the models that type names. The decision is made here once; the
 * hooks of the openapi-generator base class only ask for it.
 *
 * <p>A reference resolves through the graph (an alias of a scalar is that scalar, a model is its decided
 * name). An inline enum is its base scalar, and an inline schema with structure of its own declares no model
 * from an operation: it is the language's generic type, with a diagnostic. A schema that cannot be resolved
 * at all is the generic type too. Nothing here throws for a schema, and nothing here adds a model.
 */
public final class OperationTypes {

    private final ModelResolver resolver;
    private final ModelGraph graph;
    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;
    private final java.util.Map<String, String> tokens;

    OperationTypes(ModelResolver resolver, ModelDecisions decisions, ModelDescriptor descriptor,
            java.util.Map<String, String> tokens) {
        this.resolver = resolver;
        this.graph = resolver.graph();
        this.decisions = decisions;
        this.descriptor = descriptor;
        this.tokens = tokens;
    }

    /** One decided operation type: what it prints, what it names, and what was lost deciding it. */
    public static final class Resolved {
        private final TypeRef ref;
        private final TypeNode node;
        private final List<String> diagnostics;

        private Resolved(TypeRef ref, TypeNode node, List<String> diagnostics) {
            this.ref = ref;
            this.node = node;
            this.diagnostics = Collections.unmodifiableList(diagnostics);
        }

        /** The printed type, the models it names (each is in the graph) and the identifiers it needs. */
        public TypeRef ref() {
            return ref;
        }

        /** The printed type, as the language writes it. */
        public String text() {
            return ref.text();
        }

        /** The structural type the text prints. */
        public TypeNode node() {
            return node;
        }

        /** What was lost deciding the type, empty when the schema resolved fully. */
        public List<String> diagnostics() {
            return diagnostics;
        }
    }

    /**
     * Decides the type of a schema in operation position.
     *
     * @param schema the schema, or null (a body or response without a schema), which is the generic type
     * @return the decided type; never null, never a type that names a model the graph does not hold
     */
    public Resolved resolve(@Nullable Schema<?> schema) {
        return resolve(schema, ModelRenderer.forOperations(graph, decisions, descriptor, tokens));
    }

    /**
     * Decides the type of the schema of a response header, or of an item of it. It is the operation type,
     * except that an integer with no format is the language's 32-bit integer (a language that declares a
     * type for an unformatted integer keeps that type): the width the generated header classes expose.
     *
     * @param schema the header schema, or null
     * @return the decided type, as {@link #resolve(Schema)} returns it
     */
    public Resolved resolveHeader(@Nullable Schema<?> schema) {
        return resolve(schema, ModelRenderer.forHeaders(graph, decisions, descriptor, tokens));
    }

    private Resolved resolve(@Nullable Schema<?> schema, ModelRenderer printer) {
        List<String> lost = new ArrayList<>();
        TypeNode node;
        if (schema == null) {
            node = generic();
        } else {
            try {
                node = resolver.resolveOperationType(schema, lost);
            } catch (RuntimeException e) {
                lost.add("the schema could not be resolved (" + e.getMessage() + "); treated as any");
                node = generic();
            }
        }
        if (!declared(node)) {
            lost.add("the type names a model that is not declared; treated as any");
            node = generic();
        }
        return new Resolved(printer.operationTypeRef(node), node, lost);
    }

    private static TypeNode generic() {
        return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
    }

    /** Whether every model a type names is a model of the graph, through containers and tuples. */
    private boolean declared(TypeNode t) {
        if (t instanceof TypeNode.Ref) {
            return graph.model(((TypeNode.Ref) t).target()).isPresent();
        }
        if (t instanceof TypeNode.ListOf) {
            return declared(((TypeNode.ListOf) t).item());
        }
        if (t instanceof TypeNode.MapOf) {
            return declared(((TypeNode.MapOf) t).value());
        }
        if (t instanceof TypeNode.Tuple) {
            for (TypeNode item : ((TypeNode.Tuple) t).items()) {
                if (!declared(item)) {
                    return false;
                }
            }
        }
        return true;
    }
}

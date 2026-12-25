package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode;
import io.github.mridang.codegen.generators.model.TypeRef;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

    private static final Logger LOGGER = LoggerFactory.getLogger(OperationTypes.class);

    private final SharedModelGenerator.Result models;
    private final Set<String> warned = Collections.synchronizedSet(new HashSet<>());

    /**
     * Decides operation types against the models of one generation.
     *
     * @param models the decided models, whose graph, names and descriptor the operation types share
     */
    public OperationTypes(SharedModelGenerator.Result models) {
        this.models = models;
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
        return resolve(schema, false);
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
        return resolve(schema, true);
    }

    /**
     * The text an operation prints for a schema, with a warning for what could not be resolved.
     *
     * @param schema the schema
     * @param header whether the schema is in response header position, see {@link #resolveHeader(Schema)}
     * @param streamsBinary whether the language maps binary content to a type other than the one its models hold
     * @return the printed type, or null when the type holds binary content the language streams, which the
     *     language prints itself
     */
    @Nullable
    public String printedType(Schema<?> schema, boolean header, boolean streamsBinary) {
        return printedType(schema, header, streamsBinary, true);
    }

    /**
     * As {@link #printedType(Schema, boolean, boolean)}, saying whether what was lost is warned about. A schema
     * the base generator types while it builds a model is not in operation position, and an inline schema of a
     * model is no loss of an operation: it is warned about only when an operation declares it (#836).
     *
     * @param schema the schema
     * @param header whether the schema is in response header position
     * @param streamsBinary whether the language maps binary content to a type other than the one its models hold
     * @param warn whether to warn about what could not be resolved
     * @return the printed type, or null when the type holds binary content the language streams
     */
    @Nullable
    public String printedType(Schema<?> schema, boolean header, boolean streamsBinary, boolean warn) {
        Resolved resolved = resolve(schema, header);
        for (String lost : resolved.diagnostics()) {
            if (warn && warned.add(lost)) {
                LOGGER.warn("operation type: {}", lost);
            }
        }
        return streamsBinary && carriesBinary(resolved.node()) ? null : resolved.text();
    }

    /**
     * The text a parameter prints for a schema that is a reference: a model by its bare name (the file imports
     * it), anything else as {@link #printedType(Schema, boolean, boolean)} decides it.
     *
     * @param schema the referencing schema of the parameter
     * @param header whether the schema is in response header position
     * @param streamsBinary whether the language streams binary content
     * @return the printed type, or null when the language prints it itself
     */
    @Nullable
    public String printedParameterType(Schema<?> schema, boolean header, boolean streamsBinary) {
        Resolved resolved = resolve(schema);
        if (resolved.node() instanceof TypeNode.Ref) {
            DecidedModel model = models.models().get(((TypeNode.Ref) resolved.node()).target());
            if (model != null) {
                return model.typeName();
            }
        }
        return printedType(schema, header, streamsBinary);
    }

    private static boolean carriesBinary(TypeNode node) {
        return switch (node) {
            case TypeNode.Scalar scalar -> scalar.kind() == TypeNode.ScalarKind.BINARY;
            case TypeNode.ListOf list -> carriesBinary(list.item());
            case TypeNode.MapOf map -> carriesBinary(map.value());
            case TypeNode.Ref _, TypeNode.Tuple _ -> false;
        };
    }

    private Resolved resolve(@Nullable Schema<?> schema, boolean header) {
        List<String> lost = new ArrayList<>();
        TypeNode node;
        if (schema == null) {
            node = generic();
        } else {
            try {
                node = models.resolveOperationType(schema, lost);
            } catch (RuntimeException e) {
                lost.add("the schema could not be resolved (" + e.getMessage() + "); treated as any");
                node = generic();
            }
        }
        if (!declared(node)) {
            lost.add("the type names a model that is not declared; treated as any");
            node = generic();
        }
        return new Resolved(models.printOperationType(node, header), node, lost);
    }

    private static TypeNode generic() {
        return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
    }

    /** Whether every model a type names is a model of the graph, through containers and tuples. */
    private boolean declared(TypeNode t) {
        return switch (t) {
            case TypeNode.Ref ref -> models.declares(ref.target());
            case TypeNode.ListOf list -> declared(list.item());
            case TypeNode.MapOf map -> declared(map.value());
            case TypeNode.Tuple tuple -> tuple.items().stream().allMatch(this::declared);
            case TypeNode.Scalar _ -> true;
        };
    }
}

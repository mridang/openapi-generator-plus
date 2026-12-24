package org.openapitools.codegen;

import io.github.mridang.codegen.generators.files.GenerationPool;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The models of a document, built on two threads of the {@link GenerationPool} before upstream asks for them.
 *
 * <p>The order of two models matters in one case. While upstream builds a component it puts the target of an alias
 * in the place of a property that refers to it, in the document; a model that composes the component copies its
 * properties, and a copy of the target is not in all details what a copy of the reference gives. So the models that
 * compose others, and the components they compose, are built by one thread in the order of the document, and the
 * other thread builds the models that are neither. There are two threads and not one per processor because the
 * compiler of the JVM needs the other processors in this stage.
 */
@SuppressWarnings("rawtypes")
final class PreparedModels {

    private static final Logger LOGGER = LoggerFactory.getLogger(PreparedModels.class);

    private final CodegenConfig config;

    private final Map<String, Schema> schemas;

    private final Map<String, CodegenModel> finished = new ConcurrentHashMap<>();

    private final Set<String> failed = ConcurrentHashMap.newKeySet();

    /**
     * Builds the models upstream is going to ask for. A model whose building fails is left out, so that upstream
     * builds it again and reports the failure where a serial run does.
     *
     * @param config the generator, which can build several models at a time
     * @param openAPI the document
     * @param unused the schemas that get no model because only form bodies use them
     */
    PreparedModels(CodegenConfig config, OpenAPI openAPI, List<String> unused) {
        this.config = config;
        this.schemas = ModelUtils.getSchemas(openAPI);
        final Set<String> skipped = new HashSet<>(unused);
        final Set<String> composed = composed();
        final List<String> inOrder = new ArrayList<>();
        final Queue<String> inAnyOrder = new ConcurrentLinkedQueue<>();
        schemas.forEach((name, schema) -> {
            if (!skipped.contains(name) && getsModel(name, schema, openAPI)) {
                (composed.contains(name) ? inOrder : inAnyOrder).add(name);
            }
        });
        GenerationPool.shared().map(List.of(inOrder, List.<String>of()), first -> {
            first.forEach(this::build);
            for (String name = inAnyOrder.poll(); name != null; name = inAnyOrder.poll()) {
                build(name);
            }
            return first;
        });
    }

    /**
     * Whether every model was built, so that upstream builds none and the document stays as it is now.
     *
     * @return false when one is left for upstream to build
     */
    boolean isComplete() {
        return failed.isEmpty();
    }

    private void build(String name) {
        try {
            final CodegenModel model = config.fromModel(name, schemas.get(name));
            if (model == null) {
                failed.add(name);
            } else {
                finished.put(name, model);
            }
        } catch (RuntimeException e) {
            failed.add(name);
            LOGGER.debug("The model {} is built again where a serial run builds it", name, e);
        }
    }

    /** The names of the components that compose others, and of the ones they compose. */
    private Set<String> composed() {
        final Set<String> names = new HashSet<>();
        schemas.forEach((name, schema) -> {
            if (ModelUtils.isComposedSchema(schema)) {
                names.add(name);
                addMembers(schema, names, Collections.newSetFromMap(new IdentityHashMap<>()));
            }
        });
        return names;
    }

    private void addMembers(@Nullable Schema<?> schema, Set<String> names, Set<Schema> seen) {
        if (schema == null || !seen.add(schema)) {
            return;
        }
        if (schema.get$ref() != null) {
            final String name = ModelUtils.getSimpleRef(schema.get$ref());
            names.add(name);
            addMembers(schemas.get(name), names, seen);
        }
        for (final List<Schema> members : Arrays.asList(schema.getAllOf(), schema.getAnyOf(), schema.getOneOf())) {
            if (members != null) {
                members.forEach(member -> addMembers(member, names, seen));
            }
        }
    }

    /** Whether upstream builds a model for a schema; the conditions are those of its {@code generateModels}. */
    private boolean getsModel(String name, Schema schema, OpenAPI openAPI) {
        if (config.schemaMapping().containsKey(name)
                || (schema.getExtensions() != null
                        && Boolean.TRUE.equals(schema.getExtensions().get(CodegenConstants.X_INTERNAL)))) {
            return false;
        }
        if (ModelUtils.isFreeFormObject(schema, openAPI)) {
            return ModelUtils.shouldGenerateFreeFormObjectModel(name, config);
        }
        if (ModelUtils.isMapSchema(schema)) {
            return ModelUtils.shouldGenerateMapModel(schema);
        }
        return !ModelUtils.isArraySchema(schema) || ModelUtils.shouldGenerateArrayModel(schema);
    }

    /**
     * The generator as upstream sees it during the stage: it hands each finished model over once.
     *
     * @return the view
     */
    CodegenConfig asConfig() {
        return ConfigView.answering(config, "fromModel", arguments -> finished.remove((String) arguments[0]));
    }
}

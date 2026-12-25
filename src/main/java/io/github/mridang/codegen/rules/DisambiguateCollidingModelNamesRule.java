package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Keeps an inline schema the inliner named after a component from overwriting that component (#305).
 * The inliner names an inline composed property after its owner and property (for example
 * {@code TemplateSigner_verification_method}), and checks the name only against the other raw
 * component keys. The generator then camel-cases that name into a model name, which can equal the
 * model name of a component the document wrote (for example {@code TemplateSignerVerificationMethod}),
 * and the two models collide. Within such a group, the one component the document wrote keeps its
 * name. Every other member of the group moves to a fresh key with the {@code _N} suffix the inliner
 * uses for its own clashes, and every reference to it follows.
 */
public class DisambiguateCollidingModelNamesRule implements CustomNormalizationRule {

    private static final String COMPONENT_PREFIX = "#/components/schemas/";

    private final Set<String> specComponents;
    private final Function<String, String> modelName;

    /**
     * @param specComponents the component schema keys the document as written declares
     * @param modelName the model name a key generates, as the language spells it
     */
    public DisambiguateCollidingModelNamesRule(
            final Set<String> specComponents, final Function<String, String> modelName) {
        this.specComponents = Set.copyOf(specComponents);
        this.modelName = modelName;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema> components = openAPI.getComponents().getSchemas();
        final Set<String> takenKeys = new HashSet<>(components.keySet());
        final Set<String> takenModels = new HashSet<>();
        final Map<String, List<String>> byModel = new TreeMap<>();
        for (String key : components.keySet()) {
            takenModels.add(modelName.apply(key));
            byModel.computeIfAbsent(modelName.apply(key), k -> new ArrayList<>()).add(key);
        }
        final Map<String, String> moved = new LinkedHashMap<>();
        for (List<String> group : byModel.values()) {
            if (group.size() < 2) {
                continue;
            }
            final long fromSpec = group.stream().filter(specComponents::contains).count();
            if (fromSpec != 1) {
                logger.debug("Left {} as it is: {} of its components are written in the document.", group, fromSpec);
                continue;
            }
            for (String key : group) {
                if (specComponents.contains(key)) {
                    continue;
                }
                final String fresh = freshKey(key, takenKeys, takenModels);
                components.put(fresh, components.remove(key));
                moved.put(COMPONENT_PREFIX + key, COMPONENT_PREFIX + fresh);
                logger.debug("Renamed the inline component '{}' to '{}' so it does not overwrite '{}'.",
                        key, fresh, group.getFirst());
            }
        }
        if (moved.isEmpty()) {
            return;
        }
        new RewriteReferences(moved).apply(openAPI, ruleConfig, logger);
        for (Schema<?> schema : components.values()) {
            rewriteRoot(schema, moved);
        }
        rewriteRootContent(openAPI, moved);
    }

    /** The first {@code key_N} whose key and model name are both free. */
    private String freshKey(String key, Set<String> takenKeys, Set<String> takenModels) {
        int count = 2;
        while (true) {
            final String candidate = key + "_" + count++;
            if (!takenKeys.contains(candidate) && !takenModels.contains(modelName.apply(candidate))) {
                takenKeys.add(candidate);
                takenModels.add(modelName.apply(candidate));
                return candidate;
            }
        }
    }

    /** Rewrites the references held in the children of every schema that is not itself a reference. */
    private static final class RewriteReferences extends SchemaWalkingRule {

        private final Map<String, String> moved;

        RewriteReferences(Map<String, String> moved) {
            this.moved = moved;
        }

        @Override
        protected void visit(Schema<?> schema, Logger logger) {
            rewriteChildren(schema, moved);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void rewriteChildren(Schema<?> schema, Map<String, String> moved) {
        if (schema.getProperties() != null) {
            for (Schema child : (Iterable<Schema>) schema.getProperties().values()) {
                rewriteRoot(child, moved);
            }
        }
        rewriteRoot(schema.getItems(), moved);
        if (schema.getAdditionalProperties() instanceof Schema) {
            rewriteRoot((Schema) schema.getAdditionalProperties(), moved);
        }
        rewriteList(schema.getAllOf(), moved);
        rewriteList(schema.getAnyOf(), moved);
        rewriteList(schema.getOneOf(), moved);
        rewriteList(schema.getPrefixItems(), moved);
        rewriteRoot(schema.getNot(), moved);
    }

    @SuppressWarnings("rawtypes")
    private static void rewriteList(@Nullable List<Schema> schemas, Map<String, String> moved) {
        if (schemas != null) {
            for (Schema schema : schemas) {
                rewriteRoot(schema, moved);
            }
        }
    }

    /** Rewrites the reference a schema is, when it is one. */
    @SuppressWarnings("rawtypes")
    private static void rewriteRoot(@Nullable Schema schema, Map<String, String> moved) {
        if (schema != null && schema.get$ref() != null && moved.containsKey(schema.get$ref())) {
            schema.set$ref(moved.get(schema.get$ref()));
        }
    }

    /** Rewrites the references that are a whole schema of a parameter, body or response. */
    private static void rewriteRootContent(OpenAPI openAPI, Map<String, String> moved) {
        if (openAPI.getComponents() != null) {
            if (openAPI.getComponents().getParameters() != null) {
                for (Parameter parameter : openAPI.getComponents().getParameters().values()) {
                    rewriteParameter(parameter, moved);
                }
            }
            if (openAPI.getComponents().getRequestBodies() != null) {
                for (RequestBody body : openAPI.getComponents().getRequestBodies().values()) {
                    rewriteContent(body == null ? null : body.getContent(), moved);
                }
            }
            if (openAPI.getComponents().getResponses() != null) {
                for (ApiResponse response : openAPI.getComponents().getResponses().values()) {
                    rewriteContent(response == null ? null : response.getContent(), moved);
                }
            }
        }
        if (openAPI.getPaths() == null) {
            return;
        }
        for (PathItem item : openAPI.getPaths().values()) {
            if (item == null) {
                continue;
            }
            if (item.getParameters() != null) {
                item.getParameters().forEach(parameter -> rewriteParameter(parameter, moved));
            }
            for (Operation operation : item.readOperations()) {
                if (operation.getParameters() != null) {
                    operation.getParameters().forEach(parameter -> rewriteParameter(parameter, moved));
                }
                if (operation.getRequestBody() != null) {
                    rewriteContent(operation.getRequestBody().getContent(), moved);
                }
                if (operation.getResponses() != null) {
                    for (ApiResponse response : operation.getResponses().values()) {
                        rewriteContent(response == null ? null : response.getContent(), moved);
                    }
                }
            }
        }
    }

    private static void rewriteParameter(@Nullable Parameter parameter, Map<String, String> moved) {
        if (parameter != null) {
            rewriteRoot(parameter.getSchema(), moved);
            rewriteContent(parameter.getContent(), moved);
        }
    }

    private static void rewriteContent(@Nullable Content content, Map<String, String> moved) {
        if (content == null) {
            return;
        }
        for (MediaType mediaType : content.values()) {
            if (mediaType != null) {
                rewriteRoot(mediaType.getSchema(), moved);
            }
        }
    }
}

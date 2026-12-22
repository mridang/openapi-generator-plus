package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.regex.Pattern;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rewrites OAS 3.1 / JSON Schema 2020-12 {@code prefixItems} (positional tuples) into a
 * fixed-arity object model that every language generator already knows how to emit as a
 * named model (D188, #85).
 *
 * <p>A {@code prefixItems} schema declares one schema per index, e.g.:
 * <pre>
 *   type: array
 *   prefixItems:
 *     - type: number
 *     - type: number
 *     - type: string
 * </pre>
 *
 * <p>Translation, applied to every schema that has a non-empty {@code prefixItems}:
 * <ul>
 *   <li>{@code type} becomes {@code object}; {@code items} is removed;
 *       {@code additionalProperties} is {@code false}.</li>
 *   <li>Each index becomes a required property, in order. The property is named by the
 *       item schema's {@code title} when that is a plain identifier unique in the tuple,
 *       otherwise {@code item0}, {@code item1}, ... (the index).</li>
 *   <li>The schema is marked with the generator-owned extension {@link #X_TUPLE} so that
 *       the shared model code sets {@code isTuple} and the per-index {@code tupleIndex}
 *       for the templates. The marker is the only thing the templates read; they never
 *       read the spec extension directly.</li>
 *   <li>{@code prefixItems} is then cleared so the rest of the pipeline never sees it.</li>
 * </ul>
 *
 * <p>Exact arity: a tuple value is an array of exactly its declared elements. Elements after
 * the prefix (an {@code items} schema beside {@code prefixItems}) are not modelled, and a
 * longer or shorter array is rejected when a language decodes it. This is the same in all
 * twelve SDKs.
 *
 * <p>The rule runs twice. The stock normaliser rebuilds every array schema of an OpenAPI 3.1
 * document without its {@code prefixItems}, so {@link #nested()} runs before it and rewrites the
 * tuples no later step can take back from the document as written: every tuple except a
 * component and a property of a component, which {@code RawSpecReader} restores and names
 * (#679). The rule itself runs after the normaliser on whatever is left.
 */
public class NormalizePrefixItemsRule implements CustomNormalizationRule {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** Generator-owned marker on a rewritten tuple schema; read by the shared model code. */
    public static final String X_TUPLE = "x-generator-tuple";

    private static final String OBJECT_TYPE = "object";

    /** Whether the components and their properties are left for the later run. */
    private final boolean nestedOnly;

    /** The schemas the early run walks through without rewriting them. */
    private final Set<Schema<?>> kept = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

    /** The rule that rewrites every tuple. */
    public NormalizePrefixItemsRule() {
        this(false);
    }

    private NormalizePrefixItemsRule(boolean nestedOnly) {
        this.nestedOnly = nestedOnly;
    }

    /**
     * The rule for the run before the stock normaliser: it rewrites every tuple except a component
     * and a property of a component, and leaves the ordered parts of a multipart request body alone.
     *
     * @return the early rule
     */
    public static NormalizePrefixItemsRule nested() {
        return new NormalizePrefixItemsRule(true);
    }

    @Override
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        logger.info("Starting NORMALIZE_PREFIX_ITEMS rule (OAS 3.1 prefixItems tuples).");

        Set<Schema<?>> visited = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

        kept.clear();
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            if (nestedOnly) {
                for (Schema<?> schema : openAPI.getComponents().getSchemas().values()) {
                    keep(schema);
                }
            }
            for (Schema<?> schema : openAPI.getComponents().getSchemas().values()) {
                walk(schema, visited, logger);
            }
        }

        if (openAPI.getComponents() != null && openAPI.getComponents().getParameters() != null) {
            for (Parameter parameter : openAPI.getComponents().getParameters().values()) {
                if (parameter != null) {
                    walk(parameter.getSchema(), visited, logger);
                    walkContent(parameter.getContent(), visited, logger);
                }
            }
        }

        if (openAPI.getComponents() != null && openAPI.getComponents().getRequestBodies() != null) {
            for (RequestBody requestBody : openAPI.getComponents().getRequestBodies().values()) {
                if (requestBody != null) {
                    walkContent(parts(requestBody.getContent()), visited, logger);
                }
            }
        }

        if (openAPI.getComponents() != null && openAPI.getComponents().getResponses() != null) {
            for (ApiResponse apiResponse : openAPI.getComponents().getResponses().values()) {
                if (apiResponse != null) {
                    walkContent(apiResponse.getContent(), visited, logger);
                }
            }
        }

        // A path that refers to a reusable path item is replaced by a copy of it only after the early
        // run, so the reusable path items are read too (#714).
        final List<PathItem> pathItems = new ArrayList<>();
        if (openAPI.getPaths() != null) {
            pathItems.addAll(openAPI.getPaths().values());
        }
        if (openAPI.getComponents() != null && openAPI.getComponents().getPathItems() != null) {
            pathItems.addAll(openAPI.getComponents().getPathItems().values());
        }
        if (!pathItems.isEmpty()) {
            for (PathItem pathItem : pathItems) {
                if (pathItem == null) {
                    continue;
                }
                if (pathItem.getParameters() != null) {
                    for (Parameter parameter : pathItem.getParameters()) {
                        if (parameter != null) {
                            walk(parameter.getSchema(), visited, logger);
                            walkContent(parameter.getContent(), visited, logger);
                        }
                    }
                }
                for (Operation operation : pathItem.readOperations()) {
                    walkOperation(operation, visited, logger);
                }
            }
        }

        logger.info("NORMALIZE_PREFIX_ITEMS rule completed.");
    }

    /** Marks a component and its own properties as the ones the later run rewrites. */
    @SuppressWarnings("rawtypes")
    private void keep(@Nullable Schema<?> component) {
        if (component == null) {
            return;
        }
        kept.add(component);
        final Map<String, Schema> properties = component.getProperties();
        if (properties != null) {
            for (Schema<?> property : properties.values()) {
                if (property != null) {
                    kept.add(property);
                }
            }
        }
    }

    /** The content of a request body the run rewrites: all of it, or in the early run all but multipart. */
    @Nullable
    private Content parts(@Nullable Content content) {
        if (!nestedOnly || content == null) {
            return content;
        }
        final Content rest = new Content();
        for (Map.Entry<String, MediaType> entry : content.entrySet()) {
            if (!entry.getKey().trim().toLowerCase(java.util.Locale.ROOT).startsWith("multipart/")) {
                rest.addMediaType(entry.getKey(), entry.getValue());
            }
        }
        return rest;
    }

    private void walkOperation(Operation operation, Set<Schema<?>> visited, Logger logger) {
        if (operation == null) {
            return;
        }
        if (operation.getParameters() != null) {
            for (Parameter parameter : operation.getParameters()) {
                if (parameter != null) {
                    walk(parameter.getSchema(), visited, logger);
                    walkContent(parameter.getContent(), visited, logger);
                }
            }
        }
        if (operation.getRequestBody() != null) {
            walkContent(parts(operation.getRequestBody().getContent()), visited, logger);
        }
        if (operation.getResponses() != null) {
            for (ApiResponse apiResponse : operation.getResponses().values()) {
                if (apiResponse != null) {
                    walkContent(apiResponse.getContent(), visited, logger);
                }
            }
        }
    }

    private void walkContent(@Nullable Content content, Set<Schema<?>> visited, Logger logger) {
        if (content == null) {
            return;
        }
        for (MediaType mediaType : content.values()) {
            if (mediaType != null) {
                walk(mediaType.getSchema(), visited, logger);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void walk(@Nullable Schema schema, Set<Schema<?>> visited, Logger logger) {
        if (schema == null || schema.get$ref() != null) {
            return;
        }
        if (!visited.add(schema)) {
            return;
        }

        if (!kept.contains(schema)) {
            applyToSchema(schema, logger);
        }

        Map<String, Schema> properties = schema.getProperties();
        if (properties != null) {
            for (Schema<?> child : properties.values()) {
                walk(child, visited, logger);
            }
        }
        if (schema.getItems() != null) {
            walk(schema.getItems(), visited, logger);
        }
        Object addProps = schema.getAdditionalProperties();
        if (addProps instanceof Schema) {
            walk((Schema<?>) addProps, visited, logger);
        }
        walkList(schema.getAllOf(), visited, logger);
        walkList(schema.getAnyOf(), visited, logger);
        walkList(schema.getOneOf(), visited, logger);
        if (schema.getNot() != null) {
            walk(schema.getNot(), visited, logger);
        }
    }

    @SuppressWarnings({"rawtypes"})
    private void walkList(@Nullable List<Schema> list, Set<Schema<?>> visited, Logger logger) {
        if (list == null) {
            return;
        }
        for (Schema<?> s : new ArrayList<Schema>(list)) {
            walk(s, visited, logger);
        }
    }

    /**
     * Rewrites one schema's {@code prefixItems} into a required, ordered object model and
     * marks it with {@link #X_TUPLE}. Idempotent: {@code prefixItems} is cleared, so a second
     * run finds nothing to rewrite.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void applyToSchema(Schema<?> schema, Logger logger) {
        List<Schema> prefixItems = schema.getPrefixItems();
        if (prefixItems == null || prefixItems.isEmpty()) {
            return;
        }

        final List<String> titles = new ArrayList<>();
        for (Schema item : prefixItems) {
            titles.add(item == null ? null : item.getTitle());
        }
        final List<String> names = slotNames(titles);
        final Map<String, Schema> properties = new LinkedHashMap<>();
        for (int i = 0; i < prefixItems.size(); i++) {
            Schema item = prefixItems.get(i);
            properties.put(names.get(i), item == null ? new ObjectSchema() : item);
        }

        if (nestedOnly) {
            // The form the parser gives the same object in a 3.1 document: the type set, with the
            // null type kept, and no single type.
            final Set<String> types = new java.util.LinkedHashSet<>();
            if (schema.getTypes() != null) {
                for (String type : schema.getTypes()) {
                    types.add("array".equals(type) ? OBJECT_TYPE : type);
                }
            }
            types.add(OBJECT_TYPE);
            schema.setTypes(types);
            if (schema.getType() != null) {
                schema.setType(OBJECT_TYPE);
            }
        } else {
            schema.setType(OBJECT_TYPE);
            schema.setTypes(null);
        }
        schema.setItems(null);
        schema.setPrefixItems(null);
        schema.setAdditionalProperties(false);
        schema.setProperties(properties);
        schema.setRequired(new ArrayList<>(names));
        schema.addExtension(X_TUPLE, true);
        logger.debug("Normalized prefixItems tuple ({} items) on schema '{}'.",
                prefixItems.size(), schema.getName());
    }

    /**
     * Names the slots of a tuple: the item's title when it is a plain identifier unique within the
     * tuple, otherwise {@code item<index>}. Shared by the document rewrite of
     * {@code OpenApi32ParserExtension} so that both paths name the slots the same way.
     *
     * @param titles the title of each item in order, or null for an item without one
     * @return one property name per item
     */
    public static List<String> slotNames(List<String> titles) {
        final List<String> names = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        for (int i = 0; i < titles.size(); i++) {
            final String title = titles.get(i);
            String name = title != null && IDENTIFIER.matcher(title).matches() ? title : "item" + i;
            if (!used.add(name)) {
                name = "item" + i;
                used.add(name);
            }
            names.add(name);
        }
        return names;
    }
}

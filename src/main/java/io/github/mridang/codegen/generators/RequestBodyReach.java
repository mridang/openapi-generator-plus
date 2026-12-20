package io.github.mridang.codegen.generators;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The component schemas a request body can carry, directly or through any schema it holds.
 *
 * <p>The opt-in constraint validator runs on request bodies only, so a schema that no request body
 * reaches (a response envelope, an error body) needs no validator. A body typed as a parent can carry
 * a model that extends it through {@code allOf}, so those models are reached too.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class RequestBodyReach {

    private static final String SCHEMA_PREFIX = "#/components/schemas/";
    private static final String BODY_PREFIX = "#/components/requestBodies/";

    private RequestBodyReach() {}

    /**
     * Finds the names of the component schemas reachable from a request body.
     *
     * @param openAPI the document, or null
     * @return the schema names in the order they were found; empty when there is no document
     */
    public static Set<String> schemaNames(@Nullable OpenAPI openAPI) {
        final Set<String> reached = new LinkedHashSet<>();
        if (openAPI == null) {
            return reached;
        }
        final Components components = openAPI.getComponents();
        final Map<String, Schema> schemas = components == null || components.getSchemas() == null
                ? Map.of()
                : components.getSchemas();
        final Deque<String> pending = new ArrayDeque<>();
        final List<RequestBody> bodies = new ArrayList<>();
        if (openAPI.getPaths() != null) {
            for (final PathItem item : openAPI.getPaths().values()) {
                for (final Operation operation : item.readOperations()) {
                    if (operation.getRequestBody() != null) {
                        bodies.add(operation.getRequestBody());
                    }
                }
            }
        }
        for (final RequestBody body : bodies) {
            collect(resolve(body, components), pending);
        }
        boolean grew = true;
        while (grew) {
            while (!pending.isEmpty()) {
                final String name = pending.pop();
                if (!reached.add(name)) {
                    continue;
                }
                final Schema<?> schema = schemas.get(name);
                if (schema != null) {
                    walk(schema, pending);
                }
            }
            grew = false;
            // A model that extends a reached model through allOf can be carried where its parent is typed.
            for (final Map.Entry<String, Schema> entry : schemas.entrySet()) {
                if (!reached.contains(entry.getKey()) && extendsReached(entry.getValue(), reached)) {
                    pending.push(entry.getKey());
                    grew = true;
                }
            }
        }
        return reached;
    }

    private static boolean extendsReached(Schema<?> schema, Set<String> reached) {
        final List<Schema> parts = schema.getAllOf();
        if (parts == null) {
            return false;
        }
        for (final Schema<?> part : parts) {
            final String name = name(part.get$ref(), SCHEMA_PREFIX);
            if (name != null && reached.contains(name)) {
                return true;
            }
        }
        return false;
    }

    private static RequestBody resolve(RequestBody body, @Nullable Components components) {
        final String name = name(body.get$ref(), BODY_PREFIX);
        if (name != null && components != null && components.getRequestBodies() != null) {
            final RequestBody target = components.getRequestBodies().get(name);
            if (target != null) {
                return target;
            }
        }
        return body;
    }

    private static void collect(RequestBody body, Deque<String> pending) {
        final Content content = body.getContent();
        if (content == null) {
            return;
        }
        for (final MediaType media : content.values()) {
            if (media.getSchema() != null) {
                walk(media.getSchema(), pending);
            }
        }
    }

    /** Queues every schema the given schema names, and walks the schemas written inline inside it. */
    private static void walk(Schema<?> schema, Deque<String> pending) {
        final String name = name(schema.get$ref(), SCHEMA_PREFIX);
        if (name != null) {
            pending.push(name);
            return;
        }
        if (schema.getProperties() != null) {
            for (final Schema<?> property : schema.getProperties().values()) {
                walk(property, pending);
            }
        }
        if (schema.getItems() != null) {
            walk(schema.getItems(), pending);
        }
        if (schema.getAdditionalProperties() instanceof Schema) {
            walk((Schema<?>) schema.getAdditionalProperties(), pending);
        }
        walkAll(schema.getAllOf(), pending);
        walkAll(schema.getOneOf(), pending);
        walkAll(schema.getAnyOf(), pending);
        if (schema.getDiscriminator() != null && schema.getDiscriminator().getMapping() != null) {
            for (final String target : schema.getDiscriminator().getMapping().values()) {
                // A mapping value is a reference or the bare name of a schema.
                final String mapped = target.indexOf('/') < 0 ? target : name(target, SCHEMA_PREFIX);
                if (mapped != null) {
                    pending.push(mapped);
                }
            }
        }
    }

    private static void walkAll(@Nullable List<Schema> members, Deque<String> pending) {
        if (members != null) {
            for (final Schema<?> member : members) {
                walk(member, pending);
            }
        }
    }

    @Nullable
    private static String name(@Nullable String ref, String prefix) {
        return ref != null && ref.startsWith(prefix) ? ref.substring(prefix.length()) : null;
    }
}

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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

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
        return openAPI == null ? new LinkedHashSet<>() : reach(openAPI, false);
    }

    /**
     * Finds the names of the component schemas reachable from a JSON request body of a PATCH operation:
     * the bodies of a partial update, where an absent key, a null and a value mean three things (D460).
     *
     * @param openAPI the document, or null
     * @return the schema names in the order they were found; empty when there is no document
     */
    public static Set<String> patchSchemaNames(@Nullable OpenAPI openAPI) {
        return openAPI == null ? new LinkedHashSet<>() : reach(openAPI, true);
    }

    private static Set<String> reach(OpenAPI openAPI, boolean jsonPatchBodiesOnly) {
        final Set<String> reached = new LinkedHashSet<>();
        final Components components = openAPI.getComponents();
        final Map<String, Schema> schemas = components == null || components.getSchemas() == null
                ? Map.of()
                : components.getSchemas();
        final Deque<String> pending = new ArrayDeque<>();
        final List<RequestBody> bodies = new ArrayList<>();
        if (openAPI.getPaths() != null) {
            for (final PathItem item : openAPI.getPaths().values()) {
                final List<Operation> operations = !jsonPatchBodiesOnly ? item.readOperations()
                        : item.getPatch() == null ? List.of() : List.of(item.getPatch());
                for (final Operation operation : operations) {
                    if (operation.getRequestBody() != null) {
                        bodies.add(operation.getRequestBody());
                    }
                }
            }
        }
        for (final RequestBody body : bodies) {
            collect(resolve(body, components), jsonPatchBodiesOnly, pending);
        }
        final Set<String> mixedIn = new HashSet<>();
        boolean grew = true;
        while (grew) {
            while (!pending.isEmpty()) {
                final String name = pending.pop();
                if (!reached.add(name)) {
                    continue;
                }
                final Schema<?> schema = schemas.get(name);
                if (schema != null && jsonPatchBodiesOnly) {
                    walkBody(schema, schemas, mixedIn, pending);
                } else if (schema != null) {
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

    /**
     * Walks a schema of a PATCH body. An {@code allOf} part that is no base class only lends its properties
     * to the schema, so what those properties name is reached and the part itself is not: another schema that
     * takes the same part is not carried by the body.
     */
    private static void walkBody(Schema<?> schema, Map<String, Schema> schemas, Set<String> mixedIn,
            Deque<String> pending) {
        final List<Schema> parts = schema.getAllOf();
        if (parts == null) {
            walk(schema, pending);
            return;
        }
        for (final Schema<?> part : parts) {
            final String name = name(part.get$ref(), SCHEMA_PREFIX);
            final Schema<?> target = name == null ? null : schemas.get(name);
            if (target == null || isBase(target, schemas, new HashSet<>())) {
                walk(part, pending);
            } else if (mixedIn.add(name)) {
                walkBody(target, schemas, mixedIn, pending);
            }
        }
        walkMembers(schema, pending);
    }

    /** Whether models extend the schema: it, or a schema it extends, has a discriminator or asks to be a parent. */
    private static boolean isBase(Schema<?> schema, Map<String, Schema> schemas, Set<String> seen) {
        if (schema.getDiscriminator() != null || ModelUtils.isExtensionParent(schema)) {
            return true;
        }
        if (schema.getAllOf() != null) {
            for (final Schema<?> part : schema.getAllOf()) {
                final String name = name(part.get$ref(), SCHEMA_PREFIX);
                final Schema<?> target = name == null ? null : schemas.get(name);
                if (target != null && seen.add(name) && isBase(target, schemas, seen)) {
                    return true;
                }
            }
        }
        return false;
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

    private static void collect(RequestBody body, boolean jsonOnly, Deque<String> pending) {
        final Content content = body.getContent();
        if (content == null) {
            return;
        }
        for (final Map.Entry<String, MediaType> media : content.entrySet()) {
            if (media.getValue().getSchema() != null && (!jsonOnly || MediaTypeVariants.isJson(media.getKey()))) {
                walk(media.getValue().getSchema(), pending);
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
        walkMembers(schema, pending);
        walkAll(schema.getAllOf(), pending);
    }

    /** Walks everything inside a schema but its {@code allOf} parts. */
    private static void walkMembers(Schema<?> schema, Deque<String> pending) {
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

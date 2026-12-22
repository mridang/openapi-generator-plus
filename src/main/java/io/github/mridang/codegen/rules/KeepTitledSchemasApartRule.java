package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import org.slf4j.Logger;

/**
 * Stops the stock inline model resolver from merging schemas that only share a title.
 *
 * <p>The resolver treats two titled schemas as one model when they are equal after their
 * {@code description} and {@code example} are removed, and deletes one of them. Two
 * components the document declares apart then become one, and the numbered names of the models after
 * them shift. {@link #mark} gives every titled schema a marker that takes part in that comparison:
 * a component has a marker of its own, and inline schemas share one only when they are equal in
 * full, which the resolver has always merged. {@link #clear} removes the markers once the resolver
 * has run.
 */
public final class KeepTitledSchemasApartRule {

    private static final String MARKER = "x-codegen-plus-titled";

    private KeepTitledSchemasApartRule() {}

    /** Marks every titled schema of the document. */
    @SuppressWarnings("rawtypes")
    public static void mark(OpenAPI openAPI, Logger logger) {
        final IdentityHashMap<Schema<?>, String> markers = new IdentityHashMap<>();
        final Map<String, String> inline = new HashMap<>();
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            for (final Map.Entry<String, Schema> entry : openAPI.getComponents().getSchemas().entrySet()) {
                if (entry.getValue() != null && entry.getValue().getTitle() != null) {
                    markers.put(entry.getValue(), "component " + entry.getKey());
                }
            }
        }
        // The markers are written after every schema has been compared, so that a schema that two
        // parents share does not make the second parent look different from the first.
        new SchemaWalkingRule() {
            @Override
            protected void visit(Schema<?> schema, Logger log) {
                if (schema.getTitle() != null && !markers.containsKey(schema)) {
                    markers.put(schema, inline.computeIfAbsent(content(schema), c -> "inline " + inline.size()));
                }
            }
        }.apply(openAPI, Collections.emptyMap(), logger);
        markers.forEach((schema, marker) -> schema.addExtension(MARKER, marker));
    }

    /** Removes the markers, so they never reach a template. */
    @SuppressWarnings("rawtypes")
    public static void clear(OpenAPI openAPI, Logger logger) {
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            for (final Schema schema : openAPI.getComponents().getSchemas().values()) {
                unmark(schema);
            }
        }
        new SchemaWalkingRule() {
            @Override
            protected void visit(Schema<?> schema, Logger log) {
                unmark(schema);
            }

            @Override
            protected void visitReference(Schema<?> schema, Logger log) {
                unmark(schema);
            }
        }.apply(openAPI, Collections.emptyMap(), logger);
    }

    private static void unmark(Schema<?> schema) {
        if (schema != null && schema.getExtensions() != null
                && schema.getExtensions().remove(MARKER) != null && schema.getExtensions().isEmpty()) {
            schema.setExtensions(null);
        }
    }

    private static String content(Schema<?> schema) {
        try {
            return Json.mapper().writeValueAsString(schema);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A schema could not be written as JSON", e);
        }
    }
}

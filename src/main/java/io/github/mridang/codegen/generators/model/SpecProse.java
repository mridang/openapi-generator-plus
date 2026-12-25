package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.Collections;
import java.util.Set;
import org.apache.commons.text.StringEscapeUtils;

/**
 * The prose of a document as the SDKs print it: HTML entities in titles, summaries and descriptions are read as the
 * characters they stand for, and an operation with no summary or description of its own takes its path item's.
 */
public final class SpecProse {

    private SpecProse() {
    }

    /**
     * Unescapes one piece of prose. An entity starts with an ampersand, so a text without one is itself.
     *
     * @param input the text as written, or null
     * @return the text with its HTML entities read, or null
     */
    public static String unescape(String input) {
        return input == null || input.indexOf('&') < 0 ? input : StringEscapeUtils.unescapeHtml4(input);
    }

    /**
     * Rewrites the prose of a document in place.
     *
     * @param openAPI the document
     */
    public static void unescape(OpenAPI openAPI) {
        if (openAPI.getInfo() != null) {
            openAPI.getInfo().setTitle(unescape(openAPI.getInfo().getTitle()));
            openAPI.getInfo().setDescription(unescape(openAPI.getInfo().getDescription()));
            openAPI.getInfo().setSummary(unescape(openAPI.getInfo().getSummary()));
        }
        if (openAPI.getTags() != null) {
            for (Tag tag : openAPI.getTags()) {
                tag.setDescription(unescape(tag.getDescription()));
            }
        }
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            final Set<Schema<?>> seen =
                    Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (Schema<?> schema : openAPI.getComponents().getSchemas().values()) {
                unescapeSchema(schema, seen);
            }
        }
        if (openAPI.getPaths() != null) {
            final Set<Schema<?>> seen =
                    Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (PathItem item : openAPI.getPaths().values()) {
                if (item == null) {
                    continue;
                }
                item.setSummary(unescape(item.getSummary()));
                item.setDescription(unescape(item.getDescription()));
                for (Operation operation : item.readOperations()) {
                    if (operation.getSummary() == null && item.getSummary() != null) {
                        operation.setSummary(item.getSummary());
                    }
                    if (operation.getDescription() == null && item.getDescription() != null) {
                        operation.setDescription(item.getDescription());
                    }
                }
                for (Operation op : item.readOperations()) {
                    unescapeOperation(op, seen);
                }
            }
        }
    }

    static void unescapeOperation(Operation op, Set<Schema<?>> seen) {
        if (op == null) {
            return;
        }
        op.setSummary(unescape(op.getSummary()));
        op.setDescription(unescape(op.getDescription()));
        if (op.getParameters() != null) {
            op.getParameters()
                    .forEach(
                            p -> {
                                if (p != null) {
                                    p.setDescription(unescape(p.getDescription()));
                                    unescapeSchema(p.getSchema(), seen);
                                }
                            });
        }
        if (op.getRequestBody() != null) {
            op.getRequestBody().setDescription(unescape(op.getRequestBody().getDescription()));
            unescapeContent(op.getRequestBody().getContent(), seen);
        }
        if (op.getResponses() != null) {
            op.getResponses()
                    .values()
                    .forEach(
                            r -> {
                                if (r != null) {
                                    r.setDescription(unescape(r.getDescription()));
                                    unescapeContent(r.getContent(), seen);
                                }
                            });
        }
    }

    private static void unescapeContent(
            io.swagger.v3.oas.models.media.Content content, Set<Schema<?>> seen) {
        if (content == null) {
            return;
        }
        content.values()
                .forEach(
                        mt -> {
                            if (mt != null) {
                                unescapeSchema(mt.getSchema(), seen);
                            }
                        });
    }

    private static void unescapeSchema(Schema<?> schema, Set<Schema<?>> seen) {
        if (schema == null || !seen.add(schema)) {
            return;
        }
        schema.setTitle(unescape(schema.getTitle()));
        schema.setDescription(unescape(schema.getDescription()));
        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(p -> unescapeSchema(p, seen));
        }
        unescapeSchema(schema.getItems(), seen);
        if (schema.getAdditionalProperties() instanceof Schema) {
            unescapeSchema((Schema<?>) schema.getAdditionalProperties(), seen);
        }
        if (schema.getAllOf() != null) {
            schema.getAllOf().forEach(s -> unescapeSchema(s, seen));
        }
        if (schema.getAnyOf() != null) {
            schema.getAnyOf().forEach(s -> unescapeSchema(s, seen));
        }
        if (schema.getOneOf() != null) {
            schema.getOneOf().forEach(s -> unescapeSchema(s, seen));
        }
        unescapeSchema(schema.getNot(), seen);
    }
}

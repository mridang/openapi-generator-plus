package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Base of the rules that rewrite individual schemas of a document: it visits every schema
 * reachable from the components and the paths exactly once (children before the schema's own
 * rewrite is not guaranteed; a subclass sees each schema once, parents first) and hands it to
 * {@link #visit}. The schemas of a schema are its properties, its items, its additional
 * properties, the value schemas of its pattern properties and the members of its compositions.
 */
abstract class SchemaWalkingRule implements CustomNormalizationRule {

    private Set<Schema<?>> visited = Set.of();

    /** The document being rewritten, for a rule that follows a reference to its component. */
    @Nullable protected OpenAPI document;

    /** The schema a component is replaced with before it is walked; the component itself by default. */
    protected Schema<?> root(Schema<?> schema, Logger logger) {
        return schema;
    }

    /** Rewrites one schema in place; called once per schema, never for a {@code $ref}. */
    protected abstract void visit(Schema<?> schema, Logger logger);

    /**
     * Called once for a schema that is a {@code $ref}, before the walk leaves it alone. A rule that
     * clears the reference has the schema visited and walked like any other.
     */
    protected void visitReference(Schema<?> schema, Logger logger) {}

    /**
     * Called for every request body before its schemas are walked.
     *
     * @param body the request body
     * @param method the method of its operation, or null for a reusable request body
     */
    protected void visitRequestBody(RequestBody body, @Nullable PathItem.HttpMethod method) {}

    /**
     * Called for every response before its schemas are walked.
     *
     * @param response the response
     * @param code its status code, or null for a reusable response
     */
    protected void visitResponse(ApiResponse response, @Nullable String code) {}

    /** Called for every parameter before its schemas are walked. */
    protected void visitParameter(Parameter parameter) {}

    /** Called for every header of a response and every reusable header. Its schemas are not walked. */
    protected void visitHeader(Header header) {}

    /** Whether the document is an OpenAPI 3.1 or 3.2 one, whose schemas are JSON Schema 2020-12. */
    protected static boolean isJsonSchemaDocument(OpenAPI openAPI) {
        final String version = openAPI.getOpenapi();
        return version != null && (version.startsWith("3.1") || version.startsWith("3.2"));
    }

    @Override
    @SuppressWarnings("rawtypes")
    public final void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        visited = Collections.newSetFromMap(new IdentityHashMap<>(expectedSchemas(openAPI)));
        document = openAPI;
        if (openAPI.getComponents() != null) {
            if (openAPI.getComponents().getSchemas() != null) {
                for (Map.Entry<String, Schema> entry : openAPI.getComponents().getSchemas().entrySet()) {
                    if (entry.getValue() != null) {
                        entry.setValue(root(entry.getValue(), logger));
                    }
                }
                for (Object schema :
                        new ArrayList<Object>(openAPI.getComponents().getSchemas().values())) {
                    walk((Schema<?>) schema, logger);
                }
            }
            if (openAPI.getComponents().getParameters() != null) {
                for (Parameter parameter : openAPI.getComponents().getParameters().values()) {
                    walkParameter(parameter, logger);
                }
            }
            if (openAPI.getComponents().getRequestBodies() != null) {
                for (RequestBody body : openAPI.getComponents().getRequestBodies().values()) {
                    if (body != null) {
                        visitRequestBody(body, null);
                        walkContent(body.getContent(), logger);
                    }
                }
            }
            if (openAPI.getComponents().getResponses() != null) {
                for (ApiResponse response : openAPI.getComponents().getResponses().values()) {
                    if (response != null) {
                        visitResponse(response, null);
                        visitHeaders(response.getHeaders());
                        walkContent(response.getContent(), logger);
                    }
                }
            }
            visitHeaders(openAPI.getComponents().getHeaders());
        }
        if (openAPI.getComponents() != null && openAPI.getComponents().getPathItems() != null) {
            // A path that refers to one is replaced by a copy of it only after the early rules ran.
            for (PathItem item : openAPI.getComponents().getPathItems().values()) {
                walkPathItem(item, logger);
            }
        }
        if (openAPI.getPaths() != null) {
            for (PathItem item : openAPI.getPaths().values()) {
                walkPathItem(item, logger);
            }
        }
    }

    /**
     * About how many schemas the document has. Some thirty rules walk a document one after another, and a set that
     * starts at its size does not grow a dozen times in each walk.
     */
    private static int expectedSchemas(OpenAPI openAPI) {
        final int components = openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null
                ? 0 : openAPI.getComponents().getSchemas().size();
        final int paths = openAPI.getPaths() == null ? 0 : openAPI.getPaths().size();
        return 32 + 8 * components + 16 * paths;
    }

    private void walkPathItem(@Nullable PathItem item, Logger logger) {
        if (item == null) {
            return;
        }
        if (item.getParameters() != null) {
            for (Parameter parameter : item.getParameters()) {
                walkParameter(parameter, logger);
            }
        }
        for (Map.Entry<PathItem.HttpMethod, Operation> entry : item.readOperationsMap().entrySet()) {
            final Operation operation = entry.getValue();
            if (operation.getParameters() != null) {
                for (Parameter parameter : operation.getParameters()) {
                    walkParameter(parameter, logger);
                }
            }
            if (operation.getRequestBody() != null) {
                visitRequestBody(operation.getRequestBody(), entry.getKey());
                walkContent(operation.getRequestBody().getContent(), logger);
            }
            if (operation.getResponses() != null) {
                for (Map.Entry<String, ApiResponse> coded : operation.getResponses().entrySet()) {
                    final ApiResponse response = coded.getValue();
                    if (response != null) {
                        visitResponse(response, coded.getKey());
                        visitHeaders(response.getHeaders());
                        walkContent(response.getContent(), logger);
                    }
                }
            }
        }
    }

    private void walkParameter(@Nullable Parameter parameter, Logger logger) {
        if (parameter != null) {
            visitParameter(parameter);
            walk(parameter.getSchema(), logger);
            walkContent(parameter.getContent(), logger);
        }
    }

    private void visitHeaders(@Nullable Map<String, Header> headers) {
        if (headers == null) {
            return;
        }
        for (Header header : headers.values()) {
            if (header != null) {
                visitHeader(header);
            }
        }
    }

    private void walkContent(@Nullable Content content, Logger logger) {
        if (content == null) {
            return;
        }
        for (MediaType mediaType : content.values()) {
            if (mediaType != null) {
                walk(mediaType.getSchema(), logger);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void walk(@Nullable Schema schema, Logger logger) {
        if (schema == null || !visited.add(schema)) {
            return;
        }
        if (schema.get$ref() != null) {
            visitReference(schema, logger);
        }
        if (schema.get$ref() != null) {
            return;
        }
        visit(schema, logger);
        final Map<String, Schema> properties = schema.getProperties();
        if (properties != null) {
            for (Schema child : new ArrayList<Schema>(properties.values())) {
                walk(child, logger);
            }
        }
        walk(schema.getItems(), logger);
        if (schema.getAdditionalProperties() instanceof Schema) {
            walk((Schema) schema.getAdditionalProperties(), logger);
        }
        // The value schema of a pattern types the extra properties (D185), so it is a schema of the
        // model like the one of additionalProperties.
        final Map<String, Schema> patterns = schema.getPatternProperties();
        if (patterns != null) {
            for (Schema child : new ArrayList<Schema>(patterns.values())) {
                walk(child, logger);
            }
        }
        walkList(schema.getAllOf(), logger);
        walkList(schema.getAnyOf(), logger);
        walkList(schema.getOneOf(), logger);
    }

    @SuppressWarnings("rawtypes")
    private void walkList(@Nullable List<Schema> list, Logger logger) {
        if (list != null) {
            for (Schema schema : new ArrayList<Schema>(list)) {
                walk(schema, logger);
            }
        }
    }
}

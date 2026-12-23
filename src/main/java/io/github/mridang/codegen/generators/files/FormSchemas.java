package io.github.mridang.codegen.generators.files;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.callbacks.Callback;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * Finds the components that only form bodies use, for which no model is generated.
 *
 * <p>It gives the answer of the upstream {@code ModelUtils.getSchemasUsedOnlyInFormParam} by the same walk. Upstream
 * keeps the components it has seen in a list and searches it for every reference, which takes longer than the rest
 * of the walk on a document with thousands of components; here they are in a set.
 */
@SuppressWarnings("rawtypes")
public final class FormSchemas {

    /** The media types of a form, in any letter case. */
    private static final Set<String> FORM_TYPES = formTypes();

    private final OpenAPI openAPI;

    private final Map<String, Schema> components;

    private final Set<String> visited = new HashSet<>();

    private final List<String> inForms = new ArrayList<>();

    private final Set<String> elsewhere = new HashSet<>();

    private FormSchemas(OpenAPI openAPI) {
        this.openAPI = openAPI;
        this.components = ModelUtils.getSchemas(openAPI);
    }

    private static Set<String> formTypes() {
        final Set<String> types = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        types.add("application/x-www-form-urlencoded");
        types.add("multipart/form-data");
        return types;
    }

    /**
     * The components that a form body refers to and nothing else does.
     *
     * @param openAPI the document
     * @return the names, once per reference, in the order of the walk
     */
    public static List<String> usedOnlyInForms(OpenAPI openAPI) {
        final FormSchemas walk = new FormSchemas(openAPI);
        if (openAPI.getPaths() != null) {
            openAPI.getPaths().values().forEach(walk::visitPath);
        }
        final List<String> only = new ArrayList<>(walk.inForms);
        only.removeIf(walk.elsewhere::contains);
        return only;
    }

    private void visitPath(PathItem path) {
        for (final Operation operation : path.readOperations()) {
            visitParameters(operation.getParameters());
            final RequestBody body = ModelUtils.getReferencedRequestBody(openAPI, operation.getRequestBody());
            if (body != null) {
                visitContent(body.getContent());
            }
            if (operation.getResponses() != null) {
                operation.getResponses().values().forEach(this::visitResponse);
            }
            if (operation.getCallbacks() != null) {
                for (final Callback declared : operation.getCallbacks().values()) {
                    final Callback callback = ModelUtils.getReferencedCallback(openAPI, declared);
                    if (callback != null) {
                        callback.values().forEach(this::visitPath);
                    }
                }
            }
        }
        visitParameters(path.getParameters());
    }

    private void visitResponse(ApiResponse declared) {
        final ApiResponse response = ModelUtils.getReferencedApiResponse(openAPI, declared);
        if (response == null) {
            return;
        }
        visitContent(response.getContent());
        if (response.getHeaders() != null) {
            for (final Map.Entry<String, Header> entry : response.getHeaders().entrySet()) {
                final Header header = ModelUtils.getReferencedHeader(openAPI, entry.getValue());
                visitSchema(header.getSchema(), entry.getKey());
                visitContent(header.getContent());
            }
        }
    }

    private void visitParameters(@Nullable List<Parameter> parameters) {
        if (parameters == null) {
            return;
        }
        for (final Parameter declared : parameters) {
            final Parameter parameter = ModelUtils.getReferencedParameter(openAPI, declared);
            if (parameter != null) {
                visitSchema(parameter.getSchema(), null);
                visitContent(parameter.getContent());
            }
        }
    }

    private void visitContent(@Nullable Content content) {
        if (content != null) {
            for (final Map.Entry<String, MediaType> entry : content.entrySet()) {
                visitSchema(entry.getValue().getSchema(), entry.getKey());
            }
        }
    }

    private void visitSchema(@Nullable Schema<?> schema, @Nullable String mediaType) {
        if (schema == null) {
            return;
        }
        if (schema.get$ref() != null) {
            final String name = ModelUtils.getSimpleRef(schema.get$ref());
            if (mediaType != null && FORM_TYPES.contains(mediaType)) {
                inForms.add(name);
            } else {
                elsewhere.add(name);
            }
            if (visited.add(name)) {
                visitSchema(components.get(name), mediaType);
            }
        }
        if (ModelUtils.isComposedSchema(schema)) {
            visitAll(schema.getOneOf(), mediaType);
            visitAll(schema.getAllOf(), mediaType);
            visitAll(schema.getAnyOf(), mediaType);
        } else if (ModelUtils.isArraySchema(schema)) {
            visitSchema(ModelUtils.getSchemaItems(schema), mediaType);
        } else if (ModelUtils.isMapSchema(schema) && schema.getAdditionalProperties() instanceof Schema<?> values) {
            visitSchema(values, mediaType);
        }
        visitSchema(schema.getNot(), mediaType);
        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(property -> visitSchema(property, null));
        }
    }

    private void visitAll(@Nullable List<Schema> members, @Nullable String mediaType) {
        if (members != null) {
            members.forEach(member -> visitSchema(member, mediaType));
        }
    }
}

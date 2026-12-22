package io.github.mridang.codegen;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.openapitools.codegen.OpenAPINormalizer;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * The stock normaliser with the OpenAPI 3.1 rewrites that were added after OpenAPI Generator 7.22.0
 * undone, so that an upstream upgrade does not rename, drop or retype a model of an SDK that is
 * already published. Each override names the upstream rewrite it undoes; deleting an override adopts
 * the upstream behaviour in all twelve languages at once.
 *
 * <p>The schemas are compared by identity on purpose: the question is whether upstream returned the
 * schema it was given or replaced it, and an equal copy is a replacement.
 */
@SuppressWarnings({"rawtypes", "ReferenceEquality"})
abstract class StableOpenAPINormalizer extends OpenAPINormalizer {

    StableOpenAPINormalizer(OpenAPI openAPI, Map<String, String> inputRules) {
        super(openAPI, inputRules);
    }

    /**
     * Keeps the value schema of a map as the document wrote it. Upstream replaces it with its
     * normalised copy, which turns a nullable union value into its one member and renames every model
     * below it. The copy is still made, because normalising it also normalises the schemas it shares.
     */
    @Override
    public Schema normalizeSchema(Schema schema, Set<Schema> visitedSchemas) {
        final Object written = schema == null ? null : schema.getAdditionalProperties();
        final Schema result = super.normalizeSchema(schema, visitedSchemas);
        if (result == schema && written instanceof Schema && result.getAdditionalProperties() != written) {
            result.setAdditionalProperties(written);
        }
        return result;
    }

    /** Applies the container rule only. Upstream also rewrites the map's own OpenAPI 3.1 types. */
    @Override
    protected Schema normalizeMapSchema(Schema schema) {
        return processSetMapToNullable(schema);
    }

    /**
     * Turns an untyped schema into an empty one. Upstream copies the description and the additional
     * properties of the untyped schema to the empty one, which changes its type and its comments.
     */
    @Override
    protected Schema processNormalize31Spec(Schema schema, Set<Schema> visitedSchemas) {
        final Schema result = super.processNormalize31Spec(schema, visitedSchemas);
        return schema instanceof JsonSchema && result != schema && result != null
                && result.getClass() == Schema.class ? new Schema() : result;
    }

    /**
     * Keeps the {@code oneOf} of an OpenAPI 3.1 schema that also names a scalar type. Upstream drops
     * it, which removes the model the schema declares.
     */
    @Override
    @SuppressWarnings("unchecked")
    protected Schema processSimplifyOneOf(Schema schema) {
        final List<Schema> members = schema.getOneOf();
        final Schema result = super.processSimplifyOneOf(schema);
        if (members != null && !members.isEmpty() && result == schema && schema.getOneOf() == null
                && schema.getSpecVersion() != SpecVersion.V30 && isScalar(schema)) {
            schema.setOneOf(new ArrayList<>(members));
        }
        return result;
    }

    private static boolean isScalar(Schema schema) {
        return ModelUtils.isIntegerSchema(schema)
                || ModelUtils.isNumberSchema(schema)
                || ModelUtils.isStringSchema(schema);
    }
}

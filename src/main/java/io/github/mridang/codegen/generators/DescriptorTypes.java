package io.github.mridang.codegen.generators;

import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * The schema type of a language that declares its types from a {@link ModelDescriptor}: a decimal
 * number is the descriptor's decimal scalar, a composed schema keeps its type, a primitive is
 * itself and any other type names a model.
 */
public final class DescriptorTypes {

    private DescriptorTypes() {
    }

    /**
     * The schema type of a language that declares types from its descriptor, from the type the
     * shared mapping gave: a number with the decimal format is the decimal scalar, a composed schema
     * keeps its type, a primitive is itself, and any other type names a model.
     *
     * @param schema the schema, or null
     * @param mapped the type the shared type mapping gave, or null when it gave none
     * @param primitives the language primitives
     * @param toModelName the language's model name function
     */
    @SuppressWarnings("rawtypes")
    public static String schemaType(@Nullable Schema schema, @Nullable String mapped, ModelDescriptor d,
            Set<String> primitives, UnaryOperator<String> toModelName) {
        if (mapped == null) {
            return "UNKNOWN_OPENAPI_TYPE";
        }
        if (schema == null) {
            return primitives.contains(mapped) ? mapped : toModelName.apply(mapped);
        }
        if ("decimal".equals(schema.getFormat()) && ModelUtils.isNumberSchema(schema)) {
            return d.scalarText(ScalarKind.DECIMAL);
        }
        if (isComposed(schema) || primitives.contains(mapped)) {
            return mapped;
        }
        return toModelName.apply(mapped);
    }

    @SuppressWarnings("rawtypes")
    private static boolean isComposed(Schema schema) {
        return (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty())
                || (schema.getOneOf() != null && !schema.getOneOf().isEmpty());
    }
}

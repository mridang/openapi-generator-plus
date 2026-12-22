package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Set;
import org.slf4j.Logger;

/**
 * OpenAPI integers are unbounded, so a schema of {@code type: integer} with no {@code format}
 * is a 64-bit integer in all twelve SDKs (decision D113). The stock mapping would give it the
 * same type as {@code int32}; writing {@code format: int64} on it first makes every language
 * use the path it already has for a 64-bit integer, including the range check on decode.
 *
 * <p>The rewrite hides the difference from a generator that types {@code int64} differently
 * (the Node SDK types {@code int64} as {@code bigint} and an unformatted integer as
 * {@code number}, decision in #270), so each schema it rewrites is marked with the generator-owned
 * extension {@link #X_UNFORMATTED_INTEGER} and {@link #isUnformattedInteger(Schema)} tells the two
 * apart. The mark is on the schema, so the rule keeps no state between runs and holds no lock.
 */
public class NormalizeIntegerWidthRule extends SchemaWalkingRule {

    private static final String INTEGER = "integer";

    /** The generator-owned extension that marks a schema this rule gave {@code format: int64}. */
    public static final String X_UNFORMATTED_INTEGER = "x-generator-unformatted-integer";

    /**
     * Whether the schema is an unformatted {@code type: integer} that this rule gave the
     * {@code int64} format, rather than one the author declared {@code int64}.
     *
     * @param schema the schema to test
     * @return true when the schema carries the mark this rule writes
     */
    public static boolean isUnformattedInteger(Schema<?> schema) {
        return schema != null
                && schema.getExtensions() != null
                && Boolean.TRUE.equals(schema.getExtensions().get(X_UNFORMATTED_INTEGER));
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        final Set<String> types = (Set<String>) (Set) schema.getTypes();
        final boolean integer =
                INTEGER.equals(schema.getType()) || (types != null && Set.of(INTEGER).equals(types));
        if (integer && schema.getFormat() == null) {
            schema.setFormat("int64");
            schema.addExtension(X_UNFORMATTED_INTEGER, true);
            logger.debug("Gave an unformatted integer schema the format int64.");
        }
    }
}

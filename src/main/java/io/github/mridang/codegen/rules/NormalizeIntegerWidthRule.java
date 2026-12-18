package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Collections;
import java.util.IdentityHashMap;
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
 * {@code number}, decision in #270), so each schema it rewrites is remembered by identity and
 * {@link #isUnformattedInteger(Schema)} tells the two apart.
 */
public class NormalizeIntegerWidthRule extends SchemaWalkingRule {

    private static final String INTEGER = "integer";

    /** The schemas this rule gave {@code format: int64}, by identity (a schema's equals is by content). */
    private static final Set<Schema<?>> REWRITTEN =
            Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

    /**
     * Whether the schema is an unformatted {@code type: integer} that this rule gave the
     * {@code int64} format, rather than one the author declared {@code int64}.
     *
     * @param schema the schema to test
     * @return true when the schema was written by this rule
     */
    public static boolean isUnformattedInteger(Schema<?> schema) {
        return schema != null && REWRITTEN.contains(schema);
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        final Set<String> types = (Set<String>) (Set) schema.getTypes();
        final boolean integer =
                INTEGER.equals(schema.getType()) || (types != null && Set.of(INTEGER).equals(types));
        if (integer && schema.getFormat() == null) {
            schema.setFormat("int64");
            REWRITTEN.add(schema);
            logger.debug("Gave an unformatted integer schema the format int64.");
        }
    }
}

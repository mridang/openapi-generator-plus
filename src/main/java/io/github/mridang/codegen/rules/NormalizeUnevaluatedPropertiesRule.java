package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Reads {@code unevaluatedProperties} (JSON Schema 2020-12) the way the SDKs hold extra properties
 * (#592, #600). The keyword describes the properties that no other keyword of the schema or of the
 * schemas it composes evaluated.
 *
 * <ul>
 *   <li>A schema as its value types the extra properties, like {@code additionalProperties}, which
 *       is the form it is given here. Beside {@code patternProperties} it is one more kind of
 *       extra property, so equal schemas type the extras and different ones leave them free-form.
 *   <li>When {@code additionalProperties} is present, on the schema or on one it composes, every
 *       extra property is evaluated already and the keyword has nothing left to say. The same
 *       holds for {@code patternProperties} beside the value {@code false}: the SDKs do not check
 *       key patterns (D185), so a model whose extras a pattern admits is open.
 *   <li>Beside {@code additionalProperties: false} there are no extra properties to type.
 *   <li>The value {@code false} on any other schema stays and closes the model.
 * </ul>
 */
public class NormalizeUnevaluatedPropertiesRule extends SchemaWalkingRule {

    private static final String PREFIX = "#/components/schemas/";

    /** A pattern every key matches, so the pattern rule weighs the schema against the others. */
    private static final String ANY_KEY = "";

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        final Schema<?> unevaluated = schema.getUnevaluatedProperties();
        if (unevaluated == null) {
            return;
        }
        final Evaluated evaluated = new Evaluated(document);
        evaluated.compose(schema);
        final boolean closes = Boolean.FALSE.equals(unevaluated.getBooleanSchemaValue());
        if (evaluated.everything || (closes && !evaluated.patterns.isEmpty())) {
            schema.setUnevaluatedProperties(null);
        } else if (evaluated.closed) {
            if (!closes) {
                schema.setUnevaluatedProperties(null);
            }
        } else if (!closes && unevaluated.getBooleanSchemaValue() == null) {
            schema.setUnevaluatedProperties(null);
            if (schema.getPatternProperties() != null && !schema.getPatternProperties().isEmpty()) {
                schema.getPatternProperties().put(ANY_KEY, unevaluated);
            } else if (evaluated.patterns.stream().allMatch(unevaluated::equals)) {
                schema.setAdditionalProperties(unevaluated);
            } else {
                schema.setAdditionalProperties(true);
            }
            keepAsModel(schema);
            logger.debug("Typed the extras of a schema by its unevaluatedProperties.");
        }
    }

    /**
     * The inline model resolver takes an inline {@code allOf} of one reference for the referenced
     * model, whatever stands beside it. A second member, which says nothing new, makes it write a
     * model of its own, so the type of the extra properties is not lost.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void keepAsModel(Schema<?> schema) {
        final List<Schema> members = (List<Schema>) (List) schema.getAllOf();
        if (members != null && members.size() == 1 && members.get(0).get$ref() != null) {
            final Schema<?> object = new JsonSchema();
            object.setTypes(new LinkedHashSet<>(List.of("object")));
            members.add(object);
        }
    }

    /** What a schema and the schemas it composes say about their extra properties. */
    private static final class Evaluated {

        @Nullable private final OpenAPI document;
        private final Set<Schema<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Collection<Schema<?>> patterns = new ArrayList<>();
        private boolean everything;
        private boolean closed;

        Evaluated(@Nullable OpenAPI document) {
            this.document = document;
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        void compose(@Nullable Schema<?> schema) {
            if (schema == null || !seen.add(schema)) {
                return;
            }
            closed |= isFalse(schema.getAdditionalProperties());
            everything |= schema.getAdditionalProperties() != null && !isFalse(schema.getAdditionalProperties());
            // The keyword of a composed schema evaluates the extra properties too, but for false.
            everything |= seen.size() > 1 && schema.getUnevaluatedProperties() != null
                    && !isFalse(schema.getUnevaluatedProperties());
            if (schema.getPatternProperties() != null) {
                for (Schema value : schema.getPatternProperties().values()) {
                    patterns.add(value);
                }
            }
            if (schema.get$ref() != null) {
                compose(component(schema.get$ref()));
            }
            for (List<?> members : new List<?>[] {schema.getAllOf(), schema.getAnyOf(), schema.getOneOf()}) {
                if (members != null) {
                    for (Schema member : (List<Schema>) members) {
                        compose(member);
                    }
                }
            }
            compose(schema.getIf());
            compose(schema.getThen());
            compose(schema.getElse());
        }

        /** Whether a keyword is {@code false}, which a 3.1 document parses as a boolean schema. */
        private static boolean isFalse(@Nullable Object value) {
            return Boolean.FALSE.equals(value) || (value instanceof Schema
                    && Boolean.FALSE.equals(((Schema<?>) value).getBooleanSchemaValue()));
        }

        @Nullable
        private Schema<?> component(String ref) {
            if (document == null || document.getComponents() == null
                    || document.getComponents().getSchemas() == null || !ref.startsWith(PREFIX)) {
                return null;
            }
            return document.getComponents().getSchemas()
                    .get(ref.substring(PREFIX.length()).replace("~1", "/").replace("~0", "~"));
        }
    }
}

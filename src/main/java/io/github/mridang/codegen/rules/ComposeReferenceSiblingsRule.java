package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Keeps the keywords that shape a value when they are written beside a schema {@code $ref} (#599).
 *
 * <p>In OpenAPI 3.1 and 3.2 a {@code $ref} is an ordinary keyword and its neighbours apply as well,
 * so {@code {$ref: Pet, properties: {...}}} means {@code {allOf: [{$ref: Pet}], properties: {...}}}.
 * The stock normaliser writes that form only when an annotation such as a {@code description} is
 * present and drops the neighbours otherwise. This rule writes it for the neighbours that shape
 * the value ({@code properties}, {@code required}, {@code additionalProperties},
 * {@code patternProperties}, {@code unevaluatedProperties}, {@code items}, {@code prefixItems},
 * {@code enum}, {@code const}, {@code oneOf}, {@code anyOf} and {@code allOf}).
 *
 * <p>A reference to a scalar or an array has nothing to compose with: an {@code enum} or
 * {@code const} beside one, or {@code items} beside a list, takes the type and format of the target
 * instead, so it stays an enum or a list. A member of an {@code allOf} becomes two members.
 *
 * <p>In an OpenAPI 3.0 document the neighbours of a {@code $ref} are ignored by the specification,
 * and the rule does nothing.
 */
public class ComposeReferenceSiblingsRule extends SchemaWalkingRule {

    private static final String PREFIX = "#/components/schemas/";

    private static final Set<String> VALUE_TYPES = Set.of("string", "integer", "number", "boolean", "array");

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        final List<Schema> members = (List<Schema>) (List) schema.getAllOf();
        if (members == null || !applies()) {
            return;
        }
        final List<Schema> split = new ArrayList<>();
        for (Schema<?> member : members) {
            if (member != null && member.get$ref() != null && shapesValue(member)
                    && valueTarget(member) == null) {
                split.add(new Schema<>().$ref(member.get$ref()));
                member.set$ref(null);
            }
            split.add(member);
        }
        schema.setAllOf((List) split);
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visitReference(Schema<?> schema, Logger logger) {
        if (!applies() || !shapesValue(schema)) {
            return;
        }
        final Schema<?> value = valueTarget(schema);
        if (value != null) {
            restrict((Schema) schema, value);
        } else {
            final List<Schema> members = new ArrayList<>();
            members.add(new Schema<>().$ref(schema.get$ref()));
            if (schema.getAllOf() != null) {
                members.addAll((List<Schema>) (List) schema.getAllOf());
            }
            schema.setAllOf((List) members);
        }
        logger.debug("Composed the keywords beside the reference {}.", schema.get$ref());
        schema.set$ref(null);
    }

    private boolean applies() {
        return document != null && isJsonSchemaDocument(document);
    }

    private static boolean shapesValue(Schema<?> s) {
        return holds(s.getProperties()) || holds(s.getPatternProperties()) || holds(s.getRequired())
                || s.getAdditionalProperties() != null || s.getUnevaluatedProperties() != null
                || s.getItems() != null || holds(s.getPrefixItems()) || holds(s.getEnum())
                || s.getConst() != null || holds(s.getOneOf()) || holds(s.getAnyOf()) || holds(s.getAllOf());
    }

    private static boolean holds(@Nullable List<?> list) {
        return list != null && !list.isEmpty();
    }

    private static boolean holds(@Nullable Map<?, ?> map) {
        return map != null && !map.isEmpty();
    }

    /**
     * The scalar or array a reference ends at when the keywords beside it only restrict that value,
     * or null when the two are composed.
     */
    @Nullable
    private Schema<?> valueTarget(Schema<?> reference) {
        if (holds(reference.getOneOf()) || holds(reference.getAnyOf()) || holds(reference.getAllOf())) {
            return null;
        }
        Schema<?> target = reference;
        final Set<String> seen = new HashSet<>();
        while (target != null && target.get$ref() != null) {
            if (document == null || !target.get$ref().startsWith(PREFIX) || !seen.add(target.get$ref())
                    || document.getComponents() == null || document.getComponents().getSchemas() == null) {
                return null;
            }
            target = document.getComponents().getSchemas()
                    .get(target.get$ref().substring(PREFIX.length()).replace("~1", "/").replace("~0", "~"));
        }
        return target != null && VALUE_TYPES.contains(String.valueOf(typeOf(target))) ? target : null;
    }

    /** The one type of a schema besides {@code null}, or null when it has none or several. */
    @Nullable
    private static String typeOf(Schema<?> schema) {
        if (schema.getTypes() == null) {
            return schema.getType();
        }
        String type = null;
        for (String each : schema.getTypes()) {
            if (!"null".equals(each)) {
                if (type != null) {
                    return null;
                }
                type = each;
            }
        }
        return type;
    }

    /** Gives a schema the type of the value it restricts, and what it does not say itself. */
    private static void restrict(Schema<Object> schema, Schema<?> value) {
        schema.setTypes(value.getTypes());
        schema.setType(value.getType());
        if (schema.getFormat() == null) {
            schema.setFormat(value.getFormat());
        }
        if (schema.getItems() == null) {
            schema.setItems(value.getItems());
        }
        if (schema.getUniqueItems() == null) {
            schema.setUniqueItems(value.getUniqueItems());
        }
        if (schema.getNullable() == null) {
            schema.setNullable(value.getNullable());
        }
        if (schema.getDescription() == null) {
            schema.setDescription(value.getDescription());
        }
        if (schema.getEnum() == null && schema.getConst() == null && value.getEnum() != null) {
            schema.setEnum(new ArrayList<>(value.getEnum()));
        }
    }
}

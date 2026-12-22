package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Makes OAS 3.1 {@code const} usable: a {@code const} with no {@code type} gets the type of its
 * value (so it reaches the existing single-value enum path), and a {@code oneOf} whose members
 * are all {@code const} values (the JSON Schema enum idiom) becomes one {@code enum}. A member of
 * the null type makes that enum nullable. The {@code description} of each member becomes the
 * member's documentation, and the {@code title} of each member names it when the values are not
 * strings, both through the keys every generator already reads ({@code x-enum-descriptions},
 * {@code x-enum-varnames}); a string enum keeps the names derived from its values (#676).
 */
public class NormalizeConstRule extends SchemaWalkingRule {

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        if (schema.getConst() != null && schema.getType() == null && schema.getTypes() == null) {
            final String inferred = typeOf(schema.getConst());
            if (inferred != null) {
                schema.setType(inferred);
            }
        }
        final List<Schema> oneOf = schema.getOneOf();
        if (oneOf == null || oneOf.isEmpty()) {
            return;
        }
        final List<Object> values = new ArrayList<>();
        final List<String> titles = new ArrayList<>();
        final List<String> descriptions = new ArrayList<>();
        final Set<String> types = new LinkedHashSet<>();
        boolean nullable = false;
        for (Schema<?> member : oneOf) {
            if (isNull(member)) {
                nullable = true;
                continue;
            }
            if (member.get$ref() != null || member.getConst() == null) {
                return;
            }
            final String type = member.getType() != null ? member.getType() : typeOf(member.getConst());
            if (type == null) {
                return;
            }
            types.add(type);
            values.add(member.getConst());
            titles.add(text(member.getTitle()));
            descriptions.add(text(member.getDescription()));
        }
        if (types.size() != 1) {
            return;
        }
        final String type = types.iterator().next();
        schema.setOneOf(null);
        schema.setType(type);
        schema.setEnum((List) values);
        if (nullable) {
            schema.setNullable(true);
        }
        // A member's title names it where the value cannot (an integer code), and its description
        // documents it, through the keys an author would write by hand; an author's own key wins.
        if (!"string".equals(type) && titles.stream().noneMatch(String::isEmpty) && lacks(schema, NAME_KEYS)) {
            schema.addExtension(NAME_KEYS.getFirst(), titles);
        }
        if (descriptions.stream().anyMatch(each -> !each.isEmpty()) && lacks(schema, DESCRIPTION_KEYS)) {
            schema.addExtension(DESCRIPTION_KEYS.getFirst(), descriptions);
        }
        logger.debug("Rewrote a oneOf of {} constants to an enum.", values.size());
    }

    /** The spellings of the member names key; the first is the one this rule writes. */
    private static final List<String> NAME_KEYS = List.of("x-enum-varnames", "x-enumNames", "x-enumnames");

    /** The spellings of the member descriptions key; the first is the one this rule writes. */
    private static final List<String> DESCRIPTION_KEYS =
            List.of("x-enum-descriptions", "x-enumDescriptions", "x-enumdescriptions");

    private static boolean lacks(Schema<?> schema, List<String> keys) {
        return schema.getExtensions() == null || keys.stream().noneMatch(schema.getExtensions()::containsKey);
    }

    private static String text(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Whether a member of a {@code oneOf} is the null type, written as {@code type: 'null'} or already rewritten to
     * the untyped nullable schema: it makes the enum nullable and adds no value.
     */
    private static boolean isNull(Schema<?> member) {
        if (member.get$ref() != null || member.getConst() != null || member.getEnum() != null) {
            return false;
        }
        final Set<String> types = member.getTypes();
        if ("null".equals(member.getType()) || (types != null && types.size() == 1 && types.contains("null"))) {
            return true;
        }
        return Boolean.TRUE.equals(member.getNullable()) && member.getType() == null
                && (types == null || types.isEmpty()) && member.getProperties() == null && member.getItems() == null
                && member.getAllOf() == null && member.getAnyOf() == null && member.getOneOf() == null
                && member.getAdditionalProperties() == null;
    }

    @Nullable
    static String typeOf(Object value) {
        if (value instanceof String) {
            return "string";
        }
        if (value instanceof Boolean) {
            return "boolean";
        }
        if (value instanceof Integer || value instanceof Long || value instanceof BigInteger) {
            return "integer";
        }
        if (value instanceof Number || value instanceof BigDecimal) {
            return "number";
        }
        return null;
    }
}

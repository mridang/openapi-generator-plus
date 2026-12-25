package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Makes an allOf base with a discriminator something every language can inherit from.
 *
 * <p>A discriminator without a mapping reads the name of the child schema from its property. When
 * the base declares that property as an enum, the property cannot hold those names (a child would
 * default it to a value outside its own enum, under an enum type that is not the base's), so the
 * discriminator is dropped and the children are plain compositions of the base.
 *
 * <p>A child may list an inherited optional property as required, with or without a discriminator
 * on the base. A subclass cannot narrow the type of an inherited member, so the property stays
 * optional in the child, as the base declares it.
 */
public class NormalizeDiscriminatedBasesRule implements CustomNormalizationRule {

    private static final String PREFIX = "#/components/schemas/";

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        for (Map.Entry<String, Schema> entry : schemas.entrySet()) {
            final Schema<?> base = entry.getValue();
            if (isAllOfBase(base) && lacksMapping(base)) {
                final Schema<?> property = properties(schemas, base, new HashSet<>())
                        .get(base.getDiscriminator().getPropertyName());
                if (isEnum(schemas, property, new HashSet<>()) && isComposed(schemas, entry.getKey())) {
                    logger.warn("Spec warning: the discriminator of '{}' has no mapping and its property"
                            + " is an enum, which cannot hold the schema names; the discriminator is ignored.",
                            entry.getKey());
                    base.setDiscriminator(null);
                }
            }
        }
        for (Schema<?> child : schemas.values()) {
            if (child == null || child.getAllOf() == null) {
                continue;
            }
            final Set<String> optional = inheritedOptional(schemas, child);
            if (optional.isEmpty()) {
                continue;
            }
            relax(child, optional);
            for (Schema<?> member : child.getAllOf()) {
                if (member.get$ref() == null) {
                    relax(member, optional);
                }
            }
        }
    }

    private static boolean isAllOfBase(@Nullable Schema<?> schema) {
        return schema != null && schema.getDiscriminator() != null
                && schema.getDiscriminator().getPropertyName() != null
                && schema.getOneOf() == null && schema.getAnyOf() == null;
    }

    private static boolean lacksMapping(Schema<?> base) {
        return base.getDiscriminator().getMapping() == null || base.getDiscriminator().getMapping().isEmpty();
    }

    @SuppressWarnings("rawtypes")
    private static boolean isComposed(Map<String, Schema> schemas, String base) {
        for (Schema<?> schema : schemas.values()) {
            if (schema != null && schema.getAllOf() != null) {
                for (Schema<?> member : schema.getAllOf()) {
                    if ((PREFIX + base).equals(member.get$ref())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Nullable
    @SuppressWarnings("rawtypes")
    private static Schema<?> target(Map<String, Schema> schemas, @Nullable String ref) {
        return ref != null && ref.startsWith(PREFIX) ? schemas.get(ref.substring(PREFIX.length())) : null;
    }

    @SuppressWarnings("rawtypes")
    private static boolean isEnum(Map<String, Schema> schemas, @Nullable Schema<?> schema, Set<String> seen) {
        if (schema == null) {
            return false;
        }
        if (schema.get$ref() != null) {
            return seen.add(schema.get$ref()) && isEnum(schemas, target(schemas, schema.get$ref()), seen);
        }
        if (schema.getEnum() != null && !schema.getEnum().isEmpty()) {
            return true;
        }
        if (schema.getAllOf() != null) {
            for (Schema<?> member : schema.getAllOf()) {
                if (isEnum(schemas, member, seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The properties of a schema, its own and those of its allOf members. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<String, Schema<?>> properties(
            Map<String, Schema> schemas, @Nullable Schema<?> schema, Set<String> seen) {
        final Map<String, Schema<?>> out = new LinkedHashMap<>();
        if (schema == null) {
            return out;
        }
        if (schema.get$ref() != null) {
            return seen.add(schema.get$ref()) ? properties(schemas, target(schemas, schema.get$ref()), seen) : out;
        }
        if (schema.getAllOf() != null) {
            for (Schema<?> member : schema.getAllOf()) {
                out.putAll(properties(schemas, member, seen));
            }
        }
        if (schema.getProperties() != null) {
            out.putAll((Map) schema.getProperties());
        }
        return out;
    }

    /** The names a schema requires, itself and through its allOf members. */
    @SuppressWarnings("rawtypes")
    private static Set<String> required(Map<String, Schema> schemas, @Nullable Schema<?> schema, Set<String> seen) {
        final Set<String> out = new HashSet<>();
        if (schema == null) {
            return out;
        }
        if (schema.get$ref() != null) {
            return seen.add(schema.get$ref()) ? required(schemas, target(schemas, schema.get$ref()), seen) : out;
        }
        if (schema.getAllOf() != null) {
            for (Schema<?> member : schema.getAllOf()) {
                out.addAll(required(schemas, member, seen));
            }
        }
        if (schema.getRequired() != null) {
            out.addAll(schema.getRequired());
        }
        return out;
    }

    /**
     * The properties a child inherits from a base that the base leaves optional. Every allOf member
     * that is a reference contributes, discriminated or not: a child that redeclares one of them as
     * required would otherwise narrow the type of the inherited member (#430).
     */
    @SuppressWarnings("rawtypes")
    private static Set<String> inheritedOptional(Map<String, Schema> schemas, Schema<?> child) {
        final Set<String> optional = new HashSet<>();
        for (Schema<?> member : child.getAllOf()) {
            final Schema<?> base = target(schemas, member.get$ref());
            if (base != null) {
                final Set<String> inherited = new HashSet<>(properties(schemas, base, new HashSet<>()).keySet());
                inherited.removeAll(required(schemas, base, new HashSet<>()));
                if (base.getDiscriminator() != null && base.getDiscriminator().getPropertyName() != null) {
                    inherited.remove(base.getDiscriminator().getPropertyName());
                }
                optional.addAll(inherited);
            }
        }
        return optional;
    }

    private static void relax(Schema<?> schema, Set<String> optional) {
        final List<String> required = schema.getRequired();
        // Edited in place: Schema#setRequired drops every name the schema does not declare itself.
        if (required != null && required.removeAll(optional) && required.isEmpty()) {
            schema.setRequired(null);
        }
    }
}

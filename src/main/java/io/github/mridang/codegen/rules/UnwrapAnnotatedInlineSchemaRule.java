package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.Schema;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Replaces an {@code allOf} of one inline schema and members that only annotate it with that inline
 * schema, which carries the annotations. It is how a document puts a description on an inline map,
 * list, object, enum or union, and it composes nothing: left as an {@code allOf}, the property is
 * typed as a model that is never written, and a wrapped union is read as if it had the properties
 * of its members.
 *
 * <p>A wrapper of a {@code $ref} is not touched; the reference keeps its own handling.
 */
public class UnwrapAnnotatedInlineSchemaRule extends SchemaWalkingRule {

    private static final int MAX_DEPTH = 32;

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        final Map<String, Schema> properties = schema.getProperties();
        if (properties != null) {
            for (Map.Entry<String, Schema> entry : properties.entrySet()) {
                if (entry.getValue() != null) {
                    entry.setValue(unwrapped(entry.getValue(), logger));
                }
            }
        }
        if (schema.getItems() != null) {
            schema.setItems(unwrapped(schema.getItems(), logger));
        }
        if (schema.getAdditionalProperties() instanceof Schema) {
            schema.setAdditionalProperties(unwrapped((Schema) schema.getAdditionalProperties(), logger));
        }
        unwrapMembers((List<Schema>) (List) schema.getAllOf(), logger);
        unwrapMembers((List<Schema>) (List) schema.getOneOf(), logger);
        unwrapMembers((List<Schema>) (List) schema.getAnyOf(), logger);
    }

    @Override
    protected Schema<?> root(Schema<?> schema, Logger logger) {
        return unwrapped(schema, logger);
    }

    @SuppressWarnings("rawtypes")
    private void unwrapMembers(@Nullable List<Schema> members, Logger logger) {
        if (members != null) {
            members.replaceAll(member -> member == null ? member : unwrapped(member, logger));
        }
    }

    /** The schema an annotated wrapper stands for, or the schema itself when it is not one. */
    @SuppressWarnings("rawtypes")
    private Schema unwrapped(Schema given, Logger logger) {
        Schema current = given;
        for (int depth = 0; depth < MAX_DEPTH; depth++) {
            final Schema<?> sole = soleInlineMember(current);
            if (sole == null) {
                break;
            }
            final Schema<?> inner = copy(sole, logger);
            if (inner == null) {
                break;
            }
            for (Object member : current.getAllOf()) {
                if (member != sole) {
                    annotate(inner, (Schema<?>) member);
                }
            }
            annotate(inner, current);
            logger.debug("Replaced an allOf of one inline schema and annotations with the inline schema.");
            current = inner;
        }
        return current;
    }

    /**
     * A copy of the member, so the annotations are not written onto a schema that the parser shares
     * with another location.
     */
    @Nullable
    private Schema<?> copy(Schema<?> member, Logger logger) {
        final ObjectMapper mapper = document != null && document.getSpecVersion() == SpecVersion.V31
                ? Json31.mapper() : Json.mapper();
        try {
            return mapper.readValue(mapper.writeValueAsString(member), Schema.class);
        } catch (IOException e) {
            logger.warn("An annotated inline schema could not be copied: {}", e.getClass().getName());
            return null;
        }
    }

    @Nullable
    @SuppressWarnings("rawtypes")
    private static Schema<?> soleInlineMember(Schema<?> wrapper) {
        if (wrapper.get$ref() != null || wrapper.getAllOf() == null
                || !declaresNoStructure(wrapper)) {
            return null;
        }
        Schema<?> sole = null;
        for (Schema member : wrapper.getAllOf()) {
            if (member.get$ref() != null) {
                return null;
            }
            if (member.getAllOf() == null && declaresNoStructure(member)) {
                continue;
            }
            if (sole != null) {
                return null;
            }
            sole = member;
        }
        if (sole == null || (wrapper.getType() != null && !wrapper.getType().equals(sole.getType()))) {
            return null;
        }
        return sole;
    }

    /** True when a schema, its {@code allOf} aside, holds nothing but annotations of a value. */
    private static boolean declaresNoStructure(Schema<?> s) {
        return isEmpty(s.getProperties()) && s.getItems() == null && isEmpty(s.getOneOf())
                && isEmpty(s.getAnyOf()) && s.getAdditionalProperties() == null && isEmpty(s.getEnum())
                && s.getNot() == null && s.getDiscriminator() == null && isEmpty(s.getRequired())
                && s.getFormat() == null && s.getPattern() == null && s.getConst() == null
                && s.getMinimum() == null && s.getMaximum() == null
                && s.getMinLength() == null && s.getMaxLength() == null
                && s.getMinItems() == null && s.getMaxItems() == null;
    }

    private static boolean isEmpty(@Nullable List<?> list) {
        return list == null || list.isEmpty();
    }

    private static boolean isEmpty(@Nullable Map<?, ?> map) {
        return map == null || map.isEmpty();
    }

    /** Copies the annotations {@code from} states onto {@code target}; a later annotation wins. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void annotate(Schema target, Schema<?> from) {
        if (from.getDescription() != null) {
            target.setDescription(from.getDescription());
        }
        if (from.getTitle() != null) {
            target.setTitle(from.getTitle());
        }
        if (from.getDeprecated() != null) {
            target.setDeprecated(from.getDeprecated());
        }
        if (from.getReadOnly() != null) {
            target.setReadOnly(from.getReadOnly());
        }
        if (from.getWriteOnly() != null) {
            target.setWriteOnly(from.getWriteOnly());
        }
        if (from.getNullable() != null) {
            target.setNullable(from.getNullable());
        }
        if (from.getDefault() != null) {
            target.setDefault(from.getDefault());
        }
        if (from.getExample() != null) {
            target.setExample(from.getExample());
        }
        if (from.getExternalDocs() != null) {
            target.setExternalDocs(from.getExternalDocs());
        }
        if (from.getExtensions() != null) {
            from.getExtensions().forEach((key, value) -> target.addExtension(String.valueOf(key), value));
        }
    }
}

package io.github.mridang.codegen.rules;

import io.github.mridang.codegen.DocumentCopier;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;

/**
 * Rewrites OAS 3.1 / JSON Schema 2020-12 {@code prefixItems} (positional tuples) into a
 * fixed-arity object model that every language generator already knows how to emit as a
 * named model (D188, #85).
 *
 * <p>A {@code prefixItems} schema declares one schema per index, e.g.:
 * <pre>
 *   type: array
 *   prefixItems:
 *     - type: number
 *     - type: number
 *     - type: string
 * </pre>
 *
 * <p>Translation, applied to every schema that has a non-empty {@code prefixItems}:
 * <ul>
 *   <li>{@code type} becomes {@code object}; {@code items} is removed;
 *       {@code additionalProperties} is {@code false}.</li>
 *   <li>Each index becomes a required property, in order. The property is named by the
 *       item schema's {@code title} when that is a plain identifier unique in the tuple,
 *       otherwise {@code item0}, {@code item1}, ... (the index).</li>
 *   <li>The schema is marked with the generator-owned extension {@link #X_TUPLE} so that
 *       the shared model code sets {@code isTuple} and the per-index {@code tupleIndex}
 *       for the templates. The marker is the only thing the templates read; they never
 *       read the spec extension directly.</li>
 *   <li>{@code prefixItems} is then cleared so the rest of the pipeline never sees it.</li>
 * </ul>
 *
 * <p>Exact arity: a tuple value is an array of exactly its declared elements. Elements after
 * the prefix (an {@code items} schema beside {@code prefixItems}) are not modelled, and a
 * longer or shorter array is rejected when a language decodes it. This is the same in all
 * twelve SDKs.
 *
 * <p>A parameter, a response header and a multipart body have no JSON array to hold a tuple in: a parameter
 * and a header write the items of a list by their style, and the parts of a multipart body have a position
 * and no name (#544). The tuple is a list there, of the type all its positions share, or of any value when
 * they differ.
 *
 * <p>The rule runs in {@code SpecPreChecks}, before the stock OpenAPI 3.1 rewrite, which builds a new array schema
 * without the {@code prefixItems} (#679), and once more in {@code preprocessOpenAPI} for a document that
 * another normaliser class read. A document the 3.2 loader read arrives with its tuples already rewritten.
 */
public class NormalizePrefixItemsRule extends SchemaWalkingRule {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** Generator-owned marker on a rewritten tuple schema; read by the shared model code. */
    public static final String X_TUPLE = "x-generator-tuple";

    private static final String OBJECT_TYPE = "object";

    private static final String ARRAY_TYPE = "array";

    private static final String MULTIPART = "multipart/";

    /**
     * Rewrites one schema's {@code prefixItems} into a required, ordered object model and
     * marks it with {@link #X_TUPLE}. Idempotent: {@code prefixItems} is cleared, so a second
     * run finds nothing to rewrite.
     */
    @Override
    @SuppressWarnings("rawtypes")
    protected void visit(Schema<?> schema, Logger logger) {
        if (!hasPrefixItems(schema)) {
            return;
        }
        final List<Schema> prefixItems = schema.getPrefixItems();
        final List<String> titles = new ArrayList<>();
        for (Schema item : prefixItems) {
            titles.add(item == null ? null : item.getTitle());
        }
        final List<String> names = slotNames(titles);
        final Map<String, Schema> properties = new LinkedHashMap<>();
        for (int i = 0; i < prefixItems.size(); i++) {
            final Schema item = prefixItems.get(i);
            properties.put(names.get(i), item == null ? new ObjectSchema() : item);
        }

        retype(schema, ARRAY_TYPE, OBJECT_TYPE);
        schema.setItems(null);
        schema.setPrefixItems(null);
        schema.setAdditionalProperties(false);
        schema.setProperties(properties);
        schema.setRequired(new ArrayList<>(names));
        schema.addExtension(X_TUPLE, true);
        logger.debug("Normalized prefixItems tuple ({} items) on schema '{}'.",
                prefixItems.size(), schema.getName());
    }

    @Override
    protected void visitParameter(Parameter parameter) {
        final Schema<?> tuple = tupleOf(parameter.getSchema());
        if (tuple != null) {
            parameter.setSchema(listOf(tuple));
        }
    }

    @Override
    protected void visitHeader(Header header) {
        final Schema<?> tuple = tupleOf(header.getSchema());
        if (tuple != null) {
            header.setSchema(listOf(tuple));
        }
    }

    @Override
    protected void visitRequestBody(RequestBody body, @Nullable PathItem.HttpMethod method) {
        if (body.getContent() == null) {
            return;
        }
        for (Map.Entry<String, MediaType> media : body.getContent().entrySet()) {
            final boolean multipart = media.getKey().trim().regionMatches(true, 0, MULTIPART, 0, MULTIPART.length());
            final Schema<?> tuple = multipart && media.getValue() != null
                    ? tupleOf(media.getValue().getSchema()) : null;
            if (tuple != null) {
                media.getValue().setSchema(listOf(tuple));
            }
        }
    }

    /**
     * Whether a schema is a tuple this rule or the 3.2 loader has rewritten.
     *
     * @param schema the schema, or null
     * @return true when it carries the marker {@link #X_TUPLE}
     */
    public static boolean isTuple(@Nullable Schema<?> schema) {
        return schema != null && schema.getExtensions() != null
                && Boolean.TRUE.equals(schema.getExtensions().get(X_TUPLE));
    }

    private static boolean hasPrefixItems(Schema<?> schema) {
        return schema.getPrefixItems() != null && !schema.getPrefixItems().isEmpty();
    }

    /** The tuple a schema is or refers to, rewritten or not, or null when it is not one. */
    @Nullable
    private Schema<?> tupleOf(@Nullable Schema<?> schema) {
        if (schema == null || document == null) {
            return null;
        }
        final Schema<?> target = ModelUtils.getReferencedSchemaChain(document, schema);
        return target != null && (hasPrefixItems(target) || (isTuple(target) && target.getProperties() != null))
                ? target : null;
    }

    /** The list a tuple is where its items are not written as one JSON array; the tuple itself is not changed. */
    private static Schema<?> listOf(Schema<?> tuple) {
        final Schema<?> list = DocumentCopier.copy(tuple);
        list.setItems(sharedType(hasPrefixItems(list)
                ? list.getPrefixItems() : new ArrayList<>(list.getProperties().values())));
        retype(list, OBJECT_TYPE, ARRAY_TYPE);
        list.setPrefixItems(null);
        list.setProperties(null);
        list.setRequired(null);
        list.setAdditionalProperties(null);
        if (list.getExtensions() != null) {
            list.getExtensions().remove(X_TUPLE);
        }
        return list;
    }

    /** The schema every position has, apart from its title, text and example, or any value when they differ. */
    @SuppressWarnings("rawtypes")
    private static Schema<?> sharedType(List<Schema> slots) {
        final Set<Schema> types = new HashSet<>();
        for (Schema slot : slots) {
            final Schema<?> type = slot == null ? new Schema<>() : slot;
            type.setTitle(null);
            type.setDescription(null);
            if (type.getExample() != null) {
                type.setExample(null);
                type.setExampleSetFlag(false);
            }
            types.add(type);
        }
        return types.size() == 1 ? types.iterator().next() : new Schema<>();
    }

    /** Replaces one type of a schema by another, and keeps the null type of an OpenAPI 3.1 type array. */
    private static void retype(Schema<?> schema, String from, String to) {
        final Set<String> types = schema.getTypes();
        if (types == null || types.size() <= 1) {
            schema.setType(to);
        }
        if (types != null) {
            final Set<String> replaced = new LinkedHashSet<>();
            for (String type : types) {
                replaced.add(from.equals(type) ? to : type);
            }
            schema.setTypes(replaced);
        }
    }

    /**
     * Names the slots of a tuple: the item's title when it is a plain identifier unique within the
     * tuple, otherwise {@code item<index>}. Shared by the document rewrite of
     * {@code OpenApi32ParserExtension} so that both paths name the slots the same way.
     *
     * @param titles the title of each item in order, or null for an item without one
     * @return one property name per item
     */
    public static List<String> slotNames(List<String> titles) {
        final List<String> names = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        for (int i = 0; i < titles.size(); i++) {
            final String title = titles.get(i);
            String name = title != null && IDENTIFIER.matcher(title).matches() ? title : "item" + i;
            if (!used.add(name)) {
                name = "item" + i;
                used.add(name);
            }
            names.add(name);
        }
        return names;
    }
}

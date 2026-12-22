package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Refuses a document in which one operation writes the same query name from two places (D344,
 * #719): a field of an object parameter in {@code form} style with {@code explode: true}, which
 * is written under the name of the field, and another query parameter of that name or a field of
 * a second such object.
 *
 * <p>No server can tell the two values apart, and the SDKs cannot agree on one request for them:
 * a query kept by name sends the later value only, and a query kept as a list sends both. The
 * document is refused before any file is written, so the same holds for all twelve SDKs. A map
 * ({@code additionalProperties}) has no declared field and is not checked.
 */
public final class ExplodedQueryFieldCollisionRule {

    private ExplodedQueryFieldCollisionRule() {}

    /**
     * Fails when an operation writes one query name from two places.
     *
     * @param openAPI the document, which is only read
     * @throws IllegalStateException when a name collides; the message lists every collision
     */
    public static void check(final OpenAPI openAPI) {
        final List<String> found = collisions(openAPI);
        if (!found.isEmpty()) {
            throw new IllegalStateException("The specification writes " + found.size()
                    + " query name(s) from two places, which no server can tell apart: "
                    + String.join("; ", found)
                    + ". Rename one of the two, or give the object parameter a style other than form with explode.");
        }
    }

    /**
     * Lists the collisions of every operation, in document order.
     *
     * @param openAPI the document, which is only read
     * @return one text per colliding name, empty when there is none
     */
    public static List<String> collisions(final OpenAPI openAPI) {
        final List<String> found = new ArrayList<>();
        if (openAPI.getPaths() == null) {
            return found;
        }
        for (final Map.Entry<String, PathItem> path : openAPI.getPaths().entrySet()) {
            final PathItem item = path.getValue();
            if (item == null) {
                continue;
            }
            for (final Map.Entry<PathItem.HttpMethod, Operation> operation : item.readOperationsMap().entrySet()) {
                final Map<String, List<String>> writers = new LinkedHashMap<>();
                final Set<String> own = new LinkedHashSet<>();
                for (final Parameter parameter : all(operation.getValue().getParameters())) {
                    final Parameter resolved = resolve(openAPI, parameter);
                    if (resolved != null && "query".equals(resolved.getIn()) && resolved.getName() != null) {
                        own.add(resolved.getName());
                        add(openAPI, resolved, writers);
                    }
                }
                for (final Parameter parameter : all(item.getParameters())) {
                    final Parameter resolved = resolve(openAPI, parameter);
                    if (resolved != null && "query".equals(resolved.getIn()) && resolved.getName() != null
                            && !own.contains(resolved.getName())) {
                        add(openAPI, resolved, writers);
                    }
                }
                for (final Map.Entry<String, List<String>> writer : writers.entrySet()) {
                    if (writer.getValue().size() > 1) {
                        found.add("'" + writer.getKey() + "' in " + operation.getKey().name() + " " + path.getKey()
                                + " (" + String.join(" and ", writer.getValue()) + ")");
                    }
                }
            }
        }
        return found;
    }

    private static List<Parameter> all(@Nullable final List<Parameter> parameters) {
        return parameters == null ? List.of() : parameters;
    }

    /** Records the query names one parameter writes: its fields when it is an exploded form object, else its own. */
    private static void add(final OpenAPI openAPI, final Parameter parameter, final Map<String, List<String>> writers) {
        final boolean form = parameter.getStyle() == null || parameter.getStyle() == Parameter.StyleEnum.FORM;
        final boolean explode = parameter.getExplode() == null || parameter.getExplode();
        final Set<String> fields = new LinkedHashSet<>();
        if (form && explode && parameter.getContent() == null) {
            fields(openAPI, parameter.getSchema(), fields, 0);
        }
        if (fields.isEmpty()) {
            writers.computeIfAbsent(parameter.getName(), name -> new ArrayList<>())
                    .add("the parameter '" + parameter.getName() + "'");
            return;
        }
        for (final String field : fields) {
            writers.computeIfAbsent(field, name -> new ArrayList<>())
                    .add("the field '" + field + "' of the parameter '" + parameter.getName() + "'");
        }
    }

    /** Collects the declared property names of an object schema, through references and {@code allOf}. */
    @SuppressWarnings("rawtypes")
    private static void fields(
            final OpenAPI openAPI, @Nullable final Schema schema, final Set<String> into, final int depth) {
        if (schema == null || depth > 32) {
            return;
        }
        final String ref = schema.get$ref();
        if (ref != null) {
            if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
                fields(openAPI, openAPI.getComponents().getSchemas().get(ref.substring(ref.lastIndexOf('/') + 1)),
                        into, depth + 1);
            }
            return;
        }
        final Map<?, ?> properties = schema.getProperties();
        if (properties != null) {
            for (final Object name : properties.keySet()) {
                into.add(String.valueOf(name));
            }
        }
        final List<?> parts = schema.getAllOf();
        if (parts != null) {
            for (final Object part : parts) {
                if (part instanceof Schema) {
                    fields(openAPI, (Schema) part, into, depth + 1);
                }
            }
        }
    }

    @Nullable private static Parameter resolve(final OpenAPI openAPI, final Parameter parameter) {
        Parameter resolved = parameter;
        for (int hops = 0; hops < 32 && resolved != null && resolved.get$ref() != null; hops++) {
            final String ref = resolved.get$ref();
            if (openAPI.getComponents() == null || openAPI.getComponents().getParameters() == null) {
                return null;
            }
            resolved = openAPI.getComponents().getParameters().get(ref.substring(ref.lastIndexOf('/') + 1));
        }
        return resolved;
    }
}

package io.github.mridang.codegen.generators.operation;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * The metadata of one operation as the document declares it (D1140): the one source of the constant
 * that the call information reads, of the documentation block and of the annotation, in all twelve
 * SDKs.
 *
 * <p>The security requirements are the operation's own, or the document's when it declares none,
 * one entry per alternative in document order; an empty alternative stays, because it makes
 * security optional. A vendor extension's value is compact JSON text, so that every language holds
 * it as a string, which an annotation can carry too.
 */
public final class OperationMetadata {

    /** The extensions the generator itself adds to an operation, which the document never wrote. */
    private static final List<String> ADDED = List.of("x-success-responses", "x-success-union", "x-success-bytes");

    private static final List<String> ADDED_PREFIXES = List.of("x-oas32-", "x-generator-");

    private final List<String> tags;
    private final String summary;
    private final boolean deprecated;
    private final List<List<Map.Entry<String, List<String>>>> security;
    private final Map<String, String> extensions;

    private OperationMetadata(List<String> tags, String summary, boolean deprecated,
            List<List<Map.Entry<String, List<String>>>> security, Map<String, String> extensions) {
        this.tags = tags;
        this.summary = summary;
        this.deprecated = deprecated;
        this.security = security;
        this.extensions = extensions;
    }

    /**
     * Reads the metadata of one operation.
     *
     * @param operation the operation of the document
     * @param spec the document, or null
     * @return the metadata
     */
    public static OperationMetadata of(Operation operation, @Nullable OpenAPI spec) {
        final List<String> tags = operation.getTags() == null ? List.of() : List.copyOf(operation.getTags());
        final List<SecurityRequirement> declared = operation.getSecurity() != null
                ? operation.getSecurity()
                : (spec == null ? null : spec.getSecurity());
        final List<List<Map.Entry<String, List<String>>>> security = new ArrayList<>();
        for (final SecurityRequirement requirement : declared == null ? List.<SecurityRequirement>of() : declared) {
            if (requirement == null) {
                continue;
            }
            final List<Map.Entry<String, List<String>>> schemes = new ArrayList<>();
            requirement.forEach((scheme, scopes) ->
                    schemes.add(Map.entry(scheme, scopes == null ? List.of() : List.copyOf(scopes))));
            security.add(schemes);
        }
        final Map<String, String> extensions = new LinkedHashMap<>();
        if (operation.getExtensions() != null) {
            operation.getExtensions().forEach((name, value) -> {
                if (!ADDED.contains(name) && ADDED_PREFIXES.stream().noneMatch(name::startsWith)) {
                    extensions.put(name, json(value));
                }
            });
        }
        final String summary = operation.getSummary() == null ? "" : operation.getSummary();
        return new OperationMetadata(tags, summary, Boolean.TRUE.equals(operation.getDeprecated()), security,
                extensions);
    }

    private static String json(@Nullable Object value) {
        try {
            return io.swagger.v3.core.util.Json.mapper().writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("A vendor extension value cannot be written as JSON", e);
        }
    }

    /**
     * The lines of the documentation block, unescaped and in the one order of all SDKs: tags,
     * deprecated, security, extensions. A part that the operation does not have gets no line.
     *
     * @param shown the extension names that the documentation already shows elsewhere (D170)
     * @return the lines
     */
    public List<String> docLines(List<String> shown) {
        final List<String> lines = new ArrayList<>();
        if (!tags.isEmpty()) {
            lines.add("Tags: " + String.join(", ", tags));
        }
        if (deprecated) {
            lines.add("Deprecated: yes");
        }
        if (!security.isEmpty()) {
            final List<String> alternatives = new ArrayList<>();
            for (final List<Map.Entry<String, List<String>>> alternative : security) {
                final List<String> schemes = new ArrayList<>();
                for (final Map.Entry<String, List<String>> scheme : alternative) {
                    schemes.add(scheme.getValue().isEmpty()
                            ? scheme.getKey()
                            : scheme.getKey() + " (" + String.join(", ", scheme.getValue()) + ")");
                }
                alternatives.add(schemes.isEmpty() ? "none" : String.join(" and ", schemes));
            }
            lines.add("Security: " + String.join(" or ", alternatives));
        }
        final List<String> rows = new ArrayList<>();
        extensions.forEach((name, value) -> {
            if (!shown.contains(name)) {
                rows.add(name + "=" + value);
            }
        });
        if (!rows.isEmpty()) {
            lines.add("Extensions: " + String.join(", ", rows));
        }
        return lines;
    }

    /**
     * The values a template prints. Every string is escaped for the inside of a string literal of the
     * language; every item of a list carries {@code lead}, the separator in front of it.
     *
     * @param operationId the operation id exactly as the document writes it
     * @param method the HTTP method
     * @param urlTemplate the path template
     * @param literal escapes text for the inside of a string literal of the language
     * @return the view: {@code operationId}, {@code method}, {@code urlTemplate}, {@code summary},
     *     {@code deprecated}, {@code tags}, {@code security} and {@code extensions}
     */
    public Map<String, Object> view(String operationId, String method, String urlTemplate,
            UnaryOperator<String> literal) {
        final Map<String, Object> view = new LinkedHashMap<>();
        view.put("operationId", literal.apply(operationId));
        view.put("method", literal.apply(method.toUpperCase(java.util.Locale.ROOT)));
        view.put("urlTemplate", literal.apply(urlTemplate));
        view.put("summary", literal.apply(summary));
        view.put("deprecated", deprecated);
        view.put("tags", values(tags, literal));
        final List<Map<String, Object>> alternatives = new ArrayList<>();
        for (final List<Map.Entry<String, List<String>>> alternative : security) {
            final List<Map<String, Object>> schemes = new ArrayList<>();
            for (final Map.Entry<String, List<String>> scheme : alternative) {
                final Map<String, Object> row = row(schemes.size());
                row.put("scheme", literal.apply(scheme.getKey()));
                row.put("scopes", values(scheme.getValue(), literal));
                schemes.add(row);
            }
            final Map<String, Object> row = row(alternatives.size());
            row.put("requirements", schemes);
            alternatives.add(row);
        }
        view.put("security", alternatives);
        final List<Map<String, Object>> rows = new ArrayList<>();
        extensions.forEach((name, value) -> {
            final Map<String, Object> row = row(rows.size());
            row.put("name", literal.apply(name));
            row.put("value", literal.apply(value));
            rows.add(row);
        });
        view.put("extensions", rows);
        return view;
    }

    private static List<Map<String, Object>> values(List<String> values, UnaryOperator<String> literal) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final String value : values) {
            final Map<String, Object> row = row(rows.size());
            row.put("value", literal.apply(value));
            rows.add(row);
        }
        return rows;
    }

    private static Map<String, Object> row(int index) {
        final Map<String, Object> row = new LinkedHashMap<>();
        row.put("lead", index == 0 ? "" : ", ");
        return row;
    }
}

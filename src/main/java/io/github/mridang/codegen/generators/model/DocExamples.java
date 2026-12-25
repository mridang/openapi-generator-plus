package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

/** The examples of a document as the generated docstrings and READMEs print them. */
public final class DocExamples {

    /** A line break with the white space around it. */
    private static final Pattern LINE_BREAK = Pattern.compile("\\s*\\R\\s*");

    private DocExamples() {
    }

    /**
     * Sanitizes a property's example value for languages that
     * cannot render Java-style example strings. Strips Java null
     * literals and byte-array toString artefacts; wraps bare
     * strings in single quotes with proper escaping.
     */
    public static void sanitize(CodegenProperty property) {
        if (property.example == null) {
            return;
        }
        if ("null".equals(property.example) || property.example.startsWith("[B@")) {
            property.example = null;
        } else if (property.isString
                && !property.example.startsWith("'")
                && !property.example.startsWith("\"")) {
            property.example = "'" + property.example.replace("'", "\\'") + "'";
        }
    }

    /**
     * Builds a Mustache-friendly list of {@code {summary, description, value}}
     * maps from an OAS named-examples source. Accepts either a
     * {@code Map<String, io.swagger.v3.oas.models.examples.Example>} (the
     * native form used by parameters and media types) or a raw
     * {@code Map<String, Object>} parsed from an {@code x-examples} extension.
     */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> named(Object raw) {
        if (!(raw instanceof Map)) {
            return new ArrayList<>();
        }
        final Map<String, Object> rawMap = (Map<String, Object>) raw;
        if (rawMap.isEmpty()) {
            return new ArrayList<>();
        }
        final List<Map<String, Object>> result = new ArrayList<>();
        for (final Map.Entry<String, Object> entry : rawMap.entrySet()) {
            final Object exObj = entry.getValue();
            String summary = entry.getKey();
            String description = null;
            Object value = null;
            if (exObj instanceof io.swagger.v3.oas.models.examples.Example ex) {
                if (ex.getSummary() != null) {
                    summary = ex.getSummary();
                }
                description = ex.getDescription();
                value = ex.getValue();
                // D169: an example kept in another document is shown by its URL.
                if (value == null && ex.getExternalValue() != null) {
                    value = ex.getExternalValue();
                }
            } else if (exObj instanceof Map) {
                final Map<String, Object> ex = (Map<String, Object>) exObj;
                if (ex.get("summary") != null) {
                    summary = String.valueOf(ex.get("summary"));
                }
                if (ex.get("description") != null) {
                    description = String.valueOf(ex.get("description"));
                }
                value = ex.get("value") != null ? ex.get("value") : ex.get("externalValue");
            } else {
                value = exObj;
            }
            final Map<String, Object> mustacheEntry = new HashMap<>();
            mustacheEntry.put("summary", summary == null ? "" : oneLine(summary));
            mustacheEntry.put("description", description == null ? "" : oneLine(description));
            mustacheEntry.put("value", render(value));
            result.add(mustacheEntry);
        }
        return result;
    }

    /**
     * What names an example where it is written on one line: its summary, and its description in brackets when it
     * has one that says more (D1066).
     *
     * @param example a row of {@link #named}
     * @return the text in front of the value
     */
    public static String label(Map<?, ?> example) {
        final String summary = Objects.toString(example.get("summary"), "");
        final String description = Objects.toString(example.get("description"), "");
        return description.isEmpty() || description.equals(summary) ? summary : summary + " (" + description + ")";
    }

    /**
     * The text with each line break, and the space around it, written as one space. The templates put
     * an example's summary, description and value into line comments, which a line break would end.
     */
    static String oneLine(String text) {
        String folded = LINE_BREAK.matcher(text).replaceAll(" ");
        return folded.equals(text) ? text : folded.strip();
    }

    /**
     * Renders an OAS example value as a single-line string. Primitives are
     * stringified directly; complex values are serialized as compact JSON so
     * they remain readable inside a docstring.
     */
    public static String render(@Nullable Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof CharSequence
                || value instanceof Number
                || value instanceof Boolean) {
            return oneLine(value.toString());
        }
        try {
            return io.swagger.v3.core.util.Json.mapper().writeValueAsString(value);
        } catch (Exception e) {
            return value.toString();
        }
    }

    /**
     * Captures any OAS plural {@code examples} declared on a property's
     * schema (OAS 3.1 schema-level {@code examples} list, or the
     * {@code x-examples} extension that callers may use on OAS 3.0 schemas)
     * and stores a Mustache-friendly list under
     * {@code property.vendorExtensions["pluralExamples"]}. Templates read
     * the list via {@code {{#vendorExtensions.pluralExamples}}}.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void captureForProperty(
            CodegenProperty property, Schema schema) {
        if (property == null || schema == null) {
            return;
        }
        List<Map<String, Object>> examples = Collections.emptyList();
        if (schema.getExtensions() != null
                && schema.getExtensions().containsKey("x-examples")) {
            examples = named(schema.getExtensions().get("x-examples"));
        }
        if (examples.isEmpty()
                && schema.getExamples() != null
                && !schema.getExamples().isEmpty()) {
            final List<Map<String, Object>> list = new ArrayList<>();
            int idx = 1;
            for (final Object ex : (List<Object>) schema.getExamples()) {
                final Map<String, Object> entry = new HashMap<>();
                entry.put("summary", "Example " + idx++);
                entry.put("description", "");
                entry.put("value", render(ex));
                list.add(entry);
            }
            examples = list;
        }
        if (!examples.isEmpty()) {
            if (property.vendorExtensions == null) {
                property.vendorExtensions = new HashMap<>();
            }
            property.vendorExtensions.put("pluralExamples", examples);
        }
    }

    /**
     * Converts the OAS named {@code examples} map carried on each
     * {@link CodegenParameter} into a Mustache-friendly list under
     * {@code parameter.vendorExtensions["pluralExamples"]}. Templates read
     * the list via {@code {{#vendorExtensions.pluralExamples}}}.
     */
    public static void captureForParameters(
            List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter param : params) {
            if (param == null || param.examples == null || param.examples.isEmpty()) {
                continue;
            }
            final List<Map<String, Object>> list = named(param.examples);
            if (list.isEmpty()) {
                continue;
            }
            if (param.vendorExtensions == null) {
                param.vendorExtensions = new HashMap<>();
            }
            param.vendorExtensions.put("pluralExamples", list);
        }
    }
}

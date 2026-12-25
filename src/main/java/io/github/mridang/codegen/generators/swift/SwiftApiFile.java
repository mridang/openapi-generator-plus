package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * What a Swift API file prints above its operations, decided for a logicless template: the
 * documentation of its tag and the types of its per-operation servers.
 */
public final class SwiftApiFile {

    private final Map<String, Object> operations;
    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> line;

    SwiftApiFile(Map<String, Object> operations, UnaryOperator<String> comment, UnaryOperator<String> line) {
        this.operations = operations;
        this.comment = comment;
        this.line = line;
    }

    private List<String> lineOf(String key) {
        final Object value = operations.get(key);
        return OptionalBlock.of(OptionalBlock.isSet(value) ? line.apply(String.valueOf(value)) : null);
    }

    /** The summary of the tag, when it has one. */
    public List<String> tagSummaries() {
        return lineOf("tagSummary");
    }

    /** The description of the tag, when it has one. */
    public List<String> tagDescriptions() {
        return lineOf("tagDescription");
    }

    /** The name of the parent tag, when there is one. */
    public List<String> tagParents() {
        return lineOf("tagParent");
    }

    /** The external documentation of the tag, when it has any. */
    public List<Map<String, Object>> tagExternalDocs() {
        final Object docs = operations.get("tagExternalDocs");
        if (!(docs instanceof Map)) {
            return List.of();
        }
        final Map<?, ?> values = (Map<?, ?>) docs;
        return List.of(Map.of(
                "url", Objects.toString(values.get("url"), ""),
                "prose", line.apply(Objects.toString(values.get("description"), ""))));
    }

    /** The per-operation server types of the file. */
    public List<Map<String, Object>> serverTypes() {
        final List<Map<String, Object>> types = new ArrayList<>();
        for (final Object entry : listOf(operations.get("serverTypeDefs"))) {
            final Map<?, ?> type = (Map<?, ?>) entry;
            final Object name = type.get("serverTypeName");
            final List<Map<String, Object>> variants = new ArrayList<>();
            for (final Object variant : listOf(type.get("variants"))) {
                variants.add(variant((Map<?, ?>) variant, name));
            }
            types.add(Map.of(
                    "serverTypeName", Objects.toString(name, ""),
                    "operationId", Objects.toString(type.get("operationId"), ""),
                    "variants", variants));
        }
        return types;
    }

    private Map<String, Object> variant(Map<?, ?> variant, @Nullable Object typeName) {
        final List<?> declared = listOf(variant.get("serverVariables"));
        final List<Map<String, Object>> variables = new ArrayList<>();
        for (int i = 0; i < declared.size(); i++) {
            final Map<?, ?> variable = (Map<?, ?>) declared.get(i);
            variables.add(Map.of(
                    "name", Objects.toString(variable.get("name"), ""),
                    "nameLiteral", Objects.toString(variable.get("nameLiteral"), ""),
                    "camelName", Objects.toString(variable.get("camelName"), ""),
                    "variableType", Objects.toString(variable.get("variableType"), ""),
                    "variableValueSuffix", Objects.toString(variable.get("variableValueSuffix"), ""),
                    "serverEnumTypeName", Objects.toString(variable.get("serverEnumTypeName"), ""),
                    "enumValues", listOf(variable.get("enumValues")),
                    "enums", OptionalBlock.when(OptionalBlock.isSet(variable.get("hasEnumValues"))),
                    "separator", i == declared.size() - 1 ? "" : ", "));
        }
        final Object description = variant.get("description");
        final boolean described = OptionalBlock.isSet(variant.get("hasDescription"));
        return Map.of(
                "serverTypeName", Objects.toString(typeName, ""),
                "serverVariantTypeName", Objects.toString(variant.get("serverVariantTypeName"), ""),
                "urlLiteral", Objects.toString(variant.get("urlLiteral"), ""),
                "serverVariables", variables,
                "docLine", described
                        ? comment.apply(String.valueOf(description))
                        : "Server variant for "
                                + Objects.toString(typeName, "") + ".",
                "templatedUrls", OptionalBlock.when(!variables.isEmpty()),
                "fixedUrls", OptionalBlock.of(variables.isEmpty()
                        ? "return \"" + Objects.toString(variant.get("urlLiteral"), "") + "\"" : null));
    }

    private static List<?> listOf(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }
}

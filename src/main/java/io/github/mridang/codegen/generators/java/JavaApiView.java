package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The lists the logicless Java templates of one API class loop over, put into the data of its file.
 */
final class JavaApiView {

    private JavaApiView() {}

    /**
     * Adds the lists to the data of one API file.
     *
     * @param file the data of the file, holding the operations
     * @param docText how prose is written into a comment
     */
    @SuppressWarnings("unchecked")
    static void attach(Map<String, Object> file, DocText docText) {
        final Map<String, Object> operations = (Map<String, Object>) file.get("operations");
        if (operations == null) {
            return;
        }
        file.put("javaApiClasses", List.of(operations));
        file.put("javaBodyReturns", OptionalBlock.when(Boolean.TRUE.equals(file.get("hasBodyReturn"))));
        operations.put("javaTagSummaries", prose(operations.get("tagSummary"), docText));
        operations.put("javaTagDescriptions", prose(operations.get("tagDescription"), docText));
        operations.put("javaTagParents", prose(operations.get("tagParent"), docText));
        final Object docs = operations.get("tagExternalDocs");
        operations.put("javaTagExternalDocs", docs instanceof Map
                ? List.of(Map.of(
                        "url", Objects.toString(((Map<?, ?>) docs).get("url"), ""),
                        "commentText", comment(Objects.toString(((Map<?, ?>) docs).get("description"), ""), docText)))
                : List.of());
        final Object definitions = operations.get("serverTypeDefs");
        if (definitions instanceof List) {
            for (final Object definition : (List<?>) definitions) {
                final Object variants = ((Map<String, Object>) definition).get("variants");
                if (variants instanceof List) {
                    ((List<Map<String, Object>>) variants).forEach(variant -> variant(variant, docText));
                }
            }
        }
    }

    private static String comment(String text, DocText docText) {
        return docText.comment(DocText.Unescape.DOUBLE_QUOTED.apply(text));
    }

    private static List<String> prose(@javax.annotation.Nullable Object value, DocText docText) {
        return value == null || "".equals(value) ? List.of() : List.of(comment(value.toString(), docText));
    }

    @SuppressWarnings("unchecked")
    static void variant(Map<String, Object> variant, DocText docText) {
        final boolean described = OptionalBlock.isSet(variant.get("hasDescription"));
        variant.put("variantDoc", described
                ? Objects.toString(variant.get("descriptionDoc"), "")
                : "The " + Objects.toString(variant.get("variantName"), "") + " server variant.");
        final Object variables = variant.get("serverVariables");
        if (!(variables instanceof List)) {
            return;
        }
        boolean first = true;
        for (final Map<String, Object> variable : (List<Map<String, Object>>) variables) {
            variable.put("javaLead", first ? "" : ", ");
            first = false;
            final List<Map<String, String>> constants = new ArrayList<>();
            final Object values = variable.get("enumValues");
            if (values instanceof List) {
                final List<?> rows = (List<?>) values;
                for (int i = 0; i < rows.size(); i++) {
                    final Map<?, ?> row = (Map<?, ?>) rows.get(i);
                    final String value = Objects.toString(row.get("value"), "");
                    constants.add(Map.of(
                            "name", Objects.toString(row.get("name"), ""),
                            "doc", docText.comment(value),
                            "literal", JavaModelDescriptor.DESCRIPTOR.stringBody(value),
                            "end", i == rows.size() - 1 ? ";" : ","));
                }
            }
            variable.put("javaEnums", OptionalBlock.isSet(variable.get("hasEnumValues"))
                    ? List.of(Map.of("constants", constants))
                    : List.of());
        }
    }
}

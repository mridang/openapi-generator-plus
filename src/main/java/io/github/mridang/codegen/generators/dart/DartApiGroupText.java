package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/** Prepares what the Dart api template prints once per API group: the tag texts and the server types. */
public final class DartApiGroupText {

    private DartApiGroupText() {}

    /**
     * Adds the printed texts to the group and to its server types.
     *
     * @param operations the group's operations map
     * @param objs the data of the api file, searched for a tag text the group does not have
     */
    public static void decorate(Map<String, Object> operations, Map<String, Object> objs) {
        operations.put("dartTagSummaries", DartOperationView.docBlock(value("tagSummary", operations, objs)));
        operations.put("dartTagDescriptions", DartOperationView.docBlock(value("tagDescription", operations, objs)));
        operations.put("dartTagParents", DartOperationView.docBlock(value("tagParent", operations, objs)));
        final Object docs = value("tagExternalDocs", operations, objs);
        operations.put("dartTagExternalDocs", docs instanceof Map
                ? List.of(Map.of(
                        "url", Objects.toString(((Map<?, ?>) docs).get("url"), ""),
                        "text", DartOperationView.doc(((Map<?, ?>) docs).get("description"))))
                : List.of());
        for (final Map<String, Object> type : rows(value("serverTypeDefs", operations, objs))) {
            for (final Map<String, Object> variant : rows(type.get("variants"))) {
                decorateVariant(variant);
            }
        }
    }

    static void decorateVariant(Map<String, Object> variant) {
        final boolean described = DartOperationView.present(variant.get("hasDescription"));
        variant.put("dartDescriptions", described
                ? List.of(BetterDartCodegen.toDartDocProse(Objects.toString(variant.get("description"), "")))
                : List.of());
        variant.put("dartDefaultDescriptions", OptionalBlock.when(!described));
        variant.put("dartUrl", BetterDartCodegen.escapeDartString(Objects.toString(variant.get("url"), "")));
        final List<Map<String, Object>> variables = rows(variant.get("serverVariables"));
        for (int i = 0; i < variables.size(); i++) {
            final Map<String, Object> variable = variables.get(i);
            variable.put("dartSeparator", i == variables.size() - 1 ? "" : ", ");
            variable.put("dartEnumBlocks", OptionalBlock.when(DartOperationView.present(variable.get("hasEnumValues"))));
        }
    }

    @Nullable
    private static Object value(String key, Map<String, Object> operations, Map<String, Object> objs) {
        return operations.containsKey(key) ? operations.get(key) : objs.get(key);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(@Nullable Object value) {
        return value instanceof List ? (List<Map<String, Object>>) value : List.of();
    }
}

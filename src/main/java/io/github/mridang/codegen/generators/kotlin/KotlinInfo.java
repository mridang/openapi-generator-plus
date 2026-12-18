package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import java.util.function.UnaryOperator;

/**
 * The header of every generated Kotlin file, as the logicless {@code api_info} template prints it. The
 * values are read when the template asks, because later passes complete the properties.
 */
public final class KotlinInfo {

    private final Map<String, Object> properties;
    private final UnaryOperator<String> comment;

    KotlinInfo(Map<String, Object> properties, UnaryOperator<String> comment) {
        this.properties = properties;
        this.comment = comment;
    }

    /**
     * The line that names the application.
     *
     * @return one item when the document has a title
     */
    public List<Boolean> appNames() {
        return OptionalBlock.when(KotlinApiViews.present(properties.get("appName")));
    }

    /**
     * The line that describes the application.
     *
     * @return one item when the document has a description
     */
    public List<Boolean> descriptions() {
        return OptionalBlock.when(KotlinApiViews.present(properties.get("appDescriptionProse")));
    }

    /**
     * The models the constraint validator checks, each with the checks of its properties.
     *
     * @return one row per model
     */
    public List<Map<String, Object>> constraintModels() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object model : list(properties.get("constraintModels"))) {
            final CodegenModel declared = (CodegenModel) model;
            final List<Map<String, Object>> props = new ArrayList<>();
            for (final Object found : list(declared.vendorExtensions.get("constraintProps"))) {
                final Map<?, ?> property = (Map<?, ?>) found;
                final List<Map<String, Object>> checks = new ArrayList<>();
                for (final Object check : list(property.get("checks"))) {
                    final Object message = ((Map<?, ?>) check).get("message");
                    final Map<String, Object> row = new LinkedHashMap<>();
                    row.put("check", check);
                    row.put("messageLiteral", BetterKotlinCodegen.escapeKotlinString(
                            message == null ? "" : String.valueOf(message)));
                    checks.add(row);
                }
                final Map<String, Object> row = new LinkedHashMap<>();
                row.put("property", property);
                row.put("checks", checks);
                row.put("nestedModels", OptionalBlock.when(KotlinApiViews.present(property.get("hasNestedModel"))));
                row.put("nestedItems", OptionalBlock.when(KotlinApiViews.present(property.get("hasNestedItemsModel"))));
                props.add(row);
            }
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("classname", declared.classname);
            row.put("properties", props);
            out.add(row);
        }
        return out;
    }

    /**
     * The constraint models in parts, each small enough for one class and one method of the JVM.
     *
     * @return one row per part, with its number and its model rows
     */
    public List<Map<String, Object>> constraintParts() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final List<Map<String, Object>> part :
                io.github.mridang.codegen.generators.ConstraintChecks.parts(constraintModels())) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("part", out.size());
            row.put("partModels", part);
            out.add(row);
        }
        return out;
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    /**
     * The version of the document, escaped for a comment.
     *
     * @return the version, empty when the document has none
     */
    public String version() {
        final Object version = properties.get("version");
        return KotlinApiViews.present(version) ? comment.apply(String.valueOf(version)) : "";
    }
}

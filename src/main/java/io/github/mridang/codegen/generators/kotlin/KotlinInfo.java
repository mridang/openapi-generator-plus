package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The header of every generated Kotlin file, as the logicless {@code api_info} template prints it. The
 * values are read when the template asks, because later passes complete the properties.
 */
public final class KotlinInfo {

    private final Map<String, Object> properties;
    private final UnaryOperator<String> comment;

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "the properties are read when the template asks, after later passes completed them")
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
     * The version of the document, escaped for a comment.
     *
     * @return the version, empty when the document has none
     */
    public String version() {
        final Object version = properties.get("version");
        return KotlinApiViews.present(version) ? comment.apply(String.valueOf(version)) : "";
    }
}

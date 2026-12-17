package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * The values of the Elixir templates that depend on the generator's properties, decided here so the
 * templates only print them. It reads the properties when a template asks, because the framework sets
 * some of them after the generator's options are processed.
 */
public final class ElixirTemplateView {

    private final Map<String, Object> properties;
    private final UnaryOperator<String> comment;

    ElixirTemplateView(Map<String, Object> properties, UnaryOperator<String> comment) {
        this.properties = properties;
        this.comment = comment;
    }

    static boolean isSet(@Nullable Object value) {
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    private List<String> commentOf(String key) {
        final Object value = properties.get(key);
        return OptionalBlock.of(isSet(value) ? comment.apply(String.valueOf(value)) : null);
    }

    /** The name of the API as comment text, none when the document has no title. */
    public List<String> appNameComments() {
        return commentOf("appName");
    }

    /** The version of the document as comment text, empty when it has none. */
    public String versionComment() {
        return String.join("", commentOf("version"));
    }

    /** One item when the document has a description to print in the file header. */
    public List<Boolean> appDescriptions() {
        return OptionalBlock.when(isSet(properties.get("appDescriptionProse")));
    }

    /** One item when the tests are generated. */
    public List<Boolean> tests() {
        return OptionalBlock.when(isSet(properties.get("generateTests")));
    }

    /** One item when the examples are generated. */
    public List<Boolean> examples() {
        return OptionalBlock.when(isSet(properties.get("generateExamples")));
    }
}

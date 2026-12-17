package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The comment at the head of every generated file, as the logicless {@code api_info} template prints
 * it. The values are read from the template data when the template asks.
 */
public final class PythonFileHeader {

    private final Map<String, Object> data;
    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> descriptionComment;

    PythonFileHeader(
            Map<String, Object> data, UnaryOperator<String> comment, UnaryOperator<String> descriptionComment) {
        this.data = data;
        this.comment = comment;
        this.descriptionComment = descriptionComment;
    }

    /** The name of the application, as no line or one comment line. */
    public List<String> appNames() {
        final String name = text("appName");
        return OptionalBlock.of(name.isEmpty() ? null : comment.apply(name));
    }

    /** The description of the application, as no line or one commented block. */
    public List<String> descriptions() {
        final String prose = text("appDescriptionProse");
        return OptionalBlock.of(prose.isEmpty() ? null : descriptionComment.apply(prose));
    }

    /** The version of the document, empty when it has none. */
    public String version() {
        final String version = text("version");
        return version.isEmpty() ? "" : comment.apply(version);
    }

    private String text(String key) {
        final Object value = data.get(key);
        return value == null ? "" : value.toString();
    }
}

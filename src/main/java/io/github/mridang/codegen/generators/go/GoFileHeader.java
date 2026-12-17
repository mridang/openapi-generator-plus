package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * The lines of the comment at the head of every Go file, read by {@code api_info} as
 * {@code goHeader}. Each part is a list of no items or one item, so the template loops instead of
 * asking whether the document has it. The values are read when the template asks, so what is set
 * after the generator was configured is what the template sees.
 */
public final class GoFileHeader {

    private final Map<String, Object> data;
    private final UnaryOperator<String> headerComment;
    private final UnaryOperator<String> docComment;

    GoFileHeader(Map<String, Object> data, UnaryOperator<String> headerComment, UnaryOperator<String> docComment) {
        this.data = data;
        this.headerComment = headerComment;
        this.docComment = docComment;
    }

    /** The name of the application as a comment, when the document names one. */
    public List<String> appNameComments() {
        return printed("appName", headerComment);
    }

    /** The description of the application as a comment, when the document has one. */
    public List<String> descriptionComments() {
        return printed("appDescriptionProse", headerComment);
    }

    /** The version of the document as a comment, when the document has one. */
    public List<String> versionComments() {
        return printed("version", docComment);
    }

    private List<String> printed(String key, UnaryOperator<String> spelled) {
        final String value = Objects.toString(data.get(key), "");
        return OptionalBlock.of(value.isEmpty() ? null : spelled.apply(value));
    }
}

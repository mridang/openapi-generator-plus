package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * The lines of the comment at the head of every PHP file, read by {@code api_info} as
 * {@code phpHeader}. Each part is a list of no items or one item, so the template loops instead of
 * asking whether the document has it. The values are read when the template asks, so what is set
 * after the generator was configured is what the template sees.
 */
public final class PhpFileHeader {

    private final Map<String, Object> data;
    private final UnaryOperator<String> comment;

    PhpFileHeader(Map<String, Object> data, UnaryOperator<String> comment) {
        this.data = data;
        this.comment = comment;
    }

    /** The name of the application as a comment, when the document names one. */
    public List<String> appNameComments() {
        return printed("appName", comment);
    }

    /** The description of the application as a comment, when the document has one. */
    public List<String> descriptionComments() {
        return printed("appDescriptionProse", text -> comment.apply(DocText.Unescape.DOUBLE_QUOTED.apply(text)));
    }

    /** The version of the document as a comment, when the document has one. */
    public List<String> versionComments() {
        return printed("version", comment);
    }

    private List<String> printed(String key, UnaryOperator<String> spelled) {
        final String value = Objects.toString(data.get(key), "");
        return OptionalBlock.of(value.isEmpty() ? null : spelled.apply(value));
    }
}

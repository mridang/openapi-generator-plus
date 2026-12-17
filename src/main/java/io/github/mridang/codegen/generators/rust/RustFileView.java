package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * What the logicless Rust templates read about the generated package as a whole, as {@code
 * rustFile}. The data is read when a template asks, so what is set after the view is made is seen.
 */
public final class RustFileView {

    private final Map<String, Object> data;
    private final UnaryOperator<String> headerComment;
    private final UnaryOperator<String> docComment;

    RustFileView(Map<String, Object> data, DocText docText, UnaryOperator<String> headerComment) {
        this.data = data;
        this.headerComment = headerComment;
        this.docComment = docText::comment;
    }

    @Nullable
    private String text(String key) {
        final Object value = data.get(key);
        final String text = value == null ? "" : String.valueOf(value);
        return text.isEmpty() ? null : text;
    }

    @Nullable
    private String comment(String key) {
        final String text = text(key);
        return text == null ? null : headerComment.apply(text);
    }

    /** The application name as the comment at the head of a file prints it, when there is one. */
    public List<String> appNameComments() {
        return OptionalBlock.of(comment("appName"));
    }

    /** The description as the comment at the head of a file prints it, when there is one. */
    public List<String> descriptionComments() {
        return OptionalBlock.of(comment("appDescriptionProse"));
    }

    /** The version of the document as the comment at the head of a file prints it, empty without one. */
    public String versionComment() {
        final String text = text("version");
        return text == null ? "" : docComment.apply(text);
    }
}

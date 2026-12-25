package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The version line of the comment that opens every generated C# file, read from the client's template
 * data when the template asks, after the metadata of the document was added to it.
 */
public final class CSharpFileHeader {

    private final Map<String, Object> properties;
    private final UnaryOperator<String> comment;

    CSharpFileHeader(Map<String, Object> properties, UnaryOperator<String> comment) {
        this.properties = properties;
        this.comment = comment;
    }

    /** The version of the document as comment text, when there is one. */
    public List<String> versionTexts() {
        final Object version = properties.get("version");
        return OptionalBlock.of(version == null ? null : comment.apply(String.valueOf(version)));
    }
}

package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The optional lines of the comment that opens every generated C# file, read from the client's
 * template data when the template asks, after the metadata of the document was added to it.
 */
public final class CSharpFileHeader {

    private final Map<String, Object> properties;
    private final UnaryOperator<String> comment;

    CSharpFileHeader(Map<String, Object> properties, UnaryOperator<String> comment) {
        this.properties = properties;
        this.comment = comment;
    }

    private boolean present(String key) {
        final Object value = properties.get(key);
        return value != null && !Boolean.FALSE.equals(value);
    }

    /** The flags of this view, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** The line that names the application, when the document names one. */
    public boolean appNameLines() {
        return present("appName");
    }

    /** The line that describes the application, when the document describes it. */
    public boolean descriptionLines() {
        return present("appDescriptionProse");
    }

    /** The version of the document as comment text, when there is one. */
    public List<String> versionTexts() {
        final Object version = properties.get("version");
        return OptionalBlock.of(version == null ? null : comment.apply(String.valueOf(version)));
    }
}

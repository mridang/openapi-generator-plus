package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * What the header comment of every generated Swift file prints, decided for a logicless template. The
 * properties are read when the template is rendered, because the document metadata is filled in late.
 */
public final class SwiftFileHeader {

    private final Map<String, Object> properties;
    private final UnaryOperator<String> comment;

    SwiftFileHeader(Map<String, Object> properties, UnaryOperator<String> comment) {
        this.properties = properties;
        this.comment = comment;
    }

    /** One item when the document has a title. */
    public boolean appNamesFlag() {
        return present("appName");
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** One item when the document has a description. */
    public List<Boolean> descriptions() {
        return OptionalBlock.when(present("appDescriptionProse"));
    }

    /** The document version as comment text, empty when the document has none. */
    public String version() {
        return present("version") ? comment.apply(String.valueOf(properties.get("version"))) : "";
    }

    private boolean present(String key) {
        final Object value = properties.get(key);
        return !Objects.toString(value, "").isEmpty() && !Boolean.FALSE.equals(value);
    }
}

package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.List;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/** One field of a response headers class, as the logicless template prints it. */
public final class PythonResponseHeaderView {

    private final DecidedResponseHeaders.Header header;
    private final UnaryOperator<String> comment;

    PythonResponseHeaderView(DecidedResponseHeaders.Header header, UnaryOperator<String> comment) {
        this.header = header;
        this.comment = comment;
    }

    /** The shared header, for its flags by name. */
    public DecidedResponseHeaders.Header decided() {
        return header;
    }

    public String varName() {
        return header.varName();
    }

    public String fieldType() {
        return header.fieldType();
    }

    /** The name of the header as the inside of a string literal. */
    public String wireLiteral() {
        return header.wireLiteral();
    }

    /** The name of the header as documentation. */
    public String headerNameDoc() {
        return header.headerNameDoc();
    }

    public String kind() {
        return header.kind();
    }

    @Nullable
    public String parser() {
        return header.parser();
    }

    /** The reader that parses the field: {@code _read_list} for a list header, {@code _read} for any other. */
    public String readerName() {
        return header.isArray() ? "_read_list" : "_read";
    }

    public List<String> pyDescriptions() {
        final String description = header.description();
        return OptionalBlock.of(header.hasDescription() ? comment.apply(description == null ? "" : description) : null);
    }

    public List<String> pyExamples() {
        return OptionalBlock.of(header.hasExample() ? header.example() : null);
    }

}

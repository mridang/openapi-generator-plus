package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** The blocks of the logicless response headers template, decided from the decided headers. */
public final class ElixirResponseHeaderBlocks {

    private final DecidedResponseHeaders headers;
    private final List<Row> rows = new ArrayList<>();

    ElixirResponseHeaderBlocks(DecidedResponseHeaders headers, UnaryOperator<String> comment) {
        this.headers = headers;
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            rows.add(new Row(header, comment));
        }
    }

    /** One row per declared header. */
    public List<Row> rows() {
        return java.util.Collections.unmodifiableList(rows);
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(headers);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(headers);
    }








    /** One declared header; exactly one of its reading lists has an item. */
    public static final class Row {
        private final DecidedResponseHeaders.Header header;
        private final UnaryOperator<String> comment;

        Row(DecidedResponseHeaders.Header header, UnaryOperator<String> comment) {
            this.header = header;
            this.comment = comment;
        }

        /** The shared header, for its flags by name. */
        public DecidedResponseHeaders.Header decided() {
            return header;
        }

        public List<Boolean> exExamples() {
            return OptionalBlock.when(header.hasExample());
        }

        public String fieldName() {
            return header.fieldName();
        }

        /** The name of the header as the inside of a string literal. */
        public String wireLiteral() {
            return header.wireLiteral();
        }

        /** The name of the header as documentation. */
        public String headerNameDoc() {
            return header.headerNameDoc();
        }

        public String lowerLiteral() {
            return header.lowerLiteral();
        }

        public String fieldType() {
            return header.fieldType();
        }

        public String parser() {
            return String.valueOf(header.parser());
        }

        public String kind() {
            return header.kind();
        }

        public String headerExampleDoc() {
            return header.headerExampleDoc();
        }

        public List<String> exDescriptions() {
            return OptionalBlock.of(header.hasDescription() ? comment.apply(header.description()) : null);
        }






    }
}

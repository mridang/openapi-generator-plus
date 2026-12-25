package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** The blocks of the logicless response headers template, decided from the decided headers. */
public final class ElixirResponseHeaderBlocks {

    private final DecidedResponseHeaders headers;
    private final String moduleName;
    private final List<Row> rows = new ArrayList<>();

    ElixirResponseHeaderBlocks(DecidedResponseHeaders headers, String moduleName, UnaryOperator<String> comment) {
        this.headers = headers;
        this.moduleName = moduleName;
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            rows.add(new Row(header, moduleName, comment));
        }
    }

    /** The private helper that reads a scalar header, none when the response has no scalar header. */
    public List<String> scalarHelperLines() {
        return OptionalBlock.of(headers.hasScalar()
                ? "defp header(headers, name), do: " + moduleName + ".ResponseHeaders.get(headers, name)" : null);
    }

    /** One row per declared header. */
    public List<Row> rows() {
        return java.util.Collections.unmodifiableList(rows);
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(headers);
    }









    /** One declared header; exactly one of its reading lists has an item. */
    public static final class Row {
        private final DecidedResponseHeaders.Header header;
        private final String moduleName;
        private final UnaryOperator<String> comment;

        Row(DecidedResponseHeaders.Header header, String moduleName, UnaryOperator<String> comment) {
            this.header = header;
            this.moduleName = moduleName;
            this.comment = comment;
        }

        /** The line that reads the header into its field, none when the header is read as a parsed list. */
        public List<String> readLines() {
            final String field = header.fieldName() + ": ";
            final String lower = header.lowerLiteral();
            if (header.isSetCookie()) {
                return List.of(field + moduleName + ".ResponseHeaders.get_all(headers, \"" + lower + "\"),");
            }
            if (header.isPlainText()) {
                return List.of(field + "header(headers, \"" + lower + "\"),");
            }
            if (header.isTextList()) {
                return List.of(field + "split_lines(headers, \"" + lower + "\"),");
            }
            if (header.isParsedScalar()) {
                return List.of(field + "with_value(header(headers, \"" + lower + "\"), &" + parser() + "(&1, \""
                        + header.wireLiteral() + "\", \"" + kind() + "\")),");
            }
            return List.of();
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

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

    /** One item when some header holds one value, which the {@code header} function reads. */
    public List<Boolean> scalarReaders() {
        return OptionalBlock.when(headers.hasScalar());
    }

    /** One item when some header is read as more than text. */
    public List<Boolean> valueReaders() {
        return OptionalBlock.when(headers.readsBeyondText());
    }

    /** One item when some header is a list. */
    public List<Boolean> lineSplitters() {
        return OptionalBlock.when(headers.hasSplitList());
    }

    /** One item when some header is an integer. */
    public List<Boolean> integerParsers() {
        return OptionalBlock.when(headers.usesInteger());
    }

    /** One item when some header is a number. */
    public List<Boolean> numberParsers() {
        return OptionalBlock.when(headers.usesDouble());
    }

    /** One item when some header is a boolean. */
    public List<Boolean> booleanParsers() {
        return OptionalBlock.when(headers.usesBoolean());
    }

    /** One item when some header is a date-time. */
    public List<Boolean> dateTimeParsers() {
        return OptionalBlock.when(headers.usesDateTime());
    }

    /** One item when some header is parsed. */
    public List<Boolean> invalidRaisers() {
        return OptionalBlock.when(headers.usesParser());
    }

    /** One declared header; exactly one of its reading lists has an item. */
    public static final class Row {
        private final DecidedResponseHeaders.Header header;
        private final UnaryOperator<String> comment;

        Row(DecidedResponseHeaders.Header header, UnaryOperator<String> comment) {
            this.header = header;
            this.comment = comment;
        }

        public String fieldName() {
            return header.fieldName();
        }

        public String wireName() {
            return header.wireName();
        }

        public String lowerName() {
            return header.lowerName();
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

        public List<Boolean> exExamples() {
            return OptionalBlock.when(header.hasExample());
        }

        public List<Boolean> exSetCookies() {
            return OptionalBlock.when(header.isSetCookie());
        }

        public List<Boolean> exPlainTexts() {
            return OptionalBlock.when(header.isPlainText());
        }

        public List<Boolean> exTextLists() {
            return OptionalBlock.when(header.isTextList());
        }

        public List<Boolean> exParsedScalars() {
            return OptionalBlock.when(header.isParsedScalar());
        }

        public List<Boolean> exParsedLists() {
            return OptionalBlock.when(header.isParsedList());
        }
    }
}

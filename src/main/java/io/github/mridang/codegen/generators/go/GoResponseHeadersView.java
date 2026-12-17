package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What the Go response-headers template prints, as values and prepared lists. The template reads it
 * as {@code goHeaders}.
 */
public final class GoResponseHeadersView {

    private final DecidedResponseHeaders decided;
    private final List<Header> headers;

    GoResponseHeadersView(DecidedResponseHeaders decided, DocText doc) {
        this.decided = decided;
        final List<Header> views = new ArrayList<>();
        decided.headers().forEach(header -> views.add(new Header(header, doc)));
        this.headers = Collections.unmodifiableList(views);
    }

    /** One item when a value is parsed, which needs the fmt package. */
    public List<Boolean> fmtImports() {
        return OptionalBlock.when(decided.usesParser());
    }

    /** One item when a number is parsed, which needs the strconv package. */
    public List<Boolean> strconvImports() {
        return OptionalBlock.when(decided.usesNumeric());
    }

    /** One item when a date-time is parsed, which needs the models package. */
    public List<Boolean> modelsImports() {
        return OptionalBlock.when(decided.usesDateTime());
    }

    /** The declared headers, in order. */
    public List<Header> all() {
        return headers;
    }

    /** The headers whose values are parsed, each of which gets a parse function. */
    public List<Header> parsed() {
        final List<Header> parsed = new ArrayList<>(headers);
        parsed.removeIf(header -> header.header.isTextValue());
        return parsed;
    }

    /** One declared header. */
    public static final class Header {

        private final DecidedResponseHeaders.Header header;
        private final DocText doc;

        Header(DecidedResponseHeaders.Header header, DocText doc) {
            this.header = header;
            this.doc = doc;
        }

        public String varName() {
            return header.varName();
        }

        public String wireName() {
            return header.wireName();
        }

        public String lowerName() {
            return header.lowerName();
        }

        public String fieldName() {
            return header.fieldName();
        }

        public String fieldType() {
            return header.fieldType();
        }

        public String itemType() {
            return header.itemType();
        }

        public String kind() {
            return header.kind();
        }

        public String parser() {
            return Objects.toString(header.parser(), "");
        }

        /** The description as one line of a comment, when the header has one. */
        public List<String> descriptions() {
            return OptionalBlock.of(header.hasDescription()
                    ? doc.line(DocText.Unescape.DOUBLE_QUOTED.apply(Objects.toString(header.description(), "")))
                    : null);
        }

        /** The example as documentation, when the header has one. */
        public List<String> examples() {
            return OptionalBlock.of(header.hasExample() ? header.headerExampleDoc() : null);
        }

        public List<Boolean> lists() {
            return OptionalBlock.when(header.isArray());
        }

        public List<Boolean> scalars() {
            return OptionalBlock.when(!header.isArray());
        }

        public List<Boolean> wholeLines() {
            return OptionalBlock.when(header.isSetCookie());
        }

        public List<Boolean> splitLines() {
            return OptionalBlock.when(!header.isSetCookie());
        }

        public List<Boolean> textItems() {
            return OptionalBlock.when(header.isArray() && header.isTextValue());
        }

        public List<Boolean> parsedItems() {
            return OptionalBlock.when(header.isArray() && !header.isTextValue());
        }

        public List<Boolean> textScalars() {
            return OptionalBlock.when(!header.isArray() && header.isTextValue());
        }

        public List<Boolean> parsedScalars() {
            return OptionalBlock.when(!header.isArray() && !header.isTextValue());
        }

        public List<Boolean> booleanParsers() {
            return OptionalBlock.when(header.isBoolean());
        }

        public List<Boolean> integerParsers() {
            return OptionalBlock.when(header.isInteger());
        }

        public List<Boolean> longParsers() {
            return OptionalBlock.when(header.isLong());
        }

        public List<Boolean> numberParsers() {
            return OptionalBlock.when(header.isNumber());
        }

        public List<Boolean> dateTimeParsers() {
            return OptionalBlock.when(header.isDateTime());
        }
    }
}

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

    /** The import line of the fmt package, when a header value is parsed. */
    public List<Boolean> fmtImportLines() {
        return OptionalBlock.when(decided.usesParser());
    }

    /** The import line of the strconv package, when a number is parsed. */
    public List<Boolean> strconvImportLines() {
        return OptionalBlock.when(decided.usesNumeric());
    }

    /** The import line of the models package, when a date-time is parsed. */
    public List<Boolean> modelsImportLines() {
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

        /**
         * The error a value that does not parse returns, naming the header and its kind. It is the one
         * text every parse function prints.
         */
        public String invalidValueError() {
            return "pkgerrors.NewSerializationException(fmt.Sprintf(\"Response header '%s' is not a valid %s: '%s'\", \""
                    + wireLiteral() + "\", \"" + kind() + "\", raw), nil)";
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

        /** The body of the header read as a list, which is split and parsed item by item. */
        public List<Boolean> arrayBody() {
            return OptionalBlock.when(header.isArray());
        }

        /** The body of the header read as one value, which is read once. */
        public List<Boolean> scalarBody() {
            return OptionalBlock.when(!header.isArray());
        }

        /** The line that adds each line of a Set-Cookie header as one item. */
        public List<Boolean> setCookieLines() {
            return OptionalBlock.when(header.isSetCookie());
        }

        /** The line that splits each line of a list header on commas. */
        public List<Boolean> splitLines() {
            return OptionalBlock.when(header.isArray() && !header.isSetCookie());
        }

        /** The line that adds a text item of a list header as it is. */
        public List<Boolean> textItemLines() {
            return OptionalBlock.when(header.isArray() && header.isTextValue());
        }

        /** The lines that parse each item of a list header. */
        public List<Boolean> parsedItemLines() {
            return OptionalBlock.when(header.isArray() && !header.isTextValue());
        }

        /** The lines that keep a text value of a single header as it is. */
        public List<Boolean> textScalarLines() {
            return OptionalBlock.when(!header.isArray() && header.isTextValue());
        }

        /** The lines that parse a single value of a header. */
        public List<Boolean> parsedScalarLines() {
            return OptionalBlock.when(!header.isArray() && !header.isTextValue());
        }

        /** The parse function of a boolean value, printed for a boolean header. */
        public List<Boolean> booleanParser() {
            return OptionalBlock.when(header.isBoolean());
        }

        /** The parse function of a 32-bit integer value, printed for an integer header. */
        public List<Boolean> integerParser() {
            return OptionalBlock.when(header.isInteger());
        }

        /** The parse function of a 64-bit integer value, printed for a long header. */
        public List<Boolean> longParser() {
            return OptionalBlock.when(header.isLong());
        }

        /** The parse function of a number value, printed for a number header. */
        public List<Boolean> numberParser() {
            return OptionalBlock.when(header.isNumber());
        }

        /** The parse function of a date-time value, printed for a date-time header. */
        public List<Boolean> dateTimeParser() {
            return OptionalBlock.when(header.isDateTime());
        }
    }
}

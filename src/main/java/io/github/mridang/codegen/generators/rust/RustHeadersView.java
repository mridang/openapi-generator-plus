package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.List;

/** What the logicless template of a response headers type loops over, as {@code rustHeaders}. */
public final class RustHeadersView {

    private final DecidedResponseHeaders decided;
    private final DocText docText;

    RustHeadersView(DecidedResponseHeaders decided, DocText docText) {
        this.decided = decided;
        this.docText = docText;
    }

    public List<Header> headers() {
        final List<Header> headers = new ArrayList<>();
        decided.headers().forEach(header -> headers.add(new Header(header, docText)));
        return headers;
    }

    /** The function that builds the error of a value that does not parse, when a header is parsed. */
    public List<Boolean> parseErrors() {
        return OptionalBlock.when(decided.declaresParsedKinds());
    }

    /** One declared header. */
    public static final class Header {
        private final DecidedResponseHeaders.Header header;
        private final DocText docText;

        Header(DecidedResponseHeaders.Header header, DocText docText) {
            this.header = header;
            this.docText = docText;
        }

        public String varName() {
            return header.varName();
        }

        public String wireName() {
            return header.wireName();
        }

        public String kind() {
            return header.kind();
        }

        public String itemType() {
            return header.itemType();
        }

        public String itemDataType() {
            return String.valueOf(header.itemDataType());
        }

        public String fieldType() {
            return header.fieldType();
        }

        public List<Boolean> described() {
            return OptionalBlock.when(header.hasDescription());
        }

        public List<Boolean> undescribed() {
            return OptionalBlock.when(!header.hasDescription());
        }

        public String descriptionDoc() {
            return docText.comment(String.valueOf(header.description()));
        }

        public List<String> examples() {
            return OptionalBlock.of(header.hasExample() ? header.headerExampleDoc() : null);
        }

        public List<Boolean> cookieLines() {
            return OptionalBlock.when(header.isSetCookie());
        }

        public List<Boolean> textLists() {
            return OptionalBlock.when(header.isTextList());
        }

        public List<Boolean> parsedLists() {
            return OptionalBlock.when(header.isParsedList());
        }

        public List<Boolean> plainTexts() {
            return OptionalBlock.when(header.isPlainText());
        }

        public List<Boolean> parsedScalars() {
            return OptionalBlock.when(header.isParsedScalar());
        }

        /** A value the type parses from text as it is: a whole number or a timestamp. */
        public List<Boolean> fromStr() {
            return OptionalBlock.when(header.isInteger() || header.isLong() || header.isDateTime());
        }

        /** A number with a fraction, which has to be finite. */
        public List<Boolean> finite() {
            return OptionalBlock.when(header.isNumber());
        }

        public List<Boolean> trueOrFalse() {
            return OptionalBlock.when(header.isBoolean());
        }

        public List<Boolean> listGetters() {
            return OptionalBlock.when(header.isArray());
        }

        public List<Boolean> textGetters() {
            return OptionalBlock.when(!header.isArray() && header.isString());
        }

        public List<Boolean> valueGetters() {
            return OptionalBlock.when(!header.isArray() && !header.isString());
        }
    }
}

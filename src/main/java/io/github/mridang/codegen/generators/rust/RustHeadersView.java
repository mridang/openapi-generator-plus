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

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(decided);
    }

    /** One declared header. */
    public static final class Header {
        private final DecidedResponseHeaders.Header header;
        private final DocText docText;

        Header(DecidedResponseHeaders.Header header, DocText docText) {
            this.header = header;
            this.docText = docText;
        }

        /** The shared header, for its flags by name. */
        public DecidedResponseHeaders.Header decided() {
            return header;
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


        public List<Boolean> undescribed() {
            return OptionalBlock.when(!header.hasDescription());
        }

        public String descriptionDoc() {
            return docText.comment(String.valueOf(header.description()));
        }

        public List<String> examples() {
            return OptionalBlock.of(header.hasExample() ? header.headerExampleDoc() : null);
        }






        /** A value the type parses from text as it is: a whole number or a timestamp. */
        public boolean fromStr() {
            return header.isInteger() || header.isLong() || header.isDateTime();
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
        public java.util.Map<String, List<Boolean>> unless() {
            return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
        }




        public boolean textGetters() {
            return !header.isArray() && header.isString();
        }

        public boolean valueGetters() {
            return !header.isArray() && !header.isString();
        }
    }
}

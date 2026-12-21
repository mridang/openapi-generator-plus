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

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this, decided);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this, decided);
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





        public boolean textItems() {
            return header.isArray() && header.isTextValue();
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
        public java.util.Map<String, List<Boolean>> unless() {
            return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
        }

        public boolean parsedItems() {
            return header.isArray() && !header.isTextValue();
        }

        public boolean textScalars() {
            return !header.isArray() && header.isTextValue();
        }

        public boolean parsedScalars() {
            return !header.isArray() && !header.isTextValue();
        }





    }
}

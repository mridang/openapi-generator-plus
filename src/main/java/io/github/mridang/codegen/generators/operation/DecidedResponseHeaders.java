package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.files.DecidedClient;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.Kind;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.Parser;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.SetCookie;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect.Value;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

/**
 * The headers the success responses of one operation declare (D168), as the {@code <Operation>ResponseHeaders}
 * type of every SDK reads them. The headers of the 2xx responses are merged in status order: the first
 * declaration of a name wins, names are compared without case and Content-Type is left out. A response
 * that is not a success and declares headers has a type of its own, {@code <Operation><Status>ResponseHeaders}
 * (D295).
 */
public final class DecidedResponseHeaders extends DecidedClient {
    private static final Pattern NON_STATUS_TOKEN = Pattern.compile("[^0-9A-Z]");

    private final String className;
    private final List<Header> headers;

    private DecidedResponseHeaders(Map<String, Object> root, String className, List<Header> headers) {
        super(root);
        this.className = className;
        this.headers = Collections.unmodifiableList(headers);
    }

    /**
     * Gives the headers the way the language writes a value in documentation.
     *
     * @param block how a value that may run over several lines is written
     * @return this view
     */
    public DecidedResponseHeaders withDocBlock(java.util.function.UnaryOperator<String> block) {
        headers().forEach(header -> header.docBlock = block);
        return this;
    }

    /**
     * Gives the headers the way the language escapes text for the inside of a string literal.
     *
     * @param literalBody how a text becomes the inside of a literal
     * @return this view
     */
    public DecidedResponseHeaders withLiteralSpelling(java.util.function.UnaryOperator<String> literalBody) {
        headers().forEach(header -> header.literalBody = literalBody);
        return this;
    }

    /**
     * Decides the response headers of an operation.
     *
     * @param op the operation, with the header types as the language prints them
     * @param typeStem the stem of the operation's type names
     * @param dialect how the language writes a header
     * @return the headers, which may be none
     */
    public static DecidedResponseHeaders of(CodegenOperation op, String typeStem, ResponseHeaderDialect dialect) {
        return of(Map.of(), op, typeStem, dialect);
    }

    /**
     * Decides the response headers of an operation of a client.
     *
     * @param root the template data of the client, which the view answers for as well
     * @param op the operation, with the header types as the language prints them
     * @param typeStem the stem of the operation's type names
     * @param dialect how the language writes a header
     * @return the headers, which may be none
     */
    public static DecidedResponseHeaders of(
            Map<String, Object> root, CodegenOperation op, String typeStem, ResponseHeaderDialect dialect) {
        return decide(root, op, typeStem + "ResponseHeaders", dialect, response -> response.is2xx);
    }

    /**
     * Decides the response headers types of the responses that are not a success, one for each response that
     * declares headers (D295). The type is named {@code <Operation><Status>ResponseHeaders}, where the status is the
     * code ({@code 404}), the class of a range ({@code Client} for {@code 4XX}) or {@code Default}.
     *
     * @param root the template data of the client, which the views answer for as well
     * @param op the operation, with the header types as the language prints them
     * @param typeStem the stem of the operation's type names
     * @param dialect how the language writes a header
     * @return the types in response order, none when no such response declares a header
     */
    public static List<DecidedResponseHeaders> ofErrors(
            Map<String, Object> root, CodegenOperation op, String typeStem, ResponseHeaderDialect dialect) {
        List<DecidedResponseHeaders> types = new ArrayList<>();
        if (op.responses == null) {
            return types;
        }
        for (CodegenResponse response : op.responses) {
            if (response == null || response.is2xx || response.headers == null || response.headers.isEmpty()) {
                continue;
            }
            DecidedResponseHeaders decided = decide(root, op,
                    typeStem + statusToken(response) + "ResponseHeaders", dialect, candidate -> candidate.equals(response));
            if (decided.present()) {
                types.add(decided);
            }
        }
        return types;
    }

    /** The part of a type name that stands for the status of a response. */
    static String statusToken(CodegenResponse response) {
        if (response.isDefault) {
            return "Default";
        }
        String code = response.code == null ? "" : response.code.toUpperCase(Locale.ROOT);
        if (code.length() == 3 && code.endsWith("XX") && Character.isDigit(code.charAt(0))) {
            return switch (code.charAt(0)) {
                case '1' -> "Informational";
                case '3' -> "Redirection";
                case '4' -> "Client";
                case '5' -> "Server";
                default -> "Range" + code.charAt(0);
            };
        }
        return NON_STATUS_TOKEN.matcher(code).replaceAll("");
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "HTTP header and identifier names are ASCII")
    private static DecidedResponseHeaders decide(Map<String, Object> root, CodegenOperation op, String className,
            ResponseHeaderDialect dialect, Predicate<CodegenResponse> selected) {
        List<Header> headers = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        @SuppressWarnings("unchecked")
        Map<String, Map<String, String>> extras = op.vendorExtensions != null
                        && op.vendorExtensions.get("declaredResponseHeaders") instanceof Map
                ? (Map<String, Map<String, String>>) op.vendorExtensions.get("declaredResponseHeaders")
                : Collections.emptyMap();
        if (op.responses != null) {
            for (CodegenResponse response : op.responses) {
                if (response == null || !selected.test(response) || response.headers == null) {
                    continue;
                }
                for (CodegenProperty header : response.headers) {
                    if (header == null || header.baseName == null) {
                        continue;
                    }
                    String lower = header.baseName.toLowerCase(Locale.ROOT);
                    if ("content-type".equals(lower) || !seen.add(lower)) {
                        continue;
                    }
                    Map<String, String> extra = extras.getOrDefault(lower, Collections.emptyMap());
                    String description = header.description == null ? "" : header.description;
                    if (description.isEmpty()) {
                        description = extra.getOrDefault("description", "");
                    }
                    headers.add(new Header(headers.size(), header, description,
                            extra.getOrDefault("example", ""), dialect));
                }
            }
        }
        return new DecidedResponseHeaders(root, className, headers);
    }

    static Kind kindOf(CodegenProperty value) {
        if (value.isBoolean) {
            return Kind.BOOLEAN;
        }
        if (value.isLong) {
            return Kind.LONG;
        }
        if (value.isInteger) {
            return Kind.INTEGER;
        }
        if (value.isNumber || value.isFloat || value.isDouble) {
            return Kind.NUMBER;
        }
        return value.isDateTime ? Kind.DATE_TIME : Kind.STRING;
    }

    /** The name of the response headers type. */
    public String className() {
        return className;
    }

    /** The declared headers, in order. */
    public List<Header> headers() {
        return headers;
    }

    /** Whether the operation declares any header, and so gets the type. */
    public boolean present() {
        return !headers.isEmpty();
    }

    private boolean any(Predicate<Header> test) {
        return headers.stream().anyMatch(test);
    }

    private boolean uses(Parser parser) {
        return any(h -> h.parserKind == parser);
    }

    /** Whether a field holds a list. */
    public boolean hasArray() {
        return any(Header::isArray);
    }

    /** Whether a field holds one value. */
    public boolean hasScalar() {
        return any(h -> !h.isArray());
    }

    /** Whether a field holds a list that is split on commas. */
    public boolean hasSplitList() {
        return any(h -> h.isArray() && !h.isSetCookie());
    }

    /** Whether a field holds the lines of Set-Cookie. */
    public boolean hasSetCookie() {
        return any(Header::isSetCookie);
    }

    /** Whether any value is read through the shared read helpers. */
    public boolean hasReaders() {
        return hasScalar() || hasSplitList();
    }

    /** Whether any value is something other than the text of the header. */
    public boolean parsesValues() {
        return any(h -> h.kindOf != Kind.STRING && !h.cookieOfStrings);
    }

    /** Whether any header is declared with a kind other than string. */
    public boolean declaresParsedKinds() {
        return any(h -> h.kindOf != Kind.STRING);
    }

    /** Whether a field needs more than its text, or is a split list. */
    public boolean readsBeyondText() {
        return parsesValues() || hasSplitList();
    }

    /** Whether any value has a parser. */
    public boolean usesParser() {
        return any(h -> h.parserKind != Parser.NONE);
    }

    public boolean usesInteger() {
        return uses(Parser.INTEGER);
    }

    public boolean usesLong() {
        return uses(Parser.LONG);
    }

    public boolean usesInt64() {
        return uses(Parser.INT64);
    }

    public boolean usesFloat() {
        return uses(Parser.FLOAT);
    }

    public boolean usesDouble() {
        return uses(Parser.DOUBLE);
    }

    public boolean usesDecimal() {
        return uses(Parser.DECIMAL);
    }

    public boolean usesBoolean() {
        return uses(Parser.BOOLEAN);
    }

    public boolean usesDateTime() {
        return uses(Parser.DATE_TIME);
    }

    /** Whether any value is parsed as a whole number. */
    public boolean usesIntegral() {
        return usesInteger() || usesLong();
    }

    /** Whether any value is parsed as a number with a fraction. */
    public boolean usesFractional() {
        return usesFloat() || usesDouble() || usesDecimal();
    }

    /** Whether any value is parsed as a number. */
    public boolean usesNumeric() {
        return usesIntegral() || usesFractional();
    }

    /** One declared header, as the language writes it. */
    public static final class Header {
        private final ResponseHeaderDialect dialect;
        private final int index;
        private final String wireName;
        private final String varName;
        private final Kind kindOf;
        @Nullable
        private final String itemDataType;
        private final boolean setCookie;
        private final boolean array;
        private final Parser parserKind;
        @Nullable
        private final String parser;
        private final String itemType;
        private final String fieldType;
        private final String docType;
        private final String fieldName;
        @Nullable
        private final String description;
        private final boolean hasDescription;
        private final String example;
        private java.util.function.UnaryOperator<String> docBlock = java.util.function.UnaryOperator.identity();
        private java.util.function.UnaryOperator<String> literalBody = java.util.function.UnaryOperator.identity();
        private final boolean cookieOfStrings;

        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "HTTP header and identifier names are ASCII")
        Header(int index, CodegenProperty header, String description, String example,
                ResponseHeaderDialect dialect) {
            CodegenProperty value = header.isArray && header.items != null ? header.items : header;
            this.dialect = dialect;
            this.index = index;
            this.wireName = header.baseName;
            this.varName = header.name;
            this.kindOf = DecidedResponseHeaders.kindOf(value);
            this.itemDataType = value.dataType;
            SetCookie policy = dialect.setCookie();
            this.setCookie = policy != SetCookie.NONE && "set-cookie".equals(wireName.toLowerCase(Locale.ROOT));
            boolean lines = setCookie && (policy == SetCookie.LINES || policy == SetCookie.LINES_OF_STRINGS);
            this.cookieOfStrings = setCookie && policy == SetCookie.LINES_OF_STRINGS;
            this.array = header.isArray || lines;
            Value read = dialect.value(cookieOfStrings ? Kind.STRING : kindOf, String.valueOf(itemDataType));
            this.parserKind = dialect.parser(read);
            this.parser = dialect.call(read);
            this.itemType = dialect.type(read);
            this.fieldType = dialect.field(itemType, array);
            this.docType = dialect.docType(itemType, array);
            this.fieldName = dialect.fieldName(wireName, varName);
            this.description = dialect.description(description);
            this.hasDescription = !description.isEmpty();
            this.example = example;
        }

        /** The expression that reads the value of a header with one value: its text, or the parsed value. */
        public String scalarRead() {
            return dialect.read(this, false);
        }

        /** The expression that reads one item of a list header: its text, or the parsed value. */
        public String itemRead() {
            return dialect.read(this, true);
        }

        /** The example of the header as the language writes it in documentation. */
        public String headerExampleDoc() {
            return docBlock.apply(example);
        }

        /** The position of the header among the declared ones. */
        public int index() {
            return index;
        }

        /** The name of the header as the document writes it. */
        public String wireName() {
            return wireName;
        }

        /** The name of the header as the inside of a string literal of the language. */
        public String wireLiteral() {
            return literalBody.apply(wireName);
        }

        /** The name of the header in lower case as the inside of a string literal of the language. */
        public String lowerLiteral() {
            return literalBody.apply(lowerName());
        }

        /** The name of the header as the language writes it in documentation. */
        public String headerNameDoc() {
            return docBlock.apply(wireName);
        }

        /** The name of the header in lower case. */
        public String lowerName() {
            return wireName.toLowerCase(Locale.ROOT);
        }

        /** The name the base class gave the header. */
        public String varName() {
            return varName;
        }

        /** The name of the field. */
        public String fieldName() {
            return fieldName;
        }

        /** The kind of one value, as the error message names it. */
        public String kind() {
            return kindOf.key();
        }

        /**
         * The flags of this header by name, printed when they are set.
         *
         * @return the blocks by flag name
         */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        /**
         * The flags of this header by name, printed when they are not set.
         *
         * @return the blocks by flag name
         */
        public java.util.Map<String, List<Boolean>> unless() {
            return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
        }

        public boolean isString() {
            return kindOf == Kind.STRING;
        }

        public boolean isInteger() {
            return kindOf == Kind.INTEGER;
        }

        public boolean isLong() {
            return kindOf == Kind.LONG;
        }

        public boolean isNumber() {
            return kindOf == Kind.NUMBER;
        }

        public boolean isBoolean() {
            return kindOf == Kind.BOOLEAN;
        }

        public boolean isDateTime() {
            return kindOf == Kind.DATE_TIME;
        }

        /** Whether the field holds a list. */
        public boolean isArray() {
            return array;
        }

        /** Whether the header is a Set-Cookie the language reads specially. */
        public boolean isSetCookie() {
            return setCookie;
        }

        /** Whether one value is the text of the header. */
        public boolean isTextValue() {
            return parserKind == Parser.NONE;
        }

        /** Whether one value has a parser. */
        public boolean hasParser() {
            return parserKind != Parser.NONE;
        }

        /** Whether one value is parsed as an exact decimal. */
        public boolean isDecimal() {
            return parserKind == Parser.DECIMAL;
        }

        /** What the template prints for the parser of one value. */
        @Nullable
        public String parser() {
            return parser;
        }

        /** The type of one value. */
        public String itemType() {
            return itemType;
        }

        /** The type the schema of one value has in the language. */
        @Nullable
        public String itemDataType() {
            return itemDataType;
        }

        /** The type of the field. */
        public String fieldType() {
            return fieldType;
        }

        /** The type of the field where it is documented or declared a second time. */
        public String docType() {
            return docType;
        }

        /** One value read as it is, outside a list. */
        public boolean isPlainText() {
            return !setCookie && isString() && !array;
        }

        /** A list of values read as they are. */
        public boolean isTextList() {
            return !setCookie && isString() && array;
        }

        /** One parsed value. */
        public boolean isParsedScalar() {
            return !setCookie && !isString() && !array;
        }

        /** A list of parsed values. */
        public boolean isParsedList() {
            return !setCookie && !isString() && array;
        }

        /** The description, ready for the doc comment of the language. */
        @Nullable
        public String description() {
            return description;
        }

        public boolean hasDescription() {
            return hasDescription;
        }

        public String example() {
            return example;
        }

        public boolean hasExample() {
            return !example.isEmpty();
        }
    }
}

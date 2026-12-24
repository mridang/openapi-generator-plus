package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * One declared response header as the Swift template prints it: its documentation, its field, and
 * which of the reading statements it takes. Every choice is a list of no items or one.
 */
public final class SwiftResponseHeader {

    private final DecidedResponseHeaders.Header header;
    private final boolean last;
    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> line;

    SwiftResponseHeader(
            DecidedResponseHeaders.Header header,
            boolean last,
            UnaryOperator<String> comment,
            UnaryOperator<String> line) {
        this.header = header;
        this.last = last;
        this.comment = comment;
        this.line = line;
    }

    /** The shared header, for its flags by name. */
    public DecidedResponseHeaders.Header decided() {
        return header;
    }

    static List<SwiftResponseHeader> of(
            List<DecidedResponseHeaders.Header> headers, UnaryOperator<String> comment, UnaryOperator<String> line) {
        final List<SwiftResponseHeader> rows = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            rows.add(new SwiftResponseHeader(headers.get(i), i == headers.size() - 1, comment, line));
        }
        return rows;
    }

    /** What the comment of the property says: the description of the header, or the sentence that stands for it. */
    public String docLine() {
        return header.hasDescription() ? comment.apply(String.valueOf(header.description()))
                : "The `" + header.headerNameDoc() + "` response header.";
    }

    /** The example as one line of comment text, when the header has one. */
    public List<String> examples() {
        return OptionalBlock.of(header.hasExample() ? line.apply(header.example()) : null);
    }

    /** The name of the header as the inside of a string literal. */
    public String wireLiteral() {
        return header.wireLiteral();
    }

    /** The name of the header as documentation. */
    public String headerNameDoc() {
        return header.headerNameDoc();
    }

    /** The name of the property that holds the header. */
    public String varName() {
        return header.varName();
    }

    /** The type of the property. */
    public String fieldType() {
        return header.fieldType();
    }

    /** The kind of value, as the parse error names it. */
    public String kind() {
        return header.kind();
    }

    /** What follows the header in an argument list on one line. */
    public String separator() {
        return last ? "" : ", ";
    }

    /** What follows the header in an argument list on several lines. */
    public String lineSeparator() {
        return last ? "" : ",";
    }


    /** The read of a Set-Cookie header, which keeps its values as they arrive, when the header is one. */
    public List<String> setCookieLines() {
        if (!header.isSetCookie()) {
            return List.of();
        }
        final String wire = header.wireLiteral();
        return List.of(header.varName() + ": headers.values(forName: \"" + wire
                + "\").isEmpty ? nil : headers.values(forName: \"" + wire + "\")" + lineSeparator());
    }

    /** The read of a header of text, or of a list of text that is split on its commas; none for any other. */
    public List<String> textLines() {
        if (header.isSetCookie() || !header.isString()) {
            return List.of();
        }
        final String argument = "(forName: \"" + header.wireLiteral() + "\")";
        final String values = "headers.values" + argument;
        return List.of(header.varName() + ": " + (header.isArray()
                ? values + ".isEmpty ? nil : " + values + ".flatMap(items)"
                : "headers.value" + argument) + lineSeparator());
    }

    /** One item when the header is a list of values that are parsed. */
    public List<Boolean> parsedListReads() {
        return OptionalBlock.when(!header.isSetCookie() && !header.isString() && header.isArray());
    }

    /** One item when the header is one value that is parsed. */
    public List<Boolean> parsedReads() {
        return OptionalBlock.when(!header.isSetCookie() && !header.isString() && !header.isArray());
    }


    /** The integer types the value is parsed as. */
    public List<String> integralValues() {
        final List<String> types = new ArrayList<>(OptionalBlock.of(header.isInteger() ? header.itemDataType() : null));
        types.addAll(OptionalBlock.of(header.isLong() ? header.itemDataType() : null));
        return types;
    }

    /** One item when the value is parsed as an exact decimal. */
    public boolean decimalValues() {
        return header.isNumber() && header.isDecimal();
    }

    /**
     * The closure body that parses the text of one value, in the order its steps apply: the boolean,
     * the integral type, the exact decimal, the floating point type and the date. Nothing for text.
     */
    public String parseBody() {
        String body = header.isBoolean() ? "Bool($0)" : "";
        final StringBuilder integral = new StringBuilder();
        for (final String type : integralValues()) {
            // A plain integer is 32 bits wide in every SDK, so a value outside the range is refused.
            integral.append(header.isInteger() && "Int".equals(type) ? "Int32($0).map { Int($0) }" : type + "($0)");
        }
        body += integral;
        if (decimalValues()) {
            body += "ExactDecimal(string: $0)";
        }
        final String floating = floatingValues();
        if (floating != null) {
            body += floating + "($0).flatMap { $0.isFinite ? $0 : nil }";
        }
        if (header.isDateTime()) {
            body += "ObjectSerializer.parseDate($0)";
        }
        return body;
    }

    /** The floating point type the value is parsed as, when it is one. */
    @javax.annotation.Nullable
    public String floatingValues() {
        return header.isNumber() && !header.isDecimal() ? header.itemDataType() : null;
    }
}

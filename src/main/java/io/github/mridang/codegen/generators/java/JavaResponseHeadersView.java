package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The lists the logicless Java template of a response headers class loops over, read as {@code
 * javaHeaders}.
 */
public final class JavaResponseHeadersView {

    private final DecidedResponseHeaders headers;
    private final DocText docText;

    JavaResponseHeadersView(DecidedResponseHeaders headers, DocText docText) {
        this.headers = headers;
        this.docText = docText;
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    /** One item when a header value is parsed. */
    public List<Boolean> parser() {
        return when(headers.usesParser());
    }

    /** One item when a header is a decimal. */
    public List<Boolean> decimal() {
        return when(headers.usesDecimal());
    }

    /** One item when a header is a date and time. */
    public List<Boolean> dateTime() {
        return when(headers.usesDateTime());
    }

    /** One item when a list header is split on commas. */
    public List<Boolean> splitList() {
        return when(headers.hasSplitList());
    }

    /** One item when a header is a list. */
    public List<Boolean> array() {
        return when(headers.hasArray());
    }

    /** One item when the class reads values through a function. */
    public List<Boolean> readers() {
        return when(headers.hasReaders());
    }

    /** One item when a header is a number. */
    public List<Boolean> numeric() {
        return when(headers.usesNumeric());
    }

    /** One item when a header may have a fraction. */
    public List<Boolean> fractional() {
        return when(headers.usesFractional());
    }

    /** One item when a header is a whole number. */
    public List<Boolean> integral() {
        return when(headers.usesIntegral());
    }

    /** One item when a header holds one value. */
    public List<Boolean> scalar() {
        return when(headers.hasScalar());
    }

    /** One item when the Set-Cookie header is declared. */
    public List<Boolean> setCookie() {
        return when(headers.hasSetCookie());
    }

    /** One item when a header is an int32. */
    public List<Boolean> integer() {
        return when(headers.usesInteger());
    }

    /** One item when a header is an int64. */
    public List<Boolean> longInteger() {
        return when(headers.usesLong());
    }

    /** One item when a header is a boolean. */
    public List<Boolean> bool() {
        return when(headers.usesBoolean());
    }

    /** One item when a header is a float. */
    public List<Boolean> singlePrecision() {
        return when(headers.usesFloat());
    }

    /** One item when a header is a double. */
    public List<Boolean> doublePrecision() {
        return when(headers.usesDouble());
    }

    /** The headers, each with the lists that choose how it is read, documented and returned. */
    public List<Map<String, Object>> fields() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            final Map<String, Object> item = new HashMap<>();
            final boolean cookie = header.isSetCookie();
            final boolean array = header.isArray();
            final boolean text = header.isString();
            item.put("wireName", header.wireName());
            item.put("varName", header.varName());
            item.put("fieldType", header.fieldType());
            item.put("parser", header.parser());
            item.put("cookieReads", when(cookie));
            item.put("textListReads", when(!cookie && array && text));
            item.put("parsedListReads", when(!cookie && array && !text));
            item.put("textReads", when(!cookie && !array && text));
            item.put("parsedReads", when(!cookie && !array && !text));
            item.put("listReturns", when(array));
            item.put("valueReturns", when(!array));
            final String description = header.description();
            item.put("headerDescriptions", header.hasDescription()
                    ? List.of(docText.comment(DocText.Unescape.DOUBLE_QUOTED.apply(description == null ? "" : description)))
                    : List.of());
            item.put("headerExamples", header.hasExample() ? List.of(header.example()) : List.of());
            out.add(item);
        }
        return out;
    }
}

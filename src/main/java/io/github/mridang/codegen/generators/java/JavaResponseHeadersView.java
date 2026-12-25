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
    public boolean parserFlag() {
        return headers.usesParser();
    }

    /** One item when a header is a decimal. */
    public boolean decimalFlag() {
        return headers.usesDecimal();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(headers, this);
    }



    /** One item when a header is a list. */
    public boolean arrayFlag() {
        return headers.hasArray();
    }

    /** One item when the class imports the serialization exception that a header parser throws. */
    public List<Boolean> parserImport() {
        return when(headers.usesParser());
    }

    /** One item when the class imports the decimal type of a decimal header. */
    public List<Boolean> decimalImport() {
        return when(headers.usesDecimal());
    }

    /** One item when the class imports the list type that a split list header is read into. */
    public List<Boolean> splitListImport() {
        return when(headers.hasSplitList());
    }

    /** One item when the class imports the list type that a list header is read into. */
    public List<Boolean> listImport() {
        return when(headers.hasArray());
    }

    /** One item when the class imports the function type of the header readers. */
    public List<Boolean> readersImport() {
        return when(headers.hasReaders());
    }

    /** One item when the class imports the pattern type that a numeric header is checked with. */
    public List<Boolean> numericImport() {
        return when(headers.usesNumeric());
    }

    /** One item when the parse method documents the serialization exception it throws. */
    public List<Boolean> parserThrowsDoc() {
        return when(headers.usesParser());
    }







    /** One item when a header is an int32. */
    public boolean integer() {
        return headers.usesInteger();
    }





    /** The headers, each with the lists that choose how it is read, documented and returned. */
    public List<Map<String, Object>> fields() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            final Map<String, Object> item = new HashMap<>();
            final boolean cookie = header.isSetCookie();
            final boolean array = header.isArray();
            final boolean text = header.isString();
            item.put("wireLiteral", header.wireLiteral());
            item.put("headerNameDoc", header.headerNameDoc());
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
            item.put("headerExamples", header.hasExample() ? List.of(header.headerExampleDoc()) : List.of());
            out.add(item);
        }
        return out;
    }
}

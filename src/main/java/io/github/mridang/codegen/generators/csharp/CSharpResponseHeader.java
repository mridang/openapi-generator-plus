package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.List;

/** One declared response header, as the C# template of its type prints it. */
public final class CSharpResponseHeader {

    private final DecidedResponseHeaders.Header header;

    CSharpResponseHeader(DecidedResponseHeaders.Header header) {
        this.header = header;
    }

    /** The shared header, for its flags by name. */
    public DecidedResponseHeaders.Header decided() {
        return header;
    }

    /** The name of the header as the inside of a string literal. */
    public String wireLiteral() {
        return header.wireLiteral();
    }

    /** The name of the header as documentation. */
    public String headerNameDoc() {
        return header.headerNameDoc();
    }

    public String fieldName() {
        return header.fieldName();
    }

    public String fieldType() {
        return header.fieldType();
    }

    public int index() {
        return header.index();
    }

    /** The expression that reads the one value of the header. */
    public String valueRead() {
        return header.read("header" + header.index());
    }

    /** The expression that parses an item of a list, when an item is more than its text. */
    public List<String> itemReads() {
        return OptionalBlock.of(header.isString() ? null : header.read("item"));
    }

    /** The declared description, when there is one. */
    public List<CSharpXmlText> descriptions() {
        return CSharpXmlText.ifPresent(header.hasDescription() ? header.description() : null);
    }


    /** The summary a header without a description gets, as one line of documentation, or none. */
    public List<String> undescribedLines() {
        return OptionalBlock.of(header.hasDescription() ? null
                : "/// <summary>The " + headerNameDoc() + " response header, or null when the response does not carry it.</summary>");
    }

    /** The read of a Set-Cookie header as its lines, or none for another header. */
    public List<String> setCookieLines() {
        return OptionalBlock.of(!header.isSetCookie() ? null
                : fieldName() + " = headers.GetValues(\"" + wireLiteral() + "\") is { Count: > 0 } header" + index()
                        + " ? [.. header" + index() + "] : null,");
    }

    /** The declared example, when there is one. */
    public List<CSharpXmlText> examples() {
        return CSharpXmlText.ifPresent(header.hasExample() ? header.example() : null);
    }


    /** The read of a list split on commas. */
    public boolean listReads() {
        return !header.isSetCookie() && header.isArray();
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** The read of one value. */
    public boolean valueReads() {
        return !header.isSetCookie() && !header.isArray();
    }







}

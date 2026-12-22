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

    public String itemType() {
        return header.itemType();
    }

    public int index() {
        return header.index();
    }

    /** The variable that holds the text of one value: an item of a list, or the header itself. */
    public String value() {
        return header.isArray() ? "item" : "header" + header.index();
    }

    /** The declared description, when there is one. */
    public List<CSharpXmlText> descriptions() {
        return CSharpXmlText.ifPresent(header.hasDescription() ? header.description() : null);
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

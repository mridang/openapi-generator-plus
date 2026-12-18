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

    public String wireName() {
        return header.wireName();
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

    /** The default summary of a header without a description. */
    public List<Boolean> undescribed() {
        return OptionalBlock.when(!header.hasDescription());
    }

    /** The declared example, when there is one. */
    public List<CSharpXmlText> examples() {
        return CSharpXmlText.ifPresent(header.hasExample() ? header.example() : null);
    }

    /** The read of the lines of Set-Cookie. */
    public List<Boolean> setCookieReads() {
        return OptionalBlock.when(header.isSetCookie());
    }

    /** The read of a list split on commas. */
    public List<Boolean> listReads() {
        return OptionalBlock.when(!header.isSetCookie() && header.isArray());
    }

    /** The read of one value. */
    public List<Boolean> valueReads() {
        return OptionalBlock.when(!header.isSetCookie() && !header.isArray());
    }

    /** The value taken as it is. */
    public List<Boolean> textValues() {
        return OptionalBlock.when(header.isString());
    }

    /** The value parsed as its declared kind. */
    public List<Boolean> parsedValues() {
        return OptionalBlock.when(!header.isString());
    }

    public List<Boolean> integerParses() {
        return OptionalBlock.when(header.isInteger());
    }

    public List<Boolean> longParses() {
        return OptionalBlock.when(header.isLong());
    }

    public List<Boolean> numberParses() {
        return OptionalBlock.when(header.isNumber());
    }

    public List<Boolean> booleanParses() {
        return OptionalBlock.when(header.isBoolean());
    }

    public List<Boolean> dateTimeParses() {
        return OptionalBlock.when(header.isDateTime());
    }
}

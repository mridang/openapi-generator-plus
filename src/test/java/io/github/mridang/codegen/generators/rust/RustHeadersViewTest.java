package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class RustHeadersViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static CodegenProperty property(String name, String type) {
        final CodegenProperty property = new CodegenProperty();
        property.baseName = name;
        property.name = name;
        property.dataType = type;
        return property;
    }

    private static RustHeadersView view(CodegenProperty header) {
        final CodegenResponse response = new CodegenResponse();
        response.is2xx = true;
        response.headers.add(header);
        final CodegenOperation op = new CodegenOperation();
        op.responses.add(response);
        return new RustHeadersView(
                DecidedResponseHeaders.of(
                        op,
                        "Get",
                        ResponseHeaderDialect.of(
                                ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS,
                                (kind, declared) -> ResponseHeaderDialect.Value.text(declared))),
                new DocText(RustModelDescriptor.DESCRIPTOR));
    }

    private static RustHeadersView.Header header(CodegenProperty header) {
        return view(header).headers().get(0);
    }

    @Test
    void aTextHeaderIsReadAsItIs() {
        final RustHeadersView.Header header = header(property("trace", "String"));
        assertEquals(YES, header.decided().when().getOrDefault("isPlainText", java.util.List.of()));
        assertEquals(NO, header.decided().when().getOrDefault("isParsedScalar", java.util.List.of()));
        assertEquals(YES, header.when().getOrDefault("textGetters", java.util.List.of()));
        assertEquals(NO, header.when().getOrDefault("valueGetters", java.util.List.of()));
        assertEquals(NO, view(property("trace", "String")).when().getOrDefault("declaresParsedKinds", List.of()));
    }

    @Test
    void aWholeNumberIsParsedFromText() {
        final CodegenProperty property = property("count", "i32");
        property.isInteger = true;
        final RustHeadersView.Header header = header(property);
        assertEquals(YES, header.decided().when().getOrDefault("isParsedScalar", java.util.List.of()));
        assertEquals(YES, header.when().getOrDefault("fromStr", java.util.List.of()));
        assertEquals(NO, header.decided().when().getOrDefault("isNumber", java.util.List.of()));
        assertEquals(YES, header.when().getOrDefault("valueGetters", java.util.List.of()));
        assertEquals(YES, view(property).when().getOrDefault("declaresParsedKinds", List.of()));
    }

    @Test
    void aFractionalNumberHasToBeFinite() {
        final CodegenProperty property = property("rate", "f64");
        property.isNumber = true;
        assertEquals(YES, header(property).decided().when().getOrDefault("isNumber", java.util.List.of()));
        assertEquals(NO, header(property).when().getOrDefault("fromStr", java.util.List.of()));
    }

    @Test
    void aBooleanIsReadFromItsTwoWords() {
        final CodegenProperty property = property("on", "bool");
        property.isBoolean = true;
        assertEquals(YES, header(property).decided().when().getOrDefault("isBoolean", java.util.List.of()));
    }

    @Test
    void aListOfTextIsSplit() {
        final CodegenProperty property = property("tags", "Vec<String>");
        property.isArray = true;
        property.items = property("tag", "String");
        assertEquals(YES, header(property).decided().when().getOrDefault("isTextList", java.util.List.of()));
        assertEquals(NO, header(property).decided().when().getOrDefault("isParsedList", java.util.List.of()));
        assertEquals(YES, header(property).decided().when().getOrDefault("isArray", java.util.List.of()));
    }

    @Test
    void aListOfNumbersIsParsedItemByItem() {
        final CodegenProperty property = property("ids", "Vec<i64>");
        property.isArray = true;
        property.items = property("id", "i64");
        property.items.isLong = true;
        assertEquals(YES, header(property).decided().when().getOrDefault("isParsedList", java.util.List.of()));
        assertEquals(YES, header(property).when().getOrDefault("fromStr", java.util.List.of()));
    }

    @Test
    void setCookieIsReadLineByLine() {
        final RustHeadersView.Header header = header(property("Set-Cookie", "String"));
        assertEquals(YES, header.decided().when().getOrDefault("isSetCookie", java.util.List.of()));
        assertEquals(NO, header.decided().when().getOrDefault("isPlainText", java.util.List.of()));
    }

    @Test
    void aHeaderWithoutADescriptionIsDocumentedByItsName() {
        assertEquals(NO, header(property("trace", "String")).decided().when().getOrDefault("hasDescription", java.util.List.of()));
        assertEquals(YES, header(property("trace", "String")).undescribed());
        assertEquals(List.of(), header(property("trace", "String")).examples());
    }

    @Test
    void aDescribedHeaderIsDocumentedWithItsDescription() {
        final CodegenProperty property = property("trace", "String");
        property.description = "The trace.";
        assertEquals(YES, header(property).decided().when().getOrDefault("hasDescription", java.util.List.of()));
        assertEquals("The trace.", header(property).descriptionDoc());
    }

    @Test
    void aDescribedHeaderPrintsItsDescriptionLine() {
        final CodegenProperty property = property("trace", "String");
        property.description = "The trace.";
        assertEquals(List.of("/// The trace."), header(property).descriptionLines());
    }

    @Test
    void anUndescribedHeaderPrintsNoDescriptionLine() {
        assertEquals(List.of(), header(property("trace", "String")).descriptionLines());
    }

    @Test
    void aSetCookieHeaderIsReadLineByLine() {
        final RustHeadersView.Header header = header(property("Set-Cookie", "String"));
        assertEquals(List.of(header.varName() + ": Some(headers.get_all(\"" + header.wireLiteral()
                + "\")).filter(|lines| !lines.is_empty()),"), header.setCookieLines());
    }

    @Test
    void aHeaderThatIsNotSetCookieHasNoLineByLineReader() {
        assertEquals(List.of(), header(property("trace", "String")).setCookieLines());
    }

    @Test
    void aWholeNumberHeaderIsParsedFromItsText() {
        final CodegenProperty property = property("count", "i32");
        property.isInteger = true;
        final RustHeadersView.Header header = header(property);
        assertEquals(List.of("item.parse::<" + header.itemDataType() + ">().map_err(|_| invalid(\""
                + header.wireLiteral() + "\", \"" + header.kind() + "\", item))"), header.parseFromTextLines());
    }

    @Test
    void aTextHeaderIsNotParsedFromItsText() {
        assertEquals(List.of(), header(property("trace", "String")).parseFromTextLines());
    }

    @Test
    void aTextHeaderIsReadAsItsPlainValue() {
        final RustHeadersView.Header header = header(property("trace", "String"));
        assertEquals(List.of(header.varName() + ": headers.get(\"" + header.wireLiteral() + "\"),"),
                header.plainTextLines());
    }

    @Test
    void aSetCookieHeaderIsNotReadAsPlainText() {
        assertEquals(List.of(), header(property("Set-Cookie", "String")).plainTextLines());
    }
}

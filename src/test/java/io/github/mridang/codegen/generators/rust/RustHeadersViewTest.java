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
        assertEquals(YES, header.plainTexts());
        assertEquals(NO, header.parsedScalars());
        assertEquals(YES, header.textGetters());
        assertEquals(NO, header.valueGetters());
        assertEquals(NO, view(property("trace", "String")).parseErrors());
    }

    @Test
    void aWholeNumberIsParsedFromText() {
        final CodegenProperty property = property("count", "i32");
        property.isInteger = true;
        final RustHeadersView.Header header = header(property);
        assertEquals(YES, header.parsedScalars());
        assertEquals(YES, header.fromStr());
        assertEquals(NO, header.finite());
        assertEquals(YES, header.valueGetters());
        assertEquals(YES, view(property).parseErrors());
    }

    @Test
    void aFractionalNumberHasToBeFinite() {
        final CodegenProperty property = property("rate", "f64");
        property.isNumber = true;
        assertEquals(YES, header(property).finite());
        assertEquals(NO, header(property).fromStr());
    }

    @Test
    void aBooleanIsReadFromItsTwoWords() {
        final CodegenProperty property = property("on", "bool");
        property.isBoolean = true;
        assertEquals(YES, header(property).trueOrFalse());
    }

    @Test
    void aListOfTextIsSplit() {
        final CodegenProperty property = property("tags", "Vec<String>");
        property.isArray = true;
        property.items = property("tag", "String");
        assertEquals(YES, header(property).textLists());
        assertEquals(NO, header(property).parsedLists());
        assertEquals(YES, header(property).listGetters());
    }

    @Test
    void aListOfNumbersIsParsedItemByItem() {
        final CodegenProperty property = property("ids", "Vec<i64>");
        property.isArray = true;
        property.items = property("id", "i64");
        property.items.isLong = true;
        assertEquals(YES, header(property).parsedLists());
        assertEquals(YES, header(property).fromStr());
    }

    @Test
    void setCookieIsReadLineByLine() {
        final RustHeadersView.Header header = header(property("Set-Cookie", "String"));
        assertEquals(YES, header.cookieLines());
        assertEquals(NO, header.plainTexts());
    }

    @Test
    void aHeaderWithoutADescriptionIsDocumentedByItsName() {
        assertEquals(NO, header(property("trace", "String")).described());
        assertEquals(YES, header(property("trace", "String")).undescribed());
        assertEquals(List.of(), header(property("trace", "String")).examples());
    }

    @Test
    void aDescribedHeaderIsDocumentedWithItsDescription() {
        final CodegenProperty property = property("trace", "String");
        property.description = "The trace.";
        assertEquals(YES, header(property).described());
        assertEquals("The trace.", header(property).descriptionDoc());
    }
}

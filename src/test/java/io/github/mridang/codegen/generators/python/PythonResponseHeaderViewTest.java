package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class PythonResponseHeaderViewTest {

    private static PythonResponseHeaderView of(boolean array, String description, String example) {
        final CodegenProperty header = new CodegenProperty();
        header.baseName = "X-Tag";
        header.name = "x_tag";
        header.isArray = array;
        header.description = description;
        final CodegenResponse response = new CodegenResponse();
        response.is2xx = true;
        response.headers.add(header);
        final CodegenOperation op = new CodegenOperation();
        op.responses = List.of(response);
        op.vendorExtensions.put("declaredResponseHeaders", Map.of("x-tag", Map.of("example", example)));
        final DecidedResponseHeaders headers = DecidedResponseHeaders.of(
                op,
                "Read",
                ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.NONE,
                        (kind, declared) -> ResponseHeaderDialect.Value.text("str")));
        return new PythonResponseHeaderView(headers.headers().get(0), text -> "c:" + text);
    }

    @Test
    void aResponseHeaderCarriesItsVariableNameWireNameAndKind() {
        final PythonResponseHeaderView view = of(false, "", "");
        assertEquals("x_tag", view.varName());
        assertEquals("X-Tag", view.wireLiteral());
        assertEquals("string", view.kind());
    }

    @Test
    void aDescriptionAndAnExampleAreOptionalLines() {
        assertEquals(List.of(), of(false, "", "").pyDescriptions());
        assertEquals(List.of(), of(false, "", "").pyExamples());
        assertEquals(1, of(false, "about", "").pyDescriptions().size());
        assertEquals(List.of("v"), of(false, "", "v").pyExamples());
    }

    @Test
    void aListHeaderGetsTheListReader() {
        assertEquals(List.of(), of(false, "", "").decided().when().getOrDefault("isArray", java.util.List.of()));
        assertEquals(List.of(true), of(true, "", "").decided().when().getOrDefault("isArray", java.util.List.of()));
        assertEquals("_read", of(false, "", "").readerName());
        assertEquals("_read_list", of(true, "", "").readerName());
    }
}

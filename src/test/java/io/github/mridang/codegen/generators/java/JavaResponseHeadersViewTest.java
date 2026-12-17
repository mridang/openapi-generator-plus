package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class JavaResponseHeadersViewTest {

    private final JavaResponseHeadersView view = new JavaResponseHeadersView(
            DecidedResponseHeaders.of(new CodegenOperation(), "GetPet",
                    ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.NONE,
                            (kind, declared) -> ResponseHeaderDialect.Value.text(declared))),
            new DocText(JavaModelDescriptor.DESCRIPTOR));

    @Test
    void anOperationWithoutHeadersPrintsNoneOfTheOptionalBlocks() {
        assertEquals(List.of(), view.fields());
        assertEquals(List.of(), view.parser());
        assertEquals(List.of(), view.decimal());
        assertEquals(List.of(), view.dateTime());
        assertEquals(List.of(), view.splitList());
        assertEquals(List.of(), view.array());
        assertEquals(List.of(), view.numeric());
        assertEquals(List.of(), view.fractional());
        assertEquals(List.of(), view.integral());
        assertEquals(List.of(), view.scalar());
        assertEquals(List.of(), view.setCookie());
        assertEquals(List.of(), view.integer());
        assertEquals(List.of(), view.longInteger());
        assertEquals(List.of(), view.bool());
        assertEquals(List.of(), view.singlePrecision());
        assertEquals(List.of(), view.doublePrecision());
        assertEquals(List.of(), view.readers());
    }
}

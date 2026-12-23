package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class JavaResponseHeadersViewTest {

    private final JavaResponseHeadersView view = new JavaResponseHeadersView(
            DecidedResponseHeaders.of(new CodegenOperation(), "GetPet",
                    ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.NONE,
                            (kind, declared) -> ResponseHeaderDialect.Value.text(declared))),
            new DocText(JavaModelDescriptor.DESCRIPTOR));

    @Test
    void anOperationWithoutHeadersImportsNothingOptional() {
        assertEquals(List.of(), view.parserImport());
        assertEquals(List.of(), view.decimalImport());
        assertEquals(List.of(), view.splitListImport());
        assertEquals(List.of(), view.listImport());
        assertEquals(List.of(), view.readersImport());
        assertEquals(List.of(), view.numericImport());
        assertEquals(List.of(), view.parserThrowsDoc());
    }

    @Test
    void anOperationWithoutHeadersPrintsNoneOfTheOptionalBlocks() {
        assertEquals(List.of(), view.fields());
        assertEquals(List.of(), view.when().getOrDefault("parserFlag", java.util.List.of()));
        assertEquals(List.of(), view.when().getOrDefault("decimalFlag", java.util.List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesDateTime", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("hasSplitList", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("arrayFlag", java.util.List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesNumeric", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesFractional", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesIntegral", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("hasScalar", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("hasSetCookie", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("integer", java.util.List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesLong", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesBoolean", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesFloat", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("usesDouble", List.of()));
        assertEquals(List.of(), view.when().getOrDefault("hasReaders", List.of()));
    }

    @Test
    void anExampleOfAHeaderIsWrittenAsDocumentation() {
        final CodegenProperty header = new CodegenProperty();
        header.baseName = "Accept-Patch";
        header.name = "acceptPatch";
        header.dataType = "String";
        final CodegenResponse response = new CodegenResponse();
        response.is2xx = true;
        response.headers.add(header);
        final CodegenOperation op = new CodegenOperation();
        op.responses = new ArrayList<>(List.of(response));
        op.vendorExtensions.put("declaredResponseHeaders", Map.of("accept-patch", Map.of("example", "*/*")));
        final DocText docText = new DocText(JavaModelDescriptor.DESCRIPTOR);
        final JavaResponseHeadersView documented = new JavaResponseHeadersView(
                DecidedResponseHeaders.of(op, "GetPet",
                        ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.NONE,
                                (kind, declared) -> ResponseHeaderDialect.Value.text(declared)))
                        .withDocBlock(text -> BetterJavaCodegen.javadocCode(text, docText)),
                docText);
        assertEquals(List.of("*{@literal /}*"), documented.fields().get(0).get("headerExamples"));
    }
}

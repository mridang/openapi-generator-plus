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
}

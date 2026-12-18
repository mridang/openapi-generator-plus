package io.github.mridang.codegen.generators.elixir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class ElixirResponseHeaderBlocksTest {

    private static ElixirResponseHeaderBlocks withoutHeaders() {
        return new ElixirResponseHeaderBlocks(
                DecidedResponseHeaders.of(
                        Map.of(),
                        new CodegenOperation(),
                        "Get",
                        ResponseHeaderDialect.of(
                                ResponseHeaderDialect.SetCookie.NONE,
                                (kind, declared) -> ResponseHeaderDialect.Value.text(declared))),
                text -> text);
    }

    @Test
    void aResponseWithoutHeadersHasNoRowsAndNoHelpers() {
        final ElixirResponseHeaderBlocks blocks = withoutHeaders();
        assertThat(blocks.rows()).isEmpty();
        assertThat(List.of(blocks.valueReaders(), blocks.lineSplitters(), blocks.integerParsers(),
                        blocks.numberParsers(), blocks.booleanParsers(), blocks.dateTimeParsers(),
                        blocks.invalidRaisers()))
                .allSatisfy(list -> assertThat(list).isEmpty());
    }
}

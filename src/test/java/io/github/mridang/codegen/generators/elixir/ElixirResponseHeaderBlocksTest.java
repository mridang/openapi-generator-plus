package io.github.mridang.codegen.generators.elixir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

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

    private static ElixirResponseHeaderBlocks withHeader(String name) {
        final CodegenProperty header = new CodegenProperty();
        header.baseName = name;
        header.name = name;
        header.dataType = "String.t()";
        header.isString = true;
        final CodegenResponse response = new CodegenResponse();
        response.code = "200";
        response.is2xx = true;
        response.headers.add(header);
        final CodegenOperation op = new CodegenOperation();
        op.responses = List.of(response);
        return new ElixirResponseHeaderBlocks(
                DecidedResponseHeaders.of(
                        Map.of(),
                        op,
                        "Get",
                        ResponseHeaderDialect.of(
                                ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS,
                                (kind, declared) -> ResponseHeaderDialect.Value.text(declared))),
                text -> text);
    }

    @Test
    void theSingleValueReaderIsWrittenForAHeaderOfOneValue() {
        assertThat(withHeader("X-Note").scalarReaders()).containsExactly(true);
    }

    @Test
    void theSingleValueReaderIsLeftOutWhenSetCookieIsTheOnlyHeader() {
        assertThat(withHeader("Set-Cookie").scalarReaders()).isEmpty();
    }
}

package io.github.mridang.codegen.generators.elixir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.operation.DecidedParameter;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class ElixirParameterBlocksTest {

    private final CodegenParameter param = new CodegenParameter();

    private ElixirParameterBlocks blocks() {
        param.paramName = "id";
        param.dataType = "String.t()";
        param.vendorExtensions.put("wireLiteral", "id");
        param.vendorExtensions.put("decided", DecidedParameter.of(param, "String.t()", "Id", false));
        return new ElixirParameterBlocks(param, text -> "<" + text + ">");
    }

    @Test
    void aDescriptionIsABlockOnlyWhenWritten() {
        assertThat(blocks().descriptions()).isEmpty();
        param.description = "the id";
        assertThat(blocks().descriptions()).containsExactly("<the id>");
    }

    @Test
    void thePlaceholderIsTheWireNameInBraces() {
        assertThat(blocks().placeholder()).isEqualTo("{id}");
    }

    @Test
    void anExplodedParameterGuardsAgainstAnEmptyList() {
        assertThat(blocks().when().getOrDefault("emptyListGuards", java.util.List.of())).isEmpty();
        param.isExplode = true;
        assertThat(blocks().when().getOrDefault("emptyListGuards", java.util.List.of())).containsExactly(true);
    }

    @Test
    void anExplodedParameterAddsItsEmptyListGuardOnlyWhenExploded() {
        assertThat(blocks().listGuard()).isEmpty();
        param.isExplode = true;
        assertThat(blocks().listGuard()).isEqualTo(" and options.id != []");
    }

    @Test
    void theDescriptionIsSuffixedWithADashOnlyWhenWritten() {
        assertThat(blocks().descriptionSuffix()).isEmpty();
        param.description = "the id";
        assertThat(blocks().descriptionSuffix()).isEqualTo(" - <the id> (optional)");
    }

    @Test
    void aRequiredFormFieldIsAddedAtOnceAndAnOptionalOneOnlyWhenGiven() {
        param.vendorExtensions.put("elixirText", java.util.Map.of("formValue", "options.id"));
        assertThat(blocks().optionalFormFieldLines()).containsExactly("request_body = if not is_nil(options) and not "
                + "is_nil(options.id), do: request_body ++ [{\"id\", options.id}], else: request_body");
        assertThat(blocks().requiredFormFieldLines()).isEmpty();
        param.required = true;
        assertThat(blocks().requiredFormFieldLines())
                .containsExactly("request_body = request_body ++ [{\"id\", options.id}]");
        assertThat(blocks().optionalFormFieldLines()).isEmpty();
    }

    @Test
    void aCookieWithoutAStyleIsWrittenAsAPlainValue() {
        assertThat(blocks().unstyledCookie()).isTrue();
    }

    @Test
    void aPlainParameterHasNoQueryOrCookieStyleBlocks() {
        final ElixirParameterBlocks blocks = blocks();
        assertThat(blocks.when().getOrDefault("queryStyledAllowEmpty", java.util.List.of())).isEmpty();
        assertThat(blocks.when().getOrDefault("cookieStyle", java.util.List.of())).isEmpty();
    }
}

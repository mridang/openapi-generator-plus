package io.github.mridang.codegen.generators.ruby;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RubyTemplateValuesTest {

    private static final DocText DOC = new DocText(RubyModelDescriptor.DESCRIPTOR);

    @Test
    void headerHoldsOneLinePerDeclaredText() {
        final Map<String, Object> properties = new HashMap<>(Map.of("appName", "Shop", "version", "2.0"));
        RubyTemplateValues.putHeader(properties, DOC);
        assertEquals(List.of(DOC.comment("Shop")), properties.get("rubyHeaderNames"));
        assertEquals(List.of(), properties.get("rubyHeaderDescriptions"));
        assertEquals(List.of(DOC.comment("2.0")), properties.get("rubyHeaderVersions"));
    }

    @Test
    void headerDescriptionIsWrittenForAComment() {
        final Map<String, Object> properties = new HashMap<>(Map.of("appDescriptionProse", "one\ntwo"));
        RubyTemplateValues.putHeader(properties, DOC);
        assertEquals(List.of(DOC.comment("one\ntwo")), properties.get("rubyHeaderDescriptions"));
    }

    @Test
    void optionsOpenTheirBlocksOnlyWhenSet() {
        final Map<String, Object> properties = new HashMap<>(Map.of("generateTests", true, "emitUnitTests", false));
        RubyTemplateValues.putOptions(properties);
        assertEquals(List.of(true), properties.get("rubyTestBlocks"));
        assertEquals("lib/ and test/", properties.get("rubyLintedPaths"));
        assertEquals(List.of(), properties.get("rubyExampleBlocks"));
        assertEquals(List.of(), properties.get("rubyUnitTestBlocks"));
    }

    @Test
    void withoutTestsOnlyTheLibraryIsLinted() {
        final Map<String, Object> properties = new HashMap<>(Map.of("generateTests", false));
        RubyTemplateValues.putOptions(properties);
        assertEquals(List.of(), properties.get("rubyTestBlocks"));
        assertEquals("lib/", properties.get("rubyLintedPaths"));
    }

    @Test
    void theErrorParentFileIsRequiredOnlyWhenThereIsOne() {
        final Map<String, Object> properties = new HashMap<>();
        RubyTemplateValues.putOptions(properties);
        assertEquals(List.of(), properties.get("rubyErrorParentFiles"));
        properties.put("apiErrorParentFile", "open_api_exception");
        RubyTemplateValues.putOptions(properties);
        assertEquals(List.of("open_api_exception"), properties.get("rubyErrorParentFiles"));
    }
}

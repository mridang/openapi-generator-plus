package io.github.mridang.codegen.generators.node;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NodeTemplateBlocksTest {

    private static final DocText DOC = new DocText(NodeModelDescriptor.DESCRIPTOR);

    @Test
    void theLinterCoversTheTestDirectoryOnlyWhenThereAreTests() {
        assertEquals(" and test/", NodeTemplateBlocks.lintedDirsSuffix(true));
        assertEquals("", NodeTemplateBlocks.lintedDirsSuffix(false));
    }

    @Test
    void theTypedocEntryTakesACommaOnlyWhenTestDependenciesFollow() {
        assertEquals(",", NodeTemplateBlocks.typedocComma(true));
        assertEquals("", NodeTemplateBlocks.typedocComma(false));
    }

    @Test
    void theExampleTargetsAndExclusionFollowTheExamplesOption() {
        assertEquals(" examples examples-run", NodeTemplateBlocks.makefileExampleTargets(true));
        assertEquals("", NodeTemplateBlocks.makefileExampleTargets(false));
        assertEquals(", \"examples\"", NodeTemplateBlocks.jestExcludedExamples(true));
        assertEquals("", NodeTemplateBlocks.jestExcludedExamples(false));
    }

    @Test
    void textIsAnEmptyBlockWhenMissingOrEmpty() {
        assertEquals(List.of(), NodeTemplateBlocks.text(null, v -> v + "!"));
        assertEquals(List.of(), NodeTemplateBlocks.text("", v -> v + "!"));
        assertEquals(List.of("a!"), NodeTemplateBlocks.text("a", v -> v + "!"));
    }

    @Test
    void fileHeaderWritesEachValueThatIsPresent() {
        Map<String, Object> data = new HashMap<>(Map.of("appName", "Shop", "version", "1.2.3"));
        NodeTemplateBlocks.putFileHeader(data, DOC);
        assertEquals(List.of("Shop"), data.get("headerAppNames"));
        assertEquals(List.of(), data.get("headerDescriptions"));
        assertEquals(List.of("1.2.3"), data.get("headerVersions"));
    }

    @Test
    void fileHeaderContinuesADescriptionAsLineComments() {
        Map<String, Object> data = new HashMap<>(Map.of("appDescriptionProse", "one\ntwo"));
        NodeTemplateBlocks.putFileHeader(data, DOC);
        assertEquals(List.of("one\n// two"), data.get("headerDescriptions"));
    }

    @Test
    void projectBlocksFollowTheOptions() {
        Map<String, Object> data = new HashMap<>(
                Map.of("generateExamples", true, "generateTests", false, "npmName", "shop", "packageVersion", "1.0.0"));
        NodeTemplateBlocks.putProjectBlocks(data, v -> "'" + v + "'");
        assertEquals(List.of(true), data.get("exampleBlocks"));
        assertEquals(List.of(), data.get("testBlocks"));
        assertEquals(List.of(), data.get("optionsBarrelBlocks"));
        assertEquals("'shop'", data.get("npmNameLiteral"));
        assertEquals("'1.0.0'", data.get("packageVersionLiteral"));
        assertEquals(" examples examples-run", data.get("makefileExampleTargets"));
        assertEquals(", \"examples\"", data.get("jestExcludedExamples"));
    }

    @Test
    void projectBlocksAreEmptyWhenExamplesAndTestsAreOff() {
        Map<String, Object> data = new HashMap<>(Map.of("generateExamples", false, "generateTests", false));
        NodeTemplateBlocks.putProjectBlocks(data, v -> "'" + v + "'");
        assertEquals(List.of(), data.get("exampleBlocks"));
        assertEquals(List.of(), data.get("testBlocks"));
        assertEquals("", data.get("lintedDirsSuffix"));
        assertEquals("", data.get("makefileExampleTargets"));
        assertEquals("", data.get("jestExcludedExamples"));
    }

    @Test
    void projectBlocksPrintTheExampleWordsWhenExamplesAreOn() {
        Map<String, Object> data = new HashMap<>(Map.of("generateExamples", true));
        NodeTemplateBlocks.putProjectBlocks(data, v -> "'" + v + "'");
        assertEquals(" examples examples-run", data.get("makefileExampleTargets"));
        assertEquals(", \"examples\"", data.get("jestExcludedExamples"));
    }
}

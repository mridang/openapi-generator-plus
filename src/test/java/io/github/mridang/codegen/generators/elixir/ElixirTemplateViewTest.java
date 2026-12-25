package io.github.mridang.codegen.generators.elixir;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ElixirTemplateViewTest {

    private static ElixirTemplateView of(Map<String, Object> properties) {
        return new ElixirTemplateView(properties, text -> "<" + text + ">");
    }

    @Test
    void namesTheApiWhenItHasATitle() {
        assertEquals(List.of("<Pets>"), of(Map.of("appName", "Pets")).appNameComments());
        assertEquals(List.of(), of(Map.of("appName", "")).appNameComments());
        assertEquals(List.of(), of(Map.of()).appNameComments());
    }

    @Test
    void printsTheVersionWhenThereIsOne() {
        assertEquals("<1.2>", of(Map.of("version", "1.2")).versionComment());
        assertEquals("", of(Map.of()).versionComment());
    }

    @Test
    void printsTheDescriptionWhenThereIsOne() {
        assertEquals(List.of(true), of(Map.of("appDescriptionProse", "x")).when().getOrDefault("appDescriptionProse", List.of()));
        assertEquals(List.of(), of(Map.of()).when().getOrDefault("appDescriptionProse", List.of()));
    }

    @Test
    void theExamplesJoinTheFormatterAndTheMakefileOnlyWhenThePackageHasThem() {
        assertEquals("{config,lib,test}", of(Map.of()).formatterDirectories());
        assertEquals("", of(Map.of()).phonyExamples());
        assertEquals("{config,lib,test,examples}", of(Map.of("generateExamples", true)).formatterDirectories());
        assertEquals(" examples examples-run", of(Map.of("generateExamples", true)).phonyExamples());
    }

    @Test
    void decidesTheTests() {
        assertEquals(List.of(true), of(Map.of("generateTests", true)).when().getOrDefault("generateTests", List.of()));
        assertEquals(List.of(), of(Map.of("generateTests", false)).when().getOrDefault("generateTests", List.of()));
    }

    @Test
    void decidesTheExamples() {
        assertEquals(List.of(true), of(Map.of("generateExamples", true)).when().getOrDefault("generateExamples", List.of()));
        assertEquals(List.of(), of(Map.of("generateExamples", false)).when().getOrDefault("generateExamples", List.of()));
    }

    @Test
    void theRoundTripDependencyIsListedOnlyWithTheWholeTestTree() {
        assertEquals(
                List.of("stream_data ~> 1.1  # test/object_serializer_test.exs (the D220 round trip)"),
                of(Map.of("generateTests", true)).roundTripDependencyLines());
        assertEquals(List.of(), of(Map.of("hasUnitTests", true)).roundTripDependencyLines());
    }

    @Test
    void anAbsentThreeStateFieldIsPassedOverAndNotSent() {
        final ElixirTemplateView threeState = of(Map.of("threeStateOptional", true, "moduleName", "Acme"));
        assertEquals(
                List.of("defp check_field(Acme.PatchValue, _path, _checks), do: :ok"), threeState.absentFieldClauses());
        assertEquals("is_nil(v) or Acme.PatchValue.absent?(v)", threeState.unsentCondition());
        assertEquals(List.of(), of(Map.of("moduleName", "Acme")).absentFieldClauses());
        assertEquals("is_nil(v)", of(Map.of("moduleName", "Acme")).unsentCondition());
    }

    @Test
    void theCredoTestDirectoriesAreListedOnlyWithTests() {
        assertEquals(List.of("\"test/\","), of(Map.of("hasUnitTests", true)).testsDirectories());
        assertEquals(List.of(), of(Map.of("hasUnitTests", false)).testsDirectories());
        assertEquals(List.of("\"apps/*/test/\","), of(Map.of("hasUnitTests", true)).appsTestsDirectories());
        assertEquals(List.of(), of(Map.of()).appsTestsDirectories());
    }
}

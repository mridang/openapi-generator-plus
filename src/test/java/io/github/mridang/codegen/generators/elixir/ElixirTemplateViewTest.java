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
        assertEquals(List.of(true), of(Map.of("appDescriptionProse", "x")).appDescriptions());
        assertEquals(List.of(), of(Map.of()).appDescriptions());
    }

    @Test
    void decidesTheTests() {
        assertEquals(List.of(true), of(Map.of("generateTests", true)).tests());
        assertEquals(List.of(), of(Map.of("generateTests", false)).tests());
    }

    @Test
    void decidesTheExamples() {
        assertEquals(List.of(true), of(Map.of("generateExamples", true)).examples());
        assertEquals(List.of(), of(Map.of("generateExamples", false)).examples());
    }
}

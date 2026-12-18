package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PythonFileHeaderTest {

    private static PythonFileHeader of(Map<String, Object> data) {
        return new PythonFileHeader(data, text -> "c:" + text, text -> "d:" + text);
    }

    @Test
    void printsTheApplicationName() {
        assertEquals(List.of("c:Pets"), of(Map.of("appName", "Pets")).appNames());
    }

    @Test
    void printsNoLineForAMissingOrEmptyApplicationName() {
        assertEquals(List.of(), of(Map.of()).appNames());
        assertEquals(List.of(), of(Map.of("appName", "")).appNames());
    }

    @Test
    void printsTheDescription() {
        assertEquals(List.of("d:About"), of(Map.of("appDescriptionProse", "About")).descriptions());
    }

    @Test
    void printsNoBlockForAMissingDescription() {
        assertEquals(List.of(), of(Map.of()).descriptions());
    }

    @Test
    void printsTheVersion() {
        assertEquals("c:1.0", of(Map.of("version", "1.0")).version());
        assertEquals("", of(Map.of()).version());
    }
}

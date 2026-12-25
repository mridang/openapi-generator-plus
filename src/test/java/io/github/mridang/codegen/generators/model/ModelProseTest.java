package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModelProseTest {

    @Test
    void aNoteIsWrittenOnlyForAPropertyThatHasTheFlag() {
        assertEquals(
                List.of("Read-only: set by the server, and still sent and received like any other property."),
                ModelProse.readOnly(true));
        assertEquals(
                List.of("Write-only: never returned by the server, and still sent and received like any other property."),
                ModelProse.writeOnly(true));
        assertEquals(List.of(), ModelProse.readOnly(false));
        assertEquals(List.of(), ModelProse.writeOnly(false));
    }

    @Test
    void anExampleOnOneLineCarriesItsDescriptionInBrackets() {
        assertEquals("Small (Common in flats)",
                DocExamples.label(Map.of("summary", "Small", "description", "Common in flats", "value", "1")));
        assertEquals("Small", DocExamples.label(Map.of("summary", "Small", "description", "", "value", "1")));
        assertEquals("Small", DocExamples.label(Map.of("summary", "Small", "description", "Small", "value", "1")));
    }
}

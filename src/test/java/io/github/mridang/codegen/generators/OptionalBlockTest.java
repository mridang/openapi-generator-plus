package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.samskivert.mustache.Mustache;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OptionalBlockTest {

    private static String render(Object block) {
        return Mustache.compiler().compile("a{{#b}} with {{{.}}}{{/b}}").execute(Map.of("b", block));
    }

    @Test
    void aMissingValuePrintsNothing() {
        assertEquals("a", render(OptionalBlock.of(null)));
    }

    @Test
    void aPresentValueIsPrintedOnce() {
        assertEquals("a with Item", render(OptionalBlock.of("Item")));
    }

    @Test
    void anEmptyTextIsStillAValue() {
        assertEquals(List.of(""), OptionalBlock.of(""));
    }

    @Test
    void aBlockOfTextIsOneItemOrNone() {
        assertEquals(List.of(true), OptionalBlock.when(true));
        assertEquals(List.of(), OptionalBlock.when(false));
    }
}

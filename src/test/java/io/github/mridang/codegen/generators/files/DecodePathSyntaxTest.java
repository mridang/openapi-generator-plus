package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class DecodePathSyntaxTest {

    private final DecodePathSyntax syntax = new DecodePathSyntax();

    @Test
    void namesAreJoinedByADotAndIndexesAreBracketed() {
        assertEquals("items[2].price", syntax.render(List.of("items", 2, "price")));
        assertEquals("[0].id", syntax.render(List.of(0, "id")));
        assertEquals("a.b.c", syntax.render(List.of("a", "b", "c")));
        assertEquals("grid[1][3]", syntax.render(List.of("grid", 1, 3)));
    }

    @Test
    void aNameOutsideThePlainClassIsAQuotedKey() {
        assertEquals("labels[\"a.b\"].x", syntax.render(List.of("labels", "a.b", "x")));
        assertEquals("[\"\"]", syntax.render(List.of("")));
        assertEquals("m[\"q\\\"\\\\\"]", syntax.render(List.of("m", "q\"\\")));
        assertEquals("pet-name.tag_1", syntax.render(List.of("pet-name", "tag_1")));
    }

    @Test
    void theMessageCarriesThePathOnlyWhenThereIsOne() {
        assertEquals("Unexpected value 'x' for enum Status", syntax.message("Unexpected value 'x' for enum Status", List.of()));
        assertEquals(
                "Expected a number (at items[2].price)",
                syntax.message("Expected a number", List.of("items", 2, "price")));
    }
}

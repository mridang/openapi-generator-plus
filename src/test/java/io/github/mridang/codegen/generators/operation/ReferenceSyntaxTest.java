package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class ReferenceSyntaxTest {

    private static CodegenParameter parameter(String name) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = name;
        parameter.dataType = "String";
        return parameter;
    }

    @Test
    void anArgumentTakesThePatternOfItsSlot() {
        final ReferenceSyntax syntax = new ReferenceSyntax()
                .argument("*", "%{value}").argument("options", "%{name} = %{value}").argument("*?", "nil");
        assertEquals("1", syntax.argument("path", false, "id", "1"));
        assertEquals("options = X()", syntax.argument("options", false, "options", "X()"));
        assertEquals("nil", syntax.argument("body", true, "pet", ""));
    }

    @Test
    void theOptionsAreBuiltFromTheFields() {
        final ReferenceSyntax syntax = new ReferenceSyntax().options("new %{type}(%{fields})", "%{name}: %{value}")
                .fieldName(field -> field.paramName.toUpperCase(java.util.Locale.ROOT));
        assertEquals("new O(A: 1, B: 2)", syntax.options("O",
                List.of(syntax.field(parameter("a"), "1"), syntax.field(parameter("b"), "2"))));
    }

    @Test
    void aNameInsideAStringIsNoName() {
        assertEquals(List.of("Pet"), ReferenceSyntax.namesIn(
                List.of("new Pet(\"Tag\", 'Tag', x.Tag, y::Tag)"), Set.of("Pet", "Tag")::contains));
        assertEquals("m.Pet(\"Pet\").Pet", ReferenceSyntax.rename("Pet(\"Pet\").Pet", "Pet"::equals, name -> "m." + name));
    }

    @Test
    void theImportsAreSortedAndListedOnce() {
        final ReferenceSyntax syntax = new ReferenceSyntax().imports((values, types) -> List.of("b", "a", "b"));
        assertEquals(List.of("a", "b"), syntax.imports(List.of(), List.of()));
    }

    @Test
    void aLanguageSaysWhichOptionalArgumentsItLeavesOut() {
        assertTrue(new ReferenceSyntax().dropsTrailing(true, true));
        assertFalse(new ReferenceSyntax().everyArgument().dropsTrailing(false, false));
        assertFalse(new ReferenceSyntax().everyStreamArgument().dropsTrailing(true, false));
        assertFalse(new ReferenceSyntax().bodyAfterRequiredOptions().dropsTrailing(false, true));
    }

    @Test
    void aRewriteLeavesTheStringsAlone() {
        assertEquals("x(\"a.b\", x)", ReferenceSyntax.outsideStrings("a.b(\"a.b\", a.b)", code -> code.replace("a.b", "x")));
    }
}

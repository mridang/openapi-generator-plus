package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftEnumViewTest {

    @Test
    void aMemberWithARawValuePrintsItsLiteral() {
        assertEquals(
                Map.of("name", "a", "literal", "\"A\"", "docs", List.of(), "rawValueText", " = \"A\""),
                SwiftEnumView.member("a", "\"A\"", null, false, text -> text));
    }

    @Test
    void aBooleanMemberHasNoRawValue() {
        assertEquals("", SwiftEnumView.member("yes", "true", null, true, text -> text).get("rawValueText"));
    }

    @Test
    void theDocumentationOfAMemberIsOneLine() {
        assertEquals(List.of("[x]"), SwiftEnumView.member("a", "1", "x", false, text -> "[" + text + "]").get("docs"));
        assertEquals(List.of(), SwiftEnumView.member("a", "1", "", false, text -> text).get("docs"));
    }
}

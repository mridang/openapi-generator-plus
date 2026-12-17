package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RbsSpellingTest {

    @Test
    void aBooleanIsBool() {
        assertEquals("Array[bool]", RbsSpelling.of("Array<Boolean>"));
    }

    @Test
    void anObjectIsUntyped() {
        assertEquals("Hash[String, untyped]", RbsSpelling.of("Hash<String, Object>"));
    }

    @Test
    void aModelThatContainsAKeywordKeepsItsName() {
        assertEquals("AuditLogObjectChange", RbsSpelling.of("AuditLogObjectChange"));
    }

    @Test
    void noTypeIsVoid() {
        assertEquals("void", RbsSpelling.of(null));
    }
}

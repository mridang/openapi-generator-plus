package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ScopeLiteralsTest {

    @Test
    void noScopesPrintAsTheEmptyLiteral() {
        assertEquals("nil", ScopeLiterals.list(null, "nil", "[]string{", "}", scope -> scope));
        assertEquals("nil", ScopeLiterals.list(Map.of(), "nil", "[]string{", "}", scope -> scope));
    }

    @Test
    void scopesPrintInDeclaredOrderEachAsAString() {
        Map<String, String> scopes = new LinkedHashMap<>();
        scopes.put("write", "Write");
        scopes.put("read", "Read");
        assertEquals("vec![<write>, <read>]",
                ScopeLiterals.list(scopes, "vec![]", "vec![", "]", scope -> "<" + scope + ">"));
    }
}

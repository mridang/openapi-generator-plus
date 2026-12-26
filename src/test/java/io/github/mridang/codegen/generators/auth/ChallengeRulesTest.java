package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ChallengeRulesTest {

    private final ChallengeRules rules = new ChallengeRules();

    @Test
    void theExpectedTextOfACaseNamesEveryField() {
        final Map<String, String> expected = rules.cases().stream()
                .collect(Collectors.toMap(ChallengeRules.Case::header, ChallengeRules.Case::expected));
        assertEquals("Basic|files|-|-|-|-|-;Bearer|-|insufficient_scope|-|a|-|-",
                expected.get("Basic realm=\"files\", Bearer error=\"insufficient_scope\", scope=\"a\""));
        assertEquals("Bearer|orders|invalid_token|-|-|-|60",
                expected.get("Bearer realm=orders, error=invalid_token, max_age=60"));
        assertEquals("", expected.get(""));
    }

    @Test
    void aLiteralIsReadTheSameByEveryLanguage() {
        for (final ChallengeRules.Case example : rules.cases()) {
            for (final String special : List.of("$", "#", "{", "%", "\n")) {
                assertFalse(example.header().contains(special), example.header());
                assertFalse(example.expected().contains(special), example.expected());
            }
        }
        assertEquals("\"a \\\"b\\\" \\\\\"", new ChallengeRules.Case("a \"b\" \\", "").headerLiteral());
    }

    @Test
    void theStatusesAreThoseOfAChallenge() {
        assertEquals(401, rules.unauthorizedStatus());
        assertEquals(403, rules.forbiddenStatus());
    }
}

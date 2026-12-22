package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LanguageOutcomeTest {

    @Test
    void aLanguageThatWasGeneratedHasNoErrorLine() {
        final LanguageOutcome outcome = LanguageOutcome.success("go", 1.5, 12);
        assertTrue(outcome.ok());
        assertEquals("", outcome.firstErrorLine());
        assertEquals(12, outcome.files());
        assertTrue(outcome.row().contains("ok"));
    }

    @Test
    void theErrorLineOfAFailureWithACauseIsTheFirstCausedByLineOfItsStackTrace() {
        final Throwable failure = new IllegalStateException("outer", new IllegalArgumentException("bad\nsecond line"));
        final LanguageOutcome outcome = LanguageOutcome.failure("php", 2, failure);
        assertFalse(outcome.ok());
        assertEquals("Caused by: java.lang.IllegalArgumentException: bad", outcome.firstErrorLine());
        assertTrue(outcome.row().contains("FAILED"));
    }

    @Test
    void theErrorLineOfAFailureWithoutACauseIsTheExceptionLineOfTheMainThread() {
        final LanguageOutcome outcome = LanguageOutcome.failure("php", 2, new IllegalStateException("boom"));
        assertEquals("Exception in thread \"main\" java.lang.IllegalStateException: boom", outcome.firstErrorLine());
    }
}

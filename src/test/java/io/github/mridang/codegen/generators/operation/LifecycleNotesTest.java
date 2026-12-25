package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.Operation;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LifecycleNotesTest {

    private static Operation with(Map<String, Object> extensions) {
        final Operation operation = new Operation();
        operation.setExtensions(new java.util.HashMap<>(extensions));
        return operation;
    }

    private static String deprecation(Map<String, Object> extensions) {
        return LifecycleNotes.deprecation(with(extensions), id -> "method_" + id);
    }

    @Test
    void anOperationWithoutExtensionsHasThePlainSentence() {
        assertEquals(LifecycleNotes.DEPRECATED, LifecycleNotes.deprecation(new Operation(), id -> id));
    }

    @Test
    void theReasonTheReplacementAndTheDatesFollowTheSentence() {
        assertEquals("This operation is deprecated. Listing moved. Use method_listPets instead."
                        + " Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.",
                deprecation(Map.of(
                        "x-speakeasy-deprecation-message", "Listing\n  moved",
                        "x-speakeasy-deprecation-replacement", "listPets",
                        "x-ms-deprecation", Map.of("version", 2.1, "date", "2026-01-15T00:00:00Z",
                                "removalDate", "2027-01-31", "description", "Not read"))));
    }

    @Test
    void theDescriptionIsTheReasonWhenNoMessageIsGiven() {
        assertEquals("This operation is deprecated. Too slow!",
                deprecation(Map.of("x-ms-deprecation", Map.of("description", "Too slow!"))));
    }

    @Test
    void theDayStandsAloneWithoutAVersionAndTheVersionWithoutADay() {
        assertEquals("This operation is deprecated. Deprecated since 2026-01-15.",
                deprecation(Map.of("x-ms-deprecation", Map.of("date", "2026-01-15"))));
        assertEquals("This operation is deprecated. Deprecated since version v2.",
                deprecation(Map.of("x-ms-deprecation", Map.of("version", "v2"))));
    }

    @Test
    void anEmptyOrMisshapenValueIsLeftOut() {
        assertEquals(LifecycleNotes.DEPRECATED, deprecation(Map.of(
                "x-speakeasy-deprecation-message", " ", "x-ms-deprecation", "soon")));
    }

    @Test
    void theStageIsReadFromAPlainValueAndFromAnObject() {
        assertEquals("beta", LifecycleNotes.preRelease(with(Map.of("x-fern-availability", "beta"))));
        assertEquals("alpha", LifecycleNotes.preRelease(with(Map.of("x-fern-availability", Map.of("status", "Alpha")))));
        assertNull(LifecycleNotes.preRelease(with(Map.of("x-fern-availability", "generally-available"))));
        assertNull(LifecycleNotes.preRelease(new Operation()));
    }

    @Test
    void theNoteNamesTheStageAndCarriesTheMessage() {
        assertEquals("Pre-release (preview): this operation can change or be removed without notice. Ask us first.",
                LifecycleNotes.preReleaseNote(with(Map.of(
                        "x-fern-availability", Map.of("status", "preview", "message", "Ask us first")))));
        assertNull(LifecycleNotes.preReleaseNote(with(Map.of("x-fern-availability", "legacy"))));
    }

    @Test
    void aNoteJoinsTheLastParagraphOfTheDescription() {
        assertEquals("Reads a pet. Note.", LifecycleNotes.append("Reads a pet\n", "Note."));
        assertEquals("Code:\n```\n\nNote.", LifecycleNotes.append("Code:\n```", "Note."));
        assertEquals("Note.", LifecycleNotes.append(null, "Note."));
    }
}

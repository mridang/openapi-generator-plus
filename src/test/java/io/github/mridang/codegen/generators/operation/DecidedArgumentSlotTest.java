package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class DecidedArgumentSlotTest {

    @Test
    void exactlyOneSlotAnswersForAKind() {
        assertEquals(List.of(true, false, false, false), slots("path"));
        assertEquals(List.of(false, true, false, false), slots("body"));
        assertEquals(List.of(false, false, true, false), slots("options"));
        assertEquals(List.of(false, false, false, true), slots("server"));
    }

    @Test
    void theSignatureTypeIsSpelledByTheLanguageWhenATemplateAsks() {
        java.util.Map<String, Object> entry = new java.util.HashMap<>();
        DecidedArgumentSlot slot = new DecidedArgumentSlot("path").withSignatureType(entry, type -> "t:" + type);
        entry.put("dataType", "Pet");
        assertEquals("t:Pet", slot.slotSignatureType());
    }

    @Test
    void theAcceptedTypeIsTheArgumentsTypeUnlessALanguageWidensIt() {
        java.util.Map<String, Object> entry = new java.util.HashMap<>();
        DecidedArgumentSlot slot = new DecidedArgumentSlot("body")
                .withSignatureType(entry, type -> type)
                .withSyntax(new ArgumentSyntax().form("parameter", "*", "%{type} %{accepted}"));
        entry.put("dataType", "Pet");
        assertEquals("Pet Pet", slot.slotText().get("parameter"));

        entry.put("acceptedType", "Union[Pet, PetDict]");

        assertEquals("Pet Union[Pet, PetDict]", slot.slotText().get("parameter"));
    }

    private static List<Boolean> slots(String kind) {
        DecidedArgumentSlot slot = new DecidedArgumentSlot(kind);
        return List.of(slot.slotPath(), slot.slotBody(), slot.slotOptions(), slot.slotServer());
    }
}

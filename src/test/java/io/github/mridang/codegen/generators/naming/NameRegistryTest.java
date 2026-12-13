package io.github.mridang.codegen.generators.naming;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.Model;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.PipelineInput;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NameRegistryTest {

    private static final ModelDescriptor JAVA = ModelFixtures.java();

    private static final PipelineInput INPUT =
            new PipelineInput(s -> s.replace("-", "_").replaceAll("\\W", ""), Map.of("+", "plus", "-", "minus"), java.util.Set.of());

    private static NameRegistry.Builder builder() {
        return new NameRegistry.Builder(JAVA, INPUT);
    }

    @Test
    void returnsTheIdentifierForADeclaredWireName() {
        NameRegistry registry = builder().type("Pet", "#/components/schemas/Pet").build();
        assertEquals("Pet", registry.lookup(NameRegistry.Role.TYPE, NameRegistry.PACKAGE, "Pet"));
    }

    @Test
    void throwsOnAMissInsteadOfFallingBackToTheRawName() {
        NameRegistry registry = builder().type("Pet", "#/components/schemas/Pet").build();
        assertThrows(IllegalStateException.class,
                () -> registry.lookup(NameRegistry.Role.TYPE, NameRegistry.PACKAGE, "Dog"));
    }

    @Test
    void throwsWhenTheSameFieldIsLookedUpInAnotherTypeScope() {
        NameRegistry registry = builder().field("Pet", "name", "#/Pet/name").build();
        assertThrows(IllegalStateException.class,
                () -> registry.lookup(NameRegistry.Role.FIELD, "Owner", "name"));
    }

    @Test
    void settlesTypeClashesInDeclarationOrderNotHashOrder() {
        NameRegistry registry = builder()
                .type("Status", "#/a")
                .type("status", "#/b")
                .build();
        assertEquals("Status", registry.lookup(NameRegistry.Role.TYPE, NameRegistry.PACKAGE, "Status"));
        assertEquals("Status2", registry.lookup(NameRegistry.Role.TYPE, NameRegistry.PACKAGE, "status"));
    }

    @Test
    void numbersALaterClashAfterTheFirstDeclaredName() {
        NameRegistry registry = builder()
                .field("Pet", "status", "#/Pet/status")
                .field("Pet", "Status", "#/Pet/Status")
                .build();
        assertEquals("status", registry.lookup(NameRegistry.Role.FIELD, "Pet", "status"));
        assertEquals("status2", registry.lookup(NameRegistry.Role.FIELD, "Pet", "Status"));
    }

    @Test
    void keepsFieldNamesApartPerType() {
        NameRegistry registry = builder()
                .field("Pet", "id", "#/Pet/id")
                .field("Owner", "id", "#/Owner/id")
                .build();
        assertEquals("id", registry.lookup(NameRegistry.Role.FIELD, "Pet", "id"));
        assertEquals("id", registry.lookup(NameRegistry.Role.FIELD, "Owner", "id"));
    }

    @Test
    void namesNumericEnumMembersWithTheirNumberPrefix() {
        NameRegistry registry = builder()
                .enumMember("Level", new Model.Member("1"), true, "#/Level/1")
                .enumMember("Level", new Model.Member("-1"), true, "#/Level/-1")
                .build();
        assertEquals("NUMBER_1", registry.lookup(NameRegistry.Role.ENUM_MEMBER, "Level", "1"));
        assertEquals("NUMBER_MINUS_1", registry.lookup(NameRegistry.Role.ENUM_MEMBER, "Level", "-1"));
    }

    @Test
    void namesTextEnumMembersFromTheirWireValue() {
        NameRegistry registry = builder()
                .enumMember("Sign", new Model.Member("+"), false, "#/Sign/+")
                .enumMember("Sign", new Model.Member("-"), false, "#/Sign/-")
                .build();
        assertEquals("PLUS", registry.lookup(NameRegistry.Role.ENUM_MEMBER, "Sign", "+"));
        assertEquals("MINUS", registry.lookup(NameRegistry.Role.ENUM_MEMBER, "Sign", "-"));
    }

    @Test
    void refusesTheSameWireNameTwiceInOneScope() {
        NameRegistry.Builder duplicated = builder()
                .field("Pet", "name", "#/Pet/name")
                .field("Pet", "name", "#/Pet/name2");
        assertThrows(IllegalStateException.class, duplicated::build);
    }

    @Test
    void countsEveryDeclaredEntry() {
        NameRegistry registry = builder()
                .type("Pet", "#/Pet")
                .file("Pet", "#/Pet")
                .field("Pet", "name", "#/Pet/name")
                .build();
        assertEquals(3, registry.size());
    }
}

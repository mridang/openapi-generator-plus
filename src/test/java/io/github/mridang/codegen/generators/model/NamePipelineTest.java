package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NamePipelineTest {

    private static final ModelDescriptor JAVA = ModelFixtures.java();

    @Test
    void appliesTheCasingOfTheKind() {
        assertEquals("PetStore", NamePipeline.apply("pet_store", NamingConvention.PASCAL_CASE, JAVA, "pet_store"));
    }

    @Test
    void upperSnakeMembers() {
        assertEquals("ACTIVE", NamePipeline.apply("active", NamingConvention.UPPER_SNAKE_CASE, JAVA, "Status.active"));
    }

    @Test
    void prefixesALeadingDigit() {
        assertEquals("_2fast", NamePipeline.apply("2fast", NamingConvention.PASCAL_CASE, JAVA, "Car.2fast"));
    }

    @Test
    void escapesAReservedWord() {
        assertEquals("class_", NamePipeline.apply("class", NamingConvention.CAMEL_CASE, JAVA, "Pet.class"));
    }

    @Test
    void keepsAReservedWordOfAKindTheDescriptorLeavesUnescaped() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .unescaped(ModelDescriptor.CasingKind.FIELD).build();
        assertEquals("class", NamePipeline.apply("class", ModelDescriptor.CasingKind.FIELD, d, "Pet.class"));
        assertEquals("class_", NamePipeline.apply("class", ModelDescriptor.CasingKind.FIELD, JAVA, "Pet.class"));
    }

    @Test
    void qualifiesAShadowedBuiltin() {
        assertEquals("java.lang.Object", NamePipeline.apply("object", NamingConvention.PASCAL_CASE, JAVA, "object"));
    }

    @Test
    void replacesCharactersTheLanguageCannotUse() {
        String name = NamePipeline.apply("active$now", NamingConvention.UPPER_SNAKE_CASE, JAVA, "S.a$now");
        assertTrue(name.matches("[A-Z_]+"), name);
    }

    @Test
    void truncatesALongNameWithAStableHashOfItsKey() {
        String raw = new String(new char[300]).replace('\0', 'a');
        String name = NamePipeline.apply(raw, NamingConvention.PASCAL_CASE, JAVA, "Owner.key");
        assertEquals(255, name.length());
        assertEquals("A" + new String(new char[245]).replace('\0', 'a') + "_d3ab5529", name);
    }

    @Test
    void sameKeyGivesSameNameOnEveryRun() {
        String raw = new String(new char[300]).replace('\0', 'b');
        assertEquals(NamePipeline.apply(raw, NamingConvention.PASCAL_CASE, JAVA, "K"),
                NamePipeline.apply(raw, NamingConvention.PASCAL_CASE, JAVA, "K"));
    }

    @Test
    void collisionsGetTheNextNumberInCanonicalOrder() {
        Map<String, String> candidates = new LinkedHashMap<>();
        candidates.put("c", "Status");
        candidates.put("a", "Status");
        candidates.put("b", "Status");
        Map<String, String> resolved = NamePipeline.resolveCollisions(candidates, JAVA, false);
        assertEquals("Status", resolved.get("a"));
        assertEquals("Status2", resolved.get("b"));
        assertEquals("Status3", resolved.get("c"));
    }

    @Test
    void declaredOrderDecidesTheNumberPastTheTenthCollidingSibling() {
        List<String> out = NamePipeline.resolveInOrder(Collections.nCopies(12, "Status"), JAVA, false);
        assertEquals("Status", out.get(0));
        assertEquals("Status2", out.get(1));
        assertEquals("Status11", out.get(10));
        assertEquals("Status12", out.get(11));
    }

    @Test
    void fileCollisionsIgnoreCaseWhenFilesAreCaseInsensitive() {
        Map<String, String> candidates = new LinkedHashMap<>();
        candidates.put("a", "Pet");
        candidates.put("b", "pet");
        assertEquals("pet2", NamePipeline.resolveCollisions(candidates, JAVA, true).get("b"));
    }

    @Test
    void noCollisionKeepsEveryName() {
        assertEquals(Collections.singletonMap("a", "Pet"),
                NamePipeline.resolveCollisions(Collections.singletonMap("a", "Pet"), JAVA, false));
    }

    @Test
    void aKindWithItsOwnReservedWordsUsesThemAndItsOwnEscape() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .reservedFor(ModelDescriptor.CasingKind.ENUM_MEMBER, java.util.Set.of("TRUE"),
                        ModelDescriptor.EscapeRule.SUFFIX, "_")
                .build();
        assertEquals("TRUE_", NamePipeline.escapeReserved("TRUE", ModelDescriptor.CasingKind.ENUM_MEMBER, d));
        assertEquals("CLASS", NamePipeline.escapeReserved("CLASS", ModelDescriptor.CasingKind.ENUM_MEMBER, d));
    }

    @Test
    void aKindWithoutItsOwnReservedWordsUsesTheLanguageWideOnes() {
        assertEquals("class_", NamePipeline.escapeReserved("class", ModelDescriptor.CasingKind.FIELD, JAVA));
        assertEquals("name", NamePipeline.escapeReserved("name", ModelDescriptor.CasingKind.FIELD, JAVA));
    }

    @Test
    void aKindWithItsOwnReservedWordsEscapesWithItsOwnRule() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .reservedFor(ModelDescriptor.CasingKind.FIELD, java.util.Set.of("send"),
                        ModelDescriptor.EscapeRule.PREFIX, "_")
                .build();
        assertEquals("_send", NamePipeline.apply("send", ModelDescriptor.CasingKind.FIELD, d, "Pet.send"));
        assertEquals("class", NamePipeline.apply("class", ModelDescriptor.CasingKind.FIELD, d, "Pet.class"));
    }
}

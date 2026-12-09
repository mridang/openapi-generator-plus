package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaWithoutCapabilities;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class ModelDecisionsTest {

    private static Map<String, Schema<?>> props(Object... kv) {
        Map<String, Schema<?>> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], (Schema<?>) kv[i + 1]);
        }
        return m;
    }

    private static ModelGraph resolved(Map<String, Schema<?>> c) {
        return ModelResolver.resolve(c);
    }

    @Test
    void typeNamesFollowTheTypeCasing() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("pet_store", object(props("id", string(null))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), java());
        assertEquals("PetStore", d.typeName(ModelId.of("pet_store")));
    }

    @Test
    void aTypeNamedLikeACoreTypeTakesTheClashPrefix() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Error", object(props("id", string(null))));
        c.put("Pet", object(props("id", string(null))));
        ModelDescriptor d = javaBuilder().shadowedBuiltin("Error", "ModelError").build();
        ModelDecisions decisions = ModelDecisions.decide(resolved(c), d);
        assertEquals("ModelError", decisions.typeName(ModelId.of("Error")));
        assertEquals("Pet", decisions.typeName(ModelId.of("Pet")));
    }

    @Test
    void collidingTypeNamesGetTheNextNumberInCanonicalOrder() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("pet_store", object(props("id", string(null))));
        c.put("PetStore", object(props("id", string(null))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), java());
        assertEquals("PetStore", d.typeName(ModelId.of("PetStore")));
        assertEquals("PetStore2", d.typeName(ModelId.of("pet_store")));
    }

    @Test
    void fieldNamesFollowTheFieldCasingAndEscapeReservedWords() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("first_name", string(null), "class", string(null))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), java());
        assertEquals("firstName", d.fieldName(ModelId.of("Pet"), 0));
        assertEquals("class_", d.fieldName(ModelId.of("Pet"), 1));
    }

    @Test
    void memberNamesFollowTheMemberCasing() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Status", enumOf("active", "closed"));
        ModelDecisions d = ModelDecisions.decide(resolved(c), java());
        assertEquals("ACTIVE", d.memberName(ModelId.of("Status"), 0));
        assertEquals("CLOSED", d.memberName(ModelId.of("Status"), 1));
    }

    @Test
    void fileNamesFollowTheFileCasing() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("PetStore", object(props("id", string(null))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), go());
        assertEquals("pet_store", d.fileName(ModelId.of("PetStore")));
    }

    @Test
    void twoModelsThatShareAFieldAreNotBoxedWithoutARecursiveEdge() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Owner", object(props("name", string(null))));
        c.put("Pet", object(props("owner", ref("Owner"))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), go());
        assertFalse(d.boxed(ModelId.of("Pet"), 0));
    }

    @Test
    void fieldCollisionsKeepTheDeclaredOrderPastTheTenthField() {
        String[] wires = {"a", "A", "_a", "a_", "A_", "_A", "a-", "A-", "-a", "a.", "A.", ".a"};
        Map<String, Schema<?>> pet = new LinkedHashMap<>();
        for (String wire : wires) {
            pet.put(wire, string(null));
        }
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(pet));
        ModelDescriptor java = java();
        List<String> bases = new ArrayList<>();
        for (String wire : wires) {
            bases.add(NamePipeline.apply(wire, java.casing(ModelDescriptor.CasingKind.FIELD), java, "Pet." + wire));
        }
        assertTrue(new HashSet<>(bases).size() < wires.length, "the fixture must collide");
        List<String> expected = NamePipeline.resolveInOrder(bases, java, false);
        ModelDecisions d = ModelDecisions.decide(resolved(c), java);
        for (int i = 0; i < wires.length; i++) {
            assertEquals(expected.get(i), d.fieldName(ModelId.of("Pet"), i), "field " + i);
        }
    }

    @Test
    void aCycleThroughAUnionIsBoxedOnTheFieldAndTheVariant() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("A", object(props("u", ref("U"))));
        c.put("B", object(props("x", string(null))));
        c.put("U", oneOf(null, ref("A"), ref("B")));
        ModelDecisions d = ModelDecisions.decide(resolved(c), go());
        assertTrue(d.boxed(ModelId.of("A"), 0));
        assertTrue(d.boxedVariant(ModelId.of("U"), 0));
        assertFalse(d.boxedVariant(ModelId.of("U"), 1));
    }

    @Test
    void mutualRecursionIsBoxedOnBothEdgesUnderIndirection() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("A", object(props("b", ref("B"))));
        c.put("B", object(props("a", ref("A"))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), go());
        assertTrue(d.boxed(ModelId.of("A"), 0));
        assertTrue(d.boxed(ModelId.of("B"), 0));
    }

    @Test
    void selfRecursionIsBoxedUnderIndirection() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Node", object(props("child", ref("Node"))));
        assertTrue(ModelDecisions.decide(resolved(c), go()).boxed(ModelId.of("Node"), 0));
    }

    @Test
    void noEdgeIsBoxedWhenTheLanguageDoesNotBox() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Node", object(props("child", ref("Node"))));
        assertFalse(ModelDecisions.decide(resolved(c), java()).boxed(ModelId.of("Node"), 0));
    }

    @Test
    void recursionThroughAListIsNotBoxed() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Node", object(props("children", array(
                ref("Node")))));
        assertFalse(ModelDecisions.decide(resolved(c), go()).boxed(ModelId.of("Node"), 0));
    }

    @Test
    void equalityHoldsOnACycleThatNothingBreaks() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("A", object(props("b", ref("B"))));
        c.put("B", object(props("a", ref("A"))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), go());
        assertTrue(d.equatable(ModelId.of("A")));
        assertTrue(d.equatable(ModelId.of("B")));
    }

    @Test
    void noModelDerivesEqualityWhenTheLanguageCannot() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("name", string(null))));
        assertFalse(ModelDecisions.decide(resolved(c), javaWithoutCapabilities()).equatable(ModelId.of("Pet")));
    }

    @Test
    void noModelHashesWhenTheLanguageCannotHash() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("age", primitive("integer", "int32"))));
        assertFalse(ModelDecisions.decide(resolved(c), go()).hashable(ModelId.of("Pet")));
    }

    @Test
    void anInlineEnumIsNamedForItsOwnerItsFieldAndTheSuffixWhereTheLanguageSuffixesThem() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("status", enumOf("on", "off"), "modes", array(enumOf("a", "b")))));
        ModelGraph g = ModelResolver.resolve(c);
        ModelDecisions suffixed = ModelDecisions.decide(g, io.github.mridang.codegen.generators.helpers.ModelFixtures
                .javaBuilder().inlineEnumTypeSuffix("Enum").build());
        assertEquals("PetStatusEnum", suffixed.typeName(ModelId.of("Pet#status")));
        assertEquals("PetModesEnum", suffixed.typeName(ModelId.of("Pet#modesItem")));
        assertEquals("Pet_status", ModelDecisions.decide(g, java()).typeName(ModelId.of("Pet#status")));
    }
}

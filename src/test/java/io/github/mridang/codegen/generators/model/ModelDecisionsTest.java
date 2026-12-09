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
import java.util.Set;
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
    void collidingTypeNamesGetTheNextNumberInDeclaredOrder() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("pet_store", object(props("id", string(null))));
        c.put("PetStore", object(props("id", string(null))));
        ModelDecisions d = ModelDecisions.decide(ModelResolver.resolve(c), java());
        assertEquals("PetStore", d.typeName(ModelId.of("pet_store")));
        assertEquals("PetStore2", d.typeName(ModelId.of("PetStore")));
    }

    @Test
    void typeNamesThatDifferOnlyInCaseAreNumbered() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("status", object(props("id", string(null))));
        c.put("STATUS", object(props("id", string(null))));
        c.put("Status", object(props("id", string(null))));
        ModelDecisions d = ModelDecisions.decide(ModelResolver.resolve(c), java());
        assertEquals("Status", d.typeName(ModelId.of("status")));
        assertEquals("STATUS2", d.typeName(ModelId.of("STATUS")));
        assertEquals("Status3", d.typeName(ModelId.of("Status")));
    }

    @Test
    void typeNamedLikeARuntimeTypeOfTheRunTakesTheClashSuffix() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Configuration", object(props("id", string(null))));
        PipelineInput input = new PipelineInput(s -> s, Map.of(), Set.of("Configuration"));
        ModelDecisions d = ModelDecisions.decide(ModelResolver.resolve(c), java(), input);
        assertEquals("ConfigurationModel", d.typeName(ModelId.of("Configuration")));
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
    void fieldNamesThatDifferOnlyInCaseAreNumberedInDeclaredOrder() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("name", string(null), "Name", string(null))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), java());
        assertEquals("name", d.fieldName(ModelId.of("Pet"), 0));
        assertEquals("name2", d.fieldName(ModelId.of("Pet"), 1));
    }

    @Test
    void aFieldInheritedFromARefMemberIsNumberedAgainstTheAllOfNames() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Key", object(props("object", string(null), "all_of_0", string(null))));
        Schema<Object> child = new Schema<>();
        child.setAllOf(java.util.Arrays.asList(io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Key"),
                object(props("key", string(null), "value", string(null)))));
        c.put("KeyCreated", child);
        ModelDecisions d = ModelDecisions.decide(resolved(c), java());
        assertEquals("object2", d.fieldName(ModelId.of("KeyCreated"), 0));
        assertEquals("allOf02", d.fieldName(ModelId.of("KeyCreated"), 1));
        assertEquals("key", d.fieldName(ModelId.of("KeyCreated"), 2));
        assertEquals("object", d.fieldName(ModelId.of("Key"), 0));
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
        for (PipelineInput input : new PipelineInput[] {PipelineInput.DEFAULT,
                new PipelineInput(w -> w.replaceAll("\\W", ""), Map.of(), Set.of())}) {
            List<String> bases = new ArrayList<>();
            for (String wire : wires) {
                bases.add(NamePipeline.fieldName(wire, java, input));
            }
            assertTrue(new HashSet<>(bases).size() < wires.length, "the fixture must collide");
            List<String> expected = NamePipeline.resolveInOrder(bases, java, true);
            ModelDecisions d = ModelDecisions.decide(resolved(c), java, input);
            for (int i = 0; i < wires.length; i++) {
                assertEquals(expected.get(i), d.fieldName(ModelId.of("Pet"), i), "field " + i);
            }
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
    void aUnionThatHoldsItsVariantBehindAnIndirectionBreaksTheCycleItself() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("A", object(props("u", ref("U"))));
        c.put("B", object(props("x", string(null))));
        c.put("U", oneOf(null, ref("A"), ref("B")));
        ModelDecisions d = ModelDecisions.decide(resolved(c),
                io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR);
        assertFalse(d.boxed(ModelId.of("A"), 0));
        assertFalse(d.boxedVariant(ModelId.of("U"), 0));
    }

    @Test
    void aFieldNamedLikeAMethodOfItsStructTakesTheNextNumber() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("string", string(null), "id", string(null))));
        ModelDecisions d = ModelDecisions.decide(resolved(c),
                io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR);
        assertEquals("String2", d.fieldName(ModelId.of("Pet"), 0));
        assertEquals("Id", d.fieldName(ModelId.of("Pet"), 1));
    }

    @Test
    void aFlatCompositionKeepsTheNameOfAFieldItTakesFromAMember() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Key", object(props("object", string(null))));
        Schema<Object> child = new Schema<>();
        child.setAllOf(java.util.Arrays.asList(ref("Key"), object(props("key", string(null)))));
        c.put("KeyCreated", child);
        ModelDecisions d = ModelDecisions.decide(resolved(c),
                io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR);
        assertEquals("Object", d.fieldName(ModelId.of("KeyCreated"), 0));
    }

    @Test
    void aVariantThatIsNotAModelIsNamedAfterItsTypeWhereTheLanguageNamesThemSo() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("id", string(null))));
        c.put("U", oneOf(null, string(null), array(ref("Pet")), ref("Pet")));
        ModelDecisions d = ModelDecisions.decide(resolved(c),
                io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR);
        assertEquals("String", d.variantName(ModelId.of("U"), 0));
        assertEquals("PetSlice", d.variantName(ModelId.of("U"), 1));
        assertEquals("Pet", d.variantName(ModelId.of("U"), 2));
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

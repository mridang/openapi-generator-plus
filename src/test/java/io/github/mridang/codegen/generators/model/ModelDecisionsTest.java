package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.goBuilder;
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
import io.github.mridang.codegen.generators.files.GenerationPool;
import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.io.IOException;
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
    void collidingTypeNamesGetTheNextNumberInKeyOrder() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("pet_store", object(props("id", string(null))));
        c.put("PetStore", object(props("id", string(null))));
        ModelDecisions d = ModelDecisions.decide(ModelResolver.resolve(c), java());
        assertEquals("PetStore2", d.typeName(ModelId.of("pet_store")));
        assertEquals("PetStore", d.typeName(ModelId.of("PetStore")));
    }

    @Test
    void typeNamesThatDifferOnlyInCaseAreNumbered() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("status", object(props("id", string(null))));
        c.put("STATUS", object(props("id", string(null))));
        c.put("Status", object(props("id", string(null))));
        ModelDecisions d = ModelDecisions.decide(ModelResolver.resolve(c), java());
        assertEquals("Status3", d.typeName(ModelId.of("status")));
        assertEquals("STATUS", d.typeName(ModelId.of("STATUS")));
        assertEquals("Status2", d.typeName(ModelId.of("Status")));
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
    void anInlineEnumOfAFieldThatStartsWithASymbolIsNamedFromItsFirstLetter() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("$template", enumOf("on", "off"), "__links", enumOf("a", "b"))));
        ModelGraph g = resolved(c);
        ModelDescriptor nesting = javaBuilder().nestsInlineEnums(true).inlineEnumName("{0}Enum").build();
        ModelDecisions nested = ModelDecisions.decide(g, nesting);
        assertEquals("TemplateEnum", nested.typeName(ModelId.of("Pet#$template")));
        assertEquals("LinksEnum", nested.typeName(ModelId.of("Pet#__links")));
        ModelDecisions suffixed = ModelDecisions.decide(g, javaBuilder().inlineEnumTypeSuffix("Enum").build());
        assertEquals("PetTemplateEnum", suffixed.typeName(ModelId.of("Pet#$template")));
        assertEquals("PetLinksEnum", suffixed.typeName(ModelId.of("Pet#__links")));
    }

    @Test
    void anInlineEnumOfAFieldWithPunctuationInItsNameIsCasedAtThePunctuation() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("ui:control", enumOf("input"))));
        ModelDescriptor nesting = javaBuilder().nestsInlineEnums(true).inlineEnumName("{0}Enum").build();
        assertEquals("UiControlEnum", ModelDecisions.decide(resolved(c), nesting).typeName(ModelId.of("Pet#ui:control")));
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
        assertEquals("PetStatus", ModelDecisions.decide(g, java()).typeName(ModelId.of("Pet#status")));
    }

    @Test
    void anInheritedFieldNamedObjectIsNumberedOnlyWhereTheWordIsClaimedByTheAllOfMembers() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Base", object(props("object", string(null))));
        Schema<Object> thing = new Schema<>();
        thing.setAllOf(java.util.Arrays.asList(ref("Base"), object(props("value", string(null)))));
        c.put("Thing", thing);
        ModelGraph g = resolved(c);
        assertEquals("object2", ModelDecisions.decide(g, java()).fieldName(ModelId.of("Thing"), 0));
        assertEquals("object", ModelDecisions.decide(g, javaBuilder().composedNamesDoNotClaimFields().build())
                .fieldName(ModelId.of("Thing"), 0));
    }

    @Test
    void anInlineEnumIsNamedByItsFieldInItsOwnerWhereTheLanguageNestsIt() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("status", enumOf("open", "closed"))));
        c.put("Order", object(props("status", enumOf("placed", "shipped"))));
        ModelDescriptor nesting = javaBuilder().nestsInlineEnums(true).inlineEnumName("{0}Enum").build();
        ModelDecisions d = ModelDecisions.decide(resolved(c), nesting);
        assertEquals(List.of(ModelId.of("Pet"), "StatusEnum", ModelId.of("Order"), "StatusEnum"),
                List.of(d.nestedOwner(ModelId.of("Pet#status")), d.typeName(ModelId.of("Pet#status")),
                        d.nestedOwner(ModelId.of("Order#status")), d.typeName(ModelId.of("Order#status"))));
    }
    @Test
    void aNumberWithNoFormatIsHashedAsTheNumberTypeItIsDeclaredAs() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("weight", primitive("number", null))));
        ModelDescriptor d = goBuilder()
                .scalar(TypeNode.ScalarKind.NUMBER, "float64")
                .unhashable(Set.of(TypeNode.ScalarKind.NUMBER), Set.of())
                .build();
        assertFalse(ModelDecisions.decide(resolved(c), d).hashable(ModelId.of("Pet")));
    }

    @Test
    void anObjectThatRequiresAScalarWithoutAZeroValueHasNoDefault() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        Schema<?> required = object(props("ip", string("ipv4")));
        required.setRequired(List.of("ip"));
        c.put("Address", required);
        c.put("Loose", object(props("ip", string("ipv4"))));
        ModelDecisions d = ModelDecisions.decide(resolved(c), goBuilder()
                .scalarsWithoutZeroValue(Set.of(TypeNode.ScalarKind.IPV4)).build());
        assertFalse(d.defaultable(ModelId.of("Address")));
        assertTrue(d.defaultable(ModelId.of("Loose")));
    }

    @Test
    void aDiscriminatedBaseDeclaredAsAUnionHashesAndDefaultsByItsSubtypes() {
        ObjectModel base = new ObjectModel(ModelId.of("Shape"), null, List.of(), null, null, "kind");
        ObjectModel circle = new ObjectModel(ModelId.of("Circle"), null, List.of(new Model.Field("radius",
                TypeNode.Scalar.of(TypeNode.ScalarKind.FLOAT64, TypeNode.Wire.JSON_NUMBER), Presence.OPTIONAL, null,
                false, false, null)), null, ModelId.of("Shape"), null);
        ModelDescriptor d = javaBuilder()
                .parentForm(ModelDescriptor.ParentForm.UNION)
                .unhashable(Set.of(TypeNode.ScalarKind.FLOAT64), Set.of())
                .build();
        ModelDecisions decisions = ModelDecisions.decide(ModelGraph.of(List.of(base, circle), List.of()), d);
        assertFalse(decisions.hashable(ModelId.of("Shape")));
        assertFalse(decisions.defaultable(ModelId.of("Shape")));
    }

    @Test
    void aSubtypeFieldThatHoldsItsUnionBaseIsBoxed() {
        ObjectModel base = new ObjectModel(ModelId.of("Method"), null, List.of(), null, null, "kind");
        ObjectModel email = new ObjectModel(ModelId.of("Email"), null, List.of(new Model.Field("fallback",
                new TypeNode.Ref(ModelId.of("Method")), Presence.OPTIONAL, null, false, false, null)),
                null, ModelId.of("Method"), null);
        ObjectModel holder = new ObjectModel(ModelId.of("Holder"), null, List.of(new Model.Field("method",
                new TypeNode.Ref(ModelId.of("Method")), Presence.OPTIONAL, null, false, false, null)),
                null, null, null);
        ModelGraph g = ModelGraph.of(List.of(base, email, holder), List.of());
        ModelDecisions union = ModelDecisions.decide(g,
                javaBuilder().boxing(ModelDescriptor.Boxing.INDIRECTION, "Box<{0}>")
                        .parentForm(ModelDescriptor.ParentForm.UNION).build());
        assertTrue(union.boxed(ModelId.of("Email"), 0));
        assertFalse(union.boxed(ModelId.of("Holder"), 0));
        ModelDecisions extending = ModelDecisions.decide(g,
                javaBuilder().boxing(ModelDescriptor.Boxing.INDIRECTION, "Box<{0}>")
                        .parentForm(ModelDescriptor.ParentForm.EXTENDS).build());
        assertFalse(extending.boxed(ModelId.of("Email"), 0));
    }

    @Test
    void aGoUnionEndsARecursiveEdge() {
        UnionModel union = new UnionModel(ModelId.of("Value"), null, java.util.Arrays.asList(
                new Model.Variant("Box", null, new TypeNode.Ref(ModelId.of("Box")))), null);
        ObjectModel box = new ObjectModel(ModelId.of("Box"), null, java.util.Arrays.asList(
                new Model.Field("value", new TypeNode.Ref(ModelId.of("Value")), Presence.REQUIRED, null, false, false, null)), null, null, null);
        ModelGraph g = ModelGraph.of(java.util.Arrays.<Model>asList(union, box), java.util.Collections.<String>emptyList());
        DecidedModel view = java.util.Objects.requireNonNull(ModelRenderer.render(g,
                ModelDecisions.decide(g, io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR), io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR)
                .get(ModelId.of("Box")));
        assertEquals("Value", view.fields().get(0).typeText());
    }

    @Test
    void aPlainNumberVariantOfAGoUnionIsNamedAfterTheFloatNotTheDecimal() {
        TypeNode.Scalar plain = new TypeNode.Scalar(TypeNode.ScalarKind.DECIMAL,
                TypeNode.Origin.UNFORMATTED_NUMBER, TypeNode.Wire.JSON_NUMBER, null);
        ModelGraph g = ModelGraph.of(java.util.Arrays.<Model>asList(
                new UnionModel(ModelId.of("Seconds"), null, java.util.Arrays.asList(
                        new Model.Variant("number", null, plain)), null)),
                java.util.Collections.<String>emptyList());
        assertEquals("Float64", ModelDecisions.decide(g, io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR)
                .variantName(ModelId.of("Seconds"), 0));
    }

    @Test
    void aUnionAliasNameGivesWayToASchemaOfThatName() {
        ModelGraph g = ModelGraph.of(java.util.Arrays.<Model>asList(
                new ObjectModel(ModelId.of("PetType"), null, java.util.Collections.<Model.Field>emptyList(), null, null, null),
                new ObjectModel(ModelId.of("Dog"), null, java.util.Collections.<Model.Field>emptyList(), null, null, null),
                new UnionModel(ModelId.of("Pet"), null, java.util.Arrays.asList(
                        new Model.Variant("Dog", "Dog", new TypeNode.Ref(ModelId.of("Dog")))), null)),
                java.util.Collections.<String>emptyList());
        assertEquals("Type2", ModelDecisions.decide(g, java()).aliasSuffix(ModelId.of("Pet")));
    }

    @Test
    void theNamesDecidedOnThePoolAreTheOnesASerialRunDecides(@TempDir Path dir) throws IOException {
        ModelGraph graph = resolved(ModelFixtures.matrixComponents(dir));
        String serial = GenerationPool.serially(() -> ModelFixtures.describe(ModelDecisions.decide(graph, go())));
        for (int run = 0; run < 3; run++) {
            assertEquals(serial, ModelFixtures.describe(ModelDecisions.decide(graph, go())));
        }
    }
}

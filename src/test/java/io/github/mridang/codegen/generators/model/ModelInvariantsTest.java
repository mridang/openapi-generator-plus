package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaWithoutCapabilities;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import io.github.mridang.codegen.generators.files.GenerationPool;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.io.IOException;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class ModelInvariantsTest {

    private static Model.Field field(String wire, TypeNode type, Presence presence) {
        return new Model.Field(wire, type, presence, null, false, false, null);
    }

    private static ObjectModel object(String key, List<Model.Field> fields) {
        return new ObjectModel(ModelId.of(key), null, fields, null, null, null);
    }

    private static List<String> violations(ModelGraph g, ModelDescriptor d) {
        return ModelInvariants.violations(g, ModelDecisions.decide(g, d), d);
    }

    private static void assertViolation(List<String> found, String prefix) {
        assertTrue(found.stream().anyMatch(v -> v.startsWith(prefix)), "expected " + prefix + " in " + found);
    }

    @Test
    void aResolvedValidGraphHasNoViolations() {
        Map<String, io.swagger.v3.oas.models.media.Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(
                Collections.<String, io.swagger.v3.oas.models.media.Schema<?>>singletonMap("name",
                        io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null)), "name"));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(Collections.emptyList(), violations(g, java()));
    }

    @Test
    void aFieldMayCarryTheNameOfAShadowedBuiltInType() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet",
                Collections.singletonList(field("Decimal", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING,
                        TypeNode.Wire.JSON_STRING), Presence.REQUIRED)))), Collections.emptyList());
        ModelDescriptor d = javaBuilder().shadowedBuiltin("Decimal", "ModelDecimal").build();
        assertEquals(Collections.emptyList(), violations(g, d));
    }

    @Test
    void i1ReportsAReferenceToAnUndeclaredModel() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet",
                Collections.singletonList(field("owner", new TypeNode.Ref(ModelId.of("Owner")), Presence.REQUIRED)))),
                Collections.emptyList());
        assertViolation(violations(g, java()), "I1");
    }

    @Test
    void i4ReportsADefaultOfTheWrongKind() {
        Model.Field f = new Model.Field("age", TypeNode.Scalar.of(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER),
                Presence.REQUIRED, Literal.of(Literal.Kind.STRING, "x"), false, false, null);
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet", Collections.singletonList(f))),
                Collections.emptyList());
        assertViolation(violations(g, java()), "I4");
    }

    @Test
    void i4ReportsAnEnumDefaultThatIsNotAMember() {
        EnumModel en = new EnumModel(ModelId.of("Status"), null, Arrays.asList(new Model.Member("a"),
                new Model.Member("b")), Literal.of(Literal.Kind.STRING, "c"));
        assertViolation(violations(ModelGraph.of(Collections.singletonList(en), Collections.emptyList()), java()),
                "I4");
    }

    @Test
    void i5ReportsEqualityThatTheLanguageCannotExpress() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet", Collections.singletonList(
                field("name", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING),
                        Presence.REQUIRED)))), Collections.emptyList());
        ModelDecisions decided = ModelDecisions.decide(g, go());
        assertViolation(ModelInvariants.violations(g, decided, javaWithoutCapabilities()), "I5");
    }

    @Test
    void i6ReportsARecursiveEdgeThatIsNotBoxedWhenTheLanguageBoxes() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Node",
                Collections.singletonList(field("child", new TypeNode.Ref(ModelId.of("Node")), Presence.REQUIRED)))),
                Collections.emptyList());
        ModelDecisions unboxed = ModelDecisions.decide(g, java());
        assertViolation(ModelInvariants.violations(g, unboxed, go()), "I6");
    }

    @Test
    void i6ReportsACycleThroughAUnionThatIsNotBoxed() {
        ObjectModel a = object("A", Collections.singletonList(
                field("u", new TypeNode.Ref(ModelId.of("U")), Presence.REQUIRED)));
        UnionModel u = new UnionModel(ModelId.of("U"), null, Collections.singletonList(
                new Model.Variant("A", null, new TypeNode.Ref(ModelId.of("A")))), null);
        ModelGraph g = ModelGraph.of(Arrays.asList(a, u), Collections.emptyList());
        assertViolation(ModelInvariants.violations(g, ModelDecisions.decide(g, java()), go()), "I6");
    }

    @Test
    void i7ReportsAParentCycle() {
        ObjectModel a = new ObjectModel(ModelId.of("A"), null, Collections.<Model.Field>emptyList(), null,
                ModelId.of("B"), "kind");
        ObjectModel b = new ObjectModel(ModelId.of("B"), null, Collections.<Model.Field>emptyList(), null,
                ModelId.of("A"), "kind");
        ModelGraph g = ModelGraph.of(Arrays.asList(a, b), Collections.emptyList());
        assertViolation(violations(g, java()), "I7 A inherits through a cycle");
    }

    @Test
    void i7AllowsAParentThatIsAUnionVariant() {
        ObjectModel base = new ObjectModel(ModelId.of("Base"), null, Collections.<Model.Field>emptyList(), null,
                null, "kind");
        ObjectModel child = new ObjectModel(ModelId.of("Child"), null, Collections.<Model.Field>emptyList(), null,
                ModelId.of("Base"), null);
        UnionModel union = new UnionModel(ModelId.of("U"), null, Collections.singletonList(
                new Model.Variant("Base", null, new TypeNode.Ref(ModelId.of("Base")))), null);
        ModelGraph g = ModelGraph.of(Arrays.asList(base, child, union), Collections.emptyList());
        assertTrue(violations(g, java()).stream().noneMatch(v -> v.startsWith("I7")), violations(g, java()).toString());
    }

    @Test
    void i7ReportsAParentWithoutADiscriminator() {
        ObjectModel base = object("Base", Collections.<Model.Field>emptyList());
        ObjectModel child = new ObjectModel(ModelId.of("Child"), null, Collections.<Model.Field>emptyList(), null,
                ModelId.of("Base"), null);
        ModelGraph g = ModelGraph.of(Arrays.asList(base, child), Collections.emptyList());
        assertViolation(violations(g, java()), "I7");
    }

    @Test
    void i8ReportsAnEnumWithoutMembers() {
        EnumModel en = new EnumModel(ModelId.of("Status"), null, Collections.<Model.Member>emptyList(), null);
        assertViolation(violations(ModelGraph.of(Collections.singletonList(en), Collections.emptyList()), java()),
                "I8");
    }

    @Test
    void i9ReportsAUnionWithoutVariants() {
        UnionModel u = new UnionModel(ModelId.of("Pet"), null, Collections.<Model.Variant>emptyList(), null);
        assertViolation(violations(ModelGraph.of(Collections.singletonList(u), Collections.emptyList()), java()),
                "I9");
    }

    @Test
    void i3ReportsTwoModelsWithTheSameTypeName() {
        ModelGraph g = ModelGraph.of(Arrays.asList(object("A", Collections.<Model.Field>emptyList()),
                object("B", Collections.<Model.Field>emptyList())), Collections.emptyList());
        Map<ModelId, String> types = new HashMap<>();
        types.put(ModelId.of("A"), "Pet");
        types.put(ModelId.of("B"), "Pet");
        Map<ModelId, String> files = new HashMap<>();
        files.put(ModelId.of("A"), "A");
        files.put(ModelId.of("B"), "B");
        ModelDecisions d = new ModelDecisions(types, files, new HashMap<ModelId, List<String>>(),
                new HashMap<ModelId, List<String>>(), new HashMap<ModelId, List<String>>(),
                new HashSet<ModelId>(), new HashSet<ModelId>(), new HashSet<String>());
        assertViolation(ModelInvariants.violations(g, d, java()), "I3");
    }

    @Test
    void i3AllowsOneNestedEnumNameInEachOwnerButNotTwoInOneOwner() {
        EnumModel a = new EnumModel(ModelId.of("A#state"), null, Collections.singletonList(new Model.Member("x")), null);
        EnumModel b = new EnumModel(ModelId.of("B#state"), null, Collections.singletonList(new Model.Member("x")), null);
        EnumModel a2 = new EnumModel(ModelId.of("A#status"), null, Collections.singletonList(new Model.Member("x")), null);
        Map<ModelId, String> files = new HashMap<>();
        Map<ModelId, String> types = new HashMap<>();
        for (EnumModel m : Arrays.asList(a, b, a2)) {
            files.put(m.id(), m.id().key().replace('#', '_'));
            types.put(m.id(), "StateEnum");
        }
        java.util.Set<ModelId> nested = new HashSet<>(Arrays.asList(a.id(), b.id(), a2.id()));
        Map<ModelId, List<String>> members = new HashMap<>();
        for (EnumModel m : Arrays.asList(a, b, a2)) {
            members.put(m.id(), Collections.singletonList("X"));
        }
        ModelGraph owners = ModelGraph.of(Arrays.asList(a, b), Collections.<String>emptyList());
        ModelDecisions across = new ModelDecisions(types, files, new HashMap<ModelId, List<String>>(), members,
                new HashMap<ModelId, List<String>>(), new HashSet<ModelId>(), new HashSet<ModelId>(),
                new HashSet<String>(), nested);
        assertTrue(ModelInvariants.violations(owners, across, java()).stream().noneMatch(v -> v.startsWith("I3")));
        ModelGraph oneOwner = ModelGraph.of(Arrays.asList(a, a2), Collections.<String>emptyList());
        assertViolation(ModelInvariants.violations(oneOwner, across, java()), "I3");
    }

    @Test
    void i2ReportsAReservedTypeName() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet", Collections.<Model.Field>emptyList())),
                Collections.emptyList());
        Map<ModelId, String> types = Collections.singletonMap(ModelId.of("Pet"), "class");
        Map<ModelId, String> files = Collections.singletonMap(ModelId.of("Pet"), "Pet");
        ModelDecisions d = new ModelDecisions(types, files, new HashMap<ModelId, List<String>>(),
                new HashMap<ModelId, List<String>>(), new HashMap<ModelId, List<String>>(),
                new HashSet<ModelId>(), new HashSet<ModelId>(), new HashSet<String>());
        assertViolation(ModelInvariants.violations(g, d, java()), "I2");
    }

    private static List<String> fieldViolations(String fieldName, ModelDescriptor descriptor) {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet", Collections.singletonList(
                field("raw", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING),
                        Presence.REQUIRED)))), Collections.emptyList());
        Map<ModelId, List<String>> fields = Collections.singletonMap(ModelId.of("Pet"),
                Collections.singletonList(fieldName));
        ModelDecisions d = new ModelDecisions(Collections.singletonMap(ModelId.of("Pet"), "Pet"),
                Collections.singletonMap(ModelId.of("Pet"), "Pet"), fields, new HashMap<ModelId, List<String>>(),
                new HashMap<ModelId, List<String>>(), new HashSet<ModelId>(), new HashSet<ModelId>(),
                new HashSet<String>());
        return ModelInvariants.violations(g, d, descriptor);
    }

    @Test
    void i2ReportsAReservedFieldName() {
        assertViolation(fieldViolations("class", java()), "I2");
    }

    @Test
    void i2AcceptsAKeywordFieldWhenTheKindDeclaresItsOwnReservedWords() {
        ModelDescriptor own = ModelFixtures.javaBuilder()
                .reservedFor(ModelDescriptor.CasingKind.FIELD, java.util.Set.of("this")).build();
        assertTrue(fieldViolations("class", own).isEmpty());
        assertViolation(fieldViolations("this", own), "I2");
    }

    @Test
    void checkThrowsWithTheViolations() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet",
                Collections.singletonList(field("owner", new TypeNode.Ref(ModelId.of("Owner")), Presence.REQUIRED)))),
                Collections.emptyList());
        ModelDecisions d = ModelDecisions.decide(g, java());
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> ModelInvariants.check(g, d, java()));
        assertTrue(String.valueOf(e.getMessage()).contains("I1"));
    }

    @Test
    void equalityAndHashingAreNotClaimedWhenTheLanguageHasNoneOfThem() {
        assertEquals(Equality.NONE, javaWithoutCapabilities().equality());
        assertEquals(Hashing.NONE, javaWithoutCapabilities().hashing());
    }

    @Test
    void aFieldNamedLikeAReservedWordIsLegalWhenTheLanguageLeavesFieldsUnescaped() {
        ModelDescriptor d = javaBuilder().unescaped(ModelDescriptor.CasingKind.FIELD).build();
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet",
                Collections.singletonList(field("class", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING,
                        TypeNode.Wire.JSON_STRING), Presence.REQUIRED)))), Collections.emptyList());
        ModelDecisions decisions = ModelDecisions.decide(g, d);
        assertEquals(Collections.<String>emptyList(), ModelInvariants.violations(g, decisions, d));
    }

    @Test
    void i2ChecksAFieldNameAgainstTheFieldKindsOwnReservedWords() {
        ModelGraph g = ModelGraph.of(Collections.singletonList(object("Pet",
                Collections.singletonList(field("class", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING), Presence.REQUIRED)))),
                Collections.emptyList());
        Map<ModelId, String> types = Collections.singletonMap(ModelId.of("Pet"), "Pet");
        Map<ModelId, String> files = Collections.singletonMap(ModelId.of("Pet"), "Pet");
        Map<ModelId, List<String>> fields = new HashMap<>();
        fields.put(ModelId.of("Pet"), Collections.singletonList("class"));
        ModelDecisions d = new ModelDecisions(types, files, fields,
                new HashMap<ModelId, List<String>>(), new HashMap<ModelId, List<String>>(),
                new HashSet<ModelId>(), new HashSet<ModelId>(), new HashSet<String>());
        ModelDescriptor ownFieldWords = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .reservedFor(ModelDescriptor.CasingKind.FIELD, Collections.singleton("send"),
                        ModelDescriptor.EscapeRule.PREFIX, "_")
                .build();
        assertTrue(ModelInvariants.violations(g, d, ownFieldWords).isEmpty());
        assertViolation(ModelInvariants.violations(g, d, java()), "I2");
    }
    @Test
    void aRawIdentifierPrefixIsNotPartOfTheNameThatIsChecked() {
        java.util.Map<String, io.swagger.v3.oas.models.media.Schema<?>> c = new java.util.LinkedHashMap<>();
        c.put("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(
                java.util.Map.of("class", io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null))));
        ModelDescriptor raw = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .escape(ModelDescriptor.EscapeRule.PREFIX, "r#").build();
        assertEquals(Collections.emptyList(), violations(ModelResolver.resolve(c), raw));
    }

    @Test
    void aRecursionThroughAGoUnionNeedsNoBox() {
        UnionModel union = new UnionModel(ModelId.of("Value"), null, java.util.Arrays.asList(
                new Model.Variant("Box", null, new TypeNode.Ref(ModelId.of("Box")))), null);
        ObjectModel box = new ObjectModel(ModelId.of("Box"), null, java.util.Arrays.asList(
                new Model.Field("value", new TypeNode.Ref(ModelId.of("Value")), Presence.REQUIRED, null, false, false, null)), null, null, null);
        ModelGraph g = ModelGraph.of(java.util.Arrays.<Model>asList(union, box),
                java.util.Collections.<String>emptyList());
        assertEquals(java.util.Collections.emptyList(), violations(g, io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR));
    }

    @Test
    void theViolationsFoundOnThePoolAreTheOnesASerialRunFindsInTheSameOrder(@TempDir Path dir) throws IOException {
        ModelGraph g = ModelResolver.resolve(ModelFixtures.matrixComponents(dir));
        // Names decided for one language break the rules of another, so many models have a violation to report.
        ModelDecisions decisions = ModelDecisions.decide(g, java());
        ModelDescriptor strict = javaBuilder().maxLength(16).build();
        List<String> serial = GenerationPool.serially(() -> ModelInvariants.violations(g, decisions, strict));
        assertTrue(serial.size() > 1000, "violations: " + serial.size());
        for (int run = 0; run < 3; run++) {
            assertEquals(serial, ModelInvariants.violations(g, decisions, strict));
        }
    }
}

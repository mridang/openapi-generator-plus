package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import java.util.Map;
import io.swagger.v3.oas.models.media.Schema;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.DecidedModel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class GoModelDescriptorTest {

    private static final ModelDescriptor GO = GoModelDescriptor.DESCRIPTOR;

    @Test
    void theReservedWordSetsAreReadOnly() {
        assertThrows(UnsupportedOperationException.class, () -> GoModelDescriptor.RESERVED.add("extra"));
        assertThrows(UnsupportedOperationException.class, () -> GoModelDescriptor.RESERVED_TYPE_NAMES.add("extra"));
        assertThrows(UnsupportedOperationException.class, () -> GoModelDescriptor.FIELD_RESERVED.add("extra"));
    }

    @Test
    void theKeywordsAndPredeclaredIdentifiersAreReserved() {
        assertTrue(GO.reserved().containsAll(java.util.Set.of("type", "func", "map", "string", "error", "any")));
    }

    @Test
    void errorIsNotReservedForAModelName() {
        assertFalse(GO.reserved(CasingKind.TYPE).contains("error"));
    }

    @Test
    void everyOtherWordIsReservedForAModelName() {
        assertEquals(GO.reserved().size() - 1, GO.reserved(CasingKind.TYPE).size());
        assertTrue(GO.reserved(CasingKind.TYPE).contains("string"));
    }

    @Test
    void aFieldIsPascalCase() {
        assertEquals("PetName", NamePipeline.apply("pet_name", CasingKind.FIELD, GO, "Pet.pet_name"));
    }

    @Test
    void aFieldNamedLikeAModelMethodTakesAUnderscoreSuffix() {
        assertEquals("String_", NamePipeline.apply("string", CasingKind.FIELD, GO, "Pet.string"));
        assertEquals("Equal_", NamePipeline.apply("equal", CasingKind.FIELD, GO, "Pet.equal"));
    }

    @Test
    void aFieldNamedLikeAnOrdinaryPropertyIsNotSuffixed() {
        assertEquals("Name", NamePipeline.apply("name", CasingKind.FIELD, GO, "Pet.name"));
    }

    @Test
    void anUpperCaseAbbreviationFieldIsKept() {
        assertEquals("HTTP_METHOD", NamePipeline.caseField("HTTP_METHOD", GO));
    }

    @Test
    void anEnumMemberIsPascalCase() {
        assertEquals("PendingReview", NamePipeline.apply("pending_review", CasingKind.ENUM_MEMBER, GO,
                "Status.pending_review"));
    }

    @Test
    void anIntegerEnumMemberIsPascalCase() {
        assertEquals("NumberMinus1", new BetterGoCodegen().toEnumVarName("-1", "int32"));
        assertEquals("Number1Dot5", new BetterGoCodegen().toEnumVarName("1.5", "float64"));
    }

    @Test
    void aReservedWordTakesTheUnderscorePrefix() {
        assertEquals("_type", NamePipeline.escapeReserved("type", GO));
    }

    @Test
    void aFileIsSnakeCase() {
        assertEquals("pet_store", NamePipeline.apply("PetStore", CasingKind.FILE, GO, "PetStore"));
    }

    @Test
    void theScalarsAreTheGoTypes() {
        assertEquals("decimal.Decimal", GO.scalarText(ScalarKind.DECIMAL));
        assertEquals("civil.Date", GO.scalarText(ScalarKind.DATE));
        assertEquals("DateTime", GO.scalarText(ScalarKind.DATE_TIME));
        assertEquals("uuid.UUID", GO.scalarText(ScalarKind.UUID));
        assertEquals("[]byte", GO.scalarText(ScalarKind.BYTES));
    }

    @Test
    void aRecursiveEdgeIsAPointerAndAnOptionalContainerIsAPointerToo() {
        assertEquals("*{0}", GO.boxingPattern());
        assertFalse(GO.nilableContainers());
    }

    @Test
    void anOptionalNullableFieldWithADefaultIsANullableValueAndTheOthersAreUnchanged() {
        assertEquals("Nullable[{0}]", GO.fieldCell(io.github.mridang.codegen.generators.model.Presence.OPTIONAL_NULLABLE,
                true).type());
        assertEquals("*{0}", GO.fieldCell(io.github.mridang.codegen.generators.model.Presence.OPTIONAL_NULLABLE,
                false).type());
        assertEquals("*{0}", GO.fieldCell(io.github.mridang.codegen.generators.model.Presence.REQUIRED_NULLABLE,
                true).type());
    }

    @Test
    void anUnformattedNumberIsAFloat64() {
        assertEquals("float64", GO.scalarText(ScalarKind.NUMBER));
        assertEquals("Set[{0}]", GO.setPattern());
        assertEquals("Enum", GO.inlineEnumTypeSuffix());
        assertEquals("any", GO.freeFormObject());
    }

    @Test
    void aTimeOfDayIsAStringAndADurationIsTheStandardLibraryDuration() {
        assertEquals("string", GO.scalarText(ScalarKind.TIME));
        assertEquals("time.Duration", GO.scalarText(ScalarKind.DURATION));
    }

    @Test
    void anIpAddressAndABinaryFormatAreTypesOfTheirOwn() {
        assertEquals("netip.Addr", GO.scalarText(ScalarKind.IPV4));
        assertEquals("netip.Addr", GO.scalarText(ScalarKind.IPV6));
        assertEquals("[]byte", GO.extraTypes().get("binary"));
        assertEquals("io.Reader", GO.scalarText(ScalarKind.BINARY));
    }

    @Test
    void theContainerTemplatesAndTheEnumRawTypesAreDeclared() {
        assertEquals("[]%2$s", GO.arrayTemplate());
        assertEquals("map[%2$s]%3$s", GO.mapTemplate());
        assertEquals("string", GO.mapKey());
        assertEquals("any", GO.mapDefaultValue());
        assertEquals("int", GO.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.INT32));
        assertEquals(java.util.Set.of("int32", "int64", "float32", "float64"), GO.numericTypes());
    }

    @Test
    void aScalarEnumDefaultIsTheTypedConstant() {
        assertEquals("{0}{1}", GO.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER));
        assertEquals("OrderStatusEnumPlaced", ModelDescriptor.fill("{0}{1}", "OrderStatusEnum", "Placed"));
    }

    private static java.util.List<String> usesOf(Map<String, Schema<?>> components, String name) {
        Map<ModelId, DecidedModel> all = SharedModelGenerator.generate(components, GO).models();
        return GoModelDescriptor.fixedUses(all.get(ModelId.of(name)), all);
    }

    @Test
    void anObjectWithNoRequiredFieldNeedsOnlyTheJsonPackage() {
        assertEquals(java.util.List.of("json.Marshal"),
                usesOf(Map.of("Pet", object(Map.of("name", string(null)))), "Pet"));
    }

    @Test
    void anObjectWithARequiredFieldRefusesAMissingOneWithAnError() {
        assertTrue(usesOf(Map.of("Pet", object(Map.of("name", string(null)), "name")), "Pet")
                .contains("fmt.Errorf"));
    }

    @Test
    void anEnumFormatsItsErrorsAndReadsItsJson() {
        assertEquals(java.util.List.of("json.Marshal", "fmt.Errorf"),
                usesOf(Map.of("Color", enumOf("red", "green")), "Color"));
    }

    /** A constant sits beside the types, so {@code StatusActive} cannot be both a model and a constant (#533). */
    @Test
    void anEnumConstantTakesANameNoTypeAndNoOtherConstantHas() {
        final java.util.Map<String, io.swagger.v3.oas.models.media.Schema<?>> schemas = new java.util.LinkedHashMap<>();
        schemas.put("Status", enumOf("active", "active_value", "a_x", "off"));
        schemas.put("StatusActive", new io.swagger.v3.oas.models.media.ObjectSchema()
                .addProperty("id", new io.swagger.v3.oas.models.media.StringSchema()));
        schemas.put("StatusA", enumOf("x", "y"));
        final io.github.mridang.codegen.generators.model.ModelDecisions decided =
                io.github.mridang.codegen.generators.model.ModelDecisions.decide(
                        io.github.mridang.codegen.generators.model.ModelResolver.resolve(schemas),
                        GoModelDescriptor.DESCRIPTOR);
        assertEquals(
                java.util.List.of("ActiveValue2", "ActiveValue", "AX", "Off"),
                constants(decided, "Status", 4));
        assertEquals(java.util.List.of("XValue", "Y"), constants(decided, "StatusA", 2));
    }

    private static io.swagger.v3.oas.models.media.Schema<?> enumOf(final String... values) {
        final io.swagger.v3.oas.models.media.StringSchema schema = new io.swagger.v3.oas.models.media.StringSchema();
        schema.setEnum(java.util.List.of(values));
        return schema;
    }

    private static java.util.List<String> constants(
            final io.github.mridang.codegen.generators.model.ModelDecisions decided, final String type, final int count) {
        final java.util.List<String> names = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            names.add(decided.memberName(io.github.mridang.codegen.generators.model.ModelId.of(type), i));
        }
        return names;
    }
}

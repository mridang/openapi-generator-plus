package io.github.mridang.codegen.generators.elixir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumMemberSpelling;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldOrder;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MapSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ElixirModelDescriptorTest {

    private static final ModelDescriptor ELIXIR = ElixirModelDescriptor.DESCRIPTOR;

    /** One object, one enum and the containers, resolved and rendered with the Elixir descriptor. */
    private static Map<ModelId, DecidedModel> render() {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        final ObjectSchema owner = new ObjectSchema();
        owner.addProperty("petName", new StringSchema());
        owner.addProperty("end", new IntegerSchema().format("int64"));
        owner.addProperty("tags", new ArraySchema().items(new StringSchema()).uniqueItems(true));
        owner.addProperty("names", new ArraySchema().items(new StringSchema()));
        owner.addProperty("scores", new MapSchema().additionalProperties(new NumberSchema().format("double")));
        owner.addProperty("price", new NumberSchema().format("decimal"));
        owner.addProperty("nickname", new StringSchema().nullable(true));
        owner.addProperty("active", new BooleanSchema());
        owner.setRequired(List.of("petName", "nickname"));
        components.put("pet_owner", owner);
        final StringSchema mode = new StringSchema();
        mode.setEnum(List.of("LOW", "high"));
        components.put("Mode", mode);
        return SharedModelGenerator.generate(components, ELIXIR).models();
    }

    private static DecidedModel model(String key) {
        return java.util.Objects.requireNonNull(render().get(ModelId.of(key)), key);
    }

    private static DecidedModel.Field field(DecidedModel model, String wire) {
        for (DecidedModel.Field f : model.fields()) {
            if (f.wireName().equals(wire)) {
                return f;
            }
        }
        throw new AssertionError("no field " + wire);
    }

    @Test
    void aModuleIsPascalCaseAndItsFileSnakeCase() {
        final DecidedModel owner = model("pet_owner");
        assertEquals("PetOwner", owner.typeName());
        assertEquals("lib/{packageName}/models/pet_owner.ex", owner.path());
    }

    @Test
    void aFieldIsSnakeCaseAndAReservedOneTakesTheUnderscorePrefix() {
        final DecidedModel owner = model("pet_owner");
        assertEquals("pet_name", field(owner, "petName").name());
        assertEquals("_end", field(owner, "end").name());
    }

    @Test
    void theScalarsAndContainersAreElixirTypespecs() {
        final DecidedModel owner = model("pet_owner");
        assertEquals("String.t()", field(owner, "petName").typeText());
        assertEquals("integer() | nil", field(owner, "end").typeText());
        assertEquals("[String.t()] | nil", field(owner, "names").typeText());
        assertEquals("%{String.t() => float()} | nil", field(owner, "scores").typeText());
        assertEquals("Decimal.t() | nil", field(owner, "price").typeText());
        assertEquals("boolean() | nil", field(owner, "active").typeText());
    }

    @Test
    void aRequiredNullableFieldAdmitsNil() {
        final DecidedModel owner = model("pet_owner");
        assertEquals("String.t() | nil", field(owner, "nickname").typeText());
    }

    @Test
    void anEnumMemberIsSnakeCaseWithItsWireValueAsAString() {
        final DecidedModel mode = model("Mode");
        assertEquals("low", mode.members().get(0).name());
        assertEquals("\"LOW\"", mode.members().get(0).literal());
        assertEquals("high", mode.members().get(1).name());
    }

    @Test
    void aDigitLeadingFieldTakesTheLetterN() {
        assertEquals("n2fa", NamePipeline.apply("2fa", CasingKind.FIELD, ELIXIR, "Login.2fa"));
    }

    @Test
    void aReservedWordIsEscapedWithALeadingUnderscore() {
        assertEquals("_do", NamePipeline.escapeReserved("do", ELIXIR));
        assertTrue(ELIXIR.reserved().containsAll(Set.of("end", "fn", "nil", "true", "defmodule")));
    }

    @Test
    void theOtherScalarsAreTheStandardLibraryTypes() {
        assertEquals("Date.t()", ELIXIR.scalarText(ScalarKind.DATE));
        assertEquals("DateTime.t()", ELIXIR.scalarText(ScalarKind.DATE_TIME));
        assertEquals("Time.t()", ELIXIR.scalarText(ScalarKind.TIME));
        assertEquals("Duration.t()", ELIXIR.scalarText(ScalarKind.DURATION));
        assertEquals(":inet.ip4_address()", ELIXIR.scalarText(ScalarKind.IPV4));
        assertEquals(":inet.ip6_address()", ELIXIR.scalarText(ScalarKind.IPV6));
        assertEquals("binary()", ELIXIR.scalarText(ScalarKind.BINARY));
        assertEquals("binary()", ELIXIR.scalarText(ScalarKind.BYTES));
        assertEquals("String.t()", ELIXIR.scalarText(ScalarKind.UUID));
        assertEquals("any()", ELIXIR.scalarText(ScalarKind.ANY));
        assertEquals("map()", ELIXIR.scalarText(ScalarKind.OBJECT));
    }

    @Test
    void theContainerNamesAreTheTypeKeysOfOpenapiGenerator() {
        assertEquals("list", ELIXIR.containerName(Container.LIST));
        assertEquals("MapSet.t()", ELIXIR.containerName(Container.SET));
        assertEquals("map()", ELIXIR.containerName(Container.MAP));
        assertNull(ELIXIR.instantiation(Container.LIST));
        assertEquals("MapSet.t({0})", ELIXIR.setPattern());
    }

    @Test
    void theEnumRawTypesAreTheTypespecsOfTheWireValue() {
        assertEquals("String.t()", ELIXIR.enumRawType(Literal.Kind.STRING));
        assertEquals("integer()", ELIXIR.enumRawType(Literal.Kind.INT32));
        assertEquals("integer()", ELIXIR.enumRawType(Literal.Kind.INT64));
        assertEquals("float()", ELIXIR.enumRawType(Literal.Kind.FLOAT64));
        assertEquals("boolean()", ELIXIR.enumRawType(Literal.Kind.BOOL));
    }

    @Test
    void theDefaultFormsAreElixirTerms() {
        assertEquals("nil", ELIXIR.defaultForm(DefaultForm.NULL));
        assertEquals(":{1}", ELIXIR.defaultForm(DefaultForm.ENUM_MEMBER));
        assertEquals("~D[{0}]", ELIXIR.defaultForm(DefaultForm.DATE));
        assertEquals("MapSet.new([{0}])", ELIXIR.defaultForm(DefaultForm.SET));
        assertEquals("%{{0}}", ELIXIR.defaultForm(DefaultForm.MAP));
        assertEquals("{0} => {1}", ELIXIR.defaultForm(DefaultForm.MAP_ENTRY));
        assertEquals("{3}", ELIXIR.defaultForm(DefaultForm.UNION));
        assertEquals("Decimal.new(\"{0}\")", ELIXIR.literal(Literal.Kind.DECIMAL));
    }

    @Test
    void anEnumModuleReservesAllValuesAndSpellsItsMembersAsLowerCaseAtoms() {
        assertEquals(Set.of("all_values", "ALL_VALUES"), ELIXIR.reservedEnumMembers());
        assertEquals(EnumMemberSpelling.LOWER_CASE, ELIXIR.enumMemberSpelling());
    }

    @Test
    void defaultedFieldsGoLastAndAVariantDefaultsItsDiscriminator() {
        assertEquals(FieldOrder.STRUCT_DEFAULT_LAST, ELIXIR.fieldOrder());
        assertTrue(ELIXIR.discriminatorDefaultOnVariant());
        assertTrue(ELIXIR.inlineEnumDefaults());
    }
}

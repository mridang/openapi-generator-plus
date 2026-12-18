package io.github.mridang.codegen.generators.swift;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class SwiftModelDescriptorTest {

    private static final ModelDescriptor SWIFT = SwiftModelDescriptor.DESCRIPTOR;

    private static Map<ModelId, DecidedModel> generate() {
        Map<String, Schema<?>> pet = new LinkedHashMap<>();
        pet.put("id", primitive("integer", "int64"));
        pet.put("name", string(null));
        pet.put("nick", nullable(string(null)));
        pet.put("tags", array(string(null)));
        pet.put("labels", map(primitive("integer", "int32")));
        pet.put("born", string("date"));
        pet.put("error", ref("Error"));
        pet.put("type", string(null));
        pet.put("class", string(null));
        Map<String, Schema<?>> error = new LinkedHashMap<>();
        error.put("message", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(pet, "name", "nick"));
        components.put("Error", object(error));
        components.put("Status", enumOf("available", "sold"));
        return SharedModelGenerator.generate(components, SWIFT).models();
    }

    @Test
    void fieldsPrintSwiftTypesWithTheOptionalMark() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("Int64?", pet.fields().get(0).typeText());
        assertEquals("String", pet.fields().get(1).typeText());
        assertEquals("String?", pet.fields().get(2).typeText());
        assertEquals("[String]?", pet.fields().get(3).typeText());
        assertEquals("[String: Int]?", pet.fields().get(4).typeText());
        assertEquals("DateComponents?", pet.fields().get(5).typeText());
    }

    @Test
    void aModelNamedErrorOrResultTakesTheModelPrefix() {
        Map<ModelId, DecidedModel> models = generate();
        assertEquals("ModelError", models.get(ModelId.of("Error")).typeName());
        assertEquals("ModelError?", models.get(ModelId.of("Pet")).fields().get(6).typeText());
        assertEquals("ModelResult", SWIFT.shadowedBuiltins().get("Result"));
    }

    @Test
    void aPropertyNamedTypeIsKeptAndAnotherKeywordTakesTheUnderscore() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("type", pet.fields().get(7).name());
        assertEquals("_class", pet.fields().get(8).name());
        assertFalse(SWIFT.reserved(CasingKind.FIELD).contains("type"));
        assertTrue(SWIFT.reserved(CasingKind.FIELD).contains("class"));
        assertTrue(SWIFT.reserved(CasingKind.TYPE).contains("type"));
        assertEquals("type", NamePipeline.apply("type", CasingKind.FIELD, SWIFT, "Pet#type"));
    }

    @Test
    void anEnumMemberIsLowerCamelAndANumericOneIsLowercasedFirst() {
        DecidedModel status = generate().get(ModelId.of("Status"));
        assertEquals("available", status.members().get(0).name());
        assertEquals("\"available\"", status.members().get(0).literal());
        assertTrue(SWIFT.casesNumericMembers());
        assertTrue(SWIFT.reservedEnumMembers().contains("description"));
    }

    @Test
    void aDecimalNumberIsTheExactDecimalAndABareNumberADouble() {
        assertEquals(ScalarKind.DECIMAL, SWIFT.formatScalar("number", "decimal"));
        assertEquals("ExactDecimal", SWIFT.scalarText(ScalarKind.DECIMAL));
        assertEquals("Double", SWIFT.scalarText(ScalarKind.NUMBER));
        assertEquals(null, SWIFT.formatScalar("string", "decimal"));
    }

    @Test
    void aBooleanEnumHasNoRawTypeAndAnIntegerEnumIsInt() {
        assertEquals("", SWIFT.enumRawType(Literal.Kind.BOOL));
        assertEquals("Int", SWIFT.enumRawType(Literal.Kind.INT64));
        assertEquals(null, SWIFT.enumRawType(Literal.Kind.INT32));
        assertEquals(null, SWIFT.enumRawType(Literal.Kind.STRING));
    }

    @Test
    void aUniqueItemsFieldIsASetAndAMapWithoutValuesHoldsAnyCodable() {
        assertEquals("Set<{0}>", SWIFT.uniqueItemsField());
        assertEquals("AnyCodable", SWIFT.scalarText(ScalarKind.ANY));
    }

    @Test
    void theBuiltinRangeIsQualifiedByItsModule() {
        assertEquals("Swift.Range", SWIFT.qualifiedBuiltins().get("Range"));
    }

    @Test
    void theBuiltinTaskIsQualifiedByItsModule() {
        assertEquals("_Concurrency.Task", SWIFT.qualifiedBuiltins().get("Task"));
        assertTrue(SWIFT.suffixedTypeNames().contains("Duration"));
        assertTrue(SWIFT.suffixedTypeNames().containsAll(java.util.List.of("Int32", "Int64", "UInt8")));
        assertFalse(SWIFT.memberMayShareTypeName());
    }

    @Test
    void theModelFileIsTheSwiftSourceOfItsName() {
        assertEquals("Sources/{packageName}/Models/Pet.swift", generate().get(ModelId.of("Pet")).path());
    }

    @Test
    void aCamelCaseObserverKeywordIsAReservedFieldName() {
        assertTrue(SwiftModelDescriptor.DESCRIPTOR
                .reserved(CasingKind.FIELD)
                .contains("didSet"));
    }
}

package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.allOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class OperationTypesTest {

    private static Map<String, Schema<?>> components() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Item", object(Collections.<String, Schema<?>>singletonMap("total", string(null))));
        c.put("common_identifier", string(null));
        // A description beside the reference makes the alias an allOf of the reference.
        c.put("account_identifier", allOf(ref("common_identifier")));
        c.put("observatory_region", enumOf("asia-east1", "us-central1"));
        c.put("Repos_getStatsResponse1", array(ref("Item")));
        c.put("Repos_getStatsResponse2", map(string(null)));
        c.put("Repos_getStatsResponse",
                oneOf(null, ref("Repos_getStatsResponse1"), ref("Repos_getStatsResponse2")));
        return c;
    }

    private static OperationTypes of(ModelDescriptor descriptor) {
        return new OperationTypes(SharedModelGenerator.generate(components(), descriptor));
    }

    @Test
    void aTypeThatHoldsBinaryContentIsLeftToALanguageThatStreamsIt() {
        OperationTypes types = of(java());
        Schema<?> upload = string("binary");
        assertNull(types.printedType(upload, false, true));
        assertNull(types.printedType(array(upload), false, true));
        assertNull(types.printedType(map(upload), false, true));
        assertEquals("byte[]", types.printedType(upload, false, false));
        assertEquals("String", types.printedType(string(null), false, true));
    }

    @Test
    void aParameterNamesAReferencedModelByItsBareNameAndPrintsAnythingElseAsItsType() {
        OperationTypes types = of(java());
        assertEquals("Item", types.printedParameterType(ref("Item"), false, false));
        assertEquals("String", types.printedParameterType(ref("account_identifier"), false, false));
    }

    @Test
    void aPathParameterThatReferencesAnAliasOfAnAliasPrintsTheScalarItStandsFor() {
        OperationTypes.Resolved r = of(java()).resolve(ref("account_identifier"));
        assertEquals("String", r.text());
        assertTrue(r.ref().models().isEmpty());
        assertTrue(r.diagnostics().isEmpty());
    }

    @Test
    void anEnumReferenceWithADefaultBesideItPrintsTheEnumAndNamesItsModel() {
        Schema<?> parameter = allOf(ref("observatory_region"), withDefault(string(null), "us-central1"));
        OperationTypes.Resolved r = of(java()).resolve(parameter);
        assertEquals("ObservatoryRegion", r.text());
        assertEquals(Set.of(ModelId.of("observatory_region")), r.ref().models());
        assertTrue(r.diagnostics().isEmpty());
    }

    @Test
    void aReferenceToTheSynthesisedSuccessUnionPrintsTheUnion() {
        OperationTypes.Resolved r = of(go()).resolve(ref("Repos_getStatsResponse"));
        assertEquals("ReposGetStatsResponse", r.text());
        assertEquals(Set.of(ModelId.of("Repos_getStatsResponse")), r.ref().models());
    }

    @Test
    void anArrayOfReferencesPrintsTheContainerWithTheDecidedItem() {
        assertEquals("List<Item>", of(java()).resolve(array(ref("Item"))).text());
        assertEquals("Map<String, Item>", of(java()).resolve(map(ref("Item"))).text());
    }

    @Test
    void anInlineEnumPrintsItsBaseScalarAndAnArrayOfThemItsList() {
        OperationTypes types = of(java());
        assertEquals("String", types.resolve(enumOf("available", "sold")).text());
        assertEquals("List<String>", types.resolve(array(enumOf("available", "sold"))).text());
        assertTrue(types.resolve(enumOf("available")).ref().models().isEmpty());
    }

    @Test
    void anInlineSchemaWithItsOwnStructureIsTheGenericTypeWithADiagnosticAndAddsNoModel() {
        Map<String, Schema<?>> properties = Collections.<String, Schema<?>>singletonMap("id", string(null));
        SharedModelGenerator.Result result = SharedModelGenerator.generate(components(), java());
        int declared = result.models().size();
        OperationTypes.Resolved r = new OperationTypes(result).resolve(object(properties));
        assertEquals("Object", r.text());
        assertFalse(r.diagnostics().isEmpty());
        assertEquals(declared, SharedModelGenerator.generate(components(), java()).models().size());
    }

    @Test
    void aReferenceToAMissingComponentIsTheGenericTypeWithADiagnosticAndNeverThrows() {
        OperationTypes.Resolved r = assertDoesNotThrow(() -> of(java()).resolve(ref("Missing")));
        assertEquals("Object", r.text());
        assertFalse(r.diagnostics().isEmpty());
    }

    @Test
    void aResponseHeaderWithAnUnformattedIntegerIsTheInt32OfTheLanguage() {
        OperationTypes types = of(java());
        Schema<?> unformatted = new Schema<>().type("integer");
        assertEquals("Integer", types.resolveHeader(unformatted).text());
        assertEquals("List<Integer>", types.resolveHeader(array(unformatted)).text());
        assertEquals("Long", types.resolve(unformatted).text());
    }

    @Test
    void aResponseHeaderWithADeclaredInt64StaysInt64() {
        assertEquals("Long", of(java()).resolveHeader(new Schema<>().type("integer").format("int64")).text());
    }

    @Test
    void aMissingSchemaIsTheGenericType() {
        assertEquals("Object", of(java()).resolve(null).text());
    }

    @Test
    void theSameSchemaIsDecidedTheSameEveryTime() {
        OperationTypes types = of(java());
        Schema<?> parameter = allOf(ref("observatory_region"), withDefault(string(null), "us-central1"));
        assertEquals(types.resolve(parameter).text(), types.resolve(parameter).text());
        assertEquals("Object", types.resolve(object(Collections.<String, Schema<?>>singletonMap("a", string(null)))).text());
        assertEquals("ObservatoryRegion", types.resolve(parameter).text());
    }
}

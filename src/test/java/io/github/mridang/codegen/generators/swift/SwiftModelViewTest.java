package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

class SwiftModelViewTest {

    private final CodegenModel model = new CodegenModel();
    private final SwiftModelView view = new SwiftModelView(model, text -> "<" + text + ">", text -> "[" + text + "]");

    @Test
    void anUndecidedModelDeclaresNothing() {
        assertEquals(List.of(), view.enumerations());
        assertEquals(List.of(), view.objects());
        assertEquals(List.of(), view.oneOfs());
        assertEquals(List.of(), view.anyOfs());
    }

    @Test
    void theUnionSwitchesOnTheVariantUnlessATupleIsEncoded() {
        assertEquals("_value", view.oneOfSwitchValue());
        assertEquals("_values[0]", view.anyOfSwitchValue());
        assertEquals("", view.anyOfVariantMap());
    }

    @Test
    void aTupleVariantIsDecodedThroughItsBox() {
        assertEquals("let v = try? ObjectSerializer.decodeFromData(rawData, as: Pet.self)",
                SwiftModelView.decodeBinding("Pet", false));
        assertEquals("let v = try? ObjectSerializer.decodeFromData(rawData, as: PairTupleBox.self).value",
                SwiftModelView.decodeBinding("Pair", true));
    }

    @Test
    void theDescriptionIsCommentTextOrTheDefaultSentence() {
        model.classname = "Pet";
        assertEquals("Pet is a model class generated from the OpenAPI schema.", view.docLine());
        model.description = "a pet";
        assertEquals("Pet <a pet>", view.docLine());
    }

    @Test
    void theExternalDocumentationIsOneRow() {
        assertEquals(List.of(), view.externalDocs());
        model.externalDocumentation =
                new io.swagger.v3.oas.models.ExternalDocumentation().url("u").description("d");
        assertEquals(List.of(Map.of("url", "u", "prose", "[d]")), view.externalDocs());
    }

    @Test
    void anUndeclaredInt32IsReadThroughTheBoundedReader() {
        assertEquals("decodeInt32(forKey: key)", SwiftModelView.additionalDecodeCall(true, false, "Int"));
        assertEquals("decodeInt32Nullable(forKey: key)", SwiftModelView.additionalDecodeCall(true, true, "Int?"));
        assertEquals("decode(String.self, forKey: key)", SwiftModelView.additionalDecodeCall(false, false, "String"));
    }

    @Test
    void additionalPropertiesAreUntypedUnlessASchemaTypesThem() {
        assertEquals("AnyCodable", SwiftModelView.additional(true, null).get("type"));
        assertEquals("Int?", SwiftModelView.additional(true, "Int?").get("type"));
    }

    @Test
    void additionalPropertiesFollowTheDeclaredOnes() {
        assertEquals(", ", SwiftModelView.additional(true, null).get("lead"));
        assertEquals("Set(CodingKeys.allCases.map { $0.rawValue })", SwiftModelView.additional(true, null).get("declaredKeySet"));
        assertEquals("", SwiftModelView.additional(false, null).get("lead"));
        assertEquals("Set<String>()", SwiftModelView.additional(false, null).get("declaredKeySet"));
    }

    @Test
    void aBoxedPropertyIsIndirectAndEveryOtherIsALet() {
        assertEquals("@Indirect public private(set) var", SwiftModelView.declaration(true));
        assertEquals("public let", SwiftModelView.declaration(false));
    }

    @Test
    void aClosedModelRefusesUndeclaredKeysAndAnIgnoringOneIgnoresThem() {
        assertEquals("Unknown JSON keys are REJECTED — the schema declares", SwiftModelView.unknownKeyLinesFor(true).get(0));
        assertEquals("Unknown JSON keys are silently ignored — matching the cross-language", SwiftModelView.unknownKeyLinesFor(false).get(0));
    }

    @Test
    void anAdditionalPropertiesInitParameterFollowsTheDeclaredKeysAndTheValueType() {
        assertEquals(", additionalProperties: [String: AnyCodable] = [:]", SwiftModelView.additionalInitParameter(true, null));
        assertEquals("additionalProperties: [String: Int?] = [:]", SwiftModelView.additionalInitParameter(false, "Int?"));
    }
}

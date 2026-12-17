package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.TypeNode;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SuccessResponsesTest {

    @Test
    void anOperationWithOneSuccessSchemaHasNoRows() {
        Map<String, Object> written = write("not recorded");

        assertEquals(false, written.get("hasMultiple2xx"));
        assertEquals(List.of(), written.get("successResponses"));
        assertEquals(List.of(), written.get("successVariants"));
        assertNull(written.get("successUnionType"));
    }

    @Test
    void eachStatusCodeIsARowPointingAtItsVariant() {
        Map<String, Object> written = write(List.of(
                entry("200", "Pet"), entry("201", "Job"), entry("2XX", "Pet")));

        assertEquals(true, written.get("hasMultiple2xx"));
        assertEquals("Union", written.get("successUnionType"));
        assertEquals(
                List.of(
                        row("200", "Pet", false, 0, true, false),
                        row("201", "Job", false, 1, false, false),
                        row("2XX", "Pet", true, 0, false, true)),
                withoutViews(written.get("successResponses")));
    }

    private static List<Map<Object, Object>> withoutViews(@javax.annotation.Nullable Object rows) {
        List<Map<Object, Object>> out = new java.util.ArrayList<>();
        for (Object row : (List<?>) java.util.Objects.requireNonNull(rows)) {
            Map<Object, Object> copy = new java.util.HashMap<>((Map<?, ?>) row);
            copy.remove("decidedRow");
            out.add(copy);
        }
        return out;
    }

    @Test
    void statusCodesOfOneTypeShareAVariant() {
        Map<String, Object> written = write(List.of(
                entry("200", "Pet"), entry("201", "Job"), entry("2XX", "Pet")));

        assertEquals(
                List.of(
                        Map.of("returnType", "Pet", "isModel", true, "models", Set.of(), "statusCodes", List.of("200", "2XX"), "variantName", "PetVariant"),
                        Map.of("returnType", "Job", "isModel", true, "models", Set.of(), "statusCodes", List.of("201"), "variantName", "JobVariant")),
                written.get("successVariants"));
    }

    @Test
    void onlyAReferenceToAModelIsAModelMember() {
        TypeNode model = new TypeNode.Ref(ModelId.of("Pet"));
        assertTrue(new SuccessResponses.Member("Pet", model, Set.of("Pet")).isModel());
        assertFalse(new SuccessResponses.Member("List<Pet>", new TypeNode.ListOf(model, false), Set.of("Pet")).isModel());
        assertFalse(new SuccessResponses.Member("Map<String, Pet>", new TypeNode.MapOf(model), Set.of("Pet")).isModel());
        assertFalse(new SuccessResponses.Member("String",
                TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING), Set.of()).isModel());
    }

    private static Map<String, Object> write(Object recorded) {
        Map<String, Object> decorators = new HashMap<>();
        SuccessResponses.of(
                        recorded,
                        SuccessResponses.Member::printed,
                        types -> types.stream().map(type -> type + "Variant").collect(Collectors.toList()))
                .writeTo(decorators, "Union");
        for (Object row : (List<?>) java.util.Objects.requireNonNull(decorators.get("successResponses"))) {
            ((Map<?, ?>) row).remove("member");
        }
        return decorators;
    }

    private static Map<String, Object> entry(String status, String ref) {
        return Map.of("status", status, "ref", ref);
    }

    private static Map<String, Object> row(
            String status, String type, boolean range, int variant, boolean first, boolean last) {
        return Map.of("statusCode", status, "returnType", type, "isRange", range, "variantIndex", variant,
                "variantName", type + "Variant", "isFirst", first, "isLast", last);
    }
}

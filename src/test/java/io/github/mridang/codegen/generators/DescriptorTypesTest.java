package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class DescriptorTypesTest {

    private static final Set<String> PRIMITIVES = Set.of("String", "Double");

    private static String schemaType(Schema<?> schema, String mapped) {
        return DescriptorTypes.schemaType(schema, mapped, ModelFixtures.java(), PRIMITIVES, n -> "M" + n);
    }

    @Test
    void anUnknownTypeIsNamedSo() {
        assertEquals("UNKNOWN_OPENAPI_TYPE", schemaType(new StringSchema(), null));
    }

    @Test
    void aDecimalNumberIsTheDecimalScalar() {
        NumberSchema s = new NumberSchema();
        s.setFormat("decimal");
        assertEquals("BigDecimal", schemaType(s, "Double"));
    }

    @Test
    void aPrimitiveIsItself() {
        assertEquals("String", schemaType(new StringSchema(), "String"));
    }

    @Test
    @SuppressWarnings("rawtypes")
    void aComposedSchemaKeepsItsType() {
        ComposedSchema s = new ComposedSchema();
        s.setOneOf(List.<Schema>of(new StringSchema()));
        assertEquals("Pet", schemaType(s, "Pet"));
    }

    @Test
    void anyOtherTypeNamesAModel() {
        assertEquals("MPet", schemaType(new Schema<Object>(), "Pet"));
    }
}

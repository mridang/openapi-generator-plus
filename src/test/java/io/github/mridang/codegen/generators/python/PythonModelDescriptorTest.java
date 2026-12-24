package io.github.mridang.codegen.generators.python;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class PythonModelDescriptorTest {

    private static DecidedModel render(Map<String, Schema<?>> components, String id) {
        return SharedModelGenerator.generate(components, PythonModelDescriptor.DESCRIPTOR).models().get(ModelId.of(id));
    }

    /** An object with one property; an object with none is a free-form map, not a model. */
    private static Schema<?> named() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        return object(props);
    }

    private static DecidedModel.Field onlyField(Schema<?> schema, boolean required) {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("value", schema);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", required ? object(props, "value") : object(props));
        components.put("Tag", named());
        components.put("Status", enumOf("active", "closed"));
        return render(components, "Holder").fields().get(0);
    }

    /** Each row is a type, a format (empty for none) and the pydantic type a required field prints. */
    private static final List<String[]> SCALARS = List.of(
            new String[] {"string", "", "StrictStr"},
            new String[] {"string", "date", "CalendarDate"},
            new String[] {"string", "date-time", "OffsetDateTime"},
            new String[] {"string", "uuid", "CanonicalUuid"},
            new String[] {"string", "uri", "UrlStr"},
            new String[] {"string", "byte", "Base64Bytes"},
            new String[] {"integer", "int32", "Int32"},
            new String[] {"integer", "int64", "Int64"},
            new String[] {"number", "float", "LaxFloat"},
            new String[] {"number", "double", "LaxFloat"},
            new String[] {"boolean", "", "StrictBool"});

    @Test
    void aRequiredScalarFieldPrintsItsPydanticType() {
        assertAll(SCALARS.stream().map(row -> () -> assertEquals(row[2],
                onlyField(primitive(row[0], row[1].isEmpty() ? null : row[1]), true).typeText(),
                row[0] + " " + row[1])));
    }

    @Test
    void theTypeOfAnIntegerCarriesItsBoundsInAFieldAndInAContainer() {
        assertAll(
                () -> assertEquals(List.of(), onlyField(primitive("integer", "int32"), true).annotationLines()),
                () -> assertEquals("Int64", onlyField(primitive("integer", "uint32"), true).typeText()),
                () -> assertEquals("Int64", onlyField(primitive("integer", null), true).typeText()),
                () -> assertEquals("List[Int32]",
                        onlyField(array(primitive("integer", "int32")), true).typeText()));
    }

    @Test
    void anOptionalFieldIsOptional() {
        assertEquals("Optional[StrictStr]", onlyField(string(null), false).typeText());
    }

    @Test
    void aRequiredNullableFieldIsOptional() {
        assertEquals("Optional[StrictStr]", onlyField(nullable(string(null)), true).typeText());
    }

    @Test
    void aListOfReferencesIsAList() {
        assertEquals("List[Tag]", onlyField(array(ref("Tag")), true).typeText());
    }

    @Test
    void aMapIsADictWithStringKeys() {
        assertEquals("Dict[str, Int32]", onlyField(map(primitive("integer", "int32")), true).typeText());
    }

    @Test
    void aReservedFieldNameTakesATrailingUnderscore() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("class", string(null));
        props.put("pet_name", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        List<String> names = new ArrayList<>();
        for (DecidedModel.Field f : render(components, "Holder").fields()) {
            names.add(f.name());
        }
        assertEquals(List.of("class_", "pet_name"), names);
    }

    @Test
    void enumMembersAreUpperSnakeStringLiterals() {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("pet_status", enumOf("in-stock", "sold"));
        DecidedModel status = render(components, "pet_status");
        assertEquals("PetStatus", status.typeName());
        assertEquals("pet_status", status.fileName());
        assertEquals("IN_STOCK", status.members().get(0).name());
        assertEquals("'in-stock'", status.members().get(0).literal());
    }

    @Test
    void aBooleanDefaultIsAPythonKeyword() {
        assertEquals("True", onlyField(withDefault(primitive("boolean", null), true), false).defaultText());
    }

    @Test
    void aDecimalDefaultIsBuiltFromItsText() {
        assertEquals("Decimal(\"1.50\")",
                onlyField(withDefault(primitive("number", "decimal"), new java.math.BigDecimal("1.50")), false)
                        .defaultText());
    }

    @Test
    void theFileIsTheSnakeCaseModuleUnderTheModelsPackage() {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("PetOwner", named());
        assertEquals("{packageName}/models/pet_owner.py", render(components, "PetOwner").path());
    }

    @Test
    void aModelImportIsAFromImportOfItsModule() {
        assertEquals("from {package}.{file} import {Name}", PythonModelDescriptor.DESCRIPTOR.modelImport());
    }

    @Test
    void aPackagePrivateAliasIsImportedFromTheTypesModule() {
        assertEquals("from shop._types import OffsetDateTime",
                PythonModelDescriptor.DESCRIPTOR.importFor().get("OffsetDateTime").replace("{base}", "shop"));
    }

    @Test
    void aUniqueItemsListIsASet() {
        assertEquals("Set[{0}]", PythonModelDescriptor.DESCRIPTOR.setPattern());
    }

    @Test
    void aStringEnumMixesInStrAndABooleanEnumIsAPlainEnum() {
        assertEquals(List.of("str, Enum", "int, Enum", "float, Enum", "Enum"), List.of(
                PythonModelDescriptor.DESCRIPTOR.enumClause(io.github.mridang.codegen.generators.model.Literal.Kind.STRING),
                PythonModelDescriptor.DESCRIPTOR.enumClause(io.github.mridang.codegen.generators.model.Literal.Kind.INT64),
                PythonModelDescriptor.DESCRIPTOR.enumClause(io.github.mridang.codegen.generators.model.Literal.Kind.FLOAT64),
                PythonModelDescriptor.DESCRIPTOR.enumClause(io.github.mridang.codegen.generators.model.Literal.Kind.BOOL)));
    }

    @Test
    void aFieldWithALeadingUnderscoreLosesItAndAFieldNamedLikeAPydanticMemberIsEscaped() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("_id", string(null));
        props.put("__typename", string(null));
        props.put("modelConfig", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Doc", object(props));
        List<String> names = new ArrayList<>();
        for (DecidedModel.Field field : render(components, "Doc").fields()) {
            names.add(field.name());
        }
        assertEquals(List.of("id", "typename", "model_config_"), names);
    }
}

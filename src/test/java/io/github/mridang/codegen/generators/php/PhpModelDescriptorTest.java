package io.github.mridang.codegen.generators.php;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.PipelineInput;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class PhpModelDescriptorTest {

    private static final ModelDescriptor PHP = PhpModelDescriptor.DESCRIPTOR;

    private static String name(String raw, CasingKind kind) {
        return NamePipeline.apply(raw, kind, PHP, raw);
    }

    @Test
    void aTypeIsPascalCase() {
        assertEquals("PetStore", name("pet_store", CasingKind.TYPE));
    }

    @Test
    void aTypeNamedLikeAPhpTypeTakesTheModelPrefix() {
        assertEquals("ModelString", name("string", CasingKind.TYPE));
    }

    @Test
    void aTypeNamedLikeAPhpTypeInUpperCaseTakesTheModelPrefix() {
        assertEquals("ModelOBJECT", NamePipeline.freeForbiddenTypeName("OBJECT", PHP));
    }

    @Test
    void errorAndResultKeepTheirNames() {
        assertEquals("Result", name("result", CasingKind.TYPE));
    }

    @Test
    void aTypeNameIsLeftToTheGeneratorSanitiserLikeInEveryOtherLanguage() {
        assertEquals("a[$b]", NamePipeline.sanitizeTypeName("a[$b]", PHP));
    }

    @Test
    void aFieldIsCamelCase() {
        assertEquals("petName", name("pet_name", CasingKind.FIELD));
    }

    @Test
    void aFieldMayBeAKeyword() {
        assertEquals("class", name("class", CasingKind.FIELD));
    }

    @Test
    void aFieldNamedThisTakesATrailingUnderscore() {
        assertEquals("this_", name("this", CasingKind.FIELD));
    }

    @Test
    void anEnumMemberIsUpperSnakeCase() {
        assertEquals("IN_STOCK", name("inStock", CasingKind.ENUM_MEMBER));
    }

    @Test
    void anEnumMemberThatIsAKeywordTakesATrailingUnderscore() {
        assertEquals("class_", NamePipeline.escapeReserved("class", PHP));
    }

    @Test
    void theReservedWordsAreThePhpKeywords() {
        assertEquals(true, PHP.reserved().contains("function"));
    }

    private static DecidedModel holder(Schema<?> field) {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("value", field);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props, "value"));
        return SharedModelGenerator.generate(components, PHP).models().get(ModelId.of("Holder"));
    }

    @Test
    void aListIsADsVectorOfItsItem() {
        assertEquals("\\Ds\\Vector<string>", holder(array(string(null))).fields().get(0).typeText());
    }

    @Test
    void aMapIsADsMapWithStringKeys() {
        assertEquals("\\Ds\\Map<string, int>", holder(map(primitive("integer", "int32"))).fields().get(0).typeText());
    }

    @Test
    void aDateTimeIsADateTime() {
        assertEquals("\\DateTime", holder(string("date-time")).fields().get(0).typeText());
    }

    @Test
    void aModelFileIsUnderLibModels() {
        assertEquals("lib/Models/Holder.php", holder(string(null)).path());
    }

    @Test
    void theTypeMappingIsThePhpTypeTable() {
        Map<String, String> expected = new java.util.HashMap<>();
        for (String t : new String[] {"integer", "long"}) {
            expected.put(t, "int");
        }
        for (String t : new String[] {"float", "double", "number"}) {
            expected.put(t, "float");
        }
        expected.put("decimal", "\\Brick\\Math\\BigDecimal");
        expected.put("boolean", "bool");
        for (String t : new String[] {"string", "byte", "binary", "ByteArray", "URI"}) {
            expected.put(t, "string");
        }
        for (String t : new String[] {"date", "Date", "DateTime"}) {
            expected.put(t, "\\DateTime");
        }
        expected.put("time", "\\DateTimeImmutable");
        expected.put("duration", "\\DateInterval");
        expected.put("UUID", "\\Symfony\\Component\\Uid\\Uuid");
        expected.put("object", "object");
        expected.put("AnyType", "mixed");
        expected.put("array", "\\Ds\\Vector");
        expected.put("list", "\\Ds\\Vector");
        expected.put("set", "\\Ds\\Set");
        expected.put("map", "\\Ds\\Map");
        expected.put("Map", "\\Ds\\Map");
        expected.put("file", "\\SplFileObject");
        expected.put("File", "\\SplFileObject");
        assertEquals(expected, io.github.mridang.codegen.generators.DescriptorTypes.typeMapping(PHP));
    }

    @Test
    void thePrimitivesAreThePhpBuiltInTypes() {
        assertEquals(java.util.Set.of("int", "integer", "float", "string", "bool", "boolean", "object", "array",
                "mixed", "void", "null", "byte", "number", "\\DateTime", "\\DateTimeImmutable", "\\DateInterval",
                "SecretString", "\\Brick\\Math\\BigDecimal", "\\SplFileObject", "\\Symfony\\Component\\Uid\\Uuid",
                "\\Ds\\Vector", "\\Ds\\Set", "\\Ds\\Map"),
                io.github.mridang.codegen.generators.DescriptorTypes.primitives(PHP));
    }

    @Test
    void aModelIsReferencedByItsFullyQualifiedName() {
        assertEquals("\\Acme\\Models\\Pet",
                io.github.mridang.codegen.generators.DescriptorTypes.modelReference("Pet", PHP, "Acme\\Models"));
    }

    @Test
    void aContainerDeclarationIsTheBareCollection() {
        assertEquals(true, PHP.erasesContainerItems());
    }

    @Test
    void theNumericTypesAreIntAndFloat() {
        assertEquals(java.util.Set.of("int", "float"), PHP.numericTypes());
    }

    private static String form(ModelDescriptor.DefaultForm form, String... args) {
        return ModelDescriptor.fill(PHP.defaultForm(form), args);
    }

    @Test
    void aDateDefaultIsMidnightUtc() {
        assertEquals("new \\DateTime('2024-01-02T00:00:00+00:00')", form(ModelDescriptor.DefaultForm.DATE, "2024-01-02"));
    }

    @Test
    void aSetDefaultIsADsSet() {
        assertEquals("new \\Ds\\Set([1, 2])", form(ModelDescriptor.DefaultForm.SET, "1, 2"));
    }

    @Test
    void aMapEntryIsAnArrow() {
        assertEquals("'a' => 1", form(ModelDescriptor.DefaultForm.MAP_ENTRY, "'a'", "1"));
    }

    @Test
    void aModelDefaultUsesNamedArguments() {
        assertEquals("new \\M\\Pet(name: 'x')", form(ModelDescriptor.DefaultForm.MODEL, "\\M\\Pet",
                form(ModelDescriptor.DefaultForm.MODEL_FIELD, "name", "'x'")));
    }

    @Test
    void anEnumDefaultIsAMemberOfTheEnum() {
        assertEquals("\\M\\Status::ON", form(ModelDescriptor.DefaultForm.ENUM_MEMBER, "\\M\\Status", "ON"));
    }

    @Test
    void aUnionDefaultWrapsAStringOrAnInt() {
        assertEquals(java.util.List.of(true, true, false), java.util.List.of(
                io.github.mridang.codegen.generators.DescriptorTypes.wrapsUnionDefault(PHP, "string"),
                io.github.mridang.codegen.generators.DescriptorTypes.wrapsUnionDefault(PHP, "int"),
                io.github.mridang.codegen.generators.DescriptorTypes.wrapsUnionDefault(PHP, "float")));
    }

    @Test
    void aBooleanEnumHasTheBoolRawType() {
        assertEquals("bool", PHP.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.BOOL));
    }

    @Test
    void fieldsKeepTheirDeclaredOrder() {
        assertEquals(ModelDescriptor.FieldOrder.DECLARED, PHP.fieldOrder());
    }

    @Test
    void aSubtypeCarriesAnOptionalDiscriminatorDefault() {
        assertEquals(java.util.List.of(true, true),
                java.util.List.of(PHP.discriminatorOnVariant(), PHP.discriminatorDefaultOptional()));
    }

    @Test
    void aDiscriminatorDefaultIsSingleQuoted() {
        assertEquals("'dog'", form(ModelDescriptor.DefaultForm.DISCRIMINATOR, "dog"));
    }

    @Test
    void anInlineEnumIsNamedByItsOwner() {
        assertEquals(true, PHP.inlineEnumsNamedByOwner());
    }

    private static final PipelineInput ACME = new PipelineInput(w -> w.replaceAll("[^A-Za-z0-9_]", "_"),
            Map.of(), java.util.Set.of(), Map.of("modelPackage", "Acme\\Models"));

    private static Map<String, Schema<?>> components(Object... named) {
        Map<String, Schema<?>> out = new LinkedHashMap<>();
        for (int i = 0; i < named.length; i += 2) {
            out.put((String) named[i], (Schema<?>) named[i + 1]);
        }
        return out;
    }

    private static Schema<?> tag() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("label", string(null));
        return object(props);
    }

    private static DecidedModel model(Map<String, Schema<?>> components, String name) {
        return SharedModelGenerator.generate(components, PHP, ACME).models().get(ModelId.of(name));
    }

    private static DecidedModel.Field only(Schema<?> field, boolean required, Object... more) {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("value", field);
        Map<String, Schema<?>> all = components("Holder", required ? object(props, "value") : object(props));
        for (int i = 0; i < more.length; i += 2) {
            all.put((String) more[i], (Schema<?>) more[i + 1]);
        }
        return model(all, "Holder").fields().get(0);
    }

    @Test
    void aModelIsReferencedByItsQualifiedName() {
        DecidedModel.Field f = only(ref("Tag"), true, "Tag", tag());
        assertEquals("\\Acme\\Models\\Tag", f.propertyType());
    }

    @Test
    void anOptionalDefaultedEnumReferenceStaysNullableAndTakesTheQualifiedMember() {
        DecidedModel.Field f = only(withDefault(ref("Availability"), "on-hold"), false,
                "Availability", enumOf("in-stock", "on-hold"));
        assertEquals("?\\Acme\\Models\\Availability", f.propertyType());
        assertEquals("\\Acme\\Models\\Availability::ON_HOLD", f.defaultText());
    }

    @Test
    void aStringDefaultBesideAReferenceIsSingleQuoted() {
        DecidedModel.Field f = only(withDefault(string(null), "it's"), false);
        assertEquals("'it\\'s'", f.defaultText());
        assertEquals("string", f.propertyType());
    }

    @Test
    void aDefaultAChildAddsToAnInheritedOptionalFieldDoesNotNarrowItsType() {
        Map<String, Schema<?>> baseProps = new LinkedHashMap<>();
        baseProps.put("kind", string(null));
        Schema<?> base = object(baseProps);
        base.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator().propertyName("kind"));
        Schema<?> child = io.github.mridang.codegen.generators.helpers.ModelFixtures.allOf(
                ref("Base"), object(new LinkedHashMap<>()));
        DecidedModel.Field inherited = model(components("Base", base, "Child", child), "Child")
                .fields().get(0).withDefault("'child'");
        assertEquals("?string", inherited.propertyType());
        assertEquals("?string", inherited.parameterType());
        assertEquals("'child'", inherited.defaultText());
    }

    @Test
    void aDefaultOnAFieldTheBaseAlsoDefaultsKeepsTheNonNullableType() {
        Map<String, Schema<?>> baseProps = new LinkedHashMap<>();
        baseProps.put("kind", withDefault(string(null), "base"));
        Schema<?> base = object(baseProps);
        base.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator().propertyName("kind"));
        Schema<?> child = io.github.mridang.codegen.generators.helpers.ModelFixtures.allOf(
                ref("Base"), object(new LinkedHashMap<>()));
        DecidedModel.Field inherited = model(components("Base", base, "Child", child), "Child")
                .fields().get(0).withDefault("'child'");
        assertEquals("string", inherited.propertyType());
    }

    @Test
    void aListWithADefaultIsDeclaredBareAndItsParameterIsNullable() {
        DecidedModel.Field f = only(array(string(null)), false).withDefault("new \\Ds\\Vector(['a'])");
        assertEquals("\\Ds\\Vector", f.propertyType());
        assertEquals("?\\Ds\\Vector", f.parameterType());
        assertEquals("\\Ds\\Vector<string>", f.varDoc());
        assertEquals("\\Ds\\Vector<string>|null", f.paramDoc());
    }

    @Test
    void aRequiredNullableListWithADefaultKeepsANullableProperty() {
        DecidedModel.Field f = only(nullable(array(string(null))), true).withDefault("new \\Ds\\Vector(['a'])");
        assertEquals("?\\Ds\\Vector", f.propertyType());
        assertEquals("\\Ds\\Vector<string>|null", f.varDoc());
    }

    @Test
    void anOptionalListIsNullableAndDocumentedWithNull() {
        DecidedModel.Field f = only(array(string(null)), false);
        assertEquals("?\\Ds\\Vector", f.propertyType());
        assertEquals("\\Ds\\Vector<string>|null", f.varDoc());
        assertEquals(true, f.collection());
        assertEquals(true, f.admitsNull());
    }

    @Test
    void aFreeFormObjectIsNoCollectionAndStaysAnObjectInAList() {
        Schema<?> free = object(new LinkedHashMap<>());
        assertEquals(false, only(free, false).collection());
        assertEquals("\\Ds\\Vector<object>|null", only(array(object(new LinkedHashMap<>())), false).varDoc());
    }

    @Test
    void aUuidDefaultIsAssignedInTheBodyBecauseAParameterDefaultCannotCallAFactory() {
        io.github.mridang.codegen.generators.model.DecidedModel.Field field =
                only(withDefault(string("uuid"), "3f2504e0-4f89-11d3-9a0c-0305e82c3301"), false);
        assertEquals("\\Symfony\\Component\\Uid\\Uuid::fromString('3f2504e0-4f89-11d3-9a0c-0305e82c3301')",
                field.defaultText());
        org.junit.jupiter.api.Assertions.assertTrue(field.assignedInBody());
    }

    @Test
    void aFieldNamedLikeAKeywordIsAParameterNamedAsIsButThisIsEscaped() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("class", string(null));
        props.put("this", string(null));
        DecidedModel holder = model(components("Holder", object(props)), "Holder");
        assertEquals("class", holder.fields().get(0).argName());
        assertEquals("this_", holder.fields().get(1).argName());
    }

    @Test
    void anEnumCaseNamedLikeAKeywordIsEscapedAndTheEmptyCaseIsNot() {
        DecidedModel e = model(components("Flag", enumOf("true", "class", "")), "Flag");
        assertEquals(List.of("TRUE_", "CLASS_", "EMPTY"),
                e.members().stream().map(DecidedModel.Member::name).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void anInlineEnumListIsDocumentedWithTheQualifiedEnum() {
        DecidedModel.Field f = only(array(enumOf("low", "high")), false);
        assertEquals("\\Ds\\Vector<\\Acme\\Models\\HolderValueEnum>|null", f.varDoc());
    }

    @Test
    void aListOfListsOfAnInlineEnumNamesTheEnumAtTheInnermostItem() {
        DecidedModel.Field f = only(array(array(enumOf("a"))), false);
        assertEquals("\\Ds\\Vector<\\Ds\\Vector<\\Acme\\Models\\HolderValueEnum>>|null", f.varDoc());
    }

    @Test
    void anInlineEnumNamedInCapitalsIsNamedLikeAWord() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("STATUS", enumOf("a", "b"));
        DecidedModel status = model(components("Holder", object(props)), "Holder#STATUS");
        assertEquals("HolderStatusEnum", status.typeName());
    }

    @Test
    void aModelVariantIsLabelledByItsTypeAndAnUnformattedNumberIsAFloat() {
        Map<String, Schema<?>> all = components("Tag", tag(),
                "Either", oneOf(null, ref("Tag"), primitive("number", null)));
        DecidedModel either = model(all, "Either");
        assertEquals(List.of("Tag", "Float"),
                either.variants().stream().map(DecidedModel.Variant::label).collect(java.util.stream.Collectors.toList()));
        assertEquals("is_float($value)", either.variants().get(1).test());
    }

    @Test
    void aSecondVariantOfOneTypeIsNumberedFromTwo() {
        Map<String, Schema<?>> all = components(
                "Either", oneOf(null, primitive("number", null).minimum(java.math.BigDecimal.TEN),
                        primitive("number", null), string(null)));
        DecidedModel either = model(all, "Either");
        assertEquals(List.of("Float", "Float2", "String"),
                either.variants().stream().map(DecidedModel.Variant::label).collect(java.util.stream.Collectors.toList()));
        assertEquals("is_float($value)", either.variants().get(1).test());
        assertEquals("float", either.variants().get(1).nativeType());
    }

    @Test
    void aFieldCopyReplacesItsOwnArgumentAndKeepsTheOthers() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("first_name", string(null));
        props.put("age", primitive("integer", "int32"));
        DecidedModel holder = model(components("Holder", object(props, "first_name", "age")), "Holder");
        assertEquals(List.of("firstName: $firstName", "age: $this->age"), holder.fields().get(0).copyArguments());
    }

    @Test
    void theConstructorTakesRequiredFieldsWithoutADefaultFirst() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", withDefault(primitive("integer", "int32"), 1));
        props.put("b", string(null));
        props.put("c", string(null));
        DecidedModel holder = model(components("Holder", object(props, "a", "b")), "Holder");
        assertEquals(List.of("b", "a"),
                holder.requiredFields().stream().map(DecidedModel.Field::name).collect(java.util.stream.Collectors.toList()));
        assertEquals(List.of("c"),
                holder.optionalFields().stream().map(DecidedModel.Field::name).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aDecimalElementOfAListDefaultIsNotWrittenBecauseABigDecimalIsAnObject() {
        assertFalse(PHP.decimalElementDefaults());
    }
}

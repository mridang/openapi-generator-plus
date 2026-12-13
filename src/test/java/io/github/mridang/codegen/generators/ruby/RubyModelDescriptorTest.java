package io.github.mridang.codegen.generators.ruby;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class RubyModelDescriptorTest {

    private static final ModelDescriptor RUBY = RubyModelDescriptor.DESCRIPTOR;

    private static String field(String name) {
        return NamePipeline.escapeReserved(name, CasingKind.FIELD, RUBY);
    }

    private static String member(String name) {
        return NamePipeline.escapeReserved(name, CasingKind.ENUM_MEMBER, RUBY);
    }

    @Test
    void aFieldNamedLikeAKeywordIsPrefixedWithAnUnderscore() {
        assertEquals("_class", field("class"));
        assertEquals("_nil", field("nil"));
    }

    @Test
    void aFieldNamedLikeAKeywordThatIsALegalReaderStaysPlain() {
        assertEquals("and", field("and"));
        assertEquals("or", field("or"));
        assertEquals("not", field("not"));
        assertEquals("return", field("return"));
    }

    @Test
    void aFieldNamedLikeAnInheritedDryStructMemberIsPrefixed() {
        assertEquals("_attributes", field("attributes"));
        assertEquals("_to_h", field("to_h"));
        assertEquals("_method", field("method"));
    }

    @Test
    void aTextMemberEscapesTheSingleQuoteAndWritesAControlCharacterDoubleQuoted() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        Schema<Object> clock = new Schema<>();
        clock.setType("string");
        clock.setEnum(List.<Object>of("o'clock", "a\\b", "line\n", "0000"));
        c.put("Clock", clock);
        DecidedModel d = SharedModelGenerator.generate(c, RUBY).models().get(ModelId.of("Clock"));
        assertEquals("'o\\'clock'", d.members().get(0).literal());
        assertEquals("'a\\\\b'", d.members().get(1).literal());
        assertEquals("\"line\\n\"", d.members().get(2).literal());
        assertEquals("'0000'", d.members().get(3).literal());
        assertEquals("N0000", d.members().get(3).name());
        assertEquals("String", d.rawType());
    }

    @Test
    void aBooleanEnumHasTheRbsBoolRawType() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        Schema<Object> flag = new Schema<>();
        flag.setType("boolean");
        flag.setEnum(List.<Object>of(true, false));
        c.put("Flag", flag);
        assertEquals("bool", SharedModelGenerator.generate(c, RUBY).models().get(ModelId.of("Flag")).rawType());
    }

    @Test
    void anOrdinaryFieldKeepsItsName() {
        assertEquals("name", field("name"));
    }

    @Test
    void anEnumMemberNamedTrueOrFalseTakesATrailingUnderscore() {
        assertEquals("TRUE_", member("TRUE"));
        assertEquals("FALSE_", member("FALSE"));
    }

    @Test
    void anEnumMemberNamedLikeAKeywordStaysPlainBecauseAConstantIsNotAKeyword() {
        assertEquals("CLASS", member("CLASS"));
        assertEquals("END", member("END"));
    }

    @Test
    void theEnumsOwnValuesConstantIsTaken() {
        assertEquals(java.util.Set.of("VALUES"), RUBY.taken(CasingKind.ENUM_MEMBER));
    }

    @Test
    void identifiersAreCasedPerKind() {
        assertEquals("PetStatus", RUBY.casing(CasingKind.TYPE).apply("pet_status"));
        assertEquals("pet_status", RUBY.casing(CasingKind.FIELD).apply("petStatus"));
        assertEquals("PET_STATUS", RUBY.casing(CasingKind.ENUM_MEMBER).apply("petStatus"));
        assertEquals("pet_status", RUBY.casing(CasingKind.FILE).apply("PetStatus"));
    }

    @Test
    void theLibraryTypesAModelFileRequiresAreDeclared() {
        assertEquals(Map.of("BigDecimal", "bigdecimal", "IPAddr", "ipaddr"), RUBY.importFor());
    }

    @Test
    void aModelGraphRendersToRubyTypeText() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        props.put("status", ref("Status"));
        props.put("tags", array(string(null)));
        props.put("labels", map(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props, "name"));
        components.put("Status", enumOf("active", "closed"));

        DecidedModel pet = SharedModelGenerator.generate(components, RUBY).models().get(ModelId.of("Pet"));

        List<String> fields = new ArrayList<>();
        for (DecidedModel.Field f : pet.fields()) {
            fields.add(f.name() + ": " + f.typeText());
        }
        assertEquals(List.of("name: String", "status: Status", "tags: Array<String>",
                "labels: Hash<String, String>"), fields);
        assertEquals("Pet", pet.typeName());
        assertEquals("pet", pet.fileName());
    }

    @Test
    void aNumberWithoutFormatIsABigDecimalAndADoubleIsAFloat() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("price", primitive("number", null));
        props.put("ratio", primitive("number", "double"));
        props.put("tags", uniqueArray(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));

        DecidedModel pet = SharedModelGenerator.generate(components, RUBY).models().get(ModelId.of("Pet"));

        assertEquals("BigDecimal", pet.fields().get(0).typeText());
        assertEquals("Float", pet.fields().get(1).typeText());
        assertEquals("Set<String>", pet.fields().get(2).typeText());
    }

    @Test
    void theGeneratorTypeKeysOutsideTheScalarKindsAreDeclared() {
        assertEquals("IPAddr", RUBY.extraTypes().get("ipv4"));
        assertEquals("Tod::TimeOfDay", RUBY.scalarText(ScalarKind.TIME));
        assertEquals("ISO8601::Duration", RUBY.scalarText(ScalarKind.DURATION));
        assertEquals("File", RUBY.scalarText(ScalarKind.BINARY));
        assertEquals("Set", RUBY.extraTypes().get("set"));
        assertEquals(ModelDescriptor.UppercaseNames.LOWERCASE_FIRST, RUBY.uppercaseNames());
    }

    private static Schema<?> uniqueArray(Schema<?> items) {
        Schema<?> s = array(items);
        s.setUniqueItems(true);
        return s;
    }

    @Test
    void defaultsAreWrittenAsFrozenRubyExpressions() {
        assertEquals("Date.iso8601('{0}').freeze", RUBY.defaultForm(DefaultForm.DATE));
        assertEquals("Time.iso8601('{0}').freeze", RUBY.defaultForm(DefaultForm.DATE_TIME));
        assertEquals("Set[{0}].freeze", RUBY.defaultForm(DefaultForm.SET));
        assertEquals("{0}::{1}", RUBY.defaultForm(DefaultForm.ENUM_MEMBER));
        assertEquals("nil", RUBY.defaultForm(DefaultForm.NULL));
        assertEquals("9_000_000_000", RUBY.groupDigits("9000000000"));
        assertEquals("1234", RUBY.groupDigits("1234"));
        assertEquals("'a\\'b'", RUBY.stringLiteral("a'b"));
        assertEquals("\"a\\nb\"", RUBY.stringLiteral("a\nb"));
    }

    @Test
    void anInlineEnumIsNamedFromItsFieldAndQualifiedByItsModel() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("mode", enumOf("low", "high"));
        props.put("modes", array(enumOf("low", "high")));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Defaults", object(props));

        DecidedModel model = SharedModelGenerator.generate(components, RUBY).models().get(ModelId.of("Defaults"));

        assertEquals("Defaults::ModeEnum", model.fields().get(0).typeText());
        assertEquals("Array<Defaults::ModesEnum>", model.fields().get(1).typeText());
    }

    @Test
    void anEnumDefaultIsTheMemberEvenWhenItsWireValueHoldsADot() {
        Schema<?> object = enumOf("chatkit.thread_item", "other");
        io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault(object, "chatkit.thread_item");
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("object", object);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Item", object(props));

        DecidedModel item = SharedModelGenerator.generate(components, RUBY).models().get(ModelId.of("Item"));

        assertEquals("ObjectEnum::CHATKIT_THREAD_ITEM", item.fields().get(0).defaultText());
    }

    @Test
    void anAddressIsAnIpAddr() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("v4", string("ipv4"));
        props.put("v6", array(string("ipv6")));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Host", object(props));

        DecidedModel host = SharedModelGenerator.generate(components, RUBY).models().get(ModelId.of("Host"));

        assertEquals("IPAddr", host.fields().get(0).typeText());
        assertEquals("Array<IPAddr>", host.fields().get(1).typeText());
    }

    @Test
    void anArrayOfArraysOfAnInlineEnumNamesTheNestedClassAtTheLeaf() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("signers", array(array(enumOf("email"))));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));

        DecidedModel holder = SharedModelGenerator.generate(components, RUBY).models().get(ModelId.of("Holder"));

        assertEquals("Array<Array<Holder::SignersEnum>>", holder.fields().get(0).typeText());
        assertEquals("String", holder.nestedEnums().get(0).rawType());
    }
}

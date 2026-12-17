package io.github.mridang.codegen.generators.ruby;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class RubyModelValuesTest {

    private static final DocText DOC = new DocText(RubyModelDescriptor.DESCRIPTOR);
    private static final RubyModelValues VALUES = new RubyModelValues(DOC);
    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static DecidedModel decided(final Schema<?> schema) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", schema);
        return SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
    }

    private static Map<?, ?> view(final DecidedModel decided, final String description) {
        final CodegenModel model = new CodegenModel();
        model.description = description;
        model.vendorExtensions.put("decided", decided);
        model.vars = new ArrayList<>();
        for (final DecidedModel.Field field : decided.fields()) {
            final CodegenProperty property = new CodegenProperty();
            property.vendorExtensions.put("decided", field);
            model.vars.add(property);
        }
        VALUES.put(model);
        return (Map<?, ?>) model.vendorExtensions.get("rubyM");
    }

    private static Schema<?> pet(final String... required) {
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        props.put("id", string("uuid"));
        return object(props, required);
    }

    @Test
    void aModelWithoutADecidedViewGetsNoValues() {
        final CodegenModel model = new CodegenModel();
        VALUES.put(model);
        assertEquals(false, model.vendorExtensions.containsKey("rubyM"));
    }

    @Test
    void aDescriptionReplacesTheStockSentence() {
        assertEquals(List.of(DOC.comment("A pet")), view(decided(pet()), "A pet").get("descriptions"));
        assertEquals(NO, view(decided(pet()), "A pet").get("undescribed"));
        assertEquals(YES, view(decided(pet()), null).get("undescribed"));
    }

    @Test
    void anEnumerationOpensItsBlockWithItsMembers() {
        final Map<?, ?> view = view(decided(enumOf("open", "closed")), null);
        final Map<?, ?> enumeration = (Map<?, ?>) ((List<?>) view.get("enumerations")).get(0);
        final List<?> members = (List<?>) enumeration.get("members");
        assertEquals(2, members.size());
        assertEquals(", ", ((Map<?, ?>) members.get(0)).get("separator"));
        assertEquals("", ((Map<?, ?>) members.get(1)).get("separator"));
        assertEquals(NO, view.get("classes"));
    }

    @Test
    void anObjectWithFieldsOpensTheClassBlock() {
        final Map<?, ?> view = view(decided(pet()), null);
        assertEquals(YES, view.get("classes"));
        assertEquals(YES, view.get("signatureClasses"));
        assertEquals(NO, view.get("emptyClasses"));
        assertEquals(2, ((List<?>) view.get("attributes")).size());
    }

    @Test
    void anObjectWithoutFieldsOpensTheEmptyClassBlock() {
        final Map<?, ?> view = view(decided(pet()).withFields(List.of()), null);
        assertEquals(NO, view.get("classes"));
    }

    @Test
    void aUuidFieldGetsItsFormat() {
        assertEquals(List.of(Map.of("name", "id", "format", "uuid")), view(decided(pet()), null).get("formats"));
    }

    @Test
    void theFormatsOfAFieldFollowItsShape() {
        final DecidedModel.Field id = decided(pet()).fields().get(1);
        assertEquals(List.of("uuid"), RubyModelValues.formats(id, id.shape()));
        final DecidedModel.Field name = decided(pet()).fields().get(0);
        assertEquals(List.of(), RubyModelValues.formats(name, name.shape()));
    }

    @Test
    void aRequiredFieldIsDeclaredRequired() {
        final Map<String, Object> row = RubyModelValues.field(decided(pet("name")).fields().get(0));
        assertEquals(YES, row.get("requiredTypes"));
        assertEquals(NO, row.get("anyTypes"));
        assertEquals(NO, row.get("optionalTypes"));
        assertEquals(NO, row.get("omittableTypes"));
        assertEquals(NO, row.get("optionalMarks"));
    }

    @Test
    void anOptionalFieldIsOmittable() {
        final Map<String, Object> row = RubyModelValues.field(decided(pet()).fields().get(0));
        assertEquals(YES, row.get("anyTypes"));
        assertEquals(YES, row.get("optionalTypes"));
        assertEquals(YES, row.get("omittableTypes"));
        assertEquals(YES, row.get("optionalMarks"));
    }

    @Test
    void aDeclaredDefaultIsWrittenAsItIsAndAnEmptyOneFromItsVariable() {
        final DecidedModel.Field field = decided(pet()).fields().get(0);
        assertEquals(List.of("'x'"), RubyModelValues.field(field.withDefault("'x'")).get("literalDefaults"));
        final Map<String, Object> empty = RubyModelValues.field(field.withDefault("[]").emptyDefault(true));
        assertEquals(YES, empty.get("storedDefaults"));
        assertEquals(NO, empty.get("literalDefaults"));
    }
}

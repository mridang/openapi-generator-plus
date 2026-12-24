package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel.Equality.Mode;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

class KotlinModelViewsTest {

    private final KotlinModelViews views = new KotlinModelViews(text -> "c:" + text, text -> "l:" + text);

    private Map<String, Object> docs(boolean deprecated, boolean described, boolean linked) {
        final CodegenModel model = new CodegenModel();
        if (described) {
            model.description = "a pet";
        }
        if (linked) {
            model.setExternalDocumentation(new ExternalDocumentation().url("https://example.com").description("more"));
        }
        final Map<String, Object> out = new HashMap<>();
        views.documentation(out, model, deprecated);
        return out;
    }

    @Test
    void aDescriptionAloneIsAOneLineComment() {
        assertEquals(List.of("c:a pet"), docs(false, true, false).get("ktPlainDocs"));
        assertEquals(List.of(), docs(false, true, false).get("ktLinkedDocs"));
    }

    @Test
    void aLinkMakesTheDescriptionABlockComment() {
        final List<?> linked = (List<?>) java.util.Objects.requireNonNull(docs(false, true, true).get("ktLinkedDocs"));
        assertEquals(List.of("c:a pet"), linked);
        assertEquals(List.of(), docs(false, true, true).get("ktPlainDocs"));
        assertEquals(List.of(Map.of("url", "https://example.com", "text", "l:more")), docs(false, true, true).get("ktLinks"));
    }

    @Test
    void aLinkWithoutADescriptionIsNamedByItsClass() {
        assertEquals(List.of(true), docs(false, false, true).get("ktNamedLinkDocs"));
        assertEquals(List.of(), docs(false, false, false).get("ktNamedLinkDocs"));
    }

    @Test
    void aDeprecatedModelTakesTheDeprecatedComment() {
        assertEquals(List.of(true), docs(true, true, false).get("ktDeprecatedDocs"));
        assertEquals(List.of("c:a pet"), docs(true, true, false).get("ktDescribedDeprecatedDocs"));
        assertEquals(List.of(), docs(true, true, false).get("ktPlainDocs"));
        assertEquals(List.of(true), docs(true, false, false).get("ktBareDeprecatedDocs"));
    }

    @Test
    void aPropertyIsComparedByTheModeOfItsTypeAndWhetherItMayBeNull() {
        assertEquals("standard", KotlinModelViews.equalityKey(Mode.DEFAULT, true));
        assertEquals("valueBased", KotlinModelViews.equalityKey(Mode.VALUE_BASED, false));
        assertEquals("contentPresent", KotlinModelViews.equalityKey(Mode.CONTENT, true));
        assertEquals("contentNullable", KotlinModelViews.equalityKey(Mode.CONTENT, false));
        assertEquals("listContentPresent", KotlinModelViews.equalityKey(Mode.LIST_CONTENT, true));
        assertEquals("mapContentNullable", KotlinModelViews.equalityKey(Mode.MAP_CONTENT, false));
        assertEquals("numericPresent", KotlinModelViews.equalityKey(Mode.NUMERIC, true));
        assertEquals("deepNullable", KotlinModelViews.equalityKey(Mode.DEEP, false));
    }

    @Test
    void aPropertyNamedLikeTheParameterOfEqualsIsReadThroughThis() {
        assertEquals("this.", receivers("other"));
        assertEquals("", receivers("name"));
    }

    private String receivers(String name) {
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> properties = new java.util.LinkedHashMap<>();
        properties.put(name, new io.swagger.v3.oas.models.media.StringSchema());
        final io.swagger.v3.oas.models.media.ObjectSchema holder = new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.setProperties(new java.util.LinkedHashMap<>(properties));
        components.put("Holder", holder);
        return (String) java.util.Objects.requireNonNull(views.property(new org.openapitools.codegen.CodegenProperty(),
                java.util.Objects.requireNonNull(io.github.mridang.codegen.generators.model.SharedModelGenerator
                        .generate(components, new BetterKotlinCodegen().modelDescriptor())
                        .models().get(io.github.mridang.codegen.generators.model.ModelId.of("Holder")))
                        .fields().get(0)).get("receiver"));
    }

    @Test
    void aPropertyIsHashedByTheModeOfItsTypeAndWhetherItMayBeNull() {
        assertEquals("plainPresent", KotlinModelViews.hashKey(Mode.DEFAULT, true));
        assertEquals("plainNullable", KotlinModelViews.hashKey(Mode.VALUE_BASED, false));
        assertEquals("contentPresent", KotlinModelViews.hashKey(Mode.CONTENT, true));
        assertEquals("listContentNullable", KotlinModelViews.hashKey(Mode.LIST_CONTENT, false));
        assertEquals("mapContentPresent", KotlinModelViews.hashKey(Mode.MAP_CONTENT, true));
        assertEquals("numericNullable", KotlinModelViews.hashKey(Mode.NUMERIC, false));
        assertEquals("deepPresent", KotlinModelViews.hashKey(Mode.DEEP, true));
    }

    @Test
    void anInheritedPropertyIsDeclaredWithOverride() {
        assertEquals("override ", KotlinModelViews.overrideKeyword(true));
        assertEquals("", KotlinModelViews.overrideKeyword(false));
    }

    @Test
    void aPropertyWithADefaultIsInitialisedWithIt() {
        assertEquals(" = 3", KotlinModelViews.initializer("3", true));
        assertEquals(" = 3", KotlinModelViews.initializer("3", false));
        assertEquals(" = ", KotlinModelViews.initializer("", false));
    }

    @Test
    void anOptionalPropertyWithNoDefaultIsInitialisedWithNull() {
        assertEquals(" = null", KotlinModelViews.initializer(null, false));
    }

    @Test
    void aRequiredPropertyWithNoDefaultHasNoInitialiser() {
        assertEquals("", KotlinModelViews.initializer(null, true));
    }

    @Test
    void aRedactedPropertyIsMaskedInTheStringFormAndAnUnsetOneIsNull() {
        assertEquals("maskForToString(token)", KotlinModelViews.valueText(true, "token"));
    }

    @Test
    void aPropertyThatIsNotRedactedIsRenderedInTheStringForm() {
        assertEquals("renderForToString(name)", KotlinModelViews.valueText(false, "name"));
    }

    @Test
    void anExampleIsOneLineThatNoCommentDelimiterEnds() {
        assertEquals(
                List.of("Example \"Any * / *\" — l:a /* b; value: image/ *", "Example \"Cron\"; value: * /5 *"),
                new KotlinModelViews(text -> text, text -> text.isEmpty() ? "" : "l:" + text).pluralExamples(List.of(
                        Map.of("summary", "Any */*", "description", "a /* b", "value", "image/*"),
                        Map.of("summary", "Cron", "description", "", "value", "*/5 *"))));
        assertEquals(List.of(), views.pluralExamples(null));
    }
}

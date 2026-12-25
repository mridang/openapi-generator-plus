package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DecidedModel.Equality.Mode;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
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
        assertEquals(
                List.of("@Deprecated(\"This schema is deprecated.\")"), docs(true, true, false).get("ktDeprecatedDocs"));
        assertEquals(List.of(), docs(false, true, false).get("ktDeprecatedDocs"));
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
    void aComparisonOfOneLineIsATextAndAnyOtherIsLeftToThePartial() {
        assertEquals("if (name != other.name) return false", KotlinModelViews.equalityLine("standard", "", "name", ""));
        assertEquals("if (!this.other.contentEquals(other.other)) return false",
                KotlinModelViews.equalityLine("contentPresent", "this.", "other", ""));
        assertEquals("if (price.compareTo(other.price) != 0) return false",
                KotlinModelViews.equalityLine("numericPresent", "", "price", ""));
        assertEquals("if (!(same(a, b))) return false",
                KotlinModelViews.equalityLine("deepPresent", "", "tags", "same(a, b)"));
        assertNull(KotlinModelViews.equalityLine("contentNullable", "", "name", ""));
    }

    @Test
    void aNullablePropertyAddsZeroToTheHashWhenItIsNull() {
        assertEquals("n.hashCode()", KotlinModelViews.hashTerm("plainPresent", "n", "", ""));
        assertEquals("(n?.hashCode() ?: 0)", KotlinModelViews.hashTerm("plainNullable", "n", "", ""));
        assertEquals("n.contentHashCode()", KotlinModelViews.hashTerm("contentPresent", "n", "", ""));
        assertEquals("(n?.contentHashCode() ?: 0)", KotlinModelViews.hashTerm("contentNullable", "n", "", ""));
        assertEquals("n.fold(0) { acc, e -> 31 * acc + e.contentHashCode() }",
                KotlinModelViews.hashTerm("listContentPresent", "n", "", ""));
        assertEquals("(n?.fold(0) { acc, e -> 31 * acc + e.contentHashCode() } ?: 0)",
                KotlinModelViews.hashTerm("listContentNullable", "n", "", ""));
        assertEquals("n.entries.fold(0) { acc, e -> acc xor (e.key.hashCode() * 31 + e.value.contentHashCode()) }",
                KotlinModelViews.hashTerm("mapContentPresent", "n", "", ""));
        assertEquals("(n?.entries?.fold(0) { acc, e -> acc xor (e.key.hashCode() * 31 + e.value.contentHashCode()) }"
                + " ?: 0)", KotlinModelViews.hashTerm("mapContentNullable", "n", "", ""));
        assertEquals("n.stripTrailingZeros().hashCode()", KotlinModelViews.hashTerm("numericPresent", "n", "", ""));
        assertEquals("(n?.stripTrailingZeros()?.hashCode() ?: 0)",
                KotlinModelViews.hashTerm("numericNullable", "n", "", ""));
        assertEquals("(h)", KotlinModelViews.hashTerm("deepPresent", "n", "h", "i"));
        assertEquals("(n?.let { i } ?: 0)", KotlinModelViews.hashTerm("deepNullable", "n", "h", "i"));
    }

    @Test
    void theAdditionalPropertiesAreHashedByContentWhenTheyHoldBytes() {
        assertEquals("additionalProperties.hashCode()", KotlinModelViews.additionalHashTerm(false));
        assertEquals("additionalProperties.entries.sumOf { (k, v) -> k.hashCode() xor v.contentHashCode() }",
                KotlinModelViews.additionalHashTerm(true));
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
    @SuppressWarnings("NullAway")
    void aUnionHasOneMatchCasePerVariantAndAListVariantLeavesItWithout() {
        final List<Map<String, Object>> matches =
                KotlinModelViews.matches(union(ModelFixtures.string(null), ModelFixtures.primitive("integer", "int64")));
        assertEquals(1, matches.size());
        final List<?> cases = (List<?>) java.util.Objects.requireNonNull(matches.getFirst().get("matchCases"));
        assertEquals(List.of("String", "Long"), cases.stream().map(row -> ((DecidedModel.Variant) row).name()).toList());
        assertEquals(List.of(), KotlinModelViews.matches(
                union(ModelFixtures.string(null), ModelFixtures.array(ModelFixtures.string(null)))));
    }

    @SuppressWarnings("NullAway")
    private static DecidedModel union(io.swagger.v3.oas.models.media.Schema<?>... variants) {
        return java.util.Objects.requireNonNull(SharedModelGenerator.generate(
                        Map.of("Id", ModelFixtures.oneOf(null, variants)), KotlinModelDescriptor.DESCRIPTOR)
                .models().get(ModelId.of("Id")));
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

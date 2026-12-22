package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class RustOptionsViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static CodegenParameter parameter(String name, boolean required) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = name;
        parameter.baseName = name;
        parameter.dataType = "String";
        parameter.required = required;
        return parameter;
    }

    private static RustOptionsView view(CodegenParameter... parameters) {
        return new RustOptionsView(
                DecidedOptions.of(
                        new CodegenOperation(), List.of(parameters), "GetOptions", p -> p.isNullable),
                new DocText(RustModelDescriptor.DESCRIPTOR));
    }

    @Test
    void aStructWithoutRequiredFieldsDerivesDefault() {
        final RustOptionsView view = view(parameter("a", false));
        assertEquals(YES, view.when().getOrDefault("withDefault", java.util.List.of()));
        assertEquals(false, view.withoutDefault());
        assertEquals(NO, view.when().getOrDefault("someRequired", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("allRequired", java.util.List.of()));
    }

    @Test
    void aStructWithBothKindsDocumentsItsSetters() {
        final RustOptionsView view = view(parameter("a", true), parameter("b", false));
        assertEquals(true, view.withoutDefault());
        assertEquals(YES, view.when().getOrDefault("someRequired", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("allRequired", java.util.List.of()));
        assertEquals(1, view.requiredFields().size());
        assertEquals(1, view.optionalFields().size());
        assertEquals(2, view.fields().size());
    }

    @Test
    void aStructWithOnlyRequiredFieldsSaysSo() {
        final RustOptionsView view = view(parameter("a", true));
        assertEquals(YES, view.when().getOrDefault("allRequired", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("someRequired", java.util.List.of()));
    }

    @Test
    void theImportsFollowTheContext() {
        final DecidedOptions options =
                DecidedOptions.of(new CodegenOperation(), List.of(), "GetOptions", p -> false);
        final RustOptionsView view = new RustOptionsView(options, new DocText(RustModelDescriptor.DESCRIPTOR));
        assertEquals(false, view.modelImports());
        assertEquals(false, view.bodySourceImports());
        options.context().put("hasModelParams", true);
        options.context().put("hasBodySourceParams", true);
        assertEquals(true, view.modelImports());
        assertEquals(true, view.bodySourceImports());
    }

    @Test
    void aRequiredFieldIsAValue() {
        final RustOptionsView.Field field = view(parameter("a", true)).fields().get(0);
        assertEquals(YES, field.when().getOrDefault("asValue", java.util.List.of()));
        assertEquals(NO, field.when().getOrDefault("asOption", java.util.List.of()));
        assertEquals(YES, field.when().getOrDefault("takenByConstructor", java.util.List.of()));
        assertEquals(NO, field.when().getOrDefault("startsEmpty", java.util.List.of()));
    }

    @Test
    void aConstructorArgumentIsTypedByItsPresence() {
        assertEquals("String", view(parameter("a", true)).fields().get(0).parameterType());
        assertEquals("Option<String>", view(parameter("a", false)).fields().get(0).parameterType());
        final CodegenParameter nullable = parameter("a", true);
        nullable.isNullable = true;
        assertEquals("Option<String>", view(nullable).fields().get(0).parameterType());
    }

    @Test
    void aRequiredNullableFieldIsAnOption() {
        final CodegenParameter parameter = parameter("a", true);
        parameter.isNullable = true;
        final RustOptionsView.Field field = view(parameter).fields().get(0);
        assertEquals(YES, field.when().getOrDefault("asOption", java.util.List.of()));
        assertEquals(YES, field.when().getOrDefault("takenByConstructor", java.util.List.of()));
    }

    @Test
    void anOptionalFieldStartsEmpty() {
        final RustOptionsView.Field field = view(parameter("a", false)).fields().get(0);
        assertEquals(YES, field.when().getOrDefault("asOption", java.util.List.of()));
        assertEquals(YES, field.when().getOrDefault("startsEmpty", java.util.List.of()));
    }

    @Test
    void aFieldIsDeprecatedWithItsParameter() {
        final CodegenParameter parameter = parameter("a", false);
        assertEquals(false, view(parameter).fields().get(0).deprecations());
        parameter.isDeprecated = true;
        assertEquals(true, view(parameter).fields().get(0).deprecations());
    }

    @Test
    void theDescriptionIsADocComment() {
        final CodegenParameter parameter = parameter("a", false);
        assertEquals(List.of(), view(parameter).fields().get(0).descriptions());
        parameter.description = "First line\nsecond line";
        assertEquals(List.of("First line\n/// second line"), view(parameter).fields().get(0).descriptions());
    }

    @Test
    void theExamplesCarryTheirDescriptionAsADocComment() {
        final CodegenParameter parameter = parameter("a", false);
        parameter.vendorExtensions.put("pluralExamples", List.of(Map.of("description", "one\ntwo")));
        final Object example = view(parameter).fields().get(0).examples().get(0);
        assertEquals("one\n/// two", ((Map<?, ?>) example).get("descriptionDoc"));
    }
}

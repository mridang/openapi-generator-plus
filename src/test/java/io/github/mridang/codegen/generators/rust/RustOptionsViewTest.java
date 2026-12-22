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
        assertEquals("#[derive(Debug, Clone, Default)]", view.deriveAttribute());
        assertEquals(NO, view.when().getOrDefault("someRequired", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("allRequired", java.util.List.of()));
    }

    @Test
    void aStructWithBothKindsDocumentsItsSetters() {
        final RustOptionsView view = view(parameter("a", true), parameter("b", false));
        assertEquals("#[derive(Debug, Clone)]", view.deriveAttribute());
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

    private static RustOptionsView viewWithContext(String key, boolean value) {
        final DecidedOptions options =
                DecidedOptions.of(new CodegenOperation(), List.of(), "GetOptions", p -> false);
        options.context().put(key, value);
        return new RustOptionsView(options, new DocText(RustModelDescriptor.DESCRIPTOR));
    }

    @Test
    void theModelImportIsPrintedForAModelParameter() {
        assertEquals(List.of("use crate::models::*;"), viewWithContext("hasModelParams", true).modelImportLines());
    }

    @Test
    void theModelImportIsOmittedWithoutAModelParameter() {
        assertEquals(List.of(), viewWithContext("hasModelParams", false).modelImportLines());
    }

    @Test
    void theBodySourceImportIsPrintedForABodySourceParameter() {
        assertEquals(List.of("use crate::body_source::BodySource;"),
                viewWithContext("hasBodySourceParams", true).bodySourceImportLines());
    }

    @Test
    void theBodySourceImportIsOmittedWithoutABodySourceParameter() {
        assertEquals(List.of(), viewWithContext("hasBodySourceParams", false).bodySourceImportLines());
    }

    @Test
    void aStructWithARequiredParameterDoesNotDeriveDefault() {
        assertEquals("#[derive(Debug, Clone)]", view(parameter("a", true)).deriveAttribute());
    }

    @Test
    void aStructWithOnlyOptionalParametersDerivesDefault() {
        assertEquals("#[derive(Debug, Clone, Default)]", view(parameter("a", false)).deriveAttribute());
    }

    @Test
    void aRequiredFieldIsDeclaredWithItsDataType() {
        assertEquals("pub a: String,", view(parameter("a", true)).fields().get(0).declaration());
    }

    @Test
    void anOptionalFieldIsDeclaredAsAnOption() {
        assertEquals("pub a: Option<String>,", view(parameter("a", false)).fields().get(0).declaration());
    }

    @Test
    void aRequiredFieldIsPassedToTheConstructor() {
        assertEquals("a,", view(parameter("a", true)).fields().get(0).constructorArgument());
    }

    @Test
    void anOptionalFieldStartsAsNoneInTheConstructor() {
        assertEquals("a: None,", view(parameter("a", false)).fields().get(0).constructorArgument());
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

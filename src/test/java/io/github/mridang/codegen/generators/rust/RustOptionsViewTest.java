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
        assertEquals(YES, view.withDefault());
        assertEquals(NO, view.withoutDefault());
        assertEquals(NO, view.someRequired());
        assertEquals(NO, view.allRequired());
    }

    @Test
    void aStructWithBothKindsDocumentsItsSetters() {
        final RustOptionsView view = view(parameter("a", true), parameter("b", false));
        assertEquals(YES, view.withoutDefault());
        assertEquals(YES, view.someRequired());
        assertEquals(NO, view.allRequired());
        assertEquals(1, view.requiredFields().size());
        assertEquals(1, view.optionalFields().size());
        assertEquals(2, view.fields().size());
    }

    @Test
    void aStructWithOnlyRequiredFieldsSaysSo() {
        final RustOptionsView view = view(parameter("a", true));
        assertEquals(YES, view.allRequired());
        assertEquals(NO, view.someRequired());
    }

    @Test
    void theImportsFollowTheContext() {
        final DecidedOptions options =
                DecidedOptions.of(new CodegenOperation(), List.of(), "GetOptions", p -> false);
        final RustOptionsView view = new RustOptionsView(options, new DocText(RustModelDescriptor.DESCRIPTOR));
        assertEquals(NO, view.modelImports());
        assertEquals(NO, view.bodySourceImports());
        options.context().put("hasModelParams", true);
        options.context().put("hasBodySourceParams", true);
        assertEquals(YES, view.modelImports());
        assertEquals(YES, view.bodySourceImports());
    }

    @Test
    void aRequiredFieldIsAValue() {
        final RustOptionsView.Field field = view(parameter("a", true)).fields().get(0);
        assertEquals(YES, field.asValue());
        assertEquals(NO, field.asOption());
        assertEquals(YES, field.takenByConstructor());
        assertEquals(NO, field.startsEmpty());
    }

    @Test
    void aRequiredNullableFieldIsAnOption() {
        final CodegenParameter parameter = parameter("a", true);
        parameter.isNullable = true;
        final RustOptionsView.Field field = view(parameter).fields().get(0);
        assertEquals(YES, field.asOption());
        assertEquals(YES, field.takenByConstructor());
    }

    @Test
    void anOptionalFieldStartsEmpty() {
        final RustOptionsView.Field field = view(parameter("a", false)).fields().get(0);
        assertEquals(YES, field.asOption());
        assertEquals(YES, field.startsEmpty());
    }

    @Test
    void aFieldIsDeprecatedWithItsParameter() {
        final CodegenParameter parameter = parameter("a", false);
        assertEquals(NO, view(parameter).fields().get(0).deprecations());
        parameter.isDeprecated = true;
        assertEquals(YES, view(parameter).fields().get(0).deprecations());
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

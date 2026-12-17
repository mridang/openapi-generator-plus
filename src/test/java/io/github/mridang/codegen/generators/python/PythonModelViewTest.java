package io.github.mridang.codegen.generators.python;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

@SuppressWarnings("NullAway")
class PythonModelViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static PythonModelView of(Schema<?> schema) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Thing", schema);
        final DecidedModel decided = Objects.requireNonNull(
                SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Thing")));
        final CodegenModel model = new CodegenModel();
        model.vendorExtensions.put("decided", decided);
        return view(model);
    }

    private static PythonModelView view(CodegenModel model) {
        return new PythonModelView(model, text -> "d:" + text, text -> "l:" + text);
    }

    private static PythonModelView objectModel() {
        return of(object(Map.of("name", string(null))));
    }

    @Test
    void anEnumIsWrittenAsAnEnumFile() {
        final PythonModelView view = of(enumOf("open", "closed"));
        assertEquals(YES, view.enumFiles());
        assertEquals(NO, view.classFiles());
        assertEquals(NO, view.tupleFiles());
        assertEquals(2, view.members().size());
        assertEquals(List.of(), view.members().get(0).get("pyDocs"));
    }

    @Test
    void anObjectIsWrittenAsAClass() {
        final PythonModelView view = objectModel();
        assertEquals(YES, view.classFiles());
        assertEquals(YES, view.objects());
        assertEquals(NO, view.enumFiles());
        assertEquals(NO, view.exclusiveUnions());
        assertEquals(NO, view.inclusiveUnions());
        assertEquals(YES, view.declaredProperties());
        assertEquals(NO, view.openProperties());
        assertEquals(1, view.models().size());
        assertEquals(1, view.decidedModels().size());
        assertEquals(1, view.tupleSlots().size());
    }

    @Test
    void aOneOfIsWrittenAsAnExclusiveUnion() {
        final PythonModelView view = of(oneOf(null, string(null), primitive("integer", null)));
        assertEquals(YES, view.exclusiveUnions());
        assertEquals(NO, view.objects());
        assertEquals(2, view.variants().size());
        assertEquals(YES, view.validatedUnions());
        assertEquals(NO, view.mappedUnions());
        assertEquals(List.of(), view.discriminatorMapping());
        assertEquals(List.of(), view(new CodegenModel()).discriminatorMapping());
    }

    @Test
    void slotsAreSeparatedByCommas() {
        assertEquals(
                List.of(Map.of("typeText", "a", "separator", ", "), Map.of("typeText", "b", "separator", "")),
                PythonModelView.slots(List.of("a", "b")));
    }

    @Test
    void aModelWithoutAParentExtendsTheSdkBase() {
        assertEquals("ApiModel", objectModel().baseClass());
        assertEquals("ApiModel", view(new CodegenModel()).baseClass());
    }

    @Test
    void aModelWithoutADiscriminatorNamesNone() {
        assertEquals("", objectModel().discriminatorName());
        assertEquals("", view(new CodegenModel()).discriminatorName());
    }

    @Test
    void externalDocumentationIsAnOptionalLink() {
        final CodegenModel model = new CodegenModel();
        assertEquals(List.of(), view(model).seeAlso());
        model.externalDocumentation = new ExternalDocumentation().description("more").url("https://x");
        assertEquals(List.of(Map.of("description", "l:more", "url", "https://x")), view(model).seeAlso());
    }

    @Test
    void flagsThatAreNotSetPrintNothing() {
        final PythonModelView view = objectModel();
        assertEquals(NO, view.deprecations());
        assertEquals(List.of(), view.discriminatorDefaults());
        assertEquals(NO, view.nullableUnions());
        assertEquals(NO, view.composedBases());
        assertEquals(NO, view.discriminatedBases());
        assertEquals(NO, view.nullWriters());
        assertEquals(NO, view.closed());
        assertEquals("Any", view.additionalType());
    }

    @Test
    void aModelThatWasNotDecidedPrintsNothing() {
        final PythonModelView view = view(new CodegenModel());
        assertEquals(List.of(), view.decidedModels());
        assertEquals(List.of(), view.members());
        assertEquals(NO, view.classFiles());
    }
}

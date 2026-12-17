package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        assertEquals(1, linked.size());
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
}

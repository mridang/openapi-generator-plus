package io.github.mridang.codegen.generators.rust;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

@SuppressWarnings("NullAway")
class RustEnumViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenModel model = new CodegenModel();

    private RustEnumView view(Schema<?> schema) {
        model.classname = "Status";
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Status", schema);
        final DecidedModel decided = SharedModelGenerator.generate(components, RustModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Status"));
        return new RustEnumView(decided, model, new DocText(RustModelDescriptor.DESCRIPTOR));
    }

    @Test
    void aStringEnumIsWrittenInTheStringForm() {
        final RustEnumView view = view(enumOf("on", "off"));
        assertEquals(YES, view.when().getOrDefault("stringForm", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("integerEnum", List.of()));
        assertEquals(NO, view.when().getOrDefault("rawForm", java.util.List.of()));
        assertEquals("Status", view.typeName());
    }

    @Test
    void anEnumOfItsOwnIsStandalone() {
        final RustEnumView view = view(enumOf("on", "off"));
        assertEquals(YES, view.unless().getOrDefault("declaringField", List.of()));
        assertEquals(List.of(), view.declaringFields());
    }

    @Test
    void anUndescribedEnumGetsTheStockText() {
        final RustEnumView view = view(enumOf("on"));
        assertEquals(true, view.undescribed());
        assertEquals(YES, view.when().getOrDefault("standaloneUndescribed", java.util.List.of()));
        assertEquals(List.of(), view.descriptions());
        assertEquals(List.of(), view.standaloneDescriptions());
    }

    @Test
    void aDescribedEnumIsDocumentedWithItsDescription() {
        model.description = "one\ntwo";
        final RustEnumView view = view(enumOf("on"));
        assertEquals(List.of("one\n/// two"), view.descriptions());
        assertEquals(List.of("one\n/// two"), view.standaloneDescriptions());
        assertEquals(false, view.undescribed());
    }

    @Test
    void theFirstMemberIsTheDefault() {
        final List<Map<String, Object>> members = view(enumOf("on", "off")).members();
        assertEquals(List.of(true), members.get(0).get("defaultAttributes"));
        assertEquals(List.of(), members.get(1).get("defaultAttributes"));
    }

    @Test
    void aMemberIsDocumentedWithItsTextOrNotAtAll() {
        final DocText docText = new DocText(RustModelDescriptor.DESCRIPTOR);
        final Map<String, Object> documented = RustEnumView.member("On", "\"on\"", "Lit", false, docText);
        assertEquals(List.of("Lit"), documented.get("docs"));
        assertEquals(NO, documented.get("undocumented"));
        final Map<String, Object> bare = RustEnumView.member("On", "\"on\"", null, false, docText);
        assertEquals(List.of(), bare.get("docs"));
        assertEquals(YES, bare.get("undocumented"));
    }
}

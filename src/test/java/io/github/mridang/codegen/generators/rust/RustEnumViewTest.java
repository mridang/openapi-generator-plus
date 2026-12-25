package io.github.mridang.codegen.generators.rust;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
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
        assertEquals(YES, view.allValuesImpl());
        assertEquals(List.of(), view.declaringFields());
    }

    @Test
    void anEnumDeclaredByAFieldHasNoImplListingItsValues() {
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("value", enumOf("on", "off"));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        final DecidedModel holder = SharedModelGenerator.generate(components, RustModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Holder"));
        final RustEnumView nested = new RustEnumView(
                holder.nestedEnums().get(0), new CodegenModel(), new DocText(RustModelDescriptor.DESCRIPTOR));
        assertEquals(NO, nested.allValuesImpl());
    }

    @Test
    void anUndescribedEnumGetsTheStockText() {
        final RustEnumView view = view(enumOf("on"));
        assertEquals("Status is an enumeration of allowed values.", view.docLine());
        assertEquals(List.of(view.docLine()), view.standaloneDocLines());
    }

    @Test
    void aDescribedEnumIsDocumentedWithItsDescription() {
        model.description = "one\ntwo";
        final RustEnumView view = view(enumOf("on"));
        assertEquals("one\n/// two", view.docLine());
        assertEquals(List.of("one\n/// two"), view.standaloneDocLines());
    }

    @Test
    void theFirstMemberIsTheDefault() {
        final List<Map<String, Object>> members = view(enumOf("on", "off")).members();
        assertEquals(List.of("#[default]"), members.get(0).get("defaultAttributes"));
        assertEquals(List.of(), members.get(1).get("defaultAttributes"));
    }

    @Test
    void aMemberIsDocumentedWithItsTextOrItsValue() {
        final DocText docText = new DocText(RustModelDescriptor.DESCRIPTOR);
        assertEquals("Lit", RustEnumView.member("On", "\"on\"", "Lit", false, docText).get("doc"));
        assertEquals("Represents the value \"on\".",
                RustEnumView.member("On", "\"on\"", null, false, docText).get("doc"));
    }
}

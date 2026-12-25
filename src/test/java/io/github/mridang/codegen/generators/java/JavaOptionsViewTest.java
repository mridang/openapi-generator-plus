package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JavaOptionsViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();
    private final DocText docText = new DocText(JavaModelDescriptor.DESCRIPTOR);

    private Map<String, Object> decided(Map<String, Object> row) {
        final Map<String, Object> out = new HashMap<>(row);
        JavaOptionsView.decide(out, docText);
        return out;
    }

    @Test
    void aFieldIsFixedNullableOrOptional() {
        assertEquals(YES, decided(Map.of("required", true)).get("fixedFields"));
        assertEquals(YES, decided(Map.of("required", true, "requiredNullable", true)).get("nullableFields"));
        assertEquals(YES, decided(Map.of()).get("optionalFields"));
        assertEquals(NO, decided(Map.of()).get("requiredFields"));
    }

    @Test
    void aValueIsCopiedByItsKind() {
        assertEquals(YES, decided(Map.of("isMutableCollection", true)).get("collectionValues"));
        assertEquals(YES, decided(Map.of("isMutableCollection", true)).get("collectionCopies"));
        assertEquals(YES, decided(Map.of("isByteArrayParam", true)).get("byteValues"));
        assertEquals(YES, decided(Map.of("isByteArrayParam", true)).get("byteCopies"));
        assertEquals(YES, decided(Map.of()).get("directValues"));
        assertEquals(YES, decided(Map.of()).get("directCopies"));
        assertEquals(YES, decided(Map.of()).get("uncopiedValues"));
    }

    @Test
    void aByteArrayIsClonedOutWithANullCheckUnlessItIsAlwaysThere() {
        assertEquals(YES, decided(Map.of("isByteArrayParam", true)).get("nullSafeClones"));
        assertEquals(YES, decided(Map.of("isByteArrayParam", true, "required", true)).get("plainClones"));
        assertEquals(YES, decided(Map.of()).get("plainReturns"));
    }

    @Test
    void theDocumentationIsTheDescriptionOrTheName() {
        assertEquals(List.of("Size."), decided(Map.of("description", "Size.")).get("descriptionDocs"));
        assertEquals("Size.", decided(Map.of("description", "Size.", "paramName", "size")).get("paramDoc"));
        assertEquals("the {@code size} parameter", decided(Map.of("paramName", "size")).get("paramDoc"));
        assertEquals(YES, decided(Map.of("deprecated", true)).get("deprecatedMarks"));
    }

    @Test
    void aNullableRequiredParameterWritesItsNullMarkAndDocSuffix() {
        assertEquals("@Nullable ", decided(Map.of("requiredNullable", true)).get("nullMark"));
        assertEquals(", or {@code null}", decided(Map.of("requiredNullable", true)).get("nullDoc"));
        assertEquals("", decided(Map.of()).get("nullMark"));
        assertEquals("", decided(Map.of()).get("nullDoc"));
    }

    @Test
    void theRequiredFieldsAreSeparatedInConstructorOrder() {
        final Map<String, Object> first = new HashMap<>(Map.of("required", true));
        final Map<String, Object> middle = new HashMap<>();
        final Map<String, Object> last = new HashMap<>(Map.of("required", true));
        final Map<String, Object> context = new HashMap<>(Map.of("hasCopy", true));
        JavaOptionsView.attach(context, List.of(first, middle, last), docText);
        assertEquals("", first.get("lead"));
        assertEquals(", ", last.get("lead"));
        assertEquals(YES, context.get("javaCopies"));
    }
}

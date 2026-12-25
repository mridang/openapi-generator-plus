package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.core.models.ParseOptions;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class DocumentCopierTest {

    private static final String PETSTORE = "src/spec/resources/specs/petstore/openapi.yaml";

    private static final String OAS32 = "src/spec/resources/specs/oas32/openapi.yaml";

    private static final String PROBE = "src/spec/resources/specs/probe/openapi.yaml";

    private static OpenAPI parse(String path) {
        final ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveResponses(true);
        final OpenAPI document = new OpenAPIParser().readLocation(path, List.of(), options).getOpenAPI();
        assertTrue(document != null, path);
        return document;
    }

    private static final List<String> DOCUMENTS = List.of(PETSTORE, OAS32, PROBE);

    @Test
    void theCopyReadsAsTheSameDocument() {
        for (String path : DOCUMENTS) {
            final OpenAPI master = parse(path);
            final OpenAPI copy = DocumentCopier.copy(master);
            assertNotSame(master, copy);
            assertEquals(Json.pretty(master), Json.pretty(copy), path);
            assertEquals(master.getClass(), copy.getClass());
        }
    }

    @Test
    void theCopyHasTheShapeOfTheOriginalAndNoObjectInCommonWithIt() throws ReflectiveOperationException {
        for (String path : DOCUMENTS) {
            final OpenAPI master = parse(path);
            final IdentityHashMap<Object, Object> pairs = new IdentityHashMap<>();
            final OpenAPI copy = DocumentCopier.copy(master, pairs);
            assertFalse(pairs.isEmpty());
            final IdentityHashMap<Object, Object> seen = new IdentityHashMap<>();
            final IdentityHashMap<Object, Object> back = new IdentityHashMap<>();
            compare(master, copy, seen, back, path);
            assertEquals(pairs.size(), seen.size(), "every mutable object of the original was visited once: " + path);
        }
    }

    /**
     * Walks the original and the copy side by side. One object of the original always meets one object of the copy,
     * one object of the copy always meets one object of the original, and the two are never the same object.
     */
    private static void compare(Object original, Object copy, IdentityHashMap<Object, Object> seen, IdentityHashMap<Object, Object> back,
            String where) throws ReflectiveOperationException {
        if (original == null || copy == null) {
            assertSame(original, copy, where);
            return;
        }
        assertEquals(original.getClass(), copy.getClass(), where);
        if (isLeaf(original)) {
            assertEquals(original, copy, where);
            return;
        }
        assertNotSame(original, copy, where);
        final Object earlier = seen.get(original);
        if (earlier != null) {
            assertSame(earlier, copy, "an alias was not kept at " + where);
            return;
        }
        assertFalse(back.containsKey(copy), "two objects of the original share one copy at " + where);
        seen.put(original, copy);
        back.put(copy, original);
        if (original instanceof Map) {
            final Map<?, ?> a = (Map<?, ?>) original;
            final Map<?, ?> b = (Map<?, ?>) copy;
            assertEquals(new ArrayList<>(a.keySet()).toString(), new ArrayList<>(b.keySet()).toString(), where);
            final List<Object> bValues = new ArrayList<>(b.values());
            int i = 0;
            for (Map.Entry<?, ?> entry : a.entrySet()) {
                compare(entry.getValue(), bValues.get(i++), seen, back, where + "." + entry.getKey());
            }
        } else if (original instanceof Collection) {
            final List<Object> a = new ArrayList<>((Collection<?>) original);
            final List<Object> b = new ArrayList<>((Collection<?>) copy);
            assertEquals(a.size(), b.size(), where);
            for (int i = 0; i < a.size(); i++) {
                compare(a.get(i), b.get(i), seen, back, where + "[" + i + "]");
            }
        }
        if (original.getClass().isArray() || original instanceof com.fasterxml.jackson.databind.JsonNode) {
            assertEquals(original.toString().length() > 0, copy.toString().length() > 0, where);
            return;
        }
        for (Class<?> type = original.getClass(); type != null && !type.getName().startsWith("java."); type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.setAccessible(true);
                compare(field.get(original), field.get(copy), seen, back, where + "." + field.getName());
            }
        }
    }

    private static boolean isLeaf(Object value) {
        return value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof Character || value instanceof Enum || value instanceof java.time.temporal.TemporalAccessor
                || value instanceof java.util.UUID || value instanceof java.net.URI || value instanceof java.util.regex.Pattern
                || value instanceof Class || value instanceof java.util.Locale
                || value.getClass().getName().startsWith("java.util.Collections$Empty");
    }

    @Test
    void changingTheCopyLeavesTheOriginalUnchanged() {
        final OpenAPI master = parse(PETSTORE);
        final String before = Json.pretty(master);
        final OpenAPI copy = DocumentCopier.copy(master);
        copy.getInfo().setTitle("changed");
        copy.getPaths().clear();
        for (Schema<?> schema : copy.getComponents().getSchemas().values()) {
            schema.addExtension("x-changed", "yes");
            schema.setDescription("changed");
        }
        copy.getComponents().getSchemas().clear();
        copy.addExtension("x-new", Map.of("a", 1));
        assertEquals(before, Json.pretty(master));
    }

    @Test
    @SuppressWarnings({"unchecked", "ReferenceEquality"})
    void aSchemaThatIsBothAComponentAndAPropertyStaysOneSchema() {
        final OpenAPI master = parse(PETSTORE);
        final Schema<?> shared = new Schema<>();
        master.getComponents().getSchemas().put("Shared", shared);
        master.getComponents().getSchemas().values().stream().filter(s -> s != shared && s.getProperties() != null)
                .findFirst().orElseThrow().getProperties().put("again", shared);
        final OpenAPI copy = DocumentCopier.copy(master);
        final Schema<?> copied = copy.getComponents().getSchemas().get("Shared");
        assertNotSame(shared, copied);
        assertTrue(copy.getComponents().getSchemas().values().stream().filter(s -> s.getProperties() != null)
                .anyMatch(s -> s.getProperties().get("again") == copied));
    }

    @Test
    void aValueOfATypeTheCopierDoesNotKnowFailsAndNamesTheTypeAndThePlace() {
        final OpenAPI master = parse(PETSTORE);
        master.getInfo().addExtension("x-odd", new AtomicInteger(1));
        final IllegalStateException failure = assertThrows(IllegalStateException.class, () -> DocumentCopier.copy(master));
        assertTrue(String.valueOf(failure.getMessage()).contains("java.util.concurrent.atomic.AtomicInteger"));
        assertTrue(String.valueOf(failure.getMessage()).contains("x-odd"));
    }

    @Test
    void aFailureNamesEveryStepFromTheDocumentToTheValue() {
        final OpenAPI master = parse(PETSTORE);
        master.getInfo().addExtension("x-list", new ArrayList<>(List.of("fine", new Object[] {"fine", new AtomicInteger(1)})));
        final IllegalStateException failure = assertThrows(IllegalStateException.class, () -> DocumentCopier.copy(master));
        assertEquals("The document holds a value of type java.util.concurrent.atomic.AtomicInteger at"
                + " document.info.extensions.x-list[1][1], which the document copier does not know. Add it to the copier"
                + " on purpose.", failure.getMessage());
    }

    /** A key that counts how often its text is asked for. The copier shares an enum, so the count is of the copier. */
    private enum CountingKey {
        KEY;

        private static final AtomicInteger TEXTS = new AtomicInteger();

        @Override
        public String toString() {
            TEXTS.incrementAndGet();
            return "key";
        }
    }

    @Test
    void aCopyThatSucceedsMakesNoTextForThePlaceOfAValue() {
        final Schema<?> schema = new Schema<>();
        schema.addExtension("x-map", new java.util.LinkedHashMap<>(Map.of(CountingKey.KEY, "value")));
        CountingKey.TEXTS.set(0);
        final Schema<?> copy = DocumentCopier.copy(schema);
        assertEquals(0, CountingKey.TEXTS.get());
        assertEquals(Map.of(CountingKey.KEY, "value"), copy.getExtensions().get("x-map"));
    }

    @Test
    void theFieldsOfAClassAreLookedUpOnce() {
        final List<Field> fields = DocumentCopier.fieldsOf(Schema.class);
        assertSame(fields, DocumentCopier.fieldsOf(Schema.class));
        assertTrue(fields.stream().anyMatch(field -> field.getName().equals("properties")));
        assertTrue(fields.stream().noneMatch(field -> Modifier.isStatic(field.getModifiers())));
        assertTrue(DocumentCopier.fieldsOf(java.util.LinkedHashMap.class).isEmpty());
    }

    @Test
    void theContainersOfTheDocumentsAreOfTheTypesTheParserMakes() {
        final Set<String> allowed = Set.of("java.util.LinkedHashMap", "java.util.ArrayList", "java.util.LinkedHashSet",
                "io.swagger.v3.oas.models.Paths", "io.swagger.v3.oas.models.responses.ApiResponses",
                "io.swagger.v3.oas.models.media.Content", "io.swagger.v3.oas.models.callbacks.Callback",
                "io.swagger.v3.oas.models.headers.Header");
        for (String path : List.of(PETSTORE, OAS32, PROBE)) {
            for (String type : DocumentCopier.containerTypes(parse(path))) {
                assertTrue(allowed.contains(type) || type.startsWith("io.swagger.v3.oas.models."), path + ": " + type);
            }
        }
    }
}

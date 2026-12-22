package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@SuppressWarnings("rawtypes")
class VersionedSchemasTest {

    private static Map<String, Schema> schemas(final Map<String, Schema> original) {
        final OpenAPI openAPI = new OpenAPI().components(new Components().schemas(original));
        return Objects.requireNonNull(VersionedSchemas.install(openAPI));
    }

    private static Map<String, Schema> twoSchemas() {
        final Map<String, Schema> original = new LinkedHashMap<>();
        original.put("Phase", new StringSchema());
        original.put("Stage", new StringSchema());
        return original;
    }

    private static long version(final Map<String, Schema> schemas) {
        return ((VersionedSchemas) schemas).version();
    }

    private static void assertCounts(final Consumer<Map<String, Schema>> change) {
        final Map<String, Schema> schemas = schemas(twoSchemas());
        final long before = version(schemas);

        change.accept(schemas);

        assertTrue(version(schemas) > before);
    }

    @Test
    @DisplayName("a document with no schemas is left as it is")
    void aDocumentWithNoSchemasIsLeftAlone() {
        assertNull(VersionedSchemas.install(null));
        assertNull(VersionedSchemas.install(new OpenAPI()));
        assertNull(VersionedSchemas.install(new OpenAPI().components(new Components())));
    }

    @Test
    @DisplayName("installing twice keeps the counting map the document already holds")
    void installingTwiceKeepsTheSameMap() {
        final OpenAPI openAPI = new OpenAPI().components(new Components().schemas(twoSchemas()));

        final Map<String, Schema> first = Objects.requireNonNull(VersionedSchemas.install(openAPI));

        assertSame(first, VersionedSchemas.install(openAPI));
        assertSame(first, openAPI.getComponents().getSchemas());
    }

    @Test
    @DisplayName("reads leave the version as it was")
    void readsDoNotCount() {
        final Map<String, Schema> schemas = schemas(twoSchemas());
        final long before = version(schemas);

        final List<Object> seen = new ArrayList<>();
        seen.add(schemas.get("Phase"));
        seen.add(schemas.containsKey("Stage"));
        seen.add(schemas.size());
        seen.add(schemas.keySet().contains("Phase"));
        seen.add(schemas.keySet().iterator().next());
        seen.add(schemas.values().iterator().next());
        seen.add(schemas.entrySet().iterator().next().getValue());
        schemas.forEach((name, schema) -> seen.add(name));
        seen.add(schemas.hashCode());

        assertEquals(before, version(schemas));
    }

    @Test
    @DisplayName("every way to add, remove, replace or reorder an entry moves the version")
    void everyWriteCounts() {
        assertCounts(schemas -> schemas.put("Other", new StringSchema()));
        assertCounts(schemas -> schemas.put("Phase", new StringSchema()));
        assertCounts(schemas -> schemas.putAll(Map.of("Other", new StringSchema())));
        assertCounts(schemas -> schemas.remove("Phase"));
        assertCounts(schemas -> schemas.clear());
        assertCounts(schemas -> schemas.putIfAbsent("Other", new StringSchema()));
        assertCounts(schemas -> schemas.replace("Phase", new StringSchema()));
        assertCounts(schemas -> schemas.computeIfAbsent("Other", key -> new StringSchema()));
        assertCounts(schemas -> schemas.compute("Phase", (key, value) -> new StringSchema()));
        assertCounts(schemas -> schemas.merge("Phase", new StringSchema(), (a, b) -> b));
        assertCounts(schemas -> schemas.replaceAll((key, value) -> new StringSchema()));
        assertCounts(schemas -> schemas.keySet().remove("Phase"));
        assertCounts(schemas -> schemas.keySet().removeIf("Phase"::equals));
        assertCounts(schemas -> schemas.keySet().clear());
        assertCounts(schemas -> schemas.values().clear());
        assertCounts(schemas -> schemas.values().removeIf(value -> true));
        assertCounts(schemas -> schemas.entrySet().clear());
        assertCounts(schemas -> schemas.entrySet().removeIf(entry -> true));
        assertCounts(schemas -> schemas.entrySet().iterator().next().setValue(new StringSchema()));
        assertCounts(schemas -> {
            final var iterator = schemas.entrySet().iterator();
            iterator.next();
            iterator.remove();
        });
    }

    @Test
    @DisplayName("a write through the counting map reaches the map the document held, and the other way")
    void theOriginalMapSeesEveryWrite() {
        final Map<String, Schema> original = twoSchemas();
        final Map<String, Schema> schemas = schemas(original);

        schemas.put("Other", new StringSchema());
        original.put("Last", new StringSchema());

        assertEquals(List.of("Phase", "Stage", "Other", "Last"), List.copyOf(schemas.keySet()));
        assertEquals(List.copyOf(original.keySet()), List.copyOf(schemas.keySet()));
        assertEquals(4, schemas.size());
    }
}

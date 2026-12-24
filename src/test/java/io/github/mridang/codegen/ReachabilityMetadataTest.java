package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenConfig;

/**
 * Checks the committed metadata of the native binary. A failure names what is missing;
 * {@code ./gradlew refreshNativeMetadata} writes the file again.
 */
class ReachabilityMetadataTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Path RESOURCES = Path.of("src/main/resources");

    private static final Path METADATA = RESOURCES.resolve(
            "META-INF/native-image/io.github.mridang/codegen-plus/reachability-metadata.json");

    /** The types whose members are all registered. */
    private static final Set<String> TYPES = new TreeSet<>();

    /** The folders whose files are all included. */
    private static final Set<String> FOLDERS = new TreeSet<>();

    @TempDir
    private Path work;

    @BeforeAll
    static void readTheMetadata() throws IOException {
        final JsonNode metadata = JSON.readTree(METADATA.toFile());
        for (JsonNode entry : metadata.get("reflection")) {
            if (entry.path("allDeclaredConstructors").asBoolean() && entry.path("allPublicMethods").asBoolean()) {
                TYPES.add(entry.get("type").asText());
            }
        }
        for (JsonNode entry : metadata.get("resources")) {
            final String glob = entry.path("glob").asText();
            if (glob.endsWith("/**")) {
                FOLDERS.add(glob.substring(0, glob.length() - "/**".length()));
            }
        }
    }

    private static Path rootOf(Class<?> type) throws URISyntaxException {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    @Test
    void everyRegisteredGeneratorIsListed() {
        final List<String> missing = new ArrayList<>();
        int found = 0;
        for (CodegenConfig config : ServiceLoader.load(CodegenConfig.class)) {
            found++;
            if (!TYPES.contains(config.getClass().getName())) {
                missing.add(config.getClass().getName());
            }
        }
        assertEquals(List.of(), missing);
        assertTrue(found > 12, "the generators of upstream are registered too, but only " + found + " were found");
    }

    @Test
    void everyResourceOfThisProjectIsIncluded() throws IOException {
        final List<String> missing = new ArrayList<>();
        try (Stream<Path> files = Files.walk(RESOURCES)) {
            files.filter(Files::isRegularFile).map(RESOURCES::relativize)
                    .filter(file -> !file.startsWith("META-INF"))
                    .filter(file -> !FOLDERS.contains(file.getName(0).toString()))
                    .forEach(file -> missing.add(file.toString()));
        }
        assertEquals(List.of(), missing);
        assertTrue(FOLDERS.contains("templates"));
        assertFalse(FOLDERS.contains("org"), "the class files would be put into the binary a second time");
    }

    @Test
    void everyTemplateFolderOfUpstreamIsIncluded() throws IOException, URISyntaxException {
        final Set<String> missing = ReachabilityMetadata.folders(List.of(rootOf(CodegenConfig.class)));
        assertTrue(missing.size() > 100, "only " + missing.size() + " folders of upstream were found");
        missing.removeAll(FOLDERS);
        assertEquals(Set.of(), missing);
    }

    @Test
    void theClassesOfTheClassRootsAndTheCollectionsOfTheJdkAreListed() throws IOException, URISyntaxException {
        final Set<String> types = ReachabilityMetadata.types(List.of(rootOf(Main.class)));
        assertTrue(types.contains(PreNormalizer.class.getName()));
        assertTrue(types.contains("java.util.LinkedHashMap$Entry"), "an entry a template or a script reads");
        assertTrue(types.contains("java.util.ImmutableCollections$ListN"), "a list a view returns");
        assertFalse(types.contains("java.util.JumboEnumSet$EnumSetIterator$1"));
    }

    @Test
    void aFolderThatHoldsAClassIsNoResourceFolder() throws IOException {
        Files.createDirectories(work.resolve("templates/go"));
        Files.createDirectories(work.resolve("com/example"));
        Files.createDirectories(work.resolve("META-INF"));
        Files.writeString(work.resolve("templates/go/a.mustache"), "");
        Files.writeString(work.resolve("com/example/A.class"), "");
        Files.writeString(work.resolve("com/example/messages.properties"), "");
        Files.writeString(work.resolve("META-INF/MANIFEST.MF"), "");
        Files.writeString(work.resolve("logback.xml"), "");
        assertEquals(Set.of("templates"), ReachabilityMetadata.folders(List.of(work)));
    }

    @Test
    void aScriptMayHandAFunctionToACollection() throws IOException {
        final String text = ReachabilityMetadata.render(Set.of("java.util.function.Predicate", "java.util.List"),
                Set.of(), List.of());
        assertTrue(text.contains("{\"type\":{\"proxy\":[\"java.util.function.Predicate\"]}}"), text);
        assertFalse(text.contains("{\"proxy\":[\"java.util.List\"]}"), text);
    }

    @Test
    void whatTheAgentSawIsAddedToTheListsAndMerged() throws IOException {
        final JsonNode first = JSON.readTree("""
                {"reflection": [{"type": "com.lib.B", "methods": [{"name": "z"}]}, {"type": "com.lib.Listed"}],
                 "resources": [{"glob": "templates/go/a.mustache"}, {"glob": "logback.xml"}]}""");
        final JsonNode second = JSON.readTree("""
                {"reflection": [{"type": "com.lib.B", "methods": [{"name": "a"}, {"name": "z"}]}]}""");
        final String text = ReachabilityMetadata.render(Set.of("com.lib.Listed"), Set.of("templates"),
                List.of(first, second));
        assertEquals("""
                {
                "reflection": [
                {"type":"com.lib.B","methods":[{"name":"a"},{"name":"z"}]},
                {"type":"com.lib.Listed","allDeclaredConstructors":true,"allDeclaredFields":true,\
                "allDeclaredMethods":true,"allPublicMethods":true}
                ],
                "resources": [
                {"glob":"META-INF/services/*"},
                {"glob":"logback.xml"},
                {"glob":"templates/**"}
                ]
                }
                """, text);
    }
}

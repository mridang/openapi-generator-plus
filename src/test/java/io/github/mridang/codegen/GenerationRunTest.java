package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.swagger.v3.oas.models.OpenAPI;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.config.CodegenConfigurator;
import org.openapitools.codegen.config.CodegenConfiguratorUtils;

class GenerationRunTest {

    private static final String SPEC = "src/spec/resources/specs/petstore/openapi.yaml";

    private static GenerationRun.Job job(String language, Path root) {
        return new GenerationRun.Job(language, language + "-plus", root.resolve(language),
                Map.of("skipFormatter", "true", "generateExamples", "true"));
    }

    private static GenerationRun.Options options() {
        return new GenerationRun.Options().validateSpec(false).generateMetadata(false).cleanOutput(true);
    }

    private static Map<String, String> tree(Path dir) throws IOException {
        final Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path file : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                files.put(dir.relativize(file).toString(), Files.readString(file));
            }
        }
        return files;
    }

    @Test
    void anOptionGivenOnTheCommandLineSurvivesWhenThereIsNoConfigurationFile(@TempDir Path root) {
        final Consumer<CodegenConfigurator> commandLine = configurator ->
                CodegenConfiguratorUtils.applyAdditionalPropertiesKvpList(
                        List.of("skipFormatter=true"), configurator);
        final GenerationRun.Job job = new GenerationRun.Job("go", "go-plus", root.resolve("go"),
                Map.of("generateExamples", "true"), commandLine, null);
        final Map<String, Object> properties = GenerationRun.configurator(SPEC, job, options())
                .toContext().getGeneratorSettings().getAdditionalProperties();
        assertEquals("true", String.valueOf(properties.get("skipFormatter")));
        assertEquals("true", String.valueOf(properties.get("generateExamples")));
    }

    @Test
    void languagesGeneratedAtTheSameTimeWriteWhatEachWritesAlone(@TempDir Path together, @TempDir Path alone)
            throws IOException {
        final List<String> languages = List.of("go", "php", "ruby");
        final List<LanguageOutcome> all = GenerationRun.run(SPEC,
                languages.stream().map(l -> job(l, together)).collect(Collectors.toList()), options());
        assertEquals(languages, all.stream().map(LanguageOutcome::name).collect(Collectors.toList()));
        for (LanguageOutcome outcome : all) {
            assertTrue(outcome.ok(), outcome.name() + ": " + outcome.firstErrorLine());
        }
        for (String language : languages) {
            final List<LanguageOutcome> one = GenerationRun.run(SPEC, List.of(job(language, alone)), options());
            assertTrue(one.get(0).ok(), one.get(0).firstErrorLine());
            final Map<String, String> expected = tree(alone.resolve(language));
            assertFalse(expected.isEmpty());
            assertEquals(expected, tree(together.resolve(language)), language);
            assertEquals(one.get(0).files(), all.get(languages.indexOf(language)).files());
        }
    }

    @Test
    void aLanguageThatFailsIsReportedAndTheOthersFinish(@TempDir Path root) throws IOException {
        final List<GenerationRun.Job> jobs = new ArrayList<>(List.of(job("go", root),
                new GenerationRun.Job("nothing", "nothing-plus", root.resolve("nothing"), Map.of()), job("php", root)));
        final List<LanguageOutcome> outcomes = GenerationRun.run(SPEC, jobs, options());
        assertEquals(List.of("go", "nothing", "php"),
                outcomes.stream().map(LanguageOutcome::name).collect(Collectors.toList()));
        assertTrue(outcomes.get(0).ok());
        assertFalse(outcomes.get(1).ok());
        assertNotNull(outcomes.get(1).error());
        assertTrue(outcomes.get(2).ok());
        assertFalse(tree(root.resolve("go")).isEmpty());
        assertFalse(tree(root.resolve("php")).isEmpty());
    }

    @Test
    void theSameRunTwiceAndInReverseOrderWritesTheSameFiles(@TempDir Path first, @TempDir Path second,
            @TempDir Path reversed) throws IOException {
        final List<String> languages = Arrays.asList("go", "php", "ruby");
        GenerationRun.run(SPEC, languages.stream().map(l -> job(l, first)).collect(Collectors.toList()), options());
        GenerationRun.run(SPEC, languages.stream().map(l -> job(l, second)).collect(Collectors.toList()), options());
        final List<String> back = new ArrayList<>(languages);
        java.util.Collections.reverse(back);
        GenerationRun.run(SPEC, back.stream().map(l -> job(l, reversed)).collect(Collectors.toList()), options());
        for (String language : languages) {
            final Map<String, String> expected = tree(first.resolve(language));
            assertEquals(expected, tree(second.resolve(language)), language);
            assertEquals(expected, tree(reversed.resolve(language)), language);
        }
    }

    @Test
    void startingFromACopyOfOneParseWritesWhatParsingInEachLanguageWrites(@TempDir Path once, @TempDir Path each)
            throws IOException {
        final List<String> languages = List.of("go", "python");
        GenerationRun.run(SPEC, languages.stream().map(l -> job(l, once)).collect(Collectors.toList()),
                options().parseOnce(true));
        GenerationRun.run(SPEC, languages.stream().map(l -> job(l, each)).collect(Collectors.toList()),
                options().parseOnce(false));
        for (String language : languages) {
            final Map<String, String> expected = tree(each.resolve(language));
            assertFalse(expected.isEmpty());
            assertEquals(expected, tree(once.resolve(language)), language);
        }
    }

    /** A language that runs alone changes the parsed document itself, and one that has company changes a copy. */
    @Test
    void aLanguageThatRunsAloneWritesWhatItWritesNextToAnotherOne(@TempDir Path alone, @TempDir Path together)
            throws IOException {
        GenerationRun.run(SPEC, List.of(job("go", together), job("python", together)), options().parseOnce(true));
        for (String language : List.of("go", "python")) {
            GenerationRun.run(SPEC, List.of(job(language, alone)), options().parseOnce(true));
            final Map<String, String> expected = tree(together.resolve(language));
            assertFalse(expected.isEmpty());
            assertEquals(expected, tree(alone.resolve(language)), language);
        }
    }

    @Test
    void theLastLanguageToAskGetsTheDocumentItselfAndTheOthersGetCopies() {
        final OpenAPI only = new OpenAPI();
        assertSame(only, new GenerationRun.Master(only, 1).next());
        final OpenAPI shared = new OpenAPI();
        final GenerationRun.Master master = new GenerationRun.Master(shared, 3);
        final OpenAPI first = master.next();
        final OpenAPI second = master.next();
        assertNotSame(shared, first);
        assertNotSame(shared, second);
        assertNotSame(first, second);
        assertSame(shared, master.next());
        assertThrows(IllegalStateException.class, master::next);
    }

    @Test
    void oneLanguageThatStartsFromTheParsedDocumentWritesWhatALanguageThatParsesWrites(@TempDir Path once,
            @TempDir Path each) throws IOException {
        assertTrue(GenerationRun.run(SPEC, List.of(job("go", once)), options().parseOnce(true)).get(0).ok());
        assertTrue(GenerationRun.run(SPEC, List.of(job("go", each)), options().parseOnce(false)).get(0).ok());
        assertEquals(tree(each.resolve("go")), tree(once.resolve("go")));
    }

    @Test
    void aDocumentThatIsNotAFileIsLeftToEachLanguageToRead(@TempDir Path root) {
        final List<LanguageOutcome> outcomes = GenerationRun.run(root.resolve("absent.yaml").toString(),
                List.of(job("go", root)), options().parseOnce(true));
        assertFalse(outcomes.get(0).ok());
    }

    /** Every language, from the 3.2 fixture, with the validation a run does unless it is switched off. */
    private static void generateLedger(String spec, Path root) {
        final List<GenerationRun.Job> jobs = Stream.of("csharp", "dart", "elixir", "go", "java", "kotlin", "node",
                "php", "python", "ruby", "rust", "swift").map(l -> job(l, root)).collect(Collectors.toList());
        for (LanguageOutcome outcome : GenerationRun.run(spec, jobs,
                new GenerationRun.Options().generateMetadata(false))) {
            assertTrue(outcome.ok(), () -> outcome.name() + ": " + outcome.error());
        }
    }

    @Test
    void aValidated32DocumentGivesTheSameSdkFromAUrlAndFromAFile(@TempDir Path fromFile, @TempDir Path fromUrl)
            throws IOException {
        final Path folder = Path.of("src/spec/resources/specs/oas32");
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            final byte[] body = Files.readAllBytes(folder.resolve(exchange.getRequestURI().getPath().substring(1)));
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            generateLedger(folder.resolve("openapi.yaml").toString(), fromFile);
            generateLedger("http://127.0.0.1:" + server.getAddress().getPort() + "/openapi.yaml", fromUrl);
        } finally {
            server.stop(0);
        }
        assertEquals(tree(fromFile), tree(fromUrl));
    }

    @Test
    void cleanOutputEmptiesTheFolderButKeepsDotOut(@TempDir Path root) throws IOException {
        final Path folder = root.resolve("go");
        Files.createDirectories(folder.resolve("stale"));
        Files.writeString(folder.resolve("stale").resolve("old.txt"), "old");
        Files.createDirectories(folder.resolve(".out"));
        Files.writeString(folder.resolve(".out").resolve("keep.txt"), "keep");
        GenerationRun.run(SPEC, List.of(job("go", root)), options());
        assertFalse(Files.exists(folder.resolve("stale")));
        assertTrue(Files.exists(folder.resolve(".out").resolve("keep.txt")));
    }

    @Test
    void languagesThatDifferInAllowUnicodeIdentifiersCannotShareARun() {
        final GenerationRun.Job plain = new GenerationRun.Job("go", "go-plus", Path.of("a"), Map.of());
        final GenerationRun.Job unicode = new GenerationRun.Job("php", "php-plus", Path.of("b"),
                Map.of("allowUnicodeIdentifiers", "true"));
        assertThrows(IllegalArgumentException.class, () -> GenerationRun.refuseMixedUnicodeIdentifiers(List.of(plain, unicode)));
        GenerationRun.refuseMixedUnicodeIdentifiers(List.of(plain, plain));
        GenerationRun.refuseMixedUnicodeIdentifiers(List.of(unicode, unicode));
    }

    @Test
    void theNameCachesAreSizedForAllLanguagesUnlessTheCallerSetThem() {
        final String sizeKey = "org.openapitools.codegen.utils.namecache.cachesize";
        final String saved = System.getProperty(sizeKey);
        try {
            System.clearProperty(sizeKey);
            GenerationRun.sizeNameCaches();
            assertEquals("200000", System.getProperty(sizeKey));
            System.setProperty(sizeKey, "7");
            GenerationRun.sizeNameCaches();
            assertEquals("7", System.getProperty(sizeKey));
        } finally {
            if (saved == null) {
                System.clearProperty(sizeKey);
            } else {
                System.setProperty(sizeKey, saved);
            }
        }
    }
}

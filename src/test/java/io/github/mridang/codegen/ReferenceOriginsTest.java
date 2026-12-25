package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReferenceOriginsTest {

    private static final String PET = "type: object\nproperties:\n  name:\n    type: string\n";

    /** A host the user names, and one the user does not. */
    private Host named;

    private Host other;

    private Path folder;

    /** A server that keeps the paths it was asked for. */
    private static final class Host {

        private final HttpServer server;

        private final Map<String, String> documents = new ConcurrentHashMap<>();

        private final Map<String, String> redirects = new ConcurrentHashMap<>();

        private final Queue<String> asked = new ConcurrentLinkedQueue<>();

        Host() throws IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                final String path = exchange.getRequestURI().getPath();
                asked.add(path);
                final String target = redirects.get(path);
                final byte[] body = documents.getOrDefault(path, "").getBytes(StandardCharsets.UTF_8);
                if (target != null) {
                    exchange.getResponseHeaders().add("Location", target);
                    exchange.sendResponseHeaders(302, -1);
                } else if (documents.containsKey(path)) {
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } else {
                    exchange.sendResponseHeaders(404, -1);
                }
                exchange.close();
            });
            server.start();
        }

        String origin() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }
    }

    @BeforeEach
    void start(@TempDir Path temporary) throws IOException {
        folder = temporary;
        named = new Host();
        other = new Host();
        other.documents.put("/pet.yaml", PET);
        named.documents.put("/pet.yaml", PET);
    }

    @AfterEach
    void stop() {
        named.server.stop(0);
        other.server.stop(0);
    }

    private static String document(String version, String extra, String schema) {
        return "openapi: " + version + "\n" + extra + "info:\n  title: Zoo\n  version: '1'\npaths:\n  /pets:\n    get:\n"
                + "      operationId: getPet\n      responses:\n        '200':\n          description: A pet\n"
                + "          content:\n            application/json:\n              schema:\n                " + schema + "\n";
    }

    private static String document(String reference) {
        return document("3.0.3", "", "$ref: '" + reference + "'");
    }

    private String file(String name, String content) throws IOException {
        return Files.writeString(folder.resolve(name), content).toString();
    }

    private static void check(String spec, String origins) {
        ReferenceOrigins.of(origins).check(spec, List.of());
    }

    private static String refusal(String spec, String origins) {
        return String.valueOf(assertThrows(IllegalArgumentException.class, () -> check(spec, origins)).getMessage());
    }

    private void refusesTheOther(String content) throws IOException {
        final String message = refusal(file("openapi.yaml", content), named.origin());
        assertTrue(message.contains(other.origin()) && message.contains("--allowed-ref-origins"), message);
        assertTrue(other.asked.isEmpty(), () -> "asked for " + other.asked);
    }

    @Test
    void anOriginThatWasNamedIsReadAndAnotherIsRefusedBeforeAnyRequest() throws IOException {
        check(file("openapi.yaml", document(named.origin() + "/pet.yaml")), "https://a.example.com, " + named.origin());
        assertEquals(List.of("/pet.yaml"), List.copyOf(named.asked));
        refusesTheOther(document(other.origin() + "/pet.yaml"));
    }

    @Test
    void aDocumentWithReferencesToItselfAndToFilesBesideItNeedsNoOrigin() throws IOException {
        file("pet.yaml", PET);
        final String spec = file("openapi.yaml", document("./pet.yaml"));
        assertDoesNotThrow(() -> check(spec, ""));
        assertDoesNotThrow(() -> check("src/spec/resources/specs/petstore/openapi.yaml", ""));
        assertDoesNotThrow(() -> check(file("name.yaml", document("Pet")), ""));
    }

    @Test
    void aReferenceInADocumentThatWasReferredToIsCheckedAsWell() throws IOException {
        file("pet.yaml", "$ref: '" + other.origin() + "/pet.yaml'\n");
        refusesTheOther(document("pet.yaml"));
        named.documents.put("/pet.yaml", "$ref: '" + other.origin() + "/pet.yaml'\n");
        refusesTheOther(document(named.origin() + "/pet.yaml"));
    }

    @Test
    void aRedirectToAnotherOriginIsRefusedAndOneInsideTheOriginIsFollowed() throws IOException {
        named.redirects.put("/inside.yaml", "/pet.yaml");
        named.redirects.put("/outside.yaml", other.origin() + "/pet.yaml");
        check(file("openapi.yaml", document(named.origin() + "/inside.yaml")), named.origin());
        refusesTheOther(document(named.origin() + "/outside.yaml"));
    }

    @Test
    void theOriginOfTheInputIsAllowedAndItsDocumentCannotNameAFile() {
        named.documents.put("/openapi.yaml", document("pet.yaml"));
        assertDoesNotThrow(() -> check(named.origin() + "/openapi.yaml", ""));
        named.documents.put("/openapi.yaml", document("file:///etc/hosts"));
        assertTrue(refusal(named.origin() + "/openapi.yaml", "").contains("a file"));
    }

    @Test
    void everySpellingOfAReferenceIsSeen() throws IOException {
        final String target = other.origin() + "/pet.yaml";
        refusesTheOther(document(target.replace("http:", "HTTP:")));
        refusesTheOther(document("3.0.3", "x-target: &target '" + target + "'\n", "$ref: *target"));
        refusesTheOther(document("3.0.3", "", "{oneOf: [{type: object}], discriminator: {propertyName: kind,"
                + " mapping: {pet: '" + target + "'}}}"));
        assertTrue(refusal(file("openapi.yaml", document("jar:http://127.0.0.1/a.jar!/pet.yaml")), "")
                .contains("--allowed-ref-origins"));
        assertTrue(refusal(file("openapi.yaml", document("//127.0.0.1/pet.yaml")), "")
                .contains("--allowed-ref-origins"));
    }

    @Test
    void aReferenceIsResolvedWithTheIdentifiersOfItsVersion() throws IOException {
        refusesTheOther(document("3.2.0", "$self: " + other.origin() + "/openapi.yaml\n", "$ref: pet.yaml"));
        refusesTheOther(document("3.1.0", "", "{$id: '" + other.origin() + "/a', properties: {b: {$ref: pet.yaml}}}"));
        final String bundled = document("3.1.0", "", "{$id: '" + other.origin() + "/a', properties: {b: {$ref: b},"
                + " c: {$id: b, type: string}, d: {$ref: '#/properties/c'}}}");
        assertDoesNotThrow(() -> check(file("openapi.yaml", bundled), ""));
    }

    @Test
    void aDocumentThatCannotBeReadIsRefused() throws IOException {
        assertTrue(refusal(file("openapi.yaml", document("absent/pet.yaml")), "").contains("cannot be read"));
        assertTrue(refusal(folder.resolve("absent.yaml").toString(), "").contains("cannot be read"));
        assertTrue(refusal(file("openapi.yaml", document("http://[bad/pet.yaml")), "").contains("not a URI"));
    }

    @Test
    void anEntryIsASchemeAHostAndAnOptionalPort() throws IOException {
        for (final String entry : List.of("example.com", "ftp://example.com", "https://example.com/schemas",
                "https://user@example.com", "https://*.example.com", "https://")) {
            assertThrows(IllegalArgumentException.class, () -> ReferenceOrigins.of(entry), entry);
        }
        final String port = named.origin().substring(named.origin().lastIndexOf(':'));
        named.documents.put("/openapi.yaml", document("http://LOCALHOST" + port + "/pet.yaml"));
        assertDoesNotThrow(() -> check(named.origin() + "/openapi.yaml", "HTTP://localhost" + port + "/"));
    }

    @Test
    void aRunWithARefusedReferenceWritesNoSdkInAnyLanguage() throws IOException {
        final String spec = file("openapi.yaml", document(other.origin() + "/pet.yaml"));
        final Path output = folder.resolve("sdk");
        final java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
        final java.io.PrintStream print = new java.io.PrintStream(err, true, StandardCharsets.UTF_8);
        final String all = Main.OURS.stream().sorted().collect(Collectors.joining(","));
        for (final String origins : List.of("", "https://schemas.example.com", "not-an-origin")) {
            assertEquals(2, Main.run(new String[] {"generate", "-g", all, "-i", spec, "-o", output.toString(),
                "--allowed-ref-origins", origins}, print, print));
        }
        assertTrue(err.toString(StandardCharsets.UTF_8).contains(other.origin()), err.toString(StandardCharsets.UTF_8));
        assertTrue(other.asked.isEmpty());
        assertFalse(Files.exists(output));
    }

    @Test
    void aRunReadsTheOriginThatWasNamed() throws IOException {
        final String spec = file("openapi.yaml", document(other.origin() + "/pet.yaml"));
        final Path output = folder.resolve("sdk");
        final java.io.PrintStream print = new java.io.PrintStream(new java.io.ByteArrayOutputStream(), true,
                StandardCharsets.UTF_8);
        assertEquals(0, Main.run(new String[] {"generate", "-g", "go-plus,ruby-plus", "-i", spec, "-o",
            output.toString(), "-p", "skipFormatter=true", "--allowed-ref-origins=" + other.origin()}, print, print));
        assertTrue(Files.exists(output.resolve("go-plus")) && Files.exists(output.resolve("ruby-plus")));
    }
}

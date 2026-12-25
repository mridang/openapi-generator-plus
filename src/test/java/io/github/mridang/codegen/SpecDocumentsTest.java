package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.sun.net.httpserver.HttpServer;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.AuthorizationValue;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.util.DeserializationUtils;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

/** Covers the shared bytes and tree of a specification file. */
class SpecDocumentsTest {

    private static Path write(final Path dir, final String text) throws IOException {
        final Path file = dir.resolve("openapi.yaml");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    @DisplayName("the bytes and the tree of an unchanged file are read and parsed once")
    void readsAnUnchangedFileOnce(@TempDir final Path dir) throws IOException {
        final Path file = write(dir, "openapi: 3.1.0\n");
        assertSame(SpecDocuments.bytes(file), SpecDocuments.bytes(file));
        assertSame(SpecDocuments.tree(file), SpecDocuments.tree(file));
        assertEquals(1, SpecDocuments.treeParses(file));
    }

    @Test
    @DisplayName("a document that is in memory is read under its location until it is withdrawn")
    void readsADocumentThatIsInMemory() {
        final String location = "/spec-documents-test/openapi.yaml";
        final byte[] content = "openapi: 3.1.0\n".getBytes(StandardCharsets.UTF_8);
        SpecDocuments.give(location, content);
        SpecDocuments.remember(location, null);
        assertArrayEquals(content, SpecDocuments.given(location));
        assertEquals("3.1.0",
                java.util.Objects.requireNonNull(SpecDocuments.treeAt(location)).get("openapi").asText());
        SpecDocuments.withdraw(location);
        assertNull(SpecDocuments.given(location));
        assertNull(SpecDocuments.treeAt(location));
    }

    @Test
    @DisplayName("a JSON document gives the tree the YAML parser gives for the same text")
    void aJsonDocumentGivesTheTreeOfTheYamlParser(@TempDir final Path dir) throws IOException {
        final String text = "  {\"openapi\": \"3.1.0\", \"n\": [1, 2.50, 9007199254740993, true, null],"
                + " \"s\": \"ab\\u00e9\", \"o\": {\"k\": {}}}\n";
        final Path file = write(dir, text);

        assertEquals(SpecDocuments.yaml().readTree(text), SpecDocuments.tree(file));
        assertEquals(1, SpecDocuments.treeParses(file));
    }

    @Test
    @DisplayName("a document that starts with a brace but is not JSON is read as YAML")
    void aBraceDocumentThatIsNotJsonIsReadAsYaml(@TempDir final Path dir) throws IOException {
        final Path file = write(dir, "{openapi: 3.1.0, info: {title: T}}\n");

        final JsonNode tree = java.util.Objects.requireNonNull(SpecDocuments.tree(file));

        assertEquals("T", tree.get("info").get("title").asText());
    }

    @Test
    @DisplayName("a JSON document with a slash escape is read, which the YAML parser refuses")
    void aJsonDocumentWithASlashEscapeIsRead(@TempDir final Path dir) throws IOException {
        final Path file = write(dir, "{\"url\": \"http:\\/\\/example.com\"}\n");

        final JsonNode tree = java.util.Objects.requireNonNull(SpecDocuments.tree(file));

        assertEquals("http://example.com", tree.get("url").asText());
    }

    @Test
    @DisplayName("an edited file is read and parsed again")
    void readsAnEditedFileAgain(@TempDir final Path dir) throws IOException {
        final Path file = write(dir, "openapi: 3.1.0\n");
        final JsonNode first = SpecDocuments.tree(file);
        write(dir, "openapi: 3.1.1\nx: 1\n");
        final JsonNode second = SpecDocuments.tree(file);
        assertNotSame(first, second);
        assertEquals("3.1.1", java.util.Objects.requireNonNull(second).get("openapi").asText());
        assertEquals(2, SpecDocuments.treeParses(file));
    }

    @Test
    @DisplayName("a tree a reader parsed is kept, so the file is not parsed again")
    void keepsAnOfferedTree(@TempDir final Path dir) throws IOException {
        final Path file = write(dir, "openapi: 3.2.0\n");
        final JsonNode offered = JsonNodeFactory.instance.objectNode().put("openapi", "3.2.0");
        SpecDocuments.offer(file, offered);
        assertSame(offered, SpecDocuments.tree(file));
        assertEquals(0, SpecDocuments.treeParses(file));
    }

    @Test
    @DisplayName("a tree is not kept for a file that starts with a byte order mark")
    void doesNotKeepAnOfferedTreeForABomFile(@TempDir final Path dir) throws IOException {
        final Path file = dir.resolve("openapi.yaml");
        Files.write(file, new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'a', ':', ' ', '1', '\n'});
        final JsonNode offered = JsonNodeFactory.instance.objectNode().put("offered", true);
        SpecDocuments.offer(file, offered);
        assertNotSame(offered, SpecDocuments.tree(file));
        assertEquals(1, SpecDocuments.treeParses(file));
    }

    @Test
    @DisplayName("a missing file or a file that is not a document gives no tree")
    void givesNoTreeForAnUnreadableFile(@TempDir final Path dir) throws IOException {
        assertNull(SpecDocuments.tree(dir.resolve("missing.yaml")));
        assertNull(SpecDocuments.tree(write(dir, "openapi: [unclosed\n")));
        assertArrayEquals("openapi: [unclosed\n".getBytes(StandardCharsets.UTF_8),
                SpecDocuments.bytes(dir.resolve("openapi.yaml")));
    }

    @Test
    @DisplayName("a file that does not parse is tried once until it is edited")
    void triesAnUnparsableFileOnce(@TempDir final Path dir) throws IOException {
        final Path file = write(dir, "openapi: [unclosed\n");
        for (int reader = 0; reader < 5; reader++) {
            assertNull(SpecDocuments.tree(file));
        }
        assertEquals(1, SpecDocuments.treeParses(file));
        write(dir, "openapi: 3.1.0\nx: 1\n");
        assertEquals("3.1.0", java.util.Objects.requireNonNull(SpecDocuments.tree(file)).get("openapi").asText());
        assertEquals(2, SpecDocuments.treeParses(file));
    }

    @Test
    @DisplayName("a document at a URL is read once, with the authorisation it was read with")
    void readsAUrlOnceWithItsAuthorisation() throws IOException {
        final AtomicInteger reads = new AtomicInteger();
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/openapi.yaml", exchange -> {
            reads.incrementAndGet();
            final boolean allowed = "secret".equals(exchange.getRequestHeaders().getFirst("X-Key"));
            final byte[] body = "openapi: 3.1.0\n".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(allowed ? 200 : 401, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            final String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/openapi.yaml";
            assertNull(SpecDocuments.treeAt(url));
            SpecDocuments.remember(url, List.of(new AuthorizationValue("X-Key", "secret", "header")));
            reads.set(0);
            final JsonNode tree = SpecDocuments.treeAt(url);
            assertEquals("3.1.0", java.util.Objects.requireNonNull(tree).get("openapi").asText());
            assertSame(tree, SpecDocuments.treeAt(url));
            assertEquals(1, reads.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("a tree offered for a URL replaces the one kept before")
    void keepsAnOfferedTreeForAUrl() {
        final String url = "http://127.0.0.1:1/openapi.yaml";
        final JsonNode first = JsonNodeFactory.instance.objectNode().put("openapi", "3.2.0");
        final JsonNode second = JsonNodeFactory.instance.objectNode().put("openapi", "3.2.1");
        SpecDocuments.offer(url, first);
        assertSame(first, SpecDocuments.treeAt(url));
        SpecDocuments.offer(url, second);
        assertSame(second, SpecDocuments.treeAt(url));
    }

    @Test
    @DisplayName("a file over the 3 MB default of SnakeYAML gives its tree")
    void readsADocumentLargerThanTheSnakeYamlDefault(@TempDir final Path dir) throws IOException {
        final String text = "openapi: 3.1.0\ninfo: {title: T, description: '" + "x".repeat(3_200_000) + "'}\n";
        final Path file = write(dir, text);

        assertEquals("T", java.util.Objects.requireNonNull(SpecDocuments.tree(file)).at("/info/title").asText());
    }

    @Test
    @DisplayName("the YAML code-point limit is raised when the user has not set one")
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void yamlCodePointLimitIsRaisedWhenUnset() {
        final String before = System.getProperty("maxYamlCodePoints");
        try {
            System.clearProperty("maxYamlCodePoints");
            SpecDocuments.raiseYamlCodePointLimit();
            assertEquals("50000000", System.getProperty("maxYamlCodePoints"));
        } finally {
            restoreProperty(before);
        }
    }

    @Test
    @DisplayName("a YAML code-point limit the user set is left as it is")
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void yamlCodePointLimitKeepsUserValue() {
        final String before = System.getProperty("maxYamlCodePoints");
        try {
            System.setProperty("maxYamlCodePoints", "123");
            SpecDocuments.raiseYamlCodePointLimit();
            assertEquals("123", System.getProperty("maxYamlCodePoints"));
        } finally {
            restoreProperty(before);
        }
    }

    @Test
    @DisplayName("a YAML document over 3 MB parses once the limit is raised")
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void yamlDocumentLargerThanSnakeYamlDefaultParses() {
        final String before = System.getProperty("maxYamlCodePoints");
        try {
            System.clearProperty("maxYamlCodePoints");
            DeserializationUtils.getOptions()
                    .setMaxYamlCodePoints(3 * 1024 * 1024);
            SpecDocuments.raiseYamlCodePointLimit();
            final String yaml = "openapi: 3.0.0\ninfo:\n  title: Large API\n  version: '1'\n"
                    + "  description: '" + "x".repeat(3_200_000) + "'\npaths: {}\n";
            final SwaggerParseResult result =
                    new OpenAPIV3Parser().readContents(yaml, null, new ParseOptions());
            assertNotNull(result.getOpenAPI(), String.valueOf(result.getMessages()));
            assertEquals("Large API", result.getOpenAPI().getInfo().getTitle());
        } finally {
            restoreProperty(before);
        }
    }

    private static void restoreProperty(@Nullable final String value) {
        if (value == null) {
            System.clearProperty("maxYamlCodePoints");
        } else {
            System.setProperty("maxYamlCodePoints", value);
        }
    }
}

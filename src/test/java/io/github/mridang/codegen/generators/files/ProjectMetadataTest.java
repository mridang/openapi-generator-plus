package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

class ProjectMetadataTest {

    private final Map<String, Object> props = new HashMap<>();

    private ProjectMetadata metadata(@Nullable String inputSpec) {
        return new ProjectMetadata(props, inputSpec, LoggerFactory.getLogger(ProjectMetadataTest.class));
    }

    @Test
    @DisplayName("a license identifier the parsed model dropped is read from the document")
    void licenseIdentifierFallsBackToTheDocument(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.1.0
                                info:
                                  title: T
                                  license:
                                    name: Apache 2.0
                                    identifier: Apache-2.0
                                """,
                StandardCharsets.UTF_8);
        metadata(spec.toString()).putLicense(new License().name("Apache 2.0"), false, false);
        assertEquals("Apache-2.0", props.get("licenseId"));
    }

    @Test
    @DisplayName("a license with a name and URL but no identifier keeps its name and URL, not MIT")
    void nonSpdxLicenseKeepsItsNameAndUrl() {
        metadata(null).putLicense(new License().name("Acme Licence").url("https://acme.example/licence"), false, false);
        assertAll(
                () -> assertEquals("Acme Licence", props.get("licenseId")),
                () -> assertEquals("https://acme.example/licence", props.get("licenseUrl")),
                () -> assertEquals(false, props.get("licenseIsSpdx")));
    }

    @Test
    @DisplayName("a non-SPDX license with a name but no URL has an empty license URL, never MIT's")
    void nonSpdxLicenseWithoutUrlHasNoMitLink() {
        metadata(null).putLicense(new License().name("Acme Licence"), false, false);
        assertAll(
                () -> assertEquals("Acme Licence", props.get("licenseId")),
                () -> assertEquals("", props.get("licenseUrl")),
                () -> assertEquals(false, props.get("licenseIsSpdx")));
    }

    @Test
    @DisplayName("an SPDX identifier keeps the URL the document declares for it")
    void spdxLicenseKeepsDeclaredUrl() {
        metadata(null).putLicense(
                new License().name("Apache 2.0").identifier("Apache-2.0").url("https://example.com/apache"),
                false, false);
        assertAll(
                () -> assertEquals("Apache-2.0", props.get("licenseId")),
                () -> assertEquals("https://example.com/apache", props.get("licenseUrl")),
                () -> assertEquals(true, props.get("licenseIsSpdx")));
    }

    @Test
    @DisplayName("a document that declares no license links to the configured license id")
    void undeclaredLicenseLinksToTheConfiguredId() {
        props.put("licenseId", "MIT");
        metadata(null).putLicense(null, false, false);
        assertAll(
                () -> assertEquals("https://opensource.org/licenses/MIT", props.get("licenseUrl")),
                () -> assertEquals(true, props.get("licenseIsSpdx")));
    }

    @Test
    @DisplayName("a license id the caller set wins over the declared license")
    void anExplicitLicenseIdWins() {
        props.put("licenseId", "BSD-3-Clause");
        metadata(null).putLicense(new License().name("Acme Licence"), true, false);
        assertEquals("BSD-3-Clause", props.get("licenseId"));
    }

    @Test
    @DisplayName("a top-level relative server is resolved against the URL a document was loaded from")
    void relativeTopLevelServerResolvesAgainstLoadingUrl() {
        final OpenAPI openAPI = new OpenAPI()
                .addServersItem(new Server().url("/"))
                .addServersItem(new Server().url("./v1"));
        metadata("https://example.com/specs/pet.yaml").resolveServers(openAPI);
        assertAll(
                () -> assertEquals("https://example.com/", openAPI.getServers().get(0).getUrl()),
                () -> assertEquals("https://example.com/specs/v1", openAPI.getServers().get(1).getUrl()));
    }

    @Test
    @DisplayName("a top-level relative server in a file is kept as written")
    void relativeTopLevelServerInAFileIsKept() {
        final OpenAPI openAPI = new OpenAPI().addServersItem(new Server().url("/"));
        metadata("/tmp/openapi.yaml").resolveServers(openAPI);
        assertEquals("/", openAPI.getServers().get(0).getUrl());
    }

    @Test
    @DisplayName("a relative operation-level server is resolved against the top-level server")
    void relativeOperationServerResolvesAgainstTopLevel() {
        final Operation operation = new Operation().addServersItem(new Server().url("./archive"));
        final OpenAPI openAPI = new OpenAPI()
                .servers(List.of(new Server().url("https://api.example.com/v1/")))
                .paths(new Paths().addPathItem("/items", new PathItem().get(operation)));
        metadata(null).resolveServers(openAPI);
        assertEquals("https://api.example.com/v1/archive", operation.getServers().get(0).getUrl());
    }

    @Test
    @DisplayName("a document with no info metadata leaves the info block out")
    void infoBlockIsAbsentWithoutMetadata() {
        metadata(null).putInfo(new Info().title("Bare").version("1"));
        assertAll(
                () -> assertEquals(false, props.get("hasInfoBlock")),
                () -> assertFalse(props.containsKey("infoContactName")),
                () -> assertFalse(props.containsKey("appSummary")));
    }

    @Test
    void theTitleAndTheLicenseAreSpelledForEachPlaceThatPrintsThem() {
        final Map<String, Object> data = new java.util.HashMap<>(
                Map.of("appName", "escaped", "licenseId", "Lic & <B> \"q\"", "licenseUrl", "https://x/l?a=1&b=2"));
        ProjectMetadata.putTexts(data, "Cats & <Dogs>\n'x'", text -> "L(" + text + ")", text -> "J(" + text + ")");
        assertEquals("Cats & \\<Dogs> 'x'", data.get("appNameMarkdown"));
        assertEquals("Lic & \\<B> \"q\"", data.get("licenseIdMarkdown"));
        assertEquals("Lic & <B> \"q\"", data.get("licenseIdLine"));
        assertEquals("L(https://x/l?a=1&b=2)", data.get("licenseUrlLiteral"));
        assertEquals("J(Lic & <B> \"q\")", data.get("licenseIdJson"));
        assertEquals("<![CDATA[https://x/l?a=1&b=2]]>", data.get("licenseUrlXml"));
        ProjectMetadata.putTexts(data, null, text -> text, text -> text);
        assertEquals("escaped", data.get("appNameMarkdown"));
    }
}

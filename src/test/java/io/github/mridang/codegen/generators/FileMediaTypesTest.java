package io.github.mridang.codegen.generators;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class FileMediaTypesTest {

    @Test
    void everyExtensionIsListedOnceInLowerCaseWithAMediaType() {
        assertThat(FileMediaTypes.rows()).extracting(FileMediaTypes.Row::extension).doesNotHaveDuplicates();
        assertThat(FileMediaTypes.rows()).allSatisfy(row -> {
            assertThat(row.extension()).matches("[a-z0-9]+");
            assertThat(row.upperExtension()).isEqualToIgnoringCase(row.extension()).matches("[A-Z0-9]+");
            assertThat(row.mediaType()).matches("(application|audio|image|text|video)/[a-z0-9.+-]+");
        });
    }

    /** Every language prints the shared rows; none keeps a table or a library lookup of its own. */
    @Test
    void theTransportOfEveryLanguagePrintsTheSharedTable() throws IOException {
        final Path templates = Path.of("src/main/resources/templates");
        for (final String template : List.of(
                "java/default_api_client.mustache",
                "kotlin/default_api_client.mustache",
                "csharp/default_api_client.mustache",
                "php/abstract_api_client.mustache",
                "python/default_api_client.mustache",
                "ruby/default_api_client.mustache",
                "node/abstract_api_client.mustache",
                "dart/abstract_api_client.mustache",
                "go/base_api.mustache",
                "rust/default_api_client.mustache",
                "swift/base_api.mustache",
                "elixir/default_api_client.mustache")) {
            assertThat(Files.readString(templates.resolve(template)))
                    .as(template)
                    .containsOnlyOnce("{{#fileMediaTypes}}")
                    .doesNotContain("probeContentType", "guessContentTypeFromName", "TypeByExtension", "MIME::Types")
                    .doesNotContain("Component\\Mime", "mime_content_type", "mimetypes.", "MIME.from_path", "package:mime");
        }
    }
}

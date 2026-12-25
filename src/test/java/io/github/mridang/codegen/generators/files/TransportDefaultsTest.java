package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TransportDefaultsTest {

    @Test
    void theDefaultsOfTheTwelveClients() {
        final TransportDefaults defaults = new TransportDefaults();
        assertEquals(2, defaults.maxRetries());
        assertEquals(60, defaults.timeoutSeconds());
        assertEquals("60000", defaults.timeoutMillis());
        assertEquals("60_000", defaults.timeoutMillisGrouped());
        assertEquals(20, defaults.maxRedirects());
    }

    @Test
    @DisplayName("no transport template writes a default by hand")
    void noTemplateWritesADefault() throws IOException {
        final Pattern typed = Pattern.compile("60_?000|(?i:max_?retries)\\b[^.;]*?(?:=|:|\\?\\?|--|- `|\\() *[`{<+]*2\\b"
                + "|(?i:max_?redirects) *(?:\\?\\?|\\|\\||\\?:) *\\d");
        final List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (final Path file : files.filter(f -> f.endsWith("transport_options.mustache")
                    || f.toString().matches(".*api_client\\.mustache")).sorted().toList()) {
                final boolean options = file.endsWith("transport_options.mustache");
                for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if ((options || line.toLowerCase(java.util.Locale.ROOT).contains("redirects")) && typed.matcher(line).find()) {
                        found.add(file + " " + line.strip());
                    }
                }
            }
        }
        assertEquals(List.of(), found, "print the value of transportDefaults");
    }
}

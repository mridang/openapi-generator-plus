package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.csharp.BetterCSharpCodegen;
import io.github.mridang.codegen.generators.dart.BetterDartCodegen;
import io.github.mridang.codegen.generators.elixir.BetterElixirCodegen;
import io.github.mridang.codegen.generators.go.BetterGoCodegen;
import io.github.mridang.codegen.generators.java.BetterJavaCodegen;
import io.github.mridang.codegen.generators.kotlin.BetterKotlinCodegen;
import io.github.mridang.codegen.generators.node.BetterNodeCodegen;
import io.github.mridang.codegen.generators.php.BetterPHPCodegen;
import io.github.mridang.codegen.generators.python.BetterPythonCodegen;
import io.github.mridang.codegen.generators.ruby.BetterRubyCodegen;
import io.github.mridang.codegen.generators.rust.BetterRustCodegen;
import io.github.mridang.codegen.generators.swift.BetterSwiftCodegen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.DefaultCodegen;

class PackageOptionsTest {

    private static Map<String, Object> read(Map<String, Object> given) {
        final Map<String, Object> values = new HashMap<>(given);
        PackageOptions.read(values);
        return values;
    }

    private static Map<String, AbstractBetterCodegen> generators() {
        final Map<String, AbstractBetterCodegen> all = new TreeMap<>();
        all.put("csharp", new BetterCSharpCodegen());
        all.put("dart", new BetterDartCodegen());
        all.put("elixir", new BetterElixirCodegen());
        all.put("go", new BetterGoCodegen());
        all.put("java", new BetterJavaCodegen());
        all.put("kotlin", new BetterKotlinCodegen());
        all.put("node", new BetterNodeCodegen());
        all.put("php", new BetterPHPCodegen());
        all.put("python", new BetterPythonCodegen());
        all.put("ruby", new BetterRubyCodegen());
        all.put("rust", new BetterRustCodegen());
        all.put("swift", new BetterSwiftCodegen());
        return all;
    }

    @Test
    void theHomePageFallsBackToTheRepository() {
        assertEquals("https://example.com/repo", read(Map.of("repositoryUrl", " https://example.com/repo ")).get("homepageUrl"));
        assertEquals(
                "https://example.com",
                read(Map.of("repositoryUrl", "https://example.com/repo", "homepageUrl", "https://example.com"))
                        .get("homepageUrl"));
        assertEquals(
                "https://example.com/repo",
                read(Map.of("repositoryUrl", "https://example.com/repo", "homepageUrl", " ")).get("homepageUrl"));
    }

    @Test
    void aBlankValueCountsAsAbsent() {
        assertEquals(
                Map.of(),
                read(Map.of(
                        "repositoryUrl", "", "homepageUrl", " ", "documentationUrl", "\t", "issueTrackerUrl", "",
                        "authors", " , ", "licenseId", "", "licenseUrl", " ")));
    }

    @Test
    void theAuthorsAreSplitOnACommaOnly() {
        assertEquals(List.of("Ada", "Bob; Eve"), PackageOptions.authors(" Ada ,Bob; Eve,, "));
        assertEquals(List.of("Ada", "Bob"), PackageOptions.authors(List.of(" Ada ", "Bob", " ")));
        assertEquals(List.of(), PackageOptions.authors(null));
        assertEquals("Ada, Bob", read(Map.of("authors", "Ada,Bob,")).get("authors"));
    }

    @Test
    void theLicenseIsReadUnderItsManifestNameToo() {
        assertEquals("Apache-2.0", read(Map.of("license", "Apache-2.0")).get("licenseId"));
        assertEquals("MIT", read(Map.of("license", "Apache-2.0", "licenseId", "MIT")).get("licenseId"));
    }

    @Test
    void everyGeneratorRegistersEachSharedOptionOnceWithOneText() {
        final List<CliOption> shared = new ArrayList<>();
        PackageOptions.register(shared);
        generators().forEach((language, generator) -> {
            for (final CliOption option : shared) {
                assertEquals(
                        List.of(option.getDescription()),
                        generator.cliOptions().stream()
                                .filter(each -> each.getOpt().equals(option.getOpt()))
                                .map(CliOption::getDescription)
                                .toList(),
                        language + " " + option.getOpt());
            }
        });
    }

    @Test
    void everyLanguagePageListsEveryOptionTheGeneratorRegisters() throws IOException {
        for (final Map.Entry<String, AbstractBetterCodegen> entry : generators().entrySet()) {
            final String page = Files.readString(Path.of("docs", "languages", entry.getKey() + ".md"));
            final List<String> upstream =
                    new DefaultCodegen().cliOptions().stream().map(CliOption::getOpt).toList();
            for (final CliOption option : entry.getValue().cliOptions()) {
                if (upstream.contains(option.getOpt())) {
                    continue;
                }
                assertTrue(
                        page.contains("`" + option.getOpt() + "`"),
                        "docs/languages/" + entry.getKey() + ".md does not list the option " + option.getOpt());
            }
        }
    }

    @Test
    void aNameInAListMayContainAComma() {
        final java.util.Map<String, Object> values = new java.util.HashMap<>();
        values.put(PackageOptions.AUTHORS, java.util.List.of("Doe, Jane", "Ada"));
        PackageOptions.read(values);
        assertEquals(java.util.List.of("Doe, Jane", "Ada"), PackageOptions.authorNames(values));
        assertEquals("Doe, Jane, Ada", values.get(PackageOptions.AUTHORS));
    }
}

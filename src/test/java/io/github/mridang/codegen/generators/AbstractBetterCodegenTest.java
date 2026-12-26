package io.github.mridang.codegen.generators;

import io.github.mridang.codegen.generators.model.EnumValueKind;
import io.github.mridang.codegen.generators.model.DiscriminatorWiring;
import io.github.mridang.codegen.generators.files.LineLengthDirectives;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import java.util.LinkedHashMap;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.ErrorResponses;
import io.github.mridang.codegen.generators.model.CodeNames;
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
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import org.openapitools.codegen.CodegenComposedSchemas;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.DefaultCodegen;
import org.openapitools.codegen.model.EnumVarMap;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.CodegenServer;
import org.openapitools.codegen.CodegenServerVariable;

/**
 * Covers the identifier, enum literal and per-operation server naming that
 * {@link AbstractBetterCodegen} computes once for all twelve languages.
 */
class AbstractBetterCodegenTest {

    @Test
    @DisplayName("a language's reserved words are read-only, so the static constant holding them cannot change")
    void loadedReservedWordsAreReadOnly() {
        final Set<String> words = AbstractBetterCodegen.loadReservedWords("/reserved-words/go.txt");

        assertTrue(words.contains("func"));
        assertThrows(UnsupportedOperationException.class, () -> words.add("extra"));
    }

    private static final Map<String, Supplier<AbstractBetterCodegen>> CODEGENS =
            Map.ofEntries(
                    Map.entry("java", BetterJavaCodegen::new),
                    Map.entry("kotlin", BetterKotlinCodegen::new),
                    Map.entry("csharp", BetterCSharpCodegen::new),
                    Map.entry("php", BetterPHPCodegen::new),
                    Map.entry("python", BetterPythonCodegen::new),
                    Map.entry("ruby", BetterRubyCodegen::new),
                    Map.entry("node", BetterNodeCodegen::new),
                    Map.entry("dart", BetterDartCodegen::new),
                    Map.entry("go", BetterGoCodegen::new),
                    Map.entry("rust", BetterRustCodegen::new),
                    Map.entry("swift", BetterSwiftCodegen::new),
                    Map.entry("elixir", BetterElixirCodegen::new));

    private static AbstractBetterCodegen codegen(String language) {
        return Objects.requireNonNull(CODEGENS.get(language)).get();
    }

    /* Each row: language, raw spec value, the exact source literal. A
       double-quoted language escapes " and leaves ' alone, a single-quoted one
       the reverse; ruby and php keep a raw newline; kotlin and dart escape $,
       elixir #{; csharp's template supplies the quotes itself. */
    private static List<List<String>> enumLiterals() {
        final List<List<String>> rows = new ArrayList<>();
        for (final String lang : List.of("java", "kotlin", "go", "rust", "swift", "elixir")) {
            rows.add(List.of(lang, "o'clock", "\"o'clock\""));
            rows.add(List.of(lang, "a\\b", "\"a\\\\b\""));
            rows.add(List.of(lang, "say \"hi\"", "\"say \\\"hi\\\"\""));
            rows.add(List.of(lang, "a\nb", "\"a\\nb\""));
        }
        for (final String lang : List.of("python", "ruby", "php", "dart", "node")) {
            rows.add(List.of(lang, "o'clock", "'o\\'clock'"));
            rows.add(List.of(lang, "a\\b", "'a\\\\b'"));
            rows.add(List.of(lang, "say \"hi\"", "'say \"hi\"'"));
        }
        for (final String lang : List.of("python", "dart", "node")) {
            rows.add(List.of(lang, "a\nb", "'a\\nb'"));
        }
        rows.add(List.of("ruby", "a\nb", "\"a\\nb\""));
        rows.add(List.of("php", "a\nb", "\"a\\nb\""));
        rows.add(List.of("csharp", "o'clock", "o'clock"));
        rows.add(List.of("csharp", "a\\b", "a\\\\b"));
        rows.add(List.of("csharp", "say \"hi\"", "say \\\"hi\\\""));
        rows.add(List.of("csharp", "a\\\"b", "a\\\\\\\"b"));
        rows.add(List.of("csharp", "a\nb", "a\\nb"));
        rows.add(List.of("kotlin", "$eq", "\"\\$eq\""));
        rows.add(List.of("kotlin", "gold\uFEFF", "\"gold\\uFEFF\""));
        rows.add(List.of("dart", "$eq", "'\\$eq'"));
        rows.add(List.of("java", "$eq", "\"$eq\""));
        rows.add(List.of("elixir", "#{x}", "\"\\#{x}\""));
        rows.add(List.of("ruby", "#{x}", "'#{x}'"));
        rows.add(List.of("swift", "\\(x)", "\"\\\\(x)\""));
        return rows;
    }

    @Test
    @DisplayName("a string enum literal evaluates to exactly the spec value")
    void enumLiteralIsEscapedNotStripped() {
        final List<Executable> checks = new ArrayList<>();
        for (final List<String> row : enumLiterals()) {
            checks.add(() -> assertEquals(
                    row.get(2), codegen(row.get(0)).toEnumValue(row.get(1), "string"), row.toString()));
        }
        assertAll(checks);
    }

    /**
     * Each row: language, the wire name, and the body the language's default quote gives, the body
     * for a double-quoted literal and the body for a single-quoted one. A wire name is the text a
     * literal must evaluate to, so each body is checked against what the language's literal reads.
     */
    private static List<List<String>> wireNameBodies() {
        final List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("kotlin", "$parent", "\\$parent", "\\$parent", "\\$parent"));
        rows.add(List.of("kotlin", "#{x}", "#{x}", "#{x}", "#{x}"));
        rows.add(List.of("kotlin", "\\(x)", "\\\\(x)", "\\\\(x)", "\\\\(x)"));
        rows.add(List.of("kotlin", "o'clock", "o'clock", "o'clock", "o\\'clock"));
        rows.add(List.of("kotlin", "say \"hi\"", "say \\\"hi\\\"", "say \\\"hi\\\"", "say \"hi\""));
        rows.add(List.of("kotlin", "a\\b", "a\\\\b", "a\\\\b", "a\\\\b"));
        rows.add(List.of("kotlin", "a\nb", "a\\nb", "a\\nb", "a\\nb"));
        rows.add(List.of("java", "$parent", "$parent", "$parent", "$parent"));
        rows.add(List.of("java", "say \"hi\"", "say \\\"hi\\\"", "say \\\"hi\\\"", "say \"hi\""));
        rows.add(List.of("dart", "$parent", "\\$parent", "\\$parent", "\\$parent"));
        rows.add(List.of("dart", "o'clock", "o\\'clock", "o'clock", "o\\'clock"));
        rows.add(List.of("dart", "a\\b", "a\\\\b", "a\\\\b", "a\\\\b"));
        rows.add(List.of("swift", "\\(x)", "\\\\(x)", "\\\\(x)", "\\\\(x)"));
        rows.add(List.of("swift", "say \"hi\"", "say \\\"hi\\\"", "say \\\"hi\\\"", "say \"hi\""));
        rows.add(List.of("elixir", "#{x}", "\\#{x}", "\\#{x}", "\\#{x}"));
        rows.add(List.of("elixir", "$parent", "$parent", "$parent", "$parent"));
        rows.add(List.of("elixir", "\\(x)", "\\\\(x)", "\\\\(x)", "\\\\(x)"));
        rows.add(List.of("ruby", "#{x}", "#{x}", "\\#{x}", "#{x}"));
        rows.add(List.of("ruby", "o'clock", "o\\'clock", "o'clock", "o\\'clock"));
        rows.add(List.of("ruby", "a\\b", "a\\\\b", "a\\\\b", "a\\\\b"));
        rows.add(List.of("php", "$parent", "$parent", "\\$parent", "$parent"));
        rows.add(List.of("php", "o'clock", "o\\'clock", "o'clock", "o\\'clock"));
        rows.add(List.of("node", "$parent", "$parent", "$parent", "$parent"));
        rows.add(List.of("node", "o'clock", "o\\'clock", "o'clock", "o\\'clock"));
        rows.add(List.of("python", "o'clock", "o\\'clock", "o'clock", "o\\'clock"));
        rows.add(List.of("python", "a\nb", "a\\nb", "a\\nb", "a\\nb"));
        // Every language: a tab, both quotes, and a control character without a short escape (#594).
        rows.add(List.of("java", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("java", "'\"", "'\\\"", "'\\\"", "\\'\""));
        rows.add(List.of("java", "a\u0001", "a\\u0001", "a\\u0001", "a\\u0001"));
        rows.add(List.of("kotlin", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("kotlin", "'\"", "'\\\"", "'\\\"", "\\'\""));
        rows.add(List.of("kotlin", "a\u0001", "a\\u0001", "a\\u0001", "a\\u0001"));
        rows.add(List.of("csharp", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("csharp", "'\"", "'\\\"", "'\\\"", "\\'\""));
        rows.add(List.of("csharp", "a\u0001", "a\\u0001", "a\\u0001", "a\\u0001"));
        rows.add(List.of("php", "a\tb", "a\tb", "a\\tb", "a\tb"));
        rows.add(List.of("php", "'\"", "\\'\"", "'\\\"", "\\'\""));
        rows.add(List.of("php", "a\u0001", "a\u0001", "a\\x01", "a\u0001"));
        rows.add(List.of("python", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("python", "'\"", "\\'\"", "'\\\"", "\\'\""));
        rows.add(List.of("python", "a\u0001", "a\\u0001", "a\\u0001", "a\\u0001"));
        rows.add(List.of("ruby", "a\tb", "a\tb", "a\\tb", "a\tb"));
        rows.add(List.of("ruby", "'\"", "\\'\"", "'\\\"", "\\'\""));
        rows.add(List.of("ruby", "a\u0001", "a\u0001", "a\\u0001", "a\u0001"));
        rows.add(List.of("node", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("node", "'\"", "\\'\"", "'\\\"", "\\'\""));
        rows.add(List.of("node", "a\u0001", "a\u0001", "a\u0001", "a\u0001"));
        rows.add(List.of("dart", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("dart", "'\"", "\\'\"", "'\\\"", "\\'\""));
        rows.add(List.of("dart", "a\u0001", "a\u0001", "a\u0001", "a\u0001"));
        rows.add(List.of("go", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("go", "'\"", "'\\\"", "'\\\"", "\\'\""));
        rows.add(List.of("go", "a\u0001", "a\\x01", "a\\x01", "a\\x01"));
        rows.add(List.of("rust", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("rust", "'\"", "'\\\"", "'\\\"", "\\'\""));
        rows.add(List.of("rust", "a\u0001", "a\\u{0001}", "a\\u{0001}", "a\\u{0001}"));
        rows.add(List.of("swift", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("swift", "'\"", "'\\\"", "'\\\"", "\\'\""));
        rows.add(List.of("swift", "a\u0001", "a\\u{0001}", "a\\u{0001}", "a\\u{0001}"));
        rows.add(List.of("elixir", "a\tb", "a\\tb", "a\\tb", "a\\tb"));
        rows.add(List.of("elixir", "'\"", "'\\\"", "'\\\"", "\\'\""));
        rows.add(List.of("elixir", "a\u0001", "a\u0001", "a\u0001", "a\u0001"));
        return rows;
    }

    @Test
    @DisplayName("a wire name is escaped for the inside of each quote kind of every language's literal")
    void wireNameIsEscapedForItsLiteral() {
        final List<Executable> checks = new ArrayList<>();
        for (final List<String> row : wireNameBodies()) {
            final AbstractBetterCodegen generator = codegen(row.get(0));
            checks.add(() -> assertAll(
                    () -> assertEquals(row.get(2), generator.stringLiteralBody(row.get(1)), row + " default"),
                    () -> assertEquals(row.get(3), generator.stringLiteralBody(row.get(1), '"'), row + " double"),
                    () -> assertEquals(row.get(4), generator.stringLiteralBody(row.get(1), '\''), row + " single")));
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("an enum value that sanitises to nothing or a number still names a legal constant")
    void enumConstantNamesAreLegalIdentifiers() {
        final List<Executable> checks = new ArrayList<>();
        for (final String language : CODEGENS.keySet()) {
            final AbstractBetterCodegen codegen = codegen(language);
            for (final String value : List.of(" ", "@@", "1st", "a-b")) {
                final String name = codegen.toEnumVarName(value, "string");
                checks.add(() -> assertFalse(name.isEmpty(), language + " " + value));
                checks.add(() -> assertTrue(
                        Character.isLetter(name.charAt(0)), language + " " + value + " -> " + name));
            }
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("the empty and number-leading enum fallbacks are deterministic")
    void enumConstantFallbacks() {
        final AbstractBetterCodegen java = codegen("java");
        assertEquals("SPACE_1", java.toEnumVarName(" ", "String"));
        assertEquals("SPACE_2", java.toEnumVarName("  ", "String"));
        assertEquals("VALUE_0040_0040", java.toEnumVarName("@@", "String"));
        assertEquals("N1ST", java.toEnumVarName("1st", "String"));
        assertEquals("n1st", codegen("dart").toEnumVarName("1st", "String"));
    }

    @Test
    @DisplayName("a constructor parameter named after a reserved word is escaped and an ordinary one is kept")
    void constructorParameterNamedAfterAReservedWordIsEscaped() {
        assertEquals("_type", codegen("go").constructorParameterName("type"));
        assertEquals("_event", codegen("csharp").constructorParameterName("event"));
        assertEquals("tripId", codegen("go").constructorParameterName("tripId"));
    }

    @Test
    @DisplayName("an inline enum on a reserved-word property drops the escape underscore")
    void inlineEnumNameDropsTheEscapeUnderscore() {
        final AbstractBetterCodegen java = codegen("java");
        final org.openapitools.codegen.CodegenProperty escaped =
                new org.openapitools.codegen.CodegenProperty();
        escaped.name = "_class";
        assertEquals("ClassEnum", java.toEnumName(escaped));
        final org.openapitools.codegen.CodegenProperty plain =
                new org.openapitools.codegen.CodegenProperty();
        plain.name = "status";
        assertEquals("StatusEnum", java.toEnumName(plain));
        final org.openapitools.codegen.CodegenProperty dart = new org.openapitools.codegen.CodegenProperty();
        dart.name = "class_";
        assertEquals("ClassEnum", codegen("dart").toEnumName(dart));
    }

    /* Row: language, raw name, variable name, parameter name. */
    private static List<List<String>> numberLeadingNames() {
        return List.of(
                List.of("java", "2fa", "n2fa", "n2fa"),
                List.of("kotlin", "2fa", "n2fa", "n2fa"),
                List.of("csharp", "2fa", "N2fa", "n2fa"),
                List.of("go", "2fa", "N2fa", "n2fa"),
                List.of("python", "2ndPage", "n2nd_page", "n2nd_page"),
                List.of("ruby", "2ndPage", "n2nd_page", "n2nd_page"),
                List.of("dart", "2fa", "n2fa", "n2fa"),
                List.of("swift", "2fa", "n2fa", "n2fa"),
                List.of("elixir", "2fa", "n2fa", "n2fa"),
                List.of("rust", "2fa", "n2fa", "n2fa"),
                List.of("node", "2fa", "n2fa", "n2fa"),
                List.of("php", "2fa", "n2fa", "n2fa"));
    }

    @Test
    @DisplayName("a name starting with a number gets the letter n, never an escape")
    void numberLeadingNamesGetLetterPrefix() {
        final List<Executable> checks = new ArrayList<>();
        for (final List<String> row : numberLeadingNames()) {
            final AbstractBetterCodegen codegen = codegen(row.get(0));
            checks.add(() -> assertEquals(row.get(2), codegen.toVarName(row.get(1)), row.toString()));
            checks.add(() -> assertEquals(row.get(3), codegen.toParamName(row.get(1)), row.toString()));
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("an OAS 3.1 nullable map is a nullable map of its value type, not the any-type")
    void nullableOas31MapIsANullableMap() {
        final io.swagger.v3.oas.models.media.Schema<Object> map = new io.swagger.v3.oas.models.media.Schema<>();
        map.setTypes(new java.util.LinkedHashSet<>(List.of("object", "null")));
        map.setAdditionalProperties(new io.swagger.v3.oas.models.media.StringSchema());

        final CodegenProperty property = codegen("java").fromProperty("metadata", map, true, false);

        assertTrue(property.isContainer);
        assertTrue(property.isMap);
        assertTrue(property.isNullable);
        assertFalse(property.isAnyType);
        assertEquals("String", property.items.dataType);
    }

    @Test
    @DisplayName("a copy of a container property keeps its own items when a language post-processes the original")
    void copyOfAContainerPropertyKeepsItsOwnItems() {
        final io.swagger.v3.oas.models.media.ArraySchema tags =
                new io.swagger.v3.oas.models.media.ArraySchema();
        tags.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        final io.swagger.v3.oas.models.media.ObjectSchema holder =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("tags", tags);
        final AbstractBetterCodegen codegen = codegen("dart");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(new io.swagger.v3.oas.models.Components()));
        final CodegenModel model = codegen.fromModel("Holder", holder);
        final CodegenProperty property = model.vars.get(0);
        final CodegenProperty copy = property.clone();

        codegen.postProcessModelProperty(model, property);
        property.items.dataType = "Changed";

        assertEquals("String", copy.items.dataType);
    }

    @Test
    @DisplayName("the optional copy of a container property takes the items the language set on the vars copy")
    void optionalCopyOfAContainerPropertyTakesTheItemsOfTheVarsCopy() {
        final io.swagger.v3.oas.models.media.ArraySchema tags =
                new io.swagger.v3.oas.models.media.ArraySchema();
        tags.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        final io.swagger.v3.oas.models.media.ObjectSchema holder =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("tags", tags);
        final AbstractBetterCodegen codegen = codegen("dart");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(new io.swagger.v3.oas.models.Components()));
        final CodegenModel model = codegen.fromModel("Holder", holder);
        model.vars.get(0).items.dataType = "Changed";

        codegen.postProcessAllModels(Map.of("Holder", modelsMapOf(model)));

        assertEquals("Changed", model.optionalVars.get(0).items.dataType);
    }

    @Test
    @DisplayName("a composed schema the normaliser left with a scalar type and no member declares no model")
    void aComposedSchemaWithNoMembersAndAScalarTypeDeclaresNoModel() {
        final io.swagger.v3.oas.models.media.ComposedSchema code =
                new io.swagger.v3.oas.models.media.ComposedSchema();
        code.setType("string");
        final io.swagger.v3.oas.models.media.ObjectSchema holder =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("code", new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Code"));
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("Code", code).addSchemas("Holder", holder)));
        final Map<String, ModelsMap> models = new java.util.HashMap<>();
        models.put("Code", modelsMapOf(codegen.fromModel("Code", code)));
        models.put("Holder", modelsMapOf(codegen.fromModel("Holder", holder)));

        final Map<String, ModelsMap> processed = codegen.postProcessAllModels(models);

        assertFalse(processed.containsKey("Code"));
        assertTrue(processed.containsKey("Holder"));
    }

    @Test
    void aClassNameIsAskedAgainAfterTheNumberingChanges() {
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components()
                        .addSchemas("Tag", withText())
                        .addSchemas("tag", withText())));
        codegen.assignUniqueModelNames(List.of("Tag", "tag"));
        assertEquals("Tag2", codegen.toModelName("tag"));
        assertEquals("Tag2", codegen.toModelName("tag"));

        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("tag", withText())));
        codegen.assignUniqueModelNames(List.of("tag"));

        assertEquals("Tag", codegen.toModelName("tag"));
    }

    /**
     * The run on one thread is serial in every stage, so it is the reference. The matrix has enough models for
     * several units of each stage, and the templates of Kotlin print through lambdas.
     */
    @Test
    void generatingOnOneThreadOnThreeAndOnEightGivesTheSameFiles(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root)
            throws java.io.IOException {
        final java.nio.file.Path matrix = root.resolve("matrix.json");
        ShapeMatrixGenerator.main(new String[] {"3.1", matrix.toString()});
        for (final String language : java.util.List.of("java", "php", "kotlin", "go")) {
            final java.util.List<java.nio.file.Path> runs = new java.util.ArrayList<>();
            for (final String threads : new String[] {"1", "3", "8"}) {
                final java.nio.file.Path out = root.resolve(language + "-" + runs.size());
                ClientGenerator.generateClient(language + "-plus",
                        java.util.Map.of("skipFormatter", "true", "generationThreads", threads), out,
                        matrix.toString());
                runs.add(out);
            }
            final java.util.Map<String, String> serial = tree(runs.get(0));
            assertTrue(serial.size() > 2000, language + ": " + serial.size());
            assertEquals(serial, tree(runs.get(1)), language);
            assertEquals(serial, tree(runs.get(2)), language);
        }
    }

    /** Our names skip the patterns of upstream when they would pass unchanged, so the answers are held against upstream. */
    @Test
    void aNameIsSanitisedAsUpstreamDoes() {
        final org.openapitools.codegen.DefaultCodegen upstream = new org.openapitools.codegen.DefaultCodegen();
        final AbstractBetterCodegen ours = codegen("go");
        for (final String name : java.util.Arrays.asList(null, "", "$", "$ref", "plain", "Plain_9", "9lives", "_", "a-b", "a.b", "a b",
                "a[]", "a[b][c]", "f(x)", "x|y", "/a/b", "a\\b", "ns:key", "naïve", "имя", "a\nb", "a\"b", "ａ", "٣")) {
            assertEquals(upstream.sanitizeName(name), ours.sanitizeName(name), name);
            assertEquals(upstream.sanitizeName(name, "[^a-z]"), ours.sanitizeName(name, "[^a-z]"), name);
            assertEquals(upstream.sanitizeName(name, "\\W", new ArrayList<>(List.of("\\."))),
                    ours.sanitizeName(name, "\\W", new ArrayList<>(List.of("\\."))), name);
        }
    }

    /** Each model has fields that clash once they are cased, so a thread that sees another's names numbers its own wrong. */
    @Test
    @SuppressWarnings("rawtypes")
    void modelsBuiltOnSeveralThreadsHaveTheNamesASerialRunGivesThem() {
        final java.util.Map<String, io.swagger.v3.oas.models.media.Schema> schemas = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 400; i++) {
            final io.swagger.v3.oas.models.media.ObjectSchema model = new io.swagger.v3.oas.models.media.ObjectSchema();
            for (final String name : List.of("na_me", "naMe", "na-me", "other" + i % 7, "Other" + i % 7)) {
                model.addProperty(name, new io.swagger.v3.oas.models.media.StringSchema());
            }
            schemas.put("Model" + i, model);
        }
        final AbstractBetterCodegen codegen = codegen("go");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components().schemas(schemas)));
        codegen.assignUniqueModelNames(schemas.keySet());
        final java.util.function.Supplier<List<String>> names = () ->
                io.github.mridang.codegen.generators.files.GenerationPool.shared().map(
                        new java.util.ArrayList<>(schemas.keySet()),
                        name -> codegen.fromModel(name, java.util.Objects.requireNonNull(schemas.get(name))).vars.stream()
                                .map(var -> var.name).collect(java.util.stream.Collectors.joining(" ")));
        final List<String> serial = io.github.mridang.codegen.generators.files.GenerationPool.serially(names);
        assertEquals(5, java.util.Set.of(serial.get(0).split(" ")).size(), serial.get(0));
        for (int run = 0; run < 5; run++) {
            assertEquals(serial, names.get());
        }
    }

    private static java.util.Map<String, String> tree(java.nio.file.Path dir) throws java.io.IOException {
        final java.util.Map<String, String> files = new java.util.TreeMap<>();
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(dir)) {
            for (final java.nio.file.Path file : walk.filter(java.nio.file.Files::isRegularFile)
                    .collect(java.util.stream.Collectors.toList())) {
                files.put(dir.relativize(file).toString(), java.nio.file.Files.readString(file));
            }
        }
        return files;
    }

    private static io.swagger.v3.oas.models.media.ObjectSchema withText() {
        final io.swagger.v3.oas.models.media.ObjectSchema model = new io.swagger.v3.oas.models.media.ObjectSchema();
        model.addProperty("text", new io.swagger.v3.oas.models.media.StringSchema());
        return model;
    }

    @Test
    @DisplayName("a string schema declares no class, so a model named like it keeps the plain class name")
    void aSchemaThatDeclaresNoModelDoesNotNumberAModelNamedLikeIt() {
        final io.swagger.v3.oas.models.media.ObjectSchema model =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        model.addProperty("text", new io.swagger.v3.oas.models.media.StringSchema());
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components()
                        .addSchemas("Tag", new io.swagger.v3.oas.models.media.StringSchema())
                        .addSchemas("tag", model)));

        codegen.assignUniqueModelNames(List.of("Tag", "tag"));

        assertEquals("Tag", codegen.toModelName("tag"));
    }

    @Test
    @DisplayName("a model import names the file of its own class when a schema key with the same name holds another class")
    void modelImportNamesTheFileOfItsClassWhenAKeyCollides() {
        final AbstractBetterCodegen codegen = codegen("python");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(new io.swagger.v3.oas.models.Components()));
        final CodegenModel component = codegen.fromModel("link", new io.swagger.v3.oas.models.media.ObjectSchema());
        component.classname = "Link";
        final CodegenModel inline = codegen.fromModel("Link", new io.swagger.v3.oas.models.media.ObjectSchema());
        inline.classname = "Link2";
        codegen.assignUniqueModelNames(List.of("link", "Link"));

        codegen.postProcessAllModels(Map.of("link", modelsMapOf(component), "Link", modelsMapOf(inline)));

        assertTrue(codegen.toModelImport("Link").endsWith(".link import Link"), codegen.toModelImport("Link"));
    }

    @Test
    @DisplayName("a property of an enum component whose class name differs from its key still gets the raw type")
    void anEnumRefPropertyOfARenamedComponentGetsItsRawType() {
        final io.swagger.v3.oas.models.media.StringSchema phase =
                new io.swagger.v3.oas.models.media.StringSchema();
        phase.setEnum(List.of("warmup", "steady"));
        final io.swagger.v3.oas.models.media.ObjectSchema holder =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("phase", new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Phase-2"));
        final AbstractBetterCodegen codegen = codegen("dart");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("Phase-2", phase)));
        final CodegenModel model = codegen.fromModel("Holder", holder);
        final CodegenProperty property = model.vars.get(0);
        property.isEnumRef = true;
        property.complexType = codegen.toModelName("Phase-2");
        property.vendorExtensions.remove("enumRawType");

        codegen.postProcessModels(modelsMapOf(model));

        assertEquals("String", model.vars.get(0).vendorExtensions.get("enumRawType"));
    }

    @Test
    @DisplayName("the shared model result is reused on every ask while the components do not change")
    void sharedModelResultIsReusedWhileTheComponentsDoNotChange() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema())));

        final Object first = codegen.sharedModels();

        assertSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when a component key is swapped for another at the same size")
    void sharedModelResultIsRebuiltWhenAComponentKeyIsSwapped() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.getSchemas().remove("Phase");
        components.getSchemas().put("Stage", new io.swagger.v3.oas.models.media.StringSchema());

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model cache check compares no entry while the components do not change")
    void sharedModelCacheCheckWalksNoComponentWhileNothingChanges() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components()
                        .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema())
                        .addSchemas("Stage", new io.swagger.v3.oas.models.media.StringSchema())));
        final Object first = codegen.sharedModels();

        for (int i = 0; i < 1000; i++) {
            assertSame(first, codegen.sharedModels());
        }

        assertEquals(0, codegen.componentWalks());
    }

    @Test
    @DisplayName("the shared model cache check walks once after a change, then not again")
    void sharedModelCacheCheckWalksOnceAfterAChange() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        codegen.sharedModels();

        components.getSchemas().put("Stage", new io.swagger.v3.oas.models.media.StringSchema());
        final Object rebuilt = codegen.sharedModels();
        final int walks = codegen.componentWalks();
        for (int i = 0; i < 100; i++) {
            assertSame(rebuilt, codegen.sharedModels());
        }

        assertEquals(1, walks);
        assertEquals(walks, codegen.componentWalks());
    }

    /** A java generator that counts how often a schema is given its class name. */
    private static final class NameCountingCodegen extends BetterJavaCodegen {
        private int nameCalls;

        @Override
        public String toModelName(final String name) {
            nameCalls++;
            return super.toModelName(name);
        }
    }

    /** A document of {@code filler} plain schemas and then the enum component {@code Color}, named by x-enum-varnames. */
    private static io.swagger.v3.oas.models.OpenAPI documentWithColorLast(final int filler) {
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components();
        for (int i = 0; i < filler; i++) {
            components.addSchemas("Filler" + i, new io.swagger.v3.oas.models.media.StringSchema());
        }
        final io.swagger.v3.oas.models.media.StringSchema color = new io.swagger.v3.oas.models.media.StringSchema();
        color.setEnum(new ArrayList<>(List.of("r", "g")));
        color.addExtension("x-enum-varnames", List.of("RED", "GREEN"));
        components.addSchemas("Color", color);
        return new io.swagger.v3.oas.models.OpenAPI().components(components);
    }

    /** The name of each member of the enum a property carries. */
    @SuppressWarnings("unchecked")
    private static List<String> memberNames(final CodegenProperty property) {
        return ((List<Map<String, Object>>)
                        Objects.requireNonNull(Objects.requireNonNull(property.allowableValues).get("enumVars")))
                .stream()
                .map(m -> String.valueOf(m.get("name"))).collect(Collectors.toList());
    }

    /** A property whose data type is {@code dataType} and whose members are the two colours. */
    private static CodegenProperty enumPropertyOf(final String dataType) {
        final CodegenProperty property = new CodegenProperty();
        property.dataType = dataType;
        property.allowableValues = new HashMap<>(Map.of("values", new ArrayList<Object>(List.of("r", "g"))));
        return property;
    }

    @Test
    @DisplayName("an enum property finds its component by an index, not by naming every schema each time")
    void enumPropertyFindsItsComponentWithoutNamingEverySchemaEachTime() {
        final NameCountingCodegen codegen = new NameCountingCodegen();
        codegen.setOpenAPI(documentWithColorLast(200));
        final List<CodegenProperty> properties = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            properties.add(enumPropertyOf("Color"));
        }

        properties.forEach(codegen::updateCodegenPropertyEnum);

        assertEquals(1, ((AbstractBetterCodegen) codegen).enumTargetIndexBuilds());
        assertTrue(codegen.nameCalls <= 2 * 201, "toModelName ran " + codegen.nameCalls + " times");
        assertEquals(List.of("RED", "GREEN"), memberNames(properties.get(299)));
    }

    @Test
    @DisplayName("an enum property that names no component is left as the data type says, without a scan")
    void enumPropertyNamingNoComponentIsNotScanned() {
        final NameCountingCodegen codegen = new NameCountingCodegen();
        codegen.setOpenAPI(documentWithColorLast(200));
        final CodegenProperty property = enumPropertyOf("InlineEnum");

        for (int i = 0; i < 100; i++) {
            codegen.updateCodegenPropertyEnum(property);
        }

        assertTrue(codegen.nameCalls <= 2 * 201, "toModelName ran " + codegen.nameCalls + " times");
        assertEquals(1, ((AbstractBetterCodegen) codegen).enumTargetIndexBuilds());
    }

    @Test
    @DisplayName("an enum property gets the same members from the index as from the scan upstream does")
    void enumPropertyMembersAreTheSameFromTheIndexAndFromTheScan() {
        final AbstractBetterCodegen indexed = codegen("java");
        indexed.setOpenAPI(documentWithColorLast(5));
        final AbstractBetterCodegen scanning = codegen("java");
        final io.swagger.v3.oas.models.OpenAPI plain = documentWithColorLast(5);
        scanning.setOpenAPI(plain);
        plain.getComponents().setSchemas(new LinkedHashMap<>(plain.getComponents().getSchemas()));

        final CodegenProperty fromIndex = enumPropertyOf("Color");
        final CodegenProperty fromScan = enumPropertyOf("Color");
        indexed.updateCodegenPropertyEnum(fromIndex);
        scanning.updateCodegenPropertyEnum(fromScan);

        assertEquals(fromScan.allowableValues, fromIndex.allowableValues);
        assertEquals(0, scanning.enumTargetIndexBuilds());
    }

    @Test
    @DisplayName("the enum component index is rebuilt after a component is added, and the first of two equal class names wins")
    void enumComponentIndexIsRebuiltAfterAComponentIsAdded() {
        final AbstractBetterCodegen codegen = codegen("java");
        final io.swagger.v3.oas.models.OpenAPI document = documentWithColorLast(2);
        codegen.setOpenAPI(document);
        final CodegenProperty before = enumPropertyOf("Shade");
        codegen.updateCodegenPropertyEnum(before);

        final io.swagger.v3.oas.models.media.StringSchema shade = new io.swagger.v3.oas.models.media.StringSchema();
        shade.addExtension("x-enum-varnames", List.of("DARK", "LIGHT"));
        document.getComponents().addSchemas("Shade", shade);
        final io.swagger.v3.oas.models.media.StringSchema later = new io.swagger.v3.oas.models.media.StringSchema();
        later.addExtension("x-enum-varnames", List.of("NOPE", "NEVER"));
        document.getComponents().addSchemas("shade", later);
        final CodegenProperty after = enumPropertyOf("Shade");
        codegen.updateCodegenPropertyEnum(after);

        assertEquals(2, codegen.enumTargetIndexBuilds());
        assertEquals(List.of("DARK", "LIGHT"), memberNames(after));
        assertNotEquals(before.allowableValues.get("enumVars"), after.allowableValues.get("enumVars"));
    }

    @Test
    @DisplayName("class names are asked of the pipeline with one input, built again only when the reserved names change")
    void baseModelNamesShareOnePipelineInput() {
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setOpenAPI(documentWithColorLast(100));
        codegen.processOpts();
        final int before = codegen.baseModelInputBuilds();

        for (int i = 0; i < 100; i++) {
            codegen.toModelName("Filler" + i);
        }
        assertEquals(before + 1, codegen.baseModelInputBuilds());

        codegen.processOpts();
        codegen.toModelName("Brand" + "New");
        assertEquals(before + 2, codegen.baseModelInputBuilds());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when a component is added")
    void sharedModelResultIsRebuiltWhenAComponentIsAdded() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.addSchemas("Stage", new io.swagger.v3.oas.models.media.StringSchema());

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when a component is removed")
    void sharedModelResultIsRebuiltWhenAComponentIsRemoved() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema())
                .addSchemas("Stage", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.getSchemas().remove("Stage");

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when a component is replaced by another schema object")
    void sharedModelResultIsRebuiltWhenAComponentIsReplaced() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.getSchemas().put("Phase", new io.swagger.v3.oas.models.media.StringSchema());

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when the components are reordered")
    void sharedModelResultIsRebuiltWhenTheComponentsAreReordered() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.media.Schema<?> phase = new io.swagger.v3.oas.models.media.StringSchema();
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", phase)
                .addSchemas("Stage", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.getSchemas().remove("Phase");
        components.getSchemas().put("Phase", phase);

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when an entry is changed through the entry set")
    void sharedModelResultIsRebuiltWhenAnEntryIsSetThroughTheEntrySet() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.getSchemas().entrySet().iterator().next()
                .setValue(new io.swagger.v3.oas.models.media.StringSchema());

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when a key is removed through the key set")
    void sharedModelResultIsRebuiltWhenAKeyIsRemovedThroughTheKeySet() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema())
                .addSchemas("Stage", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.getSchemas().keySet().removeIf("Stage"::equals);

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("the shared model result is rebuilt when the document gets another schemas map of the same size")
    @SuppressWarnings("rawtypes")
    void sharedModelResultIsRebuiltWhenTheSchemasMapIsReplaced() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        final java.util.Map<String, io.swagger.v3.oas.models.media.Schema> other = new java.util.LinkedHashMap<>();
        other.put("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        components.setSchemas(other);

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("a side-file template is compiled once however many files are rendered from it")
    void aSideFileTemplateIsCompiledOnce() {
        final AbstractBetterCodegen codegen = codegen("php");

        final String first = codegen.renderOptionsTemplate("gitignore.mustache", new java.util.HashMap<>());
        final String second = codegen.renderOptionsTemplate("gitignore.mustache", new java.util.HashMap<>());

        assertEquals(first, second);
        assertEquals(1, codegen.compiledOptionsTemplateCount());
    }

    @Test
    @DisplayName("a tuple name lookup does not walk the components once the shared result is built")
    @SuppressWarnings("rawtypes")
    void sharedTupleLookupDoesNotRescanTheComponents() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final int[] walks = {0};
        final java.util.Map<String, io.swagger.v3.oas.models.media.Schema> schemas = new java.util.LinkedHashMap<>() {
            @Override
            public java.util.Set<java.util.Map.Entry<String, io.swagger.v3.oas.models.media.Schema>> entrySet() {
                walks[0]++;
                return super.entrySet();
            }
        };
        schemas.put("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        schemas.put("Stage", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components().schemas(schemas)));
        codegen.sharedModels();
        final int afterBuild = walks[0];

        for (int i = 0; i < 100; i++) {
            codegen.sharedTuple("Phase");
            codegen.sharedTuple("Missing");
        }

        assertEquals(afterBuild, walks[0]);
    }

    @Test
    @DisplayName("a tuple name lookup rebuilds when the component it names is replaced")
    void sharedTupleLookupRebuildsWhenTheNamedComponentIsReplaced() {
        final AbstractBetterCodegen codegen = codegen("csharp");
        final io.swagger.v3.oas.models.Components components = new io.swagger.v3.oas.models.Components()
                .addSchemas("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(components));
        final Object first = codegen.sharedModels();

        components.getSchemas().put("Phase", new io.swagger.v3.oas.models.media.StringSchema());
        codegen.sharedTuple("Phase");

        assertNotSame(first, codegen.sharedModels());
    }

    @Test
    @DisplayName("an OAS 3.1 nullable array is a nullable array of its item type")
    void nullableOas31ArrayIsANullableArray() {
        final io.swagger.v3.oas.models.media.Schema<Object> array = new io.swagger.v3.oas.models.media.Schema<>();
        array.setTypes(new java.util.LinkedHashSet<>(List.of("array", "null")));
        array.setItems(new io.swagger.v3.oas.models.media.StringSchema());

        final CodegenProperty property = codegen("java").fromProperty("tags", array, false, false);

        assertTrue(property.isArray);
        assertTrue(property.isNullable);
        assertFalse(property.isAnyType);
        assertEquals("String", property.items.dataType);
    }

    /* The documentation type of an array is computed once from its item tree and spelled by the
       language: an array of an array of a leaf is nested in the language's own generic (#303, #304). */
    @Test
    @DisplayName("a documentation type nests the item tree in the language's own spelling")
    void aDocumentationTypeNestsTheItemTreeInTheLanguageSpelling() {
        final CodegenProperty leaf = new CodegenProperty();
        leaf.dataType = "String";
        final CodegenProperty inner = new CodegenProperty();
        inner.isArray = true;
        inner.items = leaf;
        final CodegenProperty outer = new CodegenProperty();
        outer.isArray = true;
        outer.items = inner;
        assertEquals("Array[Array[String]]", codegen("ruby").computeDocType(outer, false));
        assertEquals("\\Ds\\Vector<\\Ds\\Vector<String>>", codegen("php").computeDocType(outer, false));
    }

    @Test
    @DisplayName("a set keeps the set collection in each language's own spelling")
    void aSetKeepsItsCollectionInTheLanguageSpelling() {
        final CodegenProperty leaf = new CodegenProperty();
        leaf.dataType = "String";
        final CodegenProperty set = new CodegenProperty();
        set.isArray = true;
        set.items = leaf;
        set.dataType = "Set<String>";
        assertEquals("Set[String]", codegen("ruby").computeDocType(set, false));
        set.dataType = "\\Ds\\Set";
        assertEquals("\\Ds\\Set<String>", codegen("php").computeDocType(set, false));
    }

    @Test
    @DisplayName("an Options field documents its list and map as the plain array its native type is")
    void anOptionsFieldDocumentsAPlainArray() {
        final CodegenProperty item = new CodegenProperty();
        item.dataType = "String";
        final CodegenParameter list = new CodegenParameter();
        list.isArray = true;
        list.dataType = "Array<String>";
        list.items = item;
        codegen("php").computeDocType(list, true);
        assertEquals("list<String>", list.vendorExtensions.get("docType"));
    }

    @Test
    @DisplayName("a map parameter takes its value type from the deepObject value schema, not the map")
    void aDeepObjectMapTakesItsValueTypeFromTheValueSchema() {
        final CodegenProperty value = new CodegenProperty();
        value.dataType = "Integer";
        final CodegenProperty wrapper = new CodegenProperty();
        wrapper.isMap = true;
        wrapper.dataType = "Map";
        wrapper.additionalProperties = value;
        final CodegenParameter map = new CodegenParameter();
        map.isMap = true;
        map.dataType = "Map";
        map.items = wrapper;
        codegen("ruby").computeDocType(map, true);
        assertEquals("Hash[String, Integer]", map.vendorExtensions.get("docType"));
    }

    private static CodegenServerVariable variable(String name, String... values) {
        final CodegenServerVariable v = new CodegenServerVariable();
        v.name = name;
        v.defaultValue = values[0];
        v.enumValues = List.of(values);
        return v;
    }

    private static CodegenServer server(String description, CodegenServerVariable... vars) {
        final CodegenServer s = new CodegenServer();
        s.url = "https://example.com";
        s.description = description;
        s.variables = List.of(vars);
        return s;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> serverTypeDef(String language, CodegenServer... servers) {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "getThing";
        op.servers = List.of(servers);
        final Map<String, Object> operations = new HashMap<>();
        codegen(language).enrichOperationServers(List.of(op), operations);
        return Objects.requireNonNull((List<Map<String, Object>>) operations.get("serverTypeDefs")).get(0);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> vars(Map<String, Object> typeDef, int variant) {
        final List<Map<String, Object>> variants =
                Objects.requireNonNull((List<Map<String, Object>>) typeDef.get("variants"));
        return Objects.requireNonNull(
                (List<Map<String, Object>>) variants.get(variant).get("serverVariables"));
    }

    @Test
    @DisplayName("a variable shared by two variants gets one enum type per variant")
    @SuppressWarnings("unchecked")
    void sharedServerVariableIsQualifiedByVariant() {
        final Map<String, Object> typeDef =
                serverTypeDef(
                        "python",
                        server("Regional", variable("region", "us", "eu", "ap")),
                        server("Mirror", variable("region", "us", "eu"), variable("channel", "a&b", "it's")));
        assertEquals("RegionalRegion", vars(typeDef, 0).get(0).get("enumTypeName"));
        assertEquals("MirrorRegion", vars(typeDef, 1).get(0).get("enumTypeName"));
        assertEquals("Channel", vars(typeDef, 1).get(1).get("enumTypeName"));
        final List<Map<String, Object>> serverEnums =
                Objects.requireNonNull((List<Map<String, Object>>) typeDef.get("serverEnums"));
        assertEquals(
                List.of("RegionalRegion", "MirrorRegion", "Channel"),
                serverEnums.stream().map(e -> e.get("typeName")).collect(Collectors.toList()));
    }

    @Test
    @DisplayName("the variants and enums of a server start with the name of its type")
    @SuppressWarnings("unchecked")
    void serverVariantsAndEnumsCarryTheirWholeTypeName() {
        final Map<String, Object> typeDef =
                serverTypeDef("python", server("Mirror", variable("region", "us", "eu")));
        final String type = String.valueOf(typeDef.get("serverTypeName"));
        final Map<String, Object> variant =
                Objects.requireNonNull((List<Map<String, Object>>) typeDef.get("variants")).get(0);
        assertEquals(type + "Mirror", variant.get("serverVariantTypeName"));
        assertEquals(type + "Region", vars(typeDef, 0).get(0).get("serverEnumTypeName"));
        assertEquals(type + "Region", vars(typeDef, 0).get(0).get("variableType"));
        assertEquals(
                type + "Region",
                Objects.requireNonNull((List<Map<String, Object>>) typeDef.get("serverEnums"))
                        .get(0).get("serverEnumTypeName"));
    }

    @Test
    @DisplayName("the failed server lookup of the tests lists the names the document gives its servers")
    void theKnownServerNamesComeFromTheDocument() {
        final AbstractBetterCodegen named = codegen("kotlin");
        named.processOpenAPI(new OpenAPI().servers(List.of(
                namedServer("$eu"), new io.swagger.v3.oas.models.servers.Server().url("/"), namedServer("us\"1"))));
        assertEquals("\\$eu, us\\\"1", named.additionalProperties().get("knownServerNamesLiteral"));
        final AbstractBetterCodegen plain = codegen("kotlin");
        plain.processOpenAPI(new OpenAPI());
        assertEquals("", plain.additionalProperties().get("knownServerNamesLiteral"));
    }

    private static io.swagger.v3.oas.models.servers.Server namedServer(final String name) {
        final io.swagger.v3.oas.models.servers.Server server =
                new io.swagger.v3.oas.models.servers.Server().url("https://" + "a.example.org");
        server.addExtension(
                io.github.mridang.codegen.OpenApi32ParserExtension.SERVER_NAME, name);
        return server;
    }

    @Test
    @DisplayName("each language names the contract type of a class in its own way")
    void contractTypesAreNamedPerLanguage() {
        final Map<String, String> named = new TreeMap<>();
        for (final String language : List.of("java", "kotlin", "csharp", "php", "python", "ruby", "node",
                "dart", "go", "rust", "swift", "elixir")) {
            named.put(language, codegen(language).interfaceName("PetApi"));
        }
        assertEquals(
                new TreeMap<>(Map.ofEntries(
                        Map.entry("java", "PetApiInterface"),
                        Map.entry("kotlin", "PetApiInterface"),
                        Map.entry("csharp", "IPetApi"),
                        Map.entry("php", "PetApiInterface"),
                        Map.entry("python", "PetApiProtocol"),
                        Map.entry("ruby", "_PetApiInterface"),
                        Map.entry("node", "PetApiInterface"),
                        Map.entry("dart", "PetApiInterface"),
                        Map.entry("go", "PetApiInterface"),
                        Map.entry("rust", "PetApiTrait"),
                        Map.entry("swift", "PetApiProtocol"),
                        Map.entry("elixir", "PetApiBehaviour"))),
                named);
    }

    @Test
    @DisplayName("a variable used by one variant keeps its plain enum type name")
    void unsharedServerVariableKeepsPlainName() {
        final Map<String, Object> typeDef =
                serverTypeDef("java", server("Staging", variable("environment", "sandbox")));
        assertEquals("Environment", vars(typeDef, 0).get(0).get("enumTypeName"));
    }

    @Test
    @DisplayName("a built-in type a model shadows prints qualified in the builtin map, the plain name otherwise")
    void builtinMapQualifiesOnlyTheNamesAModelShadows() {
        final AbstractBetterCodegen plain = codegen("csharp");
        plain.processOpenAPI(new OpenAPI());
        assertEquals("Task", builtinSpelling(plain, "Task"));
        final AbstractBetterCodegen shadowed = codegen("csharp");
        shadowed.processOpenAPI(new OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("Task", new Schema<>())));
        assertEquals("global::System.Threading.Tasks.Task", builtinSpelling(shadowed, "Task"));
    }

    @Test
    @DisplayName("a reference to a model named like a built-in is package-qualified in C#, plain in Java")
    void modelReferenceToShadowingNameIsQualifiedOnlyWhereALanguageNeedsIt() {
        final OpenAPI spec = new OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("Task", new Schema<>()));
        final Schema<?> reference = new Schema<>().$ref("#/components/schemas/Task");
        final AbstractBetterCodegen csharp = codegen("csharp");
        csharp.processOpts();
        csharp.processOpenAPI(spec);
        assertEquals("global::OpenApi.Models.Task", csharp.getTypeDeclaration(reference));
        final AbstractBetterCodegen java = codegen("java");
        java.processOpts();
        java.processOpenAPI(spec);
        assertEquals("Task", java.getTypeDeclaration(reference));
    }

    @Test
    @DisplayName("Dart always prints the io-qualified File, because its prefixed dart:io import is the only spelling")
    void dartPrintsTheQualifiedBuiltinWithNoModelNamedFile() {
        final AbstractBetterCodegen dart = codegen("dart");
        dart.processOpenAPI(new OpenAPI());
        assertEquals("io.File", builtinSpelling(dart, "File"));
    }

    private static String builtinSpelling(AbstractBetterCodegen codegen, String name) {
        final Map<?, ?> builtin =
                (Map<?, ?>) Objects.requireNonNull(codegen.additionalProperties().get("builtin"));
        return (String) Objects.requireNonNull(builtin.get(name));
    }

    @Test
    @DisplayName("server enum values carry legal names and the language's literal")
    @SuppressWarnings("unchecked")
    void serverEnumValuesCarryNamesAndLiterals() {
        final List<Map<String, String>> values =
                Objects.requireNonNull((List<Map<String, String>>)
                        vars(serverTypeDef("python", server("Mirror", variable("channel", "a&b", "it's", "a-b"))), 0)
                                .get(0)
                                .get("enumValues"));
        assertEquals(
                List.of("A_B", "IT_S", "A_B_2"), values.stream().map(v -> v.get("name")).collect(Collectors.toList()));
        assertEquals(
                List.of("'a&b'", "'it\\'s'", "'a-b'"),
                values.stream().map(v -> v.get("literal")).collect(Collectors.toList()));
        assertEquals("it's", values.get(1).get("value"));
    }

  /**
   * A model named like a type the SDK generates itself takes the {@code Model} suffix, the same way in
   * every language, so the two never share a name (issue #301).
   */
  @Test
  @DisplayName("a model named like an SDK error type takes the Model suffix in every language")
  void sdkOwnModelNamesGetTheSuffixInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      assertEquals("ClientErrorModel", codegen.toModelName("ClientError"), language);
      assertEquals("ConflictErrorModel", codegen.toModelName("ConflictError"), language);
      assertEquals("ClientExceptionModel", codegen.toModelName("ClientException"), language);
      assertEquals("OAuth2ServerErrorModel", codegen.toModelName("OAuth2ServerError"), language);
      assertEquals("ApiClientModel", codegen.toModelName("ApiClient"), language);
      assertEquals("ConfigurationModel", codegen.toModelName("Configuration"), language);
    }
  }

  /**
   * A schema key with dots, hyphens, symbols or accents is one name in every language, the one the stock
   * generator, oapi-codegen and openapi-python-client give it, so the same schema is the same type in all twelve
   * SDKs (D296).
   */
  @Test
  @DisplayName("a dotted, hyphenated, symbolled or accented schema key is the same model name in every language")
  void modelNamesOfExoticKeysAreTheSameInEveryLanguage() {
    final Map<String, String> expected = new java.util.LinkedHashMap<>();
    expected.put("Foo.Bar.Baz", "FooBarBaz");
    expected.put("foo_bar-baz", "FooBarBaz");
    expected.put("Links-Self", "LinksSelf");
    expected.put("MessagePhase-2", "MessagePhase2");
    expected.put("a$b", "Ab");
    expected.put("a+b", "Ab");
    expected.put("a%b", "Ab");
    expected.put("a?b", "Ab");
    expected.put("a:b", "AB");
    expected.put("Caf\u00e9.Order", "CafeOrder");
    expected.put("\u00dcn\u00ef.c\u00f6d\u00e9", "UniCode");
    expected.put("Foo[]", "Foo");
    expected.put("Foo<Bar>", "FooBar");
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      for (final Map.Entry<String, String> row : expected.entrySet()) {
        assertEquals(row.getValue(), codegen.toModelName(row.getKey()), language + " " + row.getKey());
      }
    }
  }

  @Test
  @DisplayName("two keys with one model name are numbered in key order, whatever the order of the document")
  void collidingKeysAreNumberedInKeyOrderInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen forward = codegen(language);
      forward.assignUniqueModelNames(List.of("Model", "model", "foo_bar", "FooBar"));
      final AbstractBetterCodegen reversed = codegen(language);
      reversed.assignUniqueModelNames(List.of("FooBar", "foo_bar", "model", "Model"));
      for (final AbstractBetterCodegen codegen : List.of(forward, reversed)) {
        assertEquals("Model", codegen.toModelName("Model"), language);
        assertEquals("Model2", codegen.toModelName("model"), language);
        assertEquals("FooBar", codegen.toModelName("FooBar"), language);
        assertEquals("FooBar2", codegen.toModelName("foo_bar"), language);
      }
    }
  }

  @Test
  @DisplayName("a key written in another script is named from the escape word and a hash of the key in every language")
  void aKeyInAnotherScriptIsNamedFromAHashInEveryLanguage() {
    String first = null;
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      final String name = codegen.toModelName("\u7528\u6237");
      assertTrue(name.matches("Model[0-9a-f]{8}"), language + " " + name);
      assertEquals(name, codegen.toModelName("\u7528\u6237"), language);
      assertNotEquals(name, codegen.toModelName("\u4e2d\u6587"), language);
      assertTrue(!codegen.toModelFilename("\u7528\u6237").isEmpty(), language);
      first = first == null ? name : first;
      assertEquals(first, name, language);
    }
  }

  @Test
  @DisplayName("a model name longer than 128 characters is cut with a hash, the same way in every language")
  void aVeryLongModelNameIsCutTheSameWayInEveryLanguage() {
    final String key = "api.v2010." + "incoming_phone_number_assigned_add_on.".repeat(8) + "extension";
    final String twilio =
        "api.v2010.account.incoming_phone_number.incoming_phone_number_assigned_add_on"
            + ".incoming_phone_number_assigned_add_on_extension";
    String first = null;
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      final String name = codegen.toModelName(key);
      assertEquals(128, name.length(), language);
      assertTrue(name.matches("[A-Za-z0-9]+_[0-9a-f]{8}"), language + " " + name);
      first = first == null ? name : first;
      assertEquals(first, name, language);
      assertEquals(107, codegen.toModelName(twilio).length(), language);
    }
    final AbstractBetterCodegen java = codegen("java");
    assertEquals(java.toModelName(key), java.toModelFilename(key));
  }

  @Test
  @DisplayName("every status class name the SDK generates takes the Model suffix when a model has it")
  void everyStatusClassNameGetsTheSuffixInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      for (final String stem : ErrorResponses.allStems()) {
        for (final String suffix : List.of("Error", "Exception")) {
          final String className = CodeNames.defaultStatusClassName(stem, suffix);
          assertEquals(className + "Model", codegen.toModelName(className), language + " " + className);
        }
      }
      assertEquals(
          "NotImplementedStatusExceptionModel",
          codegen.toModelName("NotImplementedStatusException"),
          language);
    }
  }

  @Test
  @DisplayName("the root error name of the default errorPrefix takes the Model suffix")
  void rootErrorNameGetsTheSuffixInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      for (final String suffix : List.of("Error", "Exception")) {
        final String root = "OpenAPI" + suffix;
        assertEquals(root + "Model", codegen.toModelName(root), language);
      }
    }
  }

  @Test
  @DisplayName("a discriminator defaultMapping reaches the generated union whatever ran before the spec was read")
  void aDefaultMappingReachesTheGeneratedUnion(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Letter:
                                  type: object
                                  properties:
                                    kind: {type: string}
                                Packet:
                                  type: object
                                  properties:
                                    kind: {type: string}
                                Parcel:
                                  oneOf:
                                    - $ref: '#/components/schemas/Letter'
                                    - $ref: '#/components/schemas/Packet'
                                  discriminator:
                                    propertyName: kind
                                    mapping:
                                      letter: '#/components/schemas/Letter'
                                      packet: '#/components/schemas/Packet'
                                    defaultMapping: '#/components/schemas/Letter'
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("go-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("parcel.go")).findFirst().orElseThrow());
      assertTrue(model.contains("defaultMapping (D187)"), model);
    }
  }

  @Test
  @DisplayName("a Go union of two scalar variants marshals the first instead of merging them as objects")
  void aGoUnionOfScalarVariantsDoesNotMergeThem(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Seconds:
                                  anyOf:
                                    - {type: number, minimum: 30}
                                    - {type: number, maximum: 86400}
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("go-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("seconds.go")).findFirst().orElseThrow());
      assertTrue(model.contains("return marshalMerged(o.matchedInstances)"), model);
    }
    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String helper = Files.readString(
          files.filter(f -> f.endsWith("json_marshal.go")).findFirst().orElseThrow());
      assertTrue(helper.contains("part[0] != '{'"), helper);
    }
  }

  @Test
  @DisplayName("a C# union of two scalar variants writes the first instead of an empty object")
  void aCSharpUnionOfScalarVariantsIsWrittenWhole(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Seconds:
                                  anyOf:
                                    - {type: number, minimum: 30}
                                    - {type: number, maximum: 86400}
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("csharp-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("Seconds.cs")).findFirst().orElseThrow());
      assertTrue(model.contains("ObjectSerializer.WriteJson(writer, value.MatchedInstances[0], options);"
          + "\n                    return;"), model);
      assertTrue(!model.contains("continue;"), model);
    }
  }

  @Test
  @DisplayName("an Elixir union of two scalar variants is written as the first variant")
  void anElixirUnionOfScalarVariantsIsWrittenWhole(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Seconds:
                                  anyOf:
                                    - {type: number, minimum: 30}
                                    - {type: number, maximum: 86400}
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("elixir-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String serializer = Files.readString(
          files.filter(f -> f.endsWith("object_serializer.ex")).findFirst().orElseThrow());
      assertTrue(serializer.contains("hd(sanitized)"), serializer);
    }
  }

  @Test
  @DisplayName("a Node union keeps a decimal variant whole instead of merging it as an object")
  void aNodeUnionKeepsADecimalVariantWhole(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Seconds:
                                  anyOf:
                                    - {type: number, minimum: 30}
                                    - {type: number, maximum: 86400}
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("seconds.ts")).findFirst().orElseThrow());
      assertTrue(model.contains("isDecimal?.(inst) === true"), model);
    }
  }

  @Test
  @DisplayName("a Node union with a decimal variant decodes a JSON number as that decimal")
  void aNodeUnionDecodesANumberAsItsDecimalVariant(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Seconds:
                                  anyOf:
                                    - {type: number, minimum: 30}
                                    - {type: number, maximum: 86400}
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String serializer = Files.readString(
          files.filter(f -> f.endsWith("object-serializer.ts")).findFirst().orElseThrow());
      assertTrue(serializer.contains("name === 'Decimal'"), serializer);
      assertTrue(serializer.contains("function decodeDecimalVariant"), serializer);
      assertTrue(serializer.contains("return rawDecimal(decimalText(value));"), serializer);
    }
  }

  @Test
  @DisplayName("a Kotlin union resolves its variant serializers through the module of the Json that codes it")
  void aKotlinUnionResolvesItsVariantSerializersThroughTheModule(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Seconds:
                                  anyOf:
                                    - {type: number, minimum: 30}
                                    - {type: number, maximum: 86400}
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("Seconds.kt")).findFirst().orElseThrow());
      assertTrue(model.contains("lenientJson.serializersModule.serializer<BigDecimal>()"), model);
      assertTrue(!model.contains("kotlinx.serialization.serializer<BigDecimal>()"), model);
    }
  }

  @Test
  @DisplayName("a property named like its model takes the Value suffix where the language forbids it")
  // Only C# can clash here: the camel-cased Swift and Dart field never equals the PascalCase type.
  void propertyNamedLikeItsModelIsRenamedWhereForbidden(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                AccessToken:
                                  type: object
                                  properties:
                                    access_token:
                                      type: string
                                  required: [access_token]
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("csharp-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("AccessToken.cs")).findFirst().orElseThrow());
      assertTrue(model.matches("(?s).*\\[JsonPropertyName\\(\"access_token\"\\)\\]\\s+"
          + "public required string AccessTokenValue\\s.*"), model);
      assertTrue(model.contains("public AccessToken(string accessTokenValue)"), model);
    }
  }

  @Test
  @DisplayName("a language that allows a property named like its model keeps the name")
  void propertyNamedLikeItsModelIsKeptWhereAllowed(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                AccessToken:
                                  type: object
                                  properties:
                                    access_token:
                                      type: string
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("go-plus", Map.of("skipFormatter", "true"), out, spec.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(files
          .filter(f -> f.getFileName().toString().equals("access_token.go")).findFirst().orElseThrow());
      assertTrue(model.matches("(?s).*\\sAccessToken\\s+\\*?string\\s+`json:\"access_token.*"), model);
    }
  }

  @Test
  @DisplayName("an error schema declared under 429 and by a later operation under 404 is a client error in every language")
  void anErrorSchemaSharedAcrossOperationsTakesItsParentFromEveryStatus(@TempDir final Path dir)
      throws IOException {
    final Path spec = dir.resolve("openapi.yaml");
    Files.writeString(spec, "openapi: 3.1.0\ninfo:\n  title: Probe\n  version: '1'\npaths:\n"
        + sharedErrorOperation("first", "429") + sharedErrorOperation("second", "404")
        + "components:\n  schemas:\n    SharedFailure:\n      type: object\n      properties:\n"
        + "        detail:\n          type: string\n",
        StandardCharsets.UTF_8);
    for (final String language : CODEGENS.keySet()) {
      final Path out = dir.resolve(language);
      ProbeGenerator.generate(language + "-plus", Map.of("skipFormatter", "true"), out, spec.toString());
      final List<Path> types;
      try (java.util.stream.Stream<Path> files = Files.walk(out)) {
        types = files.filter(Files::isRegularFile)
            .filter(f -> String.valueOf(f.getFileName()).toLowerCase(Locale.ROOT).replaceAll("[_-]", "")
                .matches("sharedfailure(exception|error)\\..+"))
            .filter(f -> !String.valueOf(f.getFileName()).endsWith(".rbs"))
            .collect(Collectors.toList());
      }
      assertEquals(1, types.size(), language);
      final String type = Files.readString(types.get(0), StandardCharsets.UTF_8);
      assertFalse(type.contains("TooManyRequests"), language + ":\n" + type);
      assertFalse(type.contains("NotFound"), language + ":\n" + type);
      if ("go".equals(language)) {
        assertTrue(type.contains("newClientExceptionFromBase"), type);
      }
      if ("rust".equals(language)) {
        assertTrue(type.contains("ClientException::try_from(base.clone()).ok()"), type);
      }
    }
  }

  private static String sharedErrorOperation(final String name, final String status) {
    return "  /" + name + ":\n    get:\n      operationId: " + name + "\n      responses:\n"
        + "        '200':\n          description: ok\n"
        + "        '" + status + "':\n          description: failed\n          content:\n"
        + "            application/json:\n              schema:\n"
        + "                $ref: '#/components/schemas/SharedFailure'\n";
  }

  @Test
  @DisplayName("a model whose name is not an SDK type name keeps its name in every language")
  void unrelatedModelNamesAreUnchangedInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      assertEquals("Pet", codegen.toModelName("Pet"), language);
      assertEquals("Widget", codegen.toModelName("Widget"), language);
    }
  }

  @Test
  @DisplayName("a model name that starts with a digit, or gets a leading underscore for one, starts with a letter in every language")
  void aDigitLeadingModelNameStartsWithALetterInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      for (final String raw : List.of("2Status", "2STATUS_r1126", "_2STATUS_r1126_value_value", "_2widget_value")) {
        final String name = codegen(language).toModelName(raw);
        assertTrue(Character.isLetter(name.charAt(0)), language + " " + raw + " -> " + name);
        final String file = codegen(language).toModelFilename(raw);
        assertTrue(Character.isLetter(file.charAt(0)), language + " " + raw + " file " + file);
      }
    }
  }

  @Test
  @DisplayName("a container of a reference to a scalar alias or to a free-form object names neither, in every language")
  void aContainerOfAScalarAliasOrAFreeFormObjectNamesNoClass() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.setOpenAPI(new OpenAPI().components(new Components()
          .addSchemas("SnowflakeType", new StringSchema().format("snowflake"))
          .addSchemas("LiveDecisionJsonObject", new io.swagger.v3.oas.models.media.ObjectSchema())));
      final Schema<?> alias = new Schema<>().$ref("#/components/schemas/SnowflakeType");
      final Schema<?> free = new Schema<>().$ref("#/components/schemas/LiveDecisionJsonObject");
      final List<String> declarations = List.of(
          codegen.getTypeDeclaration(new io.swagger.v3.oas.models.media.ArraySchema().items(alias)),
          codegen.getTypeDeclaration(new io.swagger.v3.oas.models.media.ArraySchema().items(alias).uniqueItems(true)),
          codegen.getTypeDeclaration(new io.swagger.v3.oas.models.media.MapSchema().additionalProperties(alias)),
          codegen.getTypeDeclaration(new io.swagger.v3.oas.models.media.ArraySchema().items(free)),
          codegen.getTypeDeclaration(new io.swagger.v3.oas.models.media.MapSchema().additionalProperties(free)));
      for (final String declaration : declarations) {
        assertFalse(declaration.contains("Snowflake"), language + " " + declaration);
        assertFalse(declaration.contains("LiveDecision"), language + " " + declaration);
      }
    }
  }

  @Test
  @DisplayName("the clash is checked on the PascalCase name, so a schema spelled in snake case also takes the suffix")
  void casingIsAppliedBeforeTheClashCheckInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      assertEquals("ClientErrorModel", codegen(language).toModelName("client_error"), language);
    }
  }

  @Test
  @DisplayName("a schema named like an operation's Options or Server class takes the Model suffix in every language")
  void operationTypeNamesAreReservedFromModelNamesInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      final io.swagger.v3.oas.models.OpenAPI openAPI = new io.swagger.v3.oas.models.OpenAPI()
          .path("/tickets", new io.swagger.v3.oas.models.PathItem()
              .post(new io.swagger.v3.oas.models.Operation().operationId("coincSubmitTicket")))
          .path("/derived", new io.swagger.v3.oas.models.PathItem()
              .get(new io.swagger.v3.oas.models.Operation()))
          .components(new io.swagger.v3.oas.models.Components()
              .addSchemas("CoincSubmitTicketOptions", new io.swagger.v3.oas.models.media.ObjectSchema())
              .addSchemas("CoincSubmitTicketServer", new io.swagger.v3.oas.models.media.ObjectSchema())
              .addSchemas("DerivedGetOptions", new io.swagger.v3.oas.models.media.ObjectSchema())
              .addSchemas("CoincSubmitTicket", new io.swagger.v3.oas.models.media.ObjectSchema())
              .addSchemas("Unrelated", new io.swagger.v3.oas.models.media.ObjectSchema()));
      codegen.preprocessOpenAPI(openAPI);
      assertEquals("CoincSubmitTicketOptionsModel", codegen.toModelName("CoincSubmitTicketOptions"), language);
      assertEquals("CoincSubmitTicketServerModel", codegen.toModelName("CoincSubmitTicketServer"), language);
      assertEquals("DerivedGetOptionsModel", codegen.toModelName("DerivedGetOptions"), language);
      assertEquals("CoincSubmitTicket", codegen.toModelName("CoincSubmitTicket"), language);
      assertEquals("Unrelated", codegen.toModelName("Unrelated"), language);
    }
  }

  @Test
  @DisplayName("a name that already carries the suffix is not suffixed twice")
  void theSuffixIsNotAppliedTwiceInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      assertEquals(
          "ClientErrorModel", codegen(language).toModelName("ClientErrorModel"), language);
    }
  }

  @Test
  @DisplayName("a type a language adds through sdkOwnTypeNames takes the Model suffix too")
  void languageSupportTypeNamesGetTheSuffix() {
    final AbstractBetterCodegen java =
        new BetterJavaCodegen() {
          @Override
          protected Set<String> sdkOwnTypeNames() {
            return Set.of("Configuration");
          }
        };
    assertEquals("ConfigurationModel", java.toModelName("Configuration"));
    assertEquals("Widget", new BetterJavaCodegen().toModelName("Widget"));
  }

  @Test
  @DisplayName("every SDK emits a model file for each schema named like an SDK error type")
  void everySdkEmitsTheRenamedModelFile() throws IOException {
    final Path work = Path.of("build", "probe-sdk-own-names").toAbsolutePath();
    Files.createDirectories(work);
    final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Clash
          version: '1'
        paths:
          /items:
            get:
              operationId: listItems
              responses:
                '200':
                  description: ok
                  content:
                    application/json:
                      schema:
                        $ref: '#/components/schemas/Item'
                '409':
                  description: conflict
                  content:
                    application/json:
                      schema:
                        $ref: '#/components/schemas/ConflictError'
        components:
          schemas:
            Item:
              type: object
              properties:
                id:
                  type: string
            ClientError:
              type: object
              properties:
                reason:
                  type: string
            ConflictError:
              type: object
              properties:
                reason:
                  type: string
        """);
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final Path out = work.resolve(generator);
      ProbeGenerator.generate(
          generator,
          Map.of("packageName", "clash", "skipFormatter", "true"),
          out,
          spec.toString());
      try (Stream<Path> files = Files.walk(out)) {
        final List<String> bases =
            files.filter(Files::isRegularFile)
                .map(f -> f.getFileName().toString())
                .map(n -> n.contains(".") ? n.substring(0, n.lastIndexOf('.')) : n)
                .map(n -> n.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", ""))
                .collect(Collectors.toList());
        assertTrue(bases.contains("clienterrormodel"), generator + " must emit ClientErrorModel");
        assertTrue(bases.contains("conflicterrormodel"), generator + " must emit ConflictErrorModel");
      }
    }
  }

  @Test
  @DisplayName("every SDK spells the error suffix Exception")
  void everySdkSpellsTheErrorSuffixException() {
    for (final String language : CODEGENS.keySet()) {
      assertEquals("Exception", codegen(language).errorSuffix(), language);
    }
  }

  @Test
  @DisplayName("every SDK names the typed error class of a model Foo FooException, apart from a model FooError")
  void everySdkNamesTheTypedErrorClassWithTheExceptionSuffix() throws IOException {
    final Path work = Path.of("build", "probe-error-suffix").toAbsolutePath();
    Files.createDirectories(work);
    final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Suffix
          version: '1'
        paths:
          /foos:
            get:
              operationId: listFoos
              responses:
                '200':
                  description: ok
                  content:
                    application/json:
                      schema:
                        type: array
                        items:
                          $ref: '#/components/schemas/Item'
                '404':
                  description: missing
                  content:
                    application/json:
                      schema:
                        $ref: '#/components/schemas/Foo'
        components:
          schemas:
            Item:
              type: object
              properties:
                id:
                  type: string
            Foo:
              type: object
              properties:
                error:
                  $ref: '#/components/schemas/FooError'
            FooError:
              type: object
              properties:
                reason:
                  type: string
        """);
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final Path out = work.resolve(generator);
      ProbeGenerator.generate(
          generator,
          Map.of("packageName", "suffix", "skipFormatter", "true"),
          out,
          spec.toString());
      try (Stream<Path> files = Files.walk(out)) {
        final List<Path> sources = files.filter(Files::isRegularFile).collect(Collectors.toList());
        final java.util.function.Function<Path, String> base =
            f -> {
              final String n = f.getFileName().toString();
              return (n.contains(".") ? n.substring(0, n.lastIndexOf('.')) : n)
                  .toLowerCase(Locale.ROOT)
                  .replaceAll("[^a-z]", "");
            };
        final java.util.function.Predicate<Path> inErrors =
            f -> f.toString().toLowerCase(Locale.ROOT).contains("/errors/");
        assertTrue(
            sources.stream().filter(inErrors).map(base).anyMatch("fooexception"::equals),
            generator + " must emit the typed error class FooException");
        assertTrue(
            sources.stream().filter(inErrors.negate()).map(base).anyMatch("fooerror"::equals),
            generator + " must emit the model FooError");
        assertTrue(
            sources.stream().filter(inErrors).map(base).noneMatch("fooerror"::equals),
            generator + " must not give the typed error class the name of the model FooError");
      }
    }
  }

  /**
   * The client facade's withToken factory builds a bearer authenticator whatever
   * schemes the spec declares, so every SDK must generate one even for a spec
   * with no security schemes at all.
   */
  @Test
  @DisplayName("every SDK generates a bearer authenticator for a spec without security schemes")
  void bearerAuthenticatorIsGeneratedForASpecWithoutSecuritySchemes() throws IOException {
    final Path work = Path.of("build", "probe-no-security").toAbsolutePath();
    Files.createDirectories(work);
    final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.0.3
        info:
          title: Bare
          version: '1'
        paths:
          /ping:
            get:
              operationId: ping
              responses:
                '200':
                  description: ok
        """);
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final Path out = work.resolve(generator);
      ProbeGenerator.generate(
          generator,
          Map.of("packageName", "bare", "skipFormatter", "true"),
          out,
          spec.toString());
      try (Stream<Path> files = Files.walk(out)) {
        assertTrue(
            files.anyMatch(
                f -> f.getFileName().toString().toLowerCase(Locale.ROOT).contains("bearer")
                    && Files.isRegularFile(f)),
            generator + " must generate a bearer authenticator");
      }
    }
  }

  /**
   * OpenAPI 3.1 makes {@code paths} optional, so a document may hold only
   * components. Every SDK must still generate its models from one.
   */
  @Test
  @DisplayName("every SDK generates the models of a document without paths")
  void everySdkGeneratesTheModelsOfADocumentWithoutPaths() throws IOException {
    final Path work = Path.of("build", "probe-no-paths").toAbsolutePath();
    Files.createDirectories(work);
    final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Bare
          version: '1'
        components:
          schemas:
            Gadget:
              type: object
              properties:
                code:
                  type: string
        """);
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final Path out = work.resolve(generator);
      ProbeGenerator.generate(
          generator,
          Map.of("packageName", "bare", "skipFormatter", "true"),
          out,
          spec.toString());
      try (Stream<Path> files = Files.walk(out)) {
        assertTrue(
            files.anyMatch(
                f -> f.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("gadget")
                    && Files.isRegularFile(f)),
            generator + " must generate the Gadget model");
      }
    }
  }

  @Test
  @DisplayName("every SDK gets the whole root error class name, and it follows the errorPrefix option")
  void theRootErrorClassNameIsOneValueInEveryLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.processOpts();
      assertEquals("OpenAPIException", codegen.additionalProperties().get("rootErrorClassName"), language);
      assertEquals("OpenAPI", codegen.additionalProperties().get("errorPrefix"), language);
    }
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.additionalProperties().put("errorPrefix", "zitadel");
      codegen.processOpts();
      assertEquals("ZitadelException", codegen.additionalProperties().get("rootErrorClassName"), language);
    }
  }

  @Test
  @DisplayName("the HTTP-info method of an operation is one decided name, spelled as its language spells it")
  void theHttpInfoNameIsDecidedInEveryLanguage() {
    final Map<String, String> expected = new java.util.TreeMap<>(Map.ofEntries(
        Map.entry("java", "getPetWithHttpInfo"),
        Map.entry("kotlin", "getPetWithHttpInfo"),
        Map.entry("php", "getPetWithHttpInfo"),
        Map.entry("dart", "getPetWithHttpInfo"),
        Map.entry("node", "getPetWithHttpInfo"),
        Map.entry("csharp", "getPetWithHttpInfoAsync"),
        Map.entry("go", "getPetWithHTTPInfo"),
        Map.entry("swift", "getPetWithHTTPInfo"),
        Map.entry("python", "getPet_with_http_info"),
        Map.entry("ruby", "getPet_with_http_info"),
        Map.entry("rust", "getPet_with_http_info"),
        Map.entry("elixir", "getPet_with_http_info")));
    for (final String language : CODEGENS.keySet()) {
      final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
      op.operationId = "getPet";
      op.nickname = "getPet";
      codegen(language).populateOperationDecorators(op);
      @SuppressWarnings("unchecked")
      final Map<String, Object> deco =
          Objects.requireNonNull((Map<String, Object>) op.vendorExtensions.get("op"));
      assertEquals(expected.get(language), deco.get("httpInfoName"), language);
    }
    assertEquals(expected.keySet(), CODEGENS.keySet());
  }

  @Test
  @DisplayName("the HTTP-info method of node follows the nickname, and only dart drops an escape underscore")
  void theHttpInfoNameFollowsTheNicknameInNodeAndDartDropsTheEscape() {
    for (final String language : CODEGENS.keySet()) {
      final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
      op.operationId = "enum_";
      op.nickname = "kind";
      codegen(language).populateOperationDecorators(op);
      @SuppressWarnings("unchecked")
      final Map<String, Object> deco =
          Objects.requireNonNull((Map<String, Object>) op.vendorExtensions.get("op"));
      final String name = String.valueOf(deco.get("httpInfoName"));
      assertEquals("node".equals(language), name.startsWith("kind"), language);
      assertEquals("dart".equals(language), name.startsWith("enumWith"), language);
    }
  }

  /**
   * The petstore-coupled test tree is opt-in: a client generated from any other spec must not
   * carry it, so {@code generateTests} is off unless a caller asks for it.
   */
  @Test
  @DisplayName("generateTests is off by default in every SDK, and the spec-independent tests follow it")
  void generateTestsIsOffUnlessRequested() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.processOpts();
      assertFalse(codegen.generateTests, language);
      assertFalse(codegen.emitUnitTests(), language);
      assertEquals(false, codegen.additionalProperties().get("generateTests"), language);
    }
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.additionalProperties().put("generateTests", "true");
      codegen.processOpts();
      assertTrue(codegen.generateTests, language);
      assertTrue(codegen.emitUnitTests(), language);
    }
  }

  /**
   * Generates the probe SDK in every language with {@code generateTests} off and on. Off must
   * register no test template, so no path in the tree names a test; on must register them.
   */
  @Test
  @DisplayName("with generateTests off no SDK emits a test file, and with it on every SDK does")
  void testTemplatesFollowTheGenerateTestsOption() throws IOException {
    final Path work = Path.of("build", "generate-tests-option").toAbsolutePath();
    if (Files.exists(work)) {
      try (Stream<Path> old = Files.walk(work)) {
        for (final Path stale : old.sorted(java.util.Comparator.reverseOrder()).collect(Collectors.toList())) {
          Files.delete(stale);
        }
      }
    }
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final Path off = work.resolve("off").resolve(generator);
      ProbeGenerator.generate(generator, Map.of("skipFormatter", "true"), off);
      assertEquals(0, testPathCount(off), generator + " must emit no test file when generateTests is off");

      final Path on = work.resolve("on").resolve(generator);
      ProbeGenerator.generate(
          generator, Map.of("generateTests", "true", "skipFormatter", "true"), on);
      assertTrue(testPathCount(on) > 0, generator + " must emit its test files when generateTests is on");
    }
  }

  /**
   * With {@code generateTests} off, no SDK's generated config or docs point at a test directory
   * (a phpstan path, a mypy target, a Makefile or manifest test target, a coverage source). A
   * reference to a folder that is not generated fails the build or the lint of the client.
   */
  @Test
  @DisplayName("with generateTests off no generated file names a test directory")
  void noGeneratedFileNamesATestDirectoryWhenTestsAreOff() throws IOException {
    final Path work = Path.of("build", "no-test-dir-refs").toAbsolutePath();
    deleteTree(work);
    final java.util.regex.Pattern testDir =
        java.util.regex.Pattern.compile(
            "(?<![A-Za-z0-9_])(src/test|src/Test|src/spec|tests?/|Tests?/|spec/\\*|spec/\\)|spec/[a-z_]+/)");
    final List<String> offences = new ArrayList<>();
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final Path out = work.resolve(generator);
      ProbeGenerator.generate(generator, Map.of("skipFormatter", "true"), out);
      try (Stream<Path> files = Files.walk(out)) {
        for (final Path file : files.filter(Files::isRegularFile).collect(Collectors.toList())) {
          final String body;
          try {
            body = Files.readString(file);
          } catch (IOException notText) {
            continue;
          }
          final java.util.regex.Matcher m = testDir.matcher(body);
          if (m.find()) {
            offences.add(generator + " " + out.relativize(file) + " names " + m.group());
          }
        }
      }
    }
    assertEquals(List.of(), offences);
  }

  /**
   * The PHP test tooling is test-only: Pest and the peststan extension are dev dependencies and
   * phpstan includes and ignores the {@code tests/} tree only while the unit tests are emitted.
   */
  @Test
  @DisplayName("PHP drops Pest, peststan and the tests/ phpstan rules when no test is emitted")
  void phpTestToolingFollowsTheTestOption() throws IOException {
    final Path work = Path.of("build", "php-test-tooling").toAbsolutePath();
    deleteTree(work);
    final Path off = work.resolve("off");
    ProbeGenerator.generate("php-plus", Map.of("skipFormatter", "true"), off);
    final String offComposer = Files.readString(off.resolve("composer.json"));
    final String offStan = Files.readString(off.resolve("phpstan.neon"));
    assertFalse(offComposer.contains("pestphp/pest"), offComposer);
    assertFalse(offComposer.contains("peststan"), offComposer);
    assertFalse(offStan.contains("peststan"), offStan);
    assertFalse(offStan.contains("tests/"), offStan);

    final Path on = work.resolve("on");
    ProbeGenerator.generate(
        "php-plus", Map.of("generateUnitTests", "true", "skipFormatter", "true"), on);
    final String onComposer = Files.readString(on.resolve("composer.json"));
    final String onStan = Files.readString(on.resolve("phpstan.neon"));
    assertTrue(onComposer.contains("\"pestphp/pest\""), onComposer);
    assertTrue(onComposer.contains("\"mrpunyapal/peststan\""), onComposer);
    assertTrue(onStan.contains("vendor/mrpunyapal/peststan/extension.neon"), onStan);
    assertTrue(onStan.contains("path: tests/*"), onStan);
  }

  /** Deletes a generated tree before a test writes it again, so no stale file survives. */
  private static void deleteTree(Path root) throws IOException {
    if (Files.exists(root)) {
      try (Stream<Path> old = Files.walk(root)) {
        for (final Path stale : old.sorted(java.util.Comparator.reverseOrder()).collect(Collectors.toList())) {
          Files.delete(stale);
        }
      }
    }
  }

  /**
   * The number of files that are tests: a path segment whose stem is {@code test} or
   * {@code tests}, or ends or starts with one (so {@code BearerAuthenticatorTest.cs},
   * {@code bearer_authenticator_test.dart} and {@code test/} count, {@code ByteStream.cs} does not).
   */
  private static long testPathCount(Path root) throws IOException {
    try (Stream<Path> files = Files.walk(root)) {
      return files
          .filter(Files::isRegularFile)
          .filter(
              f -> {
                for (Path part : root.relativize(f)) {
                  final String name = part.toString().toLowerCase(Locale.ROOT);
                  final int dot = name.indexOf('.');
                  final String stem = dot > 0 ? name.substring(0, dot) : name;
                  if (stem.startsWith("test") || stem.endsWith("test") || stem.endsWith("tests")) {
                    return true;
                  }
                }
                return false;
              })
          .count();
    }
  }

  /**
   * A document without {@code servers} means a single server whose URL is
   * {@code /}, relative to where the document is served. An SDK has no such
   * location, so every SDK falls back to the same default base URL,
   * {@code http://localhost}, which the caller is expected to replace.
   */
  @Test
  @DisplayName("every SDK gives a document without servers the same default base URL")
  void everySdkGivesADocumentWithoutServersTheSameDefaultBaseUrl() throws IOException {
    final Path work = Path.of("build", "probe-no-servers").toAbsolutePath();
    Files.createDirectories(work);
    final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
        openapi: 3.1.0
        info:
          title: Bare
          version: '1'
        paths:
          /ping:
            get:
              operationId: ping
              responses:
                '200':
                  description: ok
        """);
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final Path out = work.resolve(generator);
      ProbeGenerator.generate(
          generator,
          Map.of("packageName", "bare", "skipFormatter", "true"),
          out,
          spec.toString());
      try (Stream<Path> files = Files.walk(out)) {
        assertTrue(
            files.filter(Files::isRegularFile)
                .filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT)
                    .matches("configuration\\.[a-z]+"))
                .anyMatch(f -> read(f).contains("http://localhost")),
            generator + " must default the base URL of a server-less document to http://localhost");
      }
    }
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  /**
   * OpenAPI 3.0 marks a schema as accepting null with {@code nullable: true}
   * and writes exclusive bounds as booleans. The probe fixture's {@code Gauge}
   * carries both, and every SDK must read them as the 3.1 forms are read.
   */
  @Test
  @DisplayName("every SDK reads the OAS 3.0 nullable keyword and boolean exclusive bounds")
  void everySdkReadsTheOas30NullableKeywordAndBooleanExclusiveBounds() throws IOException {
    final String text =
        new String(
            Objects.requireNonNull(
                    AbstractBetterCodegenTest.class
                        .getClassLoader()
                        .getResourceAsStream("specs/probe/openapi.yaml"))
                .readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8);
    final io.swagger.v3.parser.core.models.ParseOptions options =
        new io.swagger.v3.parser.core.models.ParseOptions();
    options.setResolve(true);
    final OpenAPI api =
        new io.swagger.parser.OpenAPIParser().readContents(text, null, options).getOpenAPI();
    final Schema<?> gauge =
        Objects.requireNonNull(api.getComponents().getSchemas().get("Gauge"));
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.setOpenAPI(api);
      final CodegenModel model = codegen.fromModel("Gauge", gauge);
      final Map<String, CodegenProperty> vars =
          model.vars.stream().collect(Collectors.toMap(v -> v.baseName, v -> v));
      for (final String name : List.of("needle", "dial", "bezel", "crown")) {
        assertTrue(Objects.requireNonNull(vars.get(name)).isNullable,
            language + " " + name + " must be nullable");
      }
      assertTrue(Objects.requireNonNull(vars.get("needle")).required, language);
      assertTrue(Objects.requireNonNull(vars.get("dial")).required, language);
      assertFalse(Objects.requireNonNull(vars.get("bezel")).required, language);
      assertFalse(Objects.requireNonNull(vars.get("crown")).required, language);
      final CodegenProperty span = Objects.requireNonNull(vars.get("span"));
      assertFalse(span.isNullable, language);
      assertTrue(span.exclusiveMinimum, language);
      assertTrue(span.exclusiveMaximum, language);
    }
  }

  private static ModelsMap modelsMapOf(CodegenModel model) {
    final ModelMap modelMap = new ModelMap();
    modelMap.setModel(model);
    final ModelsMap models = new ModelsMap();
    models.setModels(new ArrayList<>(List.of(modelMap)));
    return models;
  }

  @Test
  @DisplayName("A union variant takes its type as its base name, with each word capitalised")
  void aUnionVariantBaseNameIsItsTypeWithEachWordCapitalised() {
    final AbstractBetterCodegen codegen = codegen("php");
    assertEquals("Reservation", codegen.unionVariantBaseName(variantOf("Reservation")));
    assertEquals("ListString", codegen.unionVariantBaseName(variantOf("List<string>")));
    assertEquals("Byte", codegen.unionVariantBaseName(variantOf("byte[]")));
    assertEquals("MapStringInt32", codegen.unionVariantBaseName(variantOf("map[string]int32")));
  }

  @Test
  @DisplayName("Variants that would share a name are numbered from 2 across oneOf and anyOf together")
  void variantsThatWouldShareANameAreNumberedAcrossOneOfAndAnyOf() {
    final AbstractBetterCodegen codegen = codegen("php");
    codegen.setOpenAPI(new OpenAPI().components(new Components()));
    final CodegenModel model = new CodegenModel();
    model.name = "RetentionLength";
    model.classname = "RetentionLength";
    final CodegenProperty first = variantOf("string");
    final CodegenProperty second = variantOf("string");
    final CodegenProperty third = variantOf("string");
    final CodegenProperty list = variantOf("List<string>");
    model.setComposedSchemas(
        new CodegenComposedSchemas(null, List.of(first, second), List.of(third, list), null));

    codegen.postProcessAllModels(Map.of("RetentionLength", modelsMapOf(model)));

    assertEquals("String", first.vendorExtensions.get("variantName"));
    assertEquals("String2", second.vendorExtensions.get("variantName"));
    assertEquals("String3", third.vendorExtensions.get("variantName"));
    assertEquals("ListString", list.vendorExtensions.get("variantName"));
  }

  @Test
  @DisplayName("Two unions that share a variant property keep their own variant names")
  void twoUnionsThatShareAVariantPropertyKeepTheirOwnVariantNames() {
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI().components(new Components()));
    final CodegenProperty shared = variantOf("String");
    final CodegenProperty other = variantOf("String");
    final CodegenModel pair = new CodegenModel();
    pair.name = "Pair";
    pair.classname = "Pair";
    pair.setComposedSchemas(new CodegenComposedSchemas(null, null, List.of(shared, other), null));
    final CodegenModel single = new CodegenModel();
    single.name = "Single";
    single.classname = "Single";
    single.setComposedSchemas(new CodegenComposedSchemas(null, null, List.of(other, shared), null));

    codegen.postProcessAllModels(
        Map.of("Pair", modelsMapOf(pair), "Single", modelsMapOf(single)));

    assertEquals("String", pair.getComposedSchemas().getAnyOf().get(0).vendorExtensions.get("variantName"));
    assertEquals("String2", pair.getComposedSchemas().getAnyOf().get(1).vendorExtensions.get("variantName"));
    assertEquals("String2", single.getComposedSchemas().getAnyOf().get(1).vendorExtensions.get("variantName"));
  }

  @Test
  @DisplayName("The member name sets of a union hold model names, not raw component keys, in every language")
  void theMemberNameSetsOfAUnionHoldModelNames() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.setOpenAPI(new OpenAPI().components(new Components()
          .addSchemas("ImageRefParam-2", new Schema<>().type("object"))));
      final CodegenModel model = new CodegenModel();
      model.name = "Body";
      model.classname = "Body";
      model.oneOf = new java.util.LinkedHashSet<>(List.of("ImageRefParam-2", "string"));
      model.anyOf = new java.util.LinkedHashSet<>(List.of("ImageRefParam-2"));

      codegen.postProcessAllModels(Map.of("Body", modelsMapOf(model)));

      assertFalse(model.oneOf.contains("ImageRefParam-2"), language);
      assertTrue(model.oneOf.contains(codegen.toModelName("ImageRefParam-2")), language);
      assertTrue(model.oneOf.contains("string"), language);
      assertTrue(model.anyOf.contains(codegen.toModelName("ImageRefParam-2")), language);
    }
  }

  @Test
  @DisplayName("A variant with no word in its type is named Value")
  void aVariantWithNoWordInItsTypeIsNamedValue() {
    final AbstractBetterCodegen codegen = codegen("php");
    codegen.setOpenAPI(new OpenAPI().components(new Components()));
    final CodegenModel model = new CodegenModel();
    model.name = "Blank";
    model.classname = "Blank";
    final CodegenProperty blank = variantOf("[]");
    model.setComposedSchemas(new CodegenComposedSchemas(null, List.of(blank), null, null));

    codegen.postProcessAllModels(Map.of("Blank", modelsMapOf(model)));

    assertEquals("Value", blank.vendorExtensions.get("variantName"));
  }

  @Test
  @DisplayName("A free-form object variant of a union is flagged in every language, a typed one is not")
  void aFreeFormObjectVariantIsFlaggedForEveryLanguage() {
    for (final String language : List.of("java", "kotlin", "dart")) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.setOpenAPI(new OpenAPI().components(new Components()));
      final CodegenModel model = new CodegenModel();
      model.name = "Slot";
      model.classname = "Slot";
      final CodegenProperty typed = variantOf("SlotChoice");
      final CodegenProperty free = variantOf("Object");
      free.isFreeFormObject = true;
      model.setComposedSchemas(new CodegenComposedSchemas(null, null, List.of(typed, free), null));

      codegen.postProcessAllModels(Map.of("Slot", modelsMapOf(model)));

      assertEquals(false, typed.vendorExtensions.get("isFreeFormVariant"), language);
      assertEquals(true, free.vendorExtensions.get("isFreeFormVariant"), language);
    }
  }

  @Test
  @DisplayName("A typed map or array variant is not free-form, even when the schema flags it as one")
  void aTypedMapOrArrayVariantIsNotFreeForm() {
    final AbstractBetterCodegen codegen = codegen("kotlin");
    codegen.setOpenAPI(new OpenAPI().components(new Components()));
    final CodegenModel model = new CodegenModel();
    model.name = "Reading";
    model.classname = "Reading";
    final CodegenProperty map = variantOf("Map<String, String>");
    map.isFreeFormObject = true;
    map.isMap = true;
    final CodegenProperty array = variantOf("List<String>");
    array.isAnyType = true;
    array.isArray = true;
    model.setComposedSchemas(new CodegenComposedSchemas(null, null, List.of(map, array), null));

    codegen.postProcessAllModels(Map.of("Reading", modelsMapOf(model)));

    assertEquals(false, map.vendorExtensions.get("isFreeFormVariant"));
    assertEquals(false, array.vendorExtensions.get("isFreeFormVariant"));
  }

  private static CodegenProperty variantOf(String dataType) {
    final CodegenProperty variant = new CodegenProperty();
    variant.dataType = dataType;
    return variant;
  }

  private static CodegenModel unionOf(String name, String... variants) {
    final CodegenModel union = new CodegenModel();
    union.name = name;
    union.classname = name;
    union.oneOf = new java.util.TreeSet<>(List.of(variants));
    union.discriminator = new CodegenDiscriminator();
    final List<CodegenDiscriminator.MappedModel> mapped = new ArrayList<>();
    for (final String variant : variants) {
      mapped.add(new CodegenDiscriminator.MappedModel(variant, variant));
    }
    union.discriminator.setMappedModels(new java.util.LinkedHashSet<>(mapped));
    return union;
  }

  @Test
  @DisplayName("Go leaves a property that reaches its model through a union variant unboxed")
  void aUnionCycleIsNotIndirectedInGo() {
    final AbstractBetterCodegen codegen = codegen("go");
    final OpenAPI api = new OpenAPI().components(new Components());
    codegen.setOpenAPI(api);
    final Map<String, ModelsMap> all = unionCycleModels();
    codegen.postProcessAllModels(all);
    assertEquals("FilterExpression", unionCycleProperty(all).dataType);
  }

  /** FilterExpression is a oneOf whose FilterNot variant holds a required FilterExpression back. */
  private static Map<String, ModelsMap> unionCycleModels() {
    final CodegenProperty not = new CodegenProperty();
    not.baseName = "not";
    not.name = "not";
    not.complexType = "FilterExpression";
    not.dataType = "FilterExpression";
    not.required = true;
    final CodegenModel filterNot = new CodegenModel();
    filterNot.name = "FilterNot";
    filterNot.classname = "FilterNot";
    filterNot.vars = new ArrayList<>(List.of(not));
    filterNot.allVars = new ArrayList<>(List.of(not));
    filterNot.requiredVars = new ArrayList<>(List.of(not));
    final CodegenModel expression = new CodegenModel();
    expression.name = "FilterExpression";
    expression.classname = "FilterExpression";
    expression.oneOf = new java.util.TreeSet<>(List.of("FilterNot"));
    final Map<String, ModelsMap> all = new java.util.TreeMap<>();
    all.put("FilterExpression", modelsMapOf(expression));
    all.put("FilterNot", modelsMapOf(filterNot));
    return all;
  }

  private static CodegenProperty unionCycleProperty(Map<String, ModelsMap> all) {
    final CodegenModel filterNot = Objects.requireNonNull(all.get("FilterNot")).getModels().get(0).getModel();
    return Objects.requireNonNull(filterNot.vars).get(0);
  }

  @Test
  @DisplayName("a variant reused by a later union keeps the union that declared it first")
  void aVariantKeepsTheFirstUnionThatClaimsIt() {
    final AbstractBetterCodegen codegen = codegen("java");
    final OpenAPI api = new OpenAPI().components(new Components());
    // Declaration order: PetFood first, then DeprecatedFood (which sorts first by name).
    api.getComponents().addSchemas("PetFood", new Schema<>());
    api.getComponents().addSchemas("DeprecatedFood", new Schema<>());
    codegen.setOpenAPI(api);
    final CodegenModel dry = new CodegenModel();
    dry.name = "DryFood";
    dry.classname = "DryFood";
    final Map<String, ModelsMap> all = new java.util.TreeMap<>();
    all.put("DeprecatedFood", modelsMapOf(unionOf("DeprecatedFood", "DryFood")));
    all.put("PetFood", modelsMapOf(unionOf("PetFood", "DryFood")));
    all.put("DryFood", modelsMapOf(dry));

    codegen.wireDiscriminatorParents(all);

    assertEquals("PetFood", dry.parent);
    assertFalse(DiscriminatorWiring.setParent(all, "DryFood", "DeprecatedFood"));
    assertEquals("PetFood", dry.parent);
  }

  @Test
  @DisplayName("a classic allOf base and its children are marked, and the inherited properties flagged")
  void aClassicAllOfBaseAndItsChildrenAreMarked() {
    final CodegenProperty id = new CodegenProperty();
    id.baseName = "id";
    final CodegenProperty extra = new CodegenProperty();
    extra.baseName = "extra";
    final CodegenModel base = unionOf("Base", "Child");
    base.oneOf = new java.util.TreeSet<>();
    base.vars = new ArrayList<>(List.of(id));
    final CodegenProperty childId = new CodegenProperty();
    childId.baseName = "id";
    final CodegenModel child = new CodegenModel();
    child.name = "Child";
    child.classname = "Child";
    child.parent = "Base";
    child.vars = new ArrayList<>(List.of(childId, extra));
    final Map<String, ModelsMap> all = new java.util.TreeMap<>();
    all.put("Base", modelsMapOf(base));
    all.put("Child", modelsMapOf(child));

    DiscriminatorWiring.markClassicInheritance(all);

    assertAll(
        () -> assertTrue(DiscriminatorWiring.isClassicBase(base)),
        () -> assertEquals(true, base.vendorExtensions.get("x-allof-base")),
        () -> assertEquals(true, childId.vendorExtensions.get("x-inherited")),
        () -> assertEquals(null, extra.vendorExtensions.get("x-inherited")));
  }

  @Test
  @DisplayName("a oneOf union is not a classic allOf base")
  void aUnionIsNotAClassicAllOfBase() {
    assertFalse(DiscriminatorWiring.isClassicBase(unionOf("PetFood", "DryFood")));
  }

  @Test
  @DisplayName("a mapped discriminator value wins over the schema name another union implies")
  void aMappedDiscriminatorValueWinsOverAnImplicitOne() {
    final CodegenProperty kind = new CodegenProperty();
    kind.baseName = "kind";
    kind.dataType = "StrictStr";
    final CodegenModel child = new CodegenModel();
    child.name = "Dog";
    child.classname = "Dog";
    child.vars = new ArrayList<>(List.of(kind));
    final CodegenModel mapped = unionOf("Apet", "Dog");
    mapped.discriminator.setPropertyBaseName("kind");
    mapped.discriminator.setMapping(Map.of("woof", "#/components/schemas/Dog"));
    mapped.discriminator.setMappedModels(
        new java.util.LinkedHashSet<>(List.of(new CodegenDiscriminator.MappedModel("woof", "Dog"))));
    final CodegenModel implicit = unionOf("Zpet", "Dog");
    implicit.discriminator.setPropertyBaseName("kind");
    final Map<String, ModelsMap> all = new java.util.TreeMap<>();
    all.put("Apet", modelsMapOf(mapped));
    all.put("Dog", modelsMapOf(child));
    all.put("Zpet", modelsMapOf(implicit));

    codegen("python").applyDiscriminatorDefaults(all);

    assertEquals("\"woof\"", kind.defaultValue);
  }

  private static Schema<Object> objectSchema() {
    final Schema<Object> object = new Schema<>();
    object.setType("object");
    return object;
  }

  private static Schema<Object> typed(String type) {
    final Schema<Object> schema = new Schema<>();
    schema.setType(type);
    return schema;
  }

  @SuppressWarnings("unchecked")
  private static Schema<Object> refTo(String name) {
    return new Schema<>().$ref("#/components/schemas/" + name);
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static Schema<Object> oneOfSchema(Schema<?>... variants) {
    final Schema<Object> union = new Schema<>();
    union.setOneOf(new ArrayList<>(List.of(variants)));
    return union;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static Schema<Object> anyOfSchema(Schema<?>... variants) {
    final Schema<Object> union = new Schema<>();
    union.setAnyOf(new ArrayList<>(List.of(variants)));
    return union;
  }

  /** A spec whose components are the given named schemas. */
  private static OpenAPI specWith(Map<String, ? extends Schema<?>> schemas) {
    final OpenAPI api = new OpenAPI().components(new Components());
    schemas.forEach((name, schema) -> api.getComponents().addSchemas(name, schema));
    return api;
  }

  @Test
  @DisplayName("a typed additionalProperties fills the model type and hands over a value node")
  void typedAdditionalPropertiesFillTheModelType() {
    final Schema<?> typed = new Schema<>().type("object");
    typed.setAdditionalProperties(new StringSchema());
    final Schema<?> untyped = new Schema<>().type("object");
    untyped.setAdditionalProperties(true);
    final Schema<?> empty = new Schema<>().type("object");
    empty.setAdditionalProperties(new Schema<>());
    for (final String language : List.of("java", "kotlin", "csharp", "php", "python", "ruby",
        "node", "dart", "go", "rust", "swift", "elixir")) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.setOpenAPI(new OpenAPI().components(new Components()
          .addSchemas("Typed", typed).addSchemas("Untyped", untyped).addSchemas("Empty", empty)));

      assertEquals(codegen.getTypeDeclaration(new StringSchema()),
          codegen.additionalPropertiesValueType(typed), language);
      assertEquals(null, codegen.additionalPropertiesValueType(untyped), language);
      assertEquals(null, codegen.additionalPropertiesValueType(empty), language);

      final CodegenModel model = codegen.fromModel("Typed", typed);
      assertEquals(true, model.vendorExtensions.get("hasTypedAdditionalProperties"), language);
      assertTrue(model.vendorExtensions.get("additionalPropertiesValue") instanceof CodegenProperty,
          language);
      assertEquals(codegen.getTypeDeclaration(new StringSchema()),
          model.additionalPropertiesType, language);
      final Schema<?> nullableValues = new Schema<>().type("object");
      nullableValues.setAdditionalProperties(new StringSchema().nullable(true));
      final CodegenModel nullableModel = codegen.fromModel("Nullable", nullableValues);
      final Object nullableNode = nullableModel.vendorExtensions.get("additionalPropertiesValue");
      assertTrue(nullableNode instanceof CodegenProperty codegenProperty && codegenProperty.isNullable,
          language);
      for (final String name : List.of("Untyped", "Empty")) {
        final CodegenModel free = codegen.fromModel(name, name.equals("Empty") ? empty : untyped);
        assertEquals(null, free.vendorExtensions.get("additionalPropertiesValue"), language);
        assertEquals(null, free.vendorExtensions.get("hasTypedAdditionalProperties"), language);
      }
    }
  }

  @Test
  @DisplayName("a default written next to a $ref reaches the property")
  void aRefSiblingDefaultIsCarriedOntoTheProperty() {
    final StringSchema availability = new StringSchema();
    availability.setEnum(List.of("available", "on-hold"));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(
        new OpenAPI().components(new Components().addSchemas("Availability", availability)));
    final Schema<?> reference = new Schema<>();
    reference.set$ref("#/components/schemas/Availability");
    reference.setDefault("on-hold");

    final CodegenProperty property = codegen.fromProperty("availability", reference, false, false);

    assertEquals("on-hold", property.vendorExtensions.get("siblingDefault"));
    assertEquals(true, property.vendorExtensions.get("siblingDefaultIsEnum"));
    assertEquals("Availability", property.vendorExtensions.get("siblingDefaultEnumType"));
    assertEquals(
        codegen.toEnumVarName("on-hold", "String"),
        property.vendorExtensions.get("siblingDefaultEnumVar"));
  }

  @Test
  @DisplayName("a default on the allOf wrapper the parser leaves around a $ref reaches the property")
  void aWrappedRefSiblingDefaultIsCarriedOntoTheProperty() {
    final StringSchema availability = new StringSchema();
    availability.setEnum(List.of("available", "on-hold"));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(
        new OpenAPI().components(new Components().addSchemas("Availability", availability)));
    final Schema<?> reference = new Schema<>();
    reference.set$ref("#/components/schemas/Availability");
    final Schema<?> wrapper = new Schema<>();
    wrapper.addAllOfItem(reference);
    wrapper.setDefault("on-hold");

    final CodegenProperty property = codegen.fromProperty("availability", wrapper, false, false);

    assertEquals("on-hold", property.vendorExtensions.get("siblingDefault"));
    assertEquals(true, property.vendorExtensions.get("siblingDefaultIsEnum"));
    assertEquals("Availability", property.vendorExtensions.get("siblingDefaultEnumType"));
  }

  @Test
  @DisplayName("a default that names a member which is a reserved word is the member the enum declares")
  void aDefaultNamingAReservedWordMemberIsTheDeclaredMember() {
    final StringSchema mode = new StringSchema();
    mode.setEnum(List.of("default", "strict"));
    mode.setDefault("default");
    final AbstractBetterCodegen codegen = codegen("go");
    codegen.setOpenAPI(new OpenAPI().components(new Components().addSchemas("Mode", mode)));
    final Schema<?> reference = new Schema<>();
    reference.set$ref("#/components/schemas/Mode");

    final CodegenProperty property = codegen.fromProperty("mode", reference, false, false);

    assertEquals("Default", property.vendorExtensions.get("siblingDefaultEnumVar"));
  }

  @Test
  @DisplayName("a default the referenced enum component declares reaches the property")
  void aComponentEnumDefaultIsCarriedOntoTheProperty() {
    final StringSchema swatch = new StringSchema();
    swatch.setEnum(List.of("red", "green", "blue"));
    swatch.setDefault("green");
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI().components(new Components().addSchemas("Swatch", swatch)));
    final Schema<?> reference = new Schema<>();
    reference.set$ref("#/components/schemas/Swatch");

    final CodegenProperty property = codegen.fromProperty("swatch", reference, false, false);

    assertEquals("green", property.vendorExtensions.get("siblingDefault"));
    assertEquals(true, property.vendorExtensions.get("siblingDefaultIsEnum"));
    assertEquals("Swatch", property.vendorExtensions.get("siblingDefaultEnumType"));
    assertEquals("GREEN", property.vendorExtensions.get("siblingDefaultEnumVar"));
  }

  @Test
  @DisplayName("a default written next to a $ref wins over the enum component's own default")
  void aRefSiblingDefaultWinsOverTheComponentDefault() {
    final StringSchema swatch = new StringSchema();
    swatch.setEnum(List.of("red", "green", "blue"));
    swatch.setDefault("green");
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI().components(new Components().addSchemas("Swatch", swatch)));
    final Schema<?> reference = new Schema<>();
    reference.set$ref("#/components/schemas/Swatch");
    reference.setDefault("blue");

    final CodegenProperty property = codegen.fromProperty("swatch", reference, false, false);

    assertEquals("blue", property.vendorExtensions.get("siblingDefault"));
  }

  @Test
  @DisplayName("a $ref to a schema that is not an enum takes no default from the component")
  void aNonEnumComponentDefaultIsNotCarried() {
    final StringSchema label = new StringSchema();
    label.setDefault("untitled");
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI().components(new Components().addSchemas("Label", label)));
    final Schema<?> reference = new Schema<>();
    reference.set$ref("#/components/schemas/Label");

    final CodegenProperty property = codegen.fromProperty("label", reference, false, false);

    assertEquals(null, property.vendorExtensions.get("siblingDefault"));
  }

  @Test
  @DisplayName("a parameter named like an injected argument is suffixed, others are untouched")
  void injectedArgumentNamesAreSuffixedByTheSharedToParamName() {
    assertEquals("optionsParam", codegen("csharp").toParamName("options"));
    assertEquals("cancellationTokenParam", codegen("csharp").toParamName("cancellationToken"));
    assertEquals("requestOptionsParam", codegen("node").toParamName("requestOptions"));
    assertEquals("opts_param", codegen("elixir").toParamName("opts"));
    assertEquals("api_param", codegen("elixir").toParamName("api"));
    assertEquals("optionsParam", codegen("java").toParamName("options"));
    assertEquals("petId", codegen("java").toParamName("pet_id"));
    assertEquals("petId", codegen("csharp").toParamName("pet_id"));
  }

  @Test
  @DisplayName("a parameter named like a local that two SDKs reserve has the same public name in all twelve")
  void aNameTwoSdksReserveIsSuffixedInEveryLanguage() {
    for (final String language : List.of("java", "kotlin", "csharp", "php", "python", "ruby", "node", "dart", "go",
        "rust", "swift", "elixir")) {
      final String suffixed = codegen(language).toParamName("path");
      assertTrue(suffixed.startsWith("path") && suffixed.length() > "path".length(),
          language + " leaves the path parameter " + suffixed);
      final String url = codegen(language).toParamName("url");
      assertTrue(url.startsWith("url") && url.length() > "url".length(), language + " leaves " + url);
    }
  }

  @Test
  @DisplayName("an optional parameter that is no argument of the method keeps its name in every language")
  void anOptionalOptionsMemberTakesNoSuffix() {
    for (final String language : List.of("java", "kotlin", "csharp", "php", "python", "ruby", "node", "dart", "go",
        "rust", "swift", "elixir")) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.setOpenAPI(new OpenAPI());
      final CodegenParameter optional = codegen.fromParameter(
          new io.swagger.v3.oas.models.parameters.QueryParameter().name("url")
              .schema(new io.swagger.v3.oas.models.media.StringSchema()), new HashSet<>());
      final CodegenParameter required = codegen.fromParameter(
          new io.swagger.v3.oas.models.parameters.QueryParameter().name("url").required(true)
              .schema(new io.swagger.v3.oas.models.media.StringSchema()), new HashSet<>());
      assertEquals("url", optional.paramName, language);
      assertTrue(required.paramName.length() > "url".length(), language + " " + required.paramName);
    }
  }

  @Test
  @DisplayName("a scheme with several OAuth2 flows gets an authenticator for each of them")
  void everyDeclaredOAuthFlowGetsAnAuthenticator() {
    final io.swagger.v3.oas.models.security.OAuthFlows flows =
        new io.swagger.v3.oas.models.security.OAuthFlows()
            .authorizationCode(new io.swagger.v3.oas.models.security.OAuthFlow()
                .authorizationUrl("https://auth.example.com/authorize")
                .tokenUrl("https://auth.example.com/token"))
            .clientCredentials(new io.swagger.v3.oas.models.security.OAuthFlow()
                .tokenUrl("https://auth.example.com/token"));
    final io.swagger.v3.oas.models.security.SecurityScheme scheme =
        new io.swagger.v3.oas.models.security.SecurityScheme()
            .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2)
            .flows(flows);

    assertEquals(List.of("clientCredentials", "authorizationCode"),
        io.github.mridang.codegen.generators.auth.SecuritySchemeSpecs.declaredOAuthFlows(scheme));
    final List<SchemeAuthSpec> specs =
        codegen("java").buildSchemeAuthSpecs("sso", scheme);
    assertAll(
        () -> assertEquals(List.of("ClientCredentials", "AuthorizationCode"),
            specs.stream().map(SchemeAuthSpec::oauthSuffix).collect(Collectors.toList())),
        () -> assertEquals(List.of("OAuth2ClientCredentialsAuthenticator",
            "OAuth2AuthorizationCodeAuthenticator"),
            specs.stream().map(SchemeAuthSpec::baseClass).collect(Collectors.toList())));
  }

  @Test
  @DisplayName("each flow of a scheme gets env vars only for its own parameters")
  void flowEnvVarsStayWithinItsOwnParameters() {
    final io.swagger.v3.oas.models.security.OAuthFlows flows =
        new io.swagger.v3.oas.models.security.OAuthFlows()
            .authorizationCode(new io.swagger.v3.oas.models.security.OAuthFlow()
                .authorizationUrl("https://auth.example.com/authorize")
                .tokenUrl("https://auth.example.com/token"))
            .implicit(new io.swagger.v3.oas.models.security.OAuthFlow()
                .authorizationUrl("https://auth.example.com/authorize"));
    final io.swagger.v3.oas.models.security.SecurityScheme scheme =
        new io.swagger.v3.oas.models.security.SecurityScheme()
            .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2)
            .flows(flows);
    final io.swagger.v3.oas.models.OpenAPI openAPI = new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components().addSecuritySchemes("sso", scheme));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.processOpenAPI(openAPI);
    final List<SchemeAuthSpec> specs =
        codegen.buildSchemeAuthSpecs("sso", scheme);
    final List<String> implicitFields = specs.stream()
        .filter(spec -> "Implicit".equals(spec.oauthSuffix()))
        .findFirst().orElseThrow()
        .paramNames().stream().filter(name -> !"host".equals(name)).collect(Collectors.toList());
    assertEquals(List.of("clientId"), implicitFields);
    @SuppressWarnings("unchecked")
    final List<Map<String, Object>> implicitEnv = Objects.requireNonNull(
        (List<Map<String, Object>>) codegen.baseSchemeContext(specs.stream()
            .filter(spec -> "Implicit".equals(spec.oauthSuffix()))
            .findFirst().orElseThrow()).get("envVars"));
    assertEquals(List.of("clientId"),
        implicitEnv.stream().map(e -> String.valueOf(e.get("field"))).collect(Collectors.toList()));
  }

  @Test
  @DisplayName("an http scheme other than basic, bearer and digest is named in the warning")
  void unsupportedHttpSchemeIsNamed() {
    final io.swagger.v3.oas.models.security.SecurityScheme negotiate =
        new io.swagger.v3.oas.models.security.SecurityScheme()
            .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP)
            .scheme("negotiate");
    assertEquals(
        "Unsupported http security scheme 'negotiate' for 'legacy': only basic, bearer and digest"
            + " get an authenticator",
        io.github.mridang.codegen.generators.auth.SecuritySchemeSpecs.unsupportedSchemeMessage("legacy", negotiate));
    assertEquals(null, codegen("java").buildSchemeAuthSpec("legacy", negotiate));
  }

  @Test
  @DisplayName("an http digest scheme gets a digest authenticator with a username and a password")
  void digestSchemeGetsAnAuthenticator() {
    final io.swagger.v3.oas.models.security.SecurityScheme digest =
        new io.swagger.v3.oas.models.security.SecurityScheme()
            .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP)
            .scheme("Digest");
    final SchemeAuthSpec spec =
        java.util.Objects.requireNonNull(codegen("java").buildSchemeAuthSpec("legacy", digest));
    assertEquals("DigestAuthenticator", spec.baseClass());
    assertEquals(java.util.List.of("host", "username", "password"), spec.paramNames());
  }

  @Test
  @DisplayName("every SDK exposes one environment variable per credential field")
  void environmentVariableNamesAreExposedToEveryLanguage() {
    final io.swagger.v3.oas.models.security.SecurityScheme bearer =
        new io.swagger.v3.oas.models.security.SecurityScheme()
            .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP)
            .scheme("bearer");
    final io.swagger.v3.oas.models.security.SecurityScheme key =
        new io.swagger.v3.oas.models.security.SecurityScheme()
            .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
            .in(io.swagger.v3.oas.models.security.SecurityScheme.In.HEADER)
            .name("X-Key");
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.additionalProperties().put("envVarPrefix", "Acme SDK");
      codegen.processOpts();
      codegen.processOpenAPI(
          new OpenAPI()
              .info(new io.swagger.v3.oas.models.info.Info().title("Acme").version("1"))
              .components(
                  new Components().addSecuritySchemes("tok", bearer).addSecuritySchemes("key", key)));

      @SuppressWarnings("unchecked")
      final List<Map<String, Object>> vars =
          (List<Map<String, Object>>)
              Objects.requireNonNull(codegen.additionalProperties().get("securitySchemeEnvVars"));
      assertEquals(
          List.of("ACME_SDK_API_KEY", "ACME_SDK_TOKEN"),
          vars.stream().map(v -> String.valueOf(v.get("envName"))).collect(Collectors.toList()),
          language);
      assertEquals("key", vars.get(0).get("schemeId"), language);
      assertEquals("apiKey", vars.get(0).get("field"), language);
    }
  }

    private static io.swagger.v3.oas.models.OpenAPI securedSpec(
            @javax.annotation.Nullable final List<io.swagger.v3.oas.models.security.SecurityRequirement> global) {
        final io.swagger.v3.oas.models.Components components = new Components();
        components.addSecuritySchemes("zKey", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
                .in(io.swagger.v3.oas.models.security.SecurityScheme.In.HEADER)
                .name("X-Key"));
        components.addSecuritySchemes("aBearer", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP)
                .scheme("bearer"));
        components.addSecuritySchemes("mTls", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.MUTUALTLS));
        final io.swagger.v3.oas.models.OpenAPI spec = new OpenAPI().components(components);
        spec.setSecurity(global);
        return spec;
    }

    private static io.swagger.v3.oas.models.security.SecurityRequirement requirement(
            final String... schemes) {
        final io.swagger.v3.oas.models.security.SecurityRequirement requirement =
                new io.swagger.v3.oas.models.security.SecurityRequirement();
        for (final String scheme : schemes) {
            requirement.addList(scheme);
        }
        return requirement;
    }

    private static List<String> schemeIds(final List<Map<String, Object>> order) {
        final List<String> ids = new ArrayList<>();
        for (final Map<String, Object> entry : order) {
            ids.add((String) entry.get("schemeId"));
        }
        return ids;
    }

    @Test
    @DisplayName("a repeated operation id is numbered once, and the nickname follows the numbered id")
    void aRepeatedOperationIdNumbersTheNicknameWithTheId() {
        final AbstractBetterCodegen codegen = codegen("node");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI());
        final Map<String, List<org.openapitools.codegen.CodegenOperation>> group = new java.util.HashMap<>();
        for (final String path : List.of("/a", "/b")) {
            final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
            operation.setOperationId("status");
            operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
            final org.openapitools.codegen.CodegenOperation op =
                    codegen.fromOperation(path, "post", operation, new ArrayList<>());
            codegen.addOperationToGroup("default", path, operation, op, group);
        }
        final List<org.openapitools.codegen.CodegenOperation> ops = Objects.requireNonNull(group.get("default"));
        assertAll(
                () -> assertEquals(List.of("status", "status_0"),
                        ops.stream().map(o -> o.operationId).collect(Collectors.toList())),
                () -> assertEquals(List.of("status", "status_0"),
                        ops.stream().map(o -> o.nickname).collect(Collectors.toList())));
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("fromOperation exposes the order and the has-flag on the op decorator")
    void fromOperationExposesSecuritySchemeOrder() {
        final AbstractBetterCodegen codegen = codegen("java");
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(null);
        codegen.setOpenAPI(spec);
        final io.swagger.v3.oas.models.Operation secured = new io.swagger.v3.oas.models.Operation();
        secured.setOperationId("listItems");
        secured.setSecurity(List.of(requirement("zKey"), requirement("aBearer")));
        secured.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
        final io.swagger.v3.oas.models.Operation open = new io.swagger.v3.oas.models.Operation();
        open.setOperationId("health");
        open.setSecurity(new ArrayList<>());
        open.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
        final Map<String, Object> securedOp = Objects.requireNonNull((Map<String, Object>) codegen
                .fromOperation("/items", "get", secured, new ArrayList<>()).vendorExtensions.get("op"));
        final Map<String, Object> openOp = Objects.requireNonNull((Map<String, Object>) codegen
                .fromOperation("/health", "get", open, new ArrayList<>()).vendorExtensions.get("op"));
        assertAll(
                () -> assertTrue(Objects.requireNonNull((Boolean) securedOp.get("hasSecuritySchemes"))),
                () -> assertEquals(
                        List.of("zKey", "aBearer"),
                        schemeIds(Objects.requireNonNull((List<Map<String, Object>>) securedOp.get("securitySchemeOrder")))),
                () -> assertFalse(Objects.requireNonNull((Boolean) openOp.get("hasSecuritySchemes"))),
                () -> assertTrue(Objects.requireNonNull((List<?>) openOp.get("securitySchemeOrder")).isEmpty()));
    }

    @Test
    @DisplayName("marks a scalar ipv4, ipv6 or string decimal property and leaves a container and a number alone")
    void marksNativeFormats() {
        final CodegenProperty ipv4 = formatted("ipv4", "string", false);
        final CodegenProperty ipv6 = formatted("ipv6", "string", false);
        final CodegenProperty decimalString = formatted("decimal", "string", false);
        final CodegenProperty decimalNumber = formatted("decimal", "number", false);
        final CodegenProperty container = formatted("ipv6", "string", true);
        for (final CodegenProperty property : List.of(ipv4, ipv6, decimalString, decimalNumber, container)) {
            AbstractBetterCodegen.markNativeFormats(property);
        }
        assertAll(
                () -> assertEquals(true, ipv4.vendorExtensions.get("isIpv4")),
                () -> assertEquals(false, ipv4.vendorExtensions.get("isIpv6")),
                () -> assertEquals(true, ipv6.vendorExtensions.get("isIpv6")),
                () -> assertEquals(true, decimalString.vendorExtensions.get("isDecimalString")),
                () -> assertEquals(false, decimalNumber.vendorExtensions.get("isDecimalString")),
                () -> assertFalse(container.vendorExtensions.containsKey("isIpv6")));
    }

    private static CodegenProperty formatted(String format, String openApiType, boolean container) {
        final CodegenProperty property = new CodegenProperty();
        property.dataFormat = format;
        property.openApiType = openApiType;
        property.isContainer = container;
        return property;
    }

    /* The enum member names and descriptions an author supplies (issues 149 and 150). */

    private static List<EnumVarMap> enumVars(
            String language, List<Object> values, Map<String, Object> extensions, String datatype) {
        final AbstractBetterCodegen codegen = codegen(language);
        final List<EnumVarMap> vars = codegen.buildEnumVars(values, datatype);
        codegen.postProcessEnumVars(vars);
        codegen.updateEnumVarsWithExtensions(vars, extensions, datatype);
        return vars;
    }

    private static List<String> names(List<EnumVarMap> vars) {
        return vars.stream().map(v -> String.valueOf(v.get("name"))).collect(Collectors.toList());
    }

    private static Map<String, Object> ext(String key, Object value) {
        final Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put(key, value);
        return map;
    }

    @Test
    @DisplayName("each spelling of the names key names the members, by array")
    void everyNameSpellingAppliesAnArray() {
        for (final String key : List.of("x-enum-varnames", "x-enumNames", "x-enumnames")) {
            assertEquals(
                    List.of("SMALL", "MEDIUM"),
                    names(enumVars("java", List.of("s", "m"), ext(key, List.of("Small", "Medium")), "String")),
                    key);
        }
    }

    @Test
    @DisplayName("each spelling of the descriptions key sets enumDescription")
    void everyDescriptionSpellingApplies() {
        for (final String key :
                List.of("x-enum-descriptions", "x-enumDescriptions", "x-enumdescriptions")) {
            final List<EnumVarMap> vars =
                    enumVars("java", List.of("s", "m"), ext(key, List.of("One.", "Two.")), "String");
            assertEquals("One.", vars.get(0).get("enumDescription"), key);
            assertEquals("Two.", vars.get(1).get("enumDescription"), key);
        }
    }

    @Test
    @DisplayName("an object of names applies by wire value and derives the members it does not list")
    void objectNamesApplyByWireValue() {
        final Map<String, Object> names = new java.util.LinkedHashMap<>();
        names.put("b", "Second One");
        assertEquals(
                List.of("A", "SECOND_ONE", "C"),
                names(enumVars("java", List.of("a", "b", "c"), ext("x-enumnames", names), "String")));
    }

    @Test
    @DisplayName("an integer object key matches the integer wire value")
    void integerObjectKeyMatches() {
        final Map<String, Object> names = new java.util.LinkedHashMap<>();
        names.put("2", "Mid");
        final List<EnumVarMap> vars =
                enumVars("java", List.of(1, 2, 3), ext("x-enumNames", names), "Integer");
        assertEquals("MID", vars.get(1).get("name"));
        assertEquals("2", vars.get(1).get("wire"));
    }

    @Test
    @DisplayName("the first spelling present wins as a whole")
    void firstSpellingWins() {
        final Map<String, Object> both = new java.util.LinkedHashMap<>();
        both.put("x-enumnames", List.of("Ignored"));
        both.put("x-enum-varnames", List.of("Winner"));
        assertEquals("WINNER", enumVars("java", List.of("a"), both, "String").get(0).get("name"));
    }

    @Test
    @DisplayName("an array shorter or longer than the enum applies where it can")
    void arrayLengthMismatch() {
        assertEquals(
                List.of("FIRST", "B"),
                names(enumVars("java", List.of("a", "b"), ext("x-enumNames", List.of("First")), "String")));
        assertEquals(
                List.of("FIRST"),
                names(enumVars("java", List.of("a"), ext("x-enumNames", List.of("First", "Extra")), "String")));
    }

    @Test
    @DisplayName("a null, blank or non-text entry means not supplied")
    void unsuppliedEntriesKeepTheDerivedName() {
        final List<Object> entries = new ArrayList<>();
        entries.add(null);
        entries.add("  ");
        entries.add(7);
        assertEquals(
                List.of("A", "B", "C"),
                names(enumVars("java", List.of("a", "b", "c"), ext("x-enumNames", entries), "String")));
    }

    @Test
    @DisplayName("names align with the schema's enum array when a nullable enum lists null")
    void nullEntryKeepsTheSpecIndex() {
        final List<Object> values = new ArrayList<>();
        values.add("a");
        values.add(null);
        values.add("b");
        assertEquals(
                List.of("ALPHA", "BETA"),
                names(enumVars("java", values, ext("x-enumNames", java.util.Arrays.asList("Alpha", "Ignored", "Beta")), "String")));
    }

    @Test
    @DisplayName("a supplied name is cleaned and cased like a derived one, per language")
    void suppliedNameIsCleanedAndCased() {
        assertEquals("ON_HOLD", enumVars("java", List.of("x"), ext("x-enumNames", List.of("on hold")), "String").get(0).get("name"));
        assertEquals("OnHold", enumVars("rust", List.of("x"), ext("x-enumNames", List.of("on hold")), "String").get(0).get("name"));
        assertEquals("onHold", enumVars("dart", List.of("x"), ext("x-enumNames", List.of("on hold")), "String").get(0).get("name"));
        assertEquals("N1ST", enumVars("java", List.of("x"), ext("x-enumNames", List.of("1st")), "String").get(0).get("name"));
    }

    @Test
    @DisplayName("a supplied name with no letter or digit keeps the derived name")
    void emptyCleanNameKeepsTheDerivedName() {
        assertEquals("X", enumVars("java", List.of("x"), ext("x-enumNames", List.of("@@")), "String").get(0).get("name"));
    }

    @Test
    @DisplayName("two supplied names equal after casing are made distinct and keep their wires")
    void collidingSuppliedNamesGetSuffixes() {
        final List<EnumVarMap> vars =
                enumVars("java", List.of("p", "q"), ext("x-enumNames", List.of("Active", "active")), "String");
        assertEquals(List.of("ACTIVE", "ACTIVE2"), names(vars));
        assertEquals("q", vars.get(1).get("wire"));
    }

    @Test
    @DisplayName("enumDescription is absent for blank and null entries")
    void blankDescriptionIsNotWritten() {
        final List<Object> entries = new ArrayList<>();
        entries.add("");
        entries.add(null);
        entries.add("  ");
        for (final Map<String, Object> var :
                enumVars("java", List.of("a", "b", "c"), ext("x-enumDescriptions", entries), "String")) {
            assertFalse(var.containsKey("enumDescription"), String.valueOf(var));
        }
    }

    @Test
    @DisplayName("without any key the members and entries are exactly the derived ones")
    void noKeysChangesNothing() {
        for (final String lang : CODEGENS.keySet()) {
            final List<EnumVarMap> vars =
                    enumVars(lang, List.of("on-hold", "b"), new HashMap<>(), "String");
            assertEquals(codegen(lang).toEnumVarName("on-hold", "String"), vars.get(0).get("name"), lang);
            assertFalse(vars.get(0).containsKey("enumDescription"), lang);
            assertFalse(vars.get(0).containsKey("nameSupplied"), lang);
        }
    }

    @Test
    @DisplayName("enumMemberName agrees with the declared members for the same schema")
    void enumMemberNameAgreesWithTheDeclaredMembers() {
        final Schema<String> schema = new StringSchema();
        schema.setEnum(List.of("paused", "active", "live"));
        final Map<String, Object> names = new java.util.LinkedHashMap<>();
        names.put("paused", "on hold");
        names.put("active", "Active");
        names.put("live", "active");
        schema.addExtension("x-enumnames", names);
        for (final String lang : CODEGENS.keySet()) {
            final AbstractBetterCodegen codegen = codegen(lang);
            final List<EnumVarMap> vars =
                    enumVars(lang, List.of("paused", "active", "live"), names("x-enumnames", names), "String");
            for (final Map<String, Object> var : vars) {
                if (var.get("wire") == null) {
                    continue;
                }
                assertEquals(
                        var.get("name"),
                        codegen.enumMemberName(schema, String.valueOf(var.get("wire")), "String"),
                        lang + " " + var.get("wire"));
            }
        }
    }

    private static Map<String, Object> names(String key, Object value) {
        return ext(key, value);
    }

    @Test
    @DisplayName("enumMemberName without a names key is the derived name")
    void enumMemberNameWithoutKeysIsDerived() {
        final Schema<String> schema = new StringSchema();
        schema.setEnum(List.of("on-hold"));
        assertEquals("ON_HOLD", codegen("java").enumMemberName(schema, "on-hold", "String"));
    }

    @Test
    @DisplayName("a member named like what the enum type declares itself gets the numbered suffix")
    void reservedMemberNamesAreSuffixed() {
        assertEquals("VALUES2", enumVars("ruby", List.of("values"), ext("x-enumNames", List.of("VALUES")), "String").get(0).get("name"));
        assertEquals("value2", enumVars("dart", List.of("x"), ext("x-enumNames", List.of("value")), "String").get(0).get("name"));
        assertEquals("description2", enumVars("swift", List.of("x"), ext("x-enumNames", List.of("description")), "String").get(0).get("name"));
        assertEquals("all_values_2", enumVars("elixir", List.of("x"), ext("x-enumNames", List.of("all values")), "String").get(0).get("name"));
        assertEquals("binding2", enumVars("elixir", List.of("binding"), ext("x-enumNames", List.of("binding")), "String").get(0).get("name"));
    }

    @Test
    @DisplayName("a derived member named like what the enum type declares itself gets the suffix too")
    void derivedReservedMemberNamesAreSuffixed() {
        assertEquals("VALUES2", enumVars("ruby", List.of("values"), new HashMap<>(), "String").get(0).get("name"));
    }

    @Test
    @DisplayName("the info summary stands in for a missing description and the contact and license reach templates")
    void infoMetadataReachesTemplates() {
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.processOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
                .info(new io.swagger.v3.oas.models.info.Info()
                        .title("Widget API")
                        .summary("Widgets in one place")
                        .termsOfService("https://example.com/terms")
                        .contact(new io.swagger.v3.oas.models.info.Contact()
                                .name("Widget team")
                                .email("team@example.com")
                                .url("https://example.com/help"))
                        .license(new io.swagger.v3.oas.models.info.License()
                                .name("Apache 2.0")
                                .identifier("Apache-2.0"))));
        final Map<String, Object> props = codegen.additionalProperties();
        assertAll(
                () -> assertEquals("Widgets in one place", props.get("appDescription")),
                () -> assertEquals("Widgets in one place", props.get("appSummary")),
                () -> assertEquals("Widget team", props.get("infoContactName")),
                () -> assertEquals("team@example.com", props.get("infoContactEmail")),
                () -> assertEquals("https://example.com/help", props.get("infoContactUrl")),
                () -> assertEquals("Apache 2.0", props.get("licenseName")),
                () -> assertEquals("https://example.com/terms", props.get("infoTermsOfService")),
                () -> assertEquals("Apache-2.0", props.get("licenseId")),
                () -> assertTrue(Boolean.TRUE.equals(props.get("hasInfoBlock"))));
    }

    @Test
    @DisplayName("the version option wins over info.version, which is used when no option is given")
    void versionOptionWinsOverInfoVersion(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(spec, "openapi: 3.1.0\ninfo:\n  title: T\n  version: 2.4.1\n");
        final AbstractBetterCodegen codegen = codegen("node");
        codegen.setInputSpec(spec.toString());
        assertEquals("2.4.1", codegen.versionFromOptionOrSpec(
                "packageVersion", "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver));
        codegen.additionalProperties().put("packageVersion", "9.0.0");
        assertEquals("9.0.0", codegen.versionFromOptionOrSpec(
                "packageVersion", "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver));
    }

    @Test
    @DisplayName("a group named by a reserved word is escaped for its field, not for its accessor")
    void reservedGroupNameIsEscapedOnlyForTheField() {
        final AbstractBetterCodegen codegen = codegen("java");
        final org.openapitools.codegen.model.OperationMap group =
                new org.openapitools.codegen.model.OperationMap();
        group.setClassname("DefaultApi");
        group.setOperation(new ArrayList<>());
        final org.openapitools.codegen.model.OperationsMap objs =
                new org.openapitools.codegen.model.OperationsMap();
        objs.put("operations", group);
        codegen.postProcessOperationsWithModels(objs, new ArrayList<>());
        final Map<?, ?> operations = (Map<?, ?>) objs.get("operations");
        assertAll(
                () -> assertEquals("defaultValue", operations.get("clientPropertyName")),
                () -> assertEquals("Default", operations.get("clientAccessorSuffix")));
    }

    @Test
    @DisplayName("an operation whose id starts with a digit or is a keyword gets a legal method name in every language")
    void operationIdsThatAreNotLegalNamesAreMadeLegal() {
        final List<List<String>> rows = List.of(
                List.of("java", "2STATUSR258", "n2STATUSR258"),
                List.of("java", "else", "elseValue"),
                List.of("java", "Self", "self"),
                List.of("kotlin", "2STATUSR258", "n2STATUSR258"),
                List.of("kotlin", "else", "elseValue"),
                List.of("kotlin", "for", "forValue"),
                List.of("kotlin", "Self", "self"),
                List.of("csharp", "2STATUSR258", "N2STATUSR258"),
                List.of("csharp", "else", "_Else"),
                List.of("csharp", "Self", "Self"),
                List.of("php", "2STATUSR258", "call2STATUSR258"),
                List.of("php", "else", "callElse"),
                List.of("php", "Self", "self"),
                List.of("python", "2STATUSR258", "n2_statusr258"),
                List.of("python", "else", "else_"),
                List.of("python", "Self", "self"),
                List.of("ruby", "2STATUSR258", "call_2_statusr258"),
                List.of("ruby", "else", "call_else"),
                List.of("ruby", "Self", "call_self"),
                List.of("node", "2STATUSR258", "n2STATUSR258"),
                List.of("node", "else", "_else"),
                List.of("node", "Self", "self"),
                List.of("dart", "2STATUSR258", "n2STATUSR258"),
                List.of("dart", "else", "else_"),
                List.of("dart", "Self", "self"),
                List.of("go", "2STATUSR258", "Call2STATUSR258"),
                List.of("go", "else", "CallElse"),
                List.of("go", "Self", "Self"),
                List.of("rust", "2STATUSR258", "n2_statusr258"),
                List.of("rust", "else", "r#else"),
                List.of("rust", "Self", "_self"),
                List.of("swift", "2STATUSR258", "n2STATUSR258"),
                List.of("swift", "else", "_else"),
                List.of("swift", "Self", "_self"),
                List.of("elixir", "2STATUSR258", "n2_statusr258"),
                List.of("elixir", "else", "_else"),
                List.of("elixir", "Self", "_self"));
        final List<Executable> checks = new ArrayList<>();
        for (final List<String> row : rows) {
            final String language = row.get(0);
            checks.add(() -> assertEquals(row.get(2), codegen(language).toOperationId(row.get(1)), language + " " + row.get(1)));
        }
        assertAll(checks);
    }

    @Test
    @SuppressWarnings("rawtypes")
    @DisplayName("a wrapper of a wrapper points at the end of the chain")
    void aWrapperOfAWrapperPointsAtTheEndOfTheChain() {
        final Map<String, Schema> components = new LinkedHashMap<>();
        components.put("Name", new StringSchema());
        components.put("Item", new Schema<>().allOf(List.of(new Schema<>().$ref("#/components/schemas/Name")))
                .description("an item"));
        final Schema<?> wrapper = new Schema<>().allOf(List.of(new Schema<>().$ref("#/components/schemas/Item")));
        components.put("Wrapper", wrapper);

        AbstractBetterCodegen.flattenWrapperChains(components);

        assertEquals("#/components/schemas/Name", ((Schema<?>) wrapper.getAllOf().get(0)).get$ref());
    }

    @Test
    @DisplayName("two operations of a path that declares servers do not share the extensions of a server")
    void operationsOfOnePathDoNotShareTheExtensionsOfItsServers() {
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI());
        final io.swagger.v3.oas.models.servers.Server server =
                new io.swagger.v3.oas.models.servers.Server().url("https://stream.example.com");
        server.addExtension("x-server-name", "stream");
        final List<io.swagger.v3.oas.models.servers.Server> servers = List.of(server);
        final List<org.openapitools.codegen.CodegenOperation> ops = new ArrayList<>();
        for (final String id : List.of("deleteThing", "getThing")) {
            final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
            operation.setOperationId(id);
            operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
            ops.add(codegen.fromOperation("/things", id.startsWith("get") ? "get" : "delete", operation, servers));
        }

        assertFalse(ops.get(0).servers.get(0).vendorExtensions == ops.get(1).servers.get(0).vendorExtensions);
    }

    @Test
    @DisplayName("tags that name one API class share the first of them")
    void tagsThatNameOneApiClassShareTheFirstOfThem() {
        final io.swagger.v3.oas.models.Operation first = new io.swagger.v3.oas.models.Operation()
                .tags(new ArrayList<>(List.of("brand_protection")));
        final io.swagger.v3.oas.models.Operation second = new io.swagger.v3.oas.models.Operation()
                .tags(new ArrayList<>(List.of("Brand Protection", "other")));
        final io.swagger.v3.oas.models.OpenAPI api = new io.swagger.v3.oas.models.OpenAPI().paths(
                new io.swagger.v3.oas.models.Paths()
                        .addPathItem("/a", new io.swagger.v3.oas.models.PathItem().get(first))
                        .addPathItem("/b", new io.swagger.v3.oas.models.PathItem().get(second)));

        codegen("python").mergeTagsOfOneApi(api);

        assertEquals(List.of("brand_protection"), first.getTags());
        assertEquals(List.of("brand_protection", "other"), second.getTags());
    }

    @Test
    @SuppressWarnings("rawtypes")
    @DisplayName("an allOf of strings is a string with the format of the branch that has one")
    void anAllOfOfScalarsIsOneScalar() {
        final Map<String, Schema> components = new LinkedHashMap<>();
        components.put("Timestamp", new Schema<>().type("string").format("date-time"));
        components.put("CreatedAt", new Schema<>()
                .allOf(List.of(new Schema<>().type("string"), new Schema<>().$ref("#/components/schemas/Timestamp"))));
        components.put("Mixed", new Schema<>()
                .allOf(List.of(new Schema<>().type("string"), new Schema<>().type("object"))));

        AbstractBetterCodegen.mergeScalarAllOf(components);

        assertEquals("string", components.get("CreatedAt").getType());
        assertEquals("date-time", components.get("CreatedAt").getFormat());
        assertEquals(null, components.get("CreatedAt").getAllOf());
        assertEquals(2, components.get("Mixed").getAllOf().size());
    }

    @Test
    @DisplayName("an operation's type names are the same in every language, however its method name is escaped")
    void operationTypeNamesAreTheSameInEveryLanguage() {
        final List<String> languages = List.of("java", "kotlin", "csharp", "php", "python", "ruby", "node", "dart",
                "go", "rust", "swift", "elixir");
        final Map<String, String> expected =
                Map.of("for", "For", "else", "Else", "Self", "Self", "getPetById", "GetPetById",
                        "2STATUSR258", "N2STATUSR258");
        final List<Executable> checks = new ArrayList<>();
        for (final String language : languages) {
            final AbstractBetterCodegen codegen = codegen(language);
            expected.forEach((id, type) -> checks.add(() -> {
                final CodegenOperation op = new CodegenOperation();
                op.operationIdOriginal = id;
                op.operationId = codegen.toOperationId(id);
                assertEquals(type, codegen.decidedOperation(op).typeStem(), language + " " + id);
            }));
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("info.version the ecosystem does not accept keeps the default version")
    void unacceptedInfoVersionKeepsTheDefault(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(spec, "openapi: 3.1.0\ninfo:\n  title: T\n  version: 2024.1\n");
        final AbstractBetterCodegen codegen = codegen("node");
        codegen.setInputSpec(spec.toString());
        assertEquals("1.0.0", codegen.versionFromOptionOrSpec(
                "packageVersion", "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver));
    }

    @Test
    @DisplayName("an inline response summary reaches the operation decorator as a labelled line")
    @SuppressWarnings("unchecked")
    void responseSummaryReachesOperation(@TempDir final Path dir) throws IOException {
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.2.0
                                paths:
                                  /items:
                                    get:
                                      responses:
                                        '200':
                                          summary: Items listed
                                          description: OK
                                """);
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setInputSpec(spec.toString());
        codegen.processOpenAPI(new io.swagger.v3.oas.models.OpenAPI());
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        operation.setOperationId("listItems");
        operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses()
                .addApiResponse("200", new io.swagger.v3.oas.models.responses.ApiResponse().description("OK")));
        final Map<String, Object> decorator = Objects.requireNonNull((Map<String, Object>) codegen
                .fromOperation("/items", "get", operation, new ArrayList<>()).vendorExtensions.get("op"));
        assertEquals(List.of("Response 200: Items listed"), decorator.get("responseSummaries"));
    }

    @Test
    @DisplayName("an operation with no response summary carries no summary lines")
    void operationWithoutSummaryHasNoLines() {
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.processOpenAPI(new io.swagger.v3.oas.models.OpenAPI());
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        operation.setOperationId("listItems");
        operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
        final CodegenOperation op = codegen.fromOperation("/items", "get", operation, new ArrayList<>());
        assertFalse(op.vendorExtensions.containsKey("op")
                && ((Map<?, ?>) op.vendorExtensions.get("op")).containsKey("responseSummaries"));
    }

    @Test
    @DisplayName("a server name carried from a 3.2 document reaches the server configs, and a server without one has none")
    @SuppressWarnings("unchecked")
    void serverNameReachesTheServerConfigs() {
        final AbstractBetterCodegen codegen = codegen("java");
        final io.swagger.v3.oas.models.servers.Server named =
                new io.swagger.v3.oas.models.servers.Server().url("https://a.example.com");
        named.addExtension(io.github.mridang.codegen.OpenApi32ParserExtension.SERVER_NAME, "main");
        codegen.processOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
                .servers(List.of(named, new io.swagger.v3.oas.models.servers.Server().url("https://b.example.com"))));
        final List<Map<String, Object>> configs = Objects.requireNonNull(
                (List<Map<String, Object>>) codegen.additionalProperties().get("serverConfigs"));
        assertAll(
                () -> assertEquals("main", configs.get(0).get("serverName")),
                () -> assertNull(configs.get(1).get("serverName")));
    }

    @Test
    @DisplayName("a path item's summary and description reach an operation that has none, and an operation's own text wins")
    void pathItemTextReachesOperationsWithoutTheirOwn() {
        final AbstractBetterCodegen codegen = codegen("java");
        final io.swagger.v3.oas.models.Operation bare = new io.swagger.v3.oas.models.Operation();
        final io.swagger.v3.oas.models.Operation own = new io.swagger.v3.oas.models.Operation()
                .summary("Own summary").description("Own description");
        final io.swagger.v3.oas.models.OpenAPI openAPI = new io.swagger.v3.oas.models.OpenAPI()
                .path("/items", new io.swagger.v3.oas.models.PathItem()
                        .summary("Item summary").description("Item description").get(bare).post(own));
        codegen.preprocessOpenAPI(openAPI);
        assertAll(
                () -> assertEquals("Item summary", bare.getSummary()),
                () -> assertEquals("Item description", bare.getDescription()),
                () -> assertEquals("Own summary", own.getSummary()),
                () -> assertEquals("Own description", own.getDescription()));
    }

    @Test
    @DisplayName("an operation without an operationId gets its derived id, from its declared method, before the success union is named")
    void anUnnamedOperationIsNamedBeforeItsDecisions() {
        for (final String language : CODEGENS.keySet()) {
            final AbstractBetterCodegen codegen = codegen(language);
            final io.swagger.v3.oas.models.OpenAPI openAPI = parseYaml("""
                    openapi: 3.0.3
                    info: {title: t, version: '1'}
                    paths:
                      /items:
                        post:
                          responses:
                            '200':
                              description: ok
                              content: {application/json: {schema: {$ref: '#/components/schemas/Pet'}}}
                            '202':
                              description: later
                              content: {application/json: {schema: {$ref: '#/components/schemas/Job'}}}
                        get:
                          operationId: listItems
                          responses: {'204': {description: none}}
                      /items QUERY:
                        post:
                          x-oas32-method: QUERY
                          responses: {'204': {description: none}}
                    components:
                      schemas:
                        Pet: {type: object, properties: {name: {type: string}}}
                        Job: {type: object, properties: {id: {type: string}}}
                    """);
            codegen.processOpenAPI(openAPI);
            final io.swagger.v3.oas.models.PathItem items = Objects.requireNonNull(openAPI.getPaths().get("/items"));
            final Object union = items.getPost().getExtensions().get("x-success-union");
            final io.swagger.v3.oas.models.Operation query = Objects.requireNonNull(openAPI.getPaths().get("/items QUERY")).getPost();
            assertAll(language,
                    () -> assertEquals("itemspost",
                            items.getPost().getOperationId().replace("_", "").toLowerCase(Locale.ROOT)),
                    () -> assertEquals("itemsquery",
                            query.getOperationId().replace("_", "").toLowerCase(Locale.ROOT)),
                    () -> assertEquals("listItems", items.getGet().getOperationId()),
                    () -> assertEquals("ItemsPostResponse", codegen.toModelName(String.valueOf(union))));
        }
    }

    @Test
    @DisplayName("a method returns the type of the primary media type, whatever the order of the media types")
    void theReturnTypeFollowsThePrimaryMediaType() {
        for (final String language : CODEGENS.keySet()) {
            final AbstractBetterCodegen codegen = codegen(language);
            final io.swagger.v3.oas.models.OpenAPI openAPI = parseYaml("""
                    openapi: 3.0.3
                    info: {title: t, version: '1'}
                    paths:
                      /items:
                        get:
                          operationId: xmlThenJson
                          responses:
                            '200':
                              description: ok
                              content:
                                application/xml: {schema: {$ref: '#/components/schemas/Pet'}}
                                application/json: {schema: {$ref: '#/components/schemas/Job'}}
                        put:
                          operationId: jsonThenXml
                          responses:
                            '200':
                              description: ok
                              content:
                                application/json: {schema: {$ref: '#/components/schemas/Job'}}
                                application/xml: {schema: {$ref: '#/components/schemas/Pet'}}
                    components:
                      schemas:
                        Pet: {type: object, properties: {name: {type: string}}}
                        Job: {type: object, properties: {id: {type: string}}}
                    """);
            codegen.setOpenAPI(openAPI);
            final io.swagger.v3.oas.models.PathItem items = Objects.requireNonNull(openAPI.getPaths().get("/items"));
            final org.openapitools.codegen.CodegenOperation second =
                    codegen.fromOperation("/items", "get", items.getGet(), new ArrayList<>());
            final org.openapitools.codegen.CodegenOperation first =
                    codegen.fromOperation("/items", "put", items.getPut(), new ArrayList<>());
            assertAll(language,
                    () -> assertEquals("Job", second.returnBaseType),
                    () -> assertEquals(first.returnType, second.returnType),
                    () -> assertEquals(List.of("application/xml", "application/json"),
                            second.produces.stream().map(p -> p.get("mediaType")).collect(Collectors.toList())));
        }
    }

    /** Parses an inline YAML document with references resolved. */
    private static io.swagger.v3.oas.models.OpenAPI parseYaml(final String yaml) {
        final io.swagger.v3.parser.core.models.ParseOptions options =
                new io.swagger.v3.parser.core.models.ParseOptions();
        options.setResolve(true);
        return new io.swagger.parser.OpenAPIParser().readContents(yaml, null, options).getOpenAPI();
    }

    /** The form parameters of the request body of the only POST operation under /items. */
    private static Map<String, CodegenParameter> formParameters(final String content) {
        final io.swagger.v3.oas.models.OpenAPI api = parseYaml(String.join("\n",
                "openapi: 3.1.0",
                "info: {title: t, version: '1'}",
                "paths:",
                "  /items:",
                "    post:",
                "      operationId: send",
                "      requestBody:",
                "        content:",
                content,
                "      responses:",
                "        '204': {description: ok}"));
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setOpenAPI(api);
        final io.swagger.v3.oas.models.parameters.RequestBody body =
                Objects.requireNonNull(Objects.requireNonNull(api.getPaths().get("/items")).getPost()).getRequestBody();
        return codegen.fromRequestBodyToFormParameters(body, new java.util.HashSet<>()).stream()
                .collect(Collectors.toMap(p -> p.baseName, p -> p));
    }

    @Test
    @DisplayName("the style and explode of a form field's Encoding Object become its style (D165)")
    void formEncodingStyleAndExplodeBecomeTheFieldStyle() {
        final Map<String, CodegenParameter> params =
                formParameters(
                        """
                                  application/x-www-form-urlencoded:
                                    schema:
                                      type: object
                                      properties:
                                        piped: {type: array, items: {type: string}}
                                        joined: {type: array, items: {type: string}}
                                        deep: {type: object}
                                        plain: {type: array, items: {type: string}}
                                        reserved: {type: string}
                                    encoding:
                                      reserved: {allowReserved: true}
                                      piped: {style: pipeDelimited}
                                      joined: {explode: false}
                                      deep: {style: deepObject}\
                        """);
        final CodegenParameter piped = Objects.requireNonNull(params.get("piped"));
        final CodegenParameter joined = Objects.requireNonNull(params.get("joined"));
        assertAll(
                () -> assertEquals("pipeDelimited", piped.style),
                () -> assertFalse(piped.isExplode),
                () -> assertEquals(true, piped.vendorExtensions.get("formStyled")),
                () -> assertEquals("form", joined.style),
                () -> assertFalse(joined.isExplode),
                () -> assertNull(Objects.requireNonNull(params.get("deep")).vendorExtensions.get("formStyled")),
                () -> assertNull(Objects.requireNonNull(params.get("plain")).vendorExtensions.get("formStyled")),
                () -> assertNull(Objects.requireNonNull(params.get("reserved")).vendorExtensions.get("formStyled")),
                () -> assertEquals(true, Objects.requireNonNull(params.get("reserved")).vendorExtensions.get("allowReserved")));
    }

    @Test
    @DisplayName("a multipart part's Encoding Object gives its Content-Type and fixed part headers (D166)")
    @SuppressWarnings("unchecked")
    void multipartEncodingGivesThePartContentTypeAndHeaders() {
        final Map<String, CodegenParameter> params =
                formParameters(
                        """
                                  multipart/form-data:
                                    schema:
                                      type: object
                                      properties:
                                        note: {type: string}
                                        image: {type: string, format: binary}
                                        free: {type: string}
                                    encoding:
                                      note:
                                        contentType: text/markdown
                                        headers:
                                          X-Format: {schema: {type: string, default: commonmark}}
                                          X-Level: {schema: {type: integer, enum: [2]}}
                                          X-Open: {schema: {type: string}}
                                          Content-Type: {schema: {type: string, default: text/plain}}
                                      image: {contentType: 'image/png, image/jpeg'}
                                      free: {contentType: 'text/*'}\
                        """);
        final CodegenParameter note = Objects.requireNonNull(params.get("note"));
        final List<Map<String, Object>> headers =
                (List<Map<String, Object>>) note.vendorExtensions.get("partHeaders");
        assertAll(
                () -> assertEquals(true, note.vendorExtensions.get("partEncoded")),
                () -> assertEquals("text/markdown", note.vendorExtensions.get("partContentType")),
                () -> assertEquals(List.of(
                        Map.of("name", "X-Format", "value", "commonmark"),
                        Map.of("name", "X-Level", "value", "2")), headers),
                () -> assertEquals(List.of(Map.of("name", "X-Open")), note.vendorExtensions.get("partVariableHeaders")),
                () -> assertEquals(List.of("image/png", "image/jpeg"),
                        Objects.requireNonNull(params.get("image")).vendorExtensions.get("partChoices")),
                () -> assertNull(Objects.requireNonNull(params.get("image")).vendorExtensions.get("partContentType")),
                () -> assertEquals(List.of("text/*"),
                        Objects.requireNonNull(params.get("free")).vendorExtensions.get("partChoices")));
    }

    @Test
    @DisplayName("the headers of the success responses become typed response header rows (D168)")
    @SuppressWarnings("unchecked")
    void successResponseHeadersBecomeTypedRows() {
        final io.swagger.v3.oas.models.OpenAPI api =
                parseYaml(
                        """
                                                               openapi: 3.1.0
                                                               info: {title: t, version: '1'}
                                                               paths:
                                                                 /items:
                                                                   get:
                                                                     operationId: readItem
                                                                     responses:
                                                                       '200':
                                                                         description: ok
                                                                         headers:
                                                                           X-Count: {description: How many, schema: {type: integer, format: int32}}
                                                                           X-Tags: {schema: {type: array, items: {type: string}}}
                                                                           Content-Type: {schema: {type: string}}
                                                                       '201':
                                                                         description: made
                                                                         headers:
                                                                           x-count: {schema: {type: string}}
                                                                           X-Done: {schema: {type: boolean}}
                                                                           X-Until: {schema: {type: string, format: date-time}}
                                                                           X-Day: {schema: {type: string, format: date}}
                                                                       '404':
                                                                         description: missing
                                                                         headers:
                                                                           X-Error: {schema: {type: string}}\
                                                               """);
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.setOpenAPI(api);
        final io.swagger.v3.oas.models.Operation operation =
                Objects.requireNonNull(Objects.requireNonNull(api.getPaths().get("/items")).getGet());
        final org.openapitools.codegen.CodegenOperation op =
                codegen.fromOperation("/items", "get", operation, new ArrayList<>());
        codegen.populateOperationDecorators(op);
        final Map<String, Object> deco =
                Objects.requireNonNull((Map<String, Object>) op.vendorExtensions.get("op"));
        final List<io.github.mridang.codegen.generators.operation.DecidedResponseHeaders.Header> rows =
                io.github.mridang.codegen.generators.operation.DecidedResponseHeaders
                        .of(op, "ReadItem", codegen.responseHeaderDialect()).headers();
        assertAll(
                () -> assertEquals(true, deco.get("hasResponseHeaders")),
                () -> assertEquals("ReadItemResponseHeaders", deco.get("responseHeadersClassName")),
                () -> assertEquals(List.of("X-Count", "X-Tags", "X-Done", "X-Until", "X-Day"),
                        rows.stream().map(r -> r.wireName()).collect(Collectors.toList())),
                () -> assertEquals(List.of("integer", "string", "boolean", "date-time", "string"),
                        rows.stream().map(r -> r.kind()).collect(Collectors.toList())),
                () -> assertEquals("How many.", rows.get(0).description()),
                () -> assertTrue(rows.get(1).isArray()),
                () -> assertEquals("OffsetDateTime", rows.get(3).itemType()));
    }

    @Test
    @DisplayName("a request body that declares examples and no schema gives the operation no body parameter")
    void aRequestBodyWithoutASchemaGivesNoBodyParameter() {
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation()
                .operationId("readContent")
                .requestBody(new io.swagger.v3.oas.models.parameters.RequestBody().content(
                        new io.swagger.v3.oas.models.media.Content().addMediaType("application/json",
                                new io.swagger.v3.oas.models.media.MediaType().examples(Map.of(
                                        "file", new io.swagger.v3.oas.models.examples.Example())))))
                .responses(new io.swagger.v3.oas.models.responses.ApiResponses().addApiResponse("204",
                        new io.swagger.v3.oas.models.responses.ApiResponse().description("ok")));
        final AbstractBetterCodegen codegen = codegen("kotlin");
        codegen.setOpenAPI(new OpenAPI().paths(new io.swagger.v3.oas.models.Paths().addPathItem(
                "/content", new io.swagger.v3.oas.models.PathItem().get(operation))));
        assertNull(codegen.fromOperation("/content", "get", operation, new ArrayList<>()).bodyParam);
    }

    @Test
    @DisplayName("a security scheme named like one of the SDK's own authenticators gets a name of its own")
    void schemeAuthenticatorNamesNeverTakeABuiltInName() {
        assertAll(
                () -> assertEquals("ApiKeyScheme", CodeNames.schemeClassName("api_key", "")),
                () -> assertEquals("ApiKeyScheme", CodeNames.schemeClassName("apiKey", "")),
                () -> assertEquals("BasicScheme", CodeNames.schemeClassName("basic", "")),
                () -> assertEquals("BaseScheme", CodeNames.schemeClassName("base", "")),
                () -> assertEquals("Oauth2Scheme",
                        CodeNames.schemeClassName("oauth2", "ClientCredentials")),
                () -> assertEquals("Oauth2", CodeNames.schemeClassName("oauth2", "")),
                () -> assertEquals("ApiKeyHeader", CodeNames.schemeClassName("apiKeyHeader", "")),
                () -> assertEquals("PetstoreAuth",
                        CodeNames.schemeClassName("petstore_auth", "Implicit")));
    }

    @Test
    @DisplayName("an api_key scheme gets its own authenticator beside the SDK's ApiKeyAuthenticator")
    void anApiKeySchemeDoesNotRedefineTheBuiltInAuthenticator() {
        final AbstractBetterCodegen codegen = codegen("java");
        final SchemeAuthSpec spec = Objects.requireNonNull(codegen.buildSchemeAuthSpec("api_key",
                new io.swagger.v3.oas.models.security.SecurityScheme()
                        .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
                        .in(io.swagger.v3.oas.models.security.SecurityScheme.In.HEADER)
                        .name("X-Key")));
        assertAll(
                () -> assertEquals("ApiKeyScheme", spec.schemeClass()),
                () -> assertEquals("ApiKeyAuthenticator", spec.baseClass()),
                () -> assertEquals("X-Key", spec.keyParamName()));
    }

    @Test
    @DisplayName("examples of a parameter, the request body, the responses and their headers, and the listed extensions reach the operation (D169, D170)")
    @SuppressWarnings("unchecked")
    void examplesAndListedExtensionsReachTheOperation() {
        final io.swagger.v3.oas.models.OpenAPI api =
                parseYaml(
                        """
                                                               openapi: 3.1.0
                                                               info: {title: t, version: '1'}
                                                               paths:
                                                                 /items/{id}:
                                                                   put:
                                                                     operationId: putItem
                                                                     x-audience: internal
                                                                     x-other: hidden
                                                                     parameters:
                                                                       - {name: id, in: path, required: true, example: i1, schema: {type: string}}
                                                                     requestBody:
                                                                       content:
                                                                         application/json:
                                                                           schema: {type: object}
                                                                           examples:
                                                                             small: {summary: A small one, value: {a: 1}}
                                                                             stored: {summary: Kept elsewhere, externalValue: 'https://example.com/i.json'}
                                                                     responses:
                                                                       '200':
                                                                         description: ok
                                                                         headers:
                                                                           X-Count: {description: How many, example: 3, schema: {type: integer}}
                                                                         content:
                                                                           text/plain:
                                                                             schema: {type: string}
                                                                             example: done\
                                                               """);
        final AbstractBetterCodegen codegen = codegen("java");
        codegen.additionalProperties().put("exposedExtensions", "x-audience, x-missing");
        codegen.setOpenAPI(api);
        final io.swagger.v3.oas.models.Operation operation =
                Objects.requireNonNull(Objects.requireNonNull(api.getPaths().get("/items/{id}")).getPut());
        final org.openapitools.codegen.CodegenOperation op =
                codegen.fromOperation("/items/{id}", "put", operation, new ArrayList<>());
        codegen.populateOperationDecorators(op);
        final Map<String, Object> deco =
                Objects.requireNonNull((Map<String, Object>) op.vendorExtensions.get("op"));
        final List<Map<String, Object>> examples =
                Objects.requireNonNull((List<Map<String, Object>>) deco.get("operationExamples"));
        final List<io.github.mridang.codegen.generators.operation.DecidedResponseHeaders.Header> headers =
                io.github.mridang.codegen.generators.operation.DecidedResponseHeaders
                        .of(op, "PutItem", codegen.responseHeaderDialect()).headers();
        final List<Map<String, Object>> param = Objects.requireNonNull(
                (List<Map<String, Object>>) op.pathParams.get(0).vendorExtensions.get("pluralExamples"));
        assertAll(
                () -> assertEquals(List.of("Request body", "Request body", "Response 200"),
                        examples.stream().map(r -> r.get("heading")).collect(Collectors.toList())),
                () -> assertEquals("{\"a\":1}", examples.get(0).get("value")),
                () -> assertEquals("https://example.com/i.json", examples.get(1).get("value")),
                () -> assertEquals("done", examples.get(2).get("value")),
                () -> assertEquals("3", headers.get(0).example()),
                () -> assertEquals("i1", param.get(0).get("value")),
                () -> assertEquals(List.of("x-audience=internal"),
                        Objects.requireNonNull((List<Map<String, Object>>) deco.get("exposedExtensions")).stream()
                                .map(row -> row.get("name") + "=" + row.get("value"))
                                .collect(Collectors.toList())));
    }

    @Test
    @DisplayName("a security scheme that references another becomes a copy of it, keeping its own description")
    void aSecuritySchemeReferenceBecomesACopyOfItsTarget() {
        final io.swagger.v3.oas.models.OpenAPI api =
                parseYaml(
                        """
                                                               openapi: 3.1.0
                                                               info: {title: t, version: '1'}
                                                               paths: {}
                                                               components:
                                                                 securitySchemes:
                                                                   Key: {type: apiKey, in: header, name: X-Key, description: The key}
                                                                   Alias: {$ref: '#/components/securitySchemes/Key', description: Same key}
                                                                   Chain: {$ref: '#/components/securitySchemes/Alias'}
                                                                   Loop: {$ref: '#/components/securitySchemes/Loop'}\
                                                               """);
        AbstractBetterCodegen.inlineSecuritySchemeReferences(api);
        final Map<String, io.swagger.v3.oas.models.security.SecurityScheme> schemes =
                Objects.requireNonNull(api.getComponents().getSecuritySchemes());
        final io.swagger.v3.oas.models.security.SecurityScheme alias = Objects.requireNonNull(schemes.get("Alias"));
        final io.swagger.v3.oas.models.security.SecurityScheme chain = Objects.requireNonNull(schemes.get("Chain"));
        assertAll(
                () -> assertEquals(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY, alias.getType()),
                () -> assertEquals("X-Key", alias.getName()),
                () -> assertEquals("Same key", alias.getDescription()),
                () -> assertNull(alias.get$ref()),
                () -> assertEquals("X-Key", chain.getName()),
                () -> assertEquals("#/components/securitySchemes/Loop",
                        Objects.requireNonNull(schemes.get("Loop")).get$ref()));
    }

    @Test
    @DisplayName("typeMappings and importMappings set by the caller are named for the D221 warning")
    void callerMappingsAreNamedForTheWarning() {
        final List<Executable> checks = new ArrayList<>();
        for (final String language : CODEGENS.keySet()) {
            final AbstractBetterCodegen untouched = codegen(language);
            final AbstractBetterCodegen mapped = codegen(language);
            mapped.typeMapping().put("DateTime", "MyInstant");
            mapped.importMapping().put("MyInstant", "com.example.MyInstant");
            checks.add(() -> assertEquals(List.of(), untouched.unsupportedMappings(), language));
            checks.add(() -> assertEquals(
                    List.of("typeMappings DateTime=MyInstant", "importMappings MyInstant=com.example.MyInstant"),
                    mapped.unsupportedMappings(),
                    language));
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("a nullable property writes its null when it is required or has a default (D222)")
    void aNullablePropertyWritesNullWhenRequiredOrDefaulted() {
        final CodegenProperty defaulted = new CodegenProperty();
        defaulted.isNullable = true;
        defaulted.defaultValue = "\"untitled\"";
        final CodegenProperty required = new CodegenProperty();
        required.isNullable = true;
        required.required = true;
        final CodegenProperty plain = new CodegenProperty();
        plain.isNullable = true;
        final CodegenProperty noneDefault = new CodegenProperty();
        noneDefault.isNullable = true;
        noneDefault.defaultValue = "None";
        final CodegenProperty notNullable = new CodegenProperty();
        notNullable.defaultValue = "3";
        assertAll(
                () -> assertTrue(AbstractBetterCodegen.writesNull(defaulted)),
                () -> assertTrue(AbstractBetterCodegen.writesNull(required)),
                () -> assertFalse(AbstractBetterCodegen.writesNull(plain)),
                () -> assertFalse(AbstractBetterCodegen.writesNull(noneDefault)),
                () -> assertFalse(AbstractBetterCodegen.writesNull(notNullable)));
    }

  @Test
  @DisplayName("an array of an inline enum takes a default that names each member (D225)")
  void anInlineEnumArrayDefaultNamesEachMember() {
    final StringSchema mode = new StringSchema();
    mode.setEnum(List.of("low", "high"));
    final ArraySchema modes = new ArraySchema();
    modes.setItems(mode);
    modes.setDefault(List.of("low", "high"));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI());

    final CodegenProperty property = codegen.fromProperty("modes", modes, false, false);

    assertEquals(
        "new java.util.ArrayList<>(java.util.List.of(ModesEnum.LOW, ModesEnum.HIGH))",
        property.defaultValue);
    assertEquals(true, property.vendorExtensions.get("containerDefault"));
  }

  @Test
  @DisplayName("an array of decimals keeps the exact digits of each default element (D225)")
  void aDecimalArrayDefaultKeepsItsDigits() {
    final NumberSchema amount = new NumberSchema();
    amount.setFormat("decimal");
    final ArraySchema amounts = new ArraySchema();
    amounts.setItems(amount);
    amounts.setDefault(List.of(new java.math.BigDecimal("1.10")));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI());

    final CodegenProperty property = codegen.fromProperty("amounts", amounts, false, false);

    assertEquals(
        "new java.util.ArrayList<>(java.util.List.of(new java.math.BigDecimal(\"1.10\")))",
        property.defaultValue);
  }

  @Test
  @DisplayName("an array of a referenced union takes the default of the one branch each element matches (D235)")
  void aUnionArrayDefaultWrapsTheMatchedBranch() {
    final OpenAPI api = specWith(Map.of("Level", anyOfSchema(typed("string"), typed("integer"))));
    final ArraySchema levels = new ArraySchema();
    levels.setItems(refTo("Level"));
    levels.setDefault(List.of("high"));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(api);

    final CodegenProperty property = codegen.fromProperty("levels", levels, false, false);

    assertEquals(
        "new java.util.ArrayList<>(java.util.List.of(Level.ofString(\"high\")))",
        property.defaultValue);
  }

  @Test
  @DisplayName("a scalar union default is wrapped as the one branch its value matches (D235)")
  void aScalarUnionDefaultWrapsTheMatchedBranch() {
    final Schema<Object> integer = typed("integer");
    integer.setFormat("int64");
    final Schema<Object> measure = anyOfSchema(typed("string"), integer);
    measure.setDefault(7);
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI());

    final CodegenProperty property = codegen.fromProperty("measure", measure, false, false);

    assertTrue(property.defaultValue.endsWith(".ofLong(7L)"), property.defaultValue);
  }

  @Test
  @DisplayName("a union default that matches two branches is dropped (D235)")
  void aUnionDefaultMatchingTwoBranchesIsDropped() {
    final OpenAPI api = specWith(Map.of("Level", anyOfSchema(typed("string"), typed("string"))));
    final ArraySchema levels = new ArraySchema();
    levels.setItems(refTo("Level"));
    levels.setDefault(List.of("high"));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(api);

    final CodegenProperty property = codegen.fromProperty("levels", levels, false, false);

    assertNull(property.vendorExtensions.get("containerDefault"));
  }

  @Test
  @DisplayName("a union default that matches no branch is dropped (D235)")
  void aUnionDefaultMatchingNoBranchIsDropped() {
    final Schema<Object> measure = anyOfSchema(typed("string"), typed("integer"));
    measure.setDefault(true);
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI());

    final CodegenProperty property = codegen.fromProperty("measure", measure, false, false);

    assertNull(property.defaultValue);
  }

  @Test
  @DisplayName("a referenced union whose scalar default matches two branches leaves the property with no default (D235)")
  void aReferencedUnionDefaultMatchingTwoBranchesLeavesNoDefault() {
    final Schema<Object> ttl = anyOfSchema(typed("number"), typed("number"));
    ttl.setDefault(1);
    final OpenAPI api = specWith(Map.of("Ttl", ttl));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(api);

    final CodegenProperty property = codegen.fromProperty("ttl", refTo("Ttl"), false, false);

    assertNull(property.defaultValue);
    assertNull(property.vendorExtensions.get("unionDefault"));
  }

  @Test
  @DisplayName("a discriminated union default takes the branch its tag names (D235)")
  void aDiscriminatedUnionDefaultTakesTheTaggedBranch() {
    final Schema<Object> dry = objectSchema();
    dry.setProperties(Map.of("kind", typed("string")));
    final Schema<Object> wet = objectSchema();
    wet.setProperties(Map.of("kind", typed("string")));
    final Schema<Object> pet = oneOfSchema(refTo("Dry"), refTo("Wet"));
    pet.setDiscriminator(new Discriminator().propertyName("kind"));
    final OpenAPI api = specWith(Map.of("Pet", pet, "Dry", dry, "Wet", wet));
    final ArraySchema pets = new ArraySchema();
    pets.setItems(refTo("Pet"));
    pets.setDefault(List.of(Map.of("kind", "Dry")));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(api);

    final CodegenProperty property = codegen.fromProperty("pets", pets, false, false);

    assertEquals(
        "new java.util.ArrayList<>(java.util.List.of(Pet.ofDry(Dry.builder().kind(\"Dry\").build())))",
        property.defaultValue);
  }

  @Test
  @DisplayName("a language that writes no union wrapper drops the union default (D235)")
  void aUnionDefaultIsDroppedWhereTheLanguageWritesNoWrapper() {
    final ArraySchema words = new ArraySchema();
    words.setItems(typed("string"));
    final OpenAPI api = specWith(Map.of("Level", anyOfSchema(words, typed("integer"))));
    final ArraySchema levels = new ArraySchema();
    levels.setItems(refTo("Level"));
    levels.setDefault(List.of(List.of("high")));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(api);

    final CodegenProperty property = codegen.fromProperty("levels", levels, false, false);

    assertNull(property.vendorExtensions.get("containerDefault"));
  }

  @Test
  @DisplayName("a property that references a union component takes the component's default (D235)")
  void aReferencedUnionComponentDefaultIsWrappedByTheProperty() {
    final Schema<Object> measure = anyOfSchema(typed("string"), typed("integer"));
    measure.setDefault("high");
    final OpenAPI api = specWith(Map.of("Measure", measure));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(api);

    final CodegenProperty property = codegen.fromProperty("measure", refTo("Measure"), false, false);

    assertEquals("Measure.ofString(\"high\")", property.defaultValue);
  }

  @Test
  @DisplayName("an array of a referenced union is flagged so no validator expects its elements to be models (D235)")
  void anArrayOfAUnionIsFlaggedAsUnionItems() {
    final OpenAPI api = specWith(Map.of("Level", anyOfSchema(typed("string"), typed("integer"))));
    final ArraySchema levels = new ArraySchema();
    levels.setItems(refTo("Level"));
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(api);

    final CodegenProperty property = codegen.fromProperty("levels", levels, false, false);

    assertEquals(true, property.vendorExtensions.get("unionItems"));
    assertNull(property.vendorExtensions.get("unionDefault"));
  }

  @Test
  @DisplayName("a scalar union default is flagged so a language can build it lazily (D235)")
  void aScalarUnionDefaultIsFlaggedAsUnionDefault() {
    final Schema<Object> integer = typed("integer");
    integer.setFormat("int64");
    final Schema<Object> measure = anyOfSchema(typed("string"), integer);
    measure.setDefault(7);
    final AbstractBetterCodegen codegen = codegen("java");
    codegen.setOpenAPI(new OpenAPI());

    final CodegenProperty property = codegen.fromProperty("measure", measure, false, false);

    assertEquals(true, property.vendorExtensions.get("unionDefault"));
  }

  /**
   * A wire name is a property's or a parameter's baseName, and its text comes from the spec. A
   * template prints it only as {@code vendorExtensions.wireLiteral} (or its double- and
   * single-quote variants), so the raw baseName never reaches a string literal. A raw tag on a line
   * that is not a comment is inside a literal when an odd number of double quotes or single quotes
   * precede it on that line.
   */
  @Test
  @DisplayName("no template prints a raw text of the specification inside a string literal")
  void noRawWireNameInsideAStringLiteral() throws IOException {
    final Pattern rawTag = Pattern.compile("\\{\\{\\{?(?:baseName|(?:[\\w.]+\\.)?(?:wireName|varName|varDefault|serverUrl|basePath"
        + "|discriminator|discriminatorName|discriminatorProperty|discriminatorValue|typeProperty|tagKey|nameLower|lowerName))\\}?\\}\\}|<%baseName%>");
    /* A url or a path is specification text in the api files; elsewhere the names are links and imports. */
    final Pattern rawApiTag = Pattern.compile("\\{\\{\\{?(?:path|url)\\}?\\}\\}");
    final Pattern mustacheTag = Pattern.compile("\\{\\{[^{}]*\\}\\}|<%[^%]*%>");
    final List<String> raw = new ArrayList<>();
    try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
      for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")).sorted().collect(Collectors.toList())) {
        final List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
          final String stripped = lines.get(i).strip();
          if (isCommentLine(stripped)) {
            continue;
          }
          final boolean api = file.getName(file.getNameCount() - 2).endsWith("api") && !stripped.startsWith("///");
          final Matcher m = (api ? Pattern.compile(rawTag + "|" + rawApiTag) : rawTag).matcher(lines.get(i));
          while (m.find()) {
            final String before = mustacheTag.matcher(lines.get(i).substring(0, m.start())).replaceAll("");
            final long doubles = before.chars().filter(c -> c == '"').count();
            final long singles = before.chars().filter(c -> c == '\'').count();
            if (doubles % 2 == 1 || singles % 2 == 1) {
              raw.add(file + ":" + (i + 1) + " " + stripped);
            }
          }
        }
      }
    }
    assertTrue(raw.isEmpty(), "raw text inside a string literal, print the literal beside it (wireLiteral, opUrlTemplate, urlLiteral): " + raw);
  }

  @Test
  @DisplayName("no runtime template types the sensitive header words or the secret placeholder by hand")
  void theSensitiveWordsAndThePlaceholderAreTheDecidedOnes() throws IOException {
    final Pattern words = Pattern.compile("contains\\w*\\??\\([^)]*[\"'](?:key|token|secret)[\"']|[\"'](?:key|token|secret)[\"'] in |key\\|token\\|secret");
    final Pattern placeholder = Pattern.compile("[\"'`].*(?<!\\*)\\*{3}(?!\\*).*[\"'`]");
    final Pattern testPath = Pattern.compile("[/\\\\]tests?[/\\\\]");
    final List<String> typed = new ArrayList<>();
    try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
      for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")
          && !testPath.matcher(f.toString()).find()
          && !f.endsWith("readme.mustache") && !f.endsWith("skills.mustache")).sorted().collect(Collectors.toList())) {
        for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
          final String code = line.strip();
          if (!isCommentLine(code) && !code.startsWith("assert!") && (words.matcher(code).find() || placeholder.matcher(code).find())) {
            typed.add(file + " " + code);
          }
        }
      }
    }
    assertEquals(List.of(), typed, "print sensitiveHeaderWords and secretPlaceholder");
  }

  @Test
  @DisplayName("no template words the documentation of an undescribed model or enum member")
  void theFallbackSentencesAreDecidedInJava() throws IOException {
    final Pattern sentence = Pattern.compile("is an enumeration of|is a model class generated|(?:is a |^\\W*U)union type |Union type for "
        + "|Model for \\{|Model class for \\{|(?i)represents the value|Enum value `|The \\{@code \\{\\{\\{literal");
    final List<String> worded = new ArrayList<>();
    try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
      for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")
          && !f.toString().matches(".*[/\\\\]tests?[/\\\\].*")).sorted().collect(Collectors.toList())) {
        for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
          if (sentence.matcher(line).find()) {
            worded.add(file + " " + line.strip());
          }
        }
      }
    }
    assertEquals(List.of(), worded, "print the sentence of ModelSentence");
  }

  @Test
  @DisplayName("no template names the missing parameter of a call by itself")
  void theMissingParameterMessageIsDecidedInJava() throws IOException {
    final Pattern worded = Pattern.compile("Missing the required parameter '\\{\\{|Missing the required parameter '\\{}'[^\"]*\", \"(?!\\{\\{\\{vendorExtensions\\.(?:missingName|op\\.firstRequiredFormParamLiteral)}}})");
    final List<String> found = new ArrayList<>();
    try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
      for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")).sorted().collect(Collectors.toList())) {
        for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
          if (worded.matcher(line).find()) {
            found.add(file + " " + line.strip());
          }
        }
      }
    }
    assertEquals(List.of(), found, "print missingMessage or missingName");
  }

  @Test
  @DisplayName("a declared media type is escaped for the string literal of every language")
  void aMediaTypeIsEscapedForTheLiteralItIsPrintedIn() {
    final Set<String> interpolating = Set.of("kotlin", "dart");
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      final char quote = codegen.getQuoteChar();
      assertEquals("application/json", codegen.escapeQuotationMark("application/json"), language);
      assertEquals("a/b; c=\\" + quote + "d\\\\e\\" + quote,
          codegen.escapeQuotationMark("a/b; c=" + quote + "d\\e" + quote), language);
      assertEquals(interpolating.contains(language) ? "a/b.\\$ref" : "a/b.$ref",
          codegen.escapeQuotationMark("a/b.$ref"), language);
    }
  }

  @Test
  @DisplayName("the default User-Agent has one shape in every language")
  void theDefaultUserAgentNamesThePackageTheVersionAndTheLanguage() {
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.putUserAgentDefault("ledger", "1.2.3");
      assertEquals("ledger/1.2.3 (" + language + ")", codegen.additionalProperties().get("userAgentDefault"));
    }
  }

  @Test
  @DisplayName("a manifest value is escaped as a JSON string, whatever the language")
  void jsonEscapingKeepsAManifestValueValid() {
    assertEquals("a\\\"b\\\\c\\nd", AbstractBetterCodegen.jsonStringBody("a\"b\\c\nd"));
    assertEquals("\\u0001", AbstractBetterCodegen.jsonStringBody("\u0001"));
    assertEquals("\"a\\tb\"", AbstractBetterCodegen.toDoubleQuotedLiteral("a\tb"));
  }

  /**
   * The rule for the inside of a string literal is the descriptor's ({@code ModelDescriptor.stringBody}), so
   * no language package may escape a backslash itself: a copy of the rule drifts from the other literals of
   * the same SDK (#594).
   */
  @Test
  @DisplayName("no language package escapes a string literal beside the descriptor")
  void noEscapeRuleBesideTheDescriptor() throws IOException {
    final Pattern copy = Pattern.compile("(?:replace\\(\"\\\\\\\\\",\\s*|append\\()\"\\\\{4}\"\\)");
    final List<String> copies = new ArrayList<>();
    for (final String language : CODEGENS.keySet()) {
      final Path sources = Path.of("src/main/java/io/github/mridang/codegen/generators").resolve(language);
      assertTrue(Files.isDirectory(sources), sources.toString());
      try (Stream<Path> files = Files.walk(sources)) {
        for (final Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().collect(Collectors.toList())) {
          final Matcher m = copy.matcher(Files.readString(file, StandardCharsets.UTF_8));
          while (m.find()) {
            copies.add(file + ": " + m.group());
          }
        }
      }
    }
    assertTrue(copies.isEmpty(), "use ModelDescriptor.stringBody or stringLiteral instead: " + copies);
  }

  /**
   * HTML escaping is the rule of no place an SDK prints: a literal takes the descriptor's rule, documentation the
   * doc text and a manifest the escaper of its format (D41, #596).
   */
  @Test
  @DisplayName("no generator class escapes a text as HTML")
  void noGeneratorClassEscapesHtml() throws IOException {
    final List<String> uses = new ArrayList<>();
    try (Stream<Path> files = Files.walk(Path.of("src/main/java/io/github/mridang/codegen/generators"))) {
      for (final Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().collect(Collectors.toList())) {
        if (Files.readString(file, StandardCharsets.UTF_8).contains("Escapers")) {
          uses.add(file.toString());
        }
      }
    }
    assertTrue(uses.isEmpty(), "use the literal, doc or manifest spelling instead of Escapers.HTML: " + uses);
  }

  /**
   * The value serializer is told what a value is by {@code DecidedParameter.schemaTag}, one vocabulary for all
   * twelve languages. A printed type as a string argument would make the runtime compare spellings again (#587);
   * the only literal that names a type is the one Ruby decodes a union body as.
   */
  @Test
  @DisplayName("no api template passes a printed type to the runtime as text")
  void noPrintedTypeIsAStringArgument() throws IOException {
    final Pattern quoted = Pattern.compile("([\"'])\\{\\{\\{?dataType\\}?\\}\\}\\1");
    final List<String> typed = new ArrayList<>();
    try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
      for (final Path file : files.filter(f -> f.getName(f.getNameCount() - 2).endsWith("api")).sorted().collect(Collectors.toList())) {
        for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
          if (quoted.matcher(line).find() && !line.contains("encode_oneof_body")) {
            typed.add(file + ": " + line.strip());
          }
        }
      }
    }
    assertTrue(typed.isEmpty(), "print vendorExtensions.decided.schemaTag instead of the type: " + typed);
  }

  /** Whether a template line is a comment or a docstring, where a raw wire name is prose. */
  private static boolean isCommentLine(String stripped) {
    return stripped.startsWith("*") || stripped.startsWith("/*") || stripped.startsWith("//")
            || stripped.startsWith("#") || stripped.startsWith("{{!") || stripped.startsWith("\"\"\"")
            || stripped.startsWith("r\"\"\"") || stripped.startsWith("<!--") || stripped.startsWith("--")
            || stripped.startsWith("%");
  }

  /**
   * Scans every template for a description that a comment would split. A
   * description on a line that starts with a comment marker must sit inside a
   * lambda that keeps every line of the prose inside the comment or folds it
   * onto one line; a description on any other line must sit inside some lambda,
   * because a bare render is not escaped for its position.
   */
  @Test
  @DisplayName("every description in a template is rendered through a lambda")
  void everyDescriptionIsRenderedThroughALambda() throws IOException {
    /* Lambdas that keep a multi-line description inside a comment or a literal. */
    final Set<String> safe =
            Set.of(
                    "docComment", "singleLine", "pyDocstring", "doubleQuotedBody", "rubyQuoted",
                    "quotedLiteral", "dartDocLines", "goLineComment",
                    "goBlockComment", "escapeXml", "elixirComment", "javadocDescription",
                    "kdoc", "kotlinString", "kotlinDollar", "kotlinChunked",
                    "javaString", "stringLiteral", "tsString", "dartString", "rustString",
                    "swiftString", "phpSingleQuoted", "elixirString", "goStringLiteral",
                    "blockComment", "docCommentLine", "docCommentInner");
    final java.util.regex.Pattern tag = java.util.regex.Pattern.compile("\\{\\{\\{?([#^/!]?)([^{}]*)\\}?\\}\\}");
    final java.util.regex.Pattern description = java.util.regex.Pattern.compile("\\w*[dD]escription");
    final java.util.regex.Pattern commentLine = java.util.regex.Pattern.compile("\\s*(\\*|/\\/|#|/\\*\\*).*");
    final List<String> bare = new ArrayList<>();
    final Set<String> topLevelLambdas = Set.of("goStringLiteral", "goLineComment", "goBlockComment");
    try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
      for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")).sorted().collect(Collectors.toList())) {
        final List<String> open = new ArrayList<>();
        final String text = Files.readString(file);
        final java.util.regex.Matcher m = tag.matcher(text);
        while (m.find()) {
          final String kind = m.group(1);
          final String name = m.group(2).trim();
          if (kind.equals("/")) {
            if (!open.isEmpty()) {
              open.remove(open.size() - 1);
            }
          } else if (kind.equals("#") || kind.equals("^")) {
            open.add(name);
          } else if (kind.isEmpty()
                  && (description.matcher(name).matches()
                          || (name.equals(".") && description.matcher(nearestSection(open, topLevelLambdas)).matches()))) {
            final int lineStart = text.lastIndexOf('\n', m.start()) + 1;
            final int lineEnd = text.indexOf('\n', m.start());
            final String line = text.substring(lineStart, lineEnd < 0 ? text.length() : lineEnd);
            final boolean inComment = commentLine.matcher(line).matches();
            final boolean inSafe = open.stream().map(AbstractBetterCodegenTest::bareName).anyMatch(safe::contains);
            final boolean inAny = !open.isEmpty() && open.stream().anyMatch(n -> !n.equals(name));
            if (inComment ? !inSafe : !inAny) {
              bare.add(file + " " + name + " " + line.strip());
            }
          }
        }
      }
    }
    assertEquals(List.of(), bare, "a description rendered outside a lambda");
  }

  /**
   * The name of the innermost section that is not a lambda, so a bare {@code {{.}}}
   * under a lambda reads as the prose of the section around it.
   */
  private static String bareName(String section) {
    return section.startsWith("lambda.") ? section.substring("lambda.".length()) : section;
  }

  private static String nearestSection(List<String> open, Set<String> topLevelLambdas) {
    for (int i = open.size() - 1; i >= 0; i--) {
      final String name = open.get(i);
      if (!name.startsWith("lambda.") && !topLevelLambdas.contains(name)) {
        return name;
      }
    }
    return "";
  }

    @Test
    @DisplayName("a require path shared by two groups is listed once")
    void aRequirePathIsListedOnceWhenAnOperationIsInTwoGroups() {
        final List<String> reqPaths = new ArrayList<>();

        AbstractBetterCodegen.addRequirePath(reqPaths, "petstore/client/api/options/create_options");
        AbstractBetterCodegen.addRequirePath(reqPaths, "petstore/client/api/options/create_options");
        AbstractBetterCodegen.addRequirePath(reqPaths, null);

        assertEquals(List.of("petstore/client/api/options/create_options"), reqPaths);
    }

    @Test
    @DisplayName("the fake of a named group is the operations map of that group")
    void theNamedGroupOperationsAreThePutUnderTheKey() {
        final Map<String, Object> pet = Map.of("classname", "PetApi");
        final Map<String, Object> store = Map.of("classname", "StoreApi");
        final HashMap<String, Object> objs = new HashMap<>();
        objs.put("apiInfo", Map.of("apis", List.of(Map.of("operations", store), Map.of("operations", pet))));

        AbstractBetterCodegen.putGroupOperations(objs, "PetApi", "petGroup");

        assertEquals(pet, objs.get("petGroup"));
    }

    @Test
    @DisplayName("no group is put when the spec has no group of that name")
    void noGroupIsPutWhenTheSpecHasNoGroupOfThatName() {
        final HashMap<String, Object> objs = new HashMap<>();
        objs.put("apiInfo", Map.of("apis", List.of(Map.of("operations", Map.of("classname", "StoreApi")))));

        AbstractBetterCodegen.putGroupOperations(objs, "PetApi", "petGroup");

        assertFalse(objs.containsKey("petGroup"));
    }

    /* A required blank check is emitted for the string type only: a uri is a string schema that Java maps to java.net.URI. */
    @Test
    void stringTypedMarksOnlyTheLanguageStringType() {
        final BetterJavaCodegen codegen = new BetterJavaCodegen();
        final CodegenParameter text = new CodegenParameter();
        text.isString = true;
        text.dataType = "String";
        final CodegenParameter uri = new CodegenParameter();
        uri.isString = true;
        uri.dataType = "URI";
        codegen.populateParameterDecorators(text);
        codegen.populateParameterDecorators(uri);
        assertTrue(((DecidedParameter) Objects.requireNonNull(text.vendorExtensions.get("decided"))).stringTyped());
        assertFalse(((DecidedParameter) Objects.requireNonNull(uri.vendorExtensions.get("decided"))).stringTyped());
    }

    @Test
    void stampsWhetherTheOptionsArgumentMayBeNullOnEachOptionsParameter() {
        final CodegenParameter query = new CodegenParameter();
        query.vendorExtensions.put("param", new HashMap<String, Object>());
        final CodegenParameter form = new CodegenParameter();
        form.vendorExtensions.put("param", new HashMap<String, Object>());
        final CodegenOperation required = new CodegenOperation();
        required.queryParams = new ArrayList<>(List.of(query));
        required.formParams = new ArrayList<>(List.of(form));
        required.vendorExtensions.put("op", new HashMap<>(Map.of("optionsParamRequired", true)));

        AbstractBetterCodegen.stampOptionsNullable(required);
        assertAll(
                () -> assertEquals(false, paramDecorator(query).get("optionsNullable")),
                () -> assertEquals(false, paramDecorator(form).get("optionsNullable")));

        required.vendorExtensions.put("op", new HashMap<>(Map.of("optionsParamRequired", false)));
        AbstractBetterCodegen.stampOptionsNullable(required);
        assertEquals(true, paramDecorator(query).get("optionsNullable"));
    }

    /*
     * A form loop reads the operation's Options nullability from its own parameter
     * (vendorExtensions.param.optionsNullable), not from vendorExtensions.op: a lookup made inside
     * the loop can resolve in the parameter's scope and render the nullable branch for a
     * non-nullable Options (Swift: "initializer for conditional binding must have Optional type").
     */
    @Test
    void everyFormBodyLoopReadsTheOptionsNullabilityOfItsOwnParameter() throws IOException {
        final Pattern formLoop = Pattern.compile("\\{\\{#formParams}}(.*?)\\{\\{/formParams}}", Pattern.DOTALL);
        final List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")).collect(Collectors.toList())) {
                final Matcher m = formLoop.matcher(Files.readString(file));
                while (m.find()) {
                    if (m.group(1).contains("vendorExtensions.op.")) {
                        offenders.add(file.toString());
                    }
                }
            }
        }
        assertEquals(List.of(), offenders);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> paramDecorator(CodegenParameter param) {
        return Objects.requireNonNull((Map<String, Object>) param.vendorExtensions.get("param"));
    }

    /** A codegen that marks long lines through the default placement, with PHP-like directives. */
    private static AbstractBetterCodegen directivesCodegen() {
        return new BetterJavaCodegen() {
            @Override
            @Nullable
            protected LineLengthDirectives lineLengthDirectives(String relativePath) {
                return new LineLengthDirectives(
                        "/*", "*/", "ignore-next", "off", "on", java.util.regex.Pattern.compile("<<<'(\\w+)'$"));
            }
        };
    }

    @Test
    void aLongCodeLineGetsTheIgnoreCommentAboveItAtItsIndent() {
        List<String> lines = List.of("class A {", "    $x = 1;", "}");

        assertEquals(
                List.of("class A {", "    /* ignore-next */", "    $x = 1;", "}"),
                directivesCodegen().markLongLine("A.php", lines, 1));
    }

    @Test
    void aLanguageWithoutDirectivesLeavesEveryFileAlone() {
        assertEquals(null, new BetterJavaCodegen().markLongLine("A.java", List.of("x"), 0));
    }

    /* An option accessor named like a member of the root object type gets a Value suffix. */
    @Test
    void anAccessorNamedLikeARootObjectMemberGetsAValueSuffix() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();

        assertEquals("toStringValue", codegen.accessorName("toString"));
        assertEquals("ids", codegen.accessorName("ids"));
    }

    /** A Kotlin codegen with a limit of {@code limit} that marks a long line with a comment above it. */
    private static AbstractBetterCodegen markingCodegen(int limit, Path outputDir) {
        AbstractBetterCodegen codegen =
                new BetterKotlinCodegen() {
                    @Override
                    protected int maxLineLength() {
                        return limit;
                    }

                    @Override
                    @Nullable
                    protected List<String> markLongLine(
                            String relativePath, List<String> lines, int index) {
                        if (!relativePath.endsWith(".kt")) {
                            return null;
                        }
                        final List<String> marked = new ArrayList<>(lines);
                        marked.add(index, "// MARK");
                        return marked;
                    }
                };
        codegen.setOutputDir(outputDir.toString());
        return codegen;
    }

    @Test
    void theLineGuardMarksEachLongLineOfAClaimedFileAndNoOtherLine(@TempDir Path dir)
            throws IOException {
        Files.writeString(dir.resolve("Api.kt"), "short\nlong line here\nshort\nlong again\n");
        Files.writeString(dir.resolve("README.md"), "long line here\n");

        markingCodegen(5, dir).enforceMaxLineLength();

        assertEquals(
                "short\n// MARK\nlong line here\nshort\n// MARK\nlong again\n",
                Files.readString(dir.resolve("Api.kt")));
        assertEquals("long line here\n", Files.readString(dir.resolve("README.md")));
    }

    @Test
    void theLineGuardDoesNothingWhereNoLimitIsEnforced(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("Api.kt"), "a line that is long\n");

        markingCodegen(0, dir).enforceMaxLineLength();

        assertEquals("a line that is long\n", Files.readString(dir.resolve("Api.kt")));
    }

    /** Where each language's generated golden lives, the models directory and the source extension. */
    private static final class GoldenLanguage {
        private final String root;
        private final String models;
        private final String extension;
        private final Pattern declaration;
        private final Pattern importStatement;
        private final Pattern comment;

        GoldenLanguage(String root, String models, String extension, Pattern declaration,
                Pattern importStatement, Pattern comment) {
            this.root = root;
            this.models = models;
            this.extension = extension;
            this.declaration = declaration;
            this.importStatement = importStatement;
            this.comment = comment;
        }

        String root() { return root; }
        String models() { return models; }
        String extension() { return extension; }
        Pattern declaration() { return declaration; }
        Pattern importStatement() { return importStatement; }
        Pattern comment() { return comment; }
    }

    /** A quoted literal, whose text names a type at runtime but is not a code reference. */
    private static final Pattern STRING_LITERAL = Pattern.compile("\"[^\"\\n]*\"|'[^'\\n]*'|`[^`]*`");

    private static final Map<String, GoldenLanguage> GOLDEN_LANGUAGES = Map.of(
            "python", new GoldenLanguage("python/petstore_client", "python/petstore_client/models", ".py",
                    Pattern.compile("(?m)^class (\\w+)"),
                    // An import that only the type checker runs stands in its own block.
                    Pattern.compile("(?m)^(?:from|import) [^\\n]*|^if (?:typing\\.)?TYPE_CHECKING:\\n(?:    [^\\n]*\\n)+"),
                    Pattern.compile("(?s)\"\"\".*?\"\"\"|'''.*?'''|#[^\\n]*")),
            "node", new GoldenLanguage("node/src", "node/src/models", ".ts",
                    Pattern.compile("(?m)^export (?:abstract )?(?:class|interface|type|enum|const) (\\w+)"),
                    Pattern.compile("(?s)import\\s[^;]*?from\\s*['\"][^'\"]*['\"];?|(?m)^import ['\"][^'\"]*['\"];?"
                            + "|(?s)export\\s*\\{[^}]*\\}\\s*from\\s*['\"][^'\"]*['\"];?"),
                    Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*")),
            "dart", new GoldenLanguage("dart/lib", "dart/lib/src/models", ".dart",
                    Pattern.compile("(?m)^(?:abstract )?(?:class|enum|mixin) (\\w+)"),
                    Pattern.compile("(?m)^(?:import|export) [^;]*;"),
                    Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*")));

    /**
     * Every golden file of a language that imports each model by path (Python, Node, Dart) must
     * import every model class it references. A reference with no import line naming the class or
     * its file is a missing import.
     */
    @ResourceLock(value = "generated-python", mode = ResourceAccessMode.READ)
    @ResourceLock(value = "generated-node", mode = ResourceAccessMode.READ)
    @ResourceLock(value = "generated-dart", mode = ResourceAccessMode.READ)
    @Test
    @DisplayName("every golden file imports each model class it references")
    void everyGoldenFileImportsTheModelsItReferences() throws IOException {
        final Path generated = Path.of("src", "spec", "resources", "generated");
        final List<String> missing = new ArrayList<>();
        for (final Map.Entry<String, GoldenLanguage> entry : GOLDEN_LANGUAGES.entrySet()) {
            final GoldenLanguage lang = entry.getValue();
            final Path modelsDir = generated.resolve(lang.models());
            final Map<String, String> stemByModel = new java.util.TreeMap<>();
            try (Stream<Path> files = Files.list(modelsDir)) {
                for (final Path file : files.sorted().collect(Collectors.toList())) {
                    if (!Files.isRegularFile(file) || !file.getFileName().toString().endsWith(lang.extension())) {
                        continue;
                    }
                    final String stem = stripExtension(file.getFileName().toString(), lang.extension());
                    final java.util.regex.Matcher m = lang.declaration().matcher(Files.readString(file));
                    while (m.find()) {
                        stemByModel.put(m.group(1), stem);
                    }
                }
            }
            try (Stream<Path> files = Files.walk(generated.resolve(lang.root()))) {
                for (final Path file : files.sorted().collect(Collectors.toList())) {
                    if (!Files.isRegularFile(file) || !file.getFileName().toString().endsWith(lang.extension())) {
                        continue;
                    }
                    final String source = Files.readString(file);
                    final String imports = joinMatches(lang.importStatement().matcher(source));
                    final String code = lang.importStatement().matcher(STRING_LITERAL.matcher(
                            lang.comment().matcher(source).replaceAll("")).replaceAll("")).replaceAll("");
                    final Set<String> ownNames = new java.util.HashSet<>();
                    final java.util.regex.Matcher declared = lang.declaration().matcher(source);
                    while (declared.find()) {
                        ownNames.add(declared.group(1));
                    }
                    for (final Map.Entry<String, String> model : stemByModel.entrySet()) {
                        final String name = model.getKey();
                        if (ownNames.contains(name) || !Pattern.compile("(?<![\\w.])" + name + "(?![\\w]|[ \\t]*:)").matcher(code).find()) {
                            continue;
                        }
                        final boolean imported = Pattern.compile("\\b" + name + "\\b").matcher(imports).find()
                                || Pattern.compile("(?<![\\w-])" + Pattern.quote(model.getValue()) + "(?![\\w-])")
                                        .matcher(imports).find();
                        if (!imported) {
                            missing.add(generated.relativize(file) + " references " + name);
                        }
                    }
                }
            }
        }
        assertTrue(missing.isEmpty(), "missing model imports:\n" + String.join("\n", missing));
    }

    private static String stripExtension(String fileName, String extension) {
        return fileName.substring(0, fileName.length() - extension.length());
    }

    private static String joinMatches(java.util.regex.Matcher matcher) {
        final List<String> found = new ArrayList<>();
        while (matcher.find()) {
            found.add(matcher.group());
        }
        return String.join("\n", found);
    }

  /* The kind of an enum or a const is resolved once, from the schema type and its values (issue #297). */

  @Test
  @DisplayName("an integer enum property records its kind and renders members as bare integers")
  void integerEnumPropertyCarriesItsKind() {
    final IntegerSchema offset = new IntegerSchema();
    offset.setEnum(List.of(-1, 0, 1));
    final CodegenProperty property =
        builtEnumProperty("java", "offset", offset);

    assertEquals("INTEGER", property.vendorExtensions.get("enumValueKind"));
    assertEquals("int", property.vendorExtensions.get("enumRawType"));
    assertEquals(
        List.of("-1", "0", "1"), memberValues(property.allowableValues));
  }

  @Test
  @DisplayName("a number enum property renders members as decimals, never as whole numbers")
  void numberEnumPropertyRendersDecimals() {
    final NumberSchema weight = new NumberSchema();
    weight.setEnum(List.of(new BigDecimal("0.5"), new BigDecimal("1.0"), new BigDecimal("2")));
    final CodegenProperty property =
        builtEnumProperty("kotlin", "weight", weight);

    assertEquals("NUMBER", property.vendorExtensions.get("enumValueKind"));
    assertEquals("Double", property.vendorExtensions.get("enumRawType"));
    assertEquals(List.of("0.5", "1.0", "2.0"), memberValues(property.allowableValues));
  }

  @Test
  @DisplayName("a number default names the member written with a decimal point")
  void aNumberDefaultNamesTheMemberWrittenWithADecimalPoint() {
    final NumberSchema weight = new NumberSchema();
    weight.setEnum(List.of(new BigDecimal("0.5"), new BigDecimal("1.0"), new BigDecimal("2.5")));
    final CodegenProperty property = builtEnumProperty("dart", "weight", weight);

    assertTrue(codegen("dart").sameEnumMember(property, "1.0", "1"));
    assertFalse(codegen("dart").sameEnumMember(property, "2.5", "1"));
  }

  @Test
  @DisplayName("a string default names the member only when the text is equal")
  void aStringDefaultNamesTheMemberOnlyWhenTheTextIsEqual() {
    final StringSchema status = new StringSchema();
    status.setEnum(List.of("active", "closed"));
    final CodegenProperty property = builtEnumProperty("dart", "status", status);

    assertTrue(codegen("dart").sameEnumMember(property, "active", "active"));
    assertFalse(codegen("dart").sameEnumMember(property, "active", "Active"));
  }

  @Test
  @DisplayName("a boolean enum property renders members as true and false, not quoted text")
  void booleanEnumPropertyRendersBareBooleans() {
    final BooleanSchema confirmed = new BooleanSchema();
    confirmed.setEnum(List.of(true));
    final CodegenProperty property =
        builtEnumProperty("java", "confirmed", confirmed);

    assertEquals("BOOLEAN", property.vendorExtensions.get("enumValueKind"));
    assertEquals("boolean", property.vendorExtensions.get("enumRawType"));
    assertEquals(List.of("true"), memberValues(property.allowableValues));
  }

  @Test
  @DisplayName("a string enum property keeps its quoted literals and records STRING")
  void stringEnumPropertyKeepsQuotedLiterals() {
    final StringSchema status = new StringSchema();
    status.setEnum(List.of("pending", "a'b"));
    final CodegenProperty property =
        builtEnumProperty("java", "status", status);

    assertEquals("STRING", property.vendorExtensions.get("enumValueKind"));
    assertEquals("String", property.vendorExtensions.get("enumRawType"));
    assertEquals(List.of("\"pending\"", "\"a'b\""), memberValues(property.allowableValues));
    assertEquals(true, property.vendorExtensions.get("enumIsString"));
  }

  @Test
  @DisplayName("a nullable anyOf of an enum reference records the raw type of the enum, in every language")
  void nullableAnyOfOfAnEnumReferenceRecordsTheRawType() {
    for (final String language : CODEGENS.keySet()) {
      final StringSchema phase = new StringSchema();
      phase.setEnum(List.of("warmup", "steady"));
      final AbstractBetterCodegen codegen = codegen(language);
      codegen.setOpenAPI(new OpenAPI().components(new Components().addSchemas("Phase-2", phase)));
      final Schema<?> nullType = new Schema<>();
      nullType.setType("null");
      final Schema<?> holder = new Schema<>();
      holder.setAnyOf(List.of(new Schema<>().$ref("#/components/schemas/Phase-2"), nullType));

      final CodegenProperty property = codegen.fromProperty("phase", holder, false, false);

      assertEquals(
          codegen.enumRawType(EnumValueKind.STRING, false),
          property.vendorExtensions.get("enumRawType"),
          language);
    }
  }

  @Test
  @DisplayName("a 64-bit integer enum property records the long raw type for the same values")
  void longIntegerEnumPropertyRecordsLong() {
    final IntegerSchema big = new IntegerSchema();
    big.setFormat("int64");
    big.setEnum(List.of(-1, 0, 1));
    final CodegenProperty property = builtEnumProperty("java", "big", big);

    assertEquals("long", property.vendorExtensions.get("enumRawType"));
    assertEquals(List.of("-1L", "0L", "1L"), memberValues(property.allowableValues));
  }

  @Test
  @DisplayName("a complexType that is an inline type expression is told apart from a class name")
  void inlineTypeExpressionIsNotAClassName() {
    assertAll(
        () -> assertTrue(AbstractBetterCodegen.isInlineTypeExpression("{ [key: string]: unknown }")),
        () -> assertTrue(AbstractBetterCodegen.isInlineTypeExpression("Array<Tag>")),
        () -> assertFalse(AbstractBetterCodegen.isInlineTypeExpression("Tag")),
        () -> assertFalse(AbstractBetterCodegen.isInlineTypeExpression("$Tag_2")),
        () -> assertFalse(AbstractBetterCodegen.isInlineTypeExpression(null)));
  }

  @Test
  @DisplayName("a map of arrays of a model is not a map of models, so no value is built as the model")
  @SuppressWarnings("unchecked")
  void mapOfArraysIsNotAMapOfModels() {
    final CodegenProperty byGroup = new CodegenProperty();
    byGroup.baseName = "byGroup";
    byGroup.isMap = true;
    byGroup.isContainer = true;
    byGroup.items = new CodegenProperty();
    byGroup.items.isArray = true;
    byGroup.items.isContainer = true;
    byGroup.items.complexType = "Tag";

    codegen("node").populatePropertyDecorators(byGroup, Map.of());

    final Map<String, Object> d =
        Objects.requireNonNull(
            (Map<String, Object>) Objects.requireNonNull(byGroup.vendorExtensions).get("prop"));
    assertEquals(false, d.get("isMapOfModel"));
  }

  @Test
  @DisplayName("a map of date-times is not a map of models, so it is never decoded with new Date(object)")
  @SuppressWarnings("unchecked")
  void mapOfDateTimesIsNotAMapOfModels() {
    final CodegenProperty stamps = new CodegenProperty();
    stamps.baseName = "stamps";
    stamps.isMap = true;
    stamps.isContainer = true;
    stamps.items = new CodegenProperty();
    stamps.items.isDateTime = true;
    stamps.items.complexType = "Date";

    codegen("node").populatePropertyDecorators(stamps, Map.of());

    final Map<String, Object> d =
        Objects.requireNonNull(
            (Map<String, Object>) Objects.requireNonNull(stamps.vendorExtensions).get("prop"));
    assertEquals(false, d.get("isMapOfModel"));
  }

  @Test
  @DisplayName("a map of maps has an inline complexType, which no class decorator may name")
  @SuppressWarnings("unchecked")
  void mapOfMapsHasAnInlineComplexType() {
    final CodegenProperty scopes = new CodegenProperty();
    scopes.baseName = "scopes";
    scopes.isMap = true;
    scopes.isContainer = true;
    scopes.complexType = "{ [key: string]: unknown }";
    scopes.items = new CodegenProperty();
    scopes.items.isMap = true;
    scopes.items.isContainer = true;
    scopes.items.complexType = "Tag";

    codegen("node").populatePropertyDecorators(scopes, Map.of());

    final Map<String, Object> d =
        Objects.requireNonNull(
            (Map<String, Object>) Objects.requireNonNull(scopes.vendorExtensions).get("prop"));
    assertEquals(true, d.get("complexTypeIsInline"));
    assertEquals(false, d.get("isMapOfModel"));
  }

  @Test
  @DisplayName("an integer enum model records its kind on the model")
  void integerEnumModelCarriesItsKind() {
    final IntegerSchema rank = new IntegerSchema();
    rank.setEnum(new ArrayList<>(List.of(-1, 0, 1)));
    final AbstractBetterCodegen codegen = codegen("java");
    final CodegenModel model = codegen.fromModel("Rank", rank);
    codegen.postProcessModels(modelsMapOf(model));

    assertEquals("INTEGER", model.vendorExtensions.get("enumValueKind"));
    assertEquals("int", model.vendorExtensions.get("enumRawType"));
    assertEquals(List.of("-1", "0", "1"), memberValues(model.allowableValues));
  }

  /** A property built the way the pipeline builds it: its declaration, then its members. */
  private static CodegenProperty builtEnumProperty(String language, String name, Schema<?> schema) {
    final AbstractBetterCodegen codegen = codegen(language);
    final CodegenProperty property = codegen.fromProperty(name, schema, false, false);
    codegen.updateCodegenPropertyEnum(property);
    return property;
  }

  /** The rendered literal of each member of an enum, in declaration order. */
  @SuppressWarnings("unchecked")
  private static List<String> memberValues(final Map<String, Object> allowableValues) {
    final List<Map<String, Object>> members =
        Objects.requireNonNull((List<Map<String, Object>>) allowableValues.get("enumVars"));
    return members.stream()
        .map(member -> String.valueOf(member.get("value")))
        .collect(Collectors.toList());
  }

    @Test
    @DisplayName("a classic discriminated base becomes a union with typed, named variants")
    void aClassicBaseBecomesAUnionWithNamedVariants() {
        final org.openapitools.codegen.CodegenModel base = new org.openapitools.codegen.CodegenModel();
        base.vendorExtensions.put("x-allof-base", true);
        base.discriminator = new org.openapitools.codegen.CodegenDiscriminator();
        base.discriminator.setMappedModels(new java.util.LinkedHashSet<>(List.of(
                new org.openapitools.codegen.CodegenDiscriminator.MappedModel("car", "Car"),
                new org.openapitools.codegen.CodegenDiscriminator.MappedModel("truck", "Truck"))));
        new BetterGoCodegen().realiseClassicBaseAsUnion(base);
        assertEquals(List.of("Car", "Truck"), new ArrayList<>(base.oneOf));
        assertEquals(
                List.of("Car", "Truck"),
                base.getComposedSchemas().getOneOf().stream()
                        .map(v -> (String) v.vendorExtensions.get("variantName"))
                        .collect(Collectors.toList()));
    }

    @Test
    @DisplayName("an array of arrays of an inline enum keeps both levels in every language that types the array")
    void anArrayOfArraysOfAnInlineEnumKeepsBothLevelsInEveryLanguage() {
        final Map<String, String> expected =
                Map.of(
                        "python", "List[List[HolderSignersEnum]]",
                        "dart", "List<List<HolderSignersEnum>>",
                        "node", "Array<Array<HolderSignersEnum>>",
                        "swift", "[[HolderSignersEnum]]",
                        "go", "[][]HolderSignersEnum");
        final List<Executable> checks = new ArrayList<>();
        for (final Map.Entry<String, String> row : expected.entrySet()) {
            checks.add(() -> {
                final io.swagger.v3.oas.models.media.ArraySchema inner =
                        new io.swagger.v3.oas.models.media.ArraySchema();
                inner.setItems(new io.swagger.v3.oas.models.media.StringSchema()._enum(List.of("email")));
                final io.swagger.v3.oas.models.media.ArraySchema signers =
                        new io.swagger.v3.oas.models.media.ArraySchema();
                signers.setItems(inner);
                final io.swagger.v3.oas.models.media.ObjectSchema holder =
                        new io.swagger.v3.oas.models.media.ObjectSchema();
                holder.addProperty("signers", signers);
                final AbstractBetterCodegen codegen = codegen(row.getKey());
                codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(new io.swagger.v3.oas.models.Components()));
                final CodegenModel model = codegen.fromModel("Holder", holder);
                final CodegenProperty property = model.vars.get(0);
                codegen.postProcessModelProperty(model, property);
                assertEquals(row.getValue(), property.dataType, row.getKey());
            });
        }
        assertAll(checks);
    }
    @Test
    @DisplayName("properties that collide after casing get distinct identifiers and keep their wire names")
    void propertiesThatCollideAfterCasingGetDistinctNames() {
        final io.swagger.v3.oas.models.media.ObjectSchema schema =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        schema.addProperty("name", new StringSchema());
        schema.addProperty("Name", new StringSchema());
        schema.addProperty("NAME", new StringSchema());
        final CodegenModel model = new BetterCSharpCodegen().fromModel("CaseFields", schema);
        final java.util.Set<String> identifiers = new java.util.HashSet<>();
        final List<String> wireNames = new ArrayList<>();
        for (final CodegenProperty property : model.vars) {
            identifiers.add(property.name.toLowerCase(Locale.ROOT));
            wireNames.add(property.baseName);
        }
        assertEquals(3, identifiers.size(), "identifiers: " + identifiers);
        assertEquals(List.of("name", "Name", "NAME"), wireNames);
    }

    @Test
    @DisplayName("a property the parent already built for another model still claims its name")
    void aCachedPropertyStillClaimsItsNameInTheModel() {
        final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
        final io.swagger.v3.oas.models.media.ObjectSchema other =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        other.addProperty("name", new StringSchema());
        codegen.fromModel("Other", other);
        final io.swagger.v3.oas.models.media.ObjectSchema schema =
                new io.swagger.v3.oas.models.media.ObjectSchema();
        schema.addProperty("name", new StringSchema());
        schema.addProperty("Name", new StringSchema());
        final CodegenModel model = codegen.fromModel("CaseFields", schema);
        final java.util.Set<String> identifiers = new java.util.HashSet<>();
        for (final CodegenProperty property : model.vars) {
            identifiers.add(property.name.toLowerCase(Locale.ROOT));
        }
        assertEquals(2, identifiers.size(), "identifiers: " + identifiers);
    }

    @Test
    @DisplayName("schemas whose class names collide case-insensitively get distinct class names")
    void schemasWhoseClassNamesCollideGetDistinctNames() {
        final AbstractBetterCodegen java = codegen("java");
        final List<String> keys = List.of("Status", "status", "STATUS");
        java.assignUniqueModelNames(keys);
        final List<String> classes = new ArrayList<>();
        for (final String key : keys) {
            classes.add(java.toModelName(key));
        }
        assertEquals(
            3,
            classes.stream().map(c -> c.toLowerCase(Locale.ROOT)).distinct().count(),
            classes.toString());
        assertEquals("Status2", classes.get(0));
        assertEquals("Status3", classes.get(1));
        assertEquals("STATUS", classes.get(2));
    }

    @Test
    @DisplayName("a model file is named after the class its schema maps to, numbered the same way")
    void modelFileNamesFollowTheUniqueClassNames() {
        final AbstractBetterCodegen java = codegen("java");
        java.assignUniqueModelNames(List.of("Status", "status", "STATUS"));
        final String template = "models/model.mustache";
        final String suffix = java.modelTemplateFiles().get(template);
        assertTrue(
            java.modelFilename(template, "status", "out").endsWith(File.separator + "Status3" + suffix),
            java.modelFilename(template, "status", "out"));
        assertTrue(
            java.modelFilename(template, "STATUS", "out").endsWith(File.separator + "STATUS" + suffix),
            java.modelFilename(template, "STATUS", "out"));
    }

    @Test
    @DisplayName("an inline enum inside a component map moves to its own component the map refers to")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void anInlineEnumOfAComponentContainerBecomesAComponent() {
        final Map<String, io.swagger.v3.oas.models.media.Schema> schemas = new HashMap<>();
        final io.swagger.v3.oas.models.media.Schema<?> colours =
            new io.swagger.v3.oas.models.media.MapSchema();
        colours.setAdditionalProperties(
            new StringSchema()._enum(List.of("red", "blue")));
        schemas.put("Colours", colours);
        AbstractBetterCodegen.liftInlineEnumsOfComponentContainers(schemas);
        assertTrue(schemas.containsKey("ColoursValue"), schemas.keySet().toString());
        final io.swagger.v3.oas.models.media.Schema<?> value = schemas.get("ColoursValue");
        assertNotNull(value);
        assertEquals(List.of("red", "blue"), value.getEnum());
        assertEquals(
            "#/components/schemas/ColoursValue",
            ((io.swagger.v3.oas.models.media.Schema<?>) schemas.get("Colours")
                .getAdditionalProperties()).get$ref());
    }

    @Test
    @DisplayName("an inline enum in a map property moves to its own component the map refers to")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void anInlineEnumOfAMapPropertyBecomesAComponent() {
        final Map<String, io.swagger.v3.oas.models.media.Schema> schemas = new HashMap<>();
        final io.swagger.v3.oas.models.media.Schema<?> roles =
            new io.swagger.v3.oas.models.media.MapSchema();
        roles.setAdditionalProperties(new StringSchema()._enum(List.of("admin", "guest")));
        final io.swagger.v3.oas.models.media.Schema<?> member = new io.swagger.v3.oas.models.media.ObjectSchema();
        member.addProperty("projects", roles);
        schemas.put("Member", member);
        AbstractBetterCodegen.liftInlineEnumsOfComponentContainers(schemas);
        assertTrue(schemas.containsKey("MemberProjectsValue"), schemas.keySet().toString());
        assertEquals(List.of("admin", "guest"),
            java.util.Objects.requireNonNull(schemas.get("MemberProjectsValue")).getEnum());
        final io.swagger.v3.oas.models.media.Schema<?> lifted =
            (io.swagger.v3.oas.models.media.Schema<?>) java.util.Objects.requireNonNull(
                member.getProperties().get("projects"));
        assertEquals(
            "#/components/schemas/MemberProjectsValue",
            ((io.swagger.v3.oas.models.media.Schema<?>) java.util.Objects.requireNonNull(
                lifted.getAdditionalProperties())).get$ref());
    }

    /**
     * A migrated language overrides none of the naming hooks: each reads the language's model
     * descriptor, so Dart's member, built-in and casing rules reach the generator from its data.
     */
    @Test
    void theNamingHooksOfAMigratedLanguageReadItsDescriptor() {
        final BetterDartCodegen dart = new BetterDartCodegen();
        assertAll(
                () -> assertEquals(Map.of("File", "io.File", "Platform", "io.Platform"), dart.shadowableBuiltinTypes()),
                () -> assertTrue(dart.alwaysQualifyBuiltinTypes()),
                () -> assertEquals(Set.of("int", "double", "num", "bool", "dynamic", "override", "json"),
                        dart.reservedMemberNames()),
                () -> assertEquals(Set.of("value"), dart.getReservedEnumMemberNames()),
                () -> assertEquals(NamingConvention.CAMEL_CASE, dart.getVarCasing()),
                () -> assertEquals("pet_store", dart.toModelFilename("PetStore")),
                () -> assertEquals("class_", dart.escapeReservedWord("class")));
    }

    /** The descriptor's type clashes prefix a model and a reference to it, and its enum rules apply. */
    @Test
    void aMigratedLanguageNamesModelsAndMembersFromItsDescriptor() {
        final BetterDartCodegen dart = new BetterDartCodegen();
        assertAll(
                () -> assertEquals("ModelError", dart.toModelName("Error")),
                () -> assertEquals("Category", dart.toModelName("Category")),
                () -> assertEquals("ModelDateTime",
                        dart.getSchemaType(new Schema<>().$ref("#/components/schemas/DateTime"))),
                () -> assertEquals("number1", dart.toEnumVarName("1", "int")),
                () -> assertEquals("numberminus_1", dart.toEnumVarName("-1", "int")),
                () -> assertEquals("index2", dart.toEnumVarName("index", "String")),
                () -> assertEquals("create", dart.toEnumVarName("create", "String")));
    }

    /**
     * A migrated language registers no type text: the type mapping, the container templates, the
     * enum raw types and the decimal number all come from its descriptor's scalars and patterns.
     */
    @Test
    void theTypeHooksOfAMigratedLanguageReadItsDescriptor() {
        final BetterDartCodegen dart = new BetterDartCodegen();
        final Schema<Object> decimalNumber = new Schema<>();
        decimalNumber.setType("number");
        decimalNumber.setFormat("decimal");
        assertAll(
                () -> assertEquals("int", dart.typeMapping().get("integer")),
                () -> assertEquals("int", dart.typeMapping().get("long")),
                () -> assertEquals("Uint8List", dart.typeMapping().get("binary")),
                () -> assertEquals("UuidValue", dart.typeMapping().get("UUID")),
                () -> assertEquals("String", dart.typeMapping().get("time")),
                () -> assertEquals("Duration", dart.typeMapping().get("duration")),
                () -> assertEquals("dart:typed_data", dart.importMapping().get("Uint8List")),
                () -> assertTrue(dart.languageSpecificPrimitives().contains("UuidValue")),
                () -> assertEquals("List<%2$s>", dart.getArrayTypeTemplate()),
                () -> assertEquals("Map<String, %3$s>", dart.getMapTypeTemplate()),
                () -> assertEquals("Set<", dart.getUniqueItemsSetType()),
                () -> assertEquals("Object", dart.getMapDefaultValueType()),
                () -> assertEquals(Set.of("int", "double", "num"), dart.getNumericDataTypes()),
                () -> assertEquals("Decimal", dart.getSchemaType(decimalNumber)),
                () -> assertEquals("int", dart.enumRawType(EnumValueKind.INTEGER, false)),
                () -> assertEquals("int", dart.enumRawType(EnumValueKind.INTEGER, true)),
                () -> assertEquals("double", dart.enumRawType(EnumValueKind.NUMBER, false)),
                () -> assertEquals("bool", dart.enumRawType(EnumValueKind.BOOLEAN, false)),
                () -> assertEquals("String", dart.enumRawType(EnumValueKind.STRING, false)));
    }

    /** A migrated language writes each default form through its descriptor's pattern. */
    @Test
    void theDefaultHooksOfAMigratedLanguageReadItsDescriptor() {
        final BetterDartCodegen dart = new BetterDartCodegen();
        final Schema<Object> unique = new Schema<>();
        unique.setUniqueItems(true);
        assertAll(
                () -> assertEquals("Status.active", dart.schemaDefaults().formatEnumDefault("Status", "active")),
                () -> assertEquals("DateTime.parse('2024-01-02')",
                        dart.schemaDefaults().formatDateDefault(java.time.LocalDate.of(2024, 1, 2))),
                () -> assertEquals("DateTime.parse('2024-01-02T03:04Z')",
                        dart.schemaDefaults().formatDateTimeDefault(java.time.OffsetDateTime.of(2024, 1, 2, 3, 4, 0, 0,
                                java.time.ZoneOffset.UTC))),
                () -> assertEquals("Decimal.parse('1.50')", dart.schemaDefaults().formatDecimalDefault(new BigDecimal("1.50"))),
                () -> assertEquals("<int>[1, 2]", dart.schemaDefaults().formatArrayDefault(new Schema<>(), "int", List.of("1", "2"))),
                () -> assertEquals("<int>{1, 2}", dart.schemaDefaults().formatArrayDefault(unique, "int", List.of("1", "2"))),
                () -> assertEquals("<String, int>{'a': 1}",
                        dart.schemaDefaults().formatMapDefault(new Schema<>(), "int", List.of(Map.entry("'a'", "1")))),
                () -> assertEquals("'dry'", dart.formatDiscriminatorDefaultValue("dry")),
                () -> assertTrue(dart.setsDiscriminatorDefaultOnChildren()));
    }

    /**
     * A migrated language's untyped map variant (its map pattern around its any type) is free-form,
     * so it takes the raw payload; a typed map is not. Its primitive union members are filtered when
     * its descriptor says the language lists none.
     */
    @Test
    void anUntypedMapVariantOfAMigratedLanguageIsFreeForm() {
        final BetterDartCodegen dart = new BetterDartCodegen();
        final CodegenProperty untyped = new CodegenProperty();
        untyped.isMap = true;
        untyped.dataType = "Map<String, Object>";
        final CodegenProperty typed = new CodegenProperty();
        typed.isMap = true;
        typed.dataType = "Map<String, String>";
        assertAll(
                () -> assertTrue(dart.isFreeFormUnionVariant(untyped)),
                () -> assertFalse(dart.isFreeFormUnionVariant(typed)),
                () -> assertTrue(dart.filtersOneOfAnyOfPrimitives()),
                () -> assertFalse(new BetterJavaCodegen().filtersOneOfAnyOfPrimitives()));
    }

    /**
     * A migrated language's union default of a scalar branch is the union's named constructor, cased
     * like a field; a branch the language cannot write as a scalar literal is dropped.
     */
    @Test
    void aUnionDefaultOfAMigratedLanguageUsesTheUnionsOwnConstructor() {
        final BetterDartCodegen dart = new BetterDartCodegen();
        assertAll(
                () -> assertEquals("ReadingLevel.string('high')",
                        dart.schemaDefaults().formatUnionDefault("ReadingLevel", 0, "String", "'high'")),
                () -> assertEquals("ReadingLevel.int(7)", dart.schemaDefaults().formatUnionDefault("ReadingLevel", 1, "int", "7")),
                () -> assertNull(dart.schemaDefaults().formatUnionDefault("ReadingLevel", 0, "List<String>", "[]")));
    }

    /** Java builds a union default through the union's {@code of<Variant>} factory, for a bare-named branch. */
    @Test
    void aJavaUnionDefaultUsesTheUnionsFactoryAndDropsAnUnnamedBranch() {
        final io.github.mridang.codegen.generators.java.BetterJavaCodegen java =
                new io.github.mridang.codegen.generators.java.BetterJavaCodegen();
        assertAll(
                () -> assertEquals("Level.ofString(\"high\")",
                        java.schemaDefaults().formatUnionDefault("Level", 0, "String", "\"high\"")),
                () -> assertEquals("Level.ofLong(7L)", java.schemaDefaults().formatUnionDefault("Level", 1, "Long", "7L")),
                () -> assertNull(java.schemaDefaults().formatUnionDefault("Level", 0, "List<String>", "x")));
    }

    @Test
    void aDescriptorLanguageTakesItsEnumRawTypesFromItsDescriptor() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        assertEquals("integer()", codegen.enumRawType(EnumValueKind.INTEGER, false));
        assertEquals("integer()", codegen.enumRawType(EnumValueKind.INTEGER, true));
        assertEquals("float()", codegen.enumRawType(EnumValueKind.NUMBER, false));
        assertEquals("boolean()", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
        assertEquals("String.t()", codegen.enumRawType(EnumValueKind.STRING, false));
    }

    @Test
    void aDescriptorLanguageWritesAUnionDefaultInItsUnionForm() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        assertEquals("\"high\"", codegen.schemaDefaults().formatUnionDefault("ReadingLevel", 0, "String", "\"high\""));
        assertEquals("7", codegen.schemaDefaults().formatUnionDefault("ReadingLevel", 1, "integer", "7"));
    }

    @Test
    void aDescriptorLanguageSpellsItsContainersFromItsPatterns() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        assertEquals("[integer()]", codegen.formatArrayType("list", "integer()"));
        assertEquals("%{String.t() => any()}",
                codegen.formatMapType("map()", codegen.getMapKeyType(), codegen.getMapDefaultValueType()));
        assertEquals("MapSet.t(String.t())",
                "[String.t()]".replaceFirst(codegen.getArrayContainerPattern(), codegen.getUniqueItemsSetType()));
    }

    @Test
    void aDescriptorLanguageCountsEveryNumericScalarAsNumeric() {
        assertTrue(new BetterElixirCodegen().getNumericDataTypes().containsAll(Set.of("integer()", "float()")));
    }

    @Test
    void aDescriptorLanguageTypesADecimalNumberAsItsDecimalScalar() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        assertEquals("Decimal.t()",
                codegen.getSchemaType(new io.swagger.v3.oas.models.media.NumberSchema().format("decimal")));
        assertEquals("float()",
                codegen.getSchemaType(new io.swagger.v3.oas.models.media.NumberSchema().format("double")));
    }

    @Test
    void aDescriptorLanguageWritesItsDefaultsInItsDefaultForms() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        assertEquals(":high", codegen.schemaDefaults().formatEnumDefault("Mode", "HIGH"));
        assertEquals("~D[2024-01-31]", codegen.schemaDefaults().formatDateDefault(java.time.LocalDate.parse("2024-01-31")));
        assertEquals("[1, 2]", codegen.schemaDefaults().formatArrayDefault(
                new io.swagger.v3.oas.models.media.ArraySchema(), "integer()", List.of("1", "2")));
        assertEquals("MapSet.new([1])", codegen.schemaDefaults().formatArrayDefault(
                new io.swagger.v3.oas.models.media.ArraySchema().uniqueItems(true), "integer()", List.of("1")));
        assertEquals("%{\"a\" => 1, \"b\" => 2}", codegen.schemaDefaults().formatMapDefault(
                new io.swagger.v3.oas.models.media.MapSchema(), "integer()",
                List.of(Map.entry("\"a\"", "1"), Map.entry("\"b\"", "2"))));
    }

    @Test
    void aDescriptorLanguageWithStructDefaultsLastSortsAndDefaultsItsDiscriminator() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        assertTrue(codegen.sortVarsByDefaultValue());
        assertTrue(codegen.setsDiscriminatorDefaultOnChildren());
        assertFalse(codegen.demotesDiscriminatorFromRequiredVars());
    }

    @Test
    void aDescriptorLanguageTakesItsNamingFromItsDescriptor() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        assertEquals(NamingConvention.SNAKE_CASE, codegen.getVarCasing());
        assertEquals("pet_store", codegen.toModelFilename("PetStore"));
        assertEquals("_end", codegen.escapeReservedWord("end"));
        assertEquals("nameLowercase", codegen.enumMemberIdentifierKey());
        assertEquals(Set.of("all_values", "ALL_VALUES", "binding", "node", "self", "make_ref"), codegen.getReservedEnumMemberNames());
        assertEquals("String.t()", codegen.typeMapping().get("string"));
        assertEquals(":inet.ip4_address()", codegen.typeMapping().get("ipv4"));
        assertEquals("map()", codegen.typeMapping().get("object"));
        assertEquals("any()", codegen.typeMapping().get("AnyType"));
        assertEquals("list", codegen.typeMapping().get("array"));
    }

    @Test
    void aLanguageWithoutAnIpv4TextLeavesTheIpv4KeyUnmapped() {
        assertFalse(new BetterJavaCodegen().typeMapping().containsKey("ipv4"));
    }

    @Test
    void aDescriptorLanguageWritesItsZeroFloatAndOthersKeepZeroPointZero() {
        assertEquals("+0.0", new BetterElixirCodegen().formatEnumLiteral(EnumValueKind.NUMBER, "0"));
        assertEquals("0.0", new BetterJavaCodegen().formatEnumLiteral(EnumValueKind.NUMBER, "0"));
    }

    @Test
    void aDescriptorLanguageMarksAModelWithAPasswordProperty() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        final CodegenModel model = new CodegenModel();
        final CodegenProperty secret = new CodegenProperty();
        secret.baseName = "secret";
        secret.isPassword = true;
        model.vars.add(secret);
        codegen.postProcessModelProperty(model, secret);
        assertEquals(true, model.vendorExtensions.get("x-has-password-field"));
    }

    @Test
    void aDescriptorLayoutNamesThePackageDirectory() {
        final BetterElixirCodegen codegen = new BetterElixirCodegen();
        codegen.setOutputDir("out");
        codegen.additionalProperties().put("packageName", "petstore_client");
        assertEquals(Path.of("out", "lib", "petstore_client", "models").toString(), codegen.modelFileFolder());
    }

    @Test
    void aDescriptorLanguageTakesItsCasingFromTheDescriptor() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals(NamingConvention.CAMEL_CASE, codegen.getVarCasing());
    }

    @Test
    void aDescriptorLanguageTakesItsEnumRawTypesFromTheDescriptor() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, false));
        assertEquals("long", codegen.enumRawType(EnumValueKind.INTEGER, true));
        assertEquals("double", codegen.enumRawType(EnumValueKind.NUMBER, false));
        assertEquals("boolean", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
        assertEquals("String", codegen.enumRawType(EnumValueKind.STRING, false));
    }

    @Test
    void aDescriptorLanguageTakesItsNumericTypesFromItsScalars() {
        assertEquals(Set.of("Short", "Integer", "Long", "Float", "Double", "BigDecimal"),
                new BetterJavaCodegen().getNumericDataTypes());
    }

    @Test
    void aDescriptorLanguageEscapesByTheDescriptorRule() {
        assertEquals("defaultValue", new BetterJavaCodegen().escapeReservedWord("default"));
    }

    /** Builds the models of an inline document, in declared order, on a fresh codegen of the language. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<String, CodegenModel> allModelsOf(final String language, final String... schemaLines) {
        final io.swagger.v3.oas.models.OpenAPI api = parseYaml(String.join("\n",
                "openapi: 3.1.0",
                "info: {title: t, version: '1'}",
                "paths: {}",
                "components:",
                "  schemas:",
                String.join("\n", schemaLines)));
        final AbstractBetterCodegen codegen = codegen(language);
        codegen.setOpenAPI(api);
        codegen.processOpenAPI(api);
        final Map<String, CodegenModel> models = new java.util.LinkedHashMap<>();
        for (final Map.Entry<String, Schema> e : api.getComponents().getSchemas().entrySet()) {
            models.put(e.getKey(), codegen.fromModel(e.getKey(), e.getValue()));
        }
        return models;
    }

    /** The properties of one model of an inline document, built after the models declared before it. */
    private static List<CodegenProperty> modelsOf(final String language, final String model, final String... schemaLines) {
        return Objects.requireNonNull(allModelsOf(language, schemaLines).get(model)).vars;
    }

    @Test
    void aPropertyKeepsItsOwnModelsNameWhenAnEarlierModelHasAnEqualProperty() {
        final List<CodegenProperty> vars = modelsOf("java", "Cased",
                "    Inner:",
                "      type: object",
                "      properties:",
                "        name: {type: string}",
                "    Cased:",
                "      type: object",
                "      properties:",
                "        name: {type: string}",
                "        Name: {type: string}");
        assertEquals(List.of("name", "name2"),
                vars.stream().map(v -> v.name).collect(Collectors.toList()));
    }

    @Test
    void aReferenceToAWrappedScalarAliasIsTheScalarItAliases() {
        final List<CodegenProperty> vars = modelsOf("java", "Holder",
                "    Id: {type: string, format: uuid}",
                "    Alias:",
                "      title: T",
                "      allOf: [{$ref: '#/components/schemas/Id'}]",
                "    Holder:",
                "      type: object",
                "      properties:",
                "        a: {$ref: '#/components/schemas/Alias'}");
        assertEquals("UUID", vars.get(0).dataType);
    }

    @Test
    void aStringDefaultOfAFormatTheLanguageTypesApartTakesItsTypedForm() {
        final List<CodegenProperty> vars = modelsOf("java", "Holder",
                "    Holder:",
                "      type: object",
                "      properties:",
                "        id: {type: string, format: uuid, default: '00000000-0000-0000-0000-000000000000'}",
                "        text: {type: string, default: abc}");
        assertAll(
                () -> assertEquals("java.util.UUID.fromString(\"00000000-0000-0000-0000-000000000000\")",
                        vars.get(0).defaultValue),
                () -> assertEquals("\"abc\"", vars.get(1).defaultValue));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void aDescriptorLanguageWritesScalarDefaultsThroughItsLiteralPatterns() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("\"a\\nb\"", codegen.toDefaultValue(new io.swagger.v3.oas.models.media.StringSchema()._default("a\nb")));
        assertEquals("5L", codegen.toDefaultValue(new io.swagger.v3.oas.models.media.IntegerSchema().format("int64")._default(5)));
        assertEquals("5", codegen.toDefaultValue(new io.swagger.v3.oas.models.media.IntegerSchema().format("int32")._default(5)));
        assertEquals("1.5F", codegen.toDefaultValue(new io.swagger.v3.oas.models.media.NumberSchema().format("float")._default(new BigDecimal("1.5"))));
        assertEquals("2D", codegen.toDefaultValue(new io.swagger.v3.oas.models.media.NumberSchema().format("double")._default(new BigDecimal("2"))));
        assertEquals("new java.math.BigDecimal(\"12.5\")",
                codegen.toDefaultValue(new io.swagger.v3.oas.models.media.NumberSchema()._default(new BigDecimal("12.5"))));
        assertEquals("true", codegen.toDefaultValue(new io.swagger.v3.oas.models.media.BooleanSchema()._default(true)));
    }

    @Test
    @SuppressWarnings("rawtypes")
    void aDescriptorLanguageWritesAnEmptyContainerOfItsInstantiationClass() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        io.swagger.v3.oas.models.media.ArraySchema list = new io.swagger.v3.oas.models.media.ArraySchema();
        list.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        assertEquals("new ArrayList<>()", codegen.toDefaultValue(list));
        io.swagger.v3.oas.models.media.ArraySchema set = new io.swagger.v3.oas.models.media.ArraySchema();
        set.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        set.setUniqueItems(true);
        assertEquals("new LinkedHashSet<>()", codegen.toDefaultValue(set));
        io.swagger.v3.oas.models.media.MapSchema map = new io.swagger.v3.oas.models.media.MapSchema();
        map.setAdditionalProperties(new io.swagger.v3.oas.models.media.StringSchema());
        assertEquals("new HashMap<>()", codegen.toDefaultValue(map));
    }

    @Test
    void aDescriptorLanguageWritesDateDefaultsInItsForms() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("java.time.LocalDate.parse(\"2024-01-02\")",
                codegen.schemaDefaults().formatDateDefault(java.time.LocalDate.parse("2024-01-02")));
        assertEquals("Status.ACTIVE", codegen.schemaDefaults().formatEnumDefault("Status", "ACTIVE"));
    }

    @Test
    void aDescriptorLanguageTakesItsDiscriminatorRulesFromTheDescriptor() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertTrue(codegen.setsDiscriminatorParent());
        assertTrue(codegen.setsDiscriminatorDefaultOnChildren());
        assertTrue(codegen.demotesDiscriminatorFromRequiredVars());
    }

    @Test
    void theCSharpShadowableBuiltinTypesComeFromItsDescriptor() {
        assertEquals(
                Map.of(
                        "Task", "global::System.Threading.Tasks.Task",
                        "Stream", "global::System.IO.Stream",
                        "Uri", "global::System.Uri",
                        "File", "global::System.IO.File",
                        "Type", "global::System.Type",
                        "Thread", "global::System.Threading.Thread",
                        "Environment", "global::System.Environment"),
                new BetterCSharpCodegen().shadowableBuiltinTypes());
    }

    @Test
    @DisplayName("each resolved C# enum kind maps to the raw type its descriptor's scalars name")
    void theCSharpEnumRawTypesComeFromItsDescriptorScalars() {
        final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
        assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, false));
        assertEquals("long", codegen.enumRawType(EnumValueKind.INTEGER, true));
        assertEquals("double", codegen.enumRawType(EnumValueKind.NUMBER, false));
        assertEquals("bool", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
        assertEquals("string", codegen.enumRawType(EnumValueKind.STRING, false));
    }

    @Test
    void theCSharpContainerTypesComeFromItsDescriptor() {
        final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
        assertEquals(List.of("%1$s<%2$s>", "%1$s<%2$s, %3$s>", "string", "object", "HashSet<"),
                java.util.Arrays.asList(codegen.getArrayTypeTemplate(), codegen.getMapTypeTemplate(),
                        codegen.getMapKeyType(), codegen.getMapDefaultValueType(),
                        codegen.getUniqueItemsSetType()));
    }

    @Test
    @DisplayName("a C# discriminator default on an enum property is the enum member, never a string")
    void aCSharpDiscriminatorDefaultOnAnEnumIsTheMember() {
        final CodegenProperty type = new CodegenProperty();
        type.isEnum = true;
        type.datatypeWithEnum = "TypeEnum";
        type.allowableValues = new HashMap<>();
        type.allowableValues.put("enumVars", List.of(Map.of("name", "Sqs", "value", "\"sqs\"")));
        final BetterCSharpCodegen codegen = new BetterCSharpCodegen();
        assertEquals("TypeEnum.Sqs", codegen.discriminatorDefaultFor(type, "\"sqs\""));
        assertNull(codegen.discriminatorDefaultFor(type, "\"other\""));
    }

    @DisplayName("a Swift discriminator default on an inline enum names the enum of the owning model")
    void aSwiftDiscriminatorDefaultOnAnInlineEnumIsQualifiedByItsOwner() {
        final CodegenProperty type = new CodegenProperty();
        type.isEnum = true;
        type.enumName = "ActionTypeEnum";
        type.datatypeWithEnum = "ActionTypeEnum";
        type.allowableValues = new HashMap<>();
        type.allowableValues.put("enumVars", List.of(Map.of("name", "script", "value", "\"script\"")));
        final CodegenModel child = new CodegenModel();
        child.classname = "ScriptAction";
        final BetterSwiftCodegen codegen = new BetterSwiftCodegen();
        assertEquals("ScriptActionActionTypeEnum.script",
                codegen.discriminatorDefaultFor(child, type, "\"script\""));
        assertNull(codegen.discriminatorDefaultFor(child, type, "\"other\""));
    }

    @Test
    @DisplayName("a language with a model descriptor escapes a reserved word with the descriptor's rule")
    void aDescriptorLanguageEscapesAReservedWordWithTheDescriptorRule() {
        assertEquals("class_", new BetterPythonCodegen().escapeReservedWord("class"));
    }

    @Test
    @DisplayName("a language with a model descriptor spells a list with the descriptor's list pattern")
    void aDescriptorLanguageSpellsAListWithTheListPattern() {
        assertEquals("List[StrictStr]",
            new BetterPythonCodegen().getTypeDeclaration(new ArraySchema().items(new StringSchema())));
    }

    @Test
    @DisplayName("a language with a model descriptor spells a unique-items array with the set pattern")
    void aDescriptorLanguageSpellsAUniqueItemsArrayWithTheSetPattern() {
        final ArraySchema tags = new ArraySchema().items(new StringSchema());
        tags.setUniqueItems(true);
        assertEquals("Set[StrictStr]", new BetterPythonCodegen().getTypeDeclaration(tags));
    }

    @Test
    @DisplayName("a language with a model descriptor spells a map with the descriptor's map pattern")
    void aDescriptorLanguageSpellsAMapWithTheMapPattern() {
        final Schema<?> counts = new io.swagger.v3.oas.models.media.MapSchema();
        counts.setAdditionalProperties(new IntegerSchema());
        assertEquals("Dict[str, Int32]", new BetterPythonCodegen().getTypeDeclaration(counts));
    }

    @Test
    @DisplayName("a free-form map of a language with a model descriptor holds the descriptor's any type")
    void aDescriptorLanguageSpellsAFreeFormMapWithTheAnyType() {
        final Schema<?> extras = new io.swagger.v3.oas.models.media.MapSchema();
        extras.setAdditionalProperties(true);
        assertEquals("Dict[str, object]", new BetterPythonCodegen().getTypeDeclaration(extras));
    }

    @Test
    @DisplayName("a language with a model descriptor prints the descriptor's null, true and false literals")
    void aDescriptorLanguagePrintsTheDescriptorKeywords() {
        final BetterPythonCodegen python = new BetterPythonCodegen();
        assertEquals(List.of("True", "False"),
            List.of(python.getTrueLiteral(), python.getFalseLiteral()));
    }

    @Test
    @DisplayName("a language with a model descriptor imports a model with the descriptor's import pattern")
    void aDescriptorLanguageImportsAModelWithTheImportPattern() {
        final BetterPythonCodegen python = new BetterPythonCodegen();
        python.setModelPackage("shop.models");
        assertEquals("from shop.models.pet_owner import PetOwner", python.toModelImport("PetOwner"));
    }

    @Test
    @DisplayName("an import statement passed as a model import is kept as it is")
    void anImportStatementIsKeptAsAModelImport() {
        assertEquals("import datetime", new BetterPythonCodegen().toModelImport("import datetime"));
    }

    @Test
    @DisplayName("a model named like a type the descriptor's SDK declares takes the clash suffix")
    void aModelNamedLikeADescriptorOwnTypeTakesTheSuffix() {
        assertEquals("SetModel", new BetterPythonCodegen().toModelName("Set"));
    }

    @Test
    @DisplayName("a descriptor language writes a list, a set and an empty set default with its patterns")
    void aDescriptorLanguageWritesContainerDefaultsWithItsPatterns() {
        final BetterPythonCodegen python = new BetterPythonCodegen();
        final ArraySchema unique = new ArraySchema().items(new StringSchema());
        unique.setUniqueItems(true);
        assertEquals(List.of("['a', 'b']", "{'a'}", "set()"), List.of(
            python.schemaDefaults().formatArrayDefault(new ArraySchema(), "StrictStr", List.of("'a'", "'b'")),
            python.schemaDefaults().formatArrayDefault(unique, "StrictStr", List.of("'a'")),
            python.schemaDefaults().formatArrayDefault(unique, "StrictStr", List.of())));
    }

    @Test
    @DisplayName("a descriptor language writes a map default with its entry pattern")
    void aDescriptorLanguageWritesAMapDefaultWithItsEntryPattern() {
        assertEquals("{'a': 1, 'b': 2}", new BetterPythonCodegen().schemaDefaults().formatMapDefault(
            new io.swagger.v3.oas.models.media.MapSchema(), "StrictInt",
            List.of(Map.entry("'a'", "1"), Map.entry("'b'", "2"))));
    }

    @Test
    @DisplayName("a descriptor language builds a model default with named arguments")
    void aDescriptorLanguageBuildsAModelDefaultWithNamedArguments() {
        assertEquals("Tag(id=1, name='x')", new BetterPythonCodegen().schemaDefaults().formatModelDefault("Tag", List.of(
            new io.github.mridang.codegen.generators.model.SchemaDefaults.ModelDefaultField("id", true, "1"),
            new io.github.mridang.codegen.generators.model.SchemaDefaults.ModelDefaultField("name", false, "'x'"))));
    }

    @Test
    @DisplayName("a descriptor language names an enum member default with its pattern")
    void aDescriptorLanguageNamesAnEnumMemberDefaultWithItsPattern() {
        final BetterPythonCodegen python = new BetterPythonCodegen();
        assertEquals("Status.ACTIVE", python.schemaDefaults().formatEnumDefault("Status", "ACTIVE"));
    }

    @Test
    @DisplayName("a descriptor language parses a date, a date-time and a decimal default from their text")
    void aDescriptorLanguageWritesDateAndDecimalDefaultsWithItsLiterals() {
        final BetterPythonCodegen python = new BetterPythonCodegen();
        assertEquals(List.of(
                "datetime.date.fromisoformat(\"2024-01-02\")",
                "datetime.datetime.fromisoformat(\"2024-01-02T03:04:05.000+00:00\")",
                "Decimal(\"1.50\")"),
            List.of(
                python.schemaDefaults().formatDateDefault(java.time.LocalDate.parse("2024-01-02")),
                python.schemaDefaults().formatDateTimeDefault(java.time.OffsetDateTime.parse("2024-01-02T03:04:05Z")),
                python.schemaDefaults().formatDecimalDefault(new BigDecimal("1.50"))));
    }

  @Test
  void aLanguageWithAModelImportPatternRegistersNoImportMapping() {
    org.junit.jupiter.api.Assertions.assertTrue(new BetterPythonCodegen().importMapping().isEmpty());
    org.junit.jupiter.api.Assertions.assertFalse(new BetterJavaCodegen().importMapping().isEmpty());
  }

  @Test
  void aPythonUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final BetterPythonCodegen codegen = new BetterPythonCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel(\"high\")", codegen.schemaDefaults().formatUnionDefault("ReadingLevel", 0, "StrictStr", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals(
        "ReadingLevel(7)", codegen.schemaDefaults().formatUnionDefault("ReadingLevel", 1, "Int64", "7"));
  }

  @Test
  @DisplayName("each resolved enum kind maps to Python's raw type and literal")
  void pythonEnumKindsMapToRawTypesAndLiterals() {
    final BetterPythonCodegen codegen = new BetterPythonCodegen();
    assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, false));
    assertEquals("int", codegen.enumRawType(EnumValueKind.INTEGER, true));
    assertEquals("float", codegen.enumRawType(EnumValueKind.NUMBER, false));
    assertEquals("", codegen.enumRawType(EnumValueKind.BOOLEAN, false));
    assertEquals("str", codegen.enumRawType(EnumValueKind.STRING, false));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("True", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

    /** Builds a Python model holding one property and runs the model property post-processing. */
    private static CodegenProperty pythonModelProperty(final Schema<?> schema) {
        final io.swagger.v3.oas.models.media.ObjectSchema holder = new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("value", schema);
        final BetterPythonCodegen python = new BetterPythonCodegen();
        python.setOpenAPI(new OpenAPI().components(new Components()));
        final CodegenModel model = python.fromModel("Holder", holder);
        final CodegenProperty property = model.vars.get(0);
        python.postProcessModelProperty(model, property);
        return property;
    }

    @Test
    @DisplayName("a descriptor model format gives a model field and its list items the model-only type")
    void aDescriptorModelFormatTypesAFieldAndItsItems() {
        final ArraySchema stamps = new ArraySchema().items(new StringSchema().format("date-time"));
        assertEquals(List.of("OffsetDateTime", "List[OffsetDateTime]", "List[Base64Bytes]", "TimeOfDay"), List.of(
            pythonModelProperty(new StringSchema().format("date-time")).dataType,
            pythonModelProperty(stamps).dataType,
            pythonModelProperty(new ArraySchema().items(new StringSchema().format("byte"))).dataType,
            pythonModelProperty(new StringSchema().format("time")).dataType));
    }

    @Test
    @DisplayName("a whole-type model format replaces only a field whose type is exactly its text")
    void aWholeTypeModelFormatReplacesOnlyAnExactType() {
        assertEquals(List.of("SecretString", "DecimalStr", "List[Decimal]"), List.of(
            pythonModelProperty(new StringSchema().format("password")).dataType,
            pythonModelProperty(new StringSchema().format("decimal")).dataType,
            pythonModelProperty(new ArraySchema().items(new StringSchema().format("decimal"))).dataType));
    }

    @Test
    @DisplayName("a uri-reference field of a descriptor language is the descriptor's string type")
    void aUriReferenceFieldIsTheDescriptorStringType() {
        assertEquals(List.of("StrictStr", "UrlStr"), List.of(
            pythonModelProperty(new StringSchema().format("uri-reference")).dataType,
            pythonModelProperty(new StringSchema().format("uri")).dataType));
    }

    @Test
    @DisplayName("a descriptor language that puts the tag on each variant sets the discriminator default")
    void aDescriptorLanguageSetsTheDiscriminatorDefaultOnVariants() {
        assertTrue(new BetterPythonCodegen().setsDiscriminatorDefaultOnChildren());
    }

    @Test
    @DisplayName("a descriptor language lists a union's variants in the order the oneOf declares them")
    void aDescriptorLanguageListsUnionVariantsInDeclaredOrder() {
        final String spec =
                """
                            openapi: 3.0.3
                            info: {title: t, version: '1'}
                            paths: {}
                            components:
                              schemas:
                                Zebra: {type: object, properties: {stripes: {type: integer}}}
                                Ant: {type: object, properties: {legs: {type: integer}}}
                                Animal:
                                  oneOf:
                                    - $ref: '#/components/schemas/Zebra'
                                    - $ref: '#/components/schemas/Ant'\
                            """;
        final OpenAPI openAPI = new OpenAPIV3Parser().readContents(spec, null, null).getOpenAPI();
        final BetterPythonCodegen python = new BetterPythonCodegen();
        python.setOpenAPI(openAPI);
        final Schema<?> union = Objects.requireNonNull(openAPI.getComponents().getSchemas().get("Animal"));
        final CodegenModel animal = python.fromModel("Animal", union);
        final org.openapitools.codegen.model.ModelsMap models = new org.openapitools.codegen.model.ModelsMap();
        final org.openapitools.codegen.model.ModelMap entry = new org.openapitools.codegen.model.ModelMap();
        entry.setModel(animal);
        models.setModels(List.of(entry));
        models.setImports(new ArrayList<>());
        python.postProcessModels(models);
        assertEquals(List.of("Zebra", "Ant"), new ArrayList<>(animal.oneOf));
    }
    @Test
    void anInclusiveUnionDefaultSetsTheMemberOfItsBranch() {
        assertEquals("Fallback { label: Some(Label::new()), ..Default::default() }",
                new BetterRustCodegen().schemaDefaults().formatUnionDefault("Fallback", 0, "Label", "Label::new()", true));
    }

    @Test
    void anOptionalFieldOfAModelDefaultIsChainedOntoTheConstructor() {
        assertEquals("Tag::new(1).with_name(String::from(\"x\"))",
                new BetterRustCodegen().schemaDefaults().formatModelDefault("Tag", List.of(
                        new io.github.mridang.codegen.generators.model.SchemaDefaults.ModelDefaultField("id", true, "1"),
                        new io.github.mridang.codegen.generators.model.SchemaDefaults.ModelDefaultField("name", false, "String::from(\"x\")"))));
    }

    @Test
    void aStringDefaultIsEscapedInsideItsDefaultForm() {
        assertEquals("String::from(\"a\\\"b\")", new BetterRustCodegen().toDefaultValue(
                new io.swagger.v3.oas.models.media.StringSchema()._default("a\"b")));
    }

  @Test
  @DisplayName("an array default of inline enum members or of several calls stays a whole list")
  void anArrayDefaultOfMembersOrCallsStaysAWholeList(@TempDir final Path dir) throws IOException {
    final Path spec = dir.resolve("spec.yaml");
        Files.writeString(
                spec,
                """
                            openapi: 3.0.3
                            info: {title: t, version: '1'}
                            paths: {}
                            components:
                              schemas:
                                Holder:
                                  type: object
                                  properties:
                                    modes:
                                      type: array
                                      items: {type: string, enum: [low, high]}
                                      default: [low, high]
                                    dates:
                                      type: array
                                      items: {type: string, format: date}
                                      default: ['2024-01-02', '2024-03-04']
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("kotlin-plus", Map.of("skipFormatter", "true"), out, spec.toString());
    final Path holder;
    try (Stream<Path> files = Files.walk(out)) {
      holder = files.filter(p -> p.toString().endsWith("Holder.kt")).findFirst().orElseThrow();
    }

    final String text = Files.readString(holder, StandardCharsets.UTF_8);

    assertTrue(text.contains("= listOf(ModesEnum.LOW, ModesEnum.HIGH),"), text);
    assertTrue(text.contains("= listOf(\n        java.time.LocalDate.parse(\"2024-01-02\"),\n        "), text);
  }

    @Test
    void onlyAnEmptyCollectionDefaultIsMarkedOnTheDecidedField() {
        final io.swagger.v3.oas.models.media.ArraySchema empty = new io.swagger.v3.oas.models.media.ArraySchema();
        empty.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        empty.setDefault(List.of());
        final io.swagger.v3.oas.models.media.ArraySchema filled = new io.swagger.v3.oas.models.media.ArraySchema();
        filled.setItems(new io.swagger.v3.oas.models.media.StringSchema());
        filled.setDefault(List.of("a"));
        final io.swagger.v3.oas.models.media.ObjectSchema holder = new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("empty", empty);
        holder.addProperty("filled", filled);
        final AbstractBetterCodegen codegen = codegen("ruby");
        codegen.processOpts();
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
                new io.swagger.v3.oas.models.Components().addSchemas("Holder", holder)));
        final org.openapitools.codegen.model.ModelMap modelMap = new org.openapitools.codegen.model.ModelMap();
        modelMap.setModel(codegen.fromModel("Holder", holder));
        final org.openapitools.codegen.model.ModelsMap models = new org.openapitools.codegen.model.ModelsMap();
        models.setModels(List.of(modelMap));
        models.setImports(new ArrayList<>());

        codegen.postProcessAllModels(new java.util.HashMap<>(Map.of("Holder", models)));

        final io.github.mridang.codegen.generators.model.DecidedModel view = java.util.Objects.requireNonNull(
                (io.github.mridang.codegen.generators.model.DecidedModel)
                        modelMap.getModel().vendorExtensions.get("decided"));
        assertTrue(view.fields().get(0).emptyDefault());
        assertFalse(view.fields().get(1).emptyDefault());
    }

    @Test
    void theDefaultOfAContainerOfInlineEnumsIsNotRewrittenAsOneEnumMember() {
        final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.classname = "Defaults";
        final org.openapitools.codegen.CodegenProperty modes = new org.openapitools.codegen.CodegenProperty();
        modes.isEnum = true;
        modes.isContainer = true;
        modes.defaultValue = "<DefaultsModesEnum>[DefaultsModesEnum.low]";

        new io.github.mridang.codegen.generators.dart.BetterDartCodegen().enumDefaults().fix(modes, model);

        org.junit.jupiter.api.Assertions.assertEquals("<DefaultsModesEnum>[DefaultsModesEnum.low]",
                modes.defaultValue);
    }

    @Test
    void aDateTimeDefaultKeepsItsOffsetAndItsUtcFormStaysShort() {
        final BetterGoCodegen codegen = new BetterGoCodegen();
        codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI());
        final io.swagger.v3.oas.models.media.DateTimeSchema at =
                new io.swagger.v3.oas.models.media.DateTimeSchema();
        at.setDefault(java.time.OffsetDateTime.parse("2024-01-02T03:04:05+01:00"));
        org.junit.jupiter.api.Assertions.assertEquals(
                "DateTime(time.Date(2024, 1, 2, 3, 4, 5, 0, time.FixedZone(\"\", 3600)))",
                codegen.toDefaultValue(at));
        at.setDefault(java.time.OffsetDateTime.parse("2024-01-02T03:04:05Z"));
        org.junit.jupiter.api.Assertions.assertEquals(
                "DateTime(time.Date(2024, 1, 2, 3, 4, 5, 0, time.UTC))", codegen.toDefaultValue(at));
    }

    @Test
    void aModelSummaryGetsAPeriodOnlyWhenItEndsWithoutPunctuation() {
        assertEquals("A pet.", AbstractBetterCodegen.endWithPeriod("A pet  "));
        assertEquals("Why?", AbstractBetterCodegen.endWithPeriod("Why?"));
        assertEquals("  ", AbstractBetterCodegen.endWithPeriod("  "));
        assertNull(AbstractBetterCodegen.endWithPeriod(null));
    }

  /** Generates the Java SDK of a small spec with the formatter skipped and returns its output root. */
  private static Path generateJava(Path dir, String name, String spec) throws IOException {
    Path specFile = dir.resolve(name + ".yaml");
    Files.writeString(specFile, spec, StandardCharsets.UTF_8);
    Path out = dir.resolve(name);
    Map<String, Object> props = new HashMap<>(
        BenchmarkRunner.properties("java", BenchmarkRunner.title(specFile.toString())));
    props.put("skipFormatter", "true");
    ClientGenerator.generateClient("java-plus", props, out, specFile.toString());
    return out;
  }

  /** The text of the generated file with this name, found anywhere under the output root. */
  private static String generatedFile(Path out, String fileName) throws IOException {
    try (Stream<Path> files = Files.walk(out)) {
      Path found = files.filter(p -> p.getFileName().toString().equals(fileName)).findFirst()
          .orElseThrow(() -> new AssertionError(fileName + " was not generated"));
      return Files.readString(found, StandardCharsets.UTF_8);
    }
  }

  @Test
  @DisplayName("a schema named after a reserved word is written with its body, not as an empty file")
  void aSchemaNamedAfterAReservedWordIsWrittenWithItsBody(@TempDir final Path dir) throws IOException {
        Path out =
                generateJava(
                        dir,
                        "escaped-name",
                        """
                                                 openapi: 3.0.3
                                                 info:
                                                   title: Escaped Name
                                                   version: 1.0.0
                                                 paths: {}
                                                 components:
                                                   schemas:
                                                     Holder:
                                                       type: object
                                                       properties:
                                                         option:
                                                           $ref: '#/components/schemas/default'
                                                     default:
                                                       type: object
                                                       required: [type]
                                                       properties:
                                                         type:
                                                           type: string
                                                           enum: [standard]
                                                 """);
    assertTrue(generatedFile(out, "ModelDefault.java").contains("public class ModelDefault"));
  }

  @Test
  @DisplayName("a oneOf model used only by a form body is still written, so its subtypes can extend it")
  void aOneOfParentUsedOnlyByAFormBodyIsStillWritten(@TempDir final Path dir) throws IOException {
        Path out =
                generateJava(
                        dir,
                        "form-parent",
                        """
                                                openapi: 3.0.3
                                                info:
                                                  title: Form Parent
                                                  version: 1.0.0
                                                paths:
                                                  /voices:
                                                    post:
                                                      requestBody:
                                                        content:
                                                          multipart/form-data:
                                                            schema:
                                                              $ref: '#/components/schemas/CreateVoice'
                                                      responses:
                                                        '200':
                                                          description: ok
                                                components:
                                                  schemas:
                                                    CreateVoice:
                                                      oneOf:
                                                        - $ref: '#/components/schemas/Prompt'
                                                        - $ref: '#/components/schemas/Consent'
                                                      discriminator:
                                                        propertyName: type
                                                        mapping:
                                                          prompt: '#/components/schemas/Prompt'
                                                          audio_sample: '#/components/schemas/Consent'
                                                    Prompt:
                                                      type: object
                                                      required: [type]
                                                      properties:
                                                        type:
                                                          type: string
                                                          enum: [prompt]
                                                    Consent:
                                                      type: object
                                                      required: [type]
                                                      properties:
                                                        type:
                                                          type: string
                                                          enum: [audio_sample]
                                                """);
    assertTrue(generatedFile(out, "CreateVoice.java").contains("public abstract class CreateVoice"));
  }

  @Test
  void theLibraryImportsOfAFileComeFromItsPrintedTypes() {
    assertEquals(
        Set.of("java.math.BigDecimal", "java.io.InputStream", "java.util.List", "java.util.Map"),
        new BetterJavaCodegen()
            .libraryImportsOf(List.of("BigDecimal", "List<Map<String, InputStream>>")));
  }

  @Test
  void aPrintedTypeThatIsNeitherGeneratedNorBuiltInStopsTheGeneration() {
    IllegalStateException failure =
        org.junit.jupiter.api.Assertions.assertThrows(
            IllegalStateException.class,
            () -> new BetterJavaCodegen().libraryImportsOf(List.of("List<Widget>")));
    assertTrue(Objects.requireNonNull(failure.getMessage()).contains("'Widget'"));
  }

    @Test
    void aSignatureTypeImportsItsModulesAndTheRuntimeClasses() {
        final io.github.mridang.codegen.generators.python.BetterPythonCodegen codegen = new io.github.mridang.codegen.generators.python.BetterPythonCodegen();

        assertEquals(
                List.of(
                        "from openapi_client._types import JsonNumber",
                        "from openapi_client.body_source import BodySource",
                        "from typing import List",
                        "import datetime",
                        "import uuid"),
                codegen.planImportsOf(
                                List.of("List[datetime.time]", "uuid.UUID", "JsonNumber", "BodySource"))
                        .lines());
    }

    @Test
    void aSignatureTypeWithNoDeclaredImportStopsGeneration() {
        final io.github.mridang.codegen.generators.python.BetterPythonCodegen codegen = new io.github.mridang.codegen.generators.python.BetterPythonCodegen();

        final IllegalStateException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class, () -> codegen.planImportsOf(List.of("List[Nowhere]")));

        assertTrue(Objects.requireNonNull(thrown.getMessage()).contains("Nowhere"));
    }

    @Test
    void theImportsOfOneFileDoNotChangeWhenAnotherFileIsPlannedBetween() {
        final io.github.mridang.codegen.generators.python.BetterPythonCodegen codegen = new io.github.mridang.codegen.generators.python.BetterPythonCodegen();
        final List<String> first = List.of("List[datetime.time]", "uuid.UUID", "JsonNumber");
        final List<String> second = List.of("BodySource");

        final List<String> before = codegen.planImportsOf(first).lines();
        final List<String> other = codegen.planImportsOf(second).lines();

        assertEquals(before, codegen.planImportsOf(first).lines());
        assertEquals(other, codegen.planImportsOf(second).lines());
    }

  @Test
  void aLibraryTypeTakenForAModelIsNotImportedFromTheModelPackage() {
    BetterJavaCodegen codegen = new BetterJavaCodegen();
    org.openapitools.codegen.model.OperationsMap objs =
        new org.openapitools.codegen.model.OperationsMap();
    objs.put(
        "imports",
        new ArrayList<>(
            List.of(
                Map.of(
                    "classname", "BigDecimal", "import", codegen.toModelImport("BigDecimal")))));
    codegen.applyCentralOperationImports(objs, List.of(), List.of());
    assertEquals(List.of(), objs.get("imports"));
  }

  @Test
  void theEqualsOfAModelWithNoFieldsBindsNoUnusedVariable(@TempDir final Path dir)
      throws IOException {
        Path out =
                generateJava(
                        dir,
                        "empty-model",
                        """
            openapi: 3.1.0
            info:
              title: Empty
              version: 1.0.0
            paths: {}
            components:
              schemas:
                Described:
                  allOf: [{type: object}, {type: object}]
            """);
    assertTrue(generatedFile(out, "Described.java").contains("if (!(o instanceof Described)) {"));
  }

  @Test
  @DisplayName("a list of references to a free-form object is declared as a list of maps, never a model")
  void aListOfFreeFormReferencesNamesNoModel() {
    final List<Executable> checks = new ArrayList<>();
    for (final String language : CODEGENS.keySet()) {
      final AbstractBetterCodegen codegen = codegen(language);
      final io.swagger.v3.oas.models.media.Schema<?> free =
          new io.swagger.v3.oas.models.media.ObjectSchema();
      codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
          new io.swagger.v3.oas.models.Components().addSchemas("Free", free)));
      final io.swagger.v3.oas.models.media.ArraySchema list =
          new io.swagger.v3.oas.models.media.ArraySchema();
      list.setItems(new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Free"));
      final String declared = codegen.getTypeDeclaration(list);
      checks.add(() -> assertFalse(declared.contains("MapString"), language + " " + declared));
    }
    assertAll(checks);
  }

  @Test
  @DisplayName("a format typed apart from its string takes no string literal as its default")
  void aTextThatIsNoValueOfItsFormatHasNoDefault() {
    final List<Executable> checks = new ArrayList<>();
    for (final List<String> row : List.of(
        List.of("csharp", "ipv6"), List.of("csharp", "uuid"), List.of("csharp", "byte"),
        List.of("python", "ipv6"), List.of("python", "time"),
        List.of("python", "byte"))) {
      final AbstractBetterCodegen codegen = codegen(row.get(0));
      codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI().components(
          new io.swagger.v3.oas.models.Components()));
      final io.swagger.v3.oas.models.media.StringSchema schema =
          new io.swagger.v3.oas.models.media.StringSchema();
      schema.setFormat(row.get(1));
      schema.setDefault("x");
      checks.add(() -> assertNull(codegen.toDefaultValue(schema), row.get(0) + " " + row.get(1)));
    }
    assertAll(checks);
  }

  @Test
  @DisplayName("only a parameter printed as a string takes an empty-text guard")
  void onlyAParameterPrintedAsAStringTakesAnEmptyTextGuard() {
    final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
    final List<Executable> checks = new ArrayList<>();
    for (final String type : List.of("string", "time.Duration", "netip.Addr", "decimal.Decimal")) {
      final org.openapitools.codegen.CodegenParameter parameter =
          new org.openapitools.codegen.CodegenParameter();
      parameter.isString = true;
      parameter.dataType = type;
      op.queryParams.add(parameter);
      checks.add(() -> assertEquals("string".equals(type),
          parameter.vendorExtensions.get("guardsEmpty"), type));
    }
    AbstractBetterCodegen.decideEmptyTextGuards(op);
    assertAll(checks);
  }

    /** The success union an operation id with a slash synthesises, its array and its object variant. */
    private static final String SLASH_OPERATION_ID_SPEC =
            """
                                                        openapi: 3.0.3
                                                        info: {title: Repro, version: '1'}
                                                        paths:
                                                          /stats:
                                                            get:
                                                              operationId: repos/getStats
                                                              responses:
                                                                '200': {description: ok, content: {application/json: {schema: {type: array, items: {$ref: '#/components/schemas/Item'}}}}}
                                                                '202': {description: acc, content: {application/json: {schema: {type: object}}}}
                                                        components:
                                                          schemas:
                                                            Item:
                                                              type: object
                                                              properties:
                                                                total: {type: integer}
                                                        """;

    /** A query parameter that is an enum reference with a default beside it. */
    private static final String ENUM_WITH_DEFAULT_PARAMETER_SPEC =
            """
                                                                 openapi: 3.0.3
                                                                 info: {title: Repro, version: '1'}
                                                                 paths:
                                                                   /tests:
                                                                     get:
                                                                       operationId: listTests
                                                                       parameters:
                                                                         - name: region
                                                                           in: query
                                                                           schema:
                                                                             allOf:
                                                                               - $ref: '#/components/schemas/observatory_region'
                                                                               - {default: us-central1, type: string}
                                                                       responses:
                                                                         '200': {description: ok}
                                                                 components:
                                                                   schemas:
                                                                     observatory_region:
                                                                       type: string
                                                                       enum: [asia-east1, us-central1]
                                                                 """;

    /** A path parameter that references a schema which only wraps a string alias. */
    private static final String ALIAS_OF_ALIAS_PARAMETER_SPEC =
            """
                                                              openapi: 3.0.3
                                                              info: {title: Repro, version: '1'}
                                                              paths:
                                                                /accounts/{account_id}:
                                                                  get:
                                                                    operationId: accountsDetails
                                                                    parameters:
                                                                      - name: account_id
                                                                        in: path
                                                                        required: true
                                                                        schema: {$ref: '#/components/schemas/account_identifier'}
                                                                    responses:
                                                                      '200': {description: ok}
                                                              components:
                                                                schemas:
                                                                  common_identifier: {type: string, maxLength: 32}
                                                                  account_identifier:
                                                                    description: Account identifier tag.
                                                                    allOf:
                                                                      - $ref: '#/components/schemas/common_identifier'
                                                              """;

  @Test
  @DisplayName("every SDK generates an operation whose id has a slash and whose 2xx responses differ")
  void everySdkGeneratesAnOperationIdWithASlashAndTwoSuccessSchemas(@TempDir final Path work)
      throws IOException {
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final String text =
          ProbeGenerator.generateText(
              generator, SLASH_OPERATION_ID_SPEC, Files.createDirectory(work.resolve(generator)));
      assertTrue(text.contains("ReposGetStatsResponse"), generator);
    }
  }

  @Test
  @DisplayName("every SDK generates a parameter that is an enum reference with a default beside it")
  void everySdkGeneratesAnEnumReferenceParameterWithADefault(@TempDir final Path work)
      throws IOException {
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final String text =
          ProbeGenerator.generateText(
              generator,
              ENUM_WITH_DEFAULT_PARAMETER_SPEC,
              Files.createDirectory(work.resolve(generator)));
      assertTrue(text.contains("ObservatoryRegion"), generator);
    }
  }

  @Test
  @DisplayName("every SDK prints a parameter that references an alias of an alias as the scalar it stands for")
  void everySdkPrintsAnAliasOfAnAliasParameterAsItsScalar(@TempDir final Path work)
      throws IOException {
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final String text =
          ProbeGenerator.generateText(
              generator,
              ALIAS_OF_ALIAS_PARAMETER_SPEC,
              Files.createDirectory(work.resolve(generator)));
      assertFalse(
          text.contains("AccountIdentifier"),
          generator + " " + text.substring(Math.max(0, text.indexOf("AccountIdentifier") - 80), Math.min(text.length(), text.indexOf("AccountIdentifier") + 80)));
    }
  }

    /** A request body whose media type carries a parameter with quotes, as in JSON:API extensions. */
    private static final String QUOTED_MEDIA_TYPE_PARAMETER_SPEC =
            """
                                                                 openapi: 3.0.3
                                                                 info: {title: Repro, version: '1'}
                                                                 paths:
                                                                   /atomic:
                                                                     post:
                                                                       operationId: postAtomic
                                                                       requestBody:
                                                                         content:
                                                                           'application/vnd.api+json;ext="https://jsonapi.org/ext/atomic"':
                                                                             schema: {type: object, properties: {name: {type: string}}}
                                                                       responses:
                                                                         '204': {description: Done}
                                                                 """;

  @Test
  @DisplayName("every SDK writes a request media type with a quoted parameter without HTML entities")
  void everySdkWritesAQuotedMediaTypeParameterWithoutHtmlEntities(@TempDir final Path work)
      throws IOException {
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      final String text =
          ProbeGenerator.generateText(
              generator,
              QUOTED_MEDIA_TYPE_PARAMETER_SPEC,
              Files.createDirectory(work.resolve(generator)));
      assertTrue(
          !"java-plus".equals(generator) || text.contains("application/vnd.api+json;ext="), generator);
      assertFalse(text.contains("ext&#x3D;"), generator);
      assertFalse(text.contains("&quot;https://jsonapi.org"), generator);
    }
  }

    /** A response with an integer header that has no format, inline and as a referenced header. */
    private static final String UNFORMATTED_INTEGER_HEADER_SPEC =
            """
                                                                openapi: 3.0.3
                                                                info: {title: Repro, version: '1'}
                                                                paths:
                                                                  /limits:
                                                                    get:
                                                                      operationId: getLimits
                                                                      responses:
                                                                        '200':
                                                                          description: ok
                                                                          headers:
                                                                            X-Plain: {schema: {type: integer}}
                                                                            X-Shared: {$ref: '#/components/headers/Limit'}
                                                                            X-Wide: {schema: {type: integer, format: int64}}
                                                                          content:
                                                                            application/json:
                                                                              schema: {type: string}
                                                                components:
                                                                  headers:
                                                                    Limit: {schema: {type: integer}}
                                                                """;

  @Test
  @DisplayName("a response header with an unformatted integer is a 32-bit integer and a declared int64 stays 64-bit")
  void anUnformattedIntegerResponseHeaderKeepsItsWidth(@TempDir final Path work) throws IOException {
    for (final String generator : ProbeGenerator.ALL_GENERATORS) {
      if (!generator.contains("kotlin")) {
        continue;
      }
      final String text = ProbeGenerator.generateText(generator, UNFORMATTED_INTEGER_HEADER_SPEC, work);
      assertAll(
          () -> assertTrue(text.contains("val xPlain: Int?"), "inline header"),
          () -> assertTrue(text.contains("val xShared: Int?"), "referenced header"),
          () -> assertTrue(text.contains("val xWide: Long?"), "int64 header"));
    }
  }


  @Test
  @DisplayName("a date-time inside a default is the elixir sigil in UTC and the struct with an offset")
  void aDateTimeElementDefaultComesFromTheDescriptor() {
    final AbstractBetterCodegen elixir = codegen("elixir");
    assertEquals(
        "~U[2024-01-02 03:04:05.120Z]",
        elixir.schemaDefaults().formatDateTimeDefault(java.time.OffsetDateTime.parse("2024-01-02T03:04:05.120999Z")));
    assertEquals(
        "%DateTime{year: 2024, month: 1, day: 2, hour: 3, minute: 4, second: 5, microsecond: {120000, 3},"
            + " time_zone: \"Etc/UTC\", zone_abbr: \"UTC\", utc_offset: 7200, std_offset: 0}",
        elixir.schemaDefaults().formatDateTimeDefault(java.time.OffsetDateTime.parse("2024-01-02T03:04:05.120999+02:00")));
  }

  @Test
  @DisplayName("a model inside a default is an elixir struct literal under the configured module")
  void aModelElementDefaultComesFromTheDescriptor() {
    final AbstractBetterCodegen elixir = codegen("elixir");
    elixir.additionalProperties().put("moduleName", "Acme");
    assertEquals(
        "%Acme.Models.Tag{id: 1, name: \"x\"}",
        elixir.schemaDefaults().formatModelDefault(
            "Tag",
            List.of(
                new io.github.mridang.codegen.generators.model.SchemaDefaults.ModelDefaultField("id", true, "1"),
                new io.github.mridang.codegen.generators.model.SchemaDefaults.ModelDefaultField("name", false, "\"x\""))));
    assertEquals("%Acme.Models.Tag{}", elixir.schemaDefaults().formatModelDefault("Tag", List.of()));
  }

  @Test
  @DisplayName("only an anyOf with a model variant takes the dart inclusive union default")
  void theInclusiveUnionDefaultNeedsAModelVariantInDart() {
    final BetterDartCodegen dart = new BetterDartCodegen();
    final Schema<Object> label = new Schema<>();
    label.type("object").addProperty("text", new Schema<>().type("string"));
    final Schema<Object> scalars = new Schema<>();
    scalars.setAnyOf(List.of(new Schema<>().type("string"), new Schema<>().type("integer")));
    final Schema<Object> mixed = new Schema<>();
    mixed.setAnyOf(List.of(new Schema<>().type("string"), new Schema<>().$ref("#/components/schemas/Label")));
    dart.setOpenAPI(
        new OpenAPI()
            .components(
                new io.swagger.v3.oas.models.Components()
                    .addSchemas("Label", label)
                    .addSchemas("Scalars", scalars)
                    .addSchemas("Mixed", mixed)));
    assertEquals(
        dart.schemaDefaults().formatUnionDefault("Scalars", 0, "String", "'high'", false),
        dart.schemaDefaults().formatUnionDefault("Scalars", 0, "String", "'high'", true));
    assertNotEquals(
        dart.schemaDefaults().formatUnionDefault("Mixed", 0, "String", "'high'", false),
        dart.schemaDefaults().formatUnionDefault("Mixed", 0, "String", "'high'", true));
  }



    @Test
    @DisplayName("a scheme with a metadata URL gets its literal and only the primary one is a test row")
    void metadataUrlIsRecordedOncePerScheme() {
        final AbstractBetterCodegen codegen = codegen("java");
        final Map<String, Object> primary = new java.util.HashMap<>(Map.of(
                "hasOAuth2MetadataUrl", true, "oauth2MetadataUrl", "https://x/\"a\"", "className", "A"));
        final Map<String, Object> secondary = new java.util.HashMap<>(primary);
        final Map<String, Object> none = new java.util.HashMap<>(Map.of("className", "B"));
        for (final Object[] call : new Object[][] {{primary, true}, {secondary, false}, {none, true}}) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> ctx = (Map<String, Object>) call[0];
            codegen.recordOAuth2MetadataUrl(ctx, (Boolean) call[1], text -> text.replace("\"", "'"),
                    c -> Map.of("className", c.get("className")));
        }
        assertEquals("https://x/'a'", primary.get("oauth2MetadataUrlLiteral"));
        assertEquals("https://x/'a'", secondary.get("oauth2MetadataUrlLiteral"));
        assertEquals(false, none.containsKey("oauth2MetadataUrlLiteral"));
        assertEquals(
                List.of(Map.of("className", "A", "oauth2MetadataUrlLiteral", "https://x/'a'")),
                codegen.additionalProperties().get("oauth2MetadataUrlSchemes"));
    }

    @Test
    @DisplayName("the names outside the models come from one object per generator")
    void theCodeNamesAreBuiltOncePerGenerator() {
        final AbstractBetterCodegen codegen = codegen("java");
        org.junit.jupiter.api.Assertions.assertSame(codegen.codeNames(), codegen.codeNames());
        org.junit.jupiter.api.Assertions.assertNotSame(codegen.codeNames(), codegen("java").codeNames());
    }

    @Test
    @DisplayName("the class names of the models are collected once per list and again when it grew")
    void theModelClassNamesAreCollectedOncePerList() {
        final AbstractBetterCodegen codegen = codegen("java");
        final List<ModelMap> models = new java.util.ArrayList<>(List.of(named("A"), named("B")));
        final java.util.Set<String> first = codegen.modelClassNames(models);
        assertEquals(java.util.Set.of("A", "B"), first);
        assertTrue(first == codegen.modelClassNames(models));
        models.add(named("C"));
        assertEquals(java.util.Set.of("A", "B", "C"), codegen.modelClassNames(models));
        assertEquals(java.util.Set.of("D"), codegen.modelClassNames(List.of(named("D"))));
        assertEquals(java.util.Set.of(), codegen.modelClassNames(null));
    }

    private static ModelMap named(String classname) {
        final CodegenModel model = new CodegenModel();
        model.classname = classname;
        final ModelMap map = new ModelMap();
        map.setModel(model);
        return map;
    }

    @Test
    @DisplayName("a side file gets documentation views without walking the error types of the document")
    void theErrorTypesAreNotWalkedForDocumentation() {
        final Map<String, Object> example = new java.util.HashMap<>(Map.of("value", "{}"));
        final Map<String, Object> error = new java.util.HashMap<>(Map.of("className", "NotFoundError", "value", "x"));
        final List<Map<String, Object>> errors = List.of(error);
        final Map<String, Object> context =
                new java.util.HashMap<>(Map.of("examples", List.of(example), "errorSchemas", errors));
        codegen("java").attachDocViews(context);
        assertTrue(example.containsKey("decidedDoc"));
        assertEquals(false, error.containsKey("decidedDoc"));
        assertTrue(context.get("errorSchemas") == errors);
    }

    @Test
    @DisplayName("a text is escaped as upstream escapes it, with and without a backslash")
    void textIsEscapedAsUpstreamEscapesIt() {
        final AbstractBetterCodegen codegen = codegen("java");
        final org.openapitools.codegen.DefaultCodegen upstream = new org.openapitools.codegen.DefaultCodegen() {
            @Override
            public String escapeUnsafeCharacters(String input) {
                return codegen.escapeUnsafeCharacters(input);
            }
        };
        for (final String text : List.of("", "plain", "say \"hi\"", "a\tb\nc\r\nd", "\b\f\u0000\u007f", "\u00e9 \u4e16",
                "\ud83d\ude00 and \ud83d alone", "a/b */ /* c", "back\\slash", "\\n \\/ \\u0041 \\\"", "it's <b>&amp;</b>")) {
            assertEquals(upstream.escapeText(text), codegen.escapeText(text));
            assertEquals(
                    upstream.escapeTextWhileAllowingNewLines(text), codegen.escapeTextWhileAllowingNewLines(text));
        }
        assertEquals(null, codegen.escapeText(null));
    }

    @Test
    void theUpstreamPropertyCacheIsStillThere() throws NoSuchFieldException {
        /* It is cleared by reflection, and a missing field is ignored there, so an upstream rename
           would silently bring back property names settled inside another model. */
        assertTrue(Map.class.isAssignableFrom(
                DefaultCodegen.class.getDeclaredField("schemaCodegenPropertyCache").getType()));
    }

  /**
   * A model that holds typed extra keys is typed while its model is built, which is not an operation: the
   * warning that an operation declares an inline schema with no model must not print for it (#836).
   */
  @Test
  void aModelWithTypedExtraKeysDoesNotWarnThatAnOperationDeclaresAnInlineSchema(@TempDir Path dir)
      throws IOException {
    final ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger)
        org.slf4j.LoggerFactory.getLogger(io.github.mridang.codegen.generators.operation.OperationTypes.class);
    final ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender =
        new ch.qos.logback.core.read.ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    final String thread = Thread.currentThread().getName();
    try {
      /* The logger is shared by the JVM, so another test that generates at the same time writes to it too. This
       * run stays on the thread of the test, and only what that thread logged is read. */
      io.github.mridang.codegen.generators.files.GenerationPool.serially(() -> {
        try {
          return ProbeGenerator.generateText("node-plus", """
          openapi: 3.0.3
          info: {title: Probe, version: 1.0.0}
          paths:
            /a:
              get:
                operationId: getA
                responses:
                  '204': {description: done}
          components:
            schemas:
              Tally:
                type: object
                properties:
                  label: {type: string}
                additionalProperties: {type: integer, format: int32}
          """, dir);
        } catch (IOException e) {
          throw new java.io.UncheckedIOException(e);
        }
      });
    } finally {
      logger.detachAppender(appender);
    }
    assertEquals(List.of(), appender.list.stream()
        .filter(event -> event.getThreadName().equals(thread))
        .map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
        .filter(message -> message.contains("declares no model"))
        .toList());
  }

    private static final String PATCHED = """
            openapi: 3.1.0
            info: {title: Small, version: 1.0.0}
            paths:
              /things:
                post:
                  operationId: addThing
                  requestBody:
                    content: {application/json: {schema: {$ref: '#/components/schemas/Thing'}}}
                  responses: {'204': {description: Added}}
                patch:
                  operationId: editThing
                  requestBody:
                    content: {application/json: {schema: {$ref: '#/components/schemas/Edit'}}}
                  responses: {'204': {description: Edited}}
            components:
              schemas:
                Thing:
                  type: object
                  properties: {title: {type: [string, 'null']}}
                Edit:
                  type: object
                  properties: {title: {type: [string, 'null']}}
                PatchValue:
                  type: object
                  properties: {title: {type: string}}
            """;

    /** The text of every generated file whose name holds the word, whatever the language's file casing. */
    private static String filesNamed(final Map<String, byte[]> files, final String word) {
        final StringBuilder out = new StringBuilder();
        files.forEach((path, bytes) -> {
            final String name = path.substring(path.lastIndexOf('/') + 1).replace("_", "").replace("-", "");
            if (name.toLowerCase(java.util.Locale.ROOT).startsWith(word + ".") && !path.endsWith(".rbs")) {
                out.append(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
            }
        });
        return out.toString();
    }

    /** What the model of a PATCH body holds in each language only when its properties have three states (D460). */
    private static final Map<String, String> THREE_STATE_MARKS = Map.ofEntries(
            Map.entry("csharp", "PatchValue<string?> Title"),
            Map.entry("dart", "PatchValue<String> title"),
            Map.entry("elixir", "PatchValue.absent()"),
            Map.entry("go", "Nullable[string]"),
            Map.entry("java", "PatchValue<String> title"),
            Map.entry("kotlin", "PatchValue<String>"),
            Map.entry("node", "=== null) !=="),
            Map.entry("php", "PatchValue::Absent"),
            Map.entry("python", "in self.model_fields_set"),
            Map.entry("ruby", "THREE_STATE"),
            Map.entry("rust", "Option<Option<String>>"),
            Map.entry("swift", "PatchValue<String>"));

    @Test
    @DisplayName("threeStateOptional gives only the properties of a PATCH body three states, in every language")
    void threeStatesAreThoseOfAPatchBodyOnly() {
        THREE_STATE_MARKS.forEach((language, mark) -> {
            final Map<String, byte[]> files = io.github.mridang.codegen.InMemoryGenerator.generate(
                    PATCHED, language, Map.of("threeStateOptional", "true"));
            assertTrue(filesNamed(files, "edit").contains(mark), language + ": " + filesNamed(files, "edit"));
            assertFalse(filesNamed(files, "thing").contains(mark), language);
        });
    }

    @Test
    @DisplayName("without threeStateOptional a PATCH body is like any other and a schema may be named PatchValue")
    void noStateIsAddedByDefault() {
        THREE_STATE_MARKS.forEach((language, mark) -> {
            final Map<String, byte[]> files =
                    io.github.mridang.codegen.InMemoryGenerator.generate(PATCHED, language, Map.of());
            assertFalse(filesNamed(files, "edit").contains(mark), language + ": " + filesNamed(files, "edit"));
            assertFalse(filesNamed(files, "patchvalue").isEmpty(), language);
        });
    }
}

package io.github.mridang.codegen.generators.ruby;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

@SuppressWarnings("NullAway")
class RubySupportValuesTest {

    private static final DocText DOC = new DocText(RubyModelDescriptor.DESCRIPTOR);
    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static Map<String, Object> put(final Map<String, Object> properties) {
        final Map<String, Object> data = new HashMap<>();
        new RubySupportValues(DOC, data, properties::get).put();
        return data;
    }

    @Test
    void listedAuthorsReplaceTheFallback() {
        final Map<String, Object> data = put(Map.of("hasAuthorList", true,
                "authorList", List.of(Map.of("name", "A"), Map.of("name", "B"))));
        assertEquals(List.of(Map.of("name", "A", "separator", ", "), Map.of("name", "B", "separator", "")),
                data.get("rubyAuthors"));
        assertEquals(NO, data.get("rubyFallbackAuthors"));
    }

    @Test
    void theFallbackAuthorIsTheContactOrTheApplication() {
        assertEquals(List.of("Ann"), put(Map.of("infoContactName", "Ann")).get("rubyFallbackAuthors"));
        assertEquals(List.of("Shop"), put(Map.of("appNameBase", "Shop")).get("rubyFallbackAuthors"));
    }

    @Test
    void theLicenseIsItsIdOrNonstandard() {
        assertEquals("MIT", put(Map.of("licenseIsSpdx", true, "licenseId", "MIT")).get("rubyLicense"));
        assertEquals("Nonstandard", put(Map.of()).get("rubyLicense"));
    }

    @Test
    void anAddressIsWrittenFromItsLiteral() {
        final Map<String, Object> data = put(Map.of("homepageUrl", "https://x", "homepageUrlLiteral", "lit"));
        assertEquals(List.of("lit"), data.get("rubyHomepages"));
        assertEquals(List.of(), data.get("rubyRepositories"));
    }

    @Test
    void theDescriptionIsQuotedOrStock() {
        assertEquals(List.of("it\\'s"), put(Map.of("appDescription", "it's")).get("rubyDescriptionLines"));
        assertEquals(List.of("it\\'s"), put(Map.of("appDescription", "it\\'s")).get("rubyDescriptionLines"));
        assertEquals("Pet\\'s & <Co> Ruby Gem", put(Map.of("appNameBase", "Pet's & <Co>")).get("rubySummary"));
        assertEquals(List.of("Shop Ruby Gem"), put(Map.of("appNameBase", "Shop")).get("rubyDescriptionLines"));
        assertEquals(List.of("Pet\\'s & Co Ruby Gem"),
                put(Map.of("appNameBase", "Pet's & Co")).get("rubyDescriptionLines"));
    }

    @Test
    void thePasswordFlowLoadsTheAuthMethodOnlyWithoutClientCredentials() {
        assertEquals(YES, put(Map.of("hasOAuth2Password", true)).get("rubyPasswordOnlyBlocks"));
        assertEquals(NO, put(Map.of("hasOAuth2Password", true, "hasOAuth2ClientCredentials", true))
                .get("rubyPasswordOnlyBlocks"));
    }

    @Test
    void eachApiViewCarriesItsRequireFileAndItsClientPropertyName() {
        final Map<String, Object> data = put(Map.of("apiInfo", Map.of("apis", List.of(Map.of(
                "classFilename", "pet_api",
                "operations", Map.of("classname", "PetApi", "apiInterfaceName", "_PetApiInterface",
                        "clientPropertyName", "pets"))))));
        assertEquals(List.of("pet_api"), data.get("rubyApiFiles"));
        assertEquals(List.of(Map.of("classname", "PetApi", "apiInterfaceName", "_PetApiInterface",
                "clientPropertyName", "pets")), data.get("rubyApis"));
    }

    @Test
    void modelsWithoutATupleViewAreLoadedLast() {
        final CodegenModel model = new CodegenModel();
        model.classFilename = "pet";
        final Map<String, Object> data = put(Map.of("models", List.of(Map.of("model", model))));
        assertEquals(List.of("pet"), data.get("rubyModelFiles"));
        assertEquals(List.of(), data.get("rubyTupleModelFiles"));
    }

    @Test
    void tupleModelsAreLoadedFirst() {
        final io.swagger.v3.oas.models.media.ObjectSchema tuple = new io.swagger.v3.oas.models.media.ObjectSchema();
        tuple.addProperty("x", new io.swagger.v3.oas.models.media.StringSchema());
        tuple.addExtension(io.github.mridang.codegen.rules.NormalizePrefixItemsRule.X_TUPLE, true);
        final CodegenModel model = new CodegenModel();
        model.classFilename = "point";
        model.vendorExtensions.put("decided", io.github.mridang.codegen.generators.model.SharedModelGenerator
                .generate(Map.of("Point", tuple), io.github.mridang.codegen.generators.helpers.ModelFixtures.javaWithoutCapabilities())
                .models().get(io.github.mridang.codegen.generators.model.ModelId.of("Point")));
        final Map<String, Object> data = put(Map.of("models", List.of(Map.of("model", model))));
        assertEquals(List.of("point"), data.get("rubyTupleModelFiles"));
        assertEquals(List.of(), data.get("rubyModelFiles"));
    }

    @Test
    void aServerWithoutOptionalPartsOpensTheEmptyBranches() {
        final Map<?, ?> row = (Map<?, ?>) ((List<?>) put(Map.of("serverConfigs",
                List.of(Map.of("serverIndex", 0, "serverUrl", "https://x")))).get("rubyServers")).get(0);
        assertEquals("nil", row.get("descriptionLiteral"));
        assertEquals("nil", row.get("nameLiteral"));
        assertEquals("{}", row.get("emptyVariables"));
        assertEquals(NO, row.get("variableBlocks"));
    }

    @Test
    void aServerVariableCarriesItsAllowedValues() {
        final Map<?, ?> row = (Map<?, ?>) ((List<?>) put(Map.of("serverConfigs", List.of(Map.of(
                "serverIndex", 0, "hasVariables", true, "serverVariables", List.of(Map.of(
                        "varName", "env", "varDefault", "a", "hasEnumValues", true,
                        "varEnumValues", List.of("a", "b"))))))).get("rubyServers")).get(0);
        final Map<?, ?> block = (Map<?, ?>) ((List<?>) row.get("variableBlocks")).get(0);
        final Map<?, ?> variable = (Map<?, ?>) ((List<?>) block.get("variables")).get(0);
        assertEquals("%w[a b]", variable.get("enumLiteral"));
        assertEquals("", variable.get("separator"));
        assertEquals("", row.get("emptyVariables"));
    }

    @Test
    void aWordAWordArrayCannotHoldIsWrittenAsAQuotedString() {
        assertEquals("%w[eu-1 us.2]", RubySupportValues.wordArray(List.of("eu-1", "us.2")));
        assertEquals("%w[o'neil a&b]", RubySupportValues.wordArray(List.of("o'neil", "a&b")));
        assertEquals("['a b', 'c]', 'it\\'s', '']", RubySupportValues.wordArray(List.of("a b", "c]", "it's", "")));
    }

    @Test
    void aDescribedServerIsASingleQuotedLiteral() {
        final Map<?, ?> row = (Map<?, ?>) ((List<?>) put(Map.of("serverConfigs", List.of(Map.of(
                "serverIndex", 0, "serverUrl", "https://x", "serverDescription", "it's", "serverName", "main"))))
                .get("rubyServers")).get(0);
        assertEquals("'it\\'s'", row.get("descriptionLiteral"));
        assertEquals("'main'", row.get("nameLiteral"));
    }

    @Test
    void theInitializeSignatureNamesEachSchemeArgument() {
        assertEquals("?Auth::Authenticator?, ?TransportOptions?, ?key: Auth::Authenticator?, ?call_hook: _CallHook?, ?clock: untyped",
                put(Map.of("hasClientSchemes", true, "clientSchemes", List.of(Map.of("argName", "key", "schemeId", "k"))))
                        .get("rubyInitializeParams"));
        assertEquals("Auth::Authenticator, ?TransportOptions?, ?call_hook: _CallHook?, ?clock: untyped",
                put(Map.of()).get("rubyInitializeParams"));
    }

    @Test
    void clientSchemesCarryTheirSpellings() {
        final Map<String, Object> data = put(Map.of("hasClientSchemes", true,
                "clientSchemes", List.of(Map.of("argName", "key", "schemeId", "o'k"))));
        assertEquals(YES, data.get("rubySchemeClientBlocks"));
        assertEquals(List.of(Map.of("argName", "key", "idLine", DOC.line("o'k"), "quotedId", "o\\'k",
                "separator", "")), data.get("rubyClientSchemes"));
    }

    @Test
    void aValidationCheckOpensTheBlockOfItsKindAndEscapesItsMessage() {
        final Map<String, Object> check = new HashMap<>(Map.of("isMaximum", true, "message", "it's"));
        RubySupportValues.putCheck(check);
        assertEquals(YES, check.get("rubyMaximumBlocks"));
        assertEquals(NO, check.get("rubyMinimumBlocks"));
        assertEquals("it\\'s", check.get("rubyMessage"));
    }
}

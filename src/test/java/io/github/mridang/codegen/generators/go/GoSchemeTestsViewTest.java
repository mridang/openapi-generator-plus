package io.github.mridang.codegen.generators.go;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoSchemeTestsViewTest {

  private static GoSchemeTestsView view(Map<String, Object> data) {
    return new GoSchemeTestsView(data, text -> "'" + text + "'");
  }

  private static Map<String, Object> row(Map<String, Object> scheme) {
    return view(Map.of("schemeAuthTests", List.of(scheme))).schemes().get(0);
  }

  @Test
  void theImportsFollowTheKindsOfScheme() {
    final GoSchemeTestsView view = view(Map.of("hasSchemeBasic", true, "hasSchemeOAuth", false));
    assertThat(view.basic()).hasSize(1);
    assertThat(view.oauthImportLines()).isEmpty();
    assertThat(view.bearerImportLines()).isEmpty();
    assertThat(view(Map.of("hasSchemeOAuth", true)).oauthImportLines()).containsExactly(true);
    assertThat(view(Map.of("hasSchemeBearer", true)).bearerImportLines()).containsExactly(true);
    assertThat(view.apiKey()).isEmpty();
  }

  @Test
  void thereIsAGroupOnlyWhenThereAreSchemes() {
    assertThat(view(Map.of()).groups()).isEmpty();
    assertThat(view(Map.of("schemeAuthTests", List.of(Map.of()))).groups()).hasSize(1);
  }

  @Test
  void theBearerBehaviourIdIsTheFirstOrTheLaterOne() {
    assertThat(row(Map.of("firstBearer", true)).get("bearerBhv")).isEqualTo("// bhv: auth004");
    assertThat(row(Map.of("isBearer", true)).get("bearerBhv")).isEqualTo("// bhv: langgo116");
  }

  @Test
  void aFlagSelectsItsBlock() {
    final String[][] rows = {
      {"isBasic", "basics"},
      {"isBearer", "bearers"},
      {"isApiKey", "apiKeys"},
      {"isOAuth", "oauths"},
      {"firstBasic", "firstBasics"},
      {"firstBearer", "firstBearers"},
      {"firstApiKey", "firstApiKeys"},
      {"firstEnvScheme", "firstEnvSchemes"},
      {"isBearer", "laterBearers"},
      {"isApiKey", "laterApiKeys"},
    };
    for (final String[] entry : rows) {
      final String flag = entry[0];
      final String block = entry[1];
      assertThat(row(Map.of(flag, true)).get(block)).isEqualTo(List.of(true));
      assertThat(row(Map.of(flag, false)).get(block)).isEqualTo(List.of());
    }
  }

  @Test
  void aFlagSuppressesItsSubtest() {
    final String[][] rows = {
      {"firstBasic", "neitherFirstBasicNorFirstEnv"},
      {"firstEnvScheme", "neitherFirstBasicNorFirstEnv"},
      {"firstBasic", "unnamedFailures"},
      {"firstBearer", "unnamedFailures"},
      {"failsNamingId", "unnamedFailures"},
      {"failsId", "unidentifiedFailures"},
    };
    for (final String[] entry : rows) {
      final String flag = entry[0];
      final String block = entry[1];
      assertThat(row(Map.of()).get(block)).isEqualTo(List.of(true));
      assertThat(row(Map.of(flag, flag.endsWith("Id") ? "id1" : (Object) true)).get(block)).isEqualTo(List.of());
    }
  }

  @Test
  void aSchemeIsRunInTheGroupOfEachKindOnlyWhenItIsNotTheFirstOfItsKind() {
    assertThat(row(Map.of("className", "Basic")).get("kindPreferenceRunLines"))
        .isEqualTo(List.of("t.Run(\"Basic\", schemeBasicPrefersTheArguments)"));
    assertThat(row(Map.of("className", "Basic", "firstBasic", true)).get("kindPreferenceRunLines"))
        .isEqualTo(List.of());
    assertThat(row(Map.of("className", "Bearer", "firstBearer", true)).get("kindPreferenceRunLines"))
        .isEqualTo(List.of());
    assertThat(row(Map.of("className", "Key", "firstApiKey", true)).get("kindPreferenceRunLines"))
        .isEqualTo(List.of());
  }

  @Test
  void aSchemeIsRunInTheEnvironmentGroupOnlyWhenItIsNotTheFirstEnvironmentScheme() {
    assertThat(row(Map.of("className", "Key")).get("envPreferenceRunLines"))
        .isEqualTo(List.of("t.Run(\"Key\", schemeKeyPrefersTheArguments)"));
    assertThat(row(Map.of("className", "Key", "firstEnvScheme", true)).get("envPreferenceRunLines"))
        .isEqualTo(List.of());
  }

  @Test
  void aSchemeFailsInTheModeGroupOnlyWhenItIsNotTheFirstBearer() {
    assertThat(row(Map.of("className", "Bearer")).get("modeFailureRunLines"))
        .isEqualTo(List.of("t.Run(\"Bearer\", schemeBearerFailsByMode)"));
    assertThat(row(Map.of("className", "Bearer", "firstBearer", true)).get("modeFailureRunLines"))
        .isEqualTo(List.of());
  }

  @Test
  void aFirstSchemeIsNotALaterOne() {
    assertThat(row(Map.of("isBearer", true, "firstBearer", true)).get("laterBearers")).isEqualTo(List.of());
    assertThat(row(Map.of("isApiKey", true, "firstApiKey", true)).get("laterApiKeys")).isEqualTo(List.of());
  }

  @Test
  void theBehaviourIdsAreListedWhenPresent() {
    final Map<String, Object> row = row(Map.of("failsId", "auth1", "failsNamingId", "auth2"));
    assertThat(row.get("failsIds")).isEqualTo(List.of("auth1"));
    assertThat(row.get("failsNamingIds")).isEqualTo(List.of("auth2"));
    assertThat(row(Map.of()).get("failsIds")).isEqualTo(List.of());
  }

  @Test
  void theMetadataUrlIsQuoted() {
    assertThat(row(Map.of("metadataUrlTest", true, "oauth2MetadataUrl", "u")).get("metadataUrls"))
        .isEqualTo(List.of("'u'"));
    assertThat(row(Map.of("metadataUrlTest", false)).get("metadataUrls")).isEqualTo(List.of());
  }

  @Test
  void theVariablesAreSeparatedByCommas() {
    assertThat(row(Map.of("envVars",
        List.of(Map.of("envName", "A", "field", "a"), Map.of("envName", "B", "field", "b")))).get("variables"))
        .isEqualTo(List.of(
            Map.of("envName", "A", "field", "a", "separator", ", "),
            Map.of("envName", "B", "field", "b", "separator", "")));
  }

  @Test
  void theArgumentsAfterTheHostAreBlankOrSampleValuesForEachVariable() {
    final Map<String, Object> row = row(Map.of("envVars",
        List.of(Map.of("envName", "A", "field", "a"), Map.of("envName", "B", "field", "b"))));
    assertThat(row.get("blankArguments")).isEqualTo(", \"\", \"\"");
    assertThat(row.get("explicitArguments")).isEqualTo(", schemeArgValue(\"a\"), schemeArgValue(\"b\")");
  }

  @Test
  void aSchemeWithoutVariablesTakesNoArgumentsAfterTheHost() {
    final Map<String, Object> row = row(Map.of());
    assertThat(row.get("blankArguments")).isEqualTo("");
    assertThat(row.get("explicitArguments")).isEqualTo("");
  }
}

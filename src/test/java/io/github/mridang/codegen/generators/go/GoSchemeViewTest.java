package io.github.mridang.codegen.generators.go;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoSchemeViewTest {

  private static GoSchemeView view(Map<String, Object> context) {
    return new GoSchemeView(context, text -> "'" + text + "'");
  }

  @Test
  void deprecationAndMetadataFollowTheScheme() {
    assertThat(view(Map.of("schemeDeprecated", true)).deprecationLines()).containsExactly(true);
    assertThat(view(Map.of("schemeDeprecated", false)).deprecationLines()).isEmpty();
    assertThat(view(Map.of("hasOAuth2MetadataUrl", true, "oauth2MetadataUrl", "u")).metadataUrls())
        .containsExactly("'u'");
    assertThat(view(Map.of("hasOAuth2MetadataUrl", false)).metadataUrls()).isEmpty();
  }

  @Test
  void theConstructorIsFallibleOrNot() {
    assertThat(view(Map.of("fallible", true)).fallibleCommentLines()).containsExactly(true);
    assertThat(view(Map.of("fallible", true)).fallibleConstructorLines()).containsExactly(true);
    assertThat(view(Map.of("fallible", true)).infallibleConstructorLines()).isEmpty();
    assertThat(view(Map.of("fallible", false)).fallibleCommentLines()).isEmpty();
    assertThat(view(Map.of("fallible", false)).fallibleConstructorLines()).isEmpty();
    assertThat(view(Map.of("fallible", false)).infallibleConstructorLines()).containsExactly(true);
    assertThat(view(Map.of("hasEnvVars", true)).errVarLines()).containsExactly(true);
    assertThat(view(Map.of("hasEnvVars", false)).errVarLines()).isEmpty();
    assertThat(view(Map.of("isBearer", true)).bearers()).isTrue();
    assertThat(view(Map.of("isBearer", false)).bearers()).isFalse();
  }

  @Test
  void theMissingCredentialTestNamesTheBearerErrorOnlyForBearerSchemes() {
    assertThat(view(Map.of("isBearer", true)).bearerErrorText()).isEqualTo(" and ErrInvalidBearerToken");
    assertThat(view(Map.of()).bearerErrorText()).isEmpty();
  }

  @Test
  void parametersAndArgumentsAreSeparatedByCommas() {
    final GoSchemeView view = view(Map.of(
        "constructorParams", List.of(Map.of("name", "a", "type", "string"), Map.of("name", "b", "type", "string")),
        "superArgs", List.of("x", "y")));
    assertThat(view.parameters()).containsExactly(
        Map.of("name", "a", "type", "string", "separator", ", "),
        Map.of("name", "b", "type", "string", "separator", ""));
    assertThat(view.superArguments()).containsExactly(
        Map.of("argument", "x", "separator", ", "), Map.of("argument", "y", "separator", ""));
  }

  @Test
  void onlyParametersWithAVariableAreResolved() {
    final List<Map<String, String>> params = List.of(Map.of("name", "a", "envName", "A"), Map.of("name", "b"));
    assertThat(view(Map.of("constructorParams", params, "isBearer", true)).resolvedParameters())
        .containsExactly(Map.of("name", "a", "envName", "A",
            "bearerFailures", List.of(true), "plainFailures", List.of()));
    assertThat(view(Map.of("constructorParams", params, "isBearer", false)).resolvedParameters())
        .containsExactly(Map.of("name", "a", "envName", "A",
            "bearerFailures", List.of(), "plainFailures", List.of(true)));
  }
}

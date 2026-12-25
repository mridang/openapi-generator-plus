package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class GoParameterViewTest {

  private static final List<Boolean> ON = List.of(true);
  private static final List<Boolean> OFF = List.of();

  private final CodegenParameter p = new CodegenParameter();

  private GoParameterView view() {
    p.paramName = "x";
    p.baseName = "x";
    p.vendorExtensions.put("decided", DecidedParameter.of(p, "string", "getX", false));
    return new GoParameterView(p);
  }

  @Test
  void theAllowReservedWrappersAreEmptyUnlessTheParameterKeepsReservedCharacters() {
    assertEquals("", view().pathOpen());
    assertEquals("", view().pathClose());
    assertEquals("", view().formOpen());
    assertEquals("", view().formClose());
  }

  @Test
  void aPathValueKeepingReservedCharactersIsWrappedInTheAllowReservedCall() {
    p.paramName = "x";
    p.baseName = "x";
    p.isPathParam = true;
    p.vendorExtensions.put("allowReserved", true);
    p.vendorExtensions.put("decided", DecidedParameter.of(p, "string", "getX", true));
    final GoParameterView view = new GoParameterView(p);
    assertEquals("allowReservedInPath(", view.pathOpen());
    assertEquals(")", view.pathClose());
    assertEquals("", view.formOpen());
    assertEquals("", view.formClose());
  }

  @Test
  void aFormFieldKeepingReservedCharactersIsWrappedInTheMaybeAllowReservedCall() {
    p.paramName = "x";
    p.baseName = "x";
    p.isFormParam = true;
    p.vendorExtensions.put("allowReserved", true);
    p.vendorExtensions.put("decided", DecidedParameter.of(p, "string", "getX", false));
    final GoParameterView view = new GoParameterView(p);
    assertEquals("maybeAllowReserved(", view.formOpen());
    assertEquals(", true)", view.formClose());
    assertEquals("", view.pathOpen());
    assertEquals("", view.pathClose());
  }

  @Test
  void aDeepObjectNeedsANilCheckOnlyWhenItsValueMayBeAbsent() {
    p.required = true;
    p.isNullable = false;
    p.nameInPascalCase = "Limit";
    assertEquals("", view().nilGuard());
    p.required = false;
    assertEquals("if options != nil && options.Limit != nil ", view().nilGuard());
  }

  @Test
  void aValueIsEitherContentOrStyled() {
    assertEquals(OFF, view().when().getOrDefault("contentValuesFlag", java.util.List.of()));
    assertEquals(ON, view().when().getOrDefault("styledValuesFlag", java.util.List.of()));
    p.vendorExtensions.put("goContent", true);
    assertEquals(ON, view().when().getOrDefault("contentValuesFlag", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("styledValuesFlag", java.util.List.of()));
  }

  @Test
  void aPathValueIsADateOrStyledUnlessItIsContent() {
    assertEquals(ON, view().when().getOrDefault("styledPathsFlag", java.util.List.of()));
    p.isDate = true;
    assertEquals(ON, view().when().getOrDefault("datePaths", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("styledPathsFlag", java.util.List.of()));
    p.vendorExtensions.put("goContent", true);
    assertEquals(OFF, view().when().getOrDefault("datePaths", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("styledPathsFlag", java.util.List.of()));
  }

  @Test
  void theJoiningIsPrintedOnlyWhenDeclared() {
    assertEquals(List.of(), view().collectionFormats());
    p.collectionFormat = "csv";
    assertEquals(List.of("csv"), view().collectionFormats());
  }

  @Test
  void onlyAValueThatMayBeAbsentIsTested() {
    p.required = true;
  }

  @Test
  void requiredAndOptionalSplitContentAndStyledValues() {
    assertEquals(ON, view().when().getOrDefault("optionalStyledValues", java.util.List.of()));
    assertEquals(ON, view().when().getOrDefault("optionalValues", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("requiredStyledValues", java.util.List.of()));
    p.required = true;
    assertEquals(ON, view().when().getOrDefault("requiredStyledValues", java.util.List.of()));
    assertEquals(ON, view().when().getOrDefault("requiredValues", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("requiredContentValues", java.util.List.of()));
    p.vendorExtensions.put("goContent", true);
    assertEquals(ON, view().when().getOrDefault("requiredContentValues", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("requiredStyledValues", java.util.List.of()));
    p.required = false;
    assertEquals(ON, view().when().getOrDefault("optionalContentValues", java.util.List.of()));
    assertEquals(OFF, view().when().getOrDefault("optionalStyledValues", java.util.List.of()));
  }

  @Test
  void theQueryBlocksFollowTheSharedDecision() {
    p.isQueryParam = true;
    final GoParameterView view = view();
    final DecidedParameter decided = (DecidedParameter) java.util.Objects.requireNonNull(p.vendorExtensions.get("decided"));
    assertEquals(decided.queryStyled() ? ON : OFF, view.when().getOrDefault("optionalStyledQueries", java.util.List.of()));
    assertEquals(OFF, view.when().getOrDefault("requiredStyledQueries", java.util.List.of()));
  }

  @Test
  void aCookieIsPairsOrOneValue() {
    assertEquals(OFF, view().cookiePairLines());
    assertEquals(ON, view().cookieValueLines());
    p.vendorExtensions.put("cookieStyle", true);
    assertEquals(ON, view().cookiePairLines());
    assertEquals(OFF, view().cookieValueLines());
  }

  @Test
  void formFieldsSplitByPresenceStyleAndFile() {
    final GoParameterView optional = view();
    final boolean styled = ((DecidedParameter) java.util.Objects.requireNonNull(p.vendorExtensions.get("decided"))).formStyled();
    assertEquals(ON, optional.when().getOrDefault("optionalValueFields", java.util.List.of()));
    assertEquals(OFF, optional.when().getOrDefault("optionalFileFields", java.util.List.of()));
    assertEquals(OFF, optional.requiredPlainFieldLines());
    assertEquals(styled ? OFF : ON, optional.formPlainFieldLines());
    assertEquals(styled ? ON : OFF, optional.formStyledFieldLines());
    p.isFile = true;
    assertEquals(ON, view().when().getOrDefault("optionalFileFields", java.util.List.of()));
    assertEquals(ON, view().fileBodyLines());
    p.required = true;
    assertEquals(styled ? ON : OFF, view().when().getOrDefault("requiredStyledFields", java.util.List.of()));
    assertEquals(styled ? OFF : ON, view().requiredPlainFieldLines());
  }

  @Test
  void aFormFieldWithoutAnEncodingWritesItsValueBare() {
    assertEquals("", view().encodedOpen());
    assertEquals("", view().encodedClose());
  }

  @Test
  void anEncodedFormFieldWritesItsMediaTypeWhenItDeclaresNoHeaders() {
    p.isFormParam = true;
    p.vendorExtensions.put("partEncoded", true);
    p.vendorExtensions.put("partContentType", "image/png");
    assertEquals("newEncodedPart(", view().encodedOpen());
    assertEquals(", \"image/png\")", view().encodedClose());
  }

  @Test
  void anEncodedFormFieldWritesEachFixedHeaderInOrder() {
    p.isFormParam = true;
    p.vendorExtensions.put("partEncoded", true);
    p.vendorExtensions.put("partContentType", "image/png");
    p.vendorExtensions.put("partHeaders", List.of(
        java.util.Map.of("name", "X-A", "value", "1"), java.util.Map.of("name", "X-B", "value", "2")));
    assertEquals("newEncodedPart(", view().encodedOpen());
    assertEquals(", \"image/png\", [2]string{\"X-A\", \"1\"}, [2]string{\"X-B\", \"2\"})", view().encodedClose());
  }

  @Test
  void aNestedEncodedFormFieldWrapsItsPartInTheNestingCall() {
    p.isFormParam = true;
    p.vendorExtensions.put("partEncoded", true);
    p.vendorExtensions.put("partContentType", "image/png");
    p.vendorExtensions.put(PositionalParts.NESTED, java.util.Map.of());
    assertEquals("withNestedEncoding(newEncodedPart(", view().encodedOpen());
    assertEquals(", \"image/png\"), &nestedEncoding{named: map[string]partEncoding{}, prefix: []partEncoding{}, "
        + "item: nil})", view().encodedClose());
  }
}

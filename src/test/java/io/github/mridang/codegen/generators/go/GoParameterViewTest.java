package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedParameter;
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
  void aValueIsEitherContentOrStyled() {
    assertEquals(OFF, view().contentValues());
    assertEquals(ON, view().styledValues());
    p.vendorExtensions.put("goContent", true);
    assertEquals(ON, view().contentValues());
    assertEquals(OFF, view().styledValues());
  }

  @Test
  void aPathValueIsADateOrStyledUnlessItIsContent() {
    assertEquals(ON, view().styledPaths());
    p.isDate = true;
    assertEquals(ON, view().datePaths());
    assertEquals(OFF, view().styledPaths());
    p.vendorExtensions.put("goContent", true);
    assertEquals(OFF, view().datePaths());
    assertEquals(OFF, view().styledPaths());
  }

  @Test
  void theJoiningIsPrintedOnlyWhenDeclared() {
    assertEquals(List.of(), view().collectionFormats());
    p.collectionFormat = "csv";
    assertEquals(List.of("csv"), view().collectionFormats());
  }

  @Test
  void onlyAValueThatMayBeAbsentIsTested() {
    assertEquals(ON, view().presenceTests());
    p.required = true;
    assertEquals(OFF, view().presenceTests());
  }

  @Test
  void requiredAndOptionalSplitContentAndStyledValues() {
    assertEquals(ON, view().optionalStyledValues());
    assertEquals(ON, view().optionalValues());
    assertEquals(OFF, view().requiredStyledValues());
    p.required = true;
    assertEquals(ON, view().requiredStyledValues());
    assertEquals(ON, view().requiredValues());
    assertEquals(OFF, view().requiredContentValues());
    p.vendorExtensions.put("goContent", true);
    assertEquals(ON, view().requiredContentValues());
    assertEquals(OFF, view().requiredStyledValues());
    p.required = false;
    assertEquals(ON, view().optionalContentValues());
    assertEquals(OFF, view().optionalStyledValues());
  }

  @Test
  void theQueryBlocksFollowTheSharedDecision() {
    p.isQueryParam = true;
    final GoParameterView view = view();
    final DecidedParameter decided = (DecidedParameter) java.util.Objects.requireNonNull(p.vendorExtensions.get("decided"));
    assertEquals(decided.queryStyledAllowEmpty() ? ON : OFF, view.allowEmptyQueries());
    assertEquals(decided.queryDeepObject() ? ON : OFF, view.deepObjectQueries());
    assertEquals(decided.queryContent() ? ON : OFF, view.contentQueries());
    assertEquals(decided.queryRequiredNullable() ? ON : OFF, view.requiredNullableQueries());
    assertEquals(decided.queryStyled() ? ON : OFF, view.optionalStyledQueries());
    assertEquals(OFF, view.requiredStyledQueries());
  }

  @Test
  void aCookieIsPairsOrOneValue() {
    final GoParameterView view = view();
    final boolean pairs = ((DecidedParameter) java.util.Objects.requireNonNull(p.vendorExtensions.get("decided"))).cookieStyle();
    assertEquals(pairs ? ON : OFF, view.cookiePairs());
    assertEquals(pairs ? OFF : ON, view.cookieValues());
  }

  @Test
  void formFieldsSplitByPresenceStyleAndFile() {
    final GoParameterView optional = view();
    final boolean styled = ((DecidedParameter) java.util.Objects.requireNonNull(p.vendorExtensions.get("decided"))).formStyled();
    assertEquals(styled ? ON : OFF, optional.styledFields());
    assertEquals(styled ? OFF : ON, optional.plainFields());
    assertEquals(ON, optional.optionalValueFields());
    assertEquals(OFF, optional.optionalFileFields());
    assertEquals(OFF, optional.requiredPlainFields());
    p.isFile = true;
    assertEquals(ON, view().optionalFileFields());
    assertEquals(ON, view().files());
    p.required = true;
    assertEquals(styled ? ON : OFF, view().requiredStyledFields());
    assertEquals(styled ? OFF : ON, view().requiredPlainFields());
  }

  @Test
  void aFormFieldHasAnEncodedPartOnlyWhenItsEncodingDeclaresOne() {
    assertEquals(List.of(), view().encodedParts());
    assertEquals(OFF, view().reservedFields());
    assertEquals(OFF, view().reservedPaths());
    p.isFormParam = true;
    p.vendorExtensions.put("partEncoded", true);
    p.vendorExtensions.put("partContentType", "image/png");
    p.vendorExtensions.put("partHeaders", List.of(java.util.Map.of("name", "X-A", "value", "1")));
    assertEquals(List.of(java.util.Map.of("contentType", "image/png",
        "headers", List.of(java.util.Map.of("name", "X-A", "value", "1")), "nestedOpen", OFF,
        "nestedLiteral", "nil")), view().encodedParts());
    p.vendorExtensions.put("allowReserved", true);
    assertEquals(ON, view().reservedFields());
  }
}

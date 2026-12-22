package io.github.mridang.codegen.generators.go;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

class GoClientViewTest {

  private static GoClientView view(Map<String, Object> data) {
    return new GoClientView(data, new DocText(new BetterGoCodegen().modelDescriptor()), text -> "<" + text + ">");
  }

  @Test
  void apiGroupsCarryTheFieldAndTheClass() {
    final Map<String, Object> data = Map.of("apiInfo", Map.of("apis", List.of(
        Map.of("baseName", "Pet", "operations", Map.of("classname", "PetApi")),
        Map.of("operations", Map.of("classname", "StoreApi", "baseName", "Store")),
        Map.of("baseName", "Empty"))));
    assertThat(view(data).apiGroups()).containsExactly(
        Map.of("baseName", "Pet", "classname", "PetApi", "operation", List.of()),
        Map.of("baseName", "Store", "classname", "StoreApi", "operation", List.of()));
    assertThat(view(data).firstApiGroups()).containsExactly(
        Map.of("baseName", "Pet", "classname", "PetApi", "operation", List.of()));
    assertThat(view(Map.of()).firstApiGroups()).isEmpty();
    assertThat(view(Map.of()).apiGroups()).isEmpty();
  }

  @Test
  void theValidatorIsOneOfTwoBlocks() {
    assertThat(view(Map.of("hasConstraintModels", true)).when().getOrDefault("clientHasConstraintModels", List.of())).hasSize(1);
    assertThat(view(Map.of("hasConstraintModels", true)).unless().getOrDefault("clientHasConstraintModels", List.of())).isEmpty();
    assertThat(view(Map.of()).when().getOrDefault("clientHasConstraintModels", List.of())).isEmpty();
    assertThat(view(Map.of()).unless().getOrDefault("clientHasConstraintModels", List.of())).hasSize(1);
  }

  @Test
  void aConstraintModelListsItsChecksAndItsNestedValues() {
    final CodegenModel model = new CodegenModel();
    model.classname = "Pet";
    model.vendorExtensions.put("constraintProps", List.of(
        Map.of("name", "Name", "vendorExtensions", Map.of("wireLiteral", "name"), "hasChecks", true,
            "checks", List.of(Map.of("message", "too short"))),
        Map.of("name", "Owner", "vendorExtensions", Map.of("wireLiteral", "owner"),
            "hasNestedModel", true, "hasNestedItemsModel", true)));
    assertThat(view(Map.of("constraintModels", List.of(model))).constraintModels()).containsExactly(Map.of(
        "classname", "Pet",
        "checkedProperties", List.of(Map.of("name", "Name",
            "checks", List.of(Map.of("message", "too short", "messageLiteral", "<too short>")))),
        "validatedProperties", List.of(
            Map.of("name", "Name", "wire", "<name>", "access", "", "checkSteps", List.of(true), "nestedSteps", List.of()),
            Map.of("name", "Owner", "wire", "<owner>", "access", "", "checkSteps", List.of(),
                "nestedSteps", List.of(true, true)))));
    assertThat(view(Map.of()).constraintModels()).isEmpty();
  }

  @Test
  void apiKeyHeadersAreLiteralBodies() {
    assertThat(view(Map.of("apiKeyHeaderNames", List.of(Map.of("name", "X-Key")))).apiKeyHeaders())
        .containsExactly("<X-Key>");
    assertThat(view(Map.of()).apiKeyHeaders()).isEmpty();
  }

  @Test
  void thePackageDocumentationNamesTheApplicationWhenItCan() {
    assertThat(view(Map.of("appName", "Shop", "appDescriptionProse", "Sells.")).appLabel())
        .isEqualTo(new DocText(new BetterGoCodegen().modelDescriptor()).comment("Shop"));
    assertThat(view(Map.of("appDescriptionProse", "Sells.")).descriptions())
        .containsExactly(new DocText(new BetterGoCodegen().modelDescriptor()).comment("Sells."));
    assertThat(view(Map.of()).appLabel()).isEqualTo("the API");
    assertThat(view(Map.of()).descriptions()).isEmpty();
  }

  @Test
  void theManifestBlocksFollowTheLicenceAndTheTests() {
    final Map<String, Object> spdx = new HashMap<>(Map.of("licenseIsSpdx", true, "licenseIdLine", "MIT"));
    assertThat(view(spdx).spdxLicences()).containsExactly("MIT");
    assertThat(view(spdx).otherLicences()).isEmpty();
    spdx.put("licenseIsSpdx", false);
    assertThat(view(spdx).spdxLicences()).isEmpty();
    assertThat(view(spdx).otherLicences()).containsExactly("MIT");
    assertThat(view(Map.of("generateTests", true)).when().getOrDefault("testsFlag", java.util.List.of())).hasSize(1);
    assertThat(view(Map.of("generateTests", false)).when().getOrDefault("testsFlag", java.util.List.of())).isEmpty();
    assertThat(view(Map.of()).dirToken()).isEqualTo("{{.Dir}}");
    assertThat(view(Map.of("generateTests", true)).docExcludeDirs()).isEqualTo("./test/...,./examples/...");
    assertThat(view(Map.of()).docExcludeDirs()).isEqualTo("./examples/...");
  }

  @Test
  void theQuickstartCallsTheExampleOperationWhenThereIsOne() {
    final Map<String, Object> data = Map.of("hasExampleOperation", true, "exampleOperation", "op");
    assertThat(view(data).exampleOperations()).containsExactly("op");
    assertThat(view(data).when().getOrDefault("clientHasExampleOperation", List.of())).hasSize(1);
    assertThat(view(Map.of()).exampleOperations()).isEmpty();
    assertThat(view(Map.of()).when().getOrDefault("clientHasExampleOperation", List.of())).isEmpty();
  }

  @Test
  void errorSchemaFactoriesExistOnlyWithErrorSchemas() {
    assertThat(view(Map.of("hasErrorSchemas", true)).when().getOrDefault("clientHasErrorSchemas", List.of())).hasSize(1);
    assertThat(view(Map.of()).when().getOrDefault("clientHasErrorSchemas", List.of())).isEmpty();
  }

  @Test
  void aSchemaErrorListsItsStatusesAndPicksItsParent() {
    assertThat(GoClientView.schemaError(Map.of("statuses", List.of("404", "410"), "parentIsFamily", true)))
        .isEqualTo(Map.of(
            "statusList", List.of(Map.of("status", "404", "separator", ", "), Map.of("status", "410", "separator", "")),
            "familyParents", List.of(true), "statusParents", List.of()));
    assertThat(GoClientView.schemaError(Map.of("statuses", List.of(), "parentIsFamily", false)).get("statusParents"))
        .isEqualTo(List.of(true));
  }

  @Test
  void theErrorSchemaTestsSingleOutTheFirstSchema() {
    assertThat(view(Map.of("hasErrorSchemas", true, "errorSchemas", List.of("a", "b"))).errorSchemaTests())
        .containsExactly(Map.of("first", List.of("a"), "schemas", List.of("a", "b")));
    assertThat(view(Map.of("hasErrorSchemas", true)).errorSchemaTests()).isEmpty();
    assertThat(view(Map.of("errorSchemas", List.of("a"))).errorSchemaTests()).isEmpty();
  }

  @Test
  void theSchemeGatedTestsFollowTheSchemes() {
    assertThat(view(Map.of("hasDigestAuth", true)).digest()).hasSize(1);
    assertThat(view(Map.of()).digest()).isEmpty();
    assertThat(view(Map.of("hasApiKeyHeaderNames", true)).when().getOrDefault("clientHasApiKeyHeaderNames", List.of())).hasSize(1);
    assertThat(view(Map.of()).when().getOrDefault("clientHasApiKeyHeaderNames", List.of())).isEmpty();
    assertThat(view(Map.of("hasOAuth2DeviceAuthorization", true)).when().getOrDefault("clientHasOAuth2DeviceAuthorization", List.of())).hasSize(1);
    assertThat(view(Map.of()).when().getOrDefault("clientHasOAuth2DeviceAuthorization", List.of())).isEmpty();
  }

  @SuppressWarnings("unchecked")
  @Test
  void aRoundTripModelIsComparedByItsOperatorOrItsEqualMethod() {
    assertThat(view(Map.of()).roundTripModels()).isEmpty();
    final Map<String, Object> root = new HashMap<>();
    final Map<String, Object> row = new HashMap<>(Map.of("classname", "Pet"));
    row.put("decided", io.github.mridang.codegen.generators.files.DecidedClient.row(root, row));
    final Map<String, Object> model = view(Map.of("roundTripModels", List.of(row))).roundTripModels().get(0);
    assertThat(model.get("classname")).isEqualTo("Pet");
    assertThat(model.get("comparison")).isEqualTo("first.Equal(second)");
    final Map<String, Object> levelRow = new HashMap<>(Map.of("classname", "Level", "isEnum", true));
    levelRow.put("decided", io.github.mridang.codegen.generators.files.DecidedClient.row(root, levelRow));
    assertThat(view(Map.of("roundTripModels", List.of(levelRow))).roundTripModels().get(0).get("comparison"))
        .isEqualTo("*first == *second");
  }
}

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
        Map.of("baseName", "Pet", "classname", "PetApi"),
        Map.of("baseName", "Store", "classname", "StoreApi"));
    assertThat(view(Map.of()).apiGroups()).isEmpty();
  }

  @Test
  void theValidatorIsOneOfTwoBlocks() {
    assertThat(view(Map.of("hasConstraintModels", true)).constrained()).hasSize(1);
    assertThat(view(Map.of("hasConstraintModels", true)).unconstrained()).isEmpty();
    assertThat(view(Map.of()).constrained()).isEmpty();
    assertThat(view(Map.of()).unconstrained()).hasSize(1);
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
            Map.of("name", "Name", "wire", "<name>", "checkSteps", List.of(true), "nestedSteps", List.of()),
            Map.of("name", "Owner", "wire", "<owner>", "checkSteps", List.of(),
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
    assertThat(view(Map.of("appName", "Shop", "appDescriptionProse", "Sells.")).appNames())
        .containsExactly(new DocText(new BetterGoCodegen().modelDescriptor()).comment("Shop"));
    assertThat(view(Map.of("appDescriptionProse", "Sells.")).descriptions())
        .containsExactly(new DocText(new BetterGoCodegen().modelDescriptor()).comment("Sells."));
    assertThat(view(Map.of("appName", "Shop")).unnamed()).isEmpty();
    assertThat(view(Map.of()).unnamed()).hasSize(1);
    assertThat(view(Map.of()).appNames()).isEmpty();
    assertThat(view(Map.of()).descriptions()).isEmpty();
  }

  @Test
  void theManifestBlocksFollowTheLicenceAndTheTests() {
    final Map<String, Object> spdx = new HashMap<>(Map.of("licenseIsSpdx", true, "licenseId", "MIT"));
    assertThat(view(spdx).spdxLicences()).containsExactly("MIT");
    assertThat(view(spdx).otherLicences()).isEmpty();
    spdx.put("licenseIsSpdx", false);
    assertThat(view(spdx).spdxLicences()).isEmpty();
    assertThat(view(spdx).otherLicences()).containsExactly("MIT");
    assertThat(view(Map.of("generateTests", true)).tests()).hasSize(1);
    assertThat(view(Map.of("generateTests", false)).tests()).isEmpty();
    assertThat(view(Map.of()).dirToken()).isEqualTo("{{.Dir}}");
  }

  @Test
  void theQuickstartCallsTheExampleOperationWhenThereIsOne() {
    final Map<String, Object> data = Map.of("hasExampleOperation", true, "exampleOperation", "op");
    assertThat(view(data).exampleOperations()).containsExactly("op");
    assertThat(view(data).exampleCalls()).hasSize(1);
    assertThat(view(Map.of()).exampleOperations()).isEmpty();
    assertThat(view(Map.of()).exampleCalls()).isEmpty();
  }

  @Test
  void errorSchemaFactoriesExistOnlyWithErrorSchemas() {
    assertThat(view(Map.of("hasErrorSchemas", true)).errorSchemaFactories()).hasSize(1);
    assertThat(view(Map.of()).errorSchemaFactories()).isEmpty();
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
}

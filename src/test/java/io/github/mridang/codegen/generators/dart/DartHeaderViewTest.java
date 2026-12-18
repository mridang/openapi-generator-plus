package io.github.mridang.codegen.generators.dart;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DartHeaderViewTest {

  private final Map<String, Object> properties = new HashMap<>();
  private final DartHeaderView view =
      new DartHeaderView(properties, new DocText(DartModelDescriptor.DESCRIPTOR));

  @Test
  void aTitleAndADescriptionAreOneItemEach() {
    properties.put("appName", "Pet Store");
    properties.put("appDescriptionProse", "Sells pets");
    assertThat(view.nameLines()).containsExactly("Pet Store");
    assertThat(view.descriptionLines()).containsExactly("Sells pets");
  }

  @Test
  void aMissingTitleOrDescriptionPrintsNothing() {
    properties.put("appName", "");
    assertThat(view.nameLines()).isEmpty();
    assertThat(view.descriptionLines()).isEmpty();
  }

  @Test
  void theVersionIsEmptyUntilTheDocumentNamesOne() {
    assertThat(view.version()).isEmpty();
    properties.put("version", "1.2.3");
    assertThat(view.version()).isEqualTo("1.2.3");
  }
}

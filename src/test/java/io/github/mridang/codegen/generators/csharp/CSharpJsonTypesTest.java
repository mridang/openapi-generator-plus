package io.github.mridang.codegen.generators.csharp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("the types the generated serializer context names")
class CSharpJsonTypesTest {
  private static CSharpJsonTypes types(String... models) {
    return new CSharpJsonTypes("Acme", "SecretString", List.of(models), "Colour"::equals);
  }

  private static String text(CSharpJsonTypes types, String printed, Map<String, String> nested) {
    return Objects.requireNonNull(types.add(printed, nested)).text();
  }

  private static List<String> texts(CSharpJsonTypes types) {
    return types.entries().stream().map(CSharpJsonTypes.Entry::typeText).toList();
  }

  @Test
  @DisplayName("a type is qualified, and a model wins over a library type of the same name")
  void qualifiesEachType() {
    final CSharpJsonTypes types = types("Uri", "Task");
    assertEquals("global::Acme.Models.Uri", text(types, "Uri", Map.of()));
    assertEquals("global::System.Uri", text(types, "global::System.Uri", Map.of()));
    assertEquals("global::Acme.Models.Task", text(types, "global::Acme.Models.Task", Map.of()));
    assertEquals("global::System.Uri", text(types("Task"), "Uri", Map.of()));
    assertEquals("global::Acme.SecretString", text(types, "SecretString", Map.of()));
  }

  @Test
  @DisplayName("only a value type has a nullable form of its own")
  void marksOnlyNullableValueTypes() {
    final CSharpJsonTypes types = types("Pet", "Colour");
    assertEquals("int?", text(types, "int?", Map.of()));
    assertEquals("string", text(types, "string?", Map.of()));
    assertEquals("global::Acme.Models.Pet", text(types, "Pet?", Map.of()));
    assertEquals("global::Acme.Models.Colour?", text(types, "Colour?", Map.of()));
    assertEquals("global::System.Collections.Generic.List<string>",
        text(types, "List<string?>?", Map.of()));
  }

  @Test
  @DisplayName("every type inside a container is listed too")
  void listsTheTypesInsideAContainer() {
    final CSharpJsonTypes types = types("Pet");
    types.add("Dictionary<string, List<HashSet<Pet>>>", Map.of());
    assertThat(texts(types)).contains(
        "global::Acme.Models.Pet",
        "global::System.Collections.Generic.HashSet<global::Acme.Models.Pet>",
        "global::System.Collections.Generic.List<global::Acme.Models.Pet>");
    assertThat(types.setItems()).containsExactly(new CSharpJsonTypes.Item("global::Acme.Models.Pet"));
    assertThat(types.listItems()).contains(new CSharpJsonTypes.Item("global::Acme.Models.Pet"),
        new CSharpJsonTypes.Item("global::System.Collections.Generic.HashSet<global::Acme.Models.Pet>"));
    assertThat(types.mapValues()).contains(new CSharpJsonTypes.Item("global::System.Collections.Generic.List<"
        + "global::System.Collections.Generic.HashSet<global::Acme.Models.Pet>>"));
  }

  @Test
  @DisplayName("two models that declare an enum of the same name give two properties")
  void namesEachTypeOnce() {
    final CSharpJsonTypes types = types("Pet", "Order", "PetStatusEnum");
    types.add("List<StatusEnum>", Map.of("StatusEnum", "Pet"));
    types.add("List<StatusEnum>", Map.of("StatusEnum", "Order"));
    types.add("PetStatusEnum", Map.of());
    assertThat(texts(types)).contains("global::Acme.Models.Pet.StatusEnum",
        "global::Acme.Models.Order.StatusEnum", "global::Acme.Models.PetStatusEnum");
    assertThat(types.entries().stream().flatMap(entry -> entry.propertyNames().stream()).toList())
        .contains("ListPetStatusEnumJson", "ListOrderStatusEnumJson", "PetStatusEnumJson", "PetStatusEnumJson2")
        .doesNotHaveDuplicates();
  }

  @Test
  @DisplayName("a scalar has no property name, because the source generator finds its converter by its own")
  void leavesScalarsUnnamed() {
    assertThat(types().entries()).contains(new CSharpJsonTypes.Entry("int", List.of()),
        new CSharpJsonTypes.Entry("global::System.Guid", List.of()));
  }

  @Test
  @DisplayName("a tuple is written as a literal, and as ValueTuple for one item")
  void writesTuples() {
    final CSharpJsonTypes types = types("Pet");
    assertEquals("(double, global::Acme.Models.Pet)", text(types, "(double, Pet)", Map.of()));
    assertEquals("global::System.ValueTuple<int>", text(types, "ValueTuple<int>", Map.of()));
    assertEquals("(double, global::Acme.Models.Pet)?", text(types, "(double, Pet)?", Map.of()));
  }

  @Test
  @DisplayName("a property that keeps absent and null apart lists its value type")
  void listsPatchValues() {
    final CSharpJsonTypes types = types("Pet");
    assertEquals("global::Acme.PatchValue<int?>", text(types, "PatchValue<int?>", Map.of()));
    types.add("PatchValue<List<Pet>?>", Map.of());
    assertThat(types.patchValues()).containsExactly(new CSharpJsonTypes.Item(
            "global::System.Collections.Generic.List<global::Acme.Models.Pet>"),
        new CSharpJsonTypes.Item("int?"));
  }

  @Test
  @DisplayName("a type that is no JSON is left out, and what it holds is listed")
  void leavesOutWhatIsNotJson() {
    final CSharpJsonTypes types = types("Pet");
    assertNull(types.add("SseStream<List<Pet>>", Map.of()));
    assertNull(types.add("System.IO.Stream", Map.of()));
    assertThat(texts(types)).contains("global::System.Collections.Generic.List<global::Acme.Models.Pet>")
        .noneMatch(text -> text.contains("Stream"));
  }
}

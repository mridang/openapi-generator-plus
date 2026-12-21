package io.github.mridang.codegen.generators.dart;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class DartFileViewsTest {

  @Test
  void theOptionalPartsOfAnOptionsFileFollowItsFlags() {
    Map<String, Object> context = new HashMap<>(Map.of("hasBodySourceImport", true, "hasAuthField", true));
    DartFileViews.options(context);
    assertThat(context)
        .containsEntry("dartBodySourceImports", List.of(true))
        .containsEntry("dartAuthFields", List.of(true))
        .containsEntry("dartModelImportBlocks", List.of())
        .containsEntry("dartCursorCopies", List.of());
  }

  @Test
  void theParameterRowsOfAnOptionsFileAreDecorated() {
    Map<String, Object> param = new HashMap<>(Map.of("name", "limit"));
    Map<String, Object> context = new HashMap<>(Map.of("params", List.of(param)));
    DartFileViews.options(context);
    assertThat(param).containsKey("dartFields");
  }

  @Test
  void anOptionalParameterIsNullable() {
    Map<String, Object> param = new HashMap<>(Map.of("name", "limit"));
    DartFileViews.optionsParameter(param);
    assertThat(param)
        .containsEntry("dartFields", List.of(Map.of("suffix", "?")))
        .containsEntry("dartOptional", List.of(true))
        .containsEntry("dartRequired", List.of())
        .containsEntry("dartCopiedValue", "limit");
  }

  @Test
  void aRequiredParameterIsNullableOnlyWhenItsSchemaIs() {
    Map<String, Object> plain = new HashMap<>(Map.of("required", true));
    Map<String, Object> nullable = new HashMap<>(Map.of("required", true, "requiredNullable", true));
    DartFileViews.optionsParameter(plain);
    DartFileViews.optionsParameter(nullable);
    assertThat(plain).containsEntry("dartFields", List.of(Map.of("suffix", "")));
    assertThat(nullable).containsEntry("dartFields", List.of(Map.of("suffix", "?")));
  }

  @Test
  void theCursorIsCopiedFromTheCursorArgument() {
    Map<String, Object> param = new HashMap<>(Map.of("name", "after", "isCursor", true));
    DartFileViews.optionsParameter(param);
    assertThat(param).containsEntry("dartCopiedValue", "cursor");
  }

  @Test
  void descriptionExamplesAndDeprecationAreDecided() {
    Map<String, Object> param = new HashMap<>(Map.of(
        "description", "How many", "deprecated", true,
        "pluralExamples", List.of(Map.of("summary", "Few", "description", "A few", "value", "3"))));
    DartFileViews.optionsParameter(param);
    assertThat(param)
        .containsEntry("dartDescriptions", List.of("How many"))
        .containsEntry("dartDeprecations", List.of(true))
        .containsEntry("dartExamples", List.of(Map.of("summary", "Few", "prose", "A few", "value", "3")));
  }

  private static CodegenProperty header(String name, boolean array, String description) {
    CodegenProperty property = new CodegenProperty();
    property.baseName = name;
    property.name = name;
    property.dataType = "String";
    property.isString = !array;
    property.isArray = array;
    property.description = description;
    if (array) {
      CodegenProperty items = new CodegenProperty();
      items.dataType = "String";
      items.isString = true;
      property.items = items;
    }
    return property;
  }

  private static DecidedResponseHeaders headers(CodegenProperty... declared) {
    CodegenResponse response = new CodegenResponse();
    response.code = "200";
    response.is2xx = true;
    response.headers.addAll(List.of(declared));
    CodegenOperation op = new CodegenOperation();
    op.operationId = "listPets";
    op.responses = List.of(response);
    return DecidedResponseHeaders.of(op, "ListPets",
        ResponseHeaderDialect.of(
            ResponseHeaderDialect.SetCookie.NONE, (kind, type) -> ResponseHeaderDialect.Value.text(type)));
  }

  @Test
  void theSingleValueReaderIsWrittenOnlyForAHeaderOfOneValue() {
    Map<String, Object> single = new HashMap<>();
    DartFileViews.responseHeaders(headers(header("X-Note", false, "")), single);
    assertThat(single).containsEntry("dartScalar", List.of(true));
    Map<String, Object> list = new HashMap<>();
    DartFileViews.responseHeaders(headers(header("Set-Cookie", true, "")), list);
    assertThat(list).containsEntry("dartScalar", List.of());
  }

  @Test
  void aLongHeaderIsParsedWithTheLongKind() {
    CodegenProperty number = header("X-Size", false, "");
    number.isLong = true;
    assertThat(DartFileViews.header(headers(number).headers().get(0))).containsEntry("longArgument", ", 'long'");
    assertThat(DartFileViews.header(headers(header("X-Note", false, "")).headers().get(0)))
        .containsEntry("longArgument", "");
  }

  @Test
  void aTextHeaderIsReadAsItsText() {
    Map<String, Object> row = DartFileViews.header(headers(header("X-Note", false, "A note")).headers().get(0));
    assertThat(row)
        .containsEntry("textValue", List.of(true))
        .containsEntry("textList", List.of())
        .containsEntry("parsedValue", List.of())
        .containsEntry("parsedList", List.of())
        .containsEntry("cookieLines", List.of())
        .containsEntry("descriptions", List.of("A note"))
        .containsEntry("undescribed", List.of());
  }

  @Test
  void aListHeaderWithoutADescriptionIsReadAsAList() {
    Map<String, Object> row = DartFileViews.header(headers(header("X-Tags", true, "")).headers().get(0));
    assertThat(row).containsEntry("undescribed", List.of(true)).containsEntry("descriptions", List.of());
    assertThat(row.get("textValue")).isEqualTo(List.of());
  }

  @Test
  void theClassLevelPartsFollowTheDeclaredHeaders() {
    Map<String, Object> context = new HashMap<>();
    DartFileViews.responseHeaders(headers(header("X-Note", false, "")), context);
    assertThat(context)
        .containsEntry("dartDateTime", List.of())
        .containsEntry("dartSetCookie", List.of())
        .containsEntry("dartInteger", List.of());
    assertThat((List<?>) context.get("dartHeaders")).hasSize(1);
  }
}

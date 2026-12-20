package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class GoResponseHeadersViewTest {

  private static final List<Boolean> ON = List.of(true);
  private static final List<Boolean> OFF = List.of();

  private static GoResponseHeadersView view(String name, Consumer<CodegenProperty> shape) {
    final CodegenProperty header = new CodegenProperty();
    header.baseName = name;
    header.name = "Value";
    shape.accept(header);
    final CodegenResponse response = new CodegenResponse();
    response.is2xx = true;
    response.headers.add(header);
    final CodegenOperation op = new CodegenOperation();
    op.responses = List.of(response);
    final BetterGoCodegen codegen = new BetterGoCodegen();
    return new GoResponseHeadersView(
        DecidedResponseHeaders.of(op, "Get", codegen.responseHeaderDialect()),
        new DocText(codegen.modelDescriptor()));
  }

  @Test
  void aTextScalarIsReadAsItIs() {
    final GoResponseHeadersView view = view("X-Trace", h -> {
      h.isString = true;
      h.dataType = "string";
    });
    final GoResponseHeadersView.Header header = view.all().get(0);
    assertEquals(ON, header.decided().unless().getOrDefault("isArray", java.util.List.of()));
    assertEquals(ON, header.when().getOrDefault("textScalars", java.util.List.of()));
    assertEquals(OFF, header.when().getOrDefault("parsedScalars", java.util.List.of()));
    assertEquals(OFF, header.decided().when().getOrDefault("isArray", java.util.List.of()));
    assertEquals(List.of(), view.parsed());
    assertEquals(OFF, view.when().getOrDefault("usesParser", List.of()));
  }

  @Test
  void anIntegerIsParsedWithStrconv() {
    final GoResponseHeadersView view = view("X-Count", h -> {
      h.isInteger = true;
      h.dataType = "int32";
    });
    final GoResponseHeadersView.Header header = view.parsed().get(0);
    assertEquals(ON, header.when().getOrDefault("parsedScalars", java.util.List.of()));
    assertEquals(ON, header.decided().when().getOrDefault("isInteger", java.util.List.of()));
    assertEquals(OFF, header.decided().when().getOrDefault("isLong", java.util.List.of()));
    assertEquals(ON, view.when().getOrDefault("usesParser", List.of()));
    assertEquals(ON, view.when().getOrDefault("usesNumeric", List.of()));
    assertEquals(OFF, view.when().getOrDefault("usesDateTime", List.of()));
  }

  @Test
  void eachKindHasItsOwnParser() {
    assertEquals(ON, view("A", h -> h.isLong = true).all().get(0).decided().when().getOrDefault("isLong", java.util.List.of()));
    assertEquals(ON, view("A", h -> h.isNumber = true).all().get(0).decided().when().getOrDefault("isNumber", java.util.List.of()));
    assertEquals(ON, view("A", h -> h.isBoolean = true).all().get(0).decided().when().getOrDefault("isBoolean", java.util.List.of()));
    assertEquals(ON, view("A", h -> h.isDateTime = true).all().get(0).decided().when().getOrDefault("isDateTime", java.util.List.of()));
    assertEquals(ON, view("A", h -> h.isDateTime = true).when().getOrDefault("usesDateTime", List.of()));
  }

  @Test
  void aListIsSplitExceptSetCookie() {
    final Consumer<CodegenProperty> strings = h -> {
      h.isArray = true;
      h.items = new CodegenProperty();
      h.items.isString = true;
    };
    final GoResponseHeadersView.Header plain = view("X-Tags", strings).all().get(0);
    assertEquals(ON, plain.decided().when().getOrDefault("isArray", java.util.List.of()));
    assertEquals(ON, plain.decided().unless().getOrDefault("isSetCookie", java.util.List.of()));
    assertEquals(OFF, plain.decided().when().getOrDefault("isSetCookie", java.util.List.of()));
    assertEquals(ON, plain.when().getOrDefault("textItems", java.util.List.of()));
    assertEquals(OFF, plain.when().getOrDefault("parsedItems", java.util.List.of()));
    assertEquals(ON, view("Set-Cookie", strings).all().get(0).decided().when().getOrDefault("isSetCookie", java.util.List.of()));
    assertEquals(ON, view("X-Ids", h -> {
      h.isArray = true;
      h.items = new CodegenProperty();
      h.items.isLong = true;
    }).all().get(0).when().getOrDefault("parsedItems", java.util.List.of()));
  }

  @Test
  void descriptionAndExampleArePrintedOnlyWhenDeclared() {
    final GoResponseHeadersView.Header silent = view("X-A", h -> h.isString = true).all().get(0);
    assertEquals(List.of(), silent.descriptions());
    assertEquals(List.of(), silent.examples());
    final GoResponseHeadersView.Header described = view("X-A", h -> {
      h.isString = true;
      h.description = "the \\\"id\\\"";
    }).all().get(0);
    assertEquals(List.of("the \"id\""), described.descriptions());
  }
}

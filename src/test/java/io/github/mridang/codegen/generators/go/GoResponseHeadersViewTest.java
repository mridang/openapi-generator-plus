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
    assertEquals(ON, header.scalars());
    assertEquals(ON, header.textScalars());
    assertEquals(OFF, header.parsedScalars());
    assertEquals(OFF, header.lists());
    assertEquals(List.of(), view.parsed());
    assertEquals(OFF, view.fmtImports());
  }

  @Test
  void anIntegerIsParsedWithStrconv() {
    final GoResponseHeadersView view = view("X-Count", h -> {
      h.isInteger = true;
      h.dataType = "int32";
    });
    final GoResponseHeadersView.Header header = view.parsed().get(0);
    assertEquals(ON, header.parsedScalars());
    assertEquals(ON, header.integerParsers());
    assertEquals(OFF, header.longParsers());
    assertEquals(ON, view.fmtImports());
    assertEquals(ON, view.strconvImports());
    assertEquals(OFF, view.modelsImports());
  }

  @Test
  void eachKindHasItsOwnParser() {
    assertEquals(ON, view("A", h -> h.isLong = true).all().get(0).longParsers());
    assertEquals(ON, view("A", h -> h.isNumber = true).all().get(0).numberParsers());
    assertEquals(ON, view("A", h -> h.isBoolean = true).all().get(0).booleanParsers());
    assertEquals(ON, view("A", h -> h.isDateTime = true).all().get(0).dateTimeParsers());
    assertEquals(ON, view("A", h -> h.isDateTime = true).modelsImports());
  }

  @Test
  void aListIsSplitExceptSetCookie() {
    final Consumer<CodegenProperty> strings = h -> {
      h.isArray = true;
      h.items = new CodegenProperty();
      h.items.isString = true;
    };
    final GoResponseHeadersView.Header plain = view("X-Tags", strings).all().get(0);
    assertEquals(ON, plain.lists());
    assertEquals(ON, plain.splitLines());
    assertEquals(OFF, plain.wholeLines());
    assertEquals(ON, plain.textItems());
    assertEquals(OFF, plain.parsedItems());
    assertEquals(ON, view("Set-Cookie", strings).all().get(0).wholeLines());
    assertEquals(ON, view("X-Ids", h -> {
      h.isArray = true;
      h.items = new CodegenProperty();
      h.items.isLong = true;
    }).all().get(0).parsedItems());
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

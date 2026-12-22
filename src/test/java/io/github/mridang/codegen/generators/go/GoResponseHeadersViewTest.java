package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

  /** The five parse functions of a header, in the order the template prints them. */
  private static List<List<Boolean>> parsers(GoResponseHeadersView.Header header) {
    return List.of(
        header.booleanParser(),
        header.integerParser(),
        header.longParser(),
        header.numberParser(),
        header.dateTimeParser());
  }

  private static long parsersSet(GoResponseHeadersView.Header header) {
    return parsers(header).stream().filter(parser -> !parser.isEmpty()).count();
  }

  @Test
  void aTextScalarIsReadAsItIs() {
    final GoResponseHeadersView view = view("X-Trace", h -> {
      h.isString = true;
      h.dataType = "string";
    });
    final GoResponseHeadersView.Header header = view.all().get(0);
    assertEquals(ON, header.scalarBody());
    assertEquals(OFF, header.arrayBody());
    assertEquals(ON, header.textScalarLines());
    assertEquals(OFF, header.parsedScalarLines());
    assertEquals(0, parsersSet(header));
    assertEquals(List.of(), view.parsed());
    assertEquals(OFF, view.fmtImportLines());
    assertEquals(OFF, view.strconvImportLines());
    assertEquals(OFF, view.modelsImportLines());
  }

  @Test
  void anIntegerIsParsedWithStrconv() {
    final GoResponseHeadersView view = view("X-Count", h -> {
      h.isInteger = true;
      h.dataType = "int32";
    });
    final GoResponseHeadersView.Header header = view.parsed().get(0);
    assertEquals(ON, header.parsedScalarLines());
    assertEquals(OFF, header.textScalarLines());
    assertEquals(ON, header.integerParser());
    assertEquals(OFF, header.longParser());
    assertEquals(1, parsersSet(header));
    assertEquals(ON, view.fmtImportLines());
    assertEquals(ON, view.strconvImportLines());
    assertEquals(OFF, view.modelsImportLines());
  }

  @Test
  void eachParsedKindHasExactlyOneParseFunction() {
    assertEquals(ON, view("A", h -> h.isLong = true).all().get(0).longParser());
    assertEquals(ON, view("A", h -> h.isNumber = true).all().get(0).numberParser());
    assertEquals(ON, view("A", h -> h.isBoolean = true).all().get(0).booleanParser());
    assertEquals(ON, view("A", h -> h.isDateTime = true).all().get(0).dateTimeParser());
    assertEquals(1, parsersSet(view("A", h -> h.isLong = true).all().get(0)));
    assertEquals(1, parsersSet(view("A", h -> h.isNumber = true).all().get(0)));
    assertEquals(1, parsersSet(view("A", h -> h.isBoolean = true).all().get(0)));
    assertEquals(1, parsersSet(view("A", h -> h.isDateTime = true).all().get(0)));
    assertEquals(ON, view("A", h -> h.isDateTime = true).fmtImportLines());
    assertEquals(OFF, view("A", h -> h.isDateTime = true).strconvImportLines());
    assertEquals(ON, view("A", h -> h.isDateTime = true).modelsImportLines());
  }

  @Test
  void aNumberIsParsedWithStrconvAndNoModelsImport() {
    final GoResponseHeadersView view = view("A", h -> h.isNumber = true);
    assertEquals(ON, view.strconvImportLines());
    assertEquals(OFF, view.modelsImportLines());
  }

  @Test
  void theParseErrorNamesTheHeaderAndItsKindOnce() {
    final GoResponseHeadersView.Header integer = view("X-Count", h -> h.isInteger = true).parsed().get(0);
    assertEquals(
        "pkgerrors.NewSerializationException(fmt.Sprintf(\"Response header '%s' is not a valid %s: '%s'\", "
            + "\"X-Count\", \"integer\", raw), nil)",
        integer.invalidValueError());
    final GoResponseHeadersView.Header date = view("X-Day", h -> h.isDateTime = true).parsed().get(0);
    assertEquals(
        "pkgerrors.NewSerializationException(fmt.Sprintf(\"Response header '%s' is not a valid %s: '%s'\", "
            + "\"X-Day\", \"date-time\", raw), nil)",
        date.invalidValueError());
  }

  @Test
  void aListIsSplitExceptSetCookie() {
    final Consumer<CodegenProperty> strings = h -> {
      h.isArray = true;
      h.items = new CodegenProperty();
      h.items.isString = true;
    };
    final GoResponseHeadersView.Header plain = view("X-Tags", strings).all().get(0);
    assertEquals(ON, plain.arrayBody());
    assertEquals(OFF, plain.scalarBody());
    assertEquals(ON, plain.splitLines());
    assertEquals(OFF, plain.setCookieLines());
    assertEquals(ON, plain.textItemLines());
    assertEquals(OFF, plain.parsedItemLines());
    final GoResponseHeadersView.Header cookie = view("Set-Cookie", strings).all().get(0);
    assertEquals(ON, cookie.arrayBody());
    assertEquals(ON, cookie.setCookieLines());
    assertEquals(OFF, cookie.splitLines());
    assertEquals(ON, view("X-Ids", h -> {
      h.isArray = true;
      h.items = new CodegenProperty();
      h.items.isLong = true;
    }).all().get(0).parsedItemLines());
    assertEquals(ON, view("X-Ids", h -> {
      h.isArray = true;
      h.items = new CodegenProperty();
      h.items.isLong = true;
    }).all().get(0).longParser());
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
    assertFalse(described.textScalarLines().isEmpty());
    assertTrue(described.parsedScalarLines().isEmpty());
  }
}

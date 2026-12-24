package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UndocumentedRequestsTest {

  @Test
  @DisplayName("a method is accepted in any letter case and an unknown one is not")
  void methods() {
    assertTrue(UndocumentedRequests.isMethod("get"));
    assertTrue(UndocumentedRequests.isMethod("Patch"));
    assertTrue(UndocumentedRequests.isMethod("TRACE"));
    assertFalse(UndocumentedRequests.isMethod("CONNECT"));
    assertFalse(UndocumentedRequests.isMethod(""));
  }

  @Test
  @DisplayName("a path is a slash path or an absolute http or https URL")
  void paths() {
    assertTrue(UndocumentedRequests.isPath("/v1/things"));
    assertTrue(UndocumentedRequests.isPath("https://example.test/a"));
    assertTrue(UndocumentedRequests.isPath("http://example.test/a"));
    assertFalse(UndocumentedRequests.isPath("v1/things"));
    assertFalse(UndocumentedRequests.isPath("ftp://example.test/a"));
    assertFalse(UndocumentedRequests.isPath(""));
  }

  @Test
  @DisplayName("the refusals read as decided and the method is named in its own")
  void messages() {
    assertEquals("Unsupported HTTP method 'FETCH'", UndocumentedRequests.methodMessage("FETCH"));
    assertEquals(
        "The path must start with '/' or be an absolute URL", UndocumentedRequests.PATH_MESSAGE);
    assertEquals(
        "rawBody can only be added to a JSON object body", UndocumentedRequests.RAW_BODY_MESSAGE);
    assertEquals(
        "rawBody can only be added to a JSON object body",
        UndocumentedRequests.lowerFirst(UndocumentedRequests.RAW_BODY_MESSAGE));
    assertEquals(
        "the path must start with '/' or be an absolute URL",
        UndocumentedRequests.lowerFirst(UndocumentedRequests.PATH_MESSAGE));
  }

  @Test
  @DisplayName("the template values hold the method list and the hook operation id")
  void templateValues() {
    assertEquals(
        "GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS, TRACE",
        UndocumentedRequests.templateValues().get("methodList"));
    assertEquals("request", UndocumentedRequests.templateValues().get("hookOperationId"));
    assertEquals(
        "\"GET\", \"HEAD\", \"POST\", \"PUT\", \"PATCH\", \"DELETE\", \"OPTIONS\", \"TRACE\"",
        UndocumentedRequests.templateValues().get("quotedMethodList"));
  }
}

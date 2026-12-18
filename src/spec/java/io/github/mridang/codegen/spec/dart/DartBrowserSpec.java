package io.github.mridang.codegen.spec.dart;

import io.github.mridang.codegen.spec.AbstractBrowserSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the browser-only Dart suite: {@code dart test -p chrome} drives the web client factory
 * ({@code DefaultApiClient} from {@code default_api_client_web.dart}) in headless Chromium, once
 * compiled to JavaScript and once compiled to WebAssembly. The suite reads the mock server's URL
 * from a compile-time constant, so the run substitutes it into a copy of the test file first.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-dart")
public class DartBrowserSpec extends AbstractBrowserSpec implements DartSpec {

  /**
   * The command that runs the browser suite with the given compiler flags.
   *
   * @param compilerFlags the {@code dart test} flags that pick the compiler, or none
   */
  private static String suite(String compilerFlags) {
    return "sed \"s|String.fromEnvironment('CHASM_HTTP_URL')|'$CHASM_HTTP_URL'|\""
        + " test/default_api_client_web_test.dart > test/web_run_test.dart"
        + " && CHROME_EXECUTABLE="
        + CHROME
        + " dart test -p chrome"
        + compilerFlags
        + " test/web_run_test.dart";
  }

  @Test
  void webClientSuiteShouldPassInChromeCompiledToJavaScript() {
    assertPassesInBrowser(suite(""));
  }

  @Test
  void webClientSuiteShouldPassInChromeCompiledToWasm() {
    assertPassesInBrowser(suite(" --compiler dart2wasm"));
  }
}

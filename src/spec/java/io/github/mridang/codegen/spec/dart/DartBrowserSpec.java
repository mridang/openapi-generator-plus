package io.github.mridang.codegen.spec.dart;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.spec.AbstractIntegrationSpec;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the browser-only Dart suite: {@code dart test -p chrome} drives the web client
 * factory ({@code DefaultApiClient} from {@code default_api_client_web.dart}) in headless
 * Chromium, against the same mock server the other Dart specs use. It is not a
 * {@link io.github.mridang.codegen.spec.AbstractClientSpec}, because that base would
 * overwrite the VM suite's parity record with this run.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-dart")
public class DartBrowserSpec extends AbstractIntegrationSpec implements DartSpec {

  @Override
  protected String[] getBuildCommands() {
    return new String[] {
      "sed \"s|String.fromEnvironment('CHASM_HTTP_URL')|'$CHASM_HTTP_URL'|\""
          + " test/default_api_client_web_test.dart > test/web_run_test.dart"
          + " && CHROME_EXECUTABLE=$(command -v chromium) dart test -p chrome test/web_run_test.dart;"
          + " status=$?; rm -f test/web_run_test.dart; exit $status"
    };
  }

  @Override
  public List<String> getSetupCommands() {
    List<String> commands = new ArrayList<>(DartSpec.super.getSetupCommands());
    /* Chromium is installed with the same retry loop as make, because the package
     * mirror is flaky on CI runners. The browser is only needed by this spec. */
    commands.add(
        "for i in 1 2 3 4 5; do (apt-get update -qq && apt-get install -y -qq chromium)"
            + " > /dev/null 2>&1 && break;"
            + " echo \"apt attempt $i failed; retrying\" >&2; sleep 3; done;"
            + " command -v chromium > /dev/null || { echo \"chromium missing after retries\" >&2; exit 1; }");
    return commands;
  }

  @Test
  void webClientSuiteShouldPassInChrome() {
    ExecResult result = executeInRuntimeContainer(getBuildCommands());

    assertThat(result.isSuccess())
        .withFailMessage("Browser suite failed:%n%s", result.output())
        .isTrue();
  }
}

package io.github.mridang.codegen.spec;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Shared browser run: drives the generated SDK in headless Chromium against the same mock server
 * the other specs use. A language whose SDK has a browser target subclasses this and supplies the
 * command that runs its browser suite; the other languages have no browser target and no browser
 * spec. A browser spec is not a {@link AbstractClientSpec}, because that base would overwrite the
 * language's parity record with this run, and it stays outside the parity catalogue.
 *
 * <p>Chromium is installed by {@link #CHROMIUM_SETUP} before the first browser command, and not
 * by the setup commands: the runtime container is shared by every spec of a language, so a setup
 * command of this spec never runs when another spec created the container first. The install is
 * skipped when the browser is already there and retried, because the package mirrors are flaky on
 * CI runners. The container runs as root and Chrome refuses to start as root with its sandbox on,
 * so {@link #CHROME} names a small script that starts the browser binary itself (not the
 * distribution's wrapper script) with {@code --no-sandbox}.
 */
@Tag("browser")
public abstract class AbstractBrowserSpec extends AbstractIntegrationSpec {

  /** The Chromium executable a browser run starts: the browser binary with its sandbox off. */
  protected static final String CHROME = "/tmp/chrome-no-sandbox";

  /**
   * Installs Chromium with apt or apk and writes {@link #CHROME}, once per runtime container: the
   * command returns at once when {@link #CHROME} exists. The runtime images are the published
   * language images, not built from a Dockerfile here, so the browser cannot be baked into them.
   */
  static final String CHROMIUM_SETUP =
      "[ -x "
          + CHROME
          + " ] && exit 0;"
          + " if ! command -v chromium > /dev/null && ! command -v chromium-browser > /dev/null; then"
          + " for i in 1 2 3 4 5; do"
          + " if command -v apk > /dev/null; then"
          + " apk add --no-cache -q chromium > /dev/null 2>&1 && break;"
          + " else (apt-get update -qq && apt-get install -y -qq chromium) > /dev/null 2>&1"
          + " && break; fi;"
          + " echo \"chromium install attempt $i failed; retrying\" >&2; sleep 3; done; fi;"
          + " browser=$(command -v chromium || command -v chromium-browser)"
          + " || { echo \"chromium missing after retries\" >&2; exit 1; };"
          + " chrome=/usr/lib/chromium/chromium;"
          + " [ -x \"$chrome\" ] || chrome=$(readlink -f \"$browser\");"
          + " printf '#!/bin/sh\\nexec %s --no-sandbox \"$@\"\\n' \"$chrome\" > "
          + CHROME
          + "; chmod +x "
          + CHROME;

  /**
   * Files the browser run needs that the generated SDK does not ship, as their absolute path in
   * the runtime container and the classpath resource they are copied from. They are written
   * outside {@code /work}, which is restored before every command.
   */
  protected Map<String, String> getBrowserFiles() {
    return Map.of();
  }

  /** {@link AbstractIntegrationSpec} requires a build command; the shared one installs Chromium. */
  @Override
  protected String[] getBuildCommands() {
    return new String[] {CHROMIUM_SETUP};
  }

  /**
   * Runs one browser suite and asserts that it passed.
   *
   * @param runCommand the command that runs the suite in Chromium, started from {@code /work}
   *     with {@link #CHROME} as the browser and the mock server's URL in {@code CHASM_HTTP_URL}
   */
  protected void assertPassesInBrowser(String runCommand) {
    Map<String, String> files = getBrowserFiles();
    if (!files.isEmpty()) {
      GenericContainer<?> container = SharedRuntimeContainer.getOrCreate(this, tempOutputDir);
      files.forEach(
          (path, resource) ->
              container.copyFileToContainer(MountableFile.forClasspathResource(resource), path));
    }

    ExecResult result = executeInRuntimeContainer(new String[] {CHROMIUM_SETUP, runCommand});

    assertThat(result.isSuccess())
        .withFailMessage("Browser suite failed:%n%s", result.output())
        .isTrue();
  }
}

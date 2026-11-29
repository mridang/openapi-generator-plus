package io.github.mridang.codegen.spec.node;

import io.github.mridang.codegen.spec.AbstractBrowserSpec;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the generated Node client in headless Chromium: the package is built as an ES module
 * package, the way a client consumes it, and bundled for the browser with esbuild (its wasm build,
 * so no native binary, and fetched for the run only, so the SDK gains no dependency). The bundle
 * imports the package entry point, so the {@code #transport} import resolves to the portable
 * client and every module the entry point loads must load in a browser. The SDK's binary values
 * are Node Buffers, so the page installs the {@code buffer} package as the global first, as the
 * Node language page tells browser users to. The page sends a request with a configured default
 * header to the mock server and checks the echo.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-node")
public class NodeBrowserSpec extends AbstractBrowserSpec implements NodeSpec {

  private static final String DIR = "/tmp/browser-run";

  @Override
  protected Map<String, String> getBrowserFiles() {
    return Map.of(
        DIR + "/page.js", "browser/node/page.js",
        DIR + "/buffer-global.js", "browser/node/buffer-global.js",
        DIR + "/run.mjs", "browser/node/run.mjs");
  }

  @Test
  void webClientShouldPassInChrome() {
    assertPassesInBrowser(
        "npm pkg set type=module && npx tsc"
            + " && npm install --prefix "
            + DIR
            + " --no-save --no-audit --no-fund --loglevel=error buffer@6.0.3"
            + " && npx --yes esbuild-wasm@0.25.12 "
            + DIR
            + "/page.js --bundle --platform=browser --format=esm --log-level=error"
            + " --outfile="
            + DIR
            + "/bundle.js"
            + " && node "
            + DIR
            + "/run.mjs "
            + DIR
            + "/bundle.js "
            + CHROME);
  }
}

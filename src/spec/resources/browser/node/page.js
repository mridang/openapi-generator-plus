/*
 * The page NodeBrowserSpec runs in headless Chromium. It is bundled for the browser from the
 * built package, so the `#transport` import resolves to the portable client the way a browser
 * bundler resolves it, and every module the package entry point loads must load in a browser.
 * The result is posted back to the runner that served the page.
 */
import "./buffer-global.js";
import { DefaultApiClient, TransportOptions } from "/work/dist/src/index.js";

const report = (ok, message) =>
  fetch("/result", { method: "POST", body: JSON.stringify({ ok, message }) });

const mockUrl = new URLSearchParams(location.search).get("mock");

try {
  const transport = TransportOptions.builder()
    .defaultHeader("X-Custom", "custom-value")
    .build();
  const client = new DefaultApiClient(transport);
  try {
    const response = await client.sendRequest(
      "GET",
      `${mockUrl}/test/echo`,
      {},
      null,
    );
    if (response.statusCode !== 200) {
      throw new Error(`expected status 200, got ${response.statusCode}`);
    }
    const header = JSON.parse(response.body).headers["x-custom"];
    if (header !== "custom-value") {
      throw new Error(`expected the echoed x-custom header, got ${header}`);
    }
  } finally {
    await client.close();
  }
  await report(true, "the web client sends a configured default header to the mock server");
} catch (error) {
  await report(false, String(error?.stack ?? error));
}

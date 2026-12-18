/*
 * Serves the bundled page to headless Chromium and exits with the result the page posts back:
 * 0 when it passed, 1 when it failed, threw while loading, or reported nothing in time.
 *
 * Usage: node run.mjs <bundle.js> <chrome executable>
 * The mock server's URL is read from CHASM_HTTP_URL and handed to the page in its query string.
 */
import { spawn } from "node:child_process";
import { readFile } from "node:fs/promises";
import { createServer } from "node:http";

const [bundlePath, chrome] = process.argv.slice(2);
const bundle = await readFile(bundlePath);
const page =
  '<!doctype html><meta charset="utf-8"><script>addEventListener("error", (e) =>' +
  ' fetch("/result", { method: "POST", body: JSON.stringify({ ok: false,' +
  ' message: `the page failed to load: ${e.message}` }) }));</script>' +
  '<script type="module" src="/bundle.js"></script>';

let browser = null;
let done = false;

function finish(ok, message) {
  if (done) {
    return;
  }
  done = true;
  console.log(`${ok ? "PASS" : "FAIL"}: ${message}`);
  browser?.kill("SIGKILL");
  process.exit(ok ? 0 : 1);
}

const server = createServer((req, res) => {
  if (req.method === "POST" && req.url === "/result") {
    let body = "";
    req.on("data", (chunk) => (body += chunk));
    req.on("end", () => {
      res.writeHead(204).end();
      const result = JSON.parse(body);
      finish(result.ok === true, result.message);
    });
    return;
  }
  if (req.url === "/bundle.js") {
    res.writeHead(200, { "Content-Type": "text/javascript" }).end(bundle);
    return;
  }
  if (req.url === "/" || req.url.startsWith("/?")) {
    res.writeHead(200, { "Content-Type": "text/html" }).end(page);
    return;
  }
  res.writeHead(404).end();
});

server.listen(0, "127.0.0.1", () => {
  const { port } = server.address();
  const mock = encodeURIComponent(process.env.CHASM_HTTP_URL ?? "");
  browser = spawn(
    chrome,
    [
      "--headless",
      "--disable-gpu",
      "--disable-dev-shm-usage",
      "--no-first-run",
      "--user-data-dir=/tmp/browser-profile",
      `http://127.0.0.1:${port}/?mock=${mock}`,
    ],
    { stdio: ["ignore", "inherit", "inherit"] },
  );
  browser.on("error", (error) => finish(false, `Chromium did not start: ${error.message}`));
  browser.on("exit", (code) =>
    finish(false, `Chromium exited with ${code} before the page reported a result`),
  );
});

setTimeout(() => finish(false, "the page reported no result within 120 seconds"), 120_000);

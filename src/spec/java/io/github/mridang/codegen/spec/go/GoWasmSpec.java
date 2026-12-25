package io.github.mridang.codegen.spec.go;

import io.github.mridang.codegen.spec.AbstractWasmSpec;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Verifies the generated Go SDK compiles for the standard Go WebAssembly targets: the browser
 * ({@code GOOS=js}, where Go's shim runs {@code net/http} on top of {@code fetch}) and WASI
 * ({@code GOOS=wasip1}). Go's {@code net/http} and the SDK's dependencies are wasm-clean, so
 * both succeed with no source changes. The TinyGo targets are in {@link GoTinyGoWasmSpec}.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-go")
public class GoWasmSpec extends AbstractWasmSpec implements GoSpec {

  @Override
  protected String[] getWasmBuildCommands() {
    return new String[] {
      "GOOS=js GOARCH=wasm go build ./...", "GOOS=wasip1 GOARCH=wasm go build ./..."
    };
  }
}

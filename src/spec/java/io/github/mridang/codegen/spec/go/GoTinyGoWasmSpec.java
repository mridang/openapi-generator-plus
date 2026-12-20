package io.github.mridang.codegen.spec.go;

import io.github.mridang.codegen.spec.AbstractWasmSpec;
import java.util.List;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Verifies the generated Go SDK compiles with TinyGo for its {@code wasm} and {@code wasip1}
 * targets, and that the TinyGo variant of the TLS-failure check classifies as the standard one
 * does. TinyGo needs a {@code main} package, so the build wraps the SDK in a one-line program.
 *
 * <p>The TinyGo image is about 2.4 GB, which is too large for the CI runners, so the spec is
 * opt-in: run it with {@code -Dwasm.tinygo=true}.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-go")
@EnabledIfSystemProperty(named = "wasm.tinygo", matches = "true")
public class GoTinyGoWasmSpec extends AbstractWasmSpec implements GoSpec {

  private static final String IMAGE = "tinygo/tinygo:0.42.0";

  @Override
  public DockerImageName getRuntimeImage() {
    return DockerImageName.parse(IMAGE);
  }

  @Override
  public String getDockerImage() {
    return IMAGE;
  }

  @Override
  public String getImageVariant() {
    return "-tinygo";
  }

  @Override
  public List<String> getSetupCommands() {
    return List.of("find .out/reports -mindepth 1 -delete 2>/dev/null; true", "go mod tidy -diff");
  }

  @Override
  protected String[] getWasmBuildCommands() {
    return new String[] {
      "go test -tags tinygo -run TlsFailure ./pkg",
      "mkdir -p cmd/wasmcheck && printf 'package main\\n\\nimport _ \"petstore/pkg\"\\n\\nfunc main() {}\\n'"
          + " > cmd/wasmcheck/main.go",
      "tinygo build -target wasm -o /tmp/wasmcheck.wasm ./cmd/wasmcheck",
      "tinygo build -target wasip1 -o /tmp/wasmcheck-wasip1.wasm ./cmd/wasmcheck"
    };
  }
}

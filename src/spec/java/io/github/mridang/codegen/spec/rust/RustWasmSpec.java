package io.github.mridang.codegen.spec.rust;

import io.github.mridang.codegen.spec.AbstractWasmSpec;
import java.util.List;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Verifies the generated Rust SDK compiles for {@code wasm32-unknown-unknown}, where reqwest runs on
 * the browser's {@code fetch} (D299). The check is a {@code cargo check} of the library: nothing
 * runs in a browser. {@code wasm32-wasip1} is not checked, because reqwest has no web client for it.
 *
 * <p>The Rust image and its toolchain are large, so the spec is opt-in: run it with {@code
 * -Dwasm.rust=true}.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-rust")
@EnabledIfSystemProperty(named = "wasm.rust", matches = "true")
public class RustWasmSpec extends AbstractWasmSpec implements RustSpec {

  @Override
  public String getImageVariant() {
    return "-wasm";
  }

  @Override
  public List<String> getSetupCommands() {
    return List.of(
        "find .out/reports -mindepth 1 -delete 2>/dev/null; true",
        "rustup target add wasm32-unknown-unknown");
  }

  @Override
  protected String[] getWasmBuildCommands() {
    return new String[] {"cargo check --lib --target wasm32-unknown-unknown"};
  }
}

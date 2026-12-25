package io.github.mridang.codegen.spec.csharp;

import io.github.mridang.codegen.spec.AbstractWasmSpec;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Verifies the generated C# SDK compiles for the .NET WebAssembly targets: {@code browser-wasm}
 * (the SDK checked with the browser platform analyzer, CA1416, then a Blazor WebAssembly app that
 * references it) and {@code wasi-wasm} (a console app that references it). The check is a compile:
 * nothing runs in a browser or under a WASI host. The WASI build is compile-only; the SDK's HTTP
 * transport is not expected to run there, because it uses {@code BrotliStream} and {@code
 * System.Net.Mime.ContentType}, which the analyzer reports as unsupported on WASI. The browser
 * transport is the one that is run through (D299, D301).
 *
 * <p>The .NET WebAssembly workloads and the browser runtime pack are large, so the spec is opt-in:
 * run it with {@code -Dwasm.csharp=true}.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-csharp")
@EnabledIfSystemProperty(named = "wasm.csharp", matches = "true")
public class CSharpWasmSpec extends AbstractWasmSpec implements CSharpSpec {

  private static final String WORK = "/tmp/wasm";

  private static final String PLATFORM_PROPS =
      "<Project><ItemGroup><SupportedPlatform Include=\"browser\" /></ItemGroup></Project>";

  private static final String BLAZOR_PROJECT =
      "<Project Sdk=\"Microsoft.NET.Sdk.BlazorWebAssembly\">\n"
          + "  <PropertyGroup>\n"
          + "    <TargetFramework>net10.0</TargetFramework>\n"
          + "    <Nullable>enable</Nullable>\n"
          + "    <ImplicitUsings>enable</ImplicitUsings>\n"
          + "  </PropertyGroup>\n"
          + "  <ItemGroup>\n"
          + "    <PackageReference Include=\"Microsoft.AspNetCore.Components.WebAssembly\""
          + " Version=\"$(BundledNETCoreAppPackageVersion)\" />\n"
          + "    <ProjectReference Include=\"/work/src/PetstoreClient/PetstoreClient.csproj\" />\n"
          + "  </ItemGroup>\n"
          + "</Project>\n";

  private static final String BLAZOR_PROGRAM =
      """
      using Microsoft.AspNetCore.Components.WebAssembly.Hosting;
      using PetstoreClient;
      using PetstoreClient.Api;

      WebAssemblyHostBuilder builder = WebAssemblyHostBuilder.CreateDefault(args);
      DefaultApiClient client = new(TransportOptions.Builder().Build());
      StoreApi store = new(client, Configuration.DefaultConfiguration());
      await builder.Build().RunAsync();
      """;

  private static final String WASI_PROJECT =
      """
      <Project Sdk="Microsoft.NET.Sdk">
        <PropertyGroup>
          <OutputType>Exe</OutputType>
          <TargetFramework>net10.0</TargetFramework>
          <RuntimeIdentifier>wasi-wasm</RuntimeIdentifier>
          <Nullable>enable</Nullable>
          <ImplicitUsings>enable</ImplicitUsings>
        </PropertyGroup>
        <ItemGroup>
          <ProjectReference Include="/work/src/PetstoreClient/PetstoreClient.csproj" />
        </ItemGroup>
      </Project>
      """;

  private static final String WASI_PROGRAM =
      """
      using PetstoreClient;
      using PetstoreClient.Api;

      DefaultApiClient client = new(TransportOptions.Builder().Build());
      StoreApi store = new(client, Configuration.DefaultConfiguration());
      Console.WriteLine(store is null ? "no client" : "client built");
      """;

  /**
   * Writes {@code content} to {@code path} inside the container. The content is single-quoted, so
   * it must not contain a single quote; the project and source text used here has none.
   */
  private static String writeFile(String path, String content) {
    return "mkdir -p " + path.substring(0, path.lastIndexOf('/'))
        + " && printf '%s' '" + content + "' > " + path;
  }

  @Override
  public String getImageVariant() {
    return "-wasm";
  }

  @Override
  public List<String> getSetupCommands() {
    return Stream.concat(
            CSharpSpec.super.getSetupCommands().stream(),
            Stream.of("dotnet workload install wasm-tools wasi-experimental"))
        .collect(Collectors.toList());
  }

  @Override
  protected String[] getWasmBuildCommands() {
    return new String[] {
      writeFile(WORK + "/browser-platform.props", PLATFORM_PROPS)
          + " && dotnet build /work/src/PetstoreClient/PetstoreClient.csproj -r browser-wasm -c"
          + " Release -p:CustomBeforeMicrosoftCommonProps=" + WORK + "/browser-platform.props",
      writeFile(WORK + "/blazor/Blazor.csproj", BLAZOR_PROJECT)
          + " && " + writeFile(WORK + "/blazor/Program.cs", BLAZOR_PROGRAM)
          + " && dotnet build " + WORK + "/blazor/Blazor.csproj -c Release",
      writeFile(WORK + "/wasi/Wasi.csproj", WASI_PROJECT)
          + " && " + writeFile(WORK + "/wasi/Program.cs", WASI_PROGRAM)
          + " && dotnet build " + WORK + "/wasi/Wasi.csproj -c Release"
    };
  }
}

package io.github.mridang.codegen.spec.csharp;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.spec.AbstractIntegrationSpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Verifies the generated C# SDK works when a consuming application is published with {@code
 * PublishTrimmed} (Release Blazor WebAssembly, single-file, etc.) and with {@code PublishAot}.
 *
 * <p>Both remove code at publish time, a hazard neither the compiler nor a test run on the JIT can
 * catch: System.Text.Json falls back to reflection there, and an application published this way has
 * none. The SDK therefore reads and writes every type through its generated {@code
 * ModelJsonContext}.
 *
 * <p>The check publishes a small consumer (named {@code PetstoreClient.Test} so the SDK's {@code
 * InternalsVisibleTo} grant exposes {@code ObjectSerializer}) with every trim and AOT warning of
 * the SDK as an error, then runs it. The consumer covers one value of each kind the serializer
 * handles apart: a model, its enums, defaults, unions, a discriminated base, maps, sets, free-form
 * values, typed additional properties and the three states of a PATCH body.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-csharp")
public class CSharpTrimmedSpec extends AbstractIntegrationSpec implements CSharpSpec {

  /** The consumer project. TrimmerSingleWarn is off so a warning names its member. */
  private static final String PROJECT =
      """
      <Project Sdk="Microsoft.NET.Sdk">
        <PropertyGroup>
          <OutputType>Exe</OutputType>
          <TargetFramework>net10.0</TargetFramework>
          <Nullable>enable</Nullable>
          <ImplicitUsings>enable</ImplicitUsings>
          <AssemblyName>PetstoreClient.Test</AssemblyName>
          <TreatWarningsAsErrors>true</TreatWarningsAsErrors>
          <TrimmerSingleWarn>false</TrimmerSingleWarn>
        </PropertyGroup>
        <ItemGroup>
          <ProjectReference Include="/work/src/PetstoreClient/PetstoreClient.csproj" />
        </ItemGroup>
      </Project>
      """;

  /** The consumer, which exits non-zero when a value does not survive the round trip. */
  private static final String PROGRAM =
      """
      using System.Text.Json;
      using System.Text.Json.Nodes;
      using PetstoreClient;
      using PetstoreClient.Errors;
      using PetstoreClient.Models;

      ObjectSerializer serializer = new();
      int failures = 0;

      void Check(string name, string expected, Func<string> write)
      {
          string actual;
          try
          {
              actual = write();
          }
          catch (SerializationException e)
          {
              actual = e.Message;
          }
          if (actual != expected)
          {
              failures++;
              Console.WriteLine($"FAIL {name}: expected {expected} but got {actual}");
          }
      }

      void RoundTrip<T>(string name, string json) =>
          Check(name, json, () => serializer.Serialize(serializer.Deserialize<T>(json)));

      Check("reflection is off", "False", () => JsonSerializer.IsReflectionEnabledByDefault.ToString());

      RoundTrip<Pet>(
          "model",
          "{\\"id\\":7,\\"name\\":\\"Rex\\",\\"photoUrls\\":[\\"http://x/y.png\\"],\\"tags\\":[{\\"id\\":1,\\"name\\":\\"t\\"}],\\"status\\":\\"sold\\"}");
      RoundTrip<List<Pet>>("list of models", "[{\\"name\\":\\"Rex\\",\\"photoUrls\\":[]}]");
      RoundTrip<PetFood>("discriminated base", "{\\"foodType\\":\\"dry\\",\\"weightKg\\":1.5}");
      RoundTrip<IdOrCode>("union", "\\"abc\\"");
      Check("default of an absent property", "3", () => $"{serializer.Deserialize<Defaults>("{}")!.Retries}");
      Check("enum as text", "red", () => ObjectSerializer.Stringify(Swatch.Red));
      Check("set", "[\\"a\\",\\"b\\"]", () => serializer.Serialize(new HashSet<string> { "b", "a" }));
      Check(
          "free-form values",
          "{\\"a\\":{\\"d\\":2.5,\\"z\\":null},\\"b\\":1,\\"l\\":[\\"x\\",true],\\"n\\":{\\"q\\":[1,2]}}",
          () => serializer.Serialize(new Dictionary<string, object?>
          {
              ["n"] = JsonNode.Parse("{\\"q\\":[1,2]}"),
              ["b"] = 1,
              ["a"] = new Dictionary<string, object?> { ["z"] = null, ["d"] = 2.5 },
              ["l"] = new List<object> { "x", true },
          }));
      Check(
          "undeclared properties",
          "{\\"label\\":\\"x\\",\\"extra\\":\\"y\\"}",
          () => serializer.Serialize(serializer.Deserialize<Freeform>("{\\"label\\":\\"x\\",\\"extra\\":\\"y\\"}")));
      // InsuredFor has a converter of its own inside the three states; Weight stays absent.
      string patch = "{\\"nickname\\":null,\\"insuredFor\\":\\"12.5\\"}";
      Check(
          "three states of a PATCH body",
          patch,
          () => serializer.Serialize(new PetProfileUpdate { Nickname = null, InsuredFor = 12.5m }));
      Check(
          "three states read back",
          "True 12.5 True",
          () =>
          {
              PetProfileUpdate update = serializer.Deserialize<PetProfileUpdate>(patch)!;
              return $"{update.Nickname.IsNull} {update.InsuredFor.Value} {update.Weight.IsAbsent}";
          });
      Check(
          "null of a required property",
          "refused",
          () =>
          {
              try
              {
                  return serializer.Deserialize<Pet>("{\\"name\\":null,\\"photoUrls\\":[]}")!.Name;
              }
              catch (SerializationException)
              {
                  return "refused";
              }
          });

      // The convenience constructor still compiles and runs.
      Pet made = new("Buddy", new HashSet<string> { "http://a/b.png" });
      Check("constructor", "{\\"name\\":\\"Buddy\\",\\"photoUrls\\":[\\"http://a/b.png\\"]}", () => serializer.Serialize(made));

      Console.WriteLine(failures == 0 ? "ROUNDTRIP OK" : $"{failures} failures");
      return failures;
      """;

  private static String write(String file, String content) {
    final String encoded =
        Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8));
    return "echo '" + encoded + "' | base64 -d > " + file;
  }

  /**
   * One shell command: writes the consumer, derives the Alpine RID of the architecture CI runs on,
   * publishes it against the generated SDK and runs it, so the exit code is the pass/fail signal.
   */
  private static String[] publishAndRun(String folder, String options) {
    final String script =
        String.join(
            " && ",
            "mkdir -p " + folder,
            write(folder + "/Consumer.csproj", PROJECT),
            write(folder + "/Program.cs", PROGRAM),
            "RID=linux-musl-$(uname -m | sed 's/x86_64/x64/;s/aarch64/arm64/')",
            "dotnet publish " + folder + "/Consumer.csproj -c Release -r \"$RID\" " + options,
            folder + "/bin/Release/net10.0/\"$RID\"/publish/PetstoreClient.Test");
    return new String[] {script};
  }

  @Override
  protected String[] getBuildCommands() {
    return publishAndRun("/tmp/consumer", "--self-contained -p:PublishTrimmed=true -p:TrimMode=full");
  }

  private void assertRoundTrips(String how, String... commands) {
    ExecResult result = executeInRuntimeContainer(commands);

    assertThat(result.isSuccess())
        .withFailMessage("Generated C# SDK fails when published %s:\n%s", how, result.output())
        .isTrue();
    assertThat(result.output())
        .withFailMessage("The %s consumer did not complete:\n%s", how, result.output())
        .contains("ROUNDTRIP OK");
  }

  @Test
  void generatedCodeShouldRoundTripWhenTrimmed() {
    assertRoundTrips("trimmed", getBuildCommands());
  }

  /** The SDK image has no linker, so the native toolchain Microsoft names for Alpine is added first. */
  @Test
  void generatedCodeShouldRoundTripWhenPublishedWithNativeAot() {
    final String[] publish = publishAndRun("/tmp/consumer-aot", "-p:PublishAot=true");
    assertRoundTrips(
        "with Native AOT",
        "for i in 1 2 3 4 5; do apk add --no-cache clang build-base zlib-dev && break; sleep 3; done && "
            + publish[0]);
  }
}

package io.github.mridang.codegen.spec.java;

import io.github.mridang.codegen.spec.AbstractWasmSpec;
import java.util.List;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Verifies the generated Java SDK builds ahead of time with GraalVM native-image and that the
 * binary runs: a small program in the invoker package round-trips a union, a tuple and an enum,
 * and fetches a model through the client from a loopback HTTP server, which exercises the
 * reflection metadata in {@code META-INF/native-image}.
 *
 * <p>The same check was tried against Graal's experimental wasm backend ({@code native-image
 * --tool:svm-wasm}, Oracle GraalVM 25, binaryen 120). A minimal program that uses only the models
 * and the object mapper builds to WebAssembly. The full client does not: the backend cannot
 * analyse {@code Thread.isInterrupted} reached from the JDK's HTTP client and its threads, so
 * that failure is Graal's, not the SDK's. It is recorded on issue 514 and is not gated here.
 *
 * <p>The GraalVM image is large and needs several gigabytes to build, so the spec is opt-in: run
 * it with {@code -Dwasm.graal=true}.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-java")
@EnabledIfSystemProperty(named = "wasm.graal", matches = "true")
public class JavaGraalWasmSpec extends AbstractWasmSpec implements JavaSpec {

  private static final String IMAGE = "container-registry.oracle.com/graalvm/native-image:25";

  private static final String PROBE_SOURCE =
      String.join(
          "",
          "package com.example.petstore;\n",
          "",
          "import com.example.petstore.models.Color;\n",
          "import com.example.petstore.models.GeoPoint;\n",
          "import com.example.petstore.models.Pet;\n",
          "import com.example.petstore.models.Vehicle;\n",
          "import com.fasterxml.jackson.databind.ObjectMapper;\n",
          "import com.sun.net.httpserver.HttpServer;\n",
          "import java.net.InetSocketAddress;\n",
          "import java.nio.charset.StandardCharsets;\n",
          "import java.util.Set;\n",
          "",
          "public final class NativeProbe {\n",
          "  public static void main(String[] args) throws Exception {\n",
          "    ObjectMapper mapper = ObjectSerializer.createDefaultObjectMapper();\n",
          "    Vehicle vehicle = mapper.readValue(\n",
          "        \"{\\\"vehicleType\\\":\\\"car\\\",\\\"plate\\\":\\\"AB1\\\",\\\"doorCount\\\":4}\", Vehicle.class);\n",
          "    System.out.println(\"union: \" + mapper.writeValueAsString(vehicle));\n",
          "    System.out.println(\"enum: \" + mapper.writeValueAsString(Color.class.getEnumConstants()[0]));\n",
          "    System.out.println(\"tuple: \" + mapper.writeValueAsString(\n",
          "        mapper.readValue(\"[1.5,2.5,\\\"x\\\"]\", GeoPoint.class)));\n",
          "    System.out.println(\"pet: \" + mapper.writeValueAsString(new Pet(\"rex\", Set.of(\"http://u\"))));\n",
          "    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);\n",
          "    server.createContext(\"/\", exchange -> {\n",
          "      byte[] body = \"{\\\"id\\\":1,\\\"name\\\":\\\"rex\\\",\\\"photoUrls\\\":[\\\"http://u\\\"]}\"\n",
          "          .getBytes(StandardCharsets.UTF_8);\n",
          "      exchange.getResponseHeaders().add(\"Content-Type\", \"application/json\");\n",
          "      exchange.sendResponseHeaders(200, body.length);\n",
          "      exchange.getResponseBody().write(body);\n",
          "      exchange.close();\n",
          "    });\n",
          "    server.start();\n",
          "    try {\n",
          "      Client client = Client.builder(\"http://localhost:\" + server.getAddress().getPort()).build();\n",
          "      System.out.println(\"fetched: \" + client.getPet().getPetById(1L, null).name);\n",
          "    } finally {\n",
          "      server.stop(0);\n",
          "    }\n",
          "  }\n",
          "}\n");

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
    return "-graal";
  }

  /* The image starts native-image, so the shell runs the keep-alive command the container is given. */
  @Override
  public List<String> getEntrypoint() {
    return List.of("/bin/sh", "-c", "exec \"$@\"", "sh");
  }

  /* The GraalVM image is Oracle Linux with no Maven, so Maven comes from the distribution. */
  @Override
  public List<String> getSetupCommands() {
    return List.of(
        "for i in 1 2 3 4 5; do microdnf -y install maven && break;"
            + " echo \"microdnf attempt $i failed; retrying\" >&2; sleep 3; done;"
            + " command -v mvn > /dev/null || { echo \"mvn missing after retries\" >&2; exit 1; }");
  }

  @Override
  protected String[] getWasmBuildCommands() {
    return new String[] {
      "mvn -B -q compile dependency:copy-dependencies -DoutputDirectory=target/deps"
          + " -DincludeScope=runtime",
      "mkdir -p target/probe/com/example/petstore && cat > target/probe/com/example/petstore/NativeProbe.java <<'PROBE'\n"
          + PROBE_SOURCE
          + "PROBE\n"
          + "javac -d target/probe-classes -cp \"target/classes:target/deps/*\""
          + " target/probe/com/example/petstore/NativeProbe.java",
      "mkdir -p target/aot && native-image --no-fallback --add-modules=jdk.httpserver"
          + " -cp \"target/classes:target/probe-classes:target/deps/*\""
          + " -o target/aot/petstore-probe com.example.petstore.NativeProbe",
      "timeout 300 target/aot/petstore-probe > target/aot/run.out 2>&1"
          + " && grep -q '^union: ' target/aot/run.out"
          + " && grep -q '^fetched: rex$' target/aot/run.out"
    };
  }
}

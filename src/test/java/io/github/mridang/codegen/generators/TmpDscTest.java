package io.github.mridang.codegen.generators;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
class TmpDscTest {
  @Test void gen() throws Exception {
    ClientGenerator.generateClient("java-plus", Map.of("modelPackage","m","apiPackage","a","invokerPackage","i"),
      Path.of("/private/tmp/claude-501/s/510884595579/scratchpad/dsc/out"), "/private/tmp/claude-501/s/510884595579/scratchpad/dsc/spec.yaml");
  }
}

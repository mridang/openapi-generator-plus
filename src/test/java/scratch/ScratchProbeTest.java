package scratch;

import io.github.mridang.codegen.generators.ProbeGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ScratchProbeTest {
    @Test
    void probe() throws Exception {
        String dir = System.getProperty("probe.dir", "/tmp/probe");
        String gen = System.getProperty("probe.gen", "node-plus");
        Path d = Path.of(dir);
        Files.createDirectories(d);
        String text = ProbeGenerator.generateText(gen, Files.readString(d.resolve("in.yaml")), d);
        Files.writeString(d.resolve("all.txt"), text);
    }
}

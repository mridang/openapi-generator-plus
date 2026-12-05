package io.github.mridang.codegen.spec.python;

import io.github.mridang.codegen.spec.AbstractExamplesSpec;
import io.github.mridang.codegen.spec.fences.Fence;
import io.github.mridang.codegen.spec.fences.HarnessFile;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Builds the Python quickstart, runs it against the mock server and compiles every {@code python}
 * fence of the README and SKILLS files as a plain script, then type-checks them. Both a {@code file}
 * and a {@code statements} fence are written as a module with no wrapper, so a top-level {@code
 * await} or {@code return} is a syntax error here, as it is for a reader who pastes it into a file.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-python")
public class PythonExamplesSpec extends AbstractExamplesSpec implements PythonSpec {

  @Override
  protected String getFenceLanguage() {
    return "python";
  }

  @Override
  protected List<HarnessFile> wrap(List<Fence> fences) {
    List<HarnessFile> files = new ArrayList<>();
    for (Fence fence : fences) {
      String path = ".out/fences/fence_" + fenceName(fence) + ".py";
      files.add(new HarnessFile(path, fence.body()));
    }
    return files;
  }

  @Override
  protected String[] getFenceBuildCommands() {
    return new String[] {"python -m py_compile .out/fences/*.py", "mypy .out/fences/"};
  }
}

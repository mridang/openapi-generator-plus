package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import io.github.mridang.codegen.generators.files.GenerationPool;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Covers the bound on how many formatter containers run at once. */
class DockerFormatterTest {

  @Test
  @DisplayName("a skipped formatter is reported under a logger the command line prints the warnings of")
  void aSkippedFormatterIsReported() {
    assertTrue(DockerFormatter.LOGGER_NAME.startsWith("org.openapitools."));
  }

  @Test
  @DisplayName("formatters run side by side but never more than the parallelism limit")
  void formattersRunConcurrentlyUpToTheLimit() throws InterruptedException {
    final int callers = DockerFormatter.PARALLELISM * 3;
    final AtomicInteger active = new AtomicInteger();
    final AtomicInteger peak = new AtomicInteger();
    final CountDownLatch done = new CountDownLatch(callers);
    for (int i = 0; i < callers; i++) {
      final Thread thread =
          new Thread(
              () -> {
                DockerFormatter.inSlot(
                    () -> {
                      peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                      try {
                        Thread.sleep(50);
                      } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                      }
                      active.decrementAndGet();
                      return null;
                    });
                done.countDown();
              });
      thread.start();
    }
    done.await();
    assertTrue(peak.get() <= DockerFormatter.PARALLELISM, "peak " + peak.get());
    if (DockerFormatter.PARALLELISM > 1) {
      assertTrue(peak.get() > 1, "formatters should overlap, peak was " + peak.get());
    }
    assertEquals(0, active.get());
  }

  @Test
  @DisplayName("a failure names the error the formatter printed before its last output")
  void failureMessageKeepsErrorsAboveTheTail() {
    final List<String> output = new ArrayList<>();
    output.add("[error] src/models/file-full.ts: SyntaxError: ',' expected. (488:21)");
    for (int i = 0; i < 100; i++) {
      output.add("src/models/model-" + i + ".ts 3ms");
    }
    final String message =
        DockerFormatter.failureMessage("node:24", "/out/node", 2, output);
    assertTrue(message.contains("exited with code 2"), message);
    assertTrue(message.contains("SyntaxError"), message);
    assertTrue(message.contains("Last output:"), message);
  }

  @Test
  @DisplayName("a failure keeps the real error lines and skips source lines that only mention errors")
  void failureMessageIgnoresErrorsPackageLines() {
    final List<String> output = new ArrayList<>();
    output.add("error: Failed to parse stripe_api/api/options/get_accounts_options.py:13:64");
    output.add("  |");
    output.add("56 | from ..errors import ApiException");
    output.add("[error] src/api/x.ts: SyntaxError: ',' expected. (488:21)");
    for (int i = 0; i < 100; i++) {
      output.add("src/models/model-" + i + ".ts 3ms");
    }
    final String message =
        DockerFormatter.failureMessage("python:3-slim", "/out/python", 2, output);
    assertTrue(message.contains("error: Failed to parse"), message);
    assertTrue(message.contains("[error] src/api/x.ts"), message);
    assertFalse(message.contains("from ..errors import"), message);
  }

  @Test
  @DisplayName("a failure whose formatter printed nothing says so rather than leaving an empty tail")
  void failureMessageSaysWhenNothingWasPrinted() {
    final String message =
        DockerFormatter.failureMessage("node:24", "/out/node", 2, List.of());
    assertTrue(message.contains("printed nothing"), message);
    assertFalse(message.contains("Last output:"), message);
  }

  @Test
  @DisplayName("a language that waits in a formatter slot does not hold the only pool worker")
  void aWaitingFormatterDoesNotTakeTheWorkerOfTheOtherLanguages() {
    final GenerationPool pool = GenerationPool.create(1);
    try {
      final CountDownLatch otherRan = new CountDownLatch(1);
      final List<Boolean> results =
          pool.map(
              List.of(0, 1),
              element ->
                  element == 0
                      ? DockerFormatter.inSlot(
                          () -> {
                            try {
                              return otherRan.await(20, TimeUnit.SECONDS);
                            } catch (InterruptedException e) {
                              Thread.currentThread().interrupt();
                              return false;
                            }
                          })
                      : countDownAndTrue(otherRan));
      assertEquals(List.of(true, true), results);
    } finally {
      pool.shutdown();
    }
  }

  private static boolean countDownAndTrue(CountDownLatch latch) {
    latch.countDown();
    return true;
  }
}

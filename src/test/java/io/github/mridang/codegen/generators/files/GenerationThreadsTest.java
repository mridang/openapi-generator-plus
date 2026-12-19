package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock(value = "system-property-codegen.threads", mode = ResourceAccessMode.READ_WRITE)
class GenerationThreadsTest {

    @AfterEach
    void clear() {
        System.clearProperty(GenerationThreads.PROPERTY);
    }

    @Test
    void withNothingSetItIsTheNumberOfProcessors() {
        System.clearProperty(GenerationThreads.PROPERTY);
        assertEquals(Runtime.getRuntime().availableProcessors(), GenerationThreads.resolve(null));
    }

    @Test
    void theOptionWinsOverTheSystemProperty() {
        System.setProperty(GenerationThreads.PROPERTY, "3");
        assertEquals(5, GenerationThreads.resolve("5"));
        assertEquals(3, GenerationThreads.resolve(null));
        assertEquals(3, GenerationThreads.resolve(" "));
    }

    @Test
    void oneMeansTheOldBehaviour() {
        assertEquals(1, GenerationThreads.resolve(1));
    }

    @Test
    void aValueThatIsNotAPositiveWholeNumberIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> GenerationThreads.resolve("0"));
        assertThrows(IllegalArgumentException.class, () -> GenerationThreads.resolve("-2"));
        assertThrows(IllegalArgumentException.class, () -> GenerationThreads.resolve("many"));
    }
}

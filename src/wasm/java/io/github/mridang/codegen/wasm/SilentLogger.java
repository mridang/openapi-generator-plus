package io.github.mridang.codegen.wasm;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import java.util.ResourceBundle;

/**
 * The platform logger of the image, which writes nothing. The JVM finds the logger of a library through the frame of
 * the caller, and WebAssembly gives a program no way to look at its own frames.
 */
final class SilentLogger implements System.Logger {

    static final System.Logger INSTANCE = new SilentLogger();

    private SilentLogger() {
    }

    @Override
    public String getName() {
        return "silent";
    }

    @Override
    public boolean isLoggable(Level level) {
        return false;
    }

    @Override
    public void log(Level level, ResourceBundle bundle, String message, Throwable thrown) {
        // Nothing is written.
    }

    @Override
    public void log(Level level, ResourceBundle bundle, String format, Object... params) {
        // Nothing is written.
    }
}

/** Gives every library the {@link SilentLogger}. */
@TargetClass(System.class)
final class TargetSystem {

    private TargetSystem() {
    }

    @Substitute
    static System.Logger getLogger(String name) {
        return SilentLogger.INSTANCE;
    }
}

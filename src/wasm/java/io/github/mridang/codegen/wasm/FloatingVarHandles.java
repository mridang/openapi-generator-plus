package io.github.mridang.codegen.wasm;

import com.google.errorprone.annotations.DoNotCall;
import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import java.lang.invoke.VarHandle;

/**
 * Takes the atomic exchange of {@code float} and {@code double} fields out of the image. The WebAssembly backend of
 * GraalVM 25 stops with "unhandled compare" on them. They are compiled because a library looks a field up by name,
 * and nothing here calls them, so a call fails instead of the build.
 */
final class FloatingVarHandles {

    private FloatingVarHandles() {
    }

    static UnsupportedOperationException unsupported() {
        return new UnsupportedOperationException("The atomic exchange of a floating-point field in WebAssembly");
    }
}

@TargetClass(className = "java.lang.invoke.VarHandleDoubles$FieldInstanceReadWrite")
final class TargetDoublesFieldInstance {

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static boolean compareAndSet(VarHandle handle, Object holder, double expected, double value) {
        throw FloatingVarHandles.unsupported();
    }

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static double compareAndExchange(VarHandle handle, Object holder, double expected, double value) {
        throw FloatingVarHandles.unsupported();
    }
}

@TargetClass(className = "java.lang.invoke.VarHandleDoubles$FieldStaticReadWrite")
final class TargetDoublesFieldStatic {

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static boolean compareAndSet(VarHandle handle, double expected, double value) {
        throw FloatingVarHandles.unsupported();
    }

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static double compareAndExchange(VarHandle handle, double expected, double value) {
        throw FloatingVarHandles.unsupported();
    }
}

@TargetClass(className = "java.lang.invoke.VarHandleFloats$FieldInstanceReadWrite")
final class TargetFloatsFieldInstance {

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static boolean compareAndSet(VarHandle handle, Object holder, float expected, float value) {
        throw FloatingVarHandles.unsupported();
    }

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static float compareAndExchange(VarHandle handle, Object holder, float expected, float value) {
        throw FloatingVarHandles.unsupported();
    }
}

@TargetClass(className = "java.lang.invoke.VarHandleFloats$FieldStaticReadWrite")
final class TargetFloatsFieldStatic {

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static boolean compareAndSet(VarHandle handle, float expected, float value) {
        throw FloatingVarHandles.unsupported();
    }

    @Substitute
    @DoNotCall("There is no such operation in WebAssembly")
    static float compareAndExchange(VarHandle handle, float expected, float value) {
        throw FloatingVarHandles.unsupported();
    }
}

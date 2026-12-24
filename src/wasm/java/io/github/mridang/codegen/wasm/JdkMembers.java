package io.github.mridang.codegen.wasm;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.InaccessibleObjectException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import javax.annotation.Nullable;

/**
 * Keeps the private parts of the Java class library private in the image. A template that asks for {@code value}
 * while a {@code Boolean} is the current value means the value of the object around it: a JVM refuses access to the
 * private field {@code Boolean.value}, and JMustache looks further out. An image refuses nothing, so the template would
 * print the wrong value. The check here is the one a JVM makes for a package that is exported and not opened.
 */
final class JdkMembers {

    private JdkMembers() {
    }

    /**
     * Makes a member accessible, as the JVM would.
     *
     * @param member the field or method
     * @param <T> its type
     * @return the member
     * @throws InaccessibleObjectException when the JVM would throw it
     */
    static <T extends AccessibleObject & Member> T open(T member) {
        final Class<?> type = member.getDeclaringClass();
        final boolean ofJdk = type.getName().startsWith("java.") || type.getName().startsWith("jdk.")
                || type.getName().startsWith("sun.");
        if (ofJdk && !(Modifier.isPublic(type.getModifiers()) && Modifier.isPublic(member.getModifiers()))) {
            throw new InaccessibleObjectException("Not open: " + member);
        }
        member.setAccessible(true);
        return member;
    }
}

/** Reads the members of a value for the templates. */
@TargetClass(className = "com.samskivert.mustache.DefaultCollector")
final class TargetDefaultCollector {

    /** Its caller catches the refusal and looks on, as in a JVM. */
    @Substitute
    @SuppressWarnings("UnusedMethod")
    private Method makeAccessible(Method method) {
        return JdkMembers.open(method);
    }

    @Substitute
    @Nullable
    Field getField(Class<?> type, String name) {
        Class<?> owner = type;
        while (owner != null && owner != Object.class) {
            try {
                return JdkMembers.open(owner.getDeclaredField(name));
            } catch (NoSuchFieldException | InaccessibleObjectException e) {
                owner = owner.getSuperclass();
            }
        }
        return null;
    }
}

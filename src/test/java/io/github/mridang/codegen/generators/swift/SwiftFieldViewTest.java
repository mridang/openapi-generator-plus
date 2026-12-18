package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The choices of a field view are exercised end to end by the goldens; this pins their contract. */
class SwiftFieldViewTest {

    @Test
    void everyChoiceIsAListATemplateLoopsOver() {
        int choices = 0;
        for (Method method : SwiftFieldView.class.getDeclaredMethods()) {
            if (method.getName().endsWith("Reads") || method.getName().endsWith("Writes")
                    || method.getName().endsWith("Checks") || method.getName().endsWith("Containers")) {
                assertTrue(List.class.isAssignableFrom(method.getReturnType()), method.getName());
                choices++;
            }
        }
        assertTrue(choices > 25);
    }

    @Test
    void noChoiceIsABoolean() {
        for (Method method : SwiftFieldView.class.getMethods()) {
            if (method.getDeclaringClass() == SwiftFieldView.class) {
                assertFalse(method.getReturnType() == boolean.class && !"equals".equals(method.getName()),
                        method.getName());
            }
        }
    }
}

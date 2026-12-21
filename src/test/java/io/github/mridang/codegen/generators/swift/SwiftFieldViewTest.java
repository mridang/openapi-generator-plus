package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The choices of a field view are exercised end to end by the goldens; this pins their contract. */
class SwiftFieldViewTest {

    @Test
    void aRedactedPropertyMirrorsItsMask() {
        assertEquals("\"***\" as Any", SwiftFieldView.mirroredValue(true, "password"));
        assertEquals("name as Any", SwiftFieldView.mirroredValue(false, "name"));
    }

    @Test
    void everyChoiceIsAListATemplateLoopsOver() {
        int choices = 0;
        for (Method method : SwiftFieldView.class.getDeclaredMethods()) {
            if (method.getName().endsWith("Reads") || method.getName().endsWith("Writes")
                    || method.getName().endsWith("Checks") || method.getName().endsWith("Containers")) {
                assertTrue(
                        List.class.isAssignableFrom(method.getReturnType()) || method.getReturnType() == boolean.class
                                || method.getReturnType() == String.class,
                        method.getName());
                choices++;
            }
        }
        assertTrue(choices > 25);
    }
}

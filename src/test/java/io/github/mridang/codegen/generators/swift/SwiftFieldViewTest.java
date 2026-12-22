package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The choices of a field view are exercised end to end by the goldens; this pins their contract. */
class SwiftFieldViewTest {

    @Test
    void aRedactedPropertyMirrorsItsMask() {
        assertEquals("\"***\" as Any", SwiftFieldView.mirroredValue(true, "password"));
        assertEquals("name as Any", SwiftFieldView.mirroredValue(false, "name"));
    }

    @Test
    void anInitialiserParameterDefaultsToItsSchemaDefaultThenToNilWhenOptional() {
        assertEquals(" = 3", SwiftFieldView.initDefault("3", true));
        assertEquals(" = 3", SwiftFieldView.initDefault("3", false));
        assertEquals(" = nil", SwiftFieldView.initDefault(null, false));
        assertEquals("", SwiftFieldView.initDefault(null, true));
    }

    @Test
    void aTupleElementIsReachedByItsIndex() {
        assertEquals(List.of(".0", ".1"), SwiftFieldView.memberAccess(List.of("0", "1")));
    }

    @Test
    void aTupleIsComparedByItsArityAndAnyOtherPropertyByEquality() {
        assertEquals("ObjectSerializer.sameTuple3(lhs.pair, rhs.pair)", SwiftFieldView.equality("pair", 3));
        assertEquals("lhs.name == rhs.name", SwiftFieldView.equality("name", null));
        assertEquals("lhs.`default` == rhs.`default`", SwiftFieldView.equality("`default`", null));
    }

    @Test
    void everyChoiceIsReadByATemplateTheWayItsTypeSays() throws IOException {
        final String templates = templates();
        int choices = 0;
        for (Method method : SwiftFieldView.class.getDeclaredMethods()) {
            final String name = method.getName();
            if (!(name.endsWith("Reads") || name.endsWith("Writes") || name.endsWith("Checks")
                    || name.endsWith("Containers"))) {
                continue;
            }
            final Class<?> type = method.getReturnType();
            if (List.class.isAssignableFrom(type)) {
                assertTrue(templates.contains("{{#" + name + "}}"), name + " is a list a template loops over");
            } else if (type == boolean.class) {
                assertTrue(templates.contains("{{#when." + name + "}}") || templates.contains("{{^when." + name + "}}"),
                        name + " is a flag a template reads through when");
            } else if (type == String.class) {
                assertTrue(templates.contains("{{#opt." + name + "}}") || templates.contains("{{{opt." + name + "}}}"),
                        name + " is a text a template reads through opt");
            } else {
                fail(name + " returns " + type + ", which no template reads");
            }
            choices++;
        }
        assertTrue(choices > 25);
    }

    private static String templates() throws IOException {
        try (Stream<Path> files = Files.walk(Paths.get("src/main/resources/templates/swift"))) {
            final StringBuilder all = new StringBuilder();
            for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")).collect(java.util.stream.Collectors.toList())) {
                all.append(Files.readString(file));
            }
            return all.toString();
        }
    }
}

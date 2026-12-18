package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftProjectViewTest {

    private final Map<String, Object> properties = new HashMap<>();
    private final SwiftProjectView view = new SwiftProjectView(properties);

    @Test
    void testsAndExamplesFollowTheirOptions() {
        assertEquals(List.of(), view.tests());
        assertEquals(List.of(), view.examples());
        properties.put("generateTests", true);
        properties.put("generateExamples", true);
        assertEquals(List.of(true), view.tests());
        assertEquals(List.of(true), view.examples());
    }

    @Test
    void theLicenseIsWrittenOneOfTwoWays() {
        assertEquals(List.of(true), view.namedLicense());
        assertEquals(List.of(), view.spdxLicense());
        properties.put("licenseIsSpdx", true);
        assertEquals(List.of(), view.namedLicense());
        assertEquals(List.of(true), view.spdxLicense());
    }
}

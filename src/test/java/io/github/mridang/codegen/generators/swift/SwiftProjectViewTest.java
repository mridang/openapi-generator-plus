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
        assertEquals(false, view.tests());
        assertEquals(false, view.examples());
        properties.put("generateTests", true);
        properties.put("generateExamples", true);
        assertEquals(true, view.tests());
        assertEquals(true, view.examples());
    }

    @Test
    void theLicenseCommentNamesItsIdentifierOrItsName() {
        properties.put("licenseId", "MIT");
        assertEquals("// License: MIT", view.licenseComment());
        properties.put("licenseIsSpdx", true);
        assertEquals("// SPDX-License-Identifier: MIT", view.licenseComment());
    }

    @Test
    void theExamplesAddTheirTargetsOnlyWhenThePackageHasThem() {
        assertEquals("", view.phonyExamples());
        assertEquals("", view.examplesOperand());
        properties.put("generateExamples", true);
        assertEquals(" examples examples-run", view.phonyExamples());
        assertEquals(" examples", view.examplesOperand());
    }

    @Test
    void theLicenseIsWrittenOneOfTwoWays() {
        assertEquals(true, view.namedLicense());
        assertEquals(false, view.spdxLicense());
        properties.put("licenseIsSpdx", true);
        assertEquals(false, view.namedLicense());
        assertEquals(true, view.spdxLicense());
    }

    @Test
    void theTestsSeparatorIsACommaOnlyWhenThePackageHasTests() {
        assertEquals("", view.testsSeparator());
        properties.put("generateTests", true);
        assertEquals(",", view.testsSeparator());
    }
}

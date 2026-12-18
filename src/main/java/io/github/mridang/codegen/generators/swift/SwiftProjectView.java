package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;

/**
 * The optional parts of a generated Swift package, as lists of no items or one. The options are
 * read when a template is rendered, after all of them are known.
 */
public final class SwiftProjectView {

    private final Map<String, Object> properties;

    SwiftProjectView(Map<String, Object> properties) {
        this.properties = properties;
    }

    private List<Boolean> when(String key, boolean expected) {
        return OptionalBlock.when(SwiftOperationView.truthy(properties.get(key)) == expected);
    }

    /** One item when the package has tests. */
    public List<Boolean> tests() {
        return when("generateTests", true);
    }

    /** One item when the package has examples. */
    public List<Boolean> examples() {
        return when("generateExamples", true);
    }

    /** One item when the license is written as an SPDX identifier. */
    public List<Boolean> spdxLicense() {
        return when("licenseIsSpdx", true);
    }

    /** One item when the license has no SPDX identifier. */
    public List<Boolean> namedLicense() {
        return when("licenseIsSpdx", false);
    }
}

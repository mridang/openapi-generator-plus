package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The optional parts of a generated Swift package, as lists of no items or one. The options are
 * read when a template is rendered, after all of them are known.
 */
public final class SwiftProjectView {

    private final Map<String, Object> properties;

    SwiftProjectView(Map<String, Object> properties) {
        this.properties = properties;
    }

    private boolean when(String key, boolean expected) {
        return OptionalBlock.isSet(properties.get(key)) == expected;
    }

    /** The flags of this view, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** One item when the package has tests. */
    public boolean tests() {
        return when("generateTests", true);
    }

    /** The comma that follows the documentation plugin when the package has tests; nothing otherwise. */
    public String testsSeparator() {
        return tests() ? "," : "";
    }

    /** One item when the package has examples. */
    public boolean examples() {
        return when("generateExamples", true);
    }

    /** One item when the license is written as an SPDX identifier. */
    public boolean spdxLicense() {
        return when("licenseIsSpdx", true);
    }

    /** One item when the license has no SPDX identifier. */
    public boolean namedLicense() {
        return when("licenseIsSpdx", false);
    }

    /** The license as the comment on the first line: its SPDX identifier, or its name. */
    public String licenseComment() {
        final String id = Objects.toString(properties.get("licenseId"), "");
        return spdxLicense() ? "// SPDX-License-Identifier: " + id : "// License: " + id;
    }

    /** The phony targets of the examples, with a leading space, or none without examples. */
    public String phonyExamples() {
        return examples() ? " examples examples-run" : "";
    }

    /** The examples directory as an operand of swift format, with a leading space, or none. */
    public String examplesOperand() {
        return examples() ? " examples" : "";
    }
}

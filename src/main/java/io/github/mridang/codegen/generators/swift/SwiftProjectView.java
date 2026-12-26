package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The optional parts of a generated Swift package, as lists of no items or one. The options are
 * read when a template is rendered, after all of them are known.
 */
public final class SwiftProjectView {

    /** A run of white space. */
    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");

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

    /** One item when the package has tests. */
    public boolean tests() {
        return when("generateTests", true);
    }

    /**
     * The comma that followed the documentation plugin when the package has tests; nothing otherwise.
     *
     * @deprecated the manifest lists the plugin apart from the test packages (D1131)
     */
    @Deprecated
    public String testsSeparator() {
        return tests() ? "," : "";
    }

    /** One item when the package has examples. */
    public boolean examples() {
        return when("generateExamples", true);
    }

    private boolean spdxLicense() {
        return when("licenseIsSpdx", true);
    }

    /** The license as the comment on the first line: its SPDX identifier, or its name. */
    public String licenseComment() {
        final String id = WHITE_SPACE.matcher(Objects.toString(properties.get("licenseId"), "")).replaceAll(" ");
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

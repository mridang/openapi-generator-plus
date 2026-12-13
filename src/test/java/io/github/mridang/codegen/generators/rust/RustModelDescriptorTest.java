package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.PipelineInput;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RustModelDescriptorTest {

    private static final PipelineInput INPUT = new PipelineInput(s -> s, Map.of(), Set.of());

    @Test
    @DisplayName("an enum member named Self is escaped, because Self cannot be a variant name")
    void selfEnumMemberIsEscaped() {
        assertEquals("_Self", NamePipeline.enumMember("Self", false, RustModelDescriptor.DESCRIPTOR, INPUT));
    }

    @Test
    @DisplayName("a lower-case self enum member is escaped too")
    void lowerCaseSelfEnumMemberIsEscaped() {
        assertEquals("_Self", NamePipeline.enumMember("self", false, RustModelDescriptor.DESCRIPTOR, INPUT));
    }
}

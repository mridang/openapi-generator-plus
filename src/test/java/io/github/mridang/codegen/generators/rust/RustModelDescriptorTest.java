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

    @Test
    @DisplayName("a field whose value needs its own serde module names it for its presence")
    void aFieldNamesItsSerdeModule(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory)
            throws java.io.IOException {
        final String spec =
                """
                            openapi: 3.0.3
                            info: {title: probe, version: 1.0.0}
                            paths: {}
                            components:
                              schemas:
                                Parcel:
                                  type: object
                                  required: [seal, labels, stamp]
                                  properties:
                                    seal: {type: string, format: byte}
                                    labels:
                                      type: array
                                      items: {type: string, format: byte}
                                    stamp: {type: string, format: byte, nullable: true}
                                    note: {type: string, format: byte}
                                    weights:
                                      type: object
                                      additionalProperties: {type: string, format: byte}
                            """;
        final String text =
                io.github.mridang.codegen.generators.ProbeGenerator.generateText("rust-plus", spec, directory);

        for (final String attribute : java.util.List.of(
                "rename = \"seal\", with = \"super::base64_serde\"",
                "rename = \"labels\", with = \"super::base64_serde::vec\"",
                "rename = \"stamp\", with = \"super::base64_serde::option\"",
                "rename = \"note\", skip_serializing_if = \"Option::is_none\", default, with = \"super::base64_serde::option\"",
                "rename = \"weights\", skip_serializing_if = \"Option::is_none\", default, with = \"super::base64_serde::map_option\"")) {
            org.junit.jupiter.api.Assertions.assertTrue(text.contains(attribute), attribute);
        }
    }
}

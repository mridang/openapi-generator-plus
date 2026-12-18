package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.PresenceSyntax;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenProperty;

class DecidedPropertyTest {

    @Test
    void thePresenceIsReadFromThePropertyWhenTheTemplateAsks() {
        final CodegenProperty property = new CodegenProperty();
        final DecidedProperty view = new DecidedProperty(property, new PresenceSyntax()
                .form("f", "required", "r").form("f", "requiredNullable", "rn").form("f", "optional", "o"));
        assertEquals(Map.of("f", "o"), view.fieldText());
        property.required = true;
        property.isNullable = true;
        assertEquals(Map.of("f", "rn"), view.fieldText());
    }

    @Test
    void placeholdersReadTheNameTypeWireNameAndExtensions() {
        final CodegenProperty property = new CodegenProperty();
        property.name = "id";
        property.dataType = "T";
        property.baseName = "the_id";
        property.vendorExtensions.put("mark", "!");
        final DecidedProperty view = new DecidedProperty(
                property, new PresenceSyntax().form("f", "*", "%{name} %{type} %{wire} %{ext:mark}"));
        assertEquals(Map.of("f", "id T the_id !"), view.fieldText());
    }
}

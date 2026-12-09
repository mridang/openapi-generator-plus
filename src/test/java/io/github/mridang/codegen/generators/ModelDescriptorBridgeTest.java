package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModelDescriptorBridgeTest {

    private static final ModelDescriptor JAVA = ModelFixtures.java();

    @Test
    void eachScalarKindFillsEveryTypeKeyItStandsFor() {
        Map<String, String> mapping = ModelDescriptorBridge.typeMapping(JAVA);
        assertEquals("Integer", mapping.get("integer"));
        assertEquals("Integer", mapping.get("short"));
        assertEquals("Long", mapping.get("long"));
        assertEquals("Double", mapping.get("double"));
        assertEquals("Double", mapping.get("number"));
        assertEquals("BigDecimal", mapping.get("Decimal"));
        assertEquals("OffsetDateTime", mapping.get("DateTime"));
        assertEquals("byte[]", mapping.get("ByteArray"));
        assertEquals("byte[]", mapping.get("file"));
        assertEquals("Object", mapping.get("AnyType"));
    }

    @Test
    void containerKeysAreTheContainerNamesAndTheAnyMap() {
        Map<String, String> mapping = ModelDescriptorBridge.typeMapping(
                ModelFixtures.javaBuilder().set("Set<{0}>").build());
        assertEquals("List", mapping.get("array"));
        assertEquals("Set", mapping.get("set"));
        assertEquals("Map<String, Object>", mapping.get("map"));
        assertEquals("Map<String, Object>", mapping.get("Map"));
        assertEquals("Map<String, Object>", mapping.get("object"));
    }

    @Test
    void aDeclaredFormatAndFreeFormObjectAreMapped() {
        Map<String, String> mapping = ModelDescriptorBridge.typeMapping(ModelFixtures.javaBuilder()
                .format("email", "Email").format("duration", "Duration").freeFormObject("Object").build());
        assertEquals("Email", mapping.get("Email"));
        assertEquals("Duration", mapping.get("duration"));
        assertEquals("Object", mapping.get("object"));
    }

    @Test
    void aFormatWithoutATypeKeyIsRefused() {
        ModelDescriptor d = ModelFixtures.javaBuilder().format("ipv4", "Inet4Address").build();
        assertThrows(IllegalStateException.class, () -> ModelDescriptorBridge.typeMapping(d));
    }

    @Test
    void numericTextsAreTheIntegerFloatsAndBoolean() {
        assertEquals(new LinkedHashSet<>(Arrays.asList("Integer", "Float", "Double", "Boolean")),
                ModelDescriptorBridge.numericTexts(JAVA));
    }

    @Test
    void aGenericContainerIsNamedByTheTextBeforeItsItem() {
        assertEquals("Array", ModelDescriptorBridge.containerName("Array<{0}>"));
        assertEquals("[]{0}", ModelDescriptorBridge.containerName("[]{0}"));
        assertEquals("Array<", ModelDescriptorBridge.prefixOf("Array<{0}>"));
        assertEquals("Set<string>", ModelDescriptorBridge.apply("Set<{0}>", "string"));
    }

    @Test
    void aStringLiteralEscapesTheBackslashAndTheQuoteOfItsPattern() {
        assertEquals('"', ModelDescriptorBridge.quoteChar(JAVA));
        assertEquals("\"a\\\\b\\\"c\nd\"", ModelDescriptorBridge.stringLiteral(JAVA, "a\\b\"c\nd"));
    }

    @Test
    void anEcmascriptStringLiteralAlsoEscapesLineTerminatorsAndTabs() {
        ModelDescriptor d = ModelFixtures.javaBuilder().literal(io.github.mridang.codegen.generators.model.Literal.Kind.STRING,
                "'{0}'").stringEscape(ModelDescriptor.StringEscape.ECMASCRIPT).build();
        assertEquals('\'', ModelDescriptorBridge.quoteChar(d));
        assertEquals("'it\\'s\\n\\r\\t\\u2028\\u2029\"'",
                ModelDescriptorBridge.stringLiteral(d, "it's\n\r\t\u2028\u2029\""));
    }

    @Test
    void aDeclaredDefaultFormFillsItsPartsAndAnUndeclaredOneIsNull() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .defaultPattern(ModelDescriptor.DefaultForm.ENUM_MEMBER, "{0}.{1}").build();
        assertEquals("Status.ACTIVE", ModelDescriptorBridge.defaultOf(d, ModelDescriptor.DefaultForm.ENUM_MEMBER,
                "Status", "ACTIVE"));
        assertEquals(null, ModelDescriptorBridge.defaultOf(d, ModelDescriptor.DefaultForm.UNION, "U", "1"));
    }

    @Test
    void aPartIsNeverReadAsAHole() {
        assertEquals("new A({1})", ModelDescriptorBridge.fill("new {0}({1})", "A", "{1}"));
        assertEquals("{ a: 1 }", ModelDescriptorBridge.fill("{ {0} }", "a: 1"));
    }
}

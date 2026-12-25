package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.NullNode;
import io.github.mridang.codegen.generators.DescriptorTypes;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.List;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenProperty;

class SchemaDefaultsTest {

    /** The names of a generator that changes none of them, with the Java spellings. */
    private static class PlainHost implements SchemaDefaults.Host {
        private final ModelDescriptor descriptor;
        private final OpenAPI openAPI = new OpenAPI();
        private final String elementText;

        PlainHost() {
            this(JavaModelDescriptor.DESCRIPTOR);
        }

        PlainHost(ModelDescriptor descriptor) {
            this(descriptor, descriptor.scalarText(TypeNode.ScalarKind.STRING));
        }

        PlainHost(ModelDescriptor descriptor, String elementText) {
            this.descriptor = descriptor;
            this.elementText = elementText;
        }

        @Override
        public ModelDescriptor descriptor() {
            return descriptor;
        }

        @Override
        public OpenAPI openAPI() {
            return openAPI;
        }

        @Override
        public String toModelName(String name) {
            return name;
        }

        @Override
        public String toVarName(String name) {
            return name;
        }

        @Override
        public String getSchemaType(Schema<?> schema) {
            return descriptor.scalarText(TypeNode.ScalarKind.STRING);
        }

        @Override
        public String escapeText(String text) {
            return text;
        }

        @Override
        public String escapeStringDefault(String text) {
            return descriptor.escapeString(text);
        }

        @Override
        public String trueLiteral() {
            return "true";
        }

        @Override
        public String falseLiteral() {
            return "false";
        }

        @Override
        public String expandModelLayout(String pattern) {
            return pattern;
        }

        @Override
        public String typeText(Schema<?> schema) {
            return elementText;
        }

        @Override
        public String modelPackage() {
            return "models";
        }

        @Override
        public String moduleName() {
            return "Client";
        }

        @Override
        public String enumMemberName(Schema<?> target, String value) {
            return value;
        }

        @Override
        public String inlineEnumType(CodegenProperty items, @Nullable String ownerWire) {
            return "ModeEnum";
        }

        private final java.util.Map<String, String> declaredMembers = new java.util.HashMap<>();

        @Override
        @Nullable
        public String declaredInlineEnumMember(@Nullable String ownerWire, String wire) {
            return declaredMembers.get(wire);
        }
    }

    private final SchemaDefaults defaults = new SchemaDefaults(new PlainHost());

    @Test
    void aStringDefaultIsAQuotedLiteral() {
        assertEquals("\"dry\"", defaults.of(new StringSchema()._default("dry")));
    }

    @Test
    void aNumberWithNoFormatIsAFloatLiteralWhereTheLanguageDeclaresItAsTheDoubleFloat() {
        SchemaDefaults go = new SchemaDefaults(new PlainHost(io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR));
        assertEquals("125", go.of(new io.swagger.v3.oas.models.media.NumberSchema()._default(new java.math.BigDecimal("125"))));
    }

    @Test
    void aFreeFormObjectInAListDefaultIsAMapOfTheAnyTypeWhereTheModelDeclaresIt() {
        SchemaDefaults go = new SchemaDefaults(new PlainHost(
                io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR, "any"));
        ArraySchema objects = new ArraySchema();
        objects.setItems(new io.swagger.v3.oas.models.media.ObjectSchema());
        objects.setDefault(List.of());
        assertEquals("[]map[string]any{}", go.of(objects));
    }

    @Test
    void aSchemaWithoutADefaultHasNone() {
        assertNull(defaults.of(new StringSchema()));
    }

    @Test
    void anExplicitNullIsToldApartFromNoDefault() {
        Schema<Object> schema = new Schema<>();
        schema.setDefault(NullNode.getInstance());
        assertTrue(SchemaDefaults.hasJsonNullDefault(schema));
        assertFalse(SchemaDefaults.hasJsonNullDefault(new Schema<>()));
    }

    @Test
    void anArrayDefaultIsWrittenFromItsElements() {
        ArraySchema words = new ArraySchema();
        words.setItems(new StringSchema());
        words.setDefault(List.of("a"));
        assertEquals("new java.util.ArrayList<>(java.util.List.of(\"a\"))", defaults.of(words));
    }

    @Test
    void anArrayDefaultWithAnElementOfAnotherTypeIsNoContainerDefault() {
        ArraySchema words = new ArraySchema();
        words.setItems(new StringSchema());
        words.setDefault(List.of(1));
        assertNull(defaults.containerDefault(words, new CodegenProperty()));
    }

    @Test
    void aUnionDefaultWrapsTheOneBranchItMatches() {
        Schema<?> union = new ComposedSchema().addOneOfItem(new StringSchema()).addOneOfItem(new IntegerSchema());
        assertEquals("Level.ofString(\"high\")", defaults.unionDefault(union, "high", "Level"));
    }

    @Test
    void aUnionDefaultNamesTheConstructorTheModelEscapesForAReservedTypeName() {
        SchemaDefaults dart = new SchemaDefaults(new PlainHost(io.github.mridang.codegen.generators.dart.DartModelDescriptor.DESCRIPTOR));
        assertEquals("RunWorkerFirst.bool_(false)", dart.formatUnionDefault("RunWorkerFirst", 1, "bool", "false"));
        assertEquals("RunWorkerFirst.string(\"a\")", dart.formatUnionDefault("RunWorkerFirst", 0, "String", "\"a\""));
    }

    @Test
    void aUnionDefaultThatMatchesTwoBranchesIsDropped() {
        Schema<?> union = new ComposedSchema().addOneOfItem(new StringSchema()).addOneOfItem(new StringSchema());
        assertNull(defaults.unionDefault(union, "high", "Level"));
    }

    @Test
    void onlyASchemaWithBranchesIsAUnion() {
        assertTrue(SchemaDefaults.isUnion(new ComposedSchema().addAnyOfItem(new StringSchema())));
        assertFalse(SchemaDefaults.isUnion(new StringSchema()));
        assertFalse(SchemaDefaults.isUnion(null));
    }

    @Test
    void anEnumMemberIsSpelledInTheDescriptorsForm() {
        ModelDescriptor d = JavaModelDescriptor.DESCRIPTOR;
        assertEquals(
                d.defaultLiteral(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                        DescriptorTypes.modelReference("Status", d, "models"), "ACTIVE"),
                defaults.formatEnumDefault("Status", "ACTIVE"));
    }

    @Test
    void anInlineEnumElementNamesTheMemberTheModelDeclaresNotTheOneOutsideTheModels() {
        PlainHost host = new PlainHost();
        host.declaredMembers.put("event", "Event");
        ArraySchema kinds = new ArraySchema();
        StringSchema item = new StringSchema();
        item.setEnum(List.of("article", "event"));
        kinds.setItems(item);
        kinds.setDefault(List.of("event"));
        CodegenProperty items = new CodegenProperty();
        items.isEnum = true;
        items.datatypeWithEnum = "KindsEnum";
        items.allowableValues = new java.util.HashMap<>();
        items.allowableValues.put("enumVars", List.of(
                java.util.Map.of("wire", "article", "name", "Article"),
                java.util.Map.of("wire", "event", "name", "_Event")));
        CodegenProperty kindsProp = new CodegenProperty();
        kindsProp.baseName = "kinds";
        kindsProp.items = items;

        String literal = java.util.Objects.requireNonNull(new SchemaDefaults(host).containerDefault(kinds, kindsProp));

        assertTrue(literal.contains("ModeEnum.Event"), literal);
        assertFalse(literal.contains("_Event"), literal);
    }

    @Test
    void theRequiredPropertiesOfARustModelAreSeparateArguments() {
        final SchemaDefaults defaults =
                new SchemaDefaults(new PlainHost(io.github.mridang.codegen.generators.rust.RustModelDescriptor.DESCRIPTOR));
        assertEquals("Pet::new(1, 2).with_c(3)", defaults.formatModelDefault("Pet", List.of(
                new SchemaDefaults.ModelDefaultField("a", true, "1"),
                new SchemaDefaults.ModelDefaultField("b", true, "2"),
                new SchemaDefaults.ModelDefaultField("c", false, "3"))));
    }

    @Test
    void anExampleWritesTheTypedStringThatADefaultInsideAListLeavesOut() {
        final PlainHost host = new PlainHost() {
            @Override
            public String typeText(Schema<?> schema) {
                return "uuid".equals(schema.getFormat()) ? "java.util.UUID" : super.typeText(schema);
            }
        };
        final Schema<?> list = new ArraySchema().items(new StringSchema().format("uuid"));
        final List<Object> value = List.of("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01");
        assertEquals("java.util.List.of(java.util.UUID.fromString(\"6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01\"))",
                SchemaDefaults.ofExamples(host, java.util.Map.of(
                        "new java.util.ArrayList<>(java.util.List.of({0}))", "java.util.List.of({0})"))
                        .exampleLiteral(list, value));
        assertNull(new SchemaDefaults(host).containerDefault(
                new ArraySchema().items(new StringSchema().format("uuid"))._default(value)));
    }
}

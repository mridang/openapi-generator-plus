package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.List;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

class EnumPropertyDefaultsTest {

    /** The spellings of a generator with the given descriptor and upper-case member names. */
    private static EnumPropertyDefaults defaults(ModelDescriptor descriptor) {
        return new EnumPropertyDefaults(new EnumPropertyDefaults.Host() {
            @Override
            public ModelDescriptor descriptor() {
                return descriptor;
            }

            @Override
            @Nullable
            public String defaultForm(ModelDescriptor.DefaultForm form, String... values) {
                return descriptor.defaultLiteral(form, values);
            }

            @Override
            public String enumRawType(EnumValueKind kind) {
                return "";
            }

            @Override
            public String formatEnumLiteral(EnumValueKind kind, String value) {
                return value;
            }

            @Override
            public boolean isQuotedLiteral(String value) {
                return value.startsWith("\"");
            }

            @Override
            public char quoteChar() {
                return '"';
            }

            @Override
            public String enumMemberName(CodegenProperty prop, String wire) {
                return wire;
            }

            @Override
            @Nullable
            public String enumMemberForWireValue(CodegenProperty prop, String wire) {
                return "1".equals(wire) ? "NUMBER_1" : null;
            }

            @Override
            public String formatEnumDefault(String enumType, String member) {
                return enumType + "." + member;
            }
        });
    }

    private static CodegenProperty integerEnum(String wire) {
        CodegenProperty prop = new CodegenProperty();
        prop.isEnum = true;
        prop.datatypeWithEnum = "LevelEnum";
        prop.defaultValue = wire;
        prop.vendorExtensions.put("enumValueKind", EnumValueKind.INTEGER.name());
        prop.vendorExtensions.put("enumDefaultWire", wire);
        return prop;
    }

    private static CodegenModel modelWith(CodegenProperty prop) {
        CodegenModel model = new CodegenModel();
        model.vars = List.of(prop);
        model.allVars = List.of();
        model.requiredVars = List.of();
        model.optionalVars = List.of();
        return model;
    }

    @Test
    void theDeclaredDefaultIsKeptAsWireText() {
        CodegenProperty prop = new CodegenProperty();
        EnumPropertyDefaults.recordDefaultWire(prop, new IntegerSchema()._default(3));
        assertEquals("3", prop.vendorExtensions.get("enumDefaultWire"));
    }

    @Test
    void aSiblingDefaultWinsOverTheSchemasOwn() {
        CodegenProperty prop = new CodegenProperty();
        prop.vendorExtensions.put("siblingDefault", "wet");
        EnumPropertyDefaults.recordDefaultWire(prop, new StringSchema()._default("dry"));
        assertEquals("wet", prop.vendorExtensions.get("enumDefaultWire"));
    }

    @Test
    void aOneValueEnumIsItsOwnDefault() {
        CodegenProperty prop = new CodegenProperty();
        StringSchema schema = new StringSchema();
        schema.setEnum(List.of("only"));
        EnumPropertyDefaults.recordDefaultWire(prop, schema);
        assertEquals("only", prop.vendorExtensions.get("enumDefaultWire"));
    }

    @Test
    void aNonStringDefaultNamesTheMemberOfEqualValue() {
        CodegenProperty prop = integerEnum("1");
        defaults(JavaModelDescriptor.DESCRIPTOR).resolveNonString(modelWith(prop));
        assertEquals("LevelEnum.NUMBER_1", prop.defaultValue);
        assertEquals("NUMBER_1", prop.vendorExtensions.get("enumDefaultMember"));
    }

    @Test
    void aNonStringDefaultThatNamesNoMemberIsDropped() {
        CodegenProperty prop = integerEnum("9");
        defaults(JavaModelDescriptor.DESCRIPTOR).resolveNonString(modelWith(prop));
        assertNull(prop.defaultValue);
    }

    @Test
    void anInlineEnumNamedByItsOwnerTakesTheModelName() {
        ModelDescriptor python = PythonModelDescriptor.DESCRIPTOR;
        CodegenProperty prop = new CodegenProperty();
        prop.isEnum = true;
        prop.defaultValue = "StatusEnum.PLACED";
        CodegenModel model = new CodegenModel();
        model.classname = "Order";
        defaults(python).fix(prop, model);
        assertEquals(python.defaultLiteral(ModelDescriptor.DefaultForm.ENUM_MEMBER, "OrderStatusEnum", "PLACED"),
                prop.defaultValue);
    }

    @Test
    void aMemberReferenceDefaultIsLeftWhereTheLanguageKeepsTheMember() {
        CodegenProperty prop = new CodegenProperty();
        prop.isEnum = true;
        prop.defaultValue = "StatusEnum.PLACED";
        defaults(JavaModelDescriptor.DESCRIPTOR).fix(prop, new CodegenModel());
        assertEquals("StatusEnum.PLACED", prop.defaultValue);
    }
}

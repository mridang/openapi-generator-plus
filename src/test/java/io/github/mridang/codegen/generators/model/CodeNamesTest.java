package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.csharp.CSharpModelDescriptor;
import io.github.mridang.codegen.generators.elixir.ElixirModelDescriptor;
import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.github.mridang.codegen.generators.ruby.RubyModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import org.junit.jupiter.api.Test;

class CodeNamesTest {

    private static CodeNames names(ModelDescriptor descriptor) {
        return new CodeNames(descriptor, PipelineInput.DEFAULT::sanitize, () -> PipelineInput.DEFAULT);
    }

    @Test
    void aDeclaredInlineEnumIsNamedThroughItsOwnerOnlyOnce() {
        assertAll(
                () -> assertEquals("Defaults::ModesEnum",
                        names(RubyModelDescriptor.DESCRIPTOR).declaredInlineEnumType("Defaults", "Defaults::ModesEnum")),
                () -> assertEquals("ModesEnum",
                        names(KotlinModelDescriptor.DESCRIPTOR).declaredInlineEnumType("Defaults", "ModesEnum")),
                () -> assertEquals("Defaults.ModesEnum",
                        names(CSharpModelDescriptor.DESCRIPTOR).declaredInlineEnumType("Defaults", "ModesEnum")));
    }

    @Test
    void aReservedMethodNameTakesThePrefixOfItsLanguage() {
        assertEquals("call_end", names(RubyModelDescriptor.DESCRIPTOR).methodName("end"));
    }

    @Test
    void aReservedMethodNameTakesTheSuffixOfItsLanguage() {
        assertEquals("whenValue", names(KotlinModelDescriptor.DESCRIPTOR).methodName("when"));
    }

    @Test
    void anAcronymWhoseFirstLetterTheParentLoweredIsOneWordInEverySnakeCaseLanguage() {
        for (ModelDescriptor descriptor : new ModelDescriptor[] {
            RubyModelDescriptor.DESCRIPTOR, PythonModelDescriptor.DESCRIPTOR,
            RustModelDescriptor.DESCRIPTOR, ElixirModelDescriptor.DESCRIPTOR}) {
            CodeNames names = names(descriptor);
            assertAll(
                    () -> assertEquals("statusr153", names.methodName("sTATUSR153")),
                    () -> assertEquals("api_key", names.methodName("aPIKey")),
                    () -> assertEquals("statusr153", names.methodName("STATUSr153")));
        }
    }

    @Test
    void anOperationNameThatIsNotALoweredAcronymKeepsItsWordBoundaries() {
        CodeNames python = names(PythonModelDescriptor.DESCRIPTOR);
        assertAll(
                () -> assertEquals("get_user", python.methodName("getUser")),
                () -> assertEquals("x_axis", python.methodName("xAxis")),
                () -> assertEquals("status_0", python.methodName("status_0")),
                () -> assertEquals("STATUSR153", names(GoModelDescriptor.DESCRIPTOR).methodName("sTATUSR153")),
                () -> assertEquals("statusr153", names(KotlinModelDescriptor.DESCRIPTOR).methodName("sTATUSR153")));
    }

    @Test
    void aParameterNamedLikeAnInjectedArgumentTakesTheSuffix() {
        CodeNames ruby = names(RubyModelDescriptor.DESCRIPTOR);
        assertEquals("options_param", ruby.parameterName("options", ruby::variableName));
    }

    @Test
    void aGoVariableIsNeverEscaped() {
        assertEquals("Type", names(GoModelDescriptor.DESCRIPTOR).variableName("type"));
    }

    @Test
    void anOperationWithARawMarkerNamesItsTypesWithoutIt() {
        assertEquals("else", CodeNames.operationTypeStem("r#else"));
    }

    @Test
    void anApiClassIsNamedAfterItsTag() {
        assertAll(
                () -> assertEquals("PetStoreApi", CodeNames.apiName("pet_store")),
                () -> assertEquals("DefaultApi", CodeNames.apiName("")));
    }

    @Test
    void aFileIsNamedInTheFileCasingOfItsLanguage() {
        assertAll(
                () -> assertEquals("status2xx", names(RubyModelDescriptor.DESCRIPTOR).fileName("Status2xx")),
                () -> assertEquals("Status_2xx", names(KotlinModelDescriptor.DESCRIPTOR).fileName("Status_2xx")));
    }

    @Test
    void aFileNameDoesNotReadTheRunInput() {
        CodeNames names = new CodeNames(RubyModelDescriptor.DESCRIPTOR, s -> s, () -> {
            throw new AssertionError("asked before the document is read");
        });
        assertEquals("pet_store", names.fileName("PetStore"));
    }

    @Test
    void aModelFolderTakesItsLayoutOnlyWhenEveryPlaceholderIsFilled() {
        assertAll(
                () -> assertEquals("lib/Models", CodeNames.modelFolder("lib/Models", "src", "a.b")),
                () -> assertEquals("src/a/b", CodeNames.modelFolder("lib/{package}", "src", "a.b")),
                () -> assertEquals("src/a/b", CodeNames.modelFolder("", "src", "a.b")));
    }

    @Test
    void aSubPathIsThePackageBelowTheRootPackage() {
        assertAll(
                () -> assertEquals("Models", CodeNames.subPath("Acme\\Client\\Models", "Acme\\Client")),
                () -> assertEquals("a/b", CodeNames.subPath("a.b", "")));
    }

    @Test
    void anEnumMemberOutsideTheModelsIsEscapedWhenItIsReservedInAnyCase() {
        assertAll(
                () -> assertEquals("_Max", names(GoModelDescriptor.DESCRIPTOR).enumMemberName("max", false)),
                () -> assertEquals("Red", names(GoModelDescriptor.DESCRIPTOR).enumMemberName("red", false)));
    }

    @Test
    void aTypeWithASpaceIsNotImportedAsAClass() {
        assertEquals("List of Pet", names(GoModelDescriptor.DESCRIPTOR).modelImport("List of Pet", "pkg", () -> "x"));
    }

    @Test
    void aModelImportFillsThePatternOfTheLanguage() {
        String pattern = RubyModelDescriptor.DESCRIPTOR.modelImport();
        assertEquals(
                pattern.replace("{package}", "pkg").replace("{file}", "pet_store").replace("{Name}", "PetStore"),
                names(RubyModelDescriptor.DESCRIPTOR).modelImport("PetStore", "pkg", () -> "pet_store"));
    }
}

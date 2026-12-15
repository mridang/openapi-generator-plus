package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor;
import io.github.mridang.codegen.generators.ruby.RubyModelDescriptor;
import org.junit.jupiter.api.Test;

class CodeNamesTest {

    private static CodeNames names(ModelDescriptor descriptor) {
        return new CodeNames(descriptor, PipelineInput.DEFAULT);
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
}

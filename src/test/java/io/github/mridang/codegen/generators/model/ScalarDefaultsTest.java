package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.csharp.CSharpModelDescriptor;
import io.github.mridang.codegen.generators.dart.DartModelDescriptor;
import io.github.mridang.codegen.generators.elixir.ElixirModelDescriptor;
import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor;
import io.github.mridang.codegen.generators.node.NodeModelDescriptor;
import io.github.mridang.codegen.generators.php.PhpModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.github.mridang.codegen.generators.ruby.RubyModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import io.github.mridang.codegen.generators.swift.SwiftModelDescriptor;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScalarDefaultsTest {

    private static final List<ModelDescriptor> DESCRIPTORS = List.of(CSharpModelDescriptor.DESCRIPTOR,
            DartModelDescriptor.DESCRIPTOR, ElixirModelDescriptor.DESCRIPTOR, GoModelDescriptor.DESCRIPTOR,
            JavaModelDescriptor.DESCRIPTOR, KotlinModelDescriptor.DESCRIPTOR, NodeModelDescriptor.DESCRIPTOR,
            PhpModelDescriptor.DESCRIPTOR, PythonModelDescriptor.DESCRIPTOR, RubyModelDescriptor.DESCRIPTOR,
            RustModelDescriptor.DESCRIPTOR, SwiftModelDescriptor.DESCRIPTOR);

    @Test
    void everyLanguageWritesATypedDefaultForEveryKindItTypesApartFromItsString() {
        List<String> missing = new ArrayList<>();
        for (ModelDescriptor d : DESCRIPTORS) {
            for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
                if (ScalarDefaults.formOf(kind) != null
                        && !d.scalarText(kind).equals(d.scalarText(TypeNode.ScalarKind.STRING))
                        && !writtenAsLiteral(d, kind)
                        && !d.defaultlessKinds().contains(kind)
                        && ScalarDefaults.render(d, kind, sample(kind)) == null) {
                    missing.add(d.scalarText(TypeNode.ScalarKind.STRING) + " " + kind);
                }
            }
        }
        assertEquals(List.of(), missing);
    }

    @Test
    void onlyTheLanguagesWhoseBinaryIsAStreamOrAFileLeaveADefaultOut() {
        for (ModelDescriptor d : DESCRIPTORS) {
            boolean stream = List.of(CSharpModelDescriptor.DESCRIPTOR, GoModelDescriptor.DESCRIPTOR,
                    PhpModelDescriptor.DESCRIPTOR, RubyModelDescriptor.DESCRIPTOR).contains(d);
            assertEquals(stream ? Set.of(TypeNode.ScalarKind.BINARY) : Set.of(), d.defaultlessKinds(), d.language());
        }
    }

    @Test
    void bytesAreGivenInEveryShapeAPatternMayTake() {
        assertEquals("[]byte{104, 105}", ScalarDefaults.render(GoModelDescriptor.DESCRIPTOR,
                TypeNode.ScalarKind.BYTES, "aGk="));
        assertEquals("b'\\x68\\x69'", ScalarDefaults.render(PythonModelDescriptor.DESCRIPTOR,
                TypeNode.ScalarKind.BINARY, "hi"));
    }

    @Test
    void anAddressIsGivenAsItsNumbers() {
        assertEquals("{192, 0, 2, 1}", ScalarDefaults.render(ElixirModelDescriptor.DESCRIPTOR,
                TypeNode.ScalarKind.IPV4, "192.0.2.1"));
        assertEquals("{8193, 3512, 0, 0, 0, 0, 0, 1}", ScalarDefaults.render(ElixirModelDescriptor.DESCRIPTOR,
                TypeNode.ScalarKind.IPV6, "2001:db8::1"));
    }

    @Test
    void aDurationIsGivenInItsParts() {
        assertEquals("chrono::TimeDelta::new(5400, 0).expect(\"the default is a duration\")",
                ScalarDefaults.render(RustModelDescriptor.DESCRIPTOR, TypeNode.ScalarKind.DURATION, "PT1H30M"));
    }

    @Test
    void aDecimalFallsBackToTheDecimalLiteral() {
        assertNotNull(ScalarDefaults.render(JavaModelDescriptor.DESCRIPTOR, TypeNode.ScalarKind.DECIMAL, "7.25"));
    }

    @Test
    void aTextThatIsNoValueOfTheKindHasNoDefaultWhereThePartsAreNeeded() {
        assertNull(ScalarDefaults.render(RustModelDescriptor.DESCRIPTOR, TypeNode.ScalarKind.DURATION, "soon"));
        assertNull(ScalarDefaults.render(ElixirModelDescriptor.DESCRIPTOR, TypeNode.ScalarKind.IPV4, "example.com"));
    }

    @Test
    void onlyAStringFormatWithATypedValueNamesAKind() {
        assertEquals(TypeNode.ScalarKind.BYTES, ScalarDefaults.kindOfStringFormat("byte"));
        assertNull(ScalarDefaults.kindOfStringFormat("email"));
        assertNull(ScalarDefaults.kindOfStringFormat(null));
    }

    /** A date and a date-time may be the language's own typed literal instead of a default form. */
    private static boolean writtenAsLiteral(ModelDescriptor d, TypeNode.ScalarKind kind) {
        return (kind == TypeNode.ScalarKind.DATE && d.literal(Literal.Kind.DATE) != null)
                || (kind == TypeNode.ScalarKind.DATE_TIME && d.literal(Literal.Kind.DATE_TIME) != null);
    }

    private static String sample(TypeNode.ScalarKind kind) {
        switch (kind) {
            case DATE:
                return "2024-01-02";
            case DATE_TIME:
                return "2024-01-02T03:04:05Z";
            case UUID:
                return "3f2a9c1e-5b7d-4e8a-9c0d-1a2b3c4d5e6f";
            case URI:
                return "https://example.com";
            case TIME:
                return "08:30:15";
            case DURATION:
                return "PT1H30M";
            case BYTES:
                return "aGk=";
            case IPV4:
                return "192.0.2.1";
            case IPV6:
                return "2001:db8::1";
            case DECIMAL:
                return "7.25";
            default:
                return "text";
        }
    }
}

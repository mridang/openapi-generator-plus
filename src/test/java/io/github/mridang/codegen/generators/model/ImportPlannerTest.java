package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.csharp.CSharpModelDescriptor;
import io.github.mridang.codegen.generators.dart.DartModelDescriptor;
import io.github.mridang.codegen.generators.elixir.ElixirModelDescriptor;
import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor;
import io.github.mridang.codegen.generators.node.NodeModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.github.mridang.codegen.generators.php.PhpModelDescriptor;
import io.github.mridang.codegen.generators.ruby.RubyModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import io.github.mridang.codegen.generators.swift.SwiftModelDescriptor;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class ImportPlannerTest {

    private static final ModelId PET = ModelId.of("Pet");

    private static final ImportPlanner.Targets TARGETS = new ImportPlanner.Targets() {
        @Override
        public String name(ModelId id) {
            return id.key();
        }

        @Override
        public String file(ModelId id) {
            return id.key().toLowerCase(Locale.ROOT);
        }
    };

    private static List<String> lines(ModelDescriptor d, TypeRef... refs) {
        return new ImportPlanner(d, "pkg", TARGETS).plan(Arrays.asList(refs)).lines();
    }

    @Test
    void aLibraryIdentifierBecomesItsImportLineSortedWithNoDuplicates() {
        TypeRef list = TypeRef.of("List<LocalDate>", List.of(), List.of());
        TypeRef again = TypeRef.of("List<LocalDate>", List.of(), List.of());
        assertEquals(Arrays.asList("import java.time.LocalDate;", "import java.util.List;"),
                lines(JavaModelDescriptor.DESCRIPTOR, list, again));
    }

    @Test
    void aGroupedLanguageWritesOneSortedLinePerModuleWithItsNames() {
        TypeRef brand = TypeRef.of("UUID | Decimal | URI", List.of(), List.of());
        assertEquals(Arrays.asList("import { Decimal, URI, UUID } from \"../brand.js\";"),
                lines(NodeModelDescriptor.DESCRIPTOR, brand));
    }

    @Test
    void aGeneratedModelInAGroupedLanguageHasItsOwnLineNamedByTheFile() {
        TypeRef pet = TypeRef.of("Pet", List.of(PET), List.of("Pet"));
        assertEquals(Collections.singletonList("import { Pet } from \"./pet.js\";"),
                lines(NodeModelDescriptor.DESCRIPTOR, pet));
    }

    @Test
    void aFromImportLineIsGroupedByModuleAndAStandaloneLineStaysAsItIs() {
        TypeRef names = TypeRef.of("Field | ConfigDict | re", List.of(), List.of());
        assertEquals(Arrays.asList("from pydantic import ConfigDict, Field", "import re"),
                lines(PythonModelDescriptor.DESCRIPTOR, names));
    }

    @Test
    void aBuiltInNameNeedsNoLine() {
        TypeRef text = TypeRef.of("String", List.of(), List.of());
        assertEquals(Collections.emptyList(), lines(JavaModelDescriptor.DESCRIPTOR, text));
    }

    @Test
    void aNameThatIsNeitherAModelNorALibraryThrowsWithTheName() {
        TypeRef widget = TypeRef.of("Widget", List.of(), List.of());
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> lines(JavaModelDescriptor.DESCRIPTOR, widget));
        assertTrue(e.getMessage().contains("'Widget'"), e.getMessage());
    }

    @Test
    void aGeneratedModelUsesTheLanguagesGeneratedLine() {
        TypeRef pet = TypeRef.of("Pet", List.of(PET), List.of("Pet"));
        assertEquals(Collections.singletonList("import 'pet.dart';"), lines(DartModelDescriptor.DESCRIPTOR, pet));
    }

    @Test
    void aGeneratedModelNeedsNoLineInASamePackageLanguage() {
        TypeRef pet = TypeRef.of("Pet", List.of(PET), List.of("Pet"));
        assertEquals(Collections.emptyList(), lines(JavaModelDescriptor.DESCRIPTOR, pet));
    }

    @Test
    void aGoPackageRootUsesTheImportPathAsItsLine() {
        TypeRef decimal = TypeRef.of("decimal.Decimal", List.of(), List.of());
        assertEquals(Collections.singletonList("\"github.com/shopspring/decimal\""),
                lines(GoModelDescriptor.DESCRIPTOR, decimal));
    }

    @Test
    void aDottedPathWhoseWholeSpellingIsAKeyIsImportedWhole() {
        TypeRef uuid = TypeRef.of("uuid.UUID", List.of(), List.of());
        assertEquals(Collections.singletonList("import uuid"), lines(PythonModelDescriptor.DESCRIPTOR, uuid));
    }

    @Test
    void aBaseTokenIsFilledInTheLine() {
        TypeRef types = TypeRef.of("StrictStr", List.of(), List.of());
        assertTrue(lines(PythonModelDescriptor.DESCRIPTOR, types).stream().noneMatch(l -> l.contains("{base}")));
    }

    @Test
    void everyLanguageDeclaresAnImportLineWithItsNamePlaceholder() {
        List<ModelDescriptor> every = Arrays.asList(
                CSharpModelDescriptor.DESCRIPTOR, DartModelDescriptor.DESCRIPTOR,
                ElixirModelDescriptor.DESCRIPTOR, GoModelDescriptor.DESCRIPTOR,
                JavaModelDescriptor.DESCRIPTOR, KotlinModelDescriptor.DESCRIPTOR,
                NodeModelDescriptor.DESCRIPTOR, PhpModelDescriptor.DESCRIPTOR,
                PythonModelDescriptor.DESCRIPTOR, RubyModelDescriptor.DESCRIPTOR,
                RustModelDescriptor.DESCRIPTOR, SwiftModelDescriptor.DESCRIPTOR);
        for (ModelDescriptor d : every) {
            assertTrue(d.importLine().contains("{0}"), d.language());
        }
    }
}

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
import io.github.mridang.codegen.generators.php.PhpModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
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

    @Test
    void theModelLinesAreKeptApartFromTheLibraryLinesAndNameTheBasePackage() {
        TypeRef pet = TypeRef.of("List[Pet]", List.of(PET), List.of("Pet"));
        ImportPlanner.Plan plan = new ImportPlanner(PythonModelDescriptor.DESCRIPTOR, "pkg", TARGETS)
                .plan(List.of(pet));

        assertEquals(List.of("from typing import List"), plan.libraryLines());
        assertEquals(List.of("from pkg.models.pet import Pet"), plan.modelLines());
    }

    @Test
    void anIdentifierOfTemplateTextThatNoTableNamesIsCodeNotADefect() {
        TypeRef text = TypeRef.ofText("new Widget()", List.of());
        assertEquals(Collections.emptyList(), lines(JavaModelDescriptor.DESCRIPTOR, text));
    }

    @Test
    void theModelLinesOfALanguageThatSortsByNameFollowTheNamesNotTheLines() {
        ModelId alpha = ModelId.of("Alpha");
        ModelId beta = ModelId.of("Beta");
        TypeRef both = TypeRef.of("Beta Alpha", List.of(beta, alpha), List.of("Alpha", "Beta"));
        assertEquals(Arrays.asList("use super::Alpha;", "use super::Beta;"),
                new ImportPlanner(RustModelDescriptor.DESCRIPTOR, "pkg", TARGETS).plan(List.of(both)).modelLines());
    }

    @Test
    void aGoOwnPackageNamesTheBaseOfTheModule() {
        TypeRef tuple = TypeRef.of("tuple.Tuple2", List.of(), List.of());
        assertEquals(Collections.singletonList("\"example.com/sdk/pkg/tuple\""),
                new ImportPlanner(GoModelDescriptor.DESCRIPTOR, "example.com/sdk", TARGETS).plan(List.of(tuple)).lines());
    }
}

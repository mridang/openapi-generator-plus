package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class ImportDeriverTest {

    private static final ImportDeriver.Delimiters C_LIKE =
            new ImportDeriver.Delimiters("//", "/*", "*/", "\"'");

    private static final Map<String, String> MODELS =
            Map.of("Pet", "models.Pet", "Owner", "models.Owner", "Status", "models.Status");

    private static final Map<String, String> LIBRARY = Map.of("List", "lib.List");

    private static ImportDeriver deriver(Map<String, String> models, Map<String, String> library) {
        return new ImportDeriver(models, library, Collections.emptySet(), C_LIKE);
    }

    private static ImportDeriver deriver() {
        return deriver(MODELS, LIBRARY);
    }

    private static List<String> list(SortedSet<String> set) {
        return List.copyOf(set);
    }

    @Test
    void findsEveryKnownSymbolTheFileUses() {
        final String text = "class Client { Pet pet; List<Owner> owners; }";

        assertEquals(
                List.of("lib.List", "models.Owner", "models.Pet"),
                list(deriver().derive(text)));
    }

    @Test
    void ignoresNamesInsideLineComments() {
        assertTrue(deriver().derive("// Pet and Owner\nclass A {}").isEmpty());
    }

    @Test
    void ignoresNamesInsideBlockComments() {
        final String text = "/* Pet\n   Owner */ class A {}";

        assertTrue(deriver().derive(text).isEmpty());
    }

    @Test
    void ignoresNamesInsideDoubleAndSingleQuotedStrings() {
        final String text = "String a = \"Pet\"; char b = 'Owner';";

        assertTrue(deriver().derive(text).isEmpty());
    }

    @Test
    void anEscapedQuoteDoesNotEndTheString() {
        final String text = "String a = \"say \\\"Pet\\\"\"; ";

        assertTrue(deriver().derive(text).isEmpty());
    }

    @Test
    void ignoresAnIdentifierThatFollowsADot() {
        assertTrue(deriver().derive("value = holder.Pet;").isEmpty());
    }

    @Test
    void ignoresNumberTokensThatContainAKnownName() {
        assertTrue(deriver().derive("int x = 1Pet;").isEmpty());
    }

    @Test
    void theFilesOwnDeclaredTypeIsNotImported() {
        final String text = "class Pet { Owner owner; }";

        assertEquals(
                List.of("models.Owner"),
                list(deriver().derive(text, Collections.singleton("Pet"))));
    }

    @Test
    void aHashCommentLanguageIgnoresItsOwnDelimiters() {
        final ImportDeriver hash =
                new ImportDeriver(MODELS, LIBRARY, Collections.emptySet(), new ImportDeriver.Delimiters("#", null, null, "\"'"));

        assertTrue(hash.derive("# Pet\nx = 'Owner'").isEmpty());
        assertEquals(List.of("models.Pet"), list(hash.derive("x = Pet # Owner")));
    }

    @Test
    void anUnterminatedBlockCommentRunsToTheEndOfTheFile() {
        assertTrue(deriver().derive("/* open Pet").isEmpty());
    }

    @Test
    void aSimpleNameMappedTwiceToDifferentPathsFailsNamingBothPaths() {
        final IllegalStateException error =
                assertThrows(
                        IllegalStateException.class,
                        () -> deriver(Map.of("Date", "models.Date"), Map.of("Date", "java.util.Date")));

        final String message = String.valueOf(error.getMessage());
        assertTrue(message.contains("\"Date\""), message);
        assertTrue(message.contains("models.Date"), message);
        assertTrue(message.contains("java.util.Date"), message);
    }

    @Test
    void aSimpleNameMappedTwiceToTheSamePathIsNotAClash() {
        final ImportDeriver same = deriver(Map.of("Date", "a.Date"), Map.of("Date", "a.Date"));

        assertEquals(List.of("a.Date"), list(same.derive("Date d;")));
    }

    @Test
    void neverDropImportsAreKeptEvenWhenNothingUsesThem() {
        final ImportDeriver withSideEffect =
                new ImportDeriver(MODELS, LIBRARY, Set.of("side.effects"), C_LIKE);

        assertEquals(List.of("side.effects"), list(withSideEffect.derive("nothing here")));
    }

    @Test
    void theResultIsSortedAndDeduplicatedWhateverTheOrderOfUse() {
        final ImportDeriver neverDrop =
                new ImportDeriver(MODELS, LIBRARY, Set.of("zz.never"), C_LIKE);
        final String forward = "Status Pet Pet Owner List";
        final String backward = "List Owner Pet Pet Status";

        final List<String> expected =
                List.of("lib.List", "models.Owner", "models.Pet", "models.Status", "zz.never");
        assertEquals(expected, list(neverDrop.derive(forward)));
        assertEquals(expected, list(neverDrop.derive(backward)));
    }

    @Test
    void planReportsWhatWouldBeAddedAndWhatWouldBeDropped() {
        final ImportDeriver.Plan plan =
                deriver().plan(
                        "Pet pet;",
                        Collections.emptySet(),
                        new TreeSet<>(Arrays.asList("models.Owner", "models.Pet", "other.Unknown")));

        assertEquals(List.of("models.Pet"), list(plan.derived()));
        assertEquals(Collections.emptyList(), list(plan.toAdd()));
        assertEquals(List.of("models.Owner"), list(plan.toDrop()));
    }

    @Test
    void planNeverDropsANeverDropImportOrAnUnmanagedOne() {
        final ImportDeriver withSideEffect =
                new ImportDeriver(MODELS, LIBRARY, Set.of("side.effects"), C_LIKE);

        final ImportDeriver.Plan plan =
                withSideEffect.plan(
                        "nothing",
                        Collections.emptySet(),
                        new TreeSet<>(Arrays.asList("side.effects", "unmanaged.Thing")));

        assertFalse(plan.toDrop().contains("side.effects"));
        assertFalse(plan.toDrop().contains("unmanaged.Thing"));
    }

    @Test
    void planReportsAMissingImportAsAddition() {
        final ImportDeriver.Plan plan =
                deriver().plan("Owner o;", Collections.emptySet(), Collections.emptySet());

        assertEquals(List.of("models.Owner"), list(plan.toAdd()));
    }

    @Test
    void reportOnlySwitchIsReadFromTheSystemPropertyFirst() {
        final String previous = System.getProperty(ImportDeriver.REPORT_PROPERTY);
        try {
            System.setProperty(ImportDeriver.REPORT_PROPERTY, "true");
            assertTrue(ImportDeriver.reportOnlyRequested());
            System.setProperty(ImportDeriver.REPORT_PROPERTY, "false");
            assertFalse(ImportDeriver.reportOnlyRequested());
        } finally {
            if (previous == null) {
                System.clearProperty(ImportDeriver.REPORT_PROPERTY);
            } else {
                System.setProperty(ImportDeriver.REPORT_PROPERTY, previous);
            }
        }
    }

    @Test
    void aDottedNameIsAUseOnlyWhenTheLanguageDeclaresItAsAReceiverFunction() {
        final Map<String, String> library = Map.of("serializer", "kotlinx.serialization.serializer");
        final String text = "val encoded = json.serializersModule.serializer(type)";
        final ImportDeriver plain = new ImportDeriver(Map.of(), library, Collections.emptySet(), C_LIKE);
        final ImportDeriver declared =
                new ImportDeriver(Map.of(), library, Collections.emptySet(), C_LIKE, Set.of("serializer"));

        assertTrue(plain.derive(text).isEmpty());
        assertEquals(List.of("kotlinx.serialization.serializer"), list(declared.derive(text)));
    }

    @Test
    void aMultiLineStringIsSkippedAndALineCommentCannotOpenOne() {
        final ImportDeriver.Delimiters hash =
                new ImportDeriver.Delimiters("#", null, null, "\"'", List.of("\"\"\""));
        final ImportDeriver deriver = new ImportDeriver(MODELS, LIBRARY, Collections.emptySet(), hash);
        final String text = "# quotes \"\"\" here\nclass A:\n    \"\"\"Pet docs\n    Owner\n    \"\"\"\n    x = List\n";

        assertEquals(List.of("lib.List"), list(deriver.derive(text)));
    }

    @Test
    void aBlockCommentNeedsBothItsOpenAndCloseTokens() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ImportDeriver.Delimiters("//", "/*", null, "\""));
    }

    private static ImportDeriver typeScript() {
        return new ImportDeriver(
                MODELS,
                Map.of("Email", "brand.Email"),
                Collections.emptySet(),
                new ImportDeriver.Delimiters("//", "/*", "*/", "'\"`", List.of(), true));
    }

    @Test
    void anObjectKeyNamedLikeAnImportIsNotAUse() {
        final String text = "export const Signers = {\n  Email: \"email\",\n};";

        assertTrue(typeScript().derive(text).isEmpty());
    }

    @Test
    void aKeyNamedLikeAnImportIsAUseWhenTheLanguageDoesNotSayKeysAreNotUses() {
        final String text = "export const Signers = {\n  Email: \"email\",\n};";

        assertEquals(List.of("brand.Email"), list(deriver(MODELS, Map.of("Email", "brand.Email")).derive(text)));
    }

    @Test
    void aTypeNamedLikeAnImportIsStillAUseWhenItIsAnAnnotation() {
        final String text = "readonly signers: Email;";

        assertEquals(List.of("brand.Email"), list(typeScript().derive(text)));
    }
}

package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PythonSchemeFileViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> context = new HashMap<>();
    private final PythonSchemeFileView view = new PythonSchemeFileView(context);

    @Test
    void theTypingImportsNameWhatTheSchemeNeeds() {
        assertEquals("", view.typingImports());
        context.put("isBearer", true);
        context.put("hasOAuth2MetadataUrl", true);
        assertEquals("Callable, ClassVar, ", view.typingImports());
    }

    @Test
    void flagsThatAreNotSetPrintNothing() {
        assertEquals(NO, view.when().getOrDefault("isBearer", List.of()));
        assertEquals(NO, view.when().getOrDefault("hasOAuth2MetadataUrl", List.of()));
        assertEquals(NO, view.when().getOrDefault("schemeDeprecated", List.of()));
        assertEquals(NO, view.when().getOrDefault("parentIsFamily", List.of()));
    }

    @Test
    void eachFlagPrintsItsBlock() {
        context.put("isBearer", true);
        context.put("hasOAuth2MetadataUrl", true);
        context.put("schemeDeprecated", true);
        context.put("parentIsFamily", true);
        assertEquals(YES, view.when().getOrDefault("isBearer", List.of()));
        assertEquals(YES, view.when().getOrDefault("hasOAuth2MetadataUrl", List.of()));
        assertEquals(YES, view.when().getOrDefault("schemeDeprecated", List.of()));
        assertEquals(YES, view.when().getOrDefault("parentIsFamily", List.of()));
    }

    @Test
    void aParameterIsEitherReadFromTheEnvironmentOrNot() {
        context.put("constructorParams", List.of(Map.of("name", "token", "hasEnv", true), Map.of("name", "host")));
        assertEquals(YES, view.parameters().get(0).get("pyEnv"));
        assertEquals(NO, view.parameters().get(0).get("pyNoEnv"));
        assertEquals(NO, view.parameters().get(1).get("pyEnv"));
        assertEquals(YES, view.parameters().get(1).get("pyNoEnv"));
    }

    @Test
    void theParentOfAnApiErrorIsNotImported() {
        assertEquals(YES, view.unless().getOrDefault("parentIsApi", List.of()));
        context.put("parentIsApi", true);
        assertEquals(NO, view.unless().getOrDefault("parentIsApi", List.of()));
    }

    @Test
    void listsAreSeparatedByCommas() {
        assertEquals(List.of(), view.statuses());
        context.put("statuses", List.of("400", "404"));
        assertEquals(
                List.of(Map.of("text", "400", "separator", ", "), Map.of("text", "404", "separator", "")),
                view.statuses());
        context.put("superArgs", List.of("host"));
        assertEquals(List.of(Map.of("text", "host", "separator", "")), view.superArguments());
    }

    @Test
    void theParentImportIsWrittenOnlyForAFamilyParent() {
        context.put("packageName", "pkg");
        context.put("parentFilename", "parent");
        context.put("parentClassName", "Parent");
        assertEquals(List.of("from pkg.errors.parent import Parent"), view.parentImportLines());
        context.put("parentIsApi", true);
        assertEquals(List.of(), view.parentImportLines());
    }

    @Test
    void theSchemeNameIsPrintedOnlyWhenDeprecated() {
        context.put("schemeName", "oauth");
        assertEquals(List.of(), view.deprecatedSchemeNames());
        context.put("schemeDeprecated", true);
        assertEquals(List.of("oauth"), view.deprecatedSchemeNames());
    }

    @Test
    void theStatusCodeAndTokenProviderFollowTheirFlags() {
        assertEquals(NO, view.statusCodeParameter());
        assertEquals(NO, view.statusCodeArgument());
        assertEquals(NO, view.tokenProviderArgument());
        context.put("parentIsFamily", true);
        context.put("isBearer", true);
        assertEquals(YES, view.statusCodeParameter());
        assertEquals(YES, view.statusCodeArgument());
        assertEquals(YES, view.tokenProviderArgument());
    }
}

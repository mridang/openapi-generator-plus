package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RustSchemaErrorViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> schema = new HashMap<>();
    private final RustSchemaErrorView view = new RustSchemaErrorView(schema);

    @Test
    void aParentOtherThanTheApiExceptionIsImported() {
        assertEquals(YES, view.unless().getOrDefault("parentIsApi", List.of()));
        schema.put("parentIsApi", true);
        assertEquals(NO, view.unless().getOrDefault("parentIsApi", List.of()));
        assertEquals(YES, view.when().getOrDefault("parentIsApi", List.of()));
    }

    @Test
    void theKindOfParent() {
        assertEquals(NO, view.when().getOrDefault("parentIsClient", List.of()));
        assertEquals(NO, view.when().getOrDefault("parentIsServer", List.of()));
        assertEquals(NO, view.when().getOrDefault("parentUnderClient", List.of()));
        assertEquals(NO, view.when().getOrDefault("parentUnderServer", List.of()));
        for (final String key : List.of("parentIsClient", "parentIsServer", "parentUnderClient", "parentUnderServer")) {
            schema.put(key, true);
        }
        assertEquals(YES, view.when().getOrDefault("parentIsClient", List.of()));
        assertEquals(YES, view.when().getOrDefault("parentIsServer", List.of()));
        assertEquals(YES, view.when().getOrDefault("parentUnderClient", List.of()));
        assertEquals(YES, view.when().getOrDefault("parentUnderServer", List.of()));
    }

    @Test
    void theParentConversionIsTheOneOfTheParentKind() {
        schema.put("parentClassName", "ClientException");
        assertEquals("", view.statusErrorConversion());
        schema.put("parentIsApi", true);
        assertEquals("Some(base.clone())", view.statusErrorConversion());
        schema.clear();
        schema.put("parentClassName", "ClientException");
        schema.put("parentIsClient", true);
        assertEquals("ClientException::try_from(base.clone()).ok()", view.statusErrorConversion());
        schema.put("parentIsClient", false);
        schema.put("parentIsServer", true);
        assertEquals("ServerException::try_from(base.clone()).ok()", view.statusErrorConversion());
    }

    @Test
    void aParentUnderAFamilyIsReachedThroughTheFamilyError() {
        schema.put("parentClassName", "NotFoundException");
        schema.put("parentUnderClient", true);
        assertEquals("ClientException::try_from(base.clone()).ok()"
                + ".and_then(|client_error| NotFoundException::try_from(client_error).ok())",
                view.statusErrorConversion());
        assertEquals(YES, view.when().getOrDefault("parentUnderClient", List.of()));
        schema.clear();
        schema.put("parentClassName", "NotFoundException");
        schema.put("parentUnderServer", true);
        assertEquals("ServerException::try_from(base.clone()).ok()"
                + ".and_then(|server_error| NotFoundException::try_from(server_error).ok())",
                view.statusErrorConversion());
        assertEquals(YES, view.when().getOrDefault("parentUnderServer", List.of()));
    }

    @Test
    void theStatusesAreOneList() {
        schema.put("statuses", List.of("400", "4XX"));
        assertEquals("400, 4XX", view.statusList());
    }

    @Test
    void theApiParentImportIsPrintedForANonApiParent() {
        schema.put("parentClassName", "ClientException");
        assertEquals(List.of("use crate::errors::ClientException;"), view.apiParentImportLines());
    }

    @Test
    void theApiParentImportIsOmittedForTheApiParent() {
        schema.put("parentIsApi", true);
        assertEquals(List.of(), view.apiParentImportLines());
    }

    @Test
    void theClientParentImportIsPrintedUnderTheClientFamily() {
        schema.put("parentUnderClient", true);
        assertEquals(List.of("use crate::errors::ClientException;"), view.clientParentImportLines());
    }

    @Test
    void theClientParentImportIsOmittedOutsideTheClientFamily() {
        assertEquals(List.of(), view.clientParentImportLines());
    }

    @Test
    void theServerParentImportIsPrintedUnderTheServerFamily() {
        schema.put("parentUnderServer", true);
        assertEquals(List.of("use crate::errors::ServerException;"), view.serverParentImportLines());
    }

    @Test
    void theServerParentImportIsOmittedOutsideTheServerFamily() {
        assertEquals(List.of(), view.serverParentImportLines());
    }
}

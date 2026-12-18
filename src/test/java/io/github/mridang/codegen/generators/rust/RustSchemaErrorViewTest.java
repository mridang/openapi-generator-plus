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
        assertEquals(YES, view.parentImported());
        schema.put("parentIsApi", true);
        assertEquals(NO, view.parentImported());
        assertEquals(YES, view.isApi());
    }

    @Test
    void theKindOfParent() {
        assertEquals(NO, view.isClient());
        assertEquals(NO, view.isServer());
        assertEquals(NO, view.underClient());
        assertEquals(NO, view.underServer());
        for (final String key : List.of("parentIsClient", "parentIsServer", "parentUnderClient", "parentUnderServer")) {
            schema.put(key, true);
        }
        assertEquals(YES, view.isClient());
        assertEquals(YES, view.isServer());
        assertEquals(YES, view.underClient());
        assertEquals(YES, view.underServer());
    }

    @Test
    void theStatusesAreOneList() {
        schema.put("statuses", List.of("400", "4XX"));
        assertEquals("400, 4XX", view.statusList());
    }
}

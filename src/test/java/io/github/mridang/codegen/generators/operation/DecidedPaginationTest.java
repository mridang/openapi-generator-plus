package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DecidedPaginationTest {

    private static DecidedPagination of(String style, boolean hasMore) {
        Map<String, Object> values = new HashMap<>();
        values.put("style", style);
        values.put("hasHasMore", hasMore);
        values.put("itemType", "Pet");
        return new DecidedPagination(values);
    }

    @Test
    void onlyLinkAndBodyListsAreUrlPaged() {
        for (String style : new String[] {"link", "body"}) {
            assertTrue(of(style, false).urlPaged(), style);
            assertFalse(of(style, false).sendsCursor(), style);
        }
        for (String style : new String[] {"token", "id", "offset", "page"}) {
            assertFalse(of(style, false).urlPaged(), style);
            assertTrue(of(style, false).sendsCursor(), style);
        }
    }

    @Test
    void onlyTokenAndIdListsReadACursor() {
        assertTrue(of("token", false).readsCursor());
        assertTrue(of("id", false).readsCursor());
        assertFalse(of("offset", false).readsCursor());
    }

    @Test
    void onlyOffsetAndPageListsCountPages() {
        assertTrue(of("offset", false).countsPages());
        assertTrue(of("page", false).countsPages());
        assertFalse(of("token", false).countsPages());
    }

    @Test
    void aTokenListNeverReadsHasMore() {
        assertFalse(of("token", true).readsHasMore());
        assertTrue(of("id", true).readsHasMore());
        assertFalse(of("id", false).readsHasMore());
    }

    @Test
    void theCursorArgumentIsTheParameterTypeACounterOrNothing() {
        for (String style : new String[] {"token", "id"}) {
            Map<String, Object> values = new HashMap<>();
            values.put("style", style);
            values.put("cursorType", "Cursor");
            assertEquals("Cursor", new DecidedPagination(values).cursorTypeArgument("int", "None"), style);
        }
        for (String style : new String[] {"offset", "page"}) {
            assertEquals("int", of(style, false).cursorTypeArgument("int", "None"), style);
        }
        for (String style : new String[] {"link", "body"}) {
            assertEquals("None", of(style, false).cursorTypeArgument("int", "None"), style);
        }
    }

    @Test
    void theViewIsACopy() {
        DecidedPagination paged = of("token", false);
        paged.view().put("paginatorType", "X");
        assertFalse(paged.view().containsKey("paginatorType"));
    }

    @Test
    void anAbsentValueIsNull() {
        DecidedPagination paged = of("link", false);
        assertNull(paged.requestParam());
        assertNull(paged.requestParamName());
        assertNull(paged.cursorType());
        assertNull(paged.itemModel());
        assertEquals("Pet", paged.itemType());
    }

    @Test
    void theHasMoreNoteNamesTheFlagOnlyWhenThePageHasOne() {
        assertEquals(" or when its `a&b` is false", DecidedPagination.hasMoreNote(true, "a&b", " or when its `%s` is false"));
        assertEquals("", DecidedPagination.hasMoreNote(false, "more", " or when its `%s` is false"));
        assertEquals("the ++ flag", DecidedPagination.hasMoreNote(true, null, "the +%s+ flag"));
    }
}

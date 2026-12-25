package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedPagination.Style;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;
import org.openapitools.codegen.model.ModelMap;

class PaginationDetectorTest {

    private static CodegenProperty property(String name, String type) {
        CodegenProperty property = new CodegenProperty();
        property.baseName = name;
        property.name = name;
        property.dataType = type;
        property.isString = "String".equals(type);
        return property;
    }

    private static CodegenOperation listing(String mediaType) {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "listPets";
        op.httpMethod = "GET";
        CodegenParameter cursor = new CodegenParameter();
        cursor.baseName = "cursor";
        cursor.paramName = "cursor";
        cursor.dataType = "String";
        cursor.isString = true;
        cursor.isQueryParam = true;
        op.queryParams = new ArrayList<>(List.of(cursor));
        op.allParams = new ArrayList<>(List.of(cursor));
        CodegenResponse response = new CodegenResponse();
        response.code = "200";
        response.dataType = "PetPage";
        response.baseType = "PetPage";
        response.isModel = true;
        LinkedHashMap<String, CodegenMediaType> content = new LinkedHashMap<>();
        content.put(mediaType, new CodegenMediaType(property("page", "PetPage"), null, null));
        response.setContent(content);
        op.responses = new ArrayList<>(List.of(response));
        op.returnType = "PetPage";
        op.returnBaseType = "PetPage";
        return op;
    }

    private static List<ModelMap> models() {
        CodegenModel page = new CodegenModel();
        page.classname = "PetPage";
        CodegenProperty data = property("data", "List<Pet>");
        data.isArray = true;
        data.isContainer = true;
        data.items = property("item", "Pet");
        data.items.isModel = true;
        data.items.complexType = "Pet";
        CodegenProperty next = property("next_cursor", "String");
        page.vars = new ArrayList<>(List.of(data, next));
        page.allVars = new ArrayList<>(page.vars);
        ModelMap map = new ModelMap();
        map.setModel(page);
        return List.of(map);
    }

    @Nullable
    private static DecidedPagination decide(PaginationDetector detector, CodegenOperation op) {
        detector.capture(models());
        return detector.decide(op, DecidedBody.of(op, "application/json"));
    }

    @Test
    void aCursorParameterWithANextCursorPropertyIsATokenList() {
        DecidedPagination paged =
                decide(PaginationDetector.fromOptions(null, null), listing("application/json"));
        assertNotNull(paged);
        assertEquals(Style.TOKEN, paged.style());
        assertEquals("cursor", paged.requestParam());
    }

    @Test
    void offPagesNothing() {
        assertNull(decide(PaginationDetector.fromOptions(" OFF ", null), listing("application/json")));
    }

    @Test
    void theModeIsNormalised() {
        assertEquals("auto", PaginationDetector.fromOptions(null, null).mode());
        assertEquals("off", PaginationDetector.fromOptions(" Off", null).mode());
    }

    @Test
    void anUnknownModeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> PaginationDetector.fromOptions("maybe", null));
    }

    @Test
    void overridesThatAreNotAnObjectAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> PaginationDetector.fromOptions(null, "[1"));
    }

    @Test
    void anOverrideOfNoneWinsOverInference() {
        assertNull(decide(PaginationDetector.fromOptions(null, "{\"listPets\":\"none\"}"),
                listing("application/json")));
    }

    @Test
    void anOverrideMayBeKeyedByTheOriginalOperationId() {
        CodegenOperation op = listing("application/json");
        op.operationIdOriginal = "list-pets";
        assertNull(decide(PaginationDetector.fromOptions(null, Map.of("list-pets", "none")), op));
    }

    @Test
    void aStreamedOperationIsNotPaged() {
        assertNull(decide(PaginationDetector.fromOptions(null, null), listing("text/event-stream")));
    }

    @Test
    void anOperationWithoutACursorIsNotPaged() {
        CodegenOperation op = listing("application/json");
        op.queryParams = new ArrayList<>();
        op.allParams = new ArrayList<>();
        assertNull(decide(PaginationDetector.fromOptions(null, null), op));
    }

    /** A list that counts how often it is read. */
    private static final class CountingList extends ArrayList<ModelMap> {
        private static final long serialVersionUID = 1L;
        private int reads;

        CountingList(List<ModelMap> models) {
            super(models);
        }

        @Override
        public java.util.Iterator<ModelMap> iterator() {
            reads++;
            return super.iterator();
        }
    }

    @Test
    void theSameListIsReadOnceNoMatterHowManyTagsCaptureIt() {
        CountingList list = new CountingList(models());
        PaginationDetector detector = PaginationDetector.fromOptions(null, null);
        for (int tag = 0; tag < 5; tag++) {
            detector.capture(list);
        }
        assertEquals(1, list.reads);
        assertNotNull(detector.decide(listing("application/json"), DecidedBody.of(listing("application/json"), "application/json")));
    }

    @Test
    void aListThatGrewIsReadAgain() {
        CountingList list = new CountingList(models());
        PaginationDetector detector = PaginationDetector.fromOptions(null, null);
        detector.capture(list);
        CodegenModel other = new CodegenModel();
        other.classname = "Other";
        ModelMap map = new ModelMap();
        map.setModel(other);
        list.add(map);
        detector.capture(list);
        assertEquals(2, list.reads);
    }

    @Test
    void theDocumentationListsEveryNameTheDetectorCompares() {
        final String text = PaginationDetector.documentation();
        for (final String name : List.of("cursor", "after", "page_token", "next_token", "continuation_token", "marker",
                "next_cursor", "next_page_token", "next_marker", "next_continuation_token", "next", "starting_after",
                "after_id", "last_id", "offset", "limit", "page", "per_page", "page_size", "size", "has_more",
                "next_url", "next_uri", "nextlink", "next_link", "token", "link", "id", "body")) {
            assertTrue(text.contains("`" + name + "`"), name);
        }
        assertTrue(text.contains("one of `per_page`, `page_size`, `size` or `limit`. "), text);
    }

    @Test
    void aListedNameIsComparedWithoutCaseUnderscoreAndHyphen() {
        for (final String name : List.of("pageToken", "Page-Token", "page_token")) {
            CodegenOperation op = listing("application/json");
            op.queryParams.get(0).baseName = name;
            assertEquals(name, java.util.Objects.requireNonNull(
                    decide(PaginationDetector.fromOptions(null, null), op)).requestParam());
        }
    }
}

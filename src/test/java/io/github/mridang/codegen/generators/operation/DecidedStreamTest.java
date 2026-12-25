package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedStream.Kind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

class DecidedStreamTest {

    private static CodegenOperation responding(String code, @Nullable CodegenProperty schema, String... mediaTypes) {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "watch";
        op.responses = new ArrayList<>(List.of(response(code, schema, mediaTypes)));
        return op;
    }

    private static CodegenResponse response(String code, @Nullable CodegenProperty schema, String... mediaTypes) {
        CodegenResponse response = new CodegenResponse();
        response.code = code;
        LinkedHashMap<String, CodegenMediaType> content = new LinkedHashMap<>();
        for (String mediaType : mediaTypes) {
            content.put(mediaType, new CodegenMediaType(schema, null, null));
        }
        response.setContent(content);
        return response;
    }

    private static CodegenProperty schema(String type) {
        CodegenProperty schema = new CodegenProperty();
        schema.dataType = type;
        return schema;
    }

    private static DecidedBody bodyOf(CodegenOperation op) {
        return DecidedBody.of(op, "application/json");
    }

    private static DecidedStream decide(CodegenOperation op) {
        return DecidedStream.of(op, bodyOf(op));
    }

    @Test
    void anOperationWithoutResponsesDoesNotStream() {
        DecidedStream stream = decide(new CodegenOperation());
        assertEquals(Kind.NONE, stream.kind());
        assertFalse(stream.hasMethod());
    }

    @Test
    void eachMediaTypeDecidesItsKind() {
        Map<String, Kind> kinds = Map.of(
                "text/event-stream", Kind.SSE,
                "application/x-ndjson", Kind.JSON_LINES,
                "application/jsonl", Kind.JSON_LINES,
                "application/jsonlines; charset=utf-8", Kind.JSON_LINES,
                "application/json-seq", Kind.JSON_LINES,
                "application/geo+json-seq", Kind.JSON_LINES,
                "application/octet-stream", Kind.BINARY,
                "application/json", Kind.NONE);
        kinds.forEach((mediaType, kind) ->
                assertEquals(kind, decide(responding("200", schema("Event"), mediaType)).kind(), mediaType));
    }

    @Test
    void aVendorTypeWithAJsonLinesSuffixStreams() {
        for (String mediaType : List.of("application/vnd.acme+jsonl", "application/vnd.acme+x-ndjson")) {
            assertEquals(Kind.JSON_LINES, decide(responding("200", schema("Event"), mediaType)).kind(), mediaType);
        }
    }

    @Test
    void aMultipartMixedResponseStreamsOnlyWhenItDeclaresAnItemSchema() {
        CodegenOperation plain = responding("200", schema("Event"), "multipart/mixed");
        assertEquals(Kind.NONE, decide(plain).kind());
        CodegenOperation sequential = responding("200", schema("Event"));
        sequential.responses.get(0).getContent().put("multipart/mixed; boundary=x", sequentialMedia(schema("Event")));
        DecidedStream stream = decide(sequential);
        assertEquals(Kind.JSON_LINES, stream.kind());
        assertEquals("Event", stream.declaredItemType());
        assertFalse(stream.recordSeparated());
        assertTrue(stream.events());
        assertTrue(DecidedStream.excludesPagination(sequential, bodyOf(sequential)));
        assertFalse(DecidedStream.excludesPagination(plain, bodyOf(plain)));
    }

    private static CodegenMediaType sequentialMedia(CodegenProperty schema) {
        CodegenMediaType media = new CodegenMediaType(schema, null, null);
        media.vendorExtensions = Map.of("x-oas32-sequential", true);
        return media;
    }

    @Test
    void aBinarySchemaStreamsWhateverItsMediaType() {
        CodegenProperty binary = schema("File");
        binary.isBinary = true;
        assertEquals(Kind.BINARY, decide(responding("200", binary, "image/png")).kind());
    }

    @Test
    void anErrorResponseDoesNotStream() {
        assertEquals(Kind.NONE, decide(responding("400", schema("Event"), "text/event-stream")).kind());
    }

    @Test
    void onlyATextSequenceIsRecordSeparated() {
        assertTrue(decide(responding("200", schema("E"), "application/json-seq")).recordSeparated());
        assertFalse(decide(responding("200", schema("E"), "application/x-ndjson")).recordSeparated());
    }

    @Test
    void eventsWinOverABinaryTypeDeclaredFirstButDoNotMixWithIt() {
        assertEquals(Kind.NONE,
                decide(responding("200", schema("E"), "application/octet-stream", "text/event-stream")).kind());
    }

    @Test
    void eventsBesideJsonGetNoStreamMethod() {
        DecidedStream stream = decide(responding("200", schema("E"), "text/event-stream", "application/json"));
        assertEquals(Kind.NONE, stream.kind());
        assertNull(stream.declaredItemType());
    }

    @Test
    void aModelEventIsDecodedAsItsType() {
        CodegenProperty model = schema("Event");
        model.isModel = true;
        DecidedStream stream = decide(responding("200", model, "text/event-stream"));
        assertTrue(stream.sse());
        assertTrue(stream.events());
        assertFalse(stream.eventIsText());
        assertEquals("Event", stream.decodedItemType());
    }

    @Test
    void aStringEventIsText() {
        CodegenProperty text = schema("string");
        text.isString = true;
        DecidedStream stream = decide(responding("200", text, "text/event-stream"));
        assertTrue(stream.eventIsText());
        assertNull(stream.decodedItemType());
        assertEquals("string", stream.declaredItemType());
    }

    @Test
    void anEventWithoutASchemaIsText() {
        assertTrue(decide(responding("200", null, "text/event-stream")).eventIsText());
    }

    @Test
    void aStringLineIsDecoded() {
        CodegenProperty text = schema("string");
        text.isString = true;
        DecidedStream stream = decide(responding("200", text, "application/x-ndjson"));
        assertTrue(stream.jsonLines());
        assertEquals("string", stream.decodedItemType());
    }

    @Test
    void aBinaryBodyGivesAStreamMethod() {
        CodegenOperation op = new CodegenOperation();
        op.bodyParam = new CodegenParameter();
        op.bodyParam.isBinary = true;
        DecidedStream stream = decide(op);
        assertTrue(stream.requestBody());
        assertTrue(stream.hasMethod());
        assertFalse(stream.binary());
    }

    @Test
    void aBinaryBodyIsReadInFullOnlyAsAMemberOfTheSuccessUnion() {
        CodegenOperation op = responding("200", schema("File"), "application/octet-stream");
        op.responses.add(response("201", schema("Receipt"), "application/json"));
        assertEquals(Kind.BINARY, decide(op).kind());
        op.vendorExtensions.put(io.github.mridang.codegen.rules.MultipleSuccessResponsesRule.X_SUCCESS_BYTES, true);
        assertEquals(Kind.NONE, decide(op).kind());
    }

    @Test
    void aBinaryBodyThatSharesItsStatusWithJsonStillStreams() {
        CodegenOperation op = responding("200", schema("File"), "application/octet-stream", "application/json");
        assertEquals(Kind.BINARY, decide(op).kind());
    }

    @Test
    void theMethodNameDropsAReservedWordEscape() {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "delete_";
        assertEquals("deleteStream", decide(op).methodName());
        assertEquals("delete__stream", decide(op).suffixedMethodName());
    }

    @Test
    void theNicknameNamesTheMethodWhenThereIsOne() {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "watch_pets";
        op.nickname = "watch";
        assertEquals("watchStream", decide(op).methodName());
    }

    @Test
    void theKeyIsTheWordTheTemplatesRead() {
        assertEquals("jsonlines", Kind.JSON_LINES.key());
    }

    @Test
    void anyStreamedResponseExcludesPaginationWhateverItsStatus() {
        CodegenOperation op = responding("400", schema("E"), "text/event-stream");
        assertTrue(DecidedStream.excludesPagination(op, bodyOf(op)));
    }

    @Test
    void aMixedResponseExcludesPaginationThoughItDoesNotStream() {
        CodegenOperation op = responding("200", schema("E"), "application/x-ndjson", "application/json");
        assertTrue(DecidedStream.excludesPagination(op, bodyOf(op)));
    }

    @Test
    void aTextSequenceOrABinarySchemaDoesNotExcludePagination() {
        CodegenProperty binary = schema("File");
        binary.isBinary = true;
        CodegenOperation image = responding("200", binary, "image/png");
        assertFalse(DecidedStream.excludesPagination(image, bodyOf(image)));
        CodegenOperation sequence = responding("200", schema("E"), "application/json-seq");
        assertFalse(DecidedStream.excludesPagination(sequence, bodyOf(sequence)));
    }

    @Test
    void aMediaTypeLosesItsParametersAndCase() {
        assertEquals("text/event-stream", DecidedStream.baseMediaType(" Text/Event-Stream ; charset=utf-8"));
        assertEquals("", DecidedStream.baseMediaType(null));
    }
}

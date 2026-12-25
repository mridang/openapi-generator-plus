package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RustApiViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> file = new HashMap<>();
    private final Map<String, Object> operations = new HashMap<>();
    private final Map<String, Object> client = new HashMap<>();
    private final RustApiView view =
            new RustApiView(file, operations, client, new DocText(RustModelDescriptor.DESCRIPTOR));

    @Test
    void theFileIsOneGroupOfOperations() {
        assertEquals(List.of(operations), view.groups());
    }

    @Test
    void anImportIsPrintedOnlyWhenTheFileUsesIt() {
        assertEquals(List.of(), view.bodySourceImportLines());
        assertEquals(NO, view.when().getOrDefault("hasBinaryStream", List.of()));
        assertEquals(NO, view.when().getOrDefault("hasJsonLinesStream", List.of()));
        assertEquals(NO, view.when().getOrDefault("hasSseStream", List.of()));
        assertEquals(NO, view.when().getOrDefault("hasEventStream", List.of()));
        assertEquals(List.of(), view.modelImportLines());
        assertEquals(NO, view.when().getOrDefault("usesObjectSerializer", List.of()));
        assertEquals(NO, view.when().getOrDefault("usesValueSerializer", List.of()));
        assertEquals(NO, view.when().getOrDefault("usesSerializedValue", List.of()));
        for (final String key : List.of("hasBodySource", "hasBinaryStream", "hasJsonLinesStream", "hasSseStream",
                "hasEventStream", "usesModels", "usesObjectSerializer", "usesValueSerializer",
                "usesSerializedValue")) {
            file.put(key, true);
        }
        assertEquals(List.of("use crate::body_source::BodySource;"), view.bodySourceImportLines());
        assertEquals(YES, view.when().getOrDefault("hasBinaryStream", List.of()));
        assertEquals(YES, view.when().getOrDefault("hasJsonLinesStream", List.of()));
        assertEquals(YES, view.when().getOrDefault("hasSseStream", List.of()));
        assertEquals(YES, view.when().getOrDefault("hasEventStream", List.of()));
        assertEquals(List.of("use crate::models::*;"), view.modelImportLines());
        assertEquals(YES, view.when().getOrDefault("usesObjectSerializer", List.of()));
        assertEquals(YES, view.when().getOrDefault("usesValueSerializer", List.of()));
        assertEquals(YES, view.when().getOrDefault("usesSerializedValue", List.of()));
    }

    @Test
    void thePagingImportsNeedAPagedOperation() {
        operations.put("hasCursorPagedOps", true);
        operations.put("hasMorePagedOps", true);
        operations.put("hasBodyPagedOps", true);
        assertEquals(List.of(), view.cursorImportLines());
        assertEquals(NO, view.when().getOrDefault("hasPagedOps", List.of()));
        operations.put("hasPagedOps", true);
        assertEquals(List.of("use crate::paginator::CursorOf;"), view.cursorImportLines());
        assertEquals(List.of("use crate::paginator::MoreOf;"), view.moreImportLines());
        assertEquals(List.of("use crate::paginator::UrlOf;"), view.urlImportLines());
        assertEquals(YES, view.when().getOrDefault("hasPagedOps", List.of()));
    }

    @Test
    void anEventStreamWithoutAnEndMarkerPassesNone() {
        assertEquals("None", view.terminatorArgument());
    }

    @Test
    void anEventStreamWithAnEndMarkerPassesItAsSome() {
        client.put("hasSseTerminator", true);
        client.put("sseTerminator", "[DONE]");
        assertEquals("Some(\"[DONE]\")", view.terminatorArgument());
    }

    @Test
    void anEmptyEndMarkerIsStillSome() {
        client.put("hasSseTerminator", true);
        client.put("sseTerminator", "");
        assertEquals("Some(\"\")", view.terminatorArgument());
    }

    @Test
    void aDeclaredEndMarkerWithoutATextPassesNothing() {
        client.put("hasSseTerminator", true);
        assertEquals("", view.terminatorArgument());
    }

    @Test
    void theTagTextsAreDocComments() {
        assertEquals(List.of(), view.tagSummaries());
        operations.put("tagSummary", "one\ntwo");
        operations.put("tagDescription", "three");
        operations.put("tagParent", "four");
        assertEquals(List.of("one\n/// two"), view.tagSummaries());
        assertEquals(List.of("three"), view.tagDescriptions());
        assertEquals(List.of("four"), view.tagParents());
    }

    @Test
    void theExternalDocumentationOfATagIsOptional() {
        assertEquals(List.of(), view.tagExternalDocs());
        operations.put("tagExternalDocs", Map.of("url", "https://example.com", "description", "Docs"));
        assertEquals(
                List.of(Map.of("url", "https://example.com", "descriptionLine", "Docs")), view.tagExternalDocs());
    }

    private Map<?, ?> variant(Map<String, Object> variant) {
        operations.put("serverTypeDefs", List.of(Map.of("variants", List.of(variant))));
        return (Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(view.serverTypes().get(0).get("variants"))).get(0);
    }

    @Test
    void aVariantWithoutVariablesHasAFixedUrl() {
        final Map<?, ?> decided = variant(Map.of("urlLiteral", "/v1"));
        assertEquals(List.of("\"/v1\".to_string()"), decided.get("fixed"));
    }

    @Test
    void aVariantIsDocumentedWithItsDescription() {
        final Map<?, ?> decided = variant(Map.of("hasDescription", true, "description", "Live"));
        assertEquals("Live", decided.get("docLine"));
    }

    @Test
    void aVariantIsDocumentedWithItsDescriptionOrTheServerItBelongsTo() {
        operations.put("serverTypeDefs", List.of(Map.of("serverTypeName", "PetServer", "variants", List.of(Map.of()))));
        assertEquals("Server variant for PetServer.", docLine());
        operations.put(
                "serverTypeDefs",
                List.of(Map.of(
                        "serverTypeName", "PetServer",
                        "variants", List.of(Map.of("hasDescription", true, "description", "Live")))));
        assertEquals("Live", docLine());
    }

    private @javax.annotation.Nullable Object docLine() {
        return ((Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(view.serverTypes().get(0).get("variants")))
                .get(0)).get("docLine");
    }

    @Test
    void theFirstAndLastVariableOpenAndCloseTheExpansion() {
        final Map<?, ?> decided = variant(Map.of(
                "serverVariables", List.of(Map.of("hasEnumValues", true), Map.of("hasEnumValues", false))));
        final List<?> variables = (List<?>) java.util.Objects.requireNonNull(decided.get("serverVariables"));
        final Map<?, ?> first = (Map<?, ?>) variables.get(0);
        final Map<?, ?> last = (Map<?, ?>) variables.get(1);
        assertEquals(YES, first.get("opening"));
        assertEquals(NO, first.get("closing"));
        assertEquals(NO, last.get("opening"));
        assertEquals(YES, last.get("closing"));
        assertEquals(YES, first.get("enumerated"));
        assertEquals(NO, decided.get("fixed"));
    }

    @Test
    void theBinaryStreamImportIsPrintedForAFileThatStreamsBytes() {
        file.put("hasBinaryStream", true);
        assertEquals(List.of("use crate::byte_stream::ByteStream;"), view.binaryStreamImportLines());
    }

    @Test
    void theBinaryStreamImportIsOmittedWithoutAByteStream() {
        assertEquals(List.of(), view.binaryStreamImportLines());
    }

    @Test
    void theJsonLinesStreamImportIsPrintedForAJsonLinesStream() {
        file.put("hasJsonLinesStream", true);
        assertEquals(List.of("use crate::json_lines_stream::JsonLinesStream;"), view.jsonLinesStreamImportLines());
    }

    @Test
    void theJsonLinesStreamImportIsOmittedWithoutAJsonLinesStream() {
        assertEquals(List.of(), view.jsonLinesStreamImportLines());
    }

    @Test
    void theSseStreamImportIsPrintedForAnSseStream() {
        file.put("hasSseStream", true);
        assertEquals(List.of("use crate::sse_stream::SseStream;"), view.sseStreamImportLines());
    }

    @Test
    void theSseStreamImportIsOmittedWithoutAnSseStream() {
        assertEquals(List.of(), view.sseStreamImportLines());
    }

    @Test
    void theEventStreamImportIsPrintedForAnEventStream() {
        file.put("hasEventStream", true);
        assertEquals(List.of("use crate::stream_options::StreamOptions;"), view.eventStreamImportLines());
    }

    @Test
    void theEventStreamImportIsOmittedWithoutAnEventStream() {
        assertEquals(List.of(), view.eventStreamImportLines());
    }

    @Test
    void theObjectSerializerImportIsPrintedWhenTheFileUsesIt() {
        file.put("usesObjectSerializer", true);
        assertEquals(List.of("use crate::object_serializer;"), view.objectSerializerImportLines());
    }

    @Test
    void theObjectSerializerImportIsOmittedWhenTheFileDoesNotUseIt() {
        assertEquals(List.of(), view.objectSerializerImportLines());
    }

    @Test
    void theValueSerializerImportIsPrintedWhenTheFileUsesIt() {
        file.put("usesValueSerializer", true);
        assertEquals(List.of("use crate::value_serializer;"), view.valueSerializerImportLines());
    }

    @Test
    void theValueSerializerImportIsOmittedWhenTheFileDoesNotUseIt() {
        assertEquals(List.of(), view.valueSerializerImportLines());
    }

    @Test
    void theSerializedValueImportIsPrintedWhenTheFileUsesIt() {
        file.put("usesSerializedValue", true);
        assertEquals(List.of("use crate::value_serializer::SerializedValue;"), view.serializedValueImportLines());
    }

    @Test
    void theSerializedValueImportIsOmittedWhenTheFileDoesNotUseIt() {
        assertEquals(List.of(), view.serializedValueImportLines());
    }

    @Test
    void thePagedImportIsPrintedForAFileWithAPagedOperation() {
        operations.put("hasPagedOps", true);
        assertEquals(List.of("use crate::paginator::{ItemsOf, PageFuture, Paginator};"), view.pagedImportLines());
    }

    @Test
    void thePagedImportIsOmittedWithoutAPagedOperation() {
        assertEquals(List.of(), view.pagedImportLines());
    }
}

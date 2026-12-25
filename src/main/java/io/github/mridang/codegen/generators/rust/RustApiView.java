package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What the logicless API template loops over for one API file, as {@code rustApi}. */
public final class RustApiView {

    private final Map<String, Object> file;
    private final Map<String, Object> operations;
    private final Map<String, Object> client;
    private final DocText docText;

    RustApiView(Map<String, Object> file, Map<String, Object> operations, Map<String, Object> client,
            DocText docText) {
        this.file = file;
        this.operations = operations;
        this.client = client;
        this.docText = docText;
    }

    @javax.annotation.Nullable
    private Object value(String key) {
        if (operations.containsKey(key)) {
            return operations.get(key);
        }
        return file.containsKey(key) ? file.get(key) : client.get(key);
    }

    private boolean when(String key) {
        return OptionalBlock.isSet(value(key));
    }

    /** The operations of the file, as the one group the file is written for. */
    public List<Map<String, Object>> groups() {
        return List.of(operations);
    }

    private boolean bodySourceImports() {
        return when("hasBodySource");
    }


    private boolean pagedAnd(String key) {
        return OptionalBlock.isSet(value("hasPagedOps")) && OptionalBlock.isSet(value(key));
    }

    private boolean cursorImports() {
        return pagedAnd("hasCursorPagedOps");
    }

    private boolean moreImports() {
        return pagedAnd("hasMorePagedOps");
    }

    private boolean urlImports() {
        return pagedAnd("hasBodyPagedOps");
    }





    private boolean modelImports() {
        return when("usesModels");
    }




    /**
     * The end marker argument of an event stream: None when the client has no end marker, Some of the
     * marker when it has one, and empty when the marker is declared but has no text.
     */
    public String terminatorArgument() {
        if (!OptionalBlock.isSet(value("hasSseTerminator"))) {
            return "None";
        }
        final Object marker = value("sseTerminator");
        return marker == null ? "" : "Some(\"" + RustTexts.text(marker) + "\")";
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this, (java.util.function.Function<String, Object>) key -> value(key));
    }

    private List<String> docs(String key) {
        final Object text = value(key);
        return OptionalBlock.of(OptionalBlock.isSet(text) ? docText.comment(RustTexts.text(text)) : null);
    }

    public List<String> tagSummaries() {
        return docs("tagSummary");
    }

    public List<String> tagDescriptions() {
        return docs("tagDescription");
    }

    public List<String> tagParents() {
        return docs("tagParent");
    }

    public List<Map<String, Object>> tagExternalDocs() {
        final Object docs = value("tagExternalDocs");
        if (!OptionalBlock.isSet(docs)) {
            return List.of();
        }
        final Object url;
        final Object description;
        if (docs instanceof io.swagger.v3.oas.models.ExternalDocumentation externalDocumentation) {
            url = externalDocumentation.getUrl();
            description = externalDocumentation.getDescription();
        } else {
            final Map<String, Object> row = RustTexts.copy(docs);
            url = row.get("url");
            description = row.get("description");
        }
        return List.of(Map.of(
                "url", RustTexts.text(url), "descriptionLine", docText.line(RustTexts.text(description))));
    }

    /** The per-operation server types, each variant with its optional parts decided. */
    public List<Map<String, Object>> serverTypes() {
        final List<Map<String, Object>> types = new ArrayList<>();
        for (final Object typeDef : RustTexts.items(value("serverTypeDefs"))) {
            final Map<String, Object> type = RustTexts.copy(typeDef);
            final List<Map<String, Object>> variants = new ArrayList<>();
            for (final Object variantRow : RustTexts.items(type.get("variants"))) {
                variants.add(variant(RustTexts.copy(variantRow), type.get("serverTypeName")));
            }
            type.put("variants", variants);
            types.add(type);
        }
        return types;
    }

    private Map<String, Object> variant(Map<String, Object> variant, @javax.annotation.Nullable Object typeName) {
        final List<Map<String, Object>> variables = new ArrayList<>();
        for (final Object variableRow : RustTexts.items(variant.get("serverVariables"))) {
            final Map<String, Object> variable = RustTexts.copy(variableRow);
            final boolean enumerated = OptionalBlock.isSet(variable.get("hasEnumValues"));
            variable.put("enumerated", OptionalBlock.when(enumerated));
            variables.add(variable);
        }
        for (int i = 0; i < variables.size(); i++) {
            variables.get(i).put("opening", OptionalBlock.when(i == 0));
            variables.get(i).put("closing", OptionalBlock.when(i + 1 == variables.size()));
        }
        variant.put("serverVariables", variables);
        variant.put("fixed", OptionalBlock.of(variables.isEmpty()
                ? "\"" + RustTexts.text(variant.get("urlLiteral")) + "\".to_string()" : null));
        final boolean described = OptionalBlock.isSet(variant.get("hasDescription"));
        variant.put(
                "docLine",
                described
                        ? docText.comment(RustTexts.text(variant.get("description")))
                        : "Server variant for " + RustTexts.text(typeName)
                                + ".");
        return variant;
    }

    /** The import of the bodySourceImports group, printed when the file needs it. */
    public List<String> bodySourceImportLines() {
        return OptionalBlock.of(bodySourceImports() ? "use crate::body_source::BodySource;" : null);
    }

    /** The import of the cursorImports group, printed when the file needs it. */
    public List<String> cursorImportLines() {
        return OptionalBlock.of(cursorImports() ? "use crate::paginator::CursorOf;" : null);
    }

    /** The import of the moreImports group, printed when the file needs it. */
    public List<String> moreImportLines() {
        return OptionalBlock.of(moreImports() ? "use crate::paginator::MoreOf;" : null);
    }

    /** The import of the urlImports group, printed when the file needs it. */
    public List<String> urlImportLines() {
        return OptionalBlock.of(urlImports() ? "use crate::paginator::UrlOf;" : null);
    }

    /** The import of the hasBinaryStream group, printed when the file needs it. */
    public List<String> binaryStreamImportLines() {
        return OptionalBlock.of(when("hasBinaryStream") ? "use crate::byte_stream::ByteStream;" : null);
    }

    /** The import of the hasJsonLinesStream group, printed when the file needs it. */
    public List<String> jsonLinesStreamImportLines() {
        return OptionalBlock.of(when("hasJsonLinesStream") ? "use crate::json_lines_stream::JsonLinesStream;" : null);
    }

    /** The import of the hasSseStream group, printed when the file needs it. */
    public List<String> sseStreamImportLines() {
        return OptionalBlock.of(when("hasSseStream") ? "use crate::sse_stream::SseStream;" : null);
    }

    /** The import of the hasEventStream group, printed when the file needs it. */
    public List<String> eventStreamImportLines() {
        return OptionalBlock.of(when("hasEventStream") ? "use crate::stream_options::StreamOptions;" : null);
    }

    /** The import of the modelImports group, printed when the file needs it. */
    public List<String> modelImportLines() {
        return OptionalBlock.of(modelImports() ? "use crate::models::*;" : null);
    }

    /** The import of the usesObjectSerializer group, printed when the file needs it. */
    public List<String> objectSerializerImportLines() {
        return OptionalBlock.of(when("usesObjectSerializer") ? "use crate::object_serializer;" : null);
    }

    /** The import of the usesValueSerializer group, printed when the file needs it. */
    public List<String> valueSerializerImportLines() {
        return OptionalBlock.of(when("usesValueSerializer") ? "use crate::value_serializer;" : null);
    }

    /** The import of the usesSerializedValue group, printed when the file needs it. */
    public List<String> serializedValueImportLines() {
        return OptionalBlock.of(when("usesSerializedValue") ? "use crate::value_serializer::SerializedValue;" : null);
    }

    /** The import of the paged operations, printed when the file has one. */
    public List<String> pagedImportLines() {
        return OptionalBlock.of(when("hasPagedOps") ? "use crate::paginator::{ItemsOf, PageFuture, Paginator};" : null);
    }
}

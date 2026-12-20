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

    private List<Boolean> when(String key) {
        return OptionalBlock.when(OptionalBlock.isSet(value(key)));
    }

    /** The operations of the file, as the one group the file is written for. */
    public List<Map<String, Object>> groups() {
        return List.of(operations);
    }

    public List<Boolean> bodySourceImports() {
        return when("hasBodySource");
    }

    public List<Boolean> pagedImports() {
        return when("hasPagedOps");
    }

    private List<Boolean> pagedAnd(String key) {
        return OptionalBlock.when(OptionalBlock.isSet(value("hasPagedOps")) && OptionalBlock.isSet(value(key)));
    }

    public List<Boolean> cursorImports() {
        return pagedAnd("hasCursorPagedOps");
    }

    public List<Boolean> moreImports() {
        return pagedAnd("hasMorePagedOps");
    }

    public List<Boolean> urlImports() {
        return pagedAnd("hasBodyPagedOps");
    }

    public List<Boolean> binaryStreamImports() {
        return when("hasBinaryStream");
    }

    public List<Boolean> jsonLinesImports() {
        return when("hasJsonLinesStream");
    }

    public List<Boolean> sseImports() {
        return when("hasSseStream");
    }

    public List<Boolean> streamOptionsImports() {
        return when("hasEventStream");
    }

    public List<Boolean> modelImports() {
        return when("usesModels");
    }

    public List<Boolean> objectSerializerImports() {
        return when("usesObjectSerializer");
    }

    public List<Boolean> valueSerializerImports() {
        return when("usesValueSerializer");
    }

    public List<Boolean> serializedValueImports() {
        return when("usesSerializedValue");
    }

    /** The end marker of an event stream, when the client is generated with one. */
    public List<Object> terminators() {
        return OptionalBlock.of(OptionalBlock.isSet(value("hasSseTerminator")) ? value("sseTerminator") : null);
    }

    public boolean noTerminatorFlag() {
        return !OptionalBlock.isSet(value("hasSseTerminator"));
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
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
        if (docs instanceof io.swagger.v3.oas.models.ExternalDocumentation) {
            url = ((io.swagger.v3.oas.models.ExternalDocumentation) docs).getUrl();
            description = ((io.swagger.v3.oas.models.ExternalDocumentation) docs).getDescription();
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
                variants.add(variant(RustTexts.copy(variantRow)));
            }
            type.put("variants", variants);
            types.add(type);
        }
        return types;
    }

    private Map<String, Object> variant(Map<String, Object> variant) {
        final List<Map<String, Object>> variables = new ArrayList<>();
        for (final Object variableRow : RustTexts.items(variant.get("serverVariables"))) {
            final Map<String, Object> variable = RustTexts.copy(variableRow);
            final boolean enumerated = OptionalBlock.isSet(variable.get("hasEnumValues"));
            variable.put("enumerated", OptionalBlock.when(enumerated));
            variable.put("freeText", OptionalBlock.when(!enumerated));
            variables.add(variable);
        }
        for (int i = 0; i < variables.size(); i++) {
            variables.get(i).put("opening", OptionalBlock.when(i == 0));
            variables.get(i).put("closing", OptionalBlock.when(i + 1 == variables.size()));
        }
        variant.put("serverVariables", variables);
        variant.put("fixed", OptionalBlock.when(variables.isEmpty()));
        final boolean described = OptionalBlock.isSet(variant.get("hasDescription"));
        variant.put(
                "descriptions",
                OptionalBlock.of(described ? docText.comment(RustTexts.text(variant.get("description"))) : null));
        variant.put("undescribed", OptionalBlock.when(!described));
        return variant;
    }
}

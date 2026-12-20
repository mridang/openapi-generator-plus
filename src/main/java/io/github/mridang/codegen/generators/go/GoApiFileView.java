package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * What the head of a Go api file prints beside its operations, as prepared lists. The template reads
 * it as {@code goFile}.
 */
public final class GoApiFileView {

    private final Map<String, Object> file;
    private final Map<String, Object> operations;
    private final DocText doc;

    GoApiFileView(Map<String, Object> file, Map<String, Object> operations, DocText doc) {
        this.file = file;
        this.operations = operations;
        this.doc = doc;
    }

    @Nullable
    private Object value(String key) {
        return operations.containsKey(key) ? operations.get(key) : file.get(key);
    }

    /** One item when an operation of the file takes an Options object. */
    public boolean optionsImportsFlag() {
        return OptionalBlock.isSet(value("optionsImports"));
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** The summary of the tag as a comment, when it has one. */
    public List<String> tagSummaryComments() {
        return comment("tagSummary");
    }

    /** The description of the tag as a comment, when it has one. */
    public List<String> tagDescriptionComments() {
        return comment("tagDescription");
    }

    /** One item when the tag has a parent. */
    public boolean tagParentsFlag() {
        return OptionalBlock.isSet(value("tagParent"));
    }

    /** The external documentation of the tag, when it declares some. */
    public List<Map<String, Object>> tagExternalDocs() {
        final Object docs = value("tagExternalDocs");
        if (docs instanceof Map) {
            final Map<?, ?> map = (Map<?, ?>) docs;
            return List.of(Map.of(
                    "url", Objects.toString(map.get("url"), ""),
                    "line", doc.line(Objects.toString(map.get("description"), ""))));
        }
        return GoOperationView.externalDocs((ExternalDocumentation) docs, doc);
    }

    private List<String> comment(String key) {
        final Object text = value(key);
        return OptionalBlock.of(OptionalBlock.isSet(text) ? doc.comment(String.valueOf(text)) : null);
    }
}

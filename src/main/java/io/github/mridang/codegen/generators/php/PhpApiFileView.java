package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * What the logicless PHP templates of an API class and its interface print outside of any operation:
 * the imports that depend on what the operations use, and the description of the tag the class stands
 * for. Read as {@code phpFile} by the file and {@code phpTag} by the class.
 */
public final class PhpApiFileView {

    private PhpApiFileView() {}

    static void attach(Map<String, Object> file, Map<String, Object> operations, DocText text,
            boolean binaryStream, boolean paged, boolean sseStream, boolean streamMethod) {
        final Map<String, Object> out = new HashMap<>();
        out.put("byteStreamImports", OptionalBlock.when(binaryStream));
        out.put("paginatorImports", OptionalBlock.when(paged));
        out.put("sseStreamImports", OptionalBlock.when(sseStream));
        out.put("streamOptionsImports", OptionalBlock.when(streamMethod));
        out.put("anonymousAuthImports", OptionalBlock.of(
                Boolean.TRUE.equals(file.get("hasAnySecurityNoneOp")) ? "Auth\\NoAuth" : null));
        out.put("groups", List.of(operations));
        file.put("phpFile", out);

        final Map<String, Object> tag = new HashMap<>();
        tag.put("summaries", prose(text, operations.get("tagSummary")));
        tag.put("descriptions", prose(text, operations.get("tagDescription")));
        tag.put("parents", prose(text, operations.get("tagParent")));
        final List<Map<String, String>> docs = new ArrayList<>();
        final Object external = operations.get("tagExternalDocs");
        if (external instanceof Map) {
            final Map<?, ?> link = (Map<?, ?>) external;
            docs.add(Map.of(
                    "url", text.comment(Objects.toString(link.get("url"), "")),
                    "label",
                    text.comment(DocText.Unescape.DOUBLE_QUOTED.apply(Objects.toString(link.get("description"), "")))));
        }
        tag.put("externalDocs", docs);
        operations.put("phpTag", tag);
    }

    private static List<String> prose(DocText text, @Nullable Object value) {
        final String raw = Objects.toString(value, "");
        return OptionalBlock.of(raw.isEmpty() ? null : text.comment(DocText.Unescape.DOUBLE_QUOTED.apply(raw)));
    }
}

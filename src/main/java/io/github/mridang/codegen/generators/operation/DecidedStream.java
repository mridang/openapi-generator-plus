package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.CodeNames;
import io.github.mridang.codegen.rules.StreamedMediaTypeRule;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Whether and how one operation streams, as the shared generator decided it from the media types of its 2xx
 * responses and the kind of its request body. It is immutable; a language supplies only the text of the stream
 * types it prints.
 */
public final class DecidedStream {

    private static final Logger LOGGER = LoggerFactory.getLogger(DecidedStream.class);

    /** Response media types that are server-sent events. */
    private static final Set<String> SSE_MEDIA_TYPES = Set.of("text/event-stream");

    /** What the success response of an operation streams. */
    public enum Kind {
        NONE("none"), SSE("sse"), JSON_LINES("jsonlines"), BINARY("binary");

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        /** The word the templates know the kind by. */
        public String key() {
            return key;
        }
    }

    private final Kind kind;
    private final boolean recordSeparated;
    @Nullable
    private final String declaredItemType;
    private final boolean eventIsText;
    private final boolean requestBody;
    private final String methodName;
    private final String suffixedMethodName;

    private DecidedStream(Kind kind, boolean recordSeparated, @Nullable String declaredItemType, boolean eventIsText,
            boolean requestBody, String methodName, String suffixedMethodName) {
        this.kind = kind;
        this.recordSeparated = recordSeparated;
        this.declaredItemType = declaredItemType;
        this.eventIsText = eventIsText;
        this.requestBody = requestBody;
        this.methodName = methodName;
        this.suffixedMethodName = suffixedMethodName;
    }

    /**
     * Decides whether and how an operation streams. A JSON Lines, JSON text sequence, sequential multipart or event stream response that is declared beside
     * a JSON or binary one gets no stream method, and neither does a binary response beside a status that answers with JSON.
     *
     * @param op the operation
     * @param body the decided request body of the operation
     * @return the decision
     */
    public static DecidedStream of(CodegenOperation op, DecidedBody body) {
        Kind kind = Kind.NONE;
        boolean hasJsonSuccess = false;
        boolean hasBinarySuccess = false;
        boolean jsonOnlySuccess = false;
        boolean recordSeparated = false;
        CodegenProperty itemSchema = null;
        if (op.responses != null) {
            for (CodegenResponse r : op.responses) {
                if (r == null || r.code == null || !r.code.startsWith("2") || r.getContent() == null) {
                    continue;
                }
                boolean json = false;
                boolean binary = false;
                for (Map.Entry<String, CodegenMediaType> e : r.getContent().entrySet()) {
                    String mt = baseMediaType(e.getKey());
                    CodegenProperty schema = e.getValue() == null ? null : e.getValue().getSchema();
                    boolean open = kind == Kind.NONE || kind == Kind.BINARY;
                    if (SSE_MEDIA_TYPES.contains(mt)) {
                        if (open) {
                            kind = Kind.SSE;
                            itemSchema = schema;
                        }
                    } else if (StreamedMediaTypeRule.isJsonLines(mt) || StreamedMediaTypeRule.isJsonSeq(mt)
                            || isSequentialMultipart(mt, e.getValue())) {
                        if (open) {
                            kind = Kind.JSON_LINES;
                            recordSeparated = StreamedMediaTypeRule.isJsonSeq(mt);
                            itemSchema = schema;
                        }
                    } else if ("application/octet-stream".equals(mt) || (schema != null && schema.isBinary)) {
                        hasBinarySuccess = true;
                        binary = true;
                        if (kind == Kind.NONE) {
                            kind = Kind.BINARY;
                        }
                    } else if (mt.contains("json")) {
                        hasJsonSuccess = true;
                        json = true;
                    }
                }
                jsonOnlySuccess |= json && !binary;
            }
        }
        if (kind == Kind.BINARY && jsonOnlySuccess) {
            // The success bodies are one union (MultipleSuccessResponsesRule), whose binary member is read as bytes.
            kind = Kind.NONE;
        }
        if ((kind == Kind.SSE || kind == Kind.JSON_LINES) && (hasJsonSuccess || hasBinarySuccess)) {
            LOGGER.warn("Operation {} mixes a streaming 2xx media type with another one; no stream"
                    + " method is generated for it.", op.operationId);
            kind = Kind.NONE;
            itemSchema = null;
        }
        boolean events = kind == Kind.SSE || kind == Kind.JSON_LINES;
        boolean text = kind == Kind.SSE && (itemSchema == null
                || (itemSchema.isString && !itemSchema.isModel && !itemSchema.isEnum));
        return new DecidedStream(kind, kind == Kind.JSON_LINES && recordSeparated,
                events && itemSchema != null ? itemSchema.dataType : null, text,
                body.kind() == DecidedBody.Kind.BINARY,
                CodeNames.streamMethodName(op.nickname == null ? op.operationId : op.nickname),
                op.operationId + "_stream");
    }

    /**
     * Whether an operation is streamed as far as pagination is concerned: any of its responses declares a
     * server-sent event, JSON Lines or octet-stream body, or it takes a binary body (D123). This is wider than
     * {@link #kind}: it looks at every response and never downgrades a mixed one.
     *
     * @param op the operation
     * @param body the decided request body of the operation
     * @return whether the operation is never paged because it streams
     */
    static boolean excludesPagination(CodegenOperation op, DecidedBody body) {
        if (op.responses != null) {
            for (CodegenResponse r : op.responses) {
                if (r == null || r.getContent() == null) {
                    continue;
                }
                for (String key : r.getContent().keySet()) {
                    String mt = baseMediaType(key);
                    if (SSE_MEDIA_TYPES.contains(mt) || StreamedMediaTypeRule.isJsonLines(mt)
                            || isSequentialMultipart(mt, r.getContent().get(key))
                            || mt.equals("application/octet-stream")) {
                        return true;
                    }
                }
            }
        }
        return body.kind() == DecidedBody.Kind.BINARY;
    }

    /**
     * A media type without its parameters, in lower case.
     *
     * @param mediaType the media type as declared, or null
     * @return the bare media type
     */
    static String baseMediaType(@Nullable String mediaType) {
        if (mediaType == null) {
            return "";
        }
        int semicolon = mediaType.indexOf(';');
        String bare = semicolon < 0 ? mediaType : mediaType.substring(0, semicolon);
        return bare.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * A {@code multipart/mixed} media type that declares an item schema (OpenAPI 3.2 sequential media types): each
     * part is one item. The loader and {@code StreamedMediaTypeRule} mark it, because once the item schema has moved
     * onto {@code schema} a sequential body cannot otherwise be told from an ordinary multipart object.
     */
    private static boolean isSequentialMultipart(String mt, @Nullable CodegenMediaType media) {
        return "multipart/mixed".equals(mt) && media != null && media.vendorExtensions != null
                && Boolean.TRUE.equals(media.vendorExtensions.get(StreamedMediaTypeRule.SEQUENTIAL_EXTENSION));
    }

    /** What the success response streams. */
    public Kind kind() {
        return kind;
    }

    /** Whether the success response is a stream of bytes. */
    public boolean binary() {
        return kind == Kind.BINARY;
    }

    /** Whether the success response is a stream of server-sent events. */
    public boolean sse() {
        return kind == Kind.SSE;
    }

    /** Whether the success response is a stream of JSON values, by line or by record. */
    public boolean jsonLines() {
        return kind == Kind.JSON_LINES;
    }

    /** Whether the success response is a stream of events or values; such an operation has no buffered method. */
    public boolean events() {
        return kind == Kind.SSE || kind == Kind.JSON_LINES;
    }

    /** Whether the values are a JSON text sequence (RFC 7464): records introduced by the RS byte. */
    public boolean recordSeparated() {
        return recordSeparated;
    }

    /** The type the item or event schema declares, as the language prints it, or null. */
    @Nullable
    public String declaredItemType() {
        return declaredItemType;
    }

    /** Whether the data of an event is handed over as the raw text. */
    public boolean eventIsText() {
        return eventIsText;
    }

    /** The type each event or line is decoded as, or null when it is handed over as text. */
    @Nullable
    public String decodedItemType() {
        return eventIsText ? null : declaredItemType;
    }

    /** Whether the operation takes a binary request body, which is streamed. */
    public boolean requestBody() {
        return requestBody;
    }

    /** Whether the operation gets a stream method, for its response or for its body. */
    public boolean hasMethod() {
        return kind != Kind.NONE || requestBody;
    }

    /** The name of the stream method, derived from the method name. */
    public String methodName() {
        return methodName;
    }

    /** The operation id with {@code _stream} appended as it stands, a reserved-word escape included. */
    public String suffixedMethodName() {
        return suffixedMethodName;
    }
}

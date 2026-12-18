package io.github.mridang.codegen.generators.operation;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * The request body of one operation as the shared generator decided it: what kind of body it sends, whether the
 * caller streams it from a source and which form part it cannot be sent without. It is immutable and the same in
 * every language; a language supplies only the text of the types it prints.
 */
public final class DecidedBody {

    /** What an operation sends as its request body. */
    public enum Kind {
        NONE, JSON, FORM, MULTIPART, BINARY, TEXT, OTHER;

        /** The word the templates know the kind by. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Kind kind;
    private final boolean requiredButEmpty;
    private final boolean requiredMultipart;
    private final String firstRequiredField;

    private DecidedBody(Kind kind, boolean requiredButEmpty, boolean requiredMultipart, String firstRequiredField) {
        this.kind = kind;
        this.requiredButEmpty = requiredButEmpty;
        this.requiredMultipart = requiredMultipart;
        this.firstRequiredField = firstRequiredField;
    }

    /**
     * Decides the request body of an operation.
     *
     * @param op the operation
     * @param effectiveConsumes the media type the operation sends by default
     * @return the decided body
     */
    public static DecidedBody of(CodegenOperation op, String effectiveConsumes) {
        String firstRequired = "";
        boolean anyRequired = false;
        if (op.formParams != null) {
            for (CodegenParameter field : op.formParams) {
                if (field.required) {
                    firstRequired = field.baseName;
                    anyRequired = true;
                    break;
                }
            }
        }
        return new DecidedBody(kindOf(op, effectiveConsumes), isRequiredButEmpty(op),
                op.isMultipart && anyRequired, firstRequired);
    }

    private static Kind kindOf(CodegenOperation op, String effectiveConsumes) {
        boolean form = op.formParams != null && !op.formParams.isEmpty();
        if (op.bodyParam == null && !form) {
            return Kind.NONE;
        }
        if (op.isMultipart) {
            return Kind.MULTIPART;
        }
        if (form) {
            return Kind.FORM;
        }
        if (op.bodyParam != null && op.bodyParam.isBinary) {
            return Kind.BINARY;
        }
        String mediaType = effectiveConsumes.toLowerCase(Locale.ROOT);
        if (mediaType.contains("json")) {
            return Kind.JSON;
        }
        if (mediaType.startsWith("text/")) {
            return Kind.TEXT;
        }
        if (mediaType.contains("form-urlencoded")) {
            return Kind.FORM;
        }
        if (mediaType.contains("multipart")) {
            return Kind.MULTIPART;
        }
        return Kind.OTHER;
    }

    /** Whether the normaliser tagged the body as required with no content of its own. */
    private static boolean isRequiredButEmpty(CodegenOperation op) {
        return op.bodyParam != null && op.bodyParam.vendorExtensions != null
                && Boolean.TRUE.equals(op.bodyParam.vendorExtensions.get("x-is-empty-body"));
    }

    /**
     * Whether an operation takes a raw binary body, which the caller hands over as a source that is read while
     * the request is sent. A multipart or form body is not one, whatever its fields hold. This reads the
     * operation alone, because a language retypes the body before the rest of the operation is decided.
     *
     * @param op the operation
     * @return whether the body is streamed from a source
     */
    public static boolean isStreamedUpload(CodegenOperation op) {
        return op.bodyParam != null && op.bodyParam.isBinary && !op.isMultipart
                && (op.formParams == null || op.formParams.isEmpty());
    }

    /**
     * Gives the body parameter of a streamed upload the type a language uploads from. An operation that is not
     * a streamed upload is left alone.
     *
     * @param op the operation, whose body parameters are retyped in place
     * @param dataType the printed type of the body
     * @param baseType the base type of the body, or null to keep the one it has
     * @return whether the operation is a streamed upload
     */
    public static boolean retypeStreamedUpload(CodegenOperation op, String dataType, @Nullable String baseType) {
        if (!isStreamedUpload(op)) {
            return false;
        }
        retype(op.bodyParam, dataType, baseType);
        if (op.allParams != null) {
            for (CodegenParameter p : op.allParams) {
                if (p.isBodyParam) {
                    retype(p, dataType, baseType);
                }
            }
        }
        return true;
    }

    /**
     * Retypes a body that a language prints as its file type, after the operation has been decided: the body
     * parameter and the body argument of the signature. A body printed as anything else is left alone.
     *
     * @param op the operation, whose body and signature are retyped in place
     * @param printed the type the language prints a file as
     * @param replacement the type the language uploads a raw body from
     */
    public static void retypePrintedUpload(CodegenOperation op, String printed, String replacement) {
        if (op.bodyParam == null || !printed.equals(op.bodyParam.dataType)) {
            return;
        }
        op.bodyParam.dataType = replacement;
        /* The documented type was spelled before the retype, so a doc comment would keep the old one. */
        op.bodyParam.vendorExtensions.replace("docType", printed, replacement);
        for (CodegenParameter param : op.allParams) {
            if (param.isBodyParam) {
                param.vendorExtensions.replace("docType", printed, replacement);
            }
        }
        Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        Object arguments = ((Map<?, ?>) decorators).get("signatureArgs");
        if (!(arguments instanceof List)) {
            return;
        }
        for (Object argument : (List<?>) arguments) {
            @SuppressWarnings("unchecked")
            Map<String, Object> row = (Map<String, Object>) argument;
            if (Boolean.TRUE.equals(row.get("isBody"))) {
                row.put("dataType", replacement);
            }
        }
    }

    private static void retype(CodegenParameter param, String dataType, @Nullable String baseType) {
        param.dataType = dataType;
        param.datatypeWithEnum = dataType;
        if (baseType != null) {
            param.baseType = baseType;
        }
    }

    /** What the operation sends. */
    public Kind kind() {
        return kind;
    }

    /** Whether the body is required although it declares no content. */
    public boolean requiredButEmpty() {
        return requiredButEmpty;
    }

    /** Whether the body is multipart with a required part, so a call without its fields cannot be sent. */
    public boolean requiredMultipart() {
        return requiredMultipart;
    }

    /** The wire name of the first required form field, or the empty string when none is required. */
    public String firstRequiredField() {
        return firstRequiredField;
    }
}

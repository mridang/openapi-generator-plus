package io.github.mridang.codegen.generators.operation;

import java.util.List;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * Finds the file parts of a multipart operation and gives them the type a language uploads a file from. A language
 * supplies the printed type of one file and of a list of files, and names the rule its file parts are found by.
 */
public final class MultipartFileParts {

    /** Which parameters of a multipart operation are file parts. */
    public enum Rule {
        /** A form parameter that is a file or a binary string, or a list of either. */
        FORM_FILE_OR_BINARY,
        /** A parameter that is a file, or a list of files. A binary string that is not a file is no file part. */
        FILE
    }

    private MultipartFileParts() {
    }

    /**
     * Retypes the file parts among the form parameters and all parameters of an operation. An operation that is not
     * multipart is left alone.
     *
     * @param op the operation, whose parameters are retyped in place
     * @param rule which parameters are file parts
     * @param one the type of a single file part
     * @param many the type of a list of file parts
     * @param baseType the base type of every file part, or null when the base type is the printed type itself
     */
    public static void retype(CodegenOperation op, Rule rule, String one, String many, @Nullable String baseType) {
        if (!op.isMultipart) {
            return;
        }
        retype(op.formParams, rule, one, many, baseType);
        retype(op.allParams, rule, one, many, baseType);
    }

    private static void retype(@Nullable List<CodegenParameter> params, Rule rule, String one, String many,
            @Nullable String baseType) {
        if (params == null) {
            return;
        }
        for (CodegenParameter p : params) {
            if (!isFilePart(p, rule)) {
                continue;
            }
            String type = p.isArray ? many : one;
            p.dataType = type;
            p.datatypeWithEnum = type;
            p.baseType = baseType == null ? type : baseType;
        }
    }

    private static boolean isFilePart(CodegenParameter p, Rule rule) {
        boolean files = p.isArray && p.items != null
                && (p.items.isFile || (rule == Rule.FORM_FILE_OR_BINARY && p.items.isBinary));
        if (rule == Rule.FILE) {
            return p.isFile || files;
        }
        return p.isFormParam && (p.isFile || p.isBinary || files);
    }
}

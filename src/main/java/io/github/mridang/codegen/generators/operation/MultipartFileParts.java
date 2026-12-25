package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.Regexes;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import java.util.regex.Pattern;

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

    /**
     * Retypes the parts of a multipart operation that are a file or a binary string, and the lists of either,
     * whether or not the parameter is marked as a form parameter. A list is recognised by its items only.
     *
     * @param op the operation, whose parameters are retyped in place
     * @param allParams whether all parameters are retyped too, or the form parameters alone
     * @param one the type, and base type, of a single file part
     * @param many the type of a list of file parts
     * @param manyBaseType the base type of a list of file parts, or null to keep the one it has
     */
    public static void retypeFileOrBinary(CodegenOperation op, boolean allParams, String one, String many,
            @Nullable String manyBaseType) {
        if (!op.isMultipart) {
            return;
        }
        for (CodegenParameter p : parameters(op, allParams)) {
            boolean list = p.isArray && p.items != null && (p.items.isFile || p.items.isBinary);
            if (list) {
                p.dataType = many;
                p.datatypeWithEnum = many;
                if (manyBaseType != null) {
                    p.baseType = manyBaseType;
                }
            } else if ((p.isFile || p.isBinary) && !p.isArray && !p.isMap) {
                p.dataType = one;
                p.baseType = one;
                p.datatypeWithEnum = one;
            }
        }
    }

    /**
     * Replaces the type a file is printed as wherever it appears in the printed type of a parameter of a multipart
     * operation, so the containers around it are kept.
     *
     * @param op the operation, whose parameters are retyped in place
     * @param printed the type a file is printed as before the replacement
     * @param replacement the type a language uploads a file from
     * @param baseType the base type of every parameter that was replaced
     */
    public static void replacePrintedType(CodegenOperation op, String printed, String replacement, String baseType) {
        if (!op.isMultipart) {
            return;
        }
        for (CodegenParameter p : parameters(op, true)) {
            if (p.dataType == null || !p.dataType.contains(printed)) {
                continue;
            }
            p.dataType = p.dataType.replace(printed, replacement);
            p.datatypeWithEnum = p.dataType;
            p.baseType = baseType;
        }
    }

    /**
     * Replaces a word of the printed type of every file part among the form parameters of a multipart operation. A
     * parameter whose type already names the replacement is left alone.
     *
     * @param op the operation, whose form parameters are retyped in place
     * @param word the word a file is printed as before the replacement
     * @param replacement the type a language uploads a file from
     */
    public static void replacePrintedWord(CodegenOperation op, String word, String replacement) {
        if (!op.isMultipart) {
            return;
        }
        Pattern wordPattern = null;
        for (CodegenParameter p : parameters(op, false)) {
            boolean file = p.isBinary || p.isFile || (p.items != null && (p.items.isBinary || p.items.isFile));
            if (file && p.dataType != null && !p.dataType.contains(replacement)) {
                if (wordPattern == null) {
                    wordPattern = Regexes.of("\\b" + word + "\\b");
                }
                p.dataType = wordPattern.matcher(p.dataType).replaceAll(replacement);
                p.datatypeWithEnum = p.dataType;
            }
        }
    }

    private static List<CodegenParameter> parameters(CodegenOperation op, boolean allParams) {
        List<CodegenParameter> params = new ArrayList<>();
        if (op.formParams != null) {
            params.addAll(op.formParams);
        }
        if (allParams && op.allParams != null) {
            params.addAll(op.allParams);
        }
        return params;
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

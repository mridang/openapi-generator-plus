package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.MultipartFileParts.Rule;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class MultipartFilePartsTest {

    private static CodegenParameter part(boolean file, boolean binary) {
        CodegenParameter param = new CodegenParameter();
        param.isFormParam = true;
        param.isFile = file;
        param.isBinary = binary;
        param.dataType = "Original";
        return param;
    }

    private static CodegenParameter list(boolean file, boolean binary) {
        CodegenParameter param = part(false, false);
        param.isArray = true;
        param.items = new CodegenProperty();
        param.items.isFile = file;
        param.items.isBinary = binary;
        return param;
    }

    private static String typeAfter(CodegenParameter param, Rule rule, boolean multipart) {
        CodegenOperation op = new CodegenOperation();
        op.isMultipart = multipart;
        op.formParams = new ArrayList<>(List.of(param));
        op.allParams = null;
        MultipartFileParts.retype(op, rule, "One", "Many", null);
        return param.dataType;
    }

    @Test
    void anOperationThatIsNotMultipartIsLeftAlone() {
        assertEquals("Original", typeAfter(part(true, false), Rule.FILE, false));
    }

    @Test
    void aFileIsAFilePartUnderBothRules() {
        for (Rule rule : Rule.values()) {
            assertEquals("One", typeAfter(part(true, false), rule, true), rule.name());
            assertEquals("Many", typeAfter(list(true, false), rule, true), rule.name());
        }
    }

    @Test
    void aBinaryStringIsAFilePartOnlyUnderTheWiderRule() {
        assertEquals("One", typeAfter(part(false, true), Rule.FORM_FILE_OR_BINARY, true));
        assertEquals("Many", typeAfter(list(false, true), Rule.FORM_FILE_OR_BINARY, true));
        assertEquals("Original", typeAfter(part(false, true), Rule.FILE, true));
        assertEquals("Original", typeAfter(list(false, true), Rule.FILE, true));
    }

    @Test
    void theWiderRuleLooksAtFormParametersOnly() {
        CodegenParameter query = part(true, false);
        query.isFormParam = false;
        assertEquals("Original", typeAfter(query, Rule.FORM_FILE_OR_BINARY, true));
    }

    @Test
    void aTextPartIsLeftAlone() {
        for (Rule rule : Rule.values()) {
            assertEquals("Original", typeAfter(part(false, false), rule, true), rule.name());
        }
    }

    @Test
    void theBaseTypeIsTheGivenOneOrThePrintedType() {
        CodegenOperation op = new CodegenOperation();
        op.isMultipart = true;
        CodegenParameter param = list(true, false);
        op.formParams = null;
        op.allParams = new ArrayList<>(List.of(param));
        MultipartFileParts.retype(op, Rule.FILE, "One", "Many", "Base");
        assertEquals("Base", param.baseType);
        MultipartFileParts.retype(op, Rule.FILE, "One", "Many", null);
        assertEquals("Many", param.baseType);
    }

    private static CodegenOperation multipart(CodegenParameter... params) {
        CodegenOperation op = new CodegenOperation();
        op.isMultipart = true;
        op.formParams = new ArrayList<>(List.of(params));
        op.allParams = new ArrayList<>(op.formParams);
        return op;
    }

    @Test
    void aFileOrBinaryPartAndAListOfThemAreRetyped() {
        CodegenParameter one = part(false, true);
        CodegenParameter many = list(true, false);
        many.baseType = "Kept";
        CodegenParameter text = part(false, false);
        MultipartFileParts.retypeFileOrBinary(multipart(one, many, text), true, "One", "Many", null);
        assertEquals("One", one.dataType);
        assertEquals("One", one.baseType);
        assertEquals("Many", many.dataType);
        assertEquals("Kept", many.baseType);
        assertEquals("Original", text.dataType);
    }

    @Test
    void aMapOfFilesIsNotASingleFilePart() {
        CodegenParameter map = part(true, false);
        map.isMap = true;
        MultipartFileParts.retypeFileOrBinary(multipart(map), false, "One", "Many", "One");
        assertEquals("Original", map.dataType);
    }

    @Test
    void thePrintedTypeOfAFileIsReplacedInsideItsContainers() {
        CodegenParameter one = part(true, false);
        one.dataType = "io.Reader";
        CodegenParameter many = list(true, false);
        many.dataType = "[]io.Reader";
        CodegenParameter text = part(false, false);
        MultipartFileParts.replacePrintedType(multipart(one, many, text), "io.Reader", "*Source", "Source");
        assertEquals("*Source", one.dataType);
        assertEquals("[]*Source", many.dataType);
        assertEquals("Source", many.baseType);
        assertEquals("Original", text.dataType);
    }

    @Test
    void thePrintedWordOfAFilePartIsReplaced() {
        CodegenParameter many = list(false, true);
        many.dataType = "List[bytes]";
        CodegenParameter text = part(false, false);
        text.dataType = "bytes";
        MultipartFileParts.replacePrintedWord(multipart(many, text), "bytes", "BodySource");
        assertEquals("List[BodySource]", many.dataType);
        assertEquals("bytes", text.dataType);
    }
}

package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedBody.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class DecidedBodyTest {

    private static CodegenParameter parameter(String name, boolean required) {
        CodegenParameter parameter = new CodegenParameter();
        parameter.baseName = name;
        parameter.required = required;
        return parameter;
    }

    private static CodegenOperation withBody(boolean binary) {
        CodegenOperation op = new CodegenOperation();
        op.bodyParam = parameter("body", true);
        op.bodyParam.isBinary = binary;
        op.formParams = new ArrayList<>();
        return op;
    }

    private static CodegenOperation withFields(boolean multipart, CodegenParameter... fields) {
        CodegenOperation op = new CodegenOperation();
        op.isMultipart = multipart;
        op.formParams = new ArrayList<>(List.of(fields));
        return op;
    }

    @Test
    void decidesTheKindOfABodyFromTheMediaTypeItSends() {
        Map<String, Kind> kinds = Map.of(
                "application/json", Kind.JSON,
                "application/problem+JSON", Kind.JSON,
                "text/plain", Kind.TEXT,
                "application/x-www-form-urlencoded", Kind.FORM,
                "multipart/mixed", Kind.MULTIPART,
                "application/xml", Kind.OTHER);
        kinds.forEach((mediaType, kind) ->
                assertEquals(kind, DecidedBody.of(withBody(false), mediaType).kind(), mediaType));
    }

    @Test
    void anOperationWithoutBodyOrFieldsSendsNothing() {
        assertEquals(Kind.NONE, DecidedBody.of(new CodegenOperation(), "application/json").kind());
    }

    @Test
    void aBinaryBodyIsBinaryWhateverItsMediaType() {
        assertEquals(Kind.BINARY, DecidedBody.of(withBody(true), "application/json").kind());
    }

    @Test
    void formFieldsMakeAFormBody() {
        assertEquals(Kind.FORM, DecidedBody.of(withFields(false, parameter("a", false)), "text/plain").kind());
    }

    @Test
    void aMultipartOperationSendsMultipart() {
        assertEquals(Kind.MULTIPART,
                DecidedBody.of(withFields(true, parameter("a", false)), "application/json").kind());
    }

    @Test
    void theKeyIsTheLowerCaseName() {
        assertEquals("multipart", Kind.MULTIPART.key());
    }

    @Test
    void aMultipartBodyWithARequiredPartIsRequired() {
        DecidedBody body = DecidedBody.of(
                withFields(true, parameter("note", false), parameter("file", true), parameter("id", true)),
                "multipart/form-data");
        assertTrue(body.requiredMultipart());
        assertEquals("file", body.firstRequiredField());
    }

    @Test
    void aMultipartBodyWithOnlyOptionalPartsIsNotRequired() {
        DecidedBody body = DecidedBody.of(withFields(true, parameter("note", false)), "multipart/form-data");
        assertFalse(body.requiredMultipart());
        assertEquals("", body.firstRequiredField());
    }

    @Test
    void aUrlencodedBodyNamesItsFirstRequiredFieldButIsNotMultipart() {
        DecidedBody body = DecidedBody.of(withFields(false, parameter("id", true)), "application/json");
        assertFalse(body.requiredMultipart());
        assertEquals("id", body.firstRequiredField());
    }

    @Test
    void aBodyTaggedEmptyByTheNormaliserIsRequiredButEmpty() {
        CodegenOperation op = withBody(false);
        op.bodyParam.vendorExtensions.put("x-is-empty-body", true);
        assertTrue(DecidedBody.of(op, "application/json").requiredButEmpty());
        assertFalse(DecidedBody.of(withBody(false), "application/json").requiredButEmpty());
    }

    @Test
    void aRawBinaryBodyIsAStreamedUpload() {
        assertTrue(DecidedBody.isStreamedUpload(withBody(true)));
        assertFalse(DecidedBody.isStreamedUpload(withBody(false)));
        assertFalse(DecidedBody.isStreamedUpload(new CodegenOperation()));
    }

    @Test
    void aMultipartOrFormOperationIsNotAStreamedUpload() {
        CodegenOperation multipart = withBody(true);
        multipart.isMultipart = true;
        assertFalse(DecidedBody.isStreamedUpload(multipart));
        CodegenOperation form = withBody(true);
        form.formParams.add(parameter("a", false));
        assertFalse(DecidedBody.isStreamedUpload(form));
    }

    private static CodegenOperation uploading(boolean binary) {
        CodegenOperation op = new CodegenOperation();
        op.bodyParam = new CodegenParameter();
        op.bodyParam.isBinary = binary;
        op.bodyParam.dataType = "File";
        op.bodyParam.baseType = "File";
        CodegenParameter body = new CodegenParameter();
        body.isBodyParam = true;
        body.dataType = "File";
        CodegenParameter query = new CodegenParameter();
        query.dataType = "String";
        op.allParams = new java.util.ArrayList<>(java.util.List.of(body, query));
        return op;
    }

    @Test
    void aStreamedUploadGetsTheUploadTypeOnItsBodyParametersOnly() {
        CodegenOperation op = uploading(true);
        assertTrue(DecidedBody.retypeStreamedUpload(op, "*BodySource", "BodySource"));
        assertEquals("*BodySource", op.bodyParam.dataType);
        assertEquals("*BodySource", op.bodyParam.datatypeWithEnum);
        assertEquals("BodySource", op.bodyParam.baseType);
        assertEquals("*BodySource", op.allParams.get(0).dataType);
        assertEquals("String", op.allParams.get(1).dataType);
    }

    @Test
    void aNullBaseTypeKeepsTheBaseType() {
        CodegenOperation op = uploading(true);
        assertTrue(DecidedBody.retypeStreamedUpload(op, "BodySource", null));
        assertEquals("File", op.bodyParam.baseType);
    }

    @Test
    void aBodyThatIsNotBinaryIsLeftAlone() {
        CodegenOperation op = uploading(false);
        assertFalse(DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource"));
        assertEquals("File", op.bodyParam.dataType);
    }

    @Test
    void aMultipartOperationIsLeftAlone() {
        CodegenOperation op = uploading(true);
        op.isMultipart = true;
        assertFalse(DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource"));
        assertEquals("File", op.allParams.get(0).dataType);
    }

    @org.junit.jupiter.api.Test
    void aBodyPrintedAsAFileIsRetypedWithItsSignatureArgument() {
        org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.bodyParam = new org.openapitools.codegen.CodegenParameter();
        op.bodyParam.dataType = "File";
        java.util.Map<String, Object> body = new java.util.HashMap<>(java.util.Map.of("isBody", true));
        java.util.Map<String, Object> path = new java.util.HashMap<>(java.util.Map.of("dataType", "File"));
        op.vendorExtensions.put("op", java.util.Map.of("signatureArgs", java.util.List.of(path, body)));
        DecidedBody.retypePrintedUpload(op, "File", "Upload");
        org.junit.jupiter.api.Assertions.assertEquals("Upload", op.bodyParam.dataType);
        org.junit.jupiter.api.Assertions.assertEquals("Upload", body.get("dataType"));
        org.junit.jupiter.api.Assertions.assertEquals("File", path.get("dataType"));
    }

    @org.junit.jupiter.api.Test
    void aRetypedBodyIsDocumentedAsTheNewType() {
        org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.bodyParam = new org.openapitools.codegen.CodegenParameter();
        op.bodyParam.dataType = "File";
        op.bodyParam.vendorExtensions.put("docType", "File");
        org.openapitools.codegen.CodegenParameter listed = new org.openapitools.codegen.CodegenParameter();
        listed.isBodyParam = true;
        listed.vendorExtensions.put("docType", "File");
        org.openapitools.codegen.CodegenParameter query = new org.openapitools.codegen.CodegenParameter();
        query.vendorExtensions.put("docType", "File");
        op.allParams.add(listed);
        op.allParams.add(query);
        DecidedBody.retypePrintedUpload(op, "File", "Upload");
        org.junit.jupiter.api.Assertions.assertEquals("Upload", op.bodyParam.vendorExtensions.get("docType"));
        org.junit.jupiter.api.Assertions.assertEquals("Upload", listed.vendorExtensions.get("docType"));
        org.junit.jupiter.api.Assertions.assertEquals("File", query.vendorExtensions.get("docType"));
    }

    @org.junit.jupiter.api.Test
    void aBodyPrintedAsAnotherTypeIsNotRetyped() {
        org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.bodyParam = new org.openapitools.codegen.CodegenParameter();
        op.bodyParam.dataType = "Item";
        DecidedBody.retypePrintedUpload(op, "File", "Upload");
        org.junit.jupiter.api.Assertions.assertEquals("Item", op.bodyParam.dataType);
    }
}

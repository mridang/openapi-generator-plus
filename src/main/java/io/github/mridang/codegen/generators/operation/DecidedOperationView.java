package io.github.mridang.codegen.generators.operation;

import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;

/**
 * What a template may branch on about one operation. It is attached to the operation as
 * {@code vendorExtensions.decided}, so a template reads {@code vendorExtensions.decided.opStreamOnly} and
 * decides nothing itself. The answers are read when the template is rendered, after the shared generator and
 * the language have finished deciding them.
 *
 * <p>Every accessor starts with {@code op} or {@code paging}: the thin-templates check allows a section by the
 * name of an accessor, so a short name here would allow unrelated sections of the same name.
 */
public final class DecidedOperationView {

    private final CodegenOperation operation;
    private final Map<String, Object> decided;

    /**
     * Creates the view.
     *
     * @param operation the operation
     * @param decided the decisions of the operation, by name, which may still grow
     */
    public DecidedOperationView(CodegenOperation operation, Map<String, Object> decided) {
        this.operation = operation;
        this.decided = decided;
    }

    /** Whether the operation is deprecated. */
    public boolean opDeprecated() {
        return operation.isDeprecated;
    }

    /** The printed return type, or null when the operation returns nothing. */
    @Nullable
    public String opReturns() {
        return operation.returnType;
    }

    /** The request body parameter, or null when the operation takes none. */
    @Nullable
    public Object opBodyParameter() {
        return operation.bodyParam;
    }

    /** Whether the operation has form fields. */
    public boolean opFormFields() {
        return operation.getHasFormParams();
    }

    /** Whether the operation declares security schemes. */
    public boolean opAuthMethods() {
        return operation.hasAuthMethods;
    }

    /** The operation id as the document writes it. */
    @Nullable
    public String opIdAsWritten() {
        return operation.operationIdOriginal;
    }

    /** How the operation pages, or null when it has no paged method. */
    @Nullable
    public Object pagingOf() {
        return decided.get("pagination");
    }

    @Nullable
    private Object paging(String name) {
        Object pagination = decided.get("pagination");
        return pagination instanceof Map ? ((Map<?, ?>) pagination).get(name) : null;
    }

    /** The decided {@code hasMultipleConsumes} of the operation. */
    @Nullable
    public Object opHasMultipleConsumes() {
        return decided.get("hasMultipleConsumes");
    }

    /** The decided {@code optionsParamRequired} of the operation. */
    @Nullable
    public Object opOptionsParamRequired() {
        return decided.get("optionsParamRequired");
    }

    /** The decided {@code optionsArgOptional} of the operation. */
    @Nullable
    public Object opOptionsArgOptional() {
        return decided.get("optionsArgOptional");
    }

    /** The decided {@code hasOptionsParam} of the operation. */
    @Nullable
    public Object opHasOptionsParam() {
        return decided.get("hasOptionsParam");
    }

    /** The decided {@code requiredMultipartBody} of the operation. */
    @Nullable
    public Object opRequiredMultipartBody() {
        return decided.get("requiredMultipartBody");
    }

    /** The decided {@code uploadsBodySource} of the operation. */
    @Nullable
    public Object opUploadsBodySource() {
        return decided.get("uploadsBodySource");
    }

    /** The decided {@code streamOnly} of the operation. */
    @Nullable
    public Object opStreamOnly() {
        return decided.get("streamOnly");
    }

    /** The decided {@code streamTyped} of the operation. */
    @Nullable
    public Object opStreamTyped() {
        return decided.get("streamTyped");
    }

    /** The decided {@code streamsSse} of the operation. */
    @Nullable
    public Object opStreamsSse() {
        return decided.get("streamsSse");
    }

    /** The decided {@code streamsBinary} of the operation. */
    @Nullable
    public Object opStreamsBinary() {
        return decided.get("streamsBinary");
    }

    /** The decided {@code streamsJsonLines} of the operation. */
    @Nullable
    public Object opStreamsJsonLines() {
        return decided.get("streamsJsonLines");
    }

    /** The decided {@code streamRecordSeparated} of the operation. */
    @Nullable
    public Object opStreamRecordSeparated() {
        return decided.get("streamRecordSeparated");
    }

    /** The decided {@code streamIsModel} of the operation. */
    @Nullable
    public Object opStreamIsModel() {
        return decided.get("streamIsModel");
    }

    /** The decided {@code hasPagesMethod} of the operation. */
    @Nullable
    public Object opHasPagesMethod() {
        return decided.get("hasPagesMethod");
    }

    /** The decided {@code hasScopeSummary} of the operation. */
    @Nullable
    public Object opHasScopeSummary() {
        return decided.get("hasScopeSummary");
    }

    /** The decided {@code securityNone} of the operation. */
    @Nullable
    public Object opSecurityNone() {
        return decided.get("securityNone");
    }

    /** The decided {@code hasSecuritySchemes} of the operation. */
    @Nullable
    public Object opHasSecuritySchemes() {
        return decided.get("hasSecuritySchemes");
    }

    /** The decided {@code hasMultiple2xx} of the operation. */
    @Nullable
    public Object opHasMultiple2xx() {
        return decided.get("hasMultiple2xx");
    }

    /** The decided {@code hasAllOfGroup} of the operation. */
    @Nullable
    public Object opHasAllOfGroup() {
        return decided.get("hasAllOfGroup");
    }

    /** The decided {@code hasContentTypeSelector} of the operation. */
    @Nullable
    public Object opHasContentTypeSelector() {
        return decided.get("hasContentTypeSelector");
    }

    /** The decided {@code hasErrorSchemaResponses} of the operation. */
    @Nullable
    public Object opHasErrorSchemaResponses() {
        return decided.get("hasErrorSchemaResponses");
    }

    /** The decided {@code hasErrorResponses} of the operation. */
    @Nullable
    public Object opHasErrorResponses() {
        return decided.get("hasErrorResponses");
    }

    /** The decided {@code hasMediaRangeConsumes} of the operation. */
    @Nullable
    public Object opHasMediaRangeConsumes() {
        return decided.get("hasMediaRangeConsumes");
    }

    /** The decided {@code hasOperationExamples} of the operation. */
    @Nullable
    public Object opHasOperationExamples() {
        return decided.get("hasOperationExamples");
    }

    /** The decided {@code hasExposedExtensions} of the operation. */
    @Nullable
    public Object opHasExposedExtensions() {
        return decided.get("hasExposedExtensions");
    }

    /** The decided {@code signatureArgs} of the operation. */
    @Nullable
    public Object opSignatureArgs() {
        return decided.get("signatureArgs");
    }

    /** The decided {@code signatureArgsNoServer} of the operation. */
    @Nullable
    public Object opSignatureArgsNoServer() {
        return decided.get("signatureArgsNoServer");
    }

    /** The decided {@code signatureArgsRequired} of the operation. */
    @Nullable
    public Object opSignatureArgsRequired() {
        return decided.get("signatureArgsRequired");
    }

    /** The decided {@code responseSummaries} of the operation. */
    @Nullable
    public Object opResponseSummaries() {
        return decided.get("responseSummaries");
    }

    /** The decided {@code operationExamples} of the operation. */
    @Nullable
    public Object opOperationExamples() {
        return decided.get("operationExamples");
    }

    /** The decided {@code exposedExtensions} of the operation. */
    @Nullable
    public Object opExposedExtensions() {
        return decided.get("exposedExtensions");
    }

    /** The decided {@code errorResponses} of the operation. */
    @Nullable
    public Object opErrorResponses() {
        return decided.get("errorResponses");
    }

    /** The decided {@code errorSchemaResponses} of the operation. */
    @Nullable
    public Object opErrorSchemaResponses() {
        return decided.get("errorSchemaResponses");
    }

    /** The decided {@code successResponses} of the operation. */
    @Nullable
    public Object opSuccessResponses() {
        return decided.get("successResponses");
    }

    /** The decided {@code mediaRangePrefixes} of the operation. */
    @Nullable
    public Object opMediaRangePrefixes() {
        return decided.get("mediaRangePrefixes");
    }

    /** The decided {@code securityAlternatives} of the operation. */
    @Nullable
    public Object opSecurityAlternatives() {
        return decided.get("securityAlternatives");
    }

    /** The decided {@code securitySchemeOrder} of the operation. */
    @Nullable
    public Object opSecuritySchemeOrder() {
        return decided.get("securitySchemeOrder");
    }

    /** The decided {@code requestWrapperFields} of the operation. */
    @Nullable
    public Object opRequestWrapperFields() {
        return decided.get("requestWrapperFields");
    }

    /** The decided {@code contentTypeOptions} of the operation. */
    @Nullable
    public Object opContentTypeOptions() {
        return decided.get("contentTypeOptions");
    }

    /** The {@code hasHasMore} answer of how the operation pages. */
    @Nullable
    public Object pagingHasHasMore() {
        return paging("hasHasMore");
    }

    /** The {@code isUrlPaged} answer of how the operation pages. */
    @Nullable
    public Object pagingUrlPaged() {
        return paging("isUrlPaged");
    }

    /** The {@code isToken} answer of how the operation pages. */
    @Nullable
    public Object pagingToken() {
        return paging("isToken");
    }

    /** The {@code isBody} answer of how the operation pages. */
    @Nullable
    public Object pagingBody() {
        return paging("isBody");
    }

    /** The {@code isId} answer of how the operation pages. */
    @Nullable
    public Object pagingId() {
        return paging("isId");
    }

    /** The {@code isLink} answer of how the operation pages. */
    @Nullable
    public Object pagingLink() {
        return paging("isLink");
    }

    /** The {@code isOffset} answer of how the operation pages. */
    @Nullable
    public Object pagingOffset() {
        return paging("isOffset");
    }

    /** The {@code isPage} answer of how the operation pages. */
    @Nullable
    public Object pagingPage() {
        return paging("isPage");
    }

    /** The {@code itemsFromBody} answer of how the operation pages. */
    @Nullable
    public Object pagingItemsFromBody() {
        return paging("itemsFromBody");
    }
}

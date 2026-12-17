package io.github.mridang.codegen.generators.operation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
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
    private final Function<String, Object> decided;
    private UnaryOperator<String> signatureType = UnaryOperator.identity();
    private UnaryOperator<String> docProse = UnaryOperator.identity();
    private UnaryOperator<String> docBlock = UnaryOperator.identity();
    private UnaryOperator<String> urlTemplate = UnaryOperator.identity();

    /**
     * Creates the view.
     *
     * @param operation the operation
     * @param decided reads a decision of the operation by name, at the time it is asked
     */
    public DecidedOperationView(CodegenOperation operation, Function<String, Object> decided) {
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

    /** The return type as the language spells it in a signature annotation, empty when there is none. */
    public String opReturnSignatureType() {
        return operation.returnType == null ? "" : signatureType.apply(operation.returnType);
    }

    /**
     * Gives the view the language's spelling of a type in a signature annotation.
     *
     * @param spelling the spelling of a printed type
     * @return this view
     */
    public DecidedOperationView withSignatureType(UnaryOperator<String> spelling) {
        this.signatureType = spelling;
        return this;
    }

    /** Whether the operation declares servers of its own. */
    public boolean opDeclaresServers() {
        return operation.servers != null && !operation.servers.isEmpty();
    }

    /** Whether the request path changes after it is first written: a path parameter or a server sets it. */
    public boolean opPathMutable() {
        return opPathParameters() || opDeclaresServers();
    }

    /** Whether the operation has path parameters. */
    public boolean opPathParameters() {
        return operation.pathParams != null && !operation.pathParams.isEmpty();
    }

    /** Whether the operation has query parameters. */
    public boolean opQueryParameters() {
        return operation.queryParams != null && !operation.queryParams.isEmpty();
    }

    /** Whether the operation has header parameters. */
    public boolean opHeaderParameters() {
        return operation.headerParams != null && !operation.headerParams.isEmpty();
    }

    /** Whether the operation has cookie parameters. */
    public boolean opCookieParameters() {
        return operation.cookieParams != null && !operation.cookieParams.isEmpty();
    }

    /** The decided {@code streamsAny} of the operation. */
    @Nullable
    public Object opStreamsAny() {
        return decided.apply("streamsAny");
    }

    /** The decided {@code streamsTuple} of the operation. */
    @Nullable
    public Object opStreamsTuple() {
        return decided.apply("streamsTuple");
    }

    /** The decided {@code returnsTuple} of the operation. */
    @Nullable
    public Object opReturnsTuple() {
        return decided.apply("returnsTuple");
    }

    /** The decided {@code successVariants} of the operation. */
    @Nullable
    public Object opSuccessVariants() {
        return decided.apply("successVariants");
    }

    /** The decided {@code hasOptionsObject} of the operation. */
    @Nullable
    public Object opHasOptionsObject() {
        return decided.apply("hasOptionsObject");
    }

    /** Whether the cursor of a paged operation is a string. */
    @Nullable
    public Object pagingCursorIsString() {
        return paging("cursorIsString");
    }

    /** Whether the operation has header or cookie parameters, which add to the request headers. */
    public boolean opHeadersMutable() {
        return opHeaderParameters() || opCookieParameters();
    }

    /** Whether a signature of the operation takes any argument. */
    public boolean opTakesArguments() {
        final Object arguments = decided.apply("signatureArgs");
        return arguments instanceof List && !((List<?>) arguments).isEmpty();
    }

    /** Whether the request body of the operation is multipart. */
    public boolean opMultipart() {
        return operation.isMultipart;
    }

    /** The summary of the operation as the language writes prose in documentation. */
    public String opSummaryDoc() {
        return docProse.apply(operation.summary == null ? "" : operation.summary);
    }

    /** The note on the scopes of the operation as the language writes it in documentation. */
    public String opScopesNoteDoc() {
        final Object note = decided.apply("scopesNote");
        return docBlock.apply(note == null ? "" : note.toString());
    }

    /** The summaries of the responses of the operation as the language writes prose in documentation. */
    @Nullable
    public Object opResponseSummaryDocs() {
        final Object summaries = decided.apply("responseSummaries");
        if (!(summaries instanceof List)) {
            return summaries;
        }
        final List<String> out = new ArrayList<>();
        for (final Object summary : (List<?>) summaries) {
            out.add(docProse.apply(String.valueOf(summary)));
        }
        return out;
    }

    /**
     * Gives the view the way the language writes documentation text.
     *
     * @param prose how a line of prose is written
     * @param block how a value that may run over several lines is written
     * @return this view
     */
    public DecidedOperationView withDocSpelling(UnaryOperator<String> prose, UnaryOperator<String> block) {
        this.docProse = prose;
        this.docBlock = block;
        return this;
    }

    /** The path template of the operation as a literal of the language. */
    public String opUrlTemplate() {
        return urlTemplate.apply(operation.path == null ? "" : operation.path);
    }

    /**
     * Gives the view the way the language writes the path template.
     *
     * @param urlTemplate how a path template becomes a literal
     * @return this view
     */
    public DecidedOperationView withCodeSpelling(UnaryOperator<String> urlTemplate) {
        this.urlTemplate = urlTemplate;
        return this;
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
        return decided.apply("pagination");
    }

    @Nullable
    private Object paging(String name) {
        Object pagination = decided.apply("pagination");
        return pagination instanceof Map ? ((Map<?, ?>) pagination).get(name) : null;
    }

    /** The decided {@code hasMultipleConsumes} of the operation. */
    @Nullable
    public Object opHasMultipleConsumes() {
        return decided.apply("hasMultipleConsumes");
    }

    /** The decided {@code optionsParamRequired} of the operation. */
    @Nullable
    public Object opOptionsParamRequired() {
        return decided.apply("optionsParamRequired");
    }

    /** The decided {@code optionsArgOptional} of the operation. */
    @Nullable
    public Object opOptionsArgOptional() {
        return decided.apply("optionsArgOptional");
    }

    /** The decided {@code hasOptionsParam} of the operation. */
    @Nullable
    public Object opHasOptionsParam() {
        return decided.apply("hasOptionsParam");
    }

    /** The decided {@code requiredMultipartBody} of the operation. */
    @Nullable
    public Object opRequiredMultipartBody() {
        return decided.apply("requiredMultipartBody");
    }

    /** The decided {@code uploadsBodySource} of the operation. */
    @Nullable
    public Object opUploadsBodySource() {
        return decided.apply("uploadsBodySource");
    }

    /** The decided {@code streamOnly} of the operation. */
    @Nullable
    public Object opStreamOnly() {
        return decided.apply("streamOnly");
    }

    /** The decided {@code streamTyped} of the operation. */
    @Nullable
    public Object opStreamTyped() {
        return decided.apply("streamTyped");
    }

    /** The decided {@code streamsSse} of the operation. */
    @Nullable
    public Object opStreamsSse() {
        return decided.apply("streamsSse");
    }

    /** The decided {@code streamsBinary} of the operation. */
    @Nullable
    public Object opStreamsBinary() {
        return decided.apply("streamsBinary");
    }

    /** The decided {@code streamsJsonLines} of the operation. */
    @Nullable
    public Object opStreamsJsonLines() {
        return decided.apply("streamsJsonLines");
    }

    /** The decided {@code streamRecordSeparated} of the operation. */
    @Nullable
    public Object opStreamRecordSeparated() {
        return decided.apply("streamRecordSeparated");
    }

    /** The decided {@code streamIsModel} of the operation. */
    @Nullable
    public Object opStreamIsModel() {
        return decided.apply("streamIsModel");
    }

    /** The decided {@code hasPagesMethod} of the operation. */
    @Nullable
    public Object opHasPagesMethod() {
        return decided.apply("hasPagesMethod");
    }

    /** The decided {@code hasScopeSummary} of the operation. */
    @Nullable
    public Object opHasScopeSummary() {
        return decided.apply("hasScopeSummary");
    }

    /** The decided {@code securityNone} of the operation. */
    @Nullable
    public Object opSecurityNone() {
        return decided.apply("securityNone");
    }

    /** The decided {@code hasSecuritySchemes} of the operation. */
    @Nullable
    public Object opHasSecuritySchemes() {
        return decided.apply("hasSecuritySchemes");
    }

    /** The decided {@code hasMultiple2xx} of the operation. */
    @Nullable
    public Object opHasMultiple2xx() {
        return decided.apply("hasMultiple2xx");
    }

    /** The decided {@code hasAllOfGroup} of the operation. */
    @Nullable
    public Object opHasAllOfGroup() {
        return decided.apply("hasAllOfGroup");
    }

    /** The decided {@code hasContentTypeSelector} of the operation. */
    @Nullable
    public Object opHasContentTypeSelector() {
        return decided.apply("hasContentTypeSelector");
    }

    /** The decided {@code hasErrorSchemaResponses} of the operation. */
    @Nullable
    public Object opHasErrorSchemaResponses() {
        return decided.apply("hasErrorSchemaResponses");
    }

    /** The decided {@code hasErrorResponses} of the operation. */
    @Nullable
    public Object opHasErrorResponses() {
        return decided.apply("hasErrorResponses");
    }

    /** The decided {@code hasMediaRangeConsumes} of the operation. */
    @Nullable
    public Object opHasMediaRangeConsumes() {
        return decided.apply("hasMediaRangeConsumes");
    }

    /** The decided {@code hasOperationExamples} of the operation. */
    @Nullable
    public Object opHasOperationExamples() {
        return decided.apply("hasOperationExamples");
    }

    /** The decided {@code hasExposedExtensions} of the operation. */
    @Nullable
    public Object opHasExposedExtensions() {
        return decided.apply("hasExposedExtensions");
    }

    /** The decided {@code signatureArgs} of the operation. */
    @Nullable
    public Object opSignatureArgs() {
        return decided.apply("signatureArgs");
    }

    /** The decided {@code signatureArgsNoServer} of the operation. */
    @Nullable
    public Object opSignatureArgsNoServer() {
        return decided.apply("signatureArgsNoServer");
    }

    /** The decided {@code signatureArgsRequired} of the operation. */
    @Nullable
    public Object opSignatureArgsRequired() {
        return decided.apply("signatureArgsRequired");
    }

    /** The decided {@code responseSummaries} of the operation. */
    @Nullable
    public Object opResponseSummaries() {
        return decided.apply("responseSummaries");
    }

    /** The decided {@code operationExamples} of the operation. */
    @Nullable
    public Object opOperationExamples() {
        return decided.apply("operationExamples");
    }

    /** The decided {@code exposedExtensions} of the operation. */
    @Nullable
    public Object opExposedExtensions() {
        return decided.apply("exposedExtensions");
    }

    /** The decided {@code errorResponses} of the operation. */
    @Nullable
    public Object opErrorResponses() {
        return decided.apply("errorResponses");
    }

    /** The decided {@code errorSchemaResponses} of the operation. */
    @Nullable
    public Object opErrorSchemaResponses() {
        return decided.apply("errorSchemaResponses");
    }

    /** The decided {@code successResponses} of the operation. */
    @Nullable
    public Object opSuccessResponses() {
        return decided.apply("successResponses");
    }

    /** The decided {@code mediaRangePrefixes} of the operation. */
    @Nullable
    public Object opMediaRangePrefixes() {
        return decided.apply("mediaRangePrefixes");
    }

    /** The decided {@code securityAlternatives} of the operation. */
    @Nullable
    public Object opSecurityAlternatives() {
        return decided.apply("securityAlternatives");
    }

    /** The decided {@code securitySchemeOrder} of the operation. */
    @Nullable
    public Object opSecuritySchemeOrder() {
        return decided.apply("securitySchemeOrder");
    }

    /** The decided {@code requestWrapperFields} of the operation. */
    @Nullable
    public Object opRequestWrapperFields() {
        return decided.apply("requestWrapperFields");
    }

    /** The decided {@code contentTypeOptions} of the operation. */
    @Nullable
    public Object opContentTypeOptions() {
        return decided.apply("contentTypeOptions");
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

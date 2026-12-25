package io.github.mridang.codegen.generators.operation;

import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.OptionalBlock;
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
 * <p>Every accessor starts with {@code op}, {@code paging}, {@code call} or {@code arg}: the thin-templates check allows a section by the
 * name of an accessor, so a short name here would allow unrelated sections of the same name.
 */
public final class DecidedOperationView {

    private final CodegenOperation operation;
    private final Function<String, Object> decided;
    private UnaryOperator<String> signatureType = UnaryOperator.identity();
    private UnaryOperator<String> docProse = UnaryOperator.identity();
    private UnaryOperator<String> deprecationDoc = UnaryOperator.identity();
    private UnaryOperator<String> docBlock = UnaryOperator.identity();
    private UnaryOperator<String> literalBody = UnaryOperator.identity();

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

    /** The text of the deprecation marker as the language writes prose in documentation. */
    public String opDeprecationDoc() {
        return deprecationDoc.apply(deprecationMessage());
    }

    /** The text of the deprecation marker as the body of a string literal. */
    public String opDeprecationLiteral() {
        return literalBody.apply(deprecationMessage());
    }

    /**
     * Gives the view the language's spelling of the deprecation text in a documentation comment, which is
     * one line of text the document wrote.
     *
     * @param spelling the spelling of the text
     * @return this view
     */
    public DecidedOperationView withDeprecationSpelling(UnaryOperator<String> spelling) {
        this.deprecationDoc = spelling;
        return this;
    }

    /** The text of the deprecation marker as the document has it. */
    String deprecationMessage() {
        final Object message = decided.apply("deprecationMessage");
        return message == null ? LifecycleNotes.DEPRECATED : String.valueOf(message);
    }

    /**
     * The view the generator gave an operation, or a view without decisions when it gave none.
     *
     * @param operation the operation
     * @return the view
     */
    public static DecidedOperationView of(CodegenOperation operation) {
        return operation.vendorExtensions.get("decided") instanceof DecidedOperationView view
                ? view : new DecidedOperationView(operation, key -> null);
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

    /** The summary of the operation as the language writes prose in documentation. */
    public String opSummaryDoc() {
        return docProse.apply(operation.summary == null ? "" : operation.summary);
    }

    /** The summary of the method that returns the full result, as the language writes prose in documentation. */
    public String opHttpInfoSummaryDoc() {
        return docProse.apply(OperationProse.withHttpInfo(operation.summary, operation.operationId));
    }

    /** The description of the options argument, the same in every SDK. */
    public String opOptionsDoc() {
        return OperationProse.options(takesParameters());
    }

    /** The description of the options argument of a method that reads a list page by page. */
    public String opPageOptionsDoc() {
        return OperationProse.pageOptions(takesParameters());
    }

    private boolean takesParameters() {
        return !operation.queryParams.isEmpty() || !operation.headerParams.isEmpty()
                || !operation.formParams.isEmpty() || !operation.cookieParams.isEmpty();
    }

    /** The notes of the operation as the language writes prose in documentation, or null when it has none. */
    @Nullable
    public String opNotesDoc() {
        return operation.notes == null || operation.notes.isEmpty() ? null : docProse.apply(operation.notes);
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

    /** The path template of the operation, as the inside of a string literal of the language. */
    public String opUrlTemplate() {
        return literalBody.apply(operation.path == null ? "" : operation.path);
    }

    /** The operation id as the document wrote it, as the inside of a string literal of the language. */
    public String opIdLiteral() {
        final String id = callSpecOperationId();
        return literalBody.apply(id == null ? "" : id);
    }

    /**
     * Gives the view the way the language escapes text for the inside of a string literal.
     *
     * @param literalBody how a text becomes the inside of a literal
     * @return this view
     */
    public DecidedOperationView withLiteralSpelling(UnaryOperator<String> literalBody) {
        this.literalBody = literalBody;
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

    /** The operation id as the name of a local declaration. */
    public String opLocalName() {
        return io.github.mridang.codegen.generators.NamingConvention.CAMEL_CASE.apply(operation.operationId);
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

    /** The decided {@code hasStreamingResponse} of the operation. */
    @Nullable
    public Object opHasStreamingResponse() {
        return decided.apply("hasStreamingResponse");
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

    /** The decided {@code hasErrorBuilders} of the operation. */
    @Nullable
    public Object opHasErrorBuilders() {
        return decided.apply("hasErrorBuilders");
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

    /** The decided {@code errorBuilders} of the operation. */
    @Nullable
    public Object opErrorBuilders() {
        return decided.apply("errorBuilders");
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

    /** The arguments of the full signature, in declaration order. */
    public List<Argument> callSignature() {
        return arguments("signatureArgs");
    }

    /** The arguments of the signature without the server selector. */
    public List<Argument> callSignatureNoServer() {
        return arguments("signatureArgsNoServer");
    }

    /** The arguments of the signature without the server selector and the options object. */
    public List<Argument> callSignatureNoServerNoOptions() {
        return arguments("signatureArgsNoServerNoOptions");
    }

    /** The arguments that pass a null server to the full form. */
    public List<Argument> callArgumentsNullServer() {
        return arguments("callArgsNullServer");
    }

    /** Whether the operation returns a value. */
    public boolean callReturns() {
        return operation.returnType != null && !operation.returnType.isEmpty();
    }

    /** The return type, or {@code void} when nothing is returned. */
    public String callReturnOrVoid() {
        return returnOr("void");
    }

    /** The return type, or {@code Void} when nothing is returned. */
    public String callReturnOrBoxedVoid() {
        return returnOr("Void");
    }

    /** The return type, or {@code Unit} when nothing is returned. */
    public String callReturnOrUnit() {
        return returnOr("Unit");
    }

    /** The return type, or {@code object?} when nothing is returned. */
    public String callReturnOrObject() {
        return returnOr("object?");
    }

    /** The return type, or {@code None} when nothing is returned. */
    public String callReturnOrNone() {
        return returnOr("None");
    }

    /** Whether the operation is marked deprecated. */
    public boolean callDeprecated() {
        return operation.isDeprecated;
    }

    /** The operation id as the document wrote it, or the generated one when it wrote none. */
    public String callSpecOperationId() {
        final String original = operation.operationIdOriginal;
        return original == null || original.isEmpty() ? operation.operationId : original;
    }

    /** Whether the document turns retries off for the operation, whatever the caller asks for (D1102). */
    public boolean callNeverRetries() {
        return RetrySwitch.isOff(operation.vendorExtensions);
    }

    /** Whether the call takes per-call settings from an options object, required or not. */
    public boolean callPassesSettings() {
        return flag("optionsArgOptional") || flag("optionsParamRequired");
    }

    /** Whether the options object may be left out. */
    public boolean callOptionsOptional() {
        return flag("optionsArgOptional");
    }

    /** Whether the options object has a required field. */
    public boolean callOptionsRequired() {
        return flag("optionsParamRequired");
    }

    /** Whether the operation has any parameter that belongs on an options object. */
    public boolean callHasOptions() {
        return flag("hasOptionsParam");
    }

    /** Whether the caller chooses the request content type. */
    public boolean callSelectsContentType() {
        return flag("hasMultipleConsumes");
    }

    /** Whether the language marked the operation as taking a request content type. */
    @Nullable
    public Object callContentTypeChoice() {
        return operation.vendorExtensions.get("hasMultipleConsumes");
    }

    /** The request content type argument of a logicless template: one item when the caller chooses it. */
    public List<Boolean> callContentTypeArguments() {
        final Object choice = callContentTypeChoice();
        return OptionalBlock.when(choice != null && !Boolean.FALSE.equals(choice));
    }

    /** Whether a declared request type is a media range. */
    public boolean callMediaRanges() {
        return flag("hasMediaRangeConsumes");
    }

    /** The prefixes of the declared media ranges. */
    @Nullable
    public Object callMediaRangePrefixes() {
        return decided.apply("mediaRangePrefixes");
    }

    /** Whether the only method of the operation is its stream method. */
    public boolean callStreamOnly() {
        return flag("streamOnly");
    }

    /** Whether the operation answers with a byte stream. */
    public boolean callStreamsBinary() {
        return flag("streamsBinary");
    }

    /** Whether the streamed items have a declared type. */
    public boolean callStreamTyped() {
        return flag("streamTyped");
    }

    /** Whether the operation streams server-sent events. */
    public boolean callStreamsSse() {
        return flag("streamsSse");
    }

    /** Whether the operation streams JSON lines. */
    public boolean callStreamsJsonLines() {
        return flag("streamsJsonLines");
    }

    /** Whether the operation streams at all. */
    public boolean callStreamsAny() {
        return flag("streamsAny");
    }

    /** Whether streamed records are separated by the record separator. */
    public boolean callStreamRecordSeparated() {
        return flag("streamRecordSeparated");
    }

    /** Whether the operation gets a paged method. */
    public boolean callPaged() {
        return flag("hasPagesMethod");
    }

    /** How the operation is paged, absent when it is not. */
    @Nullable
    public Object callPagination() {
        return decided.apply("pagination");
    }

    /** Whether the operation declares that it is called without credentials. */
    public boolean callAnonymous() {
        return flag("securityNone");
    }

    /** Whether the operation names the security schemes it accepts. */
    public boolean callNamesSchemes() {
        return flag("hasSecuritySchemes");
    }

    /** Whether one of the accepted requirements needs several schemes at once. */
    public boolean callCombinesSchemes() {
        return flag("hasAllOfGroup");
    }

    /** The accepted scheme ids in order. */
    @Nullable
    public Object callSchemeOrder() {
        return decided.apply("securitySchemeOrder");
    }

    /** The accepted requirements, each with the schemes it needs. */
    @Nullable
    public Object callSecurityAlternatives() {
        return decided.apply("securityAlternatives");
    }

    /** The OAuth scopes the operation asks for: no entry, or one with the schemes that name a scope. */
    @Nullable
    public Object opScopedCalls() {
        return decided.apply("scopedCalls");
    }

    /** Whether the operation has a summary of the scopes it needs. */
    @Nullable
    public Object callScopeSummary() {
        return decided.apply("hasScopeSummary");
    }

    /** Whether several 2xx responses declare their own schema. */
    public boolean callMultipleSuccesses() {
        return flag("hasMultiple2xx");
    }

    /** The 2xx responses with their schemas. */
    @Nullable
    public Object callSuccessResponses() {
        return decided.apply("successResponses");
    }

    /** The summaries of the declared responses. */
    @Nullable
    public Object callResponseSummaries() {
        return decided.apply("responseSummaries");
    }

    /** The declared error responses. */
    @Nullable
    public Object callErrorResponses() {
        return decided.apply("errorResponses");
    }

    /** Whether a declared error response has a schema of its own. */
    public boolean callTypedErrors() {
        return flag("hasErrorSchemaResponses");
    }

    /** The declared error responses that have a schema. */
    @Nullable
    public Object callErrorSchemaResponses() {
        return decided.apply("errorSchemaResponses");
    }

    /** Whether a declared error response has a schema or a description to build its error with. */
    public boolean callErrorsBuilt() {
        return flag("hasErrorBuilders");
    }

    /** The declared error responses that have a schema or a description, each with what builds its error. */
    @Nullable
    public Object callErrorBuilders() {
        return decided.apply("errorBuilders");
    }

    /** The examples shown for the operation. */
    @Nullable
    public Object callExamples() {
        return decided.apply("operationExamples");
    }

    /** The vendor extensions the operation exposes in its documentation. */
    @Nullable
    public Object callExposedExtensions() {
        return decided.apply("exposedExtensions");
    }

    /** Whether a comma goes between the last argument and the cancellation argument. */
    public boolean callCommaBeforeCancellation() {
        return flag("cancellationLeadComma");
    }

    /** The request body parameter, absent when the operation takes none. */
    @Nullable
    public Object callBody() {
        return operation.bodyParam;
    }

    private boolean flag(String key) {
        return Boolean.TRUE.equals(decided.apply(key));
    }

    private String returnOr(String none) {
        return callReturns() ? operation.returnType : none;
    }

    private List<Argument> arguments(String key) {
        final Object list = decided.apply(key);
        if (!(list instanceof List)) {
            return new ArrayList<>();
        }
        final List<Argument> out = new ArrayList<>();
        for (final Object entry : (List<?>) list) {
            out.add(new Argument((Map<?, ?>) entry));
        }
        return out;
    }

    /**
      * One argument of a signature or of a call. A template reads the entries of the argument as it
      * always did ({@code paramName}, {@code dataType}, {@code nullable}) and branches only on the
      * {@code arg} members.
      */
    public static final class Argument implements Mustache.CustomContext {

        private final Map<?, ?> values;

        Argument(Map<?, ?> values) {
            this.values = values;
        }

        @Override
        @Nullable
        public Object get(String name) {
            return switch (name) {
                case "argPath" -> argPath();
                case "argBody" -> argBody();
                case "argOptions" -> argOptions();
                case "argServer" -> argServer();
                case "argUntypedMixed" -> argUntypedMixed();
                default -> values.get(name);
            };
        }

        /** Whether the argument is a path parameter. */
        public boolean argPath() {
            return Boolean.TRUE.equals(values.get("isPath"));
        }

        /** Whether the argument is the request body. */
        public boolean argBody() {
            return Boolean.TRUE.equals(values.get("isBody"));
        }

        /** Whether the argument is the options object. */
        public boolean argOptions() {
            return Boolean.TRUE.equals(values.get("isOptions"));
        }

        /** Whether the argument is the server selector. */
        public boolean argServer() {
            return Boolean.TRUE.equals(values.get("isServer"));
        }

        /** Whether the argument is a body whose type already admits null. */
        public boolean argUntypedMixed() {
            return Boolean.TRUE.equals(values.get("untypedMixed"));
        }
    }

    /** The flags of this view by name, each a block printed when the flag is set. */
    public java.util.Map<String, java.util.List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }
}

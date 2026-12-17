package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.DocText;
import javax.annotation.Nullable;
import com.samskivert.mustache.Mustache;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.openapitools.codegen.CodegenOperation;

/**
 * The decided view of how one operation is declared and called, read by templates as {@code
 * vendorExtensions.decidedCall} on the operation. Every member is prefixed with {@code call}, so a name
 * here never makes a section on an upstream field of the same name look decided.
 *
 * <p>The view reads the operation and its decorator map when a template asks, so what a language
 * adds or rewrites after the shared decisions were made is what the template sees.
 */
public final class DecidedCall {

  private final CodegenOperation operation;
  private final Map<String, Object> decorators;

  private DecidedCall(CodegenOperation operation, Map<String, Object> decorators) {
    this.operation = operation;
    this.decorators = decorators;
  }

  /**
   * The view of one operation.
   *
   * @param operation the operation
   * @param decorators the operation's decorator map, the one templates know as {@code
   *     vendorExtensions.op}
   * @return the view
   */
  public static DecidedCall of(CodegenOperation operation, Map<String, Object> decorators) {
    return new DecidedCall(operation, decorators);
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

  private static String starred(@Nullable String text) {
    return text == null ? "" : DocText.Escape.RST_STAR.apply(text);
  }

  /** The summary as text of a docstring, with the stars of reStructuredText escaped. */
  public String callSummaryDocstring() {
    return starred(operation.summary);
  }

  /** The notes as text of a docstring, or null when the operation has none. */
  @Nullable
  public String callNotesDocstring() {
    return operation.notes == null || operation.notes.isEmpty() ? null : starred(operation.notes);
  }

  /** The summaries of the responses as text of a docstring. */
  public List<String> callResponseDocstrings() {
    final List<String> lines = new ArrayList<>();
    final Object summaries = callResponseSummaries();
    for (final Object line : summaries instanceof List ? (List<?>) summaries : List.of()) {
      lines.add(starred(String.valueOf(line)));
    }
    return lines;
  }

  /** Whether the response summary of the operation's scopes is documented. */
  public boolean callSummarisesScopes() {
    return flag("hasScopeSummary");
  }

  /** Whether a field of the operation's options must be given. */
  public boolean callOptionsFieldRequired() {
    return flag("optionsParamRequired");
  }

  /** Whether the language gives every operation an options argument. */
  public boolean callOptionsForEveryOperation() {
    return flag("optionsForEveryOperation");
  }

  /** Whether the operation has no option of its own, only the settings of a call. */
  public boolean callOnlySettings() {
    return flag("optionsCallSettingsOnly");
  }

  /** Whether the operation returns its body as a value and not as a reference. */
  public boolean callReturnsByValue() {
    return Boolean.TRUE.equals(operation.vendorExtensions.get("returnByValue"));
  }

  /** Whether a security requirement applies to the operation. */
  public boolean callAuthenticated() {
    return operation.hasAuthMethods;
  }

  /** Whether the options argument is refused when it is absent, because a field of it is required. */
  public boolean callGuardsOptions() {
    return Boolean.TRUE.equals(operation.vendorExtensions.get("hasRequiredOptionsParam"));
  }

  /** Whether the operation has an overload that leaves out its optional body. */
  public boolean callOmitsOptionalBody() {
    return Boolean.TRUE.equals(operation.vendorExtensions.get("hasOptionalBodyOnly"));
  }

  /** The operation id as the document wrote it, or the generated one when it wrote none. */
  public String callSpecOperationId() {
    final String original = operation.operationIdOriginal;
    return original == null || original.isEmpty() ? operation.operationId : original;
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

  /** Whether an options object is emitted only to carry the per-call settings. */
  public boolean callOptionsMinted() {
    return flag("optionsMinted");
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

  /** Whether a declared request type is a media range. */
  public boolean callMediaRanges() {
    return flag("hasMediaRangeConsumes");
  }

  /** The prefixes of the declared media ranges. */
  @Nullable
  public Object callMediaRangePrefixes() {
    return decorators.get("mediaRangePrefixes");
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
    return decorators.get("pagination");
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
    return decorators.get("securitySchemeOrder");
  }

  /** The accepted requirements, each with the schemes it needs. */
  @Nullable
  public Object callSecurityAlternatives() {
    return decorators.get("securityAlternatives");
  }

  /** Whether the operation has a summary of the scopes it needs. */
  @Nullable
  public Object callScopeSummary() {
    return decorators.get("hasScopeSummary");
  }

  /** Whether several 2xx responses declare their own schema. */
  public boolean callMultipleSuccesses() {
    return flag("hasMultiple2xx");
  }

  /** The 2xx responses with their schemas. */
  @Nullable
  public Object callSuccessResponses() {
    return decorators.get("successResponses");
  }

  /** The summaries of the declared responses. */
  @Nullable
  public Object callResponseSummaries() {
    return decorators.get("responseSummaries");
  }

  /** The declared error responses. */
  @Nullable
  public Object callErrorResponses() {
    return decorators.get("errorResponses");
  }

  /** Whether a declared error response has a schema of its own. */
  public boolean callTypedErrors() {
    return flag("hasErrorSchemaResponses");
  }

  /** The declared error responses that have a schema. */
  @Nullable
  public Object callErrorSchemaResponses() {
    return decorators.get("errorSchemaResponses");
  }

  /** The examples shown for the operation. */
  @Nullable
  public Object callExamples() {
    return decorators.get("operationExamples");
  }

  /** The vendor extensions the operation exposes in its documentation. */
  @Nullable
  public Object callExposedExtensions() {
    return decorators.get("exposedExtensions");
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
    return Boolean.TRUE.equals(decorators.get(key));
  }

  private String returnOr(String none) {
    return callReturns() ? operation.returnType : none;
  }

  private List<Argument> arguments(String key) {
    final Object list = decorators.get(key);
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
      switch (name) {
        case "argPath":
          return argPath();
        case "argBody":
          return argBody();
        case "argOptions":
          return argOptions();
        case "argServer":
          return argServer();
        case "argUntypedMixed":
          return argUntypedMixed();
        default:
          return values.get(name);
      }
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
}

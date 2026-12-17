package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.operation.DecidedOperation;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.OperationsMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates an Elixir API client that uses Req for HTTP transport
 * and Jason for JSON serialization. Module names use PascalCase,
 * function and variable names use snake_case per Elixir convention.
 * Filenames use snake_case. The formatter pass invokes mix format
 * inside Docker to enforce canonical Elixir formatting.
 */
@SuppressWarnings("unused")
public class BetterElixirCodegen extends AbstractBetterCodegen {

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterElixirCodegen.class);

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_error.mustache";
    }

    /**
     * After the shared pass, marks the operations whose success response is binary: the decorator
     * {@code streamsBinary} tells the templates to call the stream invoker, and the return type
     * becomes {@code <module>.ByteStream.t()} (D119).
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> early = (Map<String, Object>) objs.get("operations");
        if (early != null && early.get("operation") != null) {
            for (final CodegenOperation op : (List<CodegenOperation>) early.get("operation")) {
                DecidedBody.retypeStreamedUpload(
                        op, moduleName + ".BodySource.t()", moduleName + ".BodySource.t()");
                MultipartFileParts.retype(op, MultipartFileParts.Rule.FILE, moduleName + ".BodySource.t()", "[" + moduleName + ".BodySource.t()]", null);
            }
        }
        final OperationsMap processed = super.postProcessOperationsWithModels(objs, allModels);
        apiClassName = processed.get("operations") instanceof Map
                ? String.valueOf(((Map<?, ?>) processed.get("operations")).get("classname")) : "";
        final Map<String, Object> operations = (Map<String, Object>) processed.get("operations");
        if (operations != null) {
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    printStreamReturn(op, moduleName, decidedOperation(op).stream());
                    spellParameterValues(op);
                    final Map<String, String> text = new HashMap<>(operationText(op, decidedOperation(op)));
                    text.putAll(functionText(op, moduleName, additionalProperties));
                    text.put("bodyGuard", op.bodyParam == null ? ""
                            : requiredGuard(op.bodyParam, op.operationId, classNameOf(op)));
                    op.vendorExtensions.put("elixirText", text);
                }
            }
        }
        return processed;
    }

    /**
     * The texts of an operation's module functions that depend on its arguments, decided here so
     * that the API template only prints them.
     */
    private Map<String, String> operationText(CodegenOperation op, DecidedOperation decided) {
        final Object ops = op.vendorExtensions.get("op");
        final Map<?, ?> decorators = ops instanceof Map ? (Map<?, ?>) ops : Map.of();
        final Object view = op.vendorExtensions.get("decided");
        final boolean optionsRequired = view instanceof DecidedOperationView
                && Boolean.TRUE.equals(((DecidedOperationView) view).opOptionsParamRequired());
        final boolean hasOptionsParams = view instanceof DecidedOperationView
                && Boolean.TRUE.equals(((DecidedOperationView) view).opHasOptionsParam());
        final Object pagination = decorators.get("pagination");
        final Object cursor = pagination instanceof Map ? ((Map<?, ?>) pagination).get("requestParamName") : null;
        final List<SignatureArgument> arguments = new ArrayList<>();
        for (final DecidedOperation.Argument argument : decided.arguments()) {
            arguments.add(new SignatureArgument(argument.role(), String.valueOf(argument.name()),
                    argument.type() == null ? "" : argument.type().text(), argument.optional()));
        }
        return argumentText(arguments, moduleName, String.valueOf(decorators.get("optionsClassName")),
                optionsRequired, hasOptionsParams, cursor == null ? "" : cursor.toString());
    }

    /**
     * The texts of an operation's functions that depend on what it returns, what it sends and how it
     * pages or streams.
     *
     * @param op the operation, with its decided view and decorators
     * @param moduleName the root module of the SDK
     * @param options the generator's properties, which hold the SSE terminator
     * @return the texts by name
     */
    static Map<String, String> functionText(
            CodegenOperation op, String moduleName, Map<String, Object> options) {
        final Object ops = op.vendorExtensions.get("op");
        final Map<?, ?> decorators = ops instanceof Map ? (Map<?, ?>) ops : Map.of();
        final Object decided = op.vendorExtensions.get("decided");
        if (!(decided instanceof DecidedOperationView)) {
            return Map.of();
        }
        final DecidedOperationView view = (DecidedOperationView) decided;
        final Map<String, String> text = new HashMap<>();

        final boolean deprecated = view.opDeprecated();
        text.put("deprecatedAttr", deprecated ? "  @deprecated \"This operation is deprecated.\"\n" : "");
        text.put("deprecatedDoc", deprecated ? "\n  **Deprecated**: This operation is deprecated.\n" : "");

        final boolean returns = isSet(view.opReturns());
        text.put("returnSpec", orEmpty(view.opReturnSignatureType()) + (returns ? "" : "nil"));
        text.put("returnDoc", orEmpty(op.returnType) + (returns ? "" : "nil"));
        text.put("okClauses", returns ? emptyBodyClauses(moduleName, op.operationId)
                : "      {:ok, result} -> {:ok, result.data}\n");

        final String consumes = String.valueOf(decorators.get("effectiveConsumes"));
        final boolean multipleConsumes = isSet(view.opHasMultipleConsumes());
        final List<String> declared = new ArrayList<>();
        if (op.consumes != null) {
            for (final Map<String, String> media : op.consumes) {
                declared.add("`" + escaped(media.get("mediaType")) + "`");
            }
        }
        text.put("contentTypeDoc", multipleConsumes
                ? " Supports `:content_type` (select the request content-type among the declared types "
                        + String.join(", ", declared) + "; defaults to `" + escaped(consumes) + "`)."
                : "");
        text.put("contentTypeStreamDoc", multipleConsumes ? " Supports `:content_type`." : "");
        text.put("contentTypeKey", multipleConsumes ? ", :content_type" : "");
        text.put("contentTypeArg", multipleConsumes ? "content_type" : "\"" + escaped(consumes) + "\"");
        text.put("callOptions", isSet(view.opOptionsArgOptional()) || isSet(view.opOptionsParamRequired())
                ? "options" : "nil");
        text.put("returnDescriptor", returnDescriptor(op, view, isSet(decorators.get("streamsAny"))));
        final Object asWritten = view.opIdAsWritten();
        text.put("operationLiteral", toStringLiteralBody(asWritten != null && isSet(asWritten) ? asWritten.toString() : op.operationId));
        text.put("errorModules", errorModules(view, moduleName));

        final Object paging = decorators.get("pagination");
        final Map<?, ?> pagination = paging instanceof Map ? (Map<?, ?>) paging : Map.of();
        final Object hasMore = pagination.get("hasMorePropertyName");
        final boolean hasHasMore = isSet(view.pagingHasHasMore());
        text.put("hasMoreDoc", hasHasMore ? "or when its `" + escaped(hasMore) + "` is false" : "");
        text.put("hasMoreFn", hasHasMore ? "fn page -> page." + escaped(hasMore) + " end" : "nil");
        text.put("itemsFn", isSet(view.pagingItemsFromBody()) ? "fn page -> page end"
                : "fn page -> page." + escaped(pagination.get("itemsPropertyName")) + " end");

        final boolean typed = isSet(view.opStreamTyped());
        final String deserialize = moduleName + ".ObjectSerializer.deserialize(";
        final Object item = decorators.get("streamItem");
        text.put("sseDecoder", typed ? "fn data -> " + deserialize + "data, \"" + item + "\") end" : "nil");
        text.put("lineDecoder", typed ? "fn line -> " + deserialize + "line, \"" + item + "\") end" : "nil");
        text.put("recordSeparated", isSet(view.opStreamRecordSeparated()) ? ",\n      record_separated: true" : "");
        text.put("sseTerminator", isSet(options.get("hasSseTerminator"))
                ? "\"" + options.get("sseTerminator") + "\"" : "nil");
        final boolean sse = isSet(view.opStreamsSse());
        text.put("sseSettingsDoc", sse ? ", `:max_reconnects`, `:reconnect_delay`, `:last_event_id`" : "");
        text.put("sseKeys", sse ? ", :max_reconnects, :reconnect_delay, :last_event_id" : "");
        text.put("streamKind", (sse
                ? "a server-sent events feed: the result is an `Enumerable` of `" + moduleName + ".ServerSentEvent` structs"
                : "")
                + (isSet(view.opStreamsJsonLines())
                        ? "JSON Lines: the result is an `Enumerable` of the decoded items, one per line" : ""));

        final Object body = view.opBodyParameter();
        final CodegenParameter bodyParam = body instanceof CodegenParameter ? (CodegenParameter) body : op.bodyParam;
        final boolean hasBodyParam = isSet(body) && bodyParam != null;
        text.put("hasBody", String.valueOf(hasBodyParam || op.getHasFormParams()));
        text.put("singleUseBody", hasBodyParam
                ? moduleName + ".BodySource.single_use?(" + bodyParam.paramName + ")" : "false");
        text.put("bodyStart", view.opFormFields() ? "    request_body = []"
                : bodyAssignment(hasBodyParam ? bodyParam : null, moduleName));
        return text;
    }

    private static boolean isSet(@Nullable Object value) {
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    private static String orEmpty(@Nullable String value) {
        return value == null ? "" : value;
    }

    private static String escaped(@Nullable Object value) {
        return value == null ? "" : com.samskivert.mustache.Escapers.HTML.escape(value.toString());
    }

    private static String emptyBodyClauses(String moduleName, String operationId) {
        return String.join("\n",
                "      # convenience-empty-body-handling: a body-returning operation that",
                "      # comes back with no decodable body surfaces a typed ApiException rather",
                "      # than silently handing back nil, so callers never get a silent",
                "      # null for a declared-non-null return.",
                "      {:ok, %{data: nil} = result} ->",
                "        {:error,",
                "         " + moduleName + ".Errors.ApiException.exception(",
                "           message: \"Expected a response body for " + operationId + " but received none\",",
                "           status_code: result.status_code,",
                "           response_body: result.raw_body,",
                "           response_headers: result.headers",
                "         )}",
                "",
                "      {:ok, result} ->",
                "        {:ok, result.data}",
                "");
    }

    private static String bodyAssignment(@Nullable CodegenParameter body, String moduleName) {
        if (body == null) {
            return "    request_body = nil";
        }
        if (body.isBinary) {
            return "    # A format:binary body is a BodySource, sent as it is read whichever declared\n"
                    + "    # content-type is selected; the tag keeps it out of the serializer.\n"
                    + "    request_body = {:raw_body, " + moduleName + ".BodySource.validate!(" + body.paramName + ")}";
        }
        if (body.isModel) {
            return "    request_body = " + moduleName + ".ObjectSerializer.prepare_body(" + body.paramName + ", "
                    + moduleName + ".Models." + escaped(body.dataType) + ")";
        }
        return "    request_body = " + body.paramName;
    }

    private static String returnDescriptor(CodegenOperation op, DecidedOperationView view, boolean streams) {
        if (streams) {
            return "nil";
        }
        if (isSet(view.opHasMultiple2xx())) {
            final StringBuilder statuses = new StringBuilder();
            final Object responses = view.opSuccessResponses();
            if (responses instanceof Collection) {
                for (final Object entry : (Collection<?>) responses) {
                    final Map<?, ?> response = (Map<?, ?>) entry;
                    statuses.append("{\"").append(escaped(response.get("statusCode"))).append("\", \"")
                            .append(orEmpty((String) response.get("returnType"))).append("\"}")
                            .append(isSet(response.get("isLast")) ? "" : ", ");
                }
            }
            return "{\"" + orEmpty(op.returnType) + "\", [" + statuses + "]}";
        }
        return isSet(op.returnType) ? "\"" + op.returnType + "\"" : "nil";
    }

    private static String errorModules(DecidedOperationView view, String moduleName) {
        if (!isSet(view.opHasErrorSchemaResponses())) {
            return "%{}";
        }
        final StringBuilder text = new StringBuilder("%{\n");
        final Object responses = view.opErrorSchemaResponses();
        if (responses instanceof Collection) {
            for (final Object entry : (Collection<?>) responses) {
                final Map<?, ?> response = (Map<?, ?>) entry;
                text.append("        \"").append(response.get("status")).append("\" => ").append(moduleName)
                        .append(".Errors.").append(response.get("schemaClassName"))
                        .append(isSet(response.get("isLast")) ? "" : ",").append('\n');
            }
        }
        return text.append("      }").toString();
    }

    /** One argument of an operation's functions: its role, name, printed type and optionality. */
    static final class SignatureArgument {
        private final DecidedOperation.Argument.Role role;
        private final String name;
        private final String type;
        private final boolean optional;

        SignatureArgument(DecidedOperation.Argument.Role role, String name, String type, boolean optional) {
            this.role = role;
            this.name = name;
            this.type = type;
            this.optional = optional;
        }
    }

    /**
     * The argument lists of an operation's functions, without the server argument, each entry led by
     * a comma, and the lines that exist only when the operation takes an Options struct.
     *
     * @param arguments the decided signature arguments
     * @param moduleName the root module of the SDK
     * @param optionsClass the name of the operation's Options module
     * @param optionsRequired whether the Options struct must be passed
     * @param hasOptionsParams whether the Options struct carries operation parameters
     * @param cursorParam the Options field a paginator sets for each page
     * @return the texts by name
     */
    static Map<String, String> argumentText(List<SignatureArgument> arguments, String moduleName,
            String optionsClass, boolean optionsRequired, boolean hasOptionsParams, String cursorParam) {
        final StringBuilder types = new StringBuilder();
        final StringBuilder params = new StringBuilder();
        final StringBuilder names = new StringBuilder();
        final StringBuilder cursor = new StringBuilder();
        final StringBuilder page = new StringBuilder();
        final StringBuilder fakeParams = new StringBuilder();
        final StringBuilder fakePathArgs = new StringBuilder();
        String optionsDoc = "";
        String pageOptions = "";
        final String options = moduleName + ".Api.Options." + optionsClass;
        for (final SignatureArgument argument : arguments) {
            if (argument.role == DecidedOperation.Argument.Role.SERVER) {
                continue;
            }
            final String name = argument.name;
            final String type = toModuleTypespec(argument.type, moduleName);
            names.append(", ").append(name);
            switch (argument.role) {
                case OPTIONS:
                    types.append(", ").append(options).append(optionsRequired ? ".t()" : ".t() | nil");
                    params.append(", ").append(name).append(optionsRequired ? "" : " \\\\ nil");
                    fakeParams.append(", _").append(name).append(optionsRequired ? "" : " \\\\ nil");
                    cursor.append(", %{page_options | ").append(cursorParam).append(": cursor}");
                    page.append(", page_options");
                    optionsDoc = "\n    * `options` - Optional per-call settings (`timeout`, `headers`, `max_retries`, `raw_query`)"
                            + (hasOptionsParams ? ", the optional parameters (query, header, form, cookie)" : "")
                            + ".\n  ";
                    pageOptions = "\n    page_options = " + name
                            + (optionsRequired ? "" : " || %" + options + "{}") + "\n";
                    continue;
                case BODY:
                    fakeParams.append(", _").append(name).append(argument.optional ? " \\\\ nil" : "");
                    types.append(", ").append(type).append(argument.optional ? " | nil" : "");
                    params.append(", ").append(name).append(argument.optional ? " \\\\ nil" : "");
                    break;
                default:
                    types.append(", ").append(type);
                    params.append(", ").append(name);
                    fakeParams.append(", ").append(name);
                    fakePathArgs.append(name).append(", ");
                    break;
            }
            cursor.append(", ").append(name);
            page.append(", ").append(name);
        }
        return Map.of("argTypes", types.toString(), "argParams", params.toString(), "argNames", names.toString(),
                "argCursor", cursor.toString(), "argPage", page.toString(), "optionsDoc", optionsDoc,
                "pageOptions", pageOptions, "fakeParams", fakeParams.toString(),
                "fakePathArgs", fakePathArgs.toString());
    }

    private String classNameOf(CodegenOperation op) {
        return String.valueOf(apiClassName);
    }

    private String apiClassName = "";

    private void spellParameterValues(CodegenOperation op) {
        for (final List<CodegenParameter> params : List.of(
                op.allParams, op.pathParams, op.queryParams, op.headerParams, op.cookieParams, op.formParams)) {
            for (final CodegenParameter param : params) {
                param.vendorExtensions.put("argumentValue", encodedValue(param, moduleName, param.paramName));
                param.vendorExtensions.put(
                        "optionValue", encodedValue(param, moduleName, "options." + param.paramName));
                final Map<String, String> text = new HashMap<>(parameterText(param, moduleName));
                text.put("guard", requiredGuard(param, op.operationId, classNameOf(op)));
                param.vendorExtensions.put("elixirText", text);
            }
        }
    }

    /**
     * The check that refuses a call without a required parameter, empty for an optional one. A path
     * or body argument is checked itself and every other parameter through the Options struct; a
     * required nullable query parameter may hold nil.
     */
    static String requiredGuard(CodegenParameter param, String operationId, String classname) {
        if (!param.required) {
            return "";
        }
        final String name = param.paramName;
        final String condition;
        if (param.isBodyParam) {
            condition = "is_nil(" + name + ")";
        } else if (param.isPathParam) {
            condition = "is_nil(" + name + ")" + (param.isString ? " or " + name + " == \"\"" : "");
        } else {
            final Object view = param.vendorExtensions.get("decided");
            final boolean nullable = param.isQueryParam && view instanceof DecidedParameter
                    && ((DecidedParameter) view).queryRequiredNullable();
            condition = "is_nil(options)" + (nullable ? "" : " or is_nil(options." + name + ")")
                    + " or options." + name + " == \"\"";
        }
        final String comment = param.isQueryParam
                ? "    # required-nested-param-validation: this query param is REQUIRED. A nil\n"
                        + "    # Options struct, a nil value, or an empty string is treated as missing and\n"
                        + "    # raises before any HTTP call rather than silently omitting the parameter.\n"
                        + "    # A required nullable param is the exception: a nil value is sent as an\n"
                        + "    # empty value, so only a nil Options struct or an empty string is refused.\n"
                : "";
        return comment + "    if " + condition + " do\n"
                + "      raise ArgumentError,\n"
                + "            \"Missing the required parameter '" + name + "' when calling " + classname + "."
                + operationId + "\"\n"
                + "    end\n\n";
    }

    /**
     * The texts an API function writes for one parameter, decided by where the parameter is sent and
     * how it is serialized.
     *
     * @param param the parameter, with its decided view and wire spelling
     * @param moduleName the root module of the SDK
     * @return the texts by name
     */
    static Map<String, String> parameterText(CodegenParameter param, String moduleName) {
        final Object view = param.vendorExtensions.get("decided");
        if (!(view instanceof DecidedParameter)) {
            return Map.of();
        }
        final DecidedParameter decided = (DecidedParameter) view;
        final Object wire = param.vendorExtensions.get("wireLiteral");
        final String values = moduleName + ".ValueSerializer";
        final String option = "options." + param.paramName;
        final String styled = values + ".serialize_styled(\"" + wire + "\", ";
        final String tail = ", \"" + param.style + "\", " + param.isExplode + ")";
        final Map<String, String> text = new HashMap<>();
        if (param.isPathParam) {
            text.put("value", decided.queryContent()
                    ? "URI.encode(" + moduleName + ".ObjectSerializer.serialize(" + param.paramName
                            + "), &URI.char_unreserved?/1)"
                    : styled + encodedValue(param, moduleName, param.paramName) + ", :path, \"" + param.dataType
                            + "\", nil" + tail + " |> to_string()"
                            + (decided.pathAllowReserved() ? " |> " + values + ".allow_reserved_in_path()" : ""));
        } else if (param.isHeaderParam) {
            text.put("value", decided.queryContent()
                    ? moduleName + ".ObjectSerializer.serialize(" + option + ")"
                    : styled + encodedValue(param, moduleName, option) + ", :header, \"" + param.dataType
                            + "\", nil" + tail + " |> to_string()");
        } else if (param.isCookieParam) {
            text.put("value", decided.queryContent()
                    ? values + ".encode_content_cookie(" + moduleName + ".ObjectSerializer.serialize(" + option + "))"
                    : styled + encodedValue(param, moduleName, option) + ", :cookie, \"" + param.dataType
                            + "\", nil" + tail);
        } else if (param.isQueryParam) {
            final String format = param.collectionFormat == null || param.collectionFormat.isEmpty()
                    ? "nil" : ":" + param.collectionFormat;
            text.put("value", values + ".maybe_allow_reserved(\n            " + styled
                    + encodedValue(param, moduleName, option) + ", :query, \"" + param.dataType + "\", " + format
                    + tail + ",\n            " + decided.allowReserved() + ")");
            text.put("emptyListGuard", param.isExplode ? " and " + option + " != []" : "");
            text.put("nilGuard", decided.queryRequiredNullable() ? "" : " or is_nil(" + option + ")");
        } else if (param.isFormParam) {
            text.put("line", formLine(param, decided, moduleName, String.valueOf(wire)));
        }
        return text;
    }

    /** The statement that adds one form field or multipart part to the request body. */
    private static String formLine(CodegenParameter param, DecidedParameter decided, String moduleName, String wire) {
        final String values = moduleName + ".ValueSerializer";
        final String option = "options." + param.paramName;
        final String raw;
        if (param.isArray) {
            raw = param.items != null && param.items.isFile ? "Enum.map(" + option + ", &{:raw, &1})" : option;
        } else {
            raw = decided.paramFile() ? "{:raw, " + option + "}" : option;
        }
        String value = raw;
        if (decided.formStyled()) {
            value = values + ".serialize_styled(\"" + wire + "\", " + value + ", :query, \"" + param.dataType
                    + "\", nil, \"" + param.style + "\", " + param.isExplode + ")";
        }
        if (decided.formAllowReserved()) {
            value = values + ".maybe_allow_reserved(" + value + ", true)";
        }
        if (decided.partEncoded()) {
            final Object contentType = decided.partContentType();
            final List<String> headers = new ArrayList<>();
            final Object declared = decided.partHeaders();
            if (declared instanceof List) {
                for (final Object header : (List<?>) declared) {
                    final Map<?, ?> entry = (Map<?, ?>) header;
                    headers.add("{\"" + toStringLiteralBody(String.valueOf(entry.get("name"))) + "\", \""
                            + toStringLiteralBody(String.valueOf(entry.get("value"))) + "\"}");
                }
            }
            value = values + ".encoded_part(" + value + ", "
                    + (contentType == null || contentType.toString().isEmpty()
                            ? "nil" : "\"" + toStringLiteralBody(contentType.toString()) + "\"")
                    + ", [" + String.join(", ", headers) + "])";
        }
        final String entry = "[{\"" + wire + "\", " + value + "}]";
        return param.required
                ? "    request_body = request_body ++ " + entry
                : "    request_body = if not is_nil(options) and not is_nil(" + option + "), do: request_body ++ "
                        + entry + ", else: request_body";
    }

    /**
     * The expression that hands a parameter's value to the value serializer: binary data and UUIDs
     * pass through their encoder first, whether the parameter is one or a list of them.
     *
     * @param param the parameter
     * @param moduleName the root module of the SDK
     * @param value the expression that reads the value
     * @return the value, encoded where its type needs it
     */
    static String encodedValue(CodegenParameter param, String moduleName, String value) {
        final boolean itemsBinary = param.items != null && param.items.isByteArray;
        if (param.isByteArray || itemsBinary) {
            return moduleName + ".ObjectSerializer.encode_base64_param(" + value + ")";
        }
        if (param.isUuid || (param.items != null && param.items.isUuid)) {
            return moduleName + ".ObjectSerializer.encode_uuid_param(" + value + ")";
        }
        return value;
    }

    @Override
    protected boolean isStreamTyped(DecidedStream stream) {
        return stream.decodedItemType() != null;
    }

    /** A streamed success response is returned as the stream type that carries it (D119). */
    @SuppressWarnings("unchecked")
    static void printStreamReturn(final CodegenOperation op, final String moduleName, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        if (!stream.binary() && !stream.events()) {
            return;
        }
        final String carrier = stream.binary() ? ".ByteStream.t()"
                : stream.sse() ? ".SseStream.t()" : ".JsonLinesStream.t()";
        op.returnType = moduleName + carrier;
        op.returnBaseType = op.returnType;
    }

    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        putGroupOperations(objs, "PetApi", "petGroup");
        objs.putAll(constraintHelperUse(objs.get("constraintModels")));
        objs.putAll(firstSchemeText(additionalProperties.get("clientSchemes")));
        return super.postProcessSupportingFileData(objs);
    }

    /**
     * The keyword and the spec name of the client's first scheme credential, which the examples and
     * tests of a client with scheme credentials are written with.
     */
    static Map<String, String> firstSchemeText(@Nullable Object clientSchemes) {
        if (!(clientSchemes instanceof List) || ((List<?>) clientSchemes).isEmpty()) {
            return Map.of();
        }
        final Map<?, ?> first = (Map<?, ?>) ((List<?>) clientSchemes).get(0);
        return Map.of("elixirFirstSchemeName", String.valueOf(first.get("snakeName")),
                "elixirFirstSchemeId", String.valueOf(first.get("schemeId")));
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        return Path.of(
                        outputFolder,
                        "lib",
                        pkg,
                        "errors",
                        org.openapitools.codegen.utils.StringUtils.underscore(className) + ".ex")
                .toString();
    }

    /**
     * The generated per-scheme authenticators that read an environment variable, with the
     * variable of each credential, for the generated unit test (F862).
     */
    private final List<Map<String, Object>> perSchemeAuthEntries = new ArrayList<>();

    protected String packageName = "openapi_client";
    protected String packageVersion = "1.0.0";
    protected String moduleName = "OpenApiClient";

    /**
     * Initializes type mappings, template paths, and reserved
     * words for the Elixir language. Type mappings convert OpenAPI
     * types to their Elixir equivalents (e.g. integer to integer,
     * string to String.t()). Reserved words are loaded from a
     * bundled word-list.
     */
    public BetterElixirCodegen() {
        outputFolder = Path.of("generated-code", "elixir").toString();
        embeddedTemplateDir = templateDir = "templates/elixir";

        modelTemplateFiles.put("models/model.mustache", ".ex");
        apiTemplateFiles.put("api/api.mustache", ".ex");

        modelPackage = "models";
        apiPackage = "api";

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.MODULE_NAME,
                CodegenConstants.MODULE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated Elixir package (default: 1.0.0).").defaultValue("1.0.0"));
        cliOptions.add(CliOption.newString("repositoryUrl",
                "Source repository of the package, written to the Hex links and the docs source URL."));
        cliOptions.add(CliOption.newString("homepageUrl",
                "Home page of the package, written to the Hex links and the docs home page."));
        cliOptions.add(CliOption.newString("authors",
                "Comma-separated names of the package authors, written to the Hex maintainers."));
        cliOptions.add(CliOption.newString("documentationUrl",
                "Where the package is documented, written to the Hex links."));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "Where issues are reported, written to the Hex links."));
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "elixir-plus";
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Elixir client with Req and Jason.";
    }

    /**
     * Declares Elixir as the target language so that the framework
     * can apply language-specific post-processing steps.
     */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.ELIXIR;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "test/spec";
    }

    /** {@inheritDoc} */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return ElixirModelDescriptor.DESCRIPTOR;
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "elixir:1.19@sha256:4c0f76111c8224e6cd2e3f2733a38dbac31c1609a79bce1d1242a1c4acffd4d9";
    }

    /** {@inheritDoc} */
    @Override
    protected String[] getFormatterCommands() {
        /* Twice, and with the inputs named rather than left to
         * `.formatter.exs`: a super call that ends in a keyword option is not
         * a fixed point of one pass — `mix format` emits `[], refresh_url:
         * "..."` on one line and `--check-formatted` then rejects it — and a
         * bare `mix format` consults its own manifest and skips the file it
         * just wrote. The spec runs `--check-formatted` over the committed
         * output, so it has to be settled here. */
        final String inputs = generateExamples
                ? "'{mix,.formatter}.exs' '{config,lib,test,examples}/**/*.{ex,exs}'"
                : "'{mix,.formatter}.exs' '{config,lib,test}/**/*.{ex,exs}'";
        return new String[] {"mix format " + inputs, "mix format " + inputs};
    }

    /** The line limit Credo's MaxLineLength check enforces in .credo.exs. */
    @Override
    protected int maxLineLength() {
        return 120;
    }

    /**
     * Marks a line that Credo would flag with a {@code credo:disable-for-next-line} comment above it.
     * Credo checks {@code lib/} and {@code test/} only, so those are the files claimed; mix.exs and the rest
     * are left as they are.
     */
    @Override
    @Nullable
    protected List<String> markLongLine(String relativePath, List<String> lines, int index) {
        if (!(relativePath.startsWith("lib/") || relativePath.startsWith("test/"))
                || !(relativePath.endsWith(".ex") || relativePath.endsWith(".exs"))) {
            return null;
        }
        final List<String> marked = new ArrayList<>(lines);
        if (insideHeredoc(lines, index)
                || withoutStringsOrSigils(lines.get(index)).length() <= maxLineLength()
                || (index > 0 && lines.get(index - 1).trim().equals(CREDO_MAX_LINE_LENGTH_DISABLE))) {
            return marked;
        }
        if (index > 0 && KEYWORD_ONLY.matcher(lines.get(index - 1)).matches()) {
            /* mix format moves a comment out from between a keyword (do:, else:) and its value, so the
             * mark goes above the keyword and covers both lines. */
            final String keyword = lines.get(index - 1);
            final String indent = keyword.substring(0, keyword.length() - keyword.stripLeading().length());
            if (index > 1 && lines.get(index - 2).trim().equals(CREDO_MAX_LINE_LENGTH_DISABLE_TWO)) {
                return marked;
            }
            marked.add(index - 1, indent + CREDO_MAX_LINE_LENGTH_DISABLE_TWO);
            return marked;
        }
        final String line = lines.get(index);
        final String indent = line.substring(0, line.length() - line.stripLeading().length());
        marked.add(index, indent + CREDO_MAX_LINE_LENGTH_DISABLE);
        return marked;
    }

    /**
     * The line without its string and sigil literals. Credo's MaxLineLength leaves strings, sigils and
     * heredocs out of the length it measures (its ignore_strings, ignore_sigils and ignore_heredocs
     * defaults), so a line is only marked when it is still too long without them. This is a single
     * scan, not a regular expression: Java's regex recurses once per character of a literal, so a long
     * description or example overflows the stack. A quote or sigil with no closing mark is plain text,
     * as it was to the regular expression.
     */
    static String withoutStringsOrSigils(String line) {
        final StringBuilder kept = new StringBuilder(line.length());
        int i = 0;
        while (i < line.length()) {
            final char c = line.charAt(i);
            int end = -1;
            if (c == '"') {
                end = closingIndex(line, i + 1, '"');
            } else if (c == '~' && i + 2 < line.length() && isAsciiLetter(line.charAt(i + 1))
                    && line.charAt(i + 2) == '(') {
                end = closingIndex(line, i + 3, ')');
            }
            if (end < 0) {
                kept.append(c);
                i++;
            } else {
                i = end;
            }
        }
        return kept.toString();
    }

    /** The index just past the first unescaped {@code close} at or after {@code from}, or -1 if there is none. */
    private static int closingIndex(String line, int from, char close) {
        for (int j = from; j < line.length(); j++) {
            final char c = line.charAt(j);
            if (c == '\\') {
                if (j + 1 >= line.length()) {
                    return -1;
                }
                j++;
            } else if (c == close) {
                return j + 1;
            }
        }
        return -1;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** Whether line {@code index} sits between the opening and the closing {@code """} of a heredoc. */
    private static boolean insideHeredoc(List<String> lines, int index) {
        boolean inside = false;
        for (int line = 0; line < index; line++) {
            final String text = lines.get(line).trim();
            if (inside) {
                inside = !text.startsWith("\"\"\"");
            } else if (text.endsWith("\"\"\"") && !text.equals("\"\"\"")) {
                inside = true;
            }
        }
        return inside;
    }

    private static final String CREDO_MAX_LINE_LENGTH_DISABLE_TWO =
            "# credo:disable-for-lines:2 Credo.Check.Readability.MaxLineLength";

    /** A line that holds only a keyword whose value starts on the next line, such as {@code do:}. */
    private static final Pattern KEYWORD_ONLY = Pattern.compile("^\\s*[a-z_]+:$");

    private static final String CREDO_MAX_LINE_LENGTH_DISABLE =
            "# credo:disable-for-next-line Credo.Check.Readability.MaxLineLength";

    /**
     * Resolves user-supplied options and registers all supporting
     * files for the Elixir mix project structure. Sets up the
     * source layout with models, api, errors, auth, and supporting
     * infrastructure in the lib/ directory.
     */
    @Override
    protected void planFiles() {
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        final String libDir = Path.of("lib", pkg).toString();
        final String apiDir = Path.of(libDir, "api").toString();
        final String modelsDir = Path.of(libDir, "models").toString();
        final String errorsDir = Path.of(libDir, "errors").toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("api_module.mustache", apiDir, "api_module.ex");
            filePlan.add("models_module.mustache", modelsDir, "models_module.ex");
            filePlan.add("configuration.mustache", libDir, "configuration.ex");
            filePlan.add("transport_options.mustache", libDir, "transport_options.ex");
            filePlan.add("server_configuration.mustache", libDir, "server_configuration.ex");
            filePlan.add("servers.mustache", libDir, "servers.ex");
            filePlan.add("errors/api_error.mustache", errorsDir, "api_exception.ex");
            filePlan.add("errors/serialization_error.mustache", errorsDir, "serialization_exception.ex");
            filePlan.add("errors/oauth2_server_error.mustache", errorsDir, "oauth2_server_exception.ex");
            filePlan.add("errors/oauth2_token_error.mustache", errorsDir, "oauth2_token_exception.ex");
            filePlan.add("errors/client_error.mustache", errorsDir, "client_exception.ex");
            filePlan.add("errors/server_error.mustache", errorsDir, "server_exception.ex");
            filePlan.add("errors/bad_request_error.mustache", errorsDir, "bad_request_exception.ex");
            filePlan.add("errors/unauthorized_error.mustache", errorsDir, "unauthorized_exception.ex");
            filePlan.add("errors/forbidden_error.mustache", errorsDir, "forbidden_exception.ex");
            filePlan.add("errors/not_found_error.mustache", errorsDir, "not_found_exception.ex");
            filePlan.add("errors/conflict_error.mustache", errorsDir, "conflict_exception.ex");
            filePlan.add("errors/payment_required_error.mustache", errorsDir, "payment_required_exception.ex");
            filePlan.add("errors/method_not_allowed_error.mustache", errorsDir, "method_not_allowed_exception.ex");
            filePlan.add("errors/request_timeout_error.mustache", errorsDir, "request_timeout_exception.ex");
            filePlan.add("errors/gone_error.mustache", errorsDir, "gone_exception.ex");
            filePlan.add("errors/payload_too_large_error.mustache", errorsDir, "payload_too_large_exception.ex");
            filePlan.add("errors/unsupported_media_type_error.mustache", errorsDir, "unsupported_media_type_exception.ex");
            filePlan.add("errors/locked_error.mustache", errorsDir, "locked_exception.ex");
            filePlan.add("errors/not_implemented_error.mustache", errorsDir, "not_implemented_exception.ex");
            filePlan.add("errors/bad_gateway_error.mustache", errorsDir, "bad_gateway_exception.ex");
            filePlan.add("errors/service_unavailable_error.mustache", errorsDir, "service_unavailable_exception.ex");
            filePlan.add("errors/gateway_timeout_error.mustache", errorsDir, "gateway_timeout_exception.ex");
            filePlan.add("errors/unprocessable_entity_error.mustache", errorsDir, "unprocessable_entity_exception.ex");
            filePlan.add("errors/too_many_requests_error.mustache", errorsDir, "too_many_requests_exception.ex");
            filePlan.add("errors/internal_server_error.mustache", errorsDir, "internal_server_error_exception.ex");
            filePlan.add("errors/network_error.mustache", errorsDir, "network_exception.ex");
            filePlan.add("errors/network_timeout_error.mustache", errorsDir, "network_timeout_exception.ex");
            filePlan.add("errors/stream_error.mustache", errorsDir, "stream_exception.ex");
            filePlan.add("errors/cancelled_error.mustache", errorsDir, "cancelled_exception.ex");
            filePlan.add("errors/response_too_large_error.mustache", errorsDir, "response_too_large_exception.ex");
            filePlan.add("errors/pagination_error.mustache", errorsDir, "pagination_exception.ex");
            filePlan.add("errors/root_error.mustache", errorsDir, errorPrefixSnake() + "_exception.ex");
            filePlan.add("header_selector.mustache", libDir, "header_selector.ex");
            filePlan.add("object_serializer.mustache", libDir, "object_serializer.ex");
            filePlan.add("value_serializer.mustache", libDir, "value_serializer.ex");
            filePlan.add("constraint_validator.mustache", libDir, "constraint_validator.ex");
            filePlan.add("trace_context_util.mustache", libDir, "trace_context_util.ex");
            filePlan.add("cancellation_token.mustache", libDir, "cancellation_token.ex");
            filePlan.add("clock.mustache", libDir, "clock.ex");
            filePlan.add("call_info.mustache", libDir, "call_info.ex");
            filePlan.add("call_outcome.mustache", libDir, "call_outcome.ex");
            filePlan.add("call_hook.mustache", libDir, "call_hook.ex");
            filePlan.add("api_response.mustache", libDir, "api_http_response.ex");
            filePlan.add("api_result.mustache", libDir, "api_result.ex");
            filePlan.add("api_stream_response.mustache", libDir, "api_stream_response.ex");
            filePlan.add("body_source.mustache", libDir, "body_source.ex");
            filePlan.add("byte_stream.mustache", libDir, "byte_stream.ex");
            filePlan.add("stream_body.mustache", libDir, "stream_body.ex");
            filePlan.add("event_stream.mustache", libDir, "event_stream.ex");
            filePlan.add("server_sent_event.mustache", libDir, "server_sent_event.ex");
            filePlan.add("sse_stream.mustache", libDir, "sse_stream.ex");
            filePlan.add("json_lines_stream.mustache", libDir, "json_lines_stream.ex");
            filePlan.add("paginator.mustache", libDir, "paginator.ex");
            filePlan.add("page.mustache", libDir, "page.ex");
            filePlan.add("api_client.mustache", libDir, "api_client.ex");
            filePlan.add("default_api_client.mustache", libDir, "default_api_client.ex");
            filePlan.add("response_headers.mustache", libDir, "response_headers.ex");
            filePlan.add("base_api.mustache", Path.of(libDir, "api").toString(), "base_api.ex");
            filePlan.add("authenticator.mustache", Path.of(libDir, "auth").toString(), "authenticator.ex");
            filePlan.add("main_module.mustache", "lib", pkg + ".ex");
            filePlan.add("mix_exs.mustache", "", "mix.exs");
            filePlan.add("coveralls_json.mustache", "", "coveralls.json");
            filePlan.add("formatter_exs.mustache", "", ".formatter.exs");
            filePlan.add("credo_exs.mustache", "", ".credo.exs");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* examples/ sits outside elixirc_paths, so the package never compiles or ships it;
             * `make examples` compiles it with elixirc against the built package. */
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.ex");
        });
    }

    @Override
    public void processOpts() {
        super.processOpts();

        packageName = getPropertyOrDefault("packageName", packageName);
        moduleName = getPropertyOrDefault("moduleName", moduleName);
        packageVersion = versionFromOptionOrSpec("packageVersion", packageVersion, io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageName", packageName);
        additionalProperties.put("moduleName", moduleName);
        additionalProperties.put(
                "userAgentDefault", packageName + "/" + packageVersion + " (elixir)");
        additionalProperties.put("perSchemeAuthEntries", perSchemeAuthEntries);
        additionalProperties.put(
                "elixirView", new ElixirTemplateView(additionalProperties, text -> docText().comment(text)));
        putManifestProperties();

        final String libDir = Path.of("lib", packageName).toString();

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        filePlan.add("client.mustache", libDir, clientClassFile + ".ex");

        // Spec-independent unit tests exercise infrastructure modules
        // (value serializer, header selector, configuration, transport
        // options, trace-context util, and the pure-unit default API
        // client) that exist in every generated client regardless of the
        // OpenAPI spec. These ship to real clients when unit tests are
        // requested. Everything else below stays golden-only because it
        // is petstore-coupled or depends on the container test harness.
        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            filePlan.add(
                            "test/value_serializer_test.mustache",
                            "test",
                            "value_serializer_test.exs");
            filePlan.add(
                            "test/event_stream_test.mustache", "test", "event_stream_test.exs");
            filePlan.add(
                            "test/header_selector_test.mustache",
                            "test",
                            "header_selector_test.exs");
            filePlan.add(
                            "test/configuration_test.mustache",
                            "test",
                            "configuration_test.exs");
            filePlan.add(
                            "test/transport_options_test.mustache",
                            "test",
                            "transport_options_test.exs");
            filePlan.add(
                            "test/trace_context_util_test.mustache",
                            "test",
                            "trace_context_util_test.exs");
            filePlan.add(
                            "test/call_hook_test.mustache",
                            "test",
                            "call_hook_test.exs");
            filePlan.add(
                            "test/call_hook_recipe_test.mustache",
                            "test",
                            "call_hook_recipe_test.exs");
            filePlan.add(
                            "test/default_api_client_unit_test.mustache",
                            "test",
                            "default_api_client_unit_test.exs");
            filePlan.add(
                            "test/server_configuration_test.mustache",
                            "test",
                            "server_configuration_test.exs");
            filePlan.add(
                            "test/server_variable_test.mustache",
                            "test",
                            "server_variable_test.exs");
            filePlan.add(
                            "test/api_result_test.mustache", "test", "api_result_test.exs");
        });

        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(
                            "test/test_helper.mustache", "test", "test_helper.exs");
            filePlan.add(
                            "test/api/pet_api_test.mustache", "test", "pet_api_test.exs");
            filePlan.add(
                            "test/api/store_api_test.mustache",
                            "test",
                            "store_api_test.exs");
            filePlan.add(
                            "test/default_api_client_test.mustache",
                            "test",
                            "default_api_client_test.exs");
            filePlan.add(
                            "test/object_serializer_test.mustache",
                            "test",
                            "object_serializer_test.exs");
            filePlan.add(
                            "test/base_api_test.mustache", "test", "base_api_test.exs");
            filePlan.add(
                            "test/client_test.mustache",
                            "test",
                            "client_test.exs");
            filePlan.add(
                            "test/api_error_test.mustache", "test", "api_error_test.exs");
            filePlan.add(
                            "test/metadata_test.mustache", "test", "metadata_test.exs");
            filePlan.add("test/readme_test.mustache", "test", "readme_test.exs");
            filePlan.add(
                            "test/composed_schema_test.mustache",
                            "test",
                            "composed_schema_test.exs");
        });
    }

    /**
     * Derives the manifest values the templates read from the {@code authors},
     * {@code repositoryUrl}, {@code homepageUrl}, {@code documentationUrl} and
     * {@code issueTrackerUrl} options: the author list (each name as text and as
     * an Elixir literal), the Hex {@code links} map literal and the two docs
     * URLs. Every spec value is written through {@link #toElixirStringLiteral}.
     */
    private void putManifestProperties() {
        final List<String> names = new ArrayList<>();
        final Object authors = additionalProperties.get("authors");
        if (authors instanceof Collection) {
            for (final Object author : (Collection<?>) authors) {
                names.add(String.valueOf(author));
            }
        } else if (authors != null) {
            names.addAll(Arrays.asList(String.valueOf(authors).split(",")));
        }
        final List<Map<String, String>> authorList = new ArrayList<>();
        for (final String name : names) {
            final String trimmed = name.trim();
            if (!trimmed.isEmpty()) {
                final Map<String, String> author = new HashMap<>();
                author.put("text", trimmed);
                author.put("literal", toElixirStringLiteral(trimmed));
                authorList.add(author);
            }
        }
        additionalProperties.put("authorList", authorList);
        additionalProperties.put("hasAuthors", !authorList.isEmpty());

        final List<String> links = new ArrayList<>();
        addManifestLink(links, "Repository", "repositoryUrl");
        addManifestLink(links, "Homepage", "homepageUrl");
        addManifestLink(links, "Documentation", "documentationUrl");
        addManifestLink(links, "Issues", "issueTrackerUrl");
        additionalProperties.put("hasPackageLinks", !links.isEmpty());
        additionalProperties.put("packageLinksLiteral", "%{" + String.join(", ", links) + "}");
        for (final String option : new String[] {"repositoryUrl", "homepageUrl"}) {
            final String literal = manifestUrlLiteral(option);
            if (literal != null) {
                additionalProperties.put(option + "Literal", literal);
            }
        }
    }

    private void addManifestLink(final List<String> links, final String label, final String option) {
        final String url = manifestUrlLiteral(option);
        if (url != null) {
            links.add(toElixirStringLiteral(label) + " => " + url);
        }
    }

    @Nullable
    private String manifestUrlLiteral(final String option) {
        final Object value = additionalProperties.get(option);
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        return toElixirStringLiteral(String.valueOf(value).trim());
    }

    /**
     * Says which private helpers of the constraint validator (D189) the checks call: the pattern
     * matcher, the multipleOf test and the minimum and maximum length or size tests. The validator
     * defines each only when it is called, since {@code mix compile --warnings-as-errors} fails on
     * an unused private function.
     *
     * @param constraintModels the {@code constraintModels} additional property, a list of models
     * @return the flags {@code elixirConstraintHasPattern}, {@code elixirConstraintHasMultipleOf},
     *     {@code elixirConstraintHasMinSize} and {@code elixirConstraintHasMaxSize}
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> constraintHelperUse(@Nullable Object constraintModels) {
        boolean pattern = false;
        boolean multipleOf = false;
        boolean minSize = false;
        boolean maxSize = false;
        if (constraintModels instanceof List) {
            for (final Object model : (List<Object>) constraintModels) {
                final Object props = ((CodegenModel) model).vendorExtensions.get("constraintProps");
                if (!(props instanceof List)) {
                    continue;
                }
                for (final Object entry : (List<Object>) props) {
                    final Object checks = ((Map<String, Object>) entry).get("checks");
                    if (!(checks instanceof List)) {
                        continue;
                    }
                    for (final Object check : (List<Object>) checks) {
                        final Map<String, Object> c = (Map<String, Object>) check;
                        pattern |= Boolean.TRUE.equals(c.get("isPattern"));
                        multipleOf |= Boolean.TRUE.equals(c.get("isMultipleOf"));
                        minSize |= Boolean.TRUE.equals(c.get("isMinLength"))
                                || Boolean.TRUE.equals(c.get("isMinItems"))
                                || Boolean.TRUE.equals(c.get("isMinProperties"));
                        maxSize |= Boolean.TRUE.equals(c.get("isMaxLength"))
                                || Boolean.TRUE.equals(c.get("isMaxItems"))
                                || Boolean.TRUE.equals(c.get("isMaxProperties"));
                    }
                }
            }
        }
        final Map<String, Object> flags = new HashMap<>();
        flags.put("elixirConstraintHasPattern", pattern);
        flags.put("elixirConstraintHasMultipleOf", multipleOf);
        flags.put("elixirConstraintHasMinSize", minSize);
        flags.put("elixirConstraintHasMaxSize", maxSize);
        return flags;
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "lib";
    }

    /**
     * Every operation takes an options struct (F827), so each call has a slot for the per-call
     * {@code timeout}, {@code headers} and {@code max_retries}, even an operation with no query,
     * header, form or cookie parameter and no security.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            param.put("name", NamingConvention.SNAKE_CASE.apply(p.paramName));
            param.put("typespec", toElixirTypespec(p, moduleName));
            param.put("examples", toExampleDocs(p));
            param.put("deprecations", OptionalBlock.when(p.isDeprecated));
        }

        context.put("moduleName", moduleName);
        context.put("packageName", packageName);
        context.put("callSettingsOnlyNotes", OptionalBlock.when(optionsParams.isEmpty()));
        return true;
    }

    /**
     * Returns the named examples of an optional parameter as heredoc-safe
     * summary and value pairs, so the options module documents them the way
     * the operation function documents the examples of a required parameter.
     */
    static List<Map<String, Object>> toExampleDocs(CodegenParameter p) {
        final List<Map<String, Object>> docs = new ArrayList<>();
        /* The options files are written before the shared pass copies the examples
           into the vendor extensions, so the examples are read from the parameter
           itself when that copy is not there yet. */
        Object plural = p.vendorExtensions == null ? null : p.vendorExtensions.get("pluralExamples");
        if (!(plural instanceof List) && p.examples != null && !p.examples.isEmpty()) {
            plural = io.github.mridang.codegen.generators.model.DocExamples.named(p.examples);
        }
        if (!(plural instanceof List)) {
            return docs;
        }
        final List<?> entries = (List<?>) plural;
        for (final Object entry : entries) {
            if (entry instanceof Map) {
                final Map<?, ?> example = (Map<?, ?>) entry;
                final Map<String, Object> doc = new HashMap<>();
                doc.put("summary", io.github.mridang.codegen.generators.model.DocText.heredoc(Objects.toString(example.get("summary"), "")));
                doc.put("value", io.github.mridang.codegen.generators.model.DocText.heredoc(Objects.toString(example.get("value"), "")));
                docs.add(doc);
            }
        }
        return docs;
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        return Path.of(
                        getOutputDir(), "lib", packageName, "api", "options", fileName + ".ex")
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return Path.of("lib", packageName, "auth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getOAuthDir() {
        return Path.of("lib", packageName, "auth", "oauth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".ex";
    }

    /**
     * Registers the Basic, Bearer and API-key authenticator tests. They must be
     * added here rather than in processOpts: the security-scheme flags are only
     * set once the spec has been read, so a check in processOpts always saw
     * them false and the tests were never generated.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.SCHEME_ENV_VARS, () -> {
            filePlan.add(
                            "test/scheme_authenticator_test.mustache",
                            "test",
                            "scheme_authenticator_test.exs");
        });});
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.BASIC, () -> {
            filePlan.add(
                            "test/basic_authenticator_test.mustache",
                            "test",
                            "basic_authenticator_test.exs");
        });});
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                            "test/bearer_authenticator_test.mustache",
                            "test",
                            "bearer_authenticator_test.exs");
        });});
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                            "test/api_key_authenticator_test.mustache",
                            "test",
                            "api_key_authenticator_test.exs");
        });});
    }

    /**
     * The OAuth2 and OpenID Connect tests, each gated on the scheme it
     * exercises. Like the Basic, Bearer and API-key tests they are registered
     * once the spec has been read, never from processOpts.
     */
    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "test/oauth2_token_manager_test.mustache", "test", "oauth2_token_manager_test.exs");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/oauth2_auth_code_authenticator_test.mustache", "test", "oauth2_authorization_code_authenticator_test.exs");
            filePlan.add(FileCondition.IMPLICIT, "test/oauth2_implicit_authenticator_test.mustache", "test", "oauth2_implicit_authenticator_test.exs");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "test/oauth2_client_credentials_authenticator_test.mustache", "test", "oauth2_client_credentials_authenticator_test.exs");
            filePlan.add(FileCondition.PASSWORD, "test/oauth2_password_authenticator_test.mustache", "test", "oauth2_password_authenticator_test.exs");
            filePlan.add(FileCondition.OPENID_CONNECT, "test/openid_connect_authenticator_test.mustache", "test", "openid_connect_authenticator_test.exs");
        });
    }

    /** {@inheritDoc} */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("package", moduleName + (spec.isOAuth() ? ".Auth.OAuth" : ".Auth"));
        ctx.put("imports", List.of());
        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> envVars =
                Objects.requireNonNull((List<Map<String, Object>>) ctx.get("envVars"));
        final List<Map<String, Object>> constructorParams = new ArrayList<>();
        final List<Map<String, Object>> credentials = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, Object> param = new HashMap<>();
            param.put("name", NamingConvention.SNAKE_CASE.apply(name));
            param.put("type", "String.t()");
            for (final Map<String, Object> env : envVars) {
                if (name.equals(env.get("field"))) {
                    param.put("isCredential", true);
                    param.put("fieldSnake", env.get("fieldSnake"));
                    param.put("envName", env.get("envName"));
                    credentials.add(param);
                    break;
                }
            }
            constructorParams.add(param);
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", ElixirSchemeArguments.SUPER.of(spec));
        final Object metadataUrl = ctx.get("oauth2MetadataUrl");
        if (metadataUrl != null) {
            ctx.put("metadataUrlLiteral", toElixirStringLiteral(String.valueOf(metadataUrl)));
        }
        if (!credentials.isEmpty()) {
            final String className = spec.className();
            final Map<String, Object> entry = new HashMap<>();
            entry.put("className", className);
            entry.put("module", ctx.get("package") + "." + className);
            entry.put("schemeName", spec.schemeName());
            entry.put("credentials", credentials);
            entry.put("firstEnvName", credentials.get(0).get("envName"));
            entry.put("isBearer", spec.kind() == SchemeKind.BEARER);
            entry.put("isBasic", spec.kind() == SchemeKind.BASIC);
            entry.put("isApiKey", spec.kind() == SchemeKind.API_KEY);
            /* D190: authscheme700 reads the metadata URL of the first scheme that declares one. */
            entry.put(
                    "metadataUrlTest",
                    metadataUrl != null
                            && claimFirstScheme("metadata_url", spec));
            entry.put("metadataUrlLiteral", ctx.get("metadataUrlLiteral"));
            /* D191: authoauthtwodevice706 builds the first device authorization wrapper. */
            final boolean device = spec.kind() == SchemeKind.DEVICE_AUTHORIZATION;
            entry.put(
                    "deviceTest",
                    device && claimFirstScheme("device", spec));
            if (device) {
                entry.put("deviceAuthorizationUrlLiteral", toElixirStringLiteral(spec.authorizationUrl()));
                entry.put("deviceTokenUrlLiteral", toElixirStringLiteral(spec.tokenUrl()));
                entry.put("deviceScopes", formatElixirScopes(spec.scopes()));
            }
            if (spec.isPrimary()) {
                perSchemeAuthEntries.add(entry);
            }
        }
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /**
     * Renders a spec value as an Elixir double-quoted string literal. The
     * backslash, the quote and the interpolation opener are escaped, as are the
     * line breaks and the tab, so a header name, URL or scope that carries one
     * of them cannot break or change the meaning of the generated source.
     */
    static String toElixirStringLiteral(@Nullable String value) {
        final String text = value == null ? "" : value;
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("#{", "\\#{").replace("\n", "\\n").replace("\r", "\\r")
                .replace("\t", "\\t") + "\"";
    }

    static String formatElixirScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                BetterElixirCodegen::toElixirStringLiteral);
    }


    /**
     * The shared codegen emits a model/operation data type as a bare module ALIAS
     * (e.g. {@code Category}, {@code [Tag]}, {@code Order}). A bare alias is not a
     * valid type in typespec position — Elixir's compiler and Dialyzer flag it as an
     * undefined/unknown type. The signature spelling rewrites any bare model alias into the
     * fully-qualified struct type {@code <ModuleName>.Models.<Name>.t()},
     * recursing through list wrappers ({@code [Tag]} becomes
     * {@code [<ModuleName>.Models.Tag.t()]}). Stdlib/primitive descriptors
     * (anything already carrying {@code (}, a {@code %{...}} map, {@code nil},
     * or {@code term()}) pass through unchanged so {@code integer()},
     * {@code String.t()}, {@code DateTime.t()}, {@code MapSet.t(...)},
     * {@code %{String.t() => any()}} and the like are left intact.
     */
    @Override
    protected String signatureTypeSpelling(String type) {
        return toModuleTypespec(type, moduleName);
    }

    /** {@inheritDoc} */
    @Override
    protected String headerCommentText(String text) {
        return toLineComment(text);
    }

    /** {@inheritDoc} */
    @Override
    protected String enumWireToken(String literal) {
        return toEnumWireToken(literal);
    }

    /** {@inheritDoc} */
    @Override
    protected String manifestDescriptionText(String description, String appName) {
        return description.isEmpty()
                ? String.valueOf(additionalProperties.get("appNameBase")) + " Elixir SDK"
                : io.github.mridang.codegen.generators.model.DocText.Unescape.DOUBLE_QUOTED.apply(description).replace("\\#{", "#{");
    }

    /** How the constraint validator of the language is written. */
    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkCondition", "minLength", "shorter?(length(String.to_charlist(field)), %{limit})")
                .rule("checkCondition", "maxLength", "longer?(length(String.to_charlist(field)), %{limit})")
                .rule("checkCondition", "pattern", "mismatch?(%{literal}, field)")
                .rule("checkCondition", "minimum", "field < %{limit}")
                .rule("checkCondition", "maximum", "field > %{limit}")
                .rule("checkCondition", "exclusiveMinimum", "field <= %{limit}")
                .rule("checkCondition", "exclusiveMaximum", "field >= %{limit}")
                .rule("checkCondition", "multipleOf", "not multiple_of?(field, %{limitDouble})")
                .rule("checkCondition", "minItems", "shorter?(length(field), %{limit})")
                .rule("checkCondition", "maxItems", "longer?(length(field), %{limit})")
                .rule("checkCondition", "minProperties", "shorter?(map_size(field), %{limit})")
                .rule("checkCondition", "", "longer?(map_size(field), %{limit})")
                .literal(pattern -> "\"" + toStringLiteralBody(pattern) + "\"");
    }

    /** {@inheritDoc} */
    @Override
    protected String docProseText(String text) {
        return io.github.mridang.codegen.generators.model.DocText.heredoc(text);
    }

    /** {@inheritDoc} */
    @Override
    protected String docBlockText(String text) {
        return io.github.mridang.codegen.generators.model.DocText.heredoc(text);
    }

    /** {@inheritDoc} */
    @Override
    protected String docLineText(String text) {
        return docText().singleLine(io.github.mridang.codegen.generators.model.DocText.heredoc(io.github.mridang.codegen.generators.model.DocText.Unescape.DOUBLE_QUOTED.apply(text)));
    }

    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "elixirString",
                        (fragment, writer) ->
                                writer.write(toStringLiteralBody(fragment.execute())));
    }

    /**
     * Neutralises the hash-brace interpolation opener as well as the shared
     * comment-closer rule. Text that went through escapeText lands in
     * interpolating double-quoted literals and heredocs (an operation's
     * {@code @doc}, a oneOf {@code @moduledoc}), where a description that
     * contains a hash-brace sequence would otherwise interpolate an undefined
     * variable and fail compilation.
     */
    @Override
    public String escapeUnsafeCharacters(String input) {
        return super.escapeUnsafeCharacters(input).replace("#{", "\\#{");
    }

    /**
     * Escapes spec text for the inside of a double-quoted Elixir string: the
     * backslash, the quote, the interpolation opener and the control characters,
     * so the literal evaluates to exactly the spec's bytes.
     */
    static String toStringLiteralBody(@Nullable String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("#{", "\\#{")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /**
     * Turns an inline enum member's Elixir literal (a quoted, escaped string
     * or a bare number) into the token the inline-enum descriptor of
     * {@code openapi_types/0} carries after each member name. A string becomes
     * its raw wire value percent-encoded (every byte outside letters, digits
     * and {@code -_.~} is written as {@code %XX}), so the descriptor
     * separators, quotes and interpolation openers never appear inside it; a
     * number is prefixed with {@code #}, which a percent-encoded string never
     * starts with.
     */
    static String toEnumWireToken(@Nullable String literal) {
        if (literal == null) {
            return "";
        }
        final String t = literal.trim();
        if (t.length() < 2 || t.charAt(0) != '"' || t.charAt(t.length() - 1) != '"') {
            return "#" + t;
        }
        final String body = t.substring(1, t.length() - 1);
        final StringBuilder raw = new StringBuilder(body.length());
        for (int i = 0; i < body.length(); i++) {
            final char c = body.charAt(i);
            if (c == '\\' && i + 1 < body.length()) {
                i++;
                final char n = body.charAt(i);
                if (n == 'n') {
                    raw.append('\n');
                } else if (n == 'r') {
                    raw.append('\r');
                } else if (n == 't') {
                    raw.append('\t');
                } else {
                    raw.append(n);
                }
            } else {
                raw.append(c);
            }
        }
        final StringBuilder out = new StringBuilder();
        for (final byte b : raw.toString().getBytes(StandardCharsets.UTF_8)) {
            final int u = b & 0xFF;
            if ((u >= 'a' && u <= 'z') || (u >= 'A' && u <= 'Z') || (u >= '0' && u <= '9')
                    || u == '-' || u == '_' || u == '.' || u == '~') {
                out.append((char) u);
            } else {
                out.append('%').append(String.format(Locale.ROOT, "%02X", u));
            }
        }
        return out.toString();
    }

    /** Widest comment line Credo's MaxLineLength (120) accepts, prefix included. */
    private static final int COMMENT_WIDTH = 120;

    /**
     * Renders spec prose as a block of {@code #} line comments. The string-literal
     * escaping the shared codegen applies (a quote or backslash preceded by a
     * backslash) is reversed, each source line becomes its own comment line, and
     * a line longer than Credo's 120-column limit is word-wrapped onto further
     * comment lines.
     */
    static String toLineComment(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return "#";
        }
        final String raw = text.replace("\\\"", "\"").replace("\\#{", "#{")
                .replace("\\\\", "\\");
        final List<String> out = new ArrayList<>();
        for (final String line : raw.strip().split("\\r?\\n", -1)) {
            final String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                out.add("#");
                continue;
            }
            final StringBuilder current = new StringBuilder("#");
            for (final String word : trimmed.split("\\s+", -1)) {
                if (current.length() > 1 && current.length() + 1 + word.length() > COMMENT_WIDTH) {
                    out.add(current.toString());
                    current.setLength(1);
                }
                current.append(' ').append(word);
            }
            out.add(current.toString());
        }
        return String.join("\n", out);
    }

    /** A bare PascalCase name in a typespec: not a qualified call ({@code String.t()}) and not an atom. */
    private static final Pattern BARE_MODEL =
            Pattern.compile("(?<![\\w.:\"])([A-Z][A-Za-z0-9_]*)(?![\\w.(\"])");

    /**
     * Qualifies every bare model name of a typespec text the shared model generator printed
     * ({@code [Pet]}, {@code MapSet.t(Pet)}, {@code %{String.t() => Pet}}) to the struct typespec
     * {@code <moduleName>.Models.<Name>.t()}. The module name of the generated SDK is known only at
     * run time, so the descriptor cannot spell it. An empty fragment yields the empty string.
     */
    static String toModuleTypespec(@Nullable String rawType, String moduleName) {
        if (rawType == null) {
            return "";
        }
        final String t = rawType.trim();
        if (t.isEmpty()) {
            return "";
        }
        return BARE_MODEL.matcher(t).replaceAll(
                m -> java.util.regex.Matcher.quoteReplacement(
                        moduleName + ".Models." + m.group(1) + ".t()"));
    }

    /**
     * Maps a CodegenParameter to an Elixir typespec string suitable for
     * {@code @type t :: %__MODULE__{...}}. Optional fields are unioned with
     * {@code nil} so Dialyzer and editor tooling pick up the real shape.
     */
    private static String toElixirTypespec(CodegenParameter p, String moduleName) {
        final String base = elixirBaseType(p, moduleName);
        return p.required && !isRequiredNullableQuery(p) ? base : base + " | nil";
    }

    private static String elixirBaseType(CodegenParameter p, String moduleName) {
        if (p.isMap) {
            return "map()";
        }
        if (p.dataType == null || p.dataType.isEmpty()) {
            return "any()";
        }
        final String dt = p.dataType;
        // Elixir array container is rendered as [Inner] by the codegen.
        if (p.isArray && dt.startsWith("[") && dt.endsWith("]")) {
            return "list(" + elementTypespec(dt.substring(1, dt.length() - 1), moduleName) + ")";
        }
        if (p.isArray && dt.startsWith("MapSet.t(")) {
            return toModuleTypespec(dt, moduleName);
        }
        if (p.isArray) {
            return "list()";
        }
        // typeMapping already returns Elixir-shaped strings for primitives
        // (String.t(), integer(), boolean(), float(), binary(), MapSet.t(),
        // map(), any()). Anything else is a model name — render it as the
        // fully-qualified Model.t(), which is the only form Dialyzer resolves.
        if (dt.endsWith(")") || "list".equals(dt)) {
            return "list".equals(dt) ? "list()" : dt;
        }
        return toModuleTypespec(dt, moduleName);
    }

    private static String elementTypespec(String inner, String moduleName) {
        final String t = inner.trim();
        if (t.isEmpty()) {
            return "any()";
        }
        return toModuleTypespec(t, moduleName);
    }


    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS, (kind, declared) -> {
                    switch (kind) {
                        case INTEGER:
                        case LONG:
                            return ResponseHeaderDialect.Value.of(
                                    "integer()", ResponseHeaderDialect.Parser.INTEGER, "parse_integer");
                        case NUMBER:
                            return ResponseHeaderDialect.Value.of(
                                    "float()", ResponseHeaderDialect.Parser.DOUBLE, "parse_number");
                        case BOOLEAN:
                            return ResponseHeaderDialect.Value.of(
                                    "boolean()", ResponseHeaderDialect.Parser.BOOLEAN, "parse_boolean");
                        case DATE_TIME:
                            return ResponseHeaderDialect.Value.of(
                                    "DateTime.t()", ResponseHeaderDialect.Parser.DATE_TIME, "parse_date_time");
                        default:
                            return ResponseHeaderDialect.Value.of(
                                    "String.t()", ResponseHeaderDialect.Parser.NONE, "parse_string");
                    }
                })
                .fields((item, list) -> list ? "[" + item + "]" : item)
                .fieldNames((wireName, varName) -> NamingConvention.SNAKE_CASE.apply(varName));
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("moduleName", moduleName);
        context.put("elixirHeaders", new ElixirResponseHeaderBlocks(headers, text -> docText().comment(text)));
        return Map.of("api/response_headers.mustache", Path.of(getOutputDir(), "lib", packageName, "api",
                "response_headers", NamingConvention.SNAKE_CASE.apply(headers.className()) + ".ex").toString());
    }

}

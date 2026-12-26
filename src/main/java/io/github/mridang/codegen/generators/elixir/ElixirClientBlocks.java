package io.github.mridang.codegen.generators.elixir;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

/**
 * The blocks of the templates that are rendered once for the whole client (the client module, the
 * manifest, the README, the skills file and the test suites), as lists the logicless templates loop over.
 */
public final class ElixirClientBlocks {

    /** How text of the document is written in Elixir source. */
    record Spelling(
            UnaryOperator<String> literal,
            UnaryOperator<String> literalBody,
            UnaryOperator<String> singleLine,
            UnaryOperator<String> comment) {}

    private final Map<String, Object> data;
    private final Spelling spelling;

    ElixirClientBlocks(Map<String, Object> data, Spelling spelling) {
        this.data = data;
        this.spelling = spelling;
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(@Nullable Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Collections.emptyMap();
    }

    private static List<String> text(@Nullable Object value) {
        return isSet(value) ? List.of(String.valueOf(value)) : Collections.emptyList();
    }

    /** Copies each row and adds the separators that follow it, which are empty after the last row. */
    static List<Map<String, Object>> separated(List<?> rows) {
        final List<Map<String, Object>> separated = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            final boolean last = i == rows.size() - 1;
            final Map<String, Object> row = new HashMap<>(map(rows.get(i)));
            row.put("comma", last ? "" : ",");
            row.put("spacedComma", last ? "" : ", ");
            separated.add(row);
        }
        return separated;
    }

    private List<?> apis() {
        return list(map(data.get("apiInfo")).get("apis"));
    }

    /** The API groups of the client, in order. */
    public List<Map<String, Object>> groups() {
        final List<Object> groups = new ArrayList<>();
        for (final Object api : apis()) {
            groups.add(map(api).get("operations"));
        }
        return separated(groups);
    }

    public List<Map<String, Object>> firstGroups() {
        final List<Map<String, Object>> groups = groups();
        return groups.isEmpty() ? groups : groups.subList(0, 1);
    }

    public List<Map<String, Object>> clientSchemes() {
        return separated(list(data.get("clientSchemes")));
    }

    public List<Map<String, Object>> firstClientSchemes() {
        final List<Map<String, Object>> schemes = clientSchemes();
        return schemes.isEmpty() ? schemes : schemes.subList(0, 1);
    }

    public List<Map<String, Object>> apiKeyHeaderNames() {
        return separated(list(data.get("apiKeyHeaderNames")));
    }

    public List<?> errorSchemas() {
        return list(data.get("errorSchemas"));
    }

    public List<?> firstErrorSchemas() {
        final List<?> schemas = errorSchemas();
        return schemas.isEmpty() || !isSet(data.get("hasErrorSchemas")) ? Collections.emptyList()
                : schemas.subList(0, 1);
    }

    public List<Map<String, Object>> securitySchemeDescriptions() {
        final List<Map<String, Object>> rows = separated(list(data.get("securitySchemeDescriptions")));
        for (final Map<String, Object> row : rows) {
            row.put("line", spelling.singleLine.apply(Objects.toString(row.get("description"), "")));
        }
        return rows;
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this, data);
    }

    public List<?> securitySchemeEnvVars() {
        return list(data.get("securitySchemeEnvVars"));
    }

    /** The operations of every group, each with the OAuth scopes its security requirement declares. */
    public List<Map<String, Object>> scopedOperations() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Map<String, Object> group : groups()) {
            for (final Object operation : list(group.get("operation"))) {
                final CodegenOperation op = (CodegenOperation) operation;
                final DecidedOperationView view =
                        (DecidedOperationView) Objects.requireNonNull(op.vendorExtensions.get("decided"));
                final boolean scoped = isSet(view.opHasScopeSummary());
                final Map<String, Object> row = new HashMap<>();
                row.put("operationId", op.operationId);
                row.put("httpMethod", op.httpMethod);
                row.put("path", op.path);
                row.put("exScopeText", scoped
                        ? Objects.toString(map(op.vendorExtensions.get("op")).get("scopeSummary"), "")
                        : "none");
                rows.add(row);
            }
        }
        return rows;
    }

    /** What a template prints of one operation that it shows a call of. */
    static Map<String, Object> call(CodegenOperation op, Map<String, Object> group) {
        final Map<String, Object> row = new HashMap<>();
        row.put("operationId", op.operationId);
        row.put("classname", Objects.toString(group.get("classname"), ""));
        row.put("clientPropertyName", Objects.toString(group.get("clientPropertyName"), ""));
        final Map<String, Object> decorators = map(op.vendorExtensions.get("op"));
        row.put("pagesMethodName", Objects.toString(decorators.get("pagesMethodName"), ""));
        row.put("streamMethodName", Objects.toString(decorators.get("streamMethodName"), ""));
        row.put("optionsClassName", Objects.toString(decorators.get("optionsClassName"), ""));
        final Object decided = op.vendorExtensions.get("decided");
        final List<Map<String, Object>> arguments = new ArrayList<>();
        if (decided instanceof DecidedOperationView view) {
            final boolean optionsRequired = isSet(view.opOptionsParamRequired());
            for (final Object item : list(view.opSignatureArgsNoServer())) {
                final Map<String, Object> argument = map(item);
                final Object slot = argument.get("decidedSlot");
                final DecidedArgumentSlot kind =
                        slot instanceof DecidedArgumentSlot decidedArgumentSlot ? decidedArgumentSlot : null;
                final String name = Objects.toString(argument.get("paramName"), "");
                final StringBuilder text = new StringBuilder();
                if (kind != null && kind.slotPath()) {
                    text.append(name);
                }
                if (kind != null && kind.slotBody()) {
                    text.append(name);
                }
                if (kind != null && kind.slotOptions()) {
                    text.append(optionsRequired ? "options" : "options \\\\ nil");
                }
                final Map<String, Object> entry = new HashMap<>();
                entry.put("paramName", name);
                entry.put("exArgumentText", text.toString());
                arguments.add(entry);
            }
        }
        row.put("exArguments", arguments);
        return row;
    }

    private List<Map<String, Object>> callOf(String operationKey, String groupKey) {
        final Object operation = data.get(operationKey);
        return operation instanceof CodegenOperation codegenOperation
                ? List.of(call(codegenOperation, map(data.get(groupKey))))
                : Collections.emptyList();
    }

    public List<Map<String, Object>> exampleCalls() {
        return callOf("exampleOperation", "exampleOperationGroup");
    }

    /** The first operation of the first group. */
    public List<Map<String, Object>> firstCalls() {
        for (final Map<String, Object> group : firstGroups()) {
            final List<?> operations = list(group.get("operation"));
            if (!operations.isEmpty()) {
                return List.of(call((CodegenOperation) operations.getFirst(), group));
            }
        }
        return Collections.emptyList();
    }

    public List<Map<String, Object>> binaryStreamCalls() {
        return callOf("binaryStreamOperation", "binaryStreamGroup");
    }

    public List<Map<String, Object>> jsonLinesStreamCalls() {
        return callOf("jsonLinesStreamOperation", "jsonLinesStreamGroup");
    }

    public List<Map<String, Object>> sseStreamCalls() {
        return callOf("sseStreamOperation", "sseStreamGroup");
    }

    public List<Map<String, Object>> pagedCalls() {
        return callOf("pagedOperation", "pagedGroup");
    }

    /** The first model, when it is a struct the skills file can copy with its first property. */
    public List<Map<String, Object>> copiedModels() {
        final List<?> models = list(data.get("models"));
        if (models.isEmpty()) {
            return Collections.emptyList();
        }
        final Object model = map(models.getFirst()).get("model");
        if (!(model instanceof CodegenModel first) || isSet(first.vendorExtensions.get("isTuple"))) {
            return Collections.emptyList();
        }
        final Map<String, Object> row = new HashMap<>();
        row.put("classname", first.classname);
        row.put("exFirstVars", first.vars.isEmpty()
                ? Collections.emptyList() : List.of(Map.of("name", first.vars.getFirst().name)));
        return List.of(row);
    }

    /** The group the fake of the pet API tests implements. */
    public List<Map<String, Object>> petGroups() {
        final Object group = data.get("petGroup");
        return group instanceof Map ? List.of(map(group)) : Collections.emptyList();
    }

    /**
     * The chunks a template of an older version read.
     *
     * @deprecated empty, because the test reads {@link #roundTripSampleChunks()} (D1132)
     */
    @Deprecated
    public List<?> roundTripSchemaChunks() {
        return list(data.get("roundTripSchemaChunks"));
    }

    public List<?> roundTripSampleChunks() {
        return list(data.get("roundTripSampleChunks"));
    }

    public List<?> roundTripModels() {
        return list(data.get("roundTripModels"));
    }

    public List<Map<String, Object>> constraintModels() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object item : list(data.get("constraintModels"))) {
            final CodegenModel model = (CodegenModel) item;
            final List<Map<String, Object>> properties = new ArrayList<>();
            for (final Object entry : list(model.vendorExtensions.get("constraintProps"))) {
                final Map<String, Object> property = new HashMap<>(map(entry));
                final List<Map<String, Object>> checks = new ArrayList<>();
                for (final Object check : list(property.get("checks"))) {
                    final Map<String, Object> row = new HashMap<>(map(check));
                    row.put("messageBody", spelling.literalBody.apply(Objects.toString(row.get("message"), "")));
                    checks.add(row);
                }
                property.put("checks", checks);
                property.put("exNestedModels", OptionalBlock.of(isSet(property.get("hasNestedModel"))
                        ? "validate_value(field, path <> \".\")" : null));
                property.put("exNestedItemModels", OptionalBlock.when(isSet(property.get("hasNestedItemsModel"))));
                properties.add(property);
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("classname", model.classname);
            row.put("classFilename", model.classFilename);
            row.put("exConstraintProps", properties);
            rows.add(row);
        }
        return rows;
    }

    public List<Map<String, Object>> serverConfigs() {
        final List<Map<String, Object>> rows = separated(list(data.get("serverConfigs")));
        for (final Map<String, Object> row : rows) {
            final Object description = row.get("serverDescription");
            row.put("urlLiteral", spelling.literal.apply(Objects.toString(row.get("serverUrl"), "")));
            row.put("exDescriptionDocs", isSet(description)
                    ? List.of(spelling.comment.apply(String.valueOf(description))) : Collections.emptyList());
            row.put("exDescriptionText", isSet(description)
                    ? spelling.literal.apply(String.valueOf(description)) : "nil");
            row.put("exNameText", isSet(row.get("serverName"))
                    ? spelling.literal.apply(String.valueOf(row.get("serverName"))) : "nil");
            row.put("exVariableMaps", OptionalBlock.when(isSet(row.get("hasVariables"))));
            row.put("exNoVariablesText", isSet(row.get("hasVariables")) ? "" : "%{}");
            final List<Map<String, Object>> variables = separated(list(row.get("serverVariables")));
            for (final Map<String, Object> variable : variables) {
                variable.put("defaultLiteral", spelling.literal.apply(Objects.toString(variable.get("varDefault"), "")));
                variable.put("exDescriptionText", isSet(variable.get("varDescription"))
                        ? spelling.literal.apply(String.valueOf(variable.get("varDescription"))) : "nil");
                final List<Map<String, Object>> values = new ArrayList<>();
                final List<?> declared = list(variable.get("varEnumValues"));
                for (int i = 0; isSet(variable.get("hasEnumValues")) && i < declared.size(); i++) {
                    values.add(Map.of("literal", spelling.literal.apply(String.valueOf(declared.get(i))),
                            "spacedComma", i == declared.size() - 1 ? "" : ", "));
                }
                variable.put("enumValues", values);
            }
            row.put("serverVariables", variables);
        }
        return rows;
    }

    private DecidedClient decided() {
        return (DecidedClient) Objects.requireNonNull(data.get("decided"), "no client view");
    }

    public String manifestDescriptionLiteral() {
        return spelling.literal.apply(decided().clientManifestDescription());
    }

    public List<Map<String, Object>> authorNames() {
        return separated(list(data.get("authorList")));
    }

    /** Whether the Hex package names a maintainer: an author of the options, or else the contact of the document. */
    public boolean hasMaintainers() {
        return isSet(data.get("hasAuthors")) || isSet(data.get("infoContactName"));
    }

    /** The Hex maintainers: the authors of the options, or else the name of the contact of the document. */
    public List<Map<String, Object>> maintainerNames() {
        if (isSet(data.get("hasAuthors"))) {
            return authorNames();
        }
        if (!isSet(data.get("infoContactName"))) {
            return Collections.emptyList();
        }
        return separated(List.of(Map.of("literal", spelling.literal.apply(String.valueOf(data.get("infoContactName"))))));
    }

    /** The line that names the authors of the document, comma separated; none when it names none. */
    public List<String> authorLines() {
        if (!isSet(data.get("hasAuthors"))) {
            return Collections.emptyList();
        }
        final StringJoiner names = new StringJoiner(", ");
        for (final Object author : list(data.get("authorList"))) {
            names.add(Objects.toString(map(author).get("text"), ""));
        }
        return List.of("- Authors: " + names);
    }

    /** The note on the client options that lists the schemes in backticks, empty when the API has none. */
    public String clientSchemeNote() {
        if (!isSet(data.get("hasClientSchemes"))) {
            return "";
        }
        final StringJoiner names = new StringJoiner(", ", " (", ")");
        for (final Map<String, Object> scheme : clientSchemes()) {
            names.add("`" + Objects.toString(scheme.get("snakeName"), "") + "`");
        }
        return names.toString();
    }

    /** The sentence that says the API declares no security scheme, none when it declares one. */
    public List<String> schemelessApiLines() {
        return OptionalBlock.of(isSet(data.get("hasSecuritySchemeEnvVars"))
                ? null : "This API declares no security scheme, so there are no credential variables.");
    }

    /** The paragraph on the device authorization flow, none when the API does not use it. */
    public List<String> oauthDeviceLines() {
        return OptionalBlock.of(isSet(data.get("hasOAuth2DeviceAuthorization"))
                ? "The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call request_device_authorization/1 to get the user code and verification URI to show to the user, then poll_for_token/2 to wait for the approval."
                : null);
    }

    /** The paragraph on HTTP Digest, none when the API does not use it. */
    public List<String> digestLines() {
        return OptionalBlock.of(isSet(data.get("hasDigestAuth"))
                ? "HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library."
                : null);
    }

    /** The line that closes the client in the usage example, which an API without an example prints alone. */
    public List<String> closeWithoutExampleLines() {
        return OptionalBlock.of(isSet(data.get("hasExampleOperation")) ? null
                : ":ok = " + Objects.toString(data.get("moduleName"), "") + "."
                        + Objects.toString(data.get("clientClassName"), "") + ".close(client)");
    }

    /** The opening of an Elixir map, which a template cannot write directly before a tag. */
    public String mapOpen() {
        return "%{";
    }

    public boolean packageLinks() {
        return !list(data.get("manifestLinks")).isEmpty();
    }

    public List<Map<String, Object>> manifestLinks() {
        return separated(list(data.get("manifestLinks")));
    }

    public List<String> repositoryUrlLiterals() {
        return text(data.get("repositoryUrlLiteral"));
    }

    public List<String> homepageUrlLiterals() {
        return text(data.get("homepageUrlLiteral"));
    }

    public List<String> summaries() {
        return text(data.get("appSummary"));
    }

    public List<String> contactNames() {
        return text(data.get("infoContactName"));
    }

    public List<String> contactEmails() {
        return text(data.get("infoContactEmail"));
    }

    public List<String> contactUrls() {
        return text(data.get("infoContactUrl"));
    }

    public List<Map<String, Object>> licenses() {
        if (!isSet(data.get("licenseName"))) {
            return Collections.emptyList();
        }
        return List.of(Map.of("name", String.valueOf(data.get("licenseName")),
                "exUrls", text(data.get("licenseUrl"))));
    }

    public List<String> termsOfService() {
        return text(data.get("infoTermsOfService"));
    }

    public List<String> repositoryUrls() {
        return text(data.get("repositoryUrl"));
    }

    public List<String> homepageUrls() {
        return text(data.get("homepageUrl"));
    }

    public List<String> documentationUrls() {
        return text(data.get("documentationUrl"));
    }

    public List<String> issueTrackerUrls() {
        return text(data.get("issueTrackerUrl"));
    }

    /** The authenticators that read a credential from the environment, as the test suites list them. */
    public List<Map<String, Object>> schemeEntries() {
        final List<Map<String, Object>> rows = separated(list(data.get("perSchemeAuthEntries")));
        for (final Map<String, Object> row : rows) {
            row.put("exCredentials", separated(list(row.get("credentials"))));
            row.put("exMetadataUrlTests", OptionalBlock.when(isSet(row.get("metadataUrlTest"))));
        }
        return rows;
    }

    /** The authenticators that send HTTP Basic credentials. */
    public List<Map<String, Object>> basicSchemeEntries() {
        return schemeEntriesWith("isBasic");
    }

    /** The authenticator whose test builds the device authorization wrapper, none without such a scheme. */
    public List<Map<String, Object>> deviceSchemeEntries() {
        return schemeEntriesWith("deviceTest");
    }

    private List<Map<String, Object>> schemeEntriesWith(String flag) {
        return schemeEntries().stream().filter(row -> isSet(row.get(flag))).toList();
    }
}

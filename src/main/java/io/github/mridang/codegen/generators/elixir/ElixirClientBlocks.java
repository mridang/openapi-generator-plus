package io.github.mridang.codegen.generators.elixir;

import static io.github.mridang.codegen.generators.elixir.ElixirTemplateView.isSet;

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
    static final class Spelling {
        private final UnaryOperator<String> literal;
        private final UnaryOperator<String> literalBody;
        private final UnaryOperator<String> singleLine;
        private final UnaryOperator<String> comment;

        Spelling(UnaryOperator<String> literal, UnaryOperator<String> literalBody,
                UnaryOperator<String> singleLine, UnaryOperator<String> comment) {
            this.literal = literal;
            this.literalBody = literalBody;
            this.singleLine = singleLine;
            this.comment = comment;
        }
    }

    private final Map<String, Object> data;
    private final Spelling spelling;

    ElixirClientBlocks(Map<String, Object> data, Spelling spelling) {
        this.data = data;
        this.spelling = spelling;
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(isSet(data.get(key)));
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

    private List<String> literal(@Nullable Object value) {
        return isSet(value) ? List.of(spelling.literal.apply(String.valueOf(value))) : Collections.emptyList();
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

    public List<Boolean> schemeCredentials() {
        return when("hasClientSchemes");
    }

    public List<Map<String, Object>> clientSchemes() {
        return separated(list(data.get("clientSchemes")));
    }

    public List<Map<String, Object>> firstClientSchemes() {
        final List<Map<String, Object>> schemes = clientSchemes();
        return schemes.isEmpty() ? schemes : schemes.subList(0, 1);
    }

    public List<Boolean> apiKeyHeaders() {
        return when("hasApiKeyHeaderNames");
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

    public List<Boolean> digestAuth() {
        return when("hasDigestAuth");
    }

    public List<Boolean> basicAuth() {
        return when("hasBasicAuth");
    }

    public List<Boolean> apiKeyAuth() {
        return when("hasApiKeyAuth");
    }

    public List<Boolean> clientCredentials() {
        return when("hasOAuth2ClientCredentials");
    }

    public List<Boolean> authorizationCode() {
        return when("hasOAuth2AuthorizationCode");
    }

    public List<Boolean> passwordGrant() {
        return when("hasOAuth2Password");
    }

    public List<Boolean> implicitGrant() {
        return when("hasOAuth2Implicit");
    }

    public List<Boolean> deviceAuthorization() {
        return when("hasOAuth2DeviceAuthorization");
    }

    public List<Boolean> openIdConnect() {
        return when("hasOpenIdConnect");
    }

    public List<Boolean> anyOAuth2() {
        return when("hasAnyOAuth2");
    }

    public List<Boolean> servers() {
        return when("hasServers");
    }

    public List<Boolean> schemeDescriptions() {
        return when("hasSecuritySchemeDescriptions");
    }

    public List<Map<String, Object>> securitySchemeDescriptions() {
        final List<Map<String, Object>> rows = separated(list(data.get("securitySchemeDescriptions")));
        for (final Map<String, Object> row : rows) {
            row.put("line", spelling.singleLine.apply(Objects.toString(row.get("description"), "")));
        }
        return rows;
    }

    public List<Boolean> schemeEnvVars() {
        return when("hasSecuritySchemeEnvVars");
    }

    public List<Boolean> noSchemeEnvVars() {
        return OptionalBlock.when(!isSet(data.get("hasSecuritySchemeEnvVars")));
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
                row.put("exScopes", scoped
                        ? OptionalBlock.of(map(op.vendorExtensions.get("op")).get("scopeSummary"))
                        : Collections.emptyList());
                row.put("exUnscoped", OptionalBlock.when(!scoped));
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
        row.put("optionsClassName", Objects.toString(decorators.get("optionsClassName"), ""));
        final Object decided = op.vendorExtensions.get("decided");
        final List<Map<String, Object>> arguments = new ArrayList<>();
        if (decided instanceof DecidedOperationView) {
            final DecidedOperationView view = (DecidedOperationView) decided;
            final boolean optionsRequired = isSet(view.opOptionsParamRequired());
            for (final Object item : list(view.opSignatureArgsNoServer())) {
                final Map<String, Object> argument = map(item);
                final Object slot = argument.get("decidedSlot");
                final DecidedArgumentSlot kind =
                        slot instanceof DecidedArgumentSlot ? (DecidedArgumentSlot) slot : null;
                final boolean options = kind != null && kind.slotOptions();
                final Map<String, Object> entry = new HashMap<>();
                entry.put("paramName", Objects.toString(argument.get("paramName"), ""));
                entry.put("exPathNames", OptionalBlock.when(kind != null && kind.slotPath()));
                entry.put("exBodyNames", OptionalBlock.when(kind != null && kind.slotBody()));
                entry.put("exRequiredOptions", OptionalBlock.when(options && optionsRequired));
                entry.put("exDefaultedOptions", OptionalBlock.when(options && !optionsRequired));
                arguments.add(entry);
            }
        }
        row.put("exArguments", arguments);
        return row;
    }

    private List<Map<String, Object>> callOf(String operationKey, String groupKey) {
        final Object operation = data.get(operationKey);
        return operation instanceof CodegenOperation
                ? List.of(call((CodegenOperation) operation, map(data.get(groupKey))))
                : Collections.emptyList();
    }

    public List<Boolean> examples() {
        return when("hasExampleOperation");
    }

    public List<Boolean> noExamples() {
        return OptionalBlock.when(!isSet(data.get("hasExampleOperation")));
    }

    public List<Map<String, Object>> exampleCalls() {
        return callOf("exampleOperation", "exampleOperationGroup");
    }

    /** The first operation of the first group. */
    public List<Map<String, Object>> firstCalls() {
        for (final Map<String, Object> group : firstGroups()) {
            final List<?> operations = list(group.get("operation"));
            if (!operations.isEmpty()) {
                return List.of(call((CodegenOperation) operations.get(0), group));
            }
        }
        return Collections.emptyList();
    }

    public List<Boolean> binaryStreams() {
        return when("hasBinaryStreamOperation");
    }

    public List<Map<String, Object>> binaryStreamCalls() {
        return callOf("binaryStreamOperation", "binaryStreamGroup");
    }

    public List<Boolean> jsonLinesStreams() {
        return when("hasJsonLinesStreamOperation");
    }

    public List<Map<String, Object>> jsonLinesStreamCalls() {
        return callOf("jsonLinesStreamOperation", "jsonLinesStreamGroup");
    }

    public List<Boolean> sseStreams() {
        return when("hasSseStreamOperation");
    }

    public List<Map<String, Object>> sseStreamCalls() {
        return callOf("sseStreamOperation", "sseStreamGroup");
    }

    public List<Boolean> paging() {
        return when("hasPagedOperation");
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
        final Object model = map(models.get(0)).get("model");
        if (!(model instanceof CodegenModel) || isSet(((CodegenModel) model).vendorExtensions.get("isTuple"))) {
            return Collections.emptyList();
        }
        final CodegenModel first = (CodegenModel) model;
        final Map<String, Object> row = new HashMap<>();
        row.put("classname", first.classname);
        row.put("exFirstVars", first.vars.isEmpty()
                ? Collections.emptyList() : List.of(Map.of("name", first.vars.get(0).name)));
        return List.of(row);
    }

    /** The group the fake of the pet API tests implements. */
    public List<Map<String, Object>> petGroups() {
        final Object group = data.get("petGroup");
        return group instanceof Map ? List.of(map(group)) : Collections.emptyList();
    }

    public List<?> roundTripSchemaChunks() {
        return list(data.get("roundTripSchemaChunks"));
    }

    public List<?> roundTripModels() {
        return list(data.get("roundTripModels"));
    }

    public List<Boolean> constraints() {
        return when("hasConstraintModels");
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
                property.put("exNestedModels", OptionalBlock.when(isSet(property.get("hasNestedModel"))));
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

    public List<Boolean> patternChecks() {
        return when("elixirConstraintHasPattern");
    }

    public List<Boolean> multipleOfChecks() {
        return when("elixirConstraintHasMultipleOf");
    }

    public List<Boolean> minSizeChecks() {
        return when("elixirConstraintHasMinSize");
    }

    public List<Boolean> maxSizeChecks() {
        return when("elixirConstraintHasMaxSize");
    }

    public List<Map<String, Object>> serverConfigs() {
        final List<Map<String, Object>> rows = separated(list(data.get("serverConfigs")));
        for (final Map<String, Object> row : rows) {
            final Object description = row.get("serverDescription");
            row.put("urlLiteral", spelling.literal.apply(Objects.toString(row.get("serverUrl"), "")));
            row.put("exDescriptionDocs", isSet(description)
                    ? List.of(spelling.comment.apply(String.valueOf(description))) : Collections.emptyList());
            row.put("exDescriptionLiterals", literal(description));
            row.put("exNoDescription", OptionalBlock.when(!isSet(description)));
            row.put("exNameLiterals", literal(row.get("serverName")));
            row.put("exNoName", OptionalBlock.when(!isSet(row.get("serverName"))));
            row.put("exVariableMaps", OptionalBlock.when(isSet(row.get("hasVariables"))));
            row.put("exNoVariables", OptionalBlock.when(!isSet(row.get("hasVariables"))));
            final List<Map<String, Object>> variables = separated(list(row.get("serverVariables")));
            for (final Map<String, Object> variable : variables) {
                variable.put("defaultLiteral", spelling.literal.apply(Objects.toString(variable.get("varDefault"), "")));
                variable.put("exDescriptionLiterals", literal(variable.get("varDescription")));
                variable.put("exNoDescription", OptionalBlock.when(!isSet(variable.get("varDescription"))));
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

    public List<Boolean> authors() {
        return when("hasAuthors");
    }

    public List<Map<String, Object>> authorNames() {
        return separated(list(data.get("authorList")));
    }

    /** The opening of an Elixir map, which a template cannot write directly before a tag. */
    public String mapOpen() {
        return "%{";
    }

    public List<Boolean> packageLinks() {
        return OptionalBlock.when(!list(data.get("manifestLinks")).isEmpty());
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

    public List<Boolean> infoBlock() {
        return when("hasInfoBlock");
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
            row.put("exBasics", OptionalBlock.when(isSet(row.get("isBasic"))));
            row.put("exMetadataUrlTests", OptionalBlock.when(isSet(row.get("metadataUrlTest"))));
            row.put("exDeviceTests", OptionalBlock.when(isSet(row.get("deviceTest"))));
        }
        return rows;
    }
}

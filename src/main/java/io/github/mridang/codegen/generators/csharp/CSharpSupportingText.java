package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DecidedTuple;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.model.ModelMap;

/**
 * What the C# templates of the client-wide files print: every decision about them is taken here
 * and handed over as a value or as a list the template loops over.
 */
final class CSharpSupportingText {
    private final Function<String, Object> lookup;
    private final UnaryOperator<String> literal;
    private final UnaryOperator<String> singleLine;

    CSharpSupportingText(
            Function<String, Object> lookup, UnaryOperator<String> literal, UnaryOperator<String> singleLine) {
        this.lookup = lookup;
        this.literal = literal;
        this.singleLine = singleLine;
    }


    private static List<?> rows(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(OptionalBlock.isSet(lookup.apply(key)));
    }

    /** Adds every list and value the client-wide templates read to {@code out}. */
    void complete(Map<String, Object> out) {
        putExample(out);
        out.put("csApiGroups", apiGroups());
        out.put("csClientSchemes", clientSchemes());
        out.put("csDigests", when("hasDigestAuth"));
        final boolean digests = OptionalBlock.isSet(lookup.apply("hasDigestAuth"));
        out.put("digestCheckText", digests ? " || AcceptsChallenge(effectiveAuth, response.Headers)" : "");
        out.put("csTests", when("generateTests"));
        out.put("csExamples", when("generateExamples"));
        putPackage(out);
        putServers(out);
        out.put("csTupleTypes", tupleTypes());
        putJsonTypes(out);
        completeConstraints();
        out.put("csSchemeBlocks", when("hasClientSchemes"));
        out.put("csApiKeyBlocks", when("hasApiKeyHeaderNames"));
        out.put("csDeviceFlows", when("hasOAuth2DeviceAuthorization"));
        final List<Object> groups = apiGroups();
        out.put("csFirstApiGroups", groups.isEmpty() ? List.of() : List.of(groups.getFirst()));
        final List<?> errors = rows(lookup.apply("errorSchemas"));
        out.put("csFirstErrorSchemas", OptionalBlock.isSet(lookup.apply("hasErrorSchemas")) && !errors.isEmpty()
                ? List.of(errors.getFirst()) : List.of());
        completeSchemeTests();
        putDocs(out);
    }

    /** The switches of the README and of SKILLS.md, each with the value that turns it on. */
    private static final Map<String, String> DOC_SWITCHES = Map.ofEntries(
            Map.entry("csInfoBlocks", "hasInfoBlock"), Map.entry("csSummaries", "appSummary"),
            Map.entry("csContactNames", "infoContactName"), Map.entry("csContactEmails", "infoContactEmail"),
            Map.entry("csContactUrls", "infoContactUrl"), Map.entry("csLicenses", "licenseName"),
            Map.entry("csLicenseUrls", "licenseUrl"), Map.entry("csTerms", "infoTermsOfService"),
            Map.entry("csDocumentations", "documentationUrl"), Map.entry("csIssueTrackers", "issueTrackerUrl"),
            Map.entry("csSchemeDocs", "hasSecuritySchemeDescriptions"),
            Map.entry("csEnvVarTables", "hasSecuritySchemeEnvVars"),
            Map.entry("csBasicAuths", "hasBasicAuth"), Map.entry("csApiKeyAuths", "hasApiKeyAuth"),
            Map.entry("csClientCredentialsAuths", "hasOAuth2ClientCredentials"),
            Map.entry("csAuthorizationCodeAuths", "hasOAuth2AuthorizationCode"),
            Map.entry("csPasswordAuths", "hasOAuth2Password"), Map.entry("csImplicitAuths", "hasOAuth2Implicit"),
            Map.entry("csOpenIdAuths", "hasOpenIdConnect"), Map.entry("csOAuths", "hasAnyOAuth2"),
            Map.entry("csServerSections", "hasServers"));

    private void putDocs(Map<String, Object> out) {
        DOC_SWITCHES.forEach((list, key) -> out.put(list, when(key)));
        final List<Map<String, Object>> schemes = new ArrayList<>();
        for (final Object entry : rows(lookup.apply("securitySchemeDescriptions"))) {
            final Map<?, ?> scheme = (Map<?, ?>) entry;
            schemes.add(Map.of("schemeId", String.valueOf(scheme.get("schemeId")),
                    "line", singleLine.apply(String.valueOf(scheme.get("description")))));
        }
        out.put("csSchemeRows", schemes);
        final List<Map<String, Object>> scopes = new ArrayList<>();
        final List<Map<String, Object>> firstCalls = new ArrayList<>();
        final List<Object> groups = apiGroups();
        for (final Object group : groups) {
            for (final Object entry : rows(((Map<?, ?>) group).get("operation"))) {
                final CodegenOperation op = (CodegenOperation) entry;
                scopes.add(scopeRow(op));
            }
        }
        if (!groups.isEmpty()) {
            final Map<?, ?> first = (Map<?, ?>) groups.getFirst();
            final List<?> operations = rows(first.get("operation"));
            if (!operations.isEmpty()) {
                final CodegenOperation op = (CodegenOperation) operations.getFirst();
                firstCalls.add(callRow(op, first.get("clientPropertyName"), bodyIsModel(op)));
            }
        }
        out.put("csScopeRows", scopes);
        out.put("csFirstCalls", firstCalls);
        out.put("csBinaryExamples", example("binaryStream", CSharpSupportingText::bodyIsModel));
        out.put("csJsonLinesExamples", example("jsonLinesStream", CSharpSupportingText::streamUsesModels));
        out.put("csSseExamples", example("sseStream", CSharpSupportingText::streamUsesModels));
        out.put("csPagedExamples", example("paged", op -> OptionalBlock.isSet(decided(op).callPagination() instanceof Map
                ? ((Map<?, ?>) Objects.requireNonNull(decided(op).callPagination())).get("itemModel") : null)));
        out.put("csFirstModels", firstModels());
    }

    private static DecidedOperationView decided(CodegenOperation op) {
        return Objects.requireNonNull((DecidedOperationView) op.vendorExtensions.get("decided"));
    }

    private static boolean bodyIsModel(CodegenOperation op) {
        return op.bodyParam != null && op.bodyParam.isModel;
    }

    private static boolean streamUsesModels(CodegenOperation op) {
        return decided(op).callStreamTyped() || bodyIsModel(op);
    }

    private static Map<String, Object> scopeRow(CodegenOperation op) {
        final boolean scoped = OptionalBlock.isSet(decided(op).callScopeSummary());
        final Object summary = op.vendorExtensions.get("op") instanceof Map
                ? ((Map<?, ?>) Objects.requireNonNull(op.vendorExtensions.get("op"))).get("scopeSummary") : null;
        final Map<String, Object> row = new HashMap<>();
        row.put("operationId", op.operationId);
        row.put("httpMethod", op.httpMethod);
        row.put("path", op.path);
        row.put("scopeText", (scoped && summary != null ? String.valueOf(summary) : "")
                + (scoped ? "" : "none"));
        return row;
    }

    private List<Map<String, Object>> example(String kind, java.util.function.Predicate<CodegenOperation> models) {
        final Object found = lookup.apply(kind + "Operation");
        final Object group = lookup.apply(kind + "Group");
        final String flag = "has" + Character.toUpperCase(kind.charAt(0)) + kind.substring(1) + "Operation";
        if (!OptionalBlock.isSet(lookup.apply(flag)) || !(found instanceof CodegenOperation op) || !(group instanceof Map)) {
            return List.of();
        }
        return List.of(callRow(op, ((Map<?, ?>) group).get("clientPropertyName"), models.test(op)));
    }

    /** One documented call of an operation: its usings, parameters and arguments. */
    static Map<String, Object> callRow(CodegenOperation op, @Nullable Object group, boolean usesModels) {
        final List<String> arguments = new ArrayList<>();
        final List<Boolean> options = new ArrayList<>();
        for (final DecidedOperationView.Argument argument : decided(op).callSignatureNoServer()) {
            arguments.add(String.valueOf(argument.get("paramName")));
            if (argument.argOptions()) {
                options.add(true);
            }
        }
        final Object text = op.vendorExtensions.get("cs");
        final Map<String, Object> row = new HashMap<>();
        row.put("group", group);
        row.put("operationId", op.operationId);
        row.put("vendorExtensions", op.vendorExtensions);
        row.put("modelUsings", OptionalBlock.when(usesModels));
        row.put("optionsUsings", options);
        row.put("arguments", String.join(", ", arguments));
        row.put("exampleArguments", text instanceof BetterCSharpCodegen.OperationText operationText
                ? operationText.exampleArguments() : List.of());
        return row;
    }

    private List<Map<String, Object>> firstModels() {
        final List<CodegenModel> models = models();
        if (models.isEmpty() || models.getFirst().isEnum || models.getFirst().vars.isEmpty()) {
            return List.of();
        }
        final CodegenModel model = models.getFirst();
        return List.of(Map.of("classname", model.classname, "name", model.vars.getFirst().name));
    }

    private static final Map<String, String> SCHEME_TEST_FLAGS = Map.ofEntries(
            Map.entry("isApiKey", "csApiKeys"), Map.entry("isBasic", "csBasics"),
            Map.entry("isBearer", "csBearers"), Map.entry("isOAuth", "csOAuths"),
            Map.entry("isDigest", "csDigestSchemes"), Map.entry("isHeaderKey", "csHeaderKeys"),
            Map.entry("isQueryKey", "csQueryKeys"), Map.entry("isCookieKey", "csCookieKeys"),
            Map.entry("isPasswordFlow", "csPasswordFlows"),
            Map.entry("isClientCredentialsFlow", "csClientCredentialsFlows"),
            Map.entry("isAuthorizationCodeFlow", "csAuthorizationCodeFlows"),
            Map.entry("isImplicitFlow", "csImplicitFlows"),
            Map.entry("hasEmptyVariableBhv", "csEmptyVariableTests"),
            Map.entry("hasOAuth2MetadataUrl", "csMetadataUrls"));

    @SuppressWarnings("unchecked")
    private void completeSchemeTests() {
        final String packageName = String.valueOf(lookup.apply("packageName"));
        for (final Object entry : rows(lookup.apply("schemeAuthTests"))) {
            final Map<String, Object> scheme = (Map<String, Object>) entry;
            SCHEME_TEST_FLAGS.forEach(
                    (flag, list) -> scheme.put(list, OptionalBlock.when(OptionalBlock.isSet(scheme.get(flag)))));
            scheme.put("csNotBasics", OptionalBlock.when(!OptionalBlock.isSet(scheme.get("isBasic"))));
            scheme.put("qualifiedAuthenticator", packageName + "." + scheme.get("authNamespace") + "."
                    + scheme.get("className"));
            final List<String> names = new ArrayList<>();
            final List<String> fields = new ArrayList<>();
            for (final Object item : rows(scheme.get("envVars"))) {
                final Map<String, Object> variable = (Map<String, Object>) item;
                final String explicitValue = "ExplicitValue(\"" + variable.get("field") + "\")";
                variable.put("explicitValue", explicitValue);
                variable.put("explicitArgument", OptionalBlock.isSet(variable.get("isUri"))
                        ? "ExplicitUri" : explicitValue);
                names.add("\"" + variable.get("envName") + "\"");
                fields.add("\"" + variable.get("field") + "\"");
            }
            scheme.put("variableNames", String.join(", ", names));
            scheme.put("fieldNames", String.join(", ", fields));
        }
    }

    private void putExample(Map<String, Object> out) {
        final Object example = lookup.apply("exampleOperation");
        final Object group = lookup.apply("exampleOperationGroup");
        final List<Map<String, Object>> returning = new ArrayList<>();
        final List<Map<String, Object>> plain = new ArrayList<>();
        if (OptionalBlock.isSet(lookup.apply("hasExampleOperation")) && example instanceof CodegenOperation op
                && group instanceof Map) {
            final Map<String, Object> call = Map.of(
                    "group", String.valueOf(((Map<?, ?>) group).get("clientPropertyName")),
                    "operationId", String.valueOf(op.operationId),
                    "vendorExtensions", op.vendorExtensions);
            (op.returnType == null ? plain : returning).add(call);
        }
        final List<Map<String, Object>> calls = new ArrayList<>(returning);
        calls.addAll(plain);
        out.put("csExampleCalls", calls);
        out.put("csReturningExamples", returning);
        out.put("csVoidExamples", plain);
    }

    private List<Object> apiGroups() {
        final List<Object> out = new ArrayList<>();
        final Object apiInfo = lookup.apply("apiInfo");
        if (apiInfo instanceof Map) {
            for (final Object api : rows(((Map<?, ?>) apiInfo).get("apis"))) {
                final Object operations = ((Map<?, ?>) api).get("operations");
                if (operations != null) {
                    out.add(operations);
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> clientSchemes() {
        final List<?> schemes = rows(lookup.apply("clientSchemes"));
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < schemes.size(); i++) {
            final Map<String, Object> row = new HashMap<>((Map<String, Object>) schemes.get(i));
            row.put("separatorText", i < schemes.size() - 1 ? "," : "");
            out.add(row);
        }
        return out;
    }

    private List<CodegenModel> models() {
        final List<CodegenModel> out = new ArrayList<>();
        for (final Object entry : rows(lookup.apply("models"))) {
            out.add(((ModelMap) entry).getModel());
        }
        return out;
    }

    /** What the serializer context names, and how each model is built when it is decoded. */
    private void putJsonTypes(Map<String, Object> out) {
        final Map<String, CodegenModel> byName = new LinkedHashMap<>();
        models().stream().filter(model -> model.vendorExtensions.get("decided") instanceof DecidedModel)
                .forEach(model -> byName.put(model.classname, model));
        final CSharpJsonTypes types = new CSharpJsonTypes(String.valueOf(lookup.apply("packageName")),
                String.valueOf(lookup.apply("secretTypeName")), byName.keySet(),
                name -> Objects.requireNonNull(byName.get(name)).isEnum);
        final List<CSharpJsonShape> shapes = new ArrayList<>();
        for (final CodegenModel model : byName.values()) {
            final Map<String, String> nested = CSharpJsonShape.nestedEnums(model, byName::get);
            types.add(model.classname, Map.of());
            nested.keySet().forEach(name -> types.add(name + "?", nested));
            for (final DecidedModel.Variant variant : ((DecidedModel) Objects.requireNonNull(
                    model.vendorExtensions.get("decided"))).variants()) {
                types.add(variant.typeText(), nested);
            }
            final CSharpJsonShape shape = CSharpJsonShape.of(model, byName::get, types, literal);
            if (shape != null) {
                shapes.add(shape);
            }
        }
        for (final Object group : apiGroups()) {
            for (final Object entry : rows(((Map<?, ?>) group).get("operation"))) {
                operationTypes((CodegenOperation) entry).forEach(type -> types.add(type, Map.of()));
            }
        }
        for (final Object entry : rows(lookup.apply("tupleTypes"))) {
            types.add(((DecidedTuple) entry).typeText(), Map.of());
        }
        out.put("csJsonTypes", types.entries());
        out.put("csJsonLists", types.listItems());
        out.put("csJsonMaps", types.mapValues());
        out.put("csJsonSets", types.setItems());
        out.put("csJsonPatchValues", types.patchValues());
        out.put("csJsonShapes", shapes);
    }

    /** The types an operation sends or reads: its parameters, its result and each response schema. */
    private static List<String> operationTypes(CodegenOperation op) {
        final List<String> out = new ArrayList<>();
        op.allParams.forEach(param -> out.add(param.dataType));
        op.bodyParams.forEach(param -> out.add(param.dataType));
        op.responses.forEach(response -> out.add(response.dataType));
        out.add(op.returnType);
        for (final Object entry : rows(decided(op).callSuccessResponses())) {
            out.add(Objects.toString(((Map<?, ?>) entry).get("returnType"), null));
        }
        out.removeIf(Objects::isNull);
        return out;
    }

    private void putPackage(Map<String, Object> out) {
        final Object appName = lookup.apply("appName");
        final boolean titled = OptionalBlock.isSet(appName);
        out.put("csTitleJson", titled ? lookup.apply("appNameJson") : lookup.apply("packageName"));
        out.put("csTitleMarkdown", titled ? lookup.apply("appNameMarkdown") : lookup.apply("packageName"));
        out.put("csLicenseXml", licenseXml());
        out.put("csAuthors", when("authors"));
        out.put("csManifestAuthors", authors());
        out.put("csHomepages", when("homepageUrl"));
        out.put("csRepositories", when("repositoryUrl"));
        out.put("csGitHubRepositories", when("repositoryIsGitHub"));
    }

    /**
     * The authors line of the project file as one row, or none. The authors option names them; with no
     * option the contact of the specification names the author, as in java, kotlin and ruby.
     */
    private List<Map<String, Object>> authors() {
        final Object given = lookup.apply("authors");
        final Object named = OptionalBlock.isSet(given) ? given : lookup.apply("infoContactName");
        return OptionalBlock.isSet(named)
                ? List.of(Map.of("authorsXml", DocText.Escape.XML.apply(String.valueOf(named))))
                : List.of();
    }

    /** The license line of the project file: the SPDX expression, or the license file when there is none. */
    private String licenseXml() {
        if (OptionalBlock.isSet(lookup.apply("licenseIsSpdx"))) {
            return "<PackageLicenseExpression>" + Objects.toString(lookup.apply("licenseId"), "")
                    + "</PackageLicenseExpression>";
        }
        return "<PackageLicenseFile>LICENSE</PackageLicenseFile>";
    }

    private List<String> literals(@Nullable Object value) {
        return OptionalBlock.isSet(value) ? List.of(literal.apply(String.valueOf(value))) : List.of();
    }

    /** The description argument of a server or variable: its literal in quotes, or null when it has none. */
    private String descriptionArgument(@Nullable Object description) {
        final List<String> literals = literals(description);
        return literals.isEmpty() ? "null" : "\"" + literals.getFirst() + "\"";
    }

    private void putServers(Map<String, Object> out) {
        final List<Map<String, Object>> servers = new ArrayList<>();
        for (final Object entry : rows(lookup.apply("serverConfigs"))) {
            final Map<?, ?> server = (Map<?, ?>) entry;
            final Map<String, Object> row = new HashMap<>();
            final Object url = server.get("serverUrl");
            final Object description = server.get("serverDescription");
            row.put("serverIndex", server.get("serverIndex"));
            row.put("separator", servers.isEmpty() ? "" : ", ");
            row.put("urlTexts", List.of(CSharpXmlText.of(url)));
            row.put("descriptionTexts", CSharpXmlText.ifPresent(description));
            row.put("urlLiteral", literal.apply(url == null ? "" : String.valueOf(url)));
            row.put("descriptionArgument", descriptionArgument(description));
            row.put("names", literals(server.get("serverName")));
            final boolean variables = OptionalBlock.isSet(server.get("hasVariables"));
            row.put("plains", OptionalBlock.when(!variables));
            row.put("templated", OptionalBlock.when(variables));
            final List<Map<String, Object>> declared = new ArrayList<>();
            for (final Object item : rows(server.get("serverVariables"))) {
                final Map<?, ?> variable = (Map<?, ?>) item;
                final Map<String, Object> printed = new HashMap<>();
                printed.put("nameLiteral", literal.apply(String.valueOf(variable.get("varName"))));
                final Object value = variable.get("varDefault");
                printed.put("defaultLiteral", literal.apply(value == null ? "" : String.valueOf(value)));
                printed.put("descriptionArgument", descriptionArgument(variable.get("varDescription")));
                printed.put("varEnumValuesLiteral", variable.get("varEnumValuesLiteral"));
                declared.add(printed);
            }
            row.put("serverVariables", declared);
            servers.add(row);
        }
        out.put("csServers", servers);
    }

    private List<Map<String, Object>> tupleTypes() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object entry : rows(lookup.apply("tupleTypes"))) {
            final DecidedTuple tuple = (DecidedTuple) entry;
            final List<Map<String, Object>> names = new ArrayList<>();
            final List<String> samples = new ArrayList<>();
            tuple.items().forEach(item -> {
                names.add(Map.of("separator", names.isEmpty() ? "" : ", ", "number", item.number()));
                samples.add(item.sample());
            });
            final Map<String, Object> row = new HashMap<>();
            row.put("typeName", tuple.typeName());
            row.put("typeText", tuple.typeText());
            row.put("arity", tuple.arity());
            row.put("items", tuple.items());
            final List<Map<String, Object>> printed = List.of(Map.of(
                    "names", names, "samples", String.join(", ", samples)));
            row.put("singles", tuple.single() ? printed : List.of());
            row.put("multiples", tuple.single() ? List.of() : printed);
            out.add(row);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private void completeConstraints() {
        for (final Object model : rows(lookup.apply("constraintModels"))) {
            for (final Object entry : rows(((CodegenModel) model).vendorExtensions.get("constraintProps"))) {
                final Map<String, Object> view = (Map<String, Object>) entry;
                view.put("csNested", OptionalBlock.when(OptionalBlock.isSet(view.get("hasNestedModel"))));
                view.put("csNestedItems", OptionalBlock.when(OptionalBlock.isSet(view.get("hasNestedItemsModel"))));
                for (final Object check : rows(view.get("checks"))) {
                    final Map<String, Object> row = (Map<String, Object>) check;
                    row.put("csMessageLiteral", literal.apply(String.valueOf(row.get("message"))));
                }
            }
        }
    }

    /** Decides what the template of an error class of a declared error schema prints. */
    static void completeErrorSchema(Map<String, Object> schema) {
        final List<String> statuses = new ArrayList<>();
        rows(schema.get("statuses")).forEach(status -> statuses.add(String.valueOf(status)));
        schema.put("csStatuses", String.join(", ", statuses));
        schema.put("csFamilies", OptionalBlock.when(OptionalBlock.isSet(schema.get("parentIsFamily"))));
        schema.put("csBaseStatusArgs", OptionalBlock.isSet(schema.get("parentIsFamily")) ? "statusCode, " : "");
    }

    /**
     * Decides what the template of a per-scheme authenticator prints. A credential is typed by the
     * URI spelling of the run when its field is a URI, else as a string.
     *
     * @param context the authenticator's context, whose credential parameters are completed in place
     * @param uriSpelling the spelling the run prints for the built-in URI type
     */
    @SuppressWarnings("unchecked")
    static void completeScheme(Map<String, Object> context, String uriSpelling) {
        context.put("csDeprecations", OptionalBlock.when(OptionalBlock.isSet(context.get("schemeDeprecated"))));
        context.put("csRevocationUrls", OptionalBlock.when(OptionalBlock.isSet(context.get("hasRevocationUrl"))));
        context.put("csMetadataUrls", OptionalBlock.when(OptionalBlock.isSet(context.get("hasOAuth2MetadataUrl"))));
        context.put("csBearers", OptionalBlock.when(OptionalBlock.isSet(context.get("isBearer"))));
        for (final Object entry : rows(Objects.requireNonNull(context.get("credentialParams")))) {
            final Map<String, Object> param = (Map<String, Object>) entry;
            param.put("credentialType", OptionalBlock.isSet(param.get("isUri")) ? uriSpelling : "string");
        }
    }
}

package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;

/**
 * Decides what the Dart templates of the supporting files print. The templates are logicless, so each
 * choice becomes a value or a list of no items or one item, under a key that starts with {@code dart}.
 */
public final class DartSupportViews {

    /** The integers a double holds exactly have at most this many bits. */
    private static final int EXACT_DOUBLE_BITS = 53;

    /** The comparison that holds when the one that names the violation does not. */
    private static final Map<String, String> HOLDS = Map.of("<", ">=", ">", "<=", "<=", ">", ">=", "<");

    private DartSupportViews() {
    }


    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static Map<?, ?> map(Object value) {
        return (Map<?, ?>) value;
    }

    private static String text(@Nullable Object value) {
        return Objects.toString(value, "");
    }

    /**
     * Adds the keys of the supporting files to their template data.
     *
     * @param data the supporting file data, with its decided client view
     * @param docs the doc comment rules of the language
     * @param doubleQuoted how a value is escaped inside a double-quoted YAML scalar
     * @param singleLine how a description is folded onto one line of Markdown
     */
    public static void decide(Map<String, Object> data, DocText docs, UnaryOperator<String> doubleQuoted,
            UnaryOperator<String> singleLine) {
        final DecidedClient client = (DecidedClient) Objects.requireNonNull(data.get("decided"));
        data.put("dartDigest", OptionalBlock.when(OptionalBlock.isSet(client.clientHasDigestAuth())));
        data.put("dartApiKeyHeaderTests", OptionalBlock.isSet(client.clientHasApiKeyHeaderNames())
                ? List.of(Map.of("headers", list(client.clientApiKeyHeaderNames())))
                : List.of());
        final List<?> errors = OptionalBlock.isSet(client.clientHasErrorSchemas()) ? list(client.clientErrorSchemas()) : List.of();
        data.put("dartFirstErrorSchemas", errors.isEmpty() ? List.of() : List.of(errors.getFirst()));
        data.put("dartFirstApiGroups", firstApiGroups(data.get("apiInfo")));
        pubspec(data, doubleQuoted);
        data.put("dartServers", servers(client.clientServerConfigs(), docs));
        example(data, client);
        barrel(data, client, docs);
        client(data, client);
        constraints(data, client);
        tests(data, client);
        readme(data, client, singleLine);
    }

    static void readme(Map<String, Object> data, DecidedClient client, UnaryOperator<String> singleLine) {
        data.put("dartInfoBlocks", OptionalBlock.when(OptionalBlock.isSet(client.clientHasInfoBlock())));
        for (final String key : List.of("appSummary", "infoContactName", "infoContactEmail", "infoContactUrl",
                "infoTermsOfService", "homepageUrl", "repositoryUrl", "documentationUrl", "issueTrackerUrl")) {
            final Object value = data.get(key);
            data.put("dartReadme" + Character.toUpperCase(key.charAt(0)) + key.substring(1),
                    OptionalBlock.isSet(value) ? List.of(text(value)) : List.of());
        }
        data.put("dartReadmeRepositoryGaps", OptionalBlock.when(!OptionalBlock.isSet(data.get("homepageUrl"))));
        final Object license = data.get("licenseName");
        final Object licenseUrl = data.get("licenseUrl");
        data.put("dartReadmeLicenses", OptionalBlock.isSet(license)
                ? List.of(Map.of(
                        "name", text(license),
                        "urls", OptionalBlock.isSet(licenseUrl) ? List.of(text(licenseUrl)) : List.of()))
                : List.of());
        data.put("dartAnyOAuth2", OptionalBlock.when(OptionalBlock.isSet(client.clientHasAnyOAuth2())));
        data.put("dartServerSections", OptionalBlock.when(OptionalBlock.isSet(client.clientHasServers())));
        data.put("dartBinaryStreams", streamCall(client.clientHasBinaryStreamOperation(),
                client.clientBinaryStreamOperation(), client.clientBinaryStreamGroup()));
        data.put("dartJsonLinesStreams", streamCall(client.clientHasJsonLinesStreamOperation(),
                client.clientJsonLinesStreamOperation(), client.clientJsonLinesStreamGroup()));
        data.put("dartSseStreams", streamCall(client.clientHasSseStreamOperation(),
                client.clientSseStreamOperation(), client.clientSseStreamGroup()));
        data.put("dartPagedCalls", streamCall(data.get("hasPagedOperation"),
                client.clientPagedOperation(), client.clientPagedGroup()));
        data.put("dartScopeRows", scopeRows(list(data.get("dartApis"))));
        data.put("dartSchemeDescriptions", OptionalBlock.isSet(client.clientHasSecuritySchemeDescriptions())
                ? List.of(Map.of(
                        "schemes", schemeDescriptions(client.clientSecuritySchemeDescriptions(), singleLine)))
                : List.of());
        data.put("dartFirstCalls", firstCall(list(data.get("dartApis"))));
        final List<?> models = list(data.get("models"));
        data.put("dartFirstModels", models.isEmpty() || map(models.getFirst()).get("model") == null
                ? List.of()
                : List.of(DartOperationView.field(Objects.requireNonNull(map(models.getFirst()).get("model")), "classname")));
    }

    private static List<Map<String, String>> schemeDescriptions(
            @Nullable Object rows, UnaryOperator<String> singleLine) {
        final List<Map<String, String>> out = new ArrayList<>();
        for (final Object row : list(rows)) {
            out.add(Map.of(
                    "schemeId", DartOperationView.field(row, "schemeId"),
                    "text", singleLine.apply(DartOperationView.field(row, "description"))));
        }
        return out;
    }

    static List<Map<String, Object>> scopeRows(List<?> apis) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object api : apis) {
            final Object operations = map(api).get("operations");
            if (operations == null) {
                continue;
            }
            for (final Object declared : list(map(operations).get("operation"))) {
                final CodegenOperation op = (CodegenOperation) declared;
                final DecidedOperationView decided = (DecidedOperationView) Objects.requireNonNull(
                        op.vendorExtensions.get("decided"));
                final boolean scoped = OptionalBlock.isSet(decided.opHasScopeSummary());
                final Object deco = op.vendorExtensions.get("op");
                out.add(Map.of(
                        "operationId", text(op.operationId),
                        "httpMethod", text(op.httpMethod),
                        "path", text(op.path),
                        "scopeText", scopeText(scoped, deco)));
            }
        }
        return out;
    }

    /** The scopes an operation's row names: its scope summary, empty when it has none, or none when it is unscoped. */
    static String scopeText(boolean scoped, @Nullable Object deco) {
        if (!scoped) {
            return "none";
        }
        return deco instanceof Map ? text(map(deco).get("scopeSummary")) : "";
    }

    static List<Map<String, Object>> streamCall(
            @Nullable Object offered, @Nullable Object operation, @Nullable Object group) {
        if (!OptionalBlock.isSet(offered) || !(operation instanceof CodegenOperation op)) {
            return List.of();
        }
        final DecidedOperationView decided = (DecidedOperationView) Objects.requireNonNull(
                op.vendorExtensions.get("decided"));
        final Object deco = op.vendorExtensions.get("op");
        final Map<?, ?> names = deco instanceof Map ? map(deco) : Map.of();
        final Map<String, Object> call = argumentLists(list(decided.opSignatureArgsNoServer()));
        call.put("operationId", text(op.operationId));
        call.put("property", group == null ? "" : DartOperationView.field(group, "clientPropertyName"));
        call.put("streamMethodName", text(names.get("streamMethodName")));
        call.put("pagesMethodName", text(names.get("pagesMethodName")));
        return List.of(call);
    }

    private static Map<String, Object> argumentLists(List<?> arguments) {
        final List<String> parameters = new ArrayList<>();
        final List<Map<String, String>> names = new ArrayList<>();
        for (final Object declared : arguments) {
            final Map<?, ?> argument = map(declared);
            parameters.add(text(((DecidedArgumentSlot) Objects.requireNonNull(argument.get("decidedSlot")))
                    .slotText().get("parameter")));
            names.add(Map.of("separator", names.isEmpty() ? "" : ", ", "name", text(argument.get("paramName"))));
        }
        final Map<String, Object> out = new HashMap<>();
        out.put("parameters", parameters);
        out.put("names", names);
        return out;
    }

    static List<Map<String, Object>> firstCall(List<?> apis) {
        if (apis.isEmpty()) {
            return List.of();
        }
        final Map<?, ?> api = map(apis.getFirst());
        final Object operations = api.get("operations");
        if (operations == null) {
            return List.of();
        }
        final List<?> declared = list(map(operations).get("operation"));
        if (declared.isEmpty()) {
            return List.of();
        }
        final CodegenOperation op = (CodegenOperation) declared.getFirst();
        final DecidedOperationView decided = (DecidedOperationView) Objects.requireNonNull(
                op.vendorExtensions.get("decided"));
        final Map<String, Object> call = argumentLists(list(decided.opSignatureArgs()));
        call.put("operationId", text(op.operationId));
        final Object own = map(operations).get("clientPropertyName");
        call.put("property", text(own == null ? api.get("clientPropertyName") : own));
        return List.of(call);
    }

    static void barrel(Map<String, Object> data, DecidedClient client, DocText docs) {
        final Object name = data.get("appName");
        data.put("dartLibraryName", OptionalBlock.isSet(name) ? docs.comment(text(name)) : "");
        final Object prose = data.get("appDescriptionProse");
        data.put("dartLibraryProse", OptionalBlock.isSet(prose) ? DartOperationView.doc(prose) : "");
        final Object apiInfo = data.get("apiInfo");
        data.put("dartApis", apiInfo instanceof Map ? list(map(apiInfo).get("apis")) : List.of());
        data.put("dartErrorSchemas", list(client.clientErrorSchemas()));
        data.put("dartApiKeyAuth", OptionalBlock.when(OptionalBlock.isSet(client.clientHasApiKeyAuth())));
        data.put("dartBasicAuth", OptionalBlock.when(OptionalBlock.isSet(client.clientHasBasicAuth())));
        data.put("dartClientAuthMethod", OptionalBlock.when(OptionalBlock.isSet(data.get("hasClientAuthMethod"))));
        data.put("dartAuthorizationCode", OptionalBlock.when(OptionalBlock.isSet(client.clientHasOAuth2AuthorizationCode())));
        data.put("dartClientCredentials", OptionalBlock.when(OptionalBlock.isSet(client.clientHasOAuth2ClientCredentials())));
        data.put("dartDeviceFlow", OptionalBlock.when(OptionalBlock.isSet(client.clientHasOAuth2DeviceAuthorization())));
        data.put("dartImplicit", OptionalBlock.when(OptionalBlock.isSet(client.clientHasOAuth2Implicit())));
        data.put("dartPassword", OptionalBlock.when(OptionalBlock.isSet(client.clientHasOAuth2Password())));
        data.put("dartTokenManager", OptionalBlock.when(OptionalBlock.isSet(data.get("hasOAuth2TokenManager"))));
        data.put("dartOpenId", OptionalBlock.when(OptionalBlock.isSet(client.clientHasOpenIdConnect())));
    }

    static void client(Map<String, Object> data, DecidedClient client) {
        final List<?> apis = list(data.get("dartApis"));
        final List<Map<String, Object>> groups = new ArrayList<>();
        for (int i = 0; i < apis.size(); i++) {
            final Map<?, ?> api = map(apis.get(i));
            final Object operations = api.get("operations");
            if (operations == null) {
                continue;
            }
            final Map<String, Object> row = new HashMap<>();
            for (final String key : List.of("classname", "apiInterfaceName", "classFilename", "clientPropertyName")) {
                final Object own = map(operations).get(key);
                row.put(key, text(own == null ? api.get(key) : own));
            }
            row.put("calls", groupCalls(map(operations).get("operation")));
            row.put("terminator", groupTerminator(i, apis.size()));
            groups.add(row);
        }
        data.put("dartApiGroups", groups);
        data.put("dartFirstClientGroups", groups.isEmpty() ? List.of() : List.of(groups.getFirst()));
        final List<?> schemes = list(client.clientClientSchemes());
        data.put("dartSchemes", schemes);
        final String listed = schemeNames(schemes);
        data.put("dartSchemeNotesParen", listed.isEmpty() ? "" : " (" + listed + ")");
        data.put("dartSchemeNotesColon", listed.isEmpty() ? "" : ": " + listed);
        data.put("dartFirstSchemes", schemes.isEmpty() ? List.of() : List.of(schemes.getFirst()));
        data.put("dartTokenPrefix", text(data.get("packageName")).toUpperCase(Locale.ROOT));
    }

    /**
     * The text that follows an API group in the client's constructor: a comma before the next group, a
     * semicolon after the last group that has a place in the list, and nothing otherwise.
     */
    static String groupTerminator(int index, int count) {
        if (index < count - 1) {
            return ",";
        }
        return index == count - 1 ? ";" : "";
    }

    /** The security schemes named as a list of backticked parameter names, empty when there are none. */
    static String schemeNames(List<?> schemes) {
        if (schemes.isEmpty()) {
            return "";
        }
        final List<String> names = new ArrayList<>();
        for (final Object scheme : schemes) {
            names.add(text(DartOperationView.field(scheme, "paramName")));
        }
        return "`" + String.join("`, `", names) + "`";
    }

    static List<Map<String, Object>> groupCalls(@Nullable Object operations) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object declared : list(operations)) {
            final CodegenOperation op = (CodegenOperation) declared;
            final DecidedOperationView decided = (DecidedOperationView) Objects.requireNonNull(
                    op.vendorExtensions.get("decided"));
            final boolean streamOnly = OptionalBlock.isSet(decided.opStreamOnly());
            final Object deco = op.vendorExtensions.get("op");
            final Map<?, ?> names = deco instanceof Map ? map(deco) : Map.of();
            final List<String> others = new ArrayList<>();
            if (streamOnly) {
                others.add(text(names.get("streamMethodName")));
            }
            others.add(text(names.get("asRequestName")));
            if (OptionalBlock.isSet(decided.opHasStreamingResponse())) {
                others.add(text(names.get("streamingResponseName")));
            }
            out.add(Map.of(
                    "operationId", text(op.operationId),
                    "streamMethods", others,
                    "plainMethods", streamOnly ? List.of() : List.of(text(names.get("httpInfoName")))));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static void constraints(Map<String, Object> data, DecidedClient client) {
        final boolean constrained = OptionalBlock.isSet(client.clientHasConstraintModels());
        data.put("dartConstraints", OptionalBlock.when(constrained));
        data.put("dartNoConstraints", OptionalBlock.when(!constrained));
        for (final String key : List.of("dartConstraintHasPattern", "dartConstraintHasMultipleOf",
                "dartConstraintHasMinSize", "dartConstraintHasMaxSize", "dartConstraintHasDecimal")) {
            data.put(key, OptionalBlock.when(OptionalBlock.isSet(data.get(key))));
        }
        final List<?> models = list(client.clientConstraintModels());
        data.put("dartConstraintModels", models);
        for (final Object model : models) {
            final Object properties = ((CodegenModel) model).vendorExtensions.get("constraintProps");
            for (final Object declared : list(properties)) {
                final Map<String, Object> property = (Map<String, Object>) declared;
                final boolean strict = OptionalBlock.isSet(property.get("strict"));
                property.put("dartStrict", OptionalBlock.when(strict));
                property.put("dartLoose", OptionalBlock.when(!strict));
                property.put("dartNestedModels", OptionalBlock.when(OptionalBlock.isSet(property.get("hasNestedModel"))));
                property.put("dartNestedItems", OptionalBlock.when(OptionalBlock.isSet(property.get("hasNestedItemsModel"))));
                for (final Object check : list(property.get("checks"))) {
                    constraintCheck((Map<String, Object>) check, OptionalBlock.isSet(property.get("decimalNumber")));
                }
            }
        }
    }

    /** Sorts one check of a property into the one list that prints its condition. */
    static void constraintCheck(Map<String, Object> check, boolean decimal) {
        check.put("messageLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(check.get("message"))));
        check.put("patternLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(check.get("pattern"))));
        final boolean pattern = check.containsKey("isPattern");
        final boolean multiple = !pattern && check.containsKey("isMultipleOf");
        check.put("dartPatterns", OptionalBlock.when(pattern));
        check.put("dartMultiples", OptionalBlock.when(multiple));
        check.put("dartShorterText", OptionalBlock.when(check.containsKey("isMinLength")));
        check.put("dartLongerText", OptionalBlock.when(check.containsKey("isMaxLength")));
        check.put("dartShorterSize", OptionalBlock.when(
                check.containsKey("isMinItems") || check.containsKey("isMinProperties")));
        check.put("dartLongerSize", OptionalBlock.when(
                check.containsKey("isMaxItems") || check.containsKey("isMaxProperties")));
        final String operator = comparison(check);
        if (operator.isEmpty() && !pattern && !multiple && List.of(
                "isMinLength", "isMaxLength", "isMinItems", "isMaxItems", "isMinProperties", "isMaxProperties")
                .stream().noneMatch(check::containsKey)) {
            throw new IllegalStateException("No Dart condition for the validation keyword " + check.keySet());
        }
        final List<Map<String, String>> bound = operator.isEmpty() ? List.of() : List.of(Map.of("operator", operator));
        check.put("dartDecimalBounds", decimal ? bound : List.of());
        check.put("dartNumberBounds", decimal || operator.isEmpty()
                ? List.of()
                : List.of(Map.of("condition", violation(operator, check))));
    }

    /**
     * The condition under which a number breaks its bound. A bound of an integer that a double cannot hold is
     * compared exactly, through a text because dart2js refuses such a literal. A bound of any other number is
     * stated as what must hold, because every comparison with NaN is false.
     */
    private static String violation(String operator, Map<String, Object> check) {
        final String integerLimit = text(check.get("integerLimit"));
        if (integerLimit.isEmpty()) {
            return "!(field " + HOLDS.get(operator) + " " + text(check.get("comparableLimit")) + ")";
        }
        return new BigInteger(integerLimit).abs().bitLength() > EXACT_DOUBLE_BITS
                ? "BigInt.from(field) " + operator + " BigInt.parse('" + integerLimit + "')"
                : "field " + operator + " " + text(check.get("comparableLimit"));
    }

    private static String comparison(Map<String, Object> check) {
        if (check.containsKey("isMinimum")) {
            return "<";
        }
        if (check.containsKey("isMaximum")) {
            return ">";
        }
        if (check.containsKey("isExclusiveMinimum")) {
            return "<=";
        }
        return check.containsKey("isExclusiveMaximum") ? ">=" : "";
    }

    static void tests(Map<String, Object> data, DecidedClient client) {
        roundTrips(data, client.clientRoundTripModels());
        data.put("dartCredentialTests", OptionalBlock.when(OptionalBlock.isSet(data.get("hasCredentialEnvVars"))));
        final List<Object> named = new ArrayList<>();
        for (final Object scheme : list(data.get("credentialSchemes"))) {
            if (OptionalBlock.isSet(map(scheme).get("hasAuthSchemeTest"))) {
                named.add(scheme);
            }
        }
        data.put("dartAuthSchemeTests", named);
        final Object authors = data.get("authors");
        data.put("dartAuthors", authors instanceof List ? authors
                : OptionalBlock.isSet(authors) ? List.of(text(authors)) : List.of());
    }

    static List<Object> firstApiGroups(@Nullable Object apiInfo) {
        if (!(apiInfo instanceof Map)) {
            return List.of();
        }
        final List<?> apis = list(map(apiInfo).get("apis"));
        if (apis.isEmpty()) {
            return List.of();
        }
        final Object operations = map(apis.getFirst()).get("operations");
        return operations == null ? List.of() : List.of(operations);
    }

    static void pubspec(Map<String, Object> data, UnaryOperator<String> doubleQuoted) {
        final boolean spdx = OptionalBlock.isSet(data.get("licenseIsSpdx"));
        data.put("dartSpdxLicense", OptionalBlock.when(spdx));
        data.put("dartOtherLicense", OptionalBlock.when(!spdx));
        for (final String key : List.of("homepageUrl", "repositoryUrl", "issueTrackerUrl", "documentationUrl")) {
            final Object value = data.get(key);
            data.put("dart" + Character.toUpperCase(key.charAt(0)) + key.substring(1),
                    OptionalBlock.isSet(value) ? List.of(doubleQuoted.apply(text(value))) : List.of());
        }
    }

    static List<Map<String, Object>> servers(@Nullable Object configs, DocText docs) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object config : list(configs)) {
            final Map<?, ?> server = map(config);
            final Map<String, Object> row = new HashMap<>();
            final Object description = server.get("serverDescription");
            row.put("index", text(server.get("serverIndex")));
            row.put("url", text(server.get("serverUrl")));
            row.put("docs", OptionalBlock.isSet(description) ? List.of(docs.comment(text(description))) : List.of());
            row.put("urlLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(server.get("serverUrl"))));
            row.put("descriptionLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(description)));
            row.put("nameLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(server.get("serverName"))));
            final boolean hasVariables = OptionalBlock.isSet(server.get("hasVariables"));
            row.put("noVariablesLiteral", hasVariables ? "" : "{}");
            row.put("variableBlocks", hasVariables
                    ? List.of(Map.of("variables", serverVariables(server.get("serverVariables"))))
                    : List.of());
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> serverVariables(@Nullable Object variables) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object declared : list(variables)) {
            final Map<?, ?> variable = map(declared);
            final Map<String, Object> row = new HashMap<>();
            row.put("nameLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(variable.get("varName"))));
            row.put("defaultLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(variable.get("varDefault"))));
            row.put("descriptionLiteral", DartModelDescriptor.DESCRIPTOR.stringBody(text(variable.get("varDescription"))));
            final List<Map<String, String>> values = new ArrayList<>();
            if (OptionalBlock.isSet(variable.get("hasEnumValues"))) {
                final List<?> declaredValues = list(variable.get("varEnumValues"));
                for (int i = 0; i < declaredValues.size(); i++) {
                    values.add(Map.of(
                            "literal", DartModelDescriptor.DESCRIPTOR.stringBody(text(declaredValues.get(i))),
                            "separator", i == declaredValues.size() - 1 ? "" : ", "));
                }
            }
            row.put("values", values);
            out.add(row);
        }
        return out;
    }

    static void example(Map<String, Object> data, DecidedClient client) {
        final Object operation = client.clientExampleOperation();
        final boolean shown = OptionalBlock.isSet(client.clientHasExampleOperation()) && operation instanceof CodegenOperation;
        data.put("dartNoExample", OptionalBlock.when(!OptionalBlock.isSet(client.clientHasExampleOperation())));
        data.put("dartExampleCalls", shown
                ? List.of(exampleCall((CodegenOperation) Objects.requireNonNull(operation),
                        client.clientExampleOperationGroup()))
                : List.of());
    }

    static Map<String, Object> exampleCall(CodegenOperation op, @Nullable Object group) {
        final Map<String, Object> call = new HashMap<>();
        call.put("operationId", op.operationId);
        call.put("property", group == null ? "" : DartOperationView.field(group, "clientPropertyName"));
        final DecidedOperationView decided = (DecidedOperationView) Objects.requireNonNull(
                op.vendorExtensions.get("decided"));
        final boolean returns = OptionalBlock.isSet(decided.opReturns());
        call.put("returning", OptionalBlock.when(returns));
        call.put("silent", OptionalBlock.when(!returns));
        final List<?> arguments = list(decided.opSignatureArgs());
        final List<String> nulls = new ArrayList<>();
        final List<Map<String, Object>> withOptions = new ArrayList<>();
        for (int i = 0; i < arguments.size(); i++) {
            final Map<?, ?> argument = map(arguments.get(i));
            nulls.add(i == arguments.size() - 1 ? "" : ", ");
            final boolean options = ((DecidedArgumentSlot) Objects.requireNonNull(argument.get("decidedSlot")))
                    .slotOptions();
            final Map<String, Object> row = new HashMap<>();
            row.put("placeholderLiteral", options ? "" : "null, ");
            row.put("optionsTypes", options ? List.of(text(argument.get("dataType"))) : List.of());
            withOptions.add(row);
        }
        call.put("nulls", nulls);
        call.put("arguments", withOptions);
        return call;
    }

    static void roundTrips(Map<String, Object> data, @Nullable Object rows) {
        final List<Map<String, Object>> tuples = new ArrayList<>();
        final List<String> models = new ArrayList<>();
        for (final Object declared : list(rows)) {
            final Map<?, ?> row = map(declared);
            final CodegenModel model = (CodegenModel) Objects.requireNonNull(row.get("model"));
            final Object named = row.get("classname");
            final String classname = text(named == null ? model.classname : named);
            if (!OptionalBlock.isSet(model.vendorExtensions.get("isTuple"))) {
                models.add(classname);
                continue;
            }
            final List<Map<String, Object>> samples = new ArrayList<>();
            for (int i = 0; i < model.vars.size(); i++) {
                samples.add(sample(model.vars.get(i), i == model.vars.size() - 1));
            }
            tuples.add(Map.of(
                    "classname", classname,
                    "codec", text(model.vendorExtensions.get("dartTupleCodec")),
                    "samples", samples));
        }
        data.put("dartTupleRoundTrips", tuples);
        data.put("dartModelRoundTrips", models);
    }

    static Map<String, Object> sample(CodegenProperty property, boolean last) {
        return Map.of(
                "literal", sampleLiteral(property),
                "separator", last ? "" : ", ");
    }

    /** The Dart literal a tuple round trip writes for one item, by the item's type (a decimal, an integer, a text or a boolean). */
    static String sampleLiteral(CodegenProperty property) {
        String literal = "";
        if (property.isDouble || property.isFloat || property.isNumber) {
            literal += "1.5";
        }
        if (property.isInteger || property.isLong) {
            literal += "2";
        }
        if (property.isString) {
            literal += "'sample'";
        }
        if (property.isBoolean) {
            literal += "true";
        }
        return literal;
    }

    /**
     * Adds the keys of the file of one declared error schema to its template data.
     *
     * @param context the template data of the file
     */
    public static void decideErrorSchema(Map<String, Object> context) {
        context.put("dartParentImports", OptionalBlock.isSet(context.get("parentIsApi"))
                ? List.of() : List.of(text(context.get("parentFilename"))));
        final List<?> statuses = list(context.get("statuses"));
        final List<Map<String, String>> rows = new ArrayList<>();
        for (int i = 0; i < statuses.size(); i++) {
            rows.add(Map.of("status", text(statuses.get(i)), "separator", i == statuses.size() - 1 ? "" : ", "));
        }
        context.put("dartStatuses", rows);
        final boolean family = OptionalBlock.isSet(context.get("parentIsFamily"));
        context.put("dartFamily", OptionalBlock.when(family));
        context.put("dartNotFamily", OptionalBlock.when(!family));
    }

    /**
     * Adds the keys of the file of one security scheme to its template data.
     *
     * @param context the template data of the file
     */
    public static void decideScheme(Map<String, Object> context) {
        context.put("dartDeprecations", OptionalBlock.when(OptionalBlock.isSet(context.get("schemeDeprecated"))));
        context.put("dartMetadataUrls", OptionalBlock.when(OptionalBlock.isSet(context.get("hasOAuth2MetadataUrl"))));
        final boolean revocation = OptionalBlock.isSet(context.get("hasRevocationUrl"));
        context.put("dartRevocation", OptionalBlock.when(revocation));
        context.put("dartPlainConstruction", OptionalBlock.when(!revocation));
    }
}

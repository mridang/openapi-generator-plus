package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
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

    private DartSupportViews() {
    }

    private static boolean present(@Nullable Object value) {
        return DartOperationView.present(value);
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
     */
    public static void decide(Map<String, Object> data, DocText docs, UnaryOperator<String> doubleQuoted) {
        final DecidedClient client = (DecidedClient) Objects.requireNonNull(data.get("decided"));
        data.put("dartDigest", OptionalBlock.when(present(client.clientHasDigestAuth())));
        data.put("dartApiKeyHeaderLines", apiKeyHeaderLines(client.clientApiKeyHeaderNames()));
        data.put("dartApiKeyHeaderTests", present(client.clientHasApiKeyHeaderNames())
                ? List.of(Map.of("headers", list(client.clientApiKeyHeaderNames())))
                : List.of());
        final List<?> errors = present(client.clientHasErrorSchemas()) ? list(client.clientErrorSchemas()) : List.of();
        data.put("dartFirstErrorSchemas", errors.isEmpty() ? List.of() : List.of(errors.get(0)));
        data.put("dartFirstApiGroups", firstApiGroups(data.get("apiInfo")));
        pubspec(data, doubleQuoted);
        data.put("dartServers", servers(client.clientServerConfigs(), docs));
        example(data, client);
        barrel(data, client, docs);
        client(data, client);
        constraints(data, client);
        tests(data, client);
    }

    static void barrel(Map<String, Object> data, DecidedClient client, DocText docs) {
        final Object name = data.get("appName");
        data.put("dartLibraryName", present(name) ? docs.comment(text(name)) : "");
        final Object prose = data.get("appDescriptionProse");
        data.put("dartLibraryDescription", present(prose) ? DartOperationView.doc(prose) : "");
        final Object apiInfo = data.get("apiInfo");
        data.put("dartApis", apiInfo instanceof Map ? list(map(apiInfo).get("apis")) : List.of());
        data.put("dartErrorSchemas", list(client.clientErrorSchemas()));
        data.put("dartApiKeyExports", OptionalBlock.when(present(client.clientHasApiKeyAuth())));
        data.put("dartBasicExports", OptionalBlock.when(present(client.clientHasBasicAuth())));
        data.put("dartClientAuthMethodExports", OptionalBlock.when(present(data.get("hasClientAuthMethod"))));
        data.put("dartAuthorizationCodeExports", OptionalBlock.when(present(client.clientHasOAuth2AuthorizationCode())));
        data.put("dartClientCredentialsExports", OptionalBlock.when(present(client.clientHasOAuth2ClientCredentials())));
        data.put("dartDeviceFlow", OptionalBlock.when(present(client.clientHasOAuth2DeviceAuthorization())));
        data.put("dartImplicitExports", OptionalBlock.when(present(client.clientHasOAuth2Implicit())));
        data.put("dartPasswordExports", OptionalBlock.when(present(client.clientHasOAuth2Password())));
        data.put("dartTokenManagerExports", OptionalBlock.when(present(data.get("hasOAuth2TokenManager"))));
        data.put("dartOpenIdExports", OptionalBlock.when(present(client.clientHasOpenIdConnect())));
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
            for (final String key : List.of("classname", "classFilename", "clientPropertyName")) {
                final Object own = map(operations).get(key);
                row.put(key, text(own == null ? api.get(key) : own));
            }
            row.put("calls", groupCalls(map(operations).get("operation")));
            row.put("continues", OptionalBlock.when(i < apis.size() - 1));
            row.put("ends", OptionalBlock.when(i == apis.size() - 1));
            groups.add(row);
        }
        data.put("dartApiGroups", groups);
        data.put("dartFirstClientGroups", groups.isEmpty() ? List.of() : List.of(groups.get(0)));
        final List<?> schemes = list(client.clientClientSchemes());
        data.put("dartSchemes", schemes);
        final List<Map<String, Object>> names = new ArrayList<>();
        for (int i = 0; i < schemes.size(); i++) {
            names.add(Map.of(
                    "paramName", DartOperationView.field(schemes.get(i), "paramName"),
                    "continues", OptionalBlock.when(i < schemes.size() - 1)));
        }
        data.put("dartSchemeNotes", names.isEmpty() ? List.of() : List.of(Map.of("names", names)));
        data.put("dartFirstSchemes", OptionalBlock.when(!schemes.isEmpty()));
        data.put("dartTokenPrefix", text(data.get("packageName")).toUpperCase(Locale.ROOT));
    }

    static List<Map<String, Object>> groupCalls(@Nullable Object operations) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object declared : list(operations)) {
            final CodegenOperation op = (CodegenOperation) declared;
            final DecidedOperationView decided = (DecidedOperationView) Objects.requireNonNull(
                    op.vendorExtensions.get("decided"));
            final boolean streamOnly = present(decided.opStreamOnly());
            final Object deco = op.vendorExtensions.get("op");
            final Map<?, ?> names = deco instanceof Map ? map(deco) : Map.of();
            out.add(Map.of(
                    "operationId", text(op.operationId),
                    "streamMethods", streamOnly ? List.of(text(names.get("streamMethodName"))) : List.of(),
                    "plainMethods", streamOnly ? List.of() : List.of(text(names.get("httpInfoName")))));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static void constraints(Map<String, Object> data, DecidedClient client) {
        final boolean constrained = present(client.clientHasConstraintModels());
        data.put("dartConstraints", OptionalBlock.when(constrained));
        data.put("dartNoConstraints", OptionalBlock.when(!constrained));
        for (final String key : List.of("dartConstraintHasPattern", "dartConstraintHasMultipleOf",
                "dartConstraintHasMinSize", "dartConstraintHasMaxSize", "dartConstraintHasDecimal")) {
            data.put(key, OptionalBlock.when(present(data.get(key))));
        }
        final List<?> models = list(client.clientConstraintModels());
        data.put("dartConstraintModels", models);
        for (final Object model : models) {
            final Object properties = ((CodegenModel) model).vendorExtensions.get("constraintProps");
            for (final Object declared : list(properties)) {
                final Map<String, Object> property = (Map<String, Object>) declared;
                final boolean strict = present(property.get("strict"));
                property.put("dartStrict", OptionalBlock.when(strict));
                property.put("dartLoose", OptionalBlock.when(!strict));
                property.put("dartNestedModels", OptionalBlock.when(present(property.get("hasNestedModel"))));
                property.put("dartNestedItems", OptionalBlock.when(present(property.get("hasNestedItemsModel"))));
                for (final Object check : list(property.get("checks"))) {
                    constraintCheck((Map<String, Object>) check, present(property.get("decimalNumber")));
                }
            }
        }
    }

    /** Sorts one check of a property into the one list that prints its condition. */
    static void constraintCheck(Map<String, Object> check, boolean decimal) {
        check.put("messageLiteral", BetterDartCodegen.escapeDartString(text(check.get("message"))));
        check.put("patternLiteral", BetterDartCodegen.escapeDartString(text(check.get("pattern"))));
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
        final List<Map<String, String>> bound = operator.isEmpty() ? List.of() : List.of(Map.of("operator", operator));
        check.put("dartDecimalBounds", decimal ? bound : List.of());
        check.put("dartNumberBounds", decimal ? List.of() : bound);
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
        data.put("dartCredentialTests", OptionalBlock.when(present(data.get("hasCredentialEnvVars"))));
        final List<Object> named = new ArrayList<>();
        for (final Object scheme : list(data.get("credentialSchemes"))) {
            if (present(map(scheme).get("hasAuthSchemeTest"))) {
                named.add(scheme);
            }
        }
        data.put("dartAuthSchemeTests", named);
        final Object authors = data.get("authors");
        data.put("dartAuthors", authors instanceof List ? authors
                : present(authors) ? List.of(text(authors)) : List.of());
    }

    static List<String> apiKeyHeaderLines(@Nullable Object names) {
        final List<String> out = new ArrayList<>();
        for (final Object row : list(names)) {
            final String name = DartOperationView.field(row, "nameLower");
            if (!name.isEmpty()) {
                out.add(BetterDartCodegen.escapeDartString(name));
            }
        }
        return out;
    }

    static List<Object> firstApiGroups(@Nullable Object apiInfo) {
        if (!(apiInfo instanceof Map)) {
            return List.of();
        }
        final List<?> apis = list(map(apiInfo).get("apis"));
        if (apis.isEmpty()) {
            return List.of();
        }
        final Object operations = map(apis.get(0)).get("operations");
        return operations == null ? List.of() : List.of(operations);
    }

    static void pubspec(Map<String, Object> data, UnaryOperator<String> doubleQuoted) {
        final boolean spdx = present(data.get("licenseIsSpdx"));
        data.put("dartSpdxLicense", OptionalBlock.when(spdx));
        data.put("dartOtherLicense", OptionalBlock.when(!spdx));
        final Object description = data.get("appDescription");
        data.put("dartDescriptions", present(description) ? List.of(text(description)) : List.of());
        data.put("dartDefaultDescriptions", present(description) ? List.of() : List.of(text(data.get("appName"))));
        for (final String key : List.of("homepageUrl", "repositoryUrl", "issueTrackerUrl", "documentationUrl")) {
            final Object value = data.get(key);
            data.put("dart" + Character.toUpperCase(key.charAt(0)) + key.substring(1),
                    present(value) ? List.of(doubleQuoted.apply(text(value))) : List.of());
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
            row.put("docs", present(description) ? List.of(docs.comment(text(description))) : List.of());
            row.put("urlLiteral", BetterDartCodegen.escapeDartString(text(server.get("serverUrl"))));
            row.put("descriptionLiteral", BetterDartCodegen.escapeDartString(text(description)));
            row.put("nameLiteral", BetterDartCodegen.escapeDartString(text(server.get("serverName"))));
            final boolean hasVariables = present(server.get("hasVariables"));
            row.put("noVariables", OptionalBlock.when(!hasVariables));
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
            row.put("nameLiteral", BetterDartCodegen.escapeDartString(text(variable.get("varName"))));
            row.put("defaultLiteral", BetterDartCodegen.escapeDartString(text(variable.get("varDefault"))));
            row.put("descriptionLiteral", BetterDartCodegen.escapeDartString(text(variable.get("varDescription"))));
            final List<Map<String, String>> values = new ArrayList<>();
            if (present(variable.get("hasEnumValues"))) {
                final List<?> declaredValues = list(variable.get("varEnumValues"));
                for (int i = 0; i < declaredValues.size(); i++) {
                    values.add(Map.of(
                            "literal", BetterDartCodegen.escapeDartString(text(declaredValues.get(i))),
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
        final boolean shown = present(client.clientHasExampleOperation()) && operation instanceof CodegenOperation;
        data.put("dartNoExample", OptionalBlock.when(!present(client.clientHasExampleOperation())));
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
        final boolean returns = present(decided.opReturns());
        call.put("returning", OptionalBlock.when(returns));
        call.put("silent", OptionalBlock.when(!returns));
        final List<?> arguments = list(decided.opSignatureArgs());
        final List<String> nulls = new ArrayList<>();
        final List<Map<String, Object>> withOptions = new ArrayList<>();
        for (int i = 0; i < arguments.size(); i++) {
            final Map<?, ?> argument = map(arguments.get(i));
            nulls.add(i == arguments.size() - 1 ? "null" : "null, ");
            final boolean options = ((DecidedArgumentSlot) Objects.requireNonNull(argument.get("decidedSlot")))
                    .slotOptions();
            final Map<String, Object> row = new HashMap<>();
            row.put("placeholders", OptionalBlock.when(!options));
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
            if (!present(model.vendorExtensions.get("isTuple"))) {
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
                "decimals", OptionalBlock.when(property.isDouble || property.isFloat || property.isNumber),
                "integers", OptionalBlock.when(property.isInteger || property.isLong),
                "texts", OptionalBlock.when(property.isString),
                "booleans", OptionalBlock.when(property.isBoolean),
                "separator", last ? "" : ", ");
    }

    /**
     * Adds the keys of the file of one declared error schema to its template data.
     *
     * @param context the template data of the file
     */
    public static void decideErrorSchema(Map<String, Object> context) {
        context.put("dartParentImports", present(context.get("parentIsApi"))
                ? List.of() : List.of(text(context.get("parentFilename"))));
        final List<?> statuses = list(context.get("statuses"));
        final List<Map<String, String>> rows = new ArrayList<>();
        for (int i = 0; i < statuses.size(); i++) {
            rows.add(Map.of("status", text(statuses.get(i)), "separator", i == statuses.size() - 1 ? "" : ", "));
        }
        context.put("dartStatuses", rows);
        final boolean family = present(context.get("parentIsFamily"));
        context.put("dartFamily", OptionalBlock.when(family));
        context.put("dartNotFamily", OptionalBlock.when(!family));
    }

    /**
     * Adds the keys of the file of one security scheme to its template data.
     *
     * @param context the template data of the file
     */
    public static void decideScheme(Map<String, Object> context) {
        context.put("dartDeprecations", OptionalBlock.when(present(context.get("schemeDeprecated"))));
        context.put("dartMetadataUrls", OptionalBlock.when(present(context.get("hasOAuth2MetadataUrl"))));
    }
}

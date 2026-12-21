package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * What the logicless Rust templates of the client-wide files loop over, as {@code rustClient}. A list of
 * booleans has one item when its text is printed and none otherwise.
 */
public final class RustClientView {

    private final Map<String, Object> data;
    private final DocText docText;
    private final UnaryOperator<String> quoted;

    RustClientView(Map<String, Object> data, DocText docText, UnaryOperator<String> quoted) {
        this.data = data;
        this.docText = docText;
        this.quoted = quoted;
    }

    @Nullable
    private Object decided(Function<DecidedClient, Object> read) {
        final Object decided = data.get("decided");
        return decided instanceof DecidedClient ? read.apply((DecidedClient) decided) : null;
    }









    /** The password grant declares the shared client auth method only without client credentials. */
    public boolean passwordOnly() {
        return OptionalBlock.isSet(decided(DecidedClient::clientHasOAuth2Password))
                && !OptionalBlock.isSet(decided(DecidedClient::clientHasOAuth2ClientCredentials));
    }






    public boolean noEnvironmentCredentials() {
        return !OptionalBlock.isSet(decided(DecidedClient::clientHasSecuritySchemeEnvVars));
    }



    /** The described security schemes, each with its description on one line. */
    public List<Map<String, Object>> schemeDescriptions() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object scheme : RustTexts.items(decided(DecidedClient::clientSecuritySchemeDescriptions))) {
            final Map<String, Object> row = RustTexts.copy(scheme);
            row.put("descriptionLine", docText.singleLine(RustTexts.text(row.get("description"))));
            rows.add(row);
        }
        return rows;
    }


    /** The server factories of the servers file, with their optional parts decided. */
    public List<Map<String, Object>> serverFactories() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object server : RustTexts.items(decided(DecidedClient::clientServerConfigs))) {
            final Map<String, Object> row = RustTexts.copy(server);
            final Object description = row.get("serverDescription");
            row.put("descriptions", OptionalBlock.of(
                    OptionalBlock.isSet(description) ? docText.comment(RustTexts.text(description)) : null));
            row.put("descriptionInString", RustTexts.inString(RustTexts.text(description)));
            final boolean variables = OptionalBlock.isSet(row.get("hasVariables"));
            row.put("withVariables", OptionalBlock.when(variables));
            row.put("withoutVariables", OptionalBlock.when(!variables));
            row.put("noVariablesLiteral", variables ? "" : "HashMap::new()");
            row.put("variables", serverVariables(row.get("serverVariables")));
            final Object name = row.get("serverName");
            row.put("names", OptionalBlock.of(
                    OptionalBlock.isSet(name) ? RustTexts.inString(RustTexts.text(name)) : null));
            rows.add(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> serverVariables(@Nullable Object variables) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object variable : RustTexts.items(variables)) {
            final Map<String, Object> row = RustTexts.copy(variable);
            row.put("descriptionInString", RustTexts.inString(RustTexts.text(row.get("varDescription"))));
            final boolean enumerated = OptionalBlock.isSet(row.get("hasEnumValues"));
            row.put("enumerated", OptionalBlock.when(enumerated));
            row.put("unrestricted", OptionalBlock.when(!enumerated));
            final List<Object> values = RustTexts.items(row.get("varEnumValues"));
            final String items = java.util.stream.IntStream.range(0, values.size())
                    .mapToObj(i -> "\"" + RustTexts.inString(RustTexts.text(values.get(i))) + "\".to_string()"
                            + (i + 1 < values.size() ? ", " : ""))
                    .collect(java.util.stream.Collectors.joining());
            row.put("valuesLiteral", enumerated ? "vec![" + items + "]" : "vec![]");
            rows.add(row);
        }
        return rows;
    }


    public boolean unconstrained() {
        return !OptionalBlock.isSet(decided(DecidedClient::clientHasConstraintModels));
    }

    private final Map<String, Map<String, Object>> constraintTables = new java.util.LinkedHashMap<>();
    @javax.annotation.Nullable
    private List<RustConstraintView> constraintViews;

    public List<RustConstraintView> constraintModels() {
        if (constraintViews == null) {
            final List<RustConstraintView> models = new ArrayList<>();
            for (final Object model : RustTexts.items(decided(DecidedClient::clientConstraintModels))) {
                if (model instanceof CodegenModel) {
                    models.add(new RustConstraintView((CodegenModel) model, constraintTables));
                }
            }
            /* Reading the properties fills the tables: each distinct list of checks is written once and
             * every property that has it names it, so the validator grows with the number of distinct lists. */
            for (final RustConstraintView model : models) {
                model.properties();
            }
            constraintViews = models;
        }
        return new ArrayList<>(constraintViews);
    }

    /** The distinct lists of checks the validator's properties share, each with its number. */
    public List<Map<String, Object>> constraintTables() {
        constraintModels();
        return new ArrayList<>(constraintTables.values());
    }


    public List<Object> binaryOperations() {
        return sectionOf(decided(DecidedClient::clientBinaryStreamOperation));
    }

    public List<Object> binaryGroups() {
        return sectionOf(decided(DecidedClient::clientBinaryStreamGroup));
    }


    public List<Object> jsonLinesOperations() {
        return sectionOf(decided(DecidedClient::clientJsonLinesStreamOperation));
    }

    public List<Object> jsonLinesGroups() {
        return sectionOf(decided(DecidedClient::clientJsonLinesStreamGroup));
    }


    public List<Object> sseOperations() {
        return sectionOf(decided(DecidedClient::clientSseStreamOperation));
    }

    public List<Object> sseGroups() {
        return sectionOf(decided(DecidedClient::clientSseStreamGroup));
    }




    public List<Object> pagedOperations() {
        return sectionOf(decided(DecidedClient::clientPagedOperation));
    }

    public List<Object> pagedGroups() {
        return sectionOf(decided(DecidedClient::clientPagedGroup));
    }


    /** The first API group, which the documentation uses as its example. */
    public List<Object> firstGroups() {
        final List<Object> groups = groups();
        return groups.isEmpty() ? groups : groups.subList(0, 1);
    }

    /** The first operation of the first API group. */
    public List<Object> firstOperations() {
        for (final Object group : firstGroups()) {
            if (group instanceof Map) {
                final List<Object> operations = RustTexts.items(((Map<?, ?>) group).get("operation"));
                if (!operations.isEmpty()) {
                    return operations.subList(0, 1);
                }
            }
        }
        return List.of();
    }

    public List<Object> firstModels() {
        final List<Object> models = RustTexts.items(data.get("models"));
        if (models.isEmpty() || !(models.get(0) instanceof Map)) {
            return List.of();
        }
        return sectionOf(((Map<?, ?>) models.get(0)).get("model"));
    }

    /** The first per-scheme credential, which a generated test sets. */
    public List<Object> firstSchemeEntries() {
        final List<Object> entries = RustTexts.items(decided(DecidedClient::clientPerSchemeAuthEntries));
        return entries.isEmpty() ? entries : entries.subList(0, 1);
    }

    public List<Object> summaries() {
        return value("appSummary");
    }

    public List<Object> contactNames() {
        return value("infoContactName");
    }

    public List<Object> contactEmails() {
        return value("infoContactEmail");
    }

    public List<Object> contactUrls() {
        return value("infoContactUrl");
    }

    public List<Object> termsOfService() {
        return value("infoTermsOfService");
    }

    public List<Object> issueTrackerUrls() {
        return value("issueTrackerUrl");
    }

    /** The license of the API, with its URL when it has one. */
    public List<Map<String, Object>> licenses() {
        if (!OptionalBlock.isSet(data.get("licenseName"))) {
            return List.of();
        }
        return List.of(Map.of("name", RustTexts.text(data.get("licenseName")), "urls", value("licenseUrl")));
    }



    /** The first declared error schema, which the generated tests exercise. */
    public List<Object> firstErrorSchemas() {
        if (!OptionalBlock.isSet(decided(DecidedClient::clientHasErrorSchemas))) {
            return List.of();
        }
        final List<Object> schemas = RustTexts.items(decided(DecidedClient::clientErrorSchemas));
        return schemas.isEmpty() ? schemas : schemas.subList(0, 1);
    }

    private static List<Object> sectionOf(@Nullable Object value) {
        if (value instanceof Collection) {
            return RustTexts.items(value);
        }
        return OptionalBlock.isSet(value) ? List.of(value) : List.of();
    }

    /** The operation the examples call, when the document has one to call. */
    public List<Object> exampleOperations() {
        return OptionalBlock.isSet(decided(DecidedClient::clientHasExampleOperation))
                ? sectionOf(decided(DecidedClient::clientExampleOperation))
                : List.of();
    }

    public List<Object> exampleGroups() {
        return sectionOf(decided(DecidedClient::clientExampleOperationGroup));
    }

    public boolean noExampleOperation() {
        return !OptionalBlock.isSet(decided(DecidedClient::clientHasExampleOperation));
    }

    public List<Object> petGroups() {
        return sectionOf(data.get("petGroup"));
    }

    /** The API groups of the client, each as the values its lines print. */
    public List<Object> groups() {
        final List<Object> groups = new ArrayList<>();
        final Object apiInfo = data.get("apiInfo");
        if (!(apiInfo instanceof Map)) {
            return groups;
        }
        for (final Object api : RustTexts.items(((Map<?, ?>) apiInfo).get("apis"))) {
            if (api instanceof Map) {
                final Object file = ((Map<?, ?>) api).get("classFilename");
                for (final Object operations : sectionOf(((Map<?, ?>) api).get("operations"))) {
                    groups.add(file == null ? operations : inFile(operations, file));
                }
            }
        }
        return groups;
    }

    /** The operations of an API group, with the name of the file its API is written to. */
    private static Map<String, Object> inFile(Object operations, Object classFilename) {
        final Map<String, Object> group = RustTexts.copy(operations);
        group.put("classFilename", classFilename);
        return group;
    }

    /** The first line of the crate documentation. */
    public String crateTitle() {
        final Object name = data.get("appName");
        return OptionalBlock.isSet(name) ? docText.line(RustTexts.text(name)) : RustTexts.text(data.get("packageName"));
    }


    public String versionLine() {
        final Object version = data.get("version");
        return OptionalBlock.isSet(version) ? docText.line(RustTexts.text(version)) : "";
    }

    /** The licence file line, when the licence is not an SPDX identifier. */
    public String licenseFileLine() {
        return OptionalBlock.isSet(data.get("licenseIsSpdx")) ? "" : "license-file = \"LICENSE\"";
    }

    /** The fallback manifest description, when the document gives none. */
    public String descriptionFallback() {
        return OptionalBlock.isSet(data.get("appDescription")) ? ""
                : "Generated API client for " + RustTexts.text(data.get("packageName"));
    }

    /** The example targets the Makefile lists as phony, when the examples are generated. */
    public String examplesPhony() {
        return OptionalBlock.isSet(data.get("generateExamples")) ? " examples examples-run" : "";
    }

    /** The base API test file the dev dependencies comment names, when the tests are generated. */
    public String baseApiTestComment() {
        return OptionalBlock.isSet(data.get("generateTests")) ? ", tests/base_api_test.rs" : "";
    }

    public List<Object> spdxLicenses() {
        return OptionalBlock.isSet(data.get("licenseIsSpdx")) ? List.of(RustTexts.text(data.get("licenseId"))) : List.of();
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(data, this);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(data, this);
    }

    /** The description of the API as the manifest quotes it, when it has one. */
    public List<String> manifestDescriptions() {
        final Object description = data.get("appDescription");
        return OptionalBlock.of(OptionalBlock.isSet(description) ? quoted.apply(RustTexts.text(description)) : null);
    }



    public List<Map<String, Object>> authors() {
        return RustTexts.separated(data.get("authorsList"));
    }

    private List<Object> value(String key) {
        final Object value = data.get(key);
        return OptionalBlock.isSet(value) ? List.of(RustTexts.text(value)) : List.of();
    }

    public List<Object> repositoryUrls() {
        return value("repositoryUrl");
    }

    public List<Object> homepageUrls() {
        return value("homepageUrl");
    }

    public List<Object> documentationUrls() {
        return value("documentationUrl");
    }

    /** One line of a generated module index, with how the module is declared. */
    static Map<String, Object> moduleRow(String name, boolean reexport) {
        final Map<String, Object> row = new HashMap<>();
        row.put("name", name);
        row.put("visibility", reexport ? "" : "pub(crate) ");
        row.put("reexported", OptionalBlock.when(reexport));
        return row;
    }
}

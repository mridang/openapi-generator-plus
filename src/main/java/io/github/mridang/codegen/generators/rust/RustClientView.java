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
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * What the logicless Rust templates of the client-wide files loop over, as {@code rustClient}. A list of
 * booleans has one item when its text is printed and none otherwise.
 */
public final class RustClientView {

    private final Map<String, Object> data;
    private final DocText docText;

    RustClientView(Map<String, Object> data, DocText docText) {
        this.data = data;
        this.docText = docText;
    }

    @Nullable
    private Object decided(Function<DecidedClient, Object> read) {
        final Object decided = data.get("decided");
        return decided instanceof DecidedClient decidedClient ? read.apply(decidedClient) : null;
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
            row.put("descriptionInString", RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(description)));
            final boolean variables = OptionalBlock.isSet(row.get("hasVariables"));
            row.put("withVariables", OptionalBlock.when(variables));
            row.put("noVariablesLiteral", variables ? "" : "HashMap::new()");
            row.put("variables", serverVariables(row.get("serverVariables")));
            final Object name = row.get("serverName");
            row.put("names", OptionalBlock.of(
                    OptionalBlock.isSet(name) ? RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(name)) : null));
            rows.add(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> serverVariables(@Nullable Object variables) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object variable : RustTexts.items(variables)) {
            final Map<String, Object> row = RustTexts.copy(variable);
            row.put("descriptionInString", RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(row.get("varDescription"))));
            final boolean enumerated = OptionalBlock.isSet(row.get("hasEnumValues"));
            final List<Object> values = RustTexts.items(row.get("varEnumValues"));
            final String items = java.util.stream.IntStream.range(0, values.size())
                    .mapToObj(i -> "\"" + RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(values.get(i))) + "\".to_string()"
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
                if (model instanceof CodegenModel codegenModel) {
                    models.add(new RustConstraintView(codegenModel, constraintTables));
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
        if (models.isEmpty() || !(models.getFirst() instanceof Map)) {
            return List.of();
        }
        return sectionOf(((Map<?, ?>) models.getFirst()).get("model"));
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

    /** The statement that closes the client, printed only when the client has no example operation. */
    public List<String> closeStatementLines() {
        return OptionalBlock.of(OptionalBlock.isSet(decided(DecidedClient::clientHasExampleOperation)) ? null : "client.close();");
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
        row.put("reexported", OptionalBlock.of(reexport ? "pub use " + name + "::*;" : null));
        return row;
    }

    /** The README sentence about the device authorization flow, printed when the client has that flow. */
    public List<String> deviceAuthorizationDocLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasOAuth2DeviceAuthorization")) ? "The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call request_device_authorization() to get the user code and verification URI to show to the user, then poll_for_token() to wait for the approval." : null);
    }

    /** The README sentence about HTTP Digest, printed when the client has a Digest scheme. */
    public List<String> digestAuthDocLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasDigestAuth")) ? "HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library." : null);
    }

    /** The authors of the package as the manifest lists them, when the client names any. */
    public List<String> authorsManifestLines() {
        if (OptionalBlock.isSet(data.get("hasAuthors"))) {
            return OptionalBlock.of("authors = [" + authorText(true) + "]");
        }
        return OptionalBlock.of(contactAuthor());
    }

    /** The contact of the specification as a manifest author, {@code Name <email>}, when it names one. */
    @Nullable
    private String contactAuthor() {
        final String name = OptionalBlock.isSet(data.get("infoContactName")) ? RustTexts.text(data.get("infoContactName")) : "";
        final String email = OptionalBlock.isSet(data.get("infoContactEmail")) ? RustTexts.text(data.get("infoContactEmail")) : "";
        final String author = name.isEmpty() ? email : email.isEmpty() ? name : name + " <" + email + ">";
        return author.isEmpty() ? null : "authors = [\"" + RustModelDescriptor.DESCRIPTOR.stringBody(author) + "\"]";
    }

    /** The authors of the package as the README lists them, when the client names any. */
    public List<String> authorsReadmeLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasAuthors")) ? "- Authors: " + authorText(false) : null);
    }

    /** The authors, each quoted or not, followed by its separator. */
    private String authorText(boolean quoted) {
        final StringBuilder text = new StringBuilder();
        for (final Map<String, Object> author : authors()) {
            final String name = RustTexts.text(author.get("name"));
            text.append(quoted ? "\"" + name + "\"" : name).append(RustTexts.text(author.get("separator")));
        }
        return text.toString();
    }

    /** The module that holds the credentials, declared when the client reads a credential from the environment. */
    public List<String> credentialsModuleLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasSecuritySchemeEnvVars")) ? "pub mod credentials;" : null);
    }

    /** The re-export of the credentials, when the client reads a credential from the environment. */
    public List<String> credentialsReexportLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasSecuritySchemeEnvVars")) ? "pub use credentials::Credentials;" : null);
    }

    /** The import of the credentials, when the client reads a credential from the environment. */
    public List<String> credentialsImportLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasSecuritySchemeEnvVars")) ? "use crate::credentials::Credentials;" : null);
    }

    /** The module of the OAuth2 authenticators, declared when the client has any OAuth2 scheme. */
    public List<String> oauthModuleLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasAnyOAuth2")) ? "pub mod oauth;" : null);
    }

    /** The entry of the container library, which only the tests that need the mock server use. */
    public List<String> testcontainersDevDependencyLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("generateTests"))
                ? "testcontainers 0.24  # tests/testcontainers_helper.rs" : null);
    }

    /** The rustls dev dependency, which the raw server of the unit tests needs. */
    public List<String> rustlsDevDependencyLines() {
        return OptionalBlock.of(OptionalBlock.isSet(data.get("hasUnitTests")) ? "rustls 0.23  # tests/raw_server.rs" : null);
    }

    /** The names of the streaming and paging types the client imports, in import order, one for each kind it has. */
    public List<String> clientImportNames() {
        final List<String> names = new ArrayList<>();
        final String[][] kinds = {
            {"hasBodySourceOperation", "BodySource"},
            {"hasPagedOperation", "Paginator"},
            {"hasBinaryStreamOperation", "ByteStream"},
            {"hasJsonLinesStreamOperation", "JsonLinesStream"},
            {"hasSseStreamOperation", "SseStream"},
            {"hasEventStreamOperation", "StreamOptions"},
        };
        for (final String[] kind : kinds) {
            if (OptionalBlock.isSet(data.get(kind[0]))) {
                names.add(kind[1]);
            }
        }
        return names;
    }
}

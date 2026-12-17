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

    private List<Boolean> flag(Function<DecidedClient, Object> read) {
        return OptionalBlock.when(RustTexts.given(decided(read)));
    }

    private List<Boolean> given(String key) {
        return OptionalBlock.when(RustTexts.given(data.get(key)));
    }

    public List<Boolean> digestAuth() {
        return flag(DecidedClient::clientHasDigestAuth);
    }

    public List<Boolean> apiKeyAuth() {
        return flag(DecidedClient::clientHasApiKeyAuth);
    }

    public List<Boolean> basicAuth() {
        return flag(DecidedClient::clientHasBasicAuth);
    }

    public List<Boolean> apiKeyHeaders() {
        return flag(DecidedClient::clientHasApiKeyHeaderNames);
    }

    public List<Boolean> anyOauth2() {
        return flag(DecidedClient::clientHasAnyOAuth2);
    }

    public List<Boolean> clientCredentials() {
        return flag(DecidedClient::clientHasOAuth2ClientCredentials);
    }

    public List<Boolean> password() {
        return flag(DecidedClient::clientHasOAuth2Password);
    }

    /** The password grant declares the shared client auth method only without client credentials. */
    public List<Boolean> passwordOnly() {
        return OptionalBlock.when(RustTexts.given(decided(DecidedClient::clientHasOAuth2Password))
                && !RustTexts.given(decided(DecidedClient::clientHasOAuth2ClientCredentials)));
    }

    public List<Boolean> authorizationCode() {
        return flag(DecidedClient::clientHasOAuth2AuthorizationCode);
    }

    public List<Boolean> implicit() {
        return flag(DecidedClient::clientHasOAuth2Implicit);
    }

    public List<Boolean> deviceAuthorization() {
        return flag(DecidedClient::clientHasOAuth2DeviceAuthorization);
    }

    public List<Boolean> openIdConnect() {
        return flag(DecidedClient::clientHasOpenIdConnect);
    }

    public List<Boolean> environmentCredentials() {
        return flag(DecidedClient::clientHasSecuritySchemeEnvVars);
    }

    public List<Boolean> tests() {
        return given("generateTests");
    }

    public List<Boolean> examples() {
        return given("generateExamples");
    }

    /** The first declared error schema, which the generated tests exercise. */
    public List<Object> firstErrorSchemas() {
        if (!RustTexts.given(decided(DecidedClient::clientHasErrorSchemas))) {
            return List.of();
        }
        final List<Object> schemas = RustTexts.items(decided(DecidedClient::clientErrorSchemas));
        return schemas.isEmpty() ? schemas : schemas.subList(0, 1);
    }

    private static List<Object> sectionOf(@Nullable Object value) {
        if (value instanceof Collection) {
            return RustTexts.items(value);
        }
        return RustTexts.given(value) ? List.of(value) : List.of();
    }

    /** The operation the examples call, when the document has one to call. */
    public List<Object> exampleOperations() {
        return RustTexts.given(decided(DecidedClient::clientHasExampleOperation))
                ? sectionOf(decided(DecidedClient::clientExampleOperation))
                : List.of();
    }

    public List<Object> exampleGroups() {
        return sectionOf(decided(DecidedClient::clientExampleOperationGroup));
    }

    public List<Boolean> noExampleOperation() {
        return OptionalBlock.when(!RustTexts.given(decided(DecidedClient::clientHasExampleOperation)));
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
                groups.addAll(sectionOf(((Map<?, ?>) api).get("operations")));
            }
        }
        return groups;
    }

    /** The first line of the crate documentation. */
    public String crateTitle() {
        final Object name = data.get("appName");
        return RustTexts.given(name) ? docText.line(RustTexts.text(name)) : RustTexts.text(data.get("packageName"));
    }

    public List<Boolean> crateDescriptions() {
        return given("appDescriptionProse");
    }

    public String versionLine() {
        final Object version = data.get("version");
        return RustTexts.given(version) ? docText.line(RustTexts.text(version)) : "";
    }

    public List<Object> spdxLicenses() {
        return RustTexts.given(data.get("licenseIsSpdx")) ? List.of(RustTexts.text(data.get("licenseId"))) : List.of();
    }

    public List<Boolean> licenseFile() {
        return OptionalBlock.when(!RustTexts.given(data.get("licenseIsSpdx")));
    }

    public String manifestDescription() {
        final Object description = data.get("appDescription");
        return RustTexts.given(description)
                ? quoted.apply(RustTexts.text(description))
                : "Generated API client for " + RustTexts.text(data.get("packageName"));
    }

    public List<Boolean> authorship() {
        return given("hasAuthors");
    }

    public List<Map<String, Object>> authors() {
        return RustTexts.separated(data.get("authorsList"));
    }

    private List<Object> value(String key) {
        final Object value = data.get(key);
        return RustTexts.given(value) ? List.of(RustTexts.text(value)) : List.of();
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
        row.put("internal", OptionalBlock.when(!reexport));
        row.put("reexported", OptionalBlock.when(reexport));
        return row;
    }
}

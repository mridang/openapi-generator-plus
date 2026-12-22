package io.github.mridang.codegen.generators.php;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

@SuppressWarnings("NullAway")
class PhpDocsViewTest {

    private static Map<String, Object> view(Object... entries) {
        Map<String, Object> data = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2) {
            data.put((String) entries[i], entries[i + 1]);
        }
        return PhpDocsView.of(data, new DocText(PhpModelDescriptor.DESCRIPTOR));
    }

    @Test
    void aSectionIsPrintedWhenItsValueIsPresent() {
        assertEquals(List.of(true), view("licenseName", "MIT").get("licenseName"));
        assertEquals(List.of(), view().get("licenseName"));
    }

    @Test
    void anEmptyTextLeavesItsSectionOut() {
        assertEquals(List.of(), view("authorsText", "").get("authorsText"));
    }

    @Test
    void aSectionSwitchedOffIsLeftOut() {
        assertEquals(List.of(), view("hasServers", false).get("hasServers"));
    }

    @Test
    void thePackageIsNamedByTheOption() {
        assertEquals("acme/pets", view("packageName", "acme/pets").get("packageLabel"));
    }

    @Test
    void anUnnamedPackageTakesItsNameFromTheNamespace() {
        assertEquals("openapi/acmepets", view("invokerPackage", "AcmePets").get("packageLabel"));
    }

    @Test
    void withoutVariablesTheTextSaysSo() {
        assertEquals(List.of("This API declares no basic, bearer, API key, OAuth 2 or OpenID Connect scheme, so no"
                + " variable is read."), view().get("unreadVariableLines"));
        assertEquals(List.of(), view("credentialSchemeEnvVars", List.of(Map.of())).get("unreadVariableLines"));
        assertEquals(List.of("This API declares no basic, bearer or API key scheme, so no variable is read."),
                view().get("unreadVariableItems"));
        assertEquals(List.of(), view("credentialSchemeEnvVars", List.of(Map.of())).get("unreadVariableItems"));
    }

    @Test
    void theSchemeCredentialParagraphNamesEachParameterAndTheFirstOne() {
        assertEquals(List.of(), view().get("schemeCredentialLines"));
        assertEquals(List.of("Configure one optional credential per security scheme on the client, by name:"
                + " `a`, `b` (`new Pets(a: $credential)`). Each operation uses the scheme its security requirement"
                + " names; there is no per-call authenticator."),
                view("hasSchemeCredentials", true, "clientClassName", "Pets",
                        "schemeCredentials", List.of(Map.of("param", "a"), Map.of("param", "b")))
                        .get("schemeCredentialLines"));
    }

    @Test
    void theAuthenticationParagraphsArePrintedOnlyWhenTheirSchemeIsDeclared() {
        assertEquals(List.of(), view().get("deviceAuthorizationLines"));
        assertEquals(List.of(), view().get("digestAuthLines"));
        assertEquals(List.of("HTTP Digest schemes get a DigestAuthenticator built from a username and a password:"
                + " the first request goes without credentials, and the SDK answers the server's 401 challenge and"
                + " replays the request once. The Negotiate scheme is not supported, because it needs a native"
                + " Kerberos library."), view("hasDigestAuth", true).get("digestAuthLines"));
        assertEquals(List.of("The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator:"
                + " call requestDeviceAuthorization() to get the user code and verification URI to show to the user,"
                + " then pollForToken() to wait for the approval."),
                view("hasOAuth2DeviceAuthorization", true).get("deviceAuthorizationLines"));
    }

    @Test
    void theSchemeParametersAreListedWithCommasBetweenThem() {
        assertEquals(List.of(Map.of("param", "a", "separator", ", "), Map.of("param", "b", "separator", "")),
                view("schemeCredentials", List.of(Map.of("param", "a"), Map.of("param", "b"))).get("schemeParams"));
    }

    @Test
    void aSchemeDescriptionIsOneLine() {
        assertEquals(List.of(Map.of("schemeId", "key", "line", "one two")),
                view("securitySchemeDescriptions", List.of(Map.of("schemeId", "key", "description", "one\ntwo")))
                        .get("schemeDescriptions"));
    }

    @Test
    void aSampleIsPrintedOnlyWhenTheDocumentHasSuchAnOperation() {
        CodegenOperation op = new CodegenOperation();
        assertEquals(List.of(op), view("hasSseStreamOperation", true, "sseStreamOperation", op).get("sseOperations"));
        assertEquals(List.of(), view("sseStreamOperation", op).get("sseOperations"));
    }

    @Test
    void aSampleCallsThroughItsGroup() {
        assertEquals("pets", view("exampleOperationGroup", Map.of("clientPropertyName", "pets")).get("exampleGroup"));
    }

    @Test
    void anOperationWithoutADecidedCallHasNoArguments() {
        assertEquals(List.of(), PhpDocsView.signature(new CodegenOperation()));
    }

    @Test
    void theFirstSampleUsesTheFirstOperationOfTheFirstGroup() {
        CodegenOperation op = new CodegenOperation();
        Map<String, Object> view = view("apiInfo", Map.of("apis", List.of(
                Map.of("operations", Map.of("operation", List.of(op, new CodegenOperation()))))));
        assertEquals(List.of(op), view.get("firstOperations"));
    }

    @Test
    void withoutAnApiThereIsNoFirstSample() {
        assertEquals(List.of(), view().get("firstOperations"));
    }

    private static List<Map<String, Object>> models(Schema<?> schema) {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", schema);
        DecidedModel decided = SharedModelGenerator.generate(components, PhpModelDescriptor.DESCRIPTOR)
                .models().get(ModelId.of("Pet"));
        CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        model.vendorExtensions.put("decided", decided);
        return List.of(Map.of("model", model));
    }

    @Test
    void theModelSampleCopiesTheFirstPropertyOfTheFirstModel() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        assertEquals(List.of(Map.of("classname", "Pet", "pascalName", "Name", "name", "name")),
                view("models", models(object(props))).get("firstFields"));
    }

    @Test
    void anEnumFirstModelHasNoCopySample() {
        assertEquals(List.of(), view("models", models(enumOf("a"))).get("firstFields"));
    }
}

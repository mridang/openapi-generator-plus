package io.github.mridang.codegen.generators.auth;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.RawSpecReader;
import io.github.mridang.codegen.generators.model.CodeNames;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides which authenticators each security scheme of a document gets: their kind, class name,
 * constructor parameters and endpoints, the same for every language.
 */
public final class SecuritySchemeSpecs {

    private static final Logger LOGGER = LoggerFactory.getLogger(SecuritySchemeSpecs.class);

    private final Function<String, RawSpecReader.RawSecurityScheme> raw;

    /**
     * @param raw the OpenAPI 3.2 fields of a scheme by name, or null when the document has none
     *     (the device authorization flow exists only there)
     */
    public SecuritySchemeSpecs(Function<String, RawSpecReader.RawSecurityScheme> raw) {
        this.raw = raw;
    }

    /**
     * Builds a {@link SchemeAuthSpec} from a raw OpenAPI security scheme entry.
     * Returns {@code null} for unsupported / unrecognised scheme types.
     */
    @Nullable
    public SchemeAuthSpec primary(String schemeName, SecurityScheme scheme) {
        return primary(schemeName, scheme, true);
    }

    /** As {@link #primary(String, SecurityScheme)}, warning about an unsupported scheme only if asked. */
    @Nullable
    public SchemeAuthSpec primary(
            String schemeName, SecurityScheme scheme, boolean warn) {
        final SchemeAuthSpec spec = buildSchemeAuthSpecAs(
                schemeName, NamingConvention.PASCAL_CASE.apply(schemeName), scheme, warn);
        if (spec == null) {
            return null;
        }
        final String cls = CodeNames.schemeClassName(schemeName, spec.oauthSuffix());
        return cls.equals(spec.schemeClass())
                ? spec : buildSchemeAuthSpecAs(schemeName, cls, scheme, false);
    }

    @Nullable
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only HTTP scheme constants (basic/bearer)")
    private SchemeAuthSpec buildSchemeAuthSpecAs(
            String schemeName, String cls, SecurityScheme scheme, boolean warn) {
        if (scheme.getType() == SecurityScheme.Type.HTTP) {
            if ("basic".equalsIgnoreCase(scheme.getScheme())) {
                return new SchemeAuthSpec(schemeName, cls, "", "BasicAuthenticator", false,
                        List.of("host", "username", "password"),
                        null, null, null, null, null, null, null);
            }
            if ("bearer".equalsIgnoreCase(scheme.getScheme())) {
                return new SchemeAuthSpec(schemeName, cls, "", "BearerAuthenticator", false,
                        List.of("host", "token"),
                        null, null, null, null, null, null, null);
            }
            if ("digest".equalsIgnoreCase(scheme.getScheme())) {
                return new SchemeAuthSpec(schemeName, cls, "", "DigestAuthenticator", false,
                        List.of("host", "username", "password"),
                        null, null, null, null, null, null, null);
            }
        } else if (scheme.getType() == SecurityScheme.Type.APIKEY) {
            final String location =
                    NamingConvention.UPPER_SNAKE_CASE.apply(scheme.getIn().toString());
            return new SchemeAuthSpec(schemeName, cls, "", "ApiKeyAuthenticator", false,
                    List.of("host", "apiKey"),
                    scheme.getName(), location, null, null, null, null, null);
        } else if (scheme.getType() == SecurityScheme.Type.OAUTH2
                && (scheme.getFlows() != null || hasDeviceFlow(schemeName))) {
            return buildOAuthSpec(schemeName, scheme);
        } else if (scheme.getType() == SecurityScheme.Type.OPENIDCONNECT) {
            return new SchemeAuthSpec(schemeName, cls, "", "OpenIdConnectAuthenticator", true,
                    List.of("host", "clientId", "clientSecret", "redirectUri"),
                    null, null, null, null, null, scheme.getOpenIdConnectUrl(), null);
        }
        if (warn) {
            LOGGER.warn("{}", unsupportedSchemeMessage(schemeName, scheme));
        }
        return null;
    }

    /** The flows an OAuth2 scheme declares, in the order {@link #buildOAuthSpec} prefers them. */
    public static List<String> declaredOAuthFlows(SecurityScheme scheme) {
        final List<String> flows = new ArrayList<>();
        if (scheme.getFlows() == null) {
            return flows;
        }
        if (scheme.getFlows().getClientCredentials() != null) {
            flows.add("clientCredentials");
        }
        if (scheme.getFlows().getPassword() != null) {
            flows.add("password");
        }
        if (scheme.getFlows().getAuthorizationCode() != null) {
            flows.add("authorizationCode");
        }
        if (scheme.getFlows().getImplicit() != null) {
            flows.add("implicit");
        }
        return flows;
    }

    /** F1061: the message for a security scheme no authenticator is generated for. */
    public static String unsupportedSchemeMessage(String schemeName, SecurityScheme scheme) {
        if (scheme.getType() == SecurityScheme.Type.HTTP) {
            return "Unsupported http security scheme '" + scheme.getScheme() + "' for '"
                    + schemeName + "': only basic, bearer and digest get an authenticator";
        }
        return "Unsupported security scheme type " + scheme.getType() + " for '" + schemeName
                + "': no authenticator is generated";
    }

    /** The name of each OAuth2 flow's authenticator class, after the scheme's name. */
    private static final Map<String, String> OAUTH_FLOW_SUFFIXES = Map.of(
            "clientCredentials", "ClientCredentials",
            "password", "Password",
            "authorizationCode", "AuthorizationCode",
            "implicit", "Implicit",
            "deviceAuthorization", "DeviceAuthorization");

    /**
     * The flows an OAuth2 scheme declares, in the order the generator builds their authenticators:
     * the flows of the document in {@link #declaredOAuthFlows} order, then the device
     * authorization flow, which the raw document declares (D191).
     */
    private boolean hasDeviceFlow(String schemeName) {
        final RawSpecReader.RawSecurityScheme scheme = raw.apply(schemeName);
        return scheme != null && scheme.hasDeviceFlow();
    }

    private List<String> declaredFlowNames(final String schemeName, final SecurityScheme scheme) {
        final List<String> flows = declaredOAuthFlows(scheme);
        if (hasDeviceFlow(schemeName)) {
            flows.add("deviceAuthorization");
        }
        return flows;
    }

    /**
     * One authenticator per flow the OAuth2 scheme declares (#91). The first flow in
     * {@link #declaredFlowNames} order is the scheme's primary authenticator, which the client
     * constructors and the scheme credentials use; each further flow gets its own authenticator
     * class, named after the scheme and that flow.
     */
    @Nullable
    private SchemeAuthSpec buildOAuthSpec(String schemeName, SecurityScheme scheme) {
        final List<SchemeAuthSpec> all = buildOAuthSpecs(schemeName, scheme);
        return all.isEmpty() ? null : all.get(0);
    }

    private List<SchemeAuthSpec> buildOAuthSpecs(final String schemeName, final SecurityScheme scheme) {
        final List<SchemeAuthSpec> specs = new ArrayList<>();
        for (final String flow : declaredFlowNames(schemeName, scheme)) {
            final String suffix = OAUTH_FLOW_SUFFIXES.getOrDefault(flow, flow);
            final SchemeAuthSpec spec = buildOAuthFlowSpec(
                    schemeName, CodeNames.schemeClassName(schemeName, suffix), scheme, flow);
            if (spec != null) {
                specs.add(specs.isEmpty() ? spec : spec.asAdditional());
            }
        }
        return specs;
    }

    /**
     * The authenticator of one named OAuth2 flow, or null when the flow is not one the generator
     * builds an authenticator for.
     */
    @Nullable
    private SchemeAuthSpec buildOAuthFlowSpec(
            String schemeName, String cls, SecurityScheme scheme, String flow) {
        final var flows = scheme.getFlows() != null ? scheme.getFlows() : new io.swagger.v3.oas.models.security.OAuthFlows();
        switch (flow) {
            case "clientCredentials": {
                final var flowSpec = flows.getClientCredentials();
                return new SchemeAuthSpec(schemeName, cls, "ClientCredentials",
                        "OAuth2ClientCredentialsAuthenticator", true,
                        List.of("host", "clientId", "clientSecret"),
                        null, null, flowSpec.getTokenUrl(), null, null, null, flowSpec.getScopes());
            }
            case "password": {
                final var flowSpec = flows.getPassword();
                return new SchemeAuthSpec(schemeName, cls, "Password",
                        "OAuth2PasswordAuthenticator", true,
                        List.of("host", "clientId", "clientSecret", "username", "password"),
                        null, null, flowSpec.getTokenUrl(), null, flowSpec.getRefreshUrl(), null,
                        flowSpec.getScopes());
            }
            case "authorizationCode": {
                final var flowSpec = flows.getAuthorizationCode();
                return new SchemeAuthSpec(schemeName, cls, "AuthorizationCode",
                        "OAuth2AuthorizationCodeAuthenticator", true,
                        List.of("host", "clientId", "clientSecret", "redirectUri"),
                        null, null, flowSpec.getTokenUrl(), flowSpec.getAuthorizationUrl(),
                        flowSpec.getRefreshUrl(), null, flowSpec.getScopes());
            }
            case "implicit": {
                final var flowSpec = flows.getImplicit();
                return new SchemeAuthSpec(schemeName, cls, "Implicit",
                        "OAuth2ImplicitAuthenticator", true,
                        List.of("host", "clientId"),
                        null, null, null, flowSpec.getAuthorizationUrl(), null, null,
                        flowSpec.getScopes());
            }
            case "deviceAuthorization": {
                final RawSpecReader.RawSecurityScheme device = raw.apply(schemeName);
                if (device != null && device.hasDeviceFlow()) {
                    // D191: a public client; the device code is shown to the user, who approves it elsewhere.
                    return new SchemeAuthSpec(schemeName, cls, "DeviceAuthorization",
                            "OAuth2DeviceAuthorizationAuthenticator", true,
                            List.of("host", "clientId"),
                            null, null, device.deviceTokenUrl(), device.deviceAuthorizationUrl(),
                            device.deviceRefreshUrl(), null, device.deviceScopes());
                }
                break;
            }
            default:
                break;
        }
        LOGGER.warn("Unsupported OAuth2 flow for scheme: {}", schemeName);
        return null;
    }

    /**
     * Every authenticator a security scheme gets: one per declared OAuth2 flow (#91), or the single
     * authenticator of any other scheme. The first is the primary one {@link #primary}
     * returns.
     */
    public List<SchemeAuthSpec> all(String schemeName, SecurityScheme scheme) {
        if (scheme.getType() == SecurityScheme.Type.OAUTH2
                && (scheme.getFlows() != null || hasDeviceFlow(schemeName))) {
            return buildOAuthSpecs(schemeName, scheme);
        }
        final SchemeAuthSpec spec = primary(schemeName, scheme);
        return spec == null ? List.of() : List.of(spec);
    }
}

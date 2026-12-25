package io.github.mridang.codegen.generators.files;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.SpecWarnings;
import io.github.mridang.codegen.generators.RawSpecReader;
import io.github.mridang.codegen.generators.model.SpecProse;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.function.UnaryOperator;
import java.util.Objects;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Decides the project-level values a document gives an SDK: what its Info Object prints, the license its manifests
 * name and the full URLs of its servers. Template values are written into the generator's additional properties.
 */
public final class ProjectMetadata {

    /** A run of white space. */
    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");

    private static final Pattern HTTP_URL = Pattern.compile("(?i)^https?://.*");

    private final Map<String, Object> additionalProperties;
    @Nullable
    private final String inputSpec;
    private final Logger logger;

    /**
     * Creates the decisions for one generator.
     *
     * @param additionalProperties the generator's template values, written in place
     * @param inputSpec where the document was loaded from, or null
     * @param logger where spec warnings are logged
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "the template values are written in place")
    public ProjectMetadata(Map<String, Object> additionalProperties, @Nullable String inputSpec, Logger logger) {
        this.additionalProperties = additionalProperties;
        this.inputSpec = inputSpec;
        this.logger = logger;
    }

    /**
     * Puts the Info Object values that templates print under plain names: the summary, the
     * contact (name, email, URL), the license name and the terms of service. A summary stands in
     * for the description when the document has none, and {@code hasInfoBlock} says whether any
     * of them is present, so a template prints the section only when there is something in it.
     */
    public void putInfo(final Info info) {
        final String summary = info == null ? null : nonBlank(info.getSummary());
        final Contact contact = info == null ? null : info.getContact();
        final License license = info == null ? null : info.getLicense();
        final String contactName = contact == null ? null : nonBlank(contact.getName());
        final String contactEmail = contact == null ? null : nonBlank(contact.getEmail());
        final String contactUrl = contact == null ? null : nonBlank(contact.getUrl());
        final String licenseName = license == null ? null : nonBlank(license.getName());
        final String termsOfService = info == null ? null : nonBlank(info.getTermsOfService());
        putOrRemove("appSummary", summary == null ? null : SpecProse.unescape(summary));
        if (summary != null
                && nonBlank(info.getDescription()) == null
                && additionalProperties.get("appDescription") == null) {
            additionalProperties.put("appDescription", SpecProse.unescape(summary));
        }
        final String description = info == null ? null : nonBlank(info.getDescription());
        final String prose = description != null ? description : summary;
        putOrRemove("appDescriptionProse", prose == null ? null : SpecProse.unescape(prose));
        putOrRemove("infoContactName", contactName == null ? null : SpecProse.unescape(contactName));
        putOrRemove("infoContactEmail", contactEmail);
        putOrRemove("infoContactUrl", contactUrl);
        putOrRemove("licenseName", licenseName == null ? null : SpecProse.unescape(licenseName));
        putOrRemove(
                "infoTermsOfService", termsOfService == null ? null : SpecProse.unescape(termsOfService));
        additionalProperties.put(
                "hasInfoBlock",
                summary != null
                        || contactName != null
                        || contactEmail != null
                        || contactUrl != null
                        || licenseName != null
                        || termsOfService != null);
    }

    /**
     * Resolves relative server URLs (#17, #21). A top-level server given as a relative reference is
     * resolved against the URL the document was loaded from, when it was loaded from an http(s)
     * URL; loaded from a file it is kept as written and the generation warns. A path-level or
     * operation-level relative server is resolved against the top-level server, so the template
     * sends it as a full URL; when the top-level server is not absolute it cannot be, and the
     * generation warns that it is not applied. Each warning is logged as a spec warning.
     */
    public void resolveServers(final OpenAPI openAPI) {
        final URI loadedFrom = documentLocation(inputSpec);
        if (loadedFrom != null && openAPI.getServers() != null) {
            for (final io.swagger.v3.oas.models.servers.Server server : openAPI.getServers()) {
                if (server != null && SpecWarnings.isRelativeServerUrl(server.getUrl())) {
                    server.setUrl(resolveServerUrl(loadedFrom.toString(), server.getUrl()));
                }
            }
        }
        final String base = openAPI.getServers() == null ? null
                : openAPI.getServers().stream()
                        .filter(server -> server != null && server.getUrl() != null)
                        .map(io.swagger.v3.oas.models.servers.Server::getUrl)
                        .findFirst()
                        .orElse(null);
        if (base != null && !SpecWarnings.isRelativeServerUrl(base)) {
            if (openAPI.getPaths() != null) {
                for (final PathItem item : openAPI.getPaths().values()) {
                    if (item == null) {
                        continue;
                    }
                    resolveAgainst(base, item.getServers());
                    for (final Operation operation : item.readOperations()) {
                        resolveAgainst(base, operation.getServers());
                    }
                }
            }
        }
        for (final SpecWarnings.Warning warning
                : SpecWarnings.relativeServerWarnings(openAPI, loadedFrom != null)) {
            logger.warn("Spec warning at {}: {}", warning.getPointer(), warning.getMessage());
        }
    }

    private static void resolveAgainst(
            final String base, @Nullable final List<io.swagger.v3.oas.models.servers.Server> servers) {
        if (servers == null) {
            return;
        }
        for (final io.swagger.v3.oas.models.servers.Server server : servers) {
            if (server != null && SpecWarnings.isRelativeServerUrl(server.getUrl())) {
                server.setUrl(resolveServerUrl(base, server.getUrl()));
            }
        }
    }

    /** The URI of a document loaded from an http(s) URL, or null for a file or an unparsable URL. */
    @Nullable private static URI documentLocation(@Nullable final String location) {
        if (location == null || !HTTP_URL.matcher(location).matches()) {
            return null;
        }
        try {
            return new URI(location);
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    /** Resolves a relative reference against a base URL, keeping the reference when it cannot be. */
    private static String resolveServerUrl(final String base, final String reference) {
        try {
            return URI.create(base).resolve(URI.create(reference)).toString();
        } catch (IllegalArgumentException e) {
            return reference;
        }
    }

    /**
     * Adds the title and the license in the spelling of each place that prints them, so no template escapes
     * them: {@code *Markdown} for the readme and the guide,
     * {@code *Line} for a line comment, {@code *Literal} for a string literal of the
     * language, {@code *Json} for a JSON manifest and {@code *Xml} for an XML one.
     *
     * @param data the data of the supporting files, which has the license, and gets the new values
     * @param title the title of the document, or null to print the {@code appName} the data has
     * @param literalBody how a text becomes the inside of a string literal of the language
     * @param jsonBody how a text becomes the inside of a JSON string
     */
    public static void putTexts(final Map<String, Object> data, @Nullable final String title,
            final UnaryOperator<String> literalBody, final UnaryOperator<String> jsonBody) {
        final String name = title != null ? title : Objects.toString(data.get("appName"), "");
        final Map<String, String> texts = new java.util.LinkedHashMap<>();
        texts.put("appName", name);
        texts.put("appNameBase", Objects.toString(data.get("appNameBase"), ""));
        texts.put("licenseId", Objects.toString(data.get("licenseId"), ""));
        texts.put("licenseUrl", Objects.toString(data.get("licenseUrl"), ""));
        texts.forEach((key, text) -> {
            data.put(key + "Markdown", DocText.markdownLine(text));
            data.put(key + "Line", WHITE_SPACE.matcher(text).replaceAll(" ").trim());
            data.put(key + "Literal", literalBody.apply(text));
            data.put(key + "Json", jsonBody.apply(text));
            data.put(key + "Xml", DocText.Escape.XML.apply(text));
        });
    }

    /**
     * Derives {@code licenseId}, {@code licenseUrl} and {@code licenseIsSpdx} from the license the
     * document declares, unless the caller set {@code licenseId} (which wins). An SPDX identifier
     * is used as it is, with its declared URL. A license with a name or URL but no identifier is
     * not an SPDX identifier: the manifests get its declared name as {@code licenseId} and its
     * declared URL (empty when it declares none), and each manifest template writes the form its registry accepts for a
     * non-SPDX license, so no SPDX id is invented. Only a document that declares no license at
     * all falls back to MIT.
     */
    public void putLicense(@Nullable final License declared, boolean licenseIdExplicit, boolean licenseUrlExplicit) {
        if (licenseIdExplicit) {
            additionalProperties.put("licenseIsSpdx", true);
            return;
        }
        final String identifier = declaredLicenseIdentifier(declared);
        final String declaredName = declared == null ? null : nonBlank(declared.getName());
        final String declaredUrl = declared == null ? null : nonBlank(declared.getUrl());
        if (identifier != null) {
            additionalProperties.put("licenseId", identifier);
            additionalProperties.put("licenseIsSpdx", true);
            if (!licenseUrlExplicit) {
                additionalProperties.put(
                        "licenseUrl",
                        declaredUrl != null ? declaredUrl : "https://spdx.org/licenses/" + identifier + ".html");
            }
        } else if (declaredName != null || declaredUrl != null) {
            additionalProperties.put("licenseId", declaredName != null ? declaredName : declaredUrl);
            additionalProperties.put("licenseIsSpdx", false);
            if (!licenseUrlExplicit) {
                additionalProperties.put("licenseUrl", declaredUrl != null ? declaredUrl : "");
            }
        } else {
            additionalProperties.put("licenseIsSpdx", true);
            if (!licenseUrlExplicit) {
                additionalProperties.put(
                        "licenseUrl",
                        "https://opensource.org/licenses/"
                                + additionalProperties.get("licenseId"));
            }
        }
    }

    /**
     * The SPDX identifier the document declares for its license. The parsed model drops the 3.1
     * {@code identifier}, so when the model has none the value is read from the document as
     * written.
     */
    @Nullable private String declaredLicenseIdentifier(@Nullable final License license) {
        if (license == null) {
            return null;
        }
        final String fromModel = nonBlank(license.getIdentifier());
        return fromModel != null ? fromModel : RawSpecReader.licenseIdentifier(inputSpec);
    }

    private void putOrRemove(final String key, @Nullable final String value) {
        if (value == null) {
            additionalProperties.remove(key);
        } else {
            additionalProperties.put(key, value);
        }
    }

    @Nullable private static String nonBlank(@Nullable final String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

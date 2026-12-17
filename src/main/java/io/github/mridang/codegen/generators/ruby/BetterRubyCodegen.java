package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;


import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import com.google.common.base.Splitter;
import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.WithTypeSignatureSupport;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.io.File;
import java.nio.file.Path;
import java.util.Collection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import io.github.mridang.codegen.generators.model.DecidedModel;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.ArgumentSyntax;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Ruby API client that uses Net::HTTP for transport
 * and Dry::Struct for model deserialization. All identifiers use
 * snake_case per Ruby convention, and the output directory layout
 * follows Zeitwerk autoloading rules so that the generated gem
 * can be loaded without explicit requires. RBS type-signature
 * files are emitted alongside source files and then relocated
 * under {@code sig/} during post-processing. The formatter pass
 * invokes RuboCop inside Docker to enforce layout rules.
 */
@SuppressWarnings("unused")
public class BetterRubyCodegen extends AbstractBetterCodegen implements WithTypeSignatureSupport {

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterRubyCodegen.class);

    private static final String DEFAULT_GEM_VERSION = "1.0.0";
    private static final String DEFAULT_API_ERROR_PARENT = "StandardError";
    private static final String LIB_FOLDER = "lib";

    @Nullable protected String gemName;
    protected String moduleName = "Opigen::Client";

    /** The environment variables of every generated scheme authenticator, for its test. */
    private final List<Map<String, Object>> schemeEnvironmentEntries = new ArrayList<>();

    /**
     * Initializes type mappings, template paths, and reserved
     * words for the Ruby language. Type mappings convert OpenAPI
     * types to their Ruby equivalents (e.g. integer to Integer,
     * DateTime to Time). Reserved words are loaded from a bundled
     * word-list to avoid generating identifiers that clash with
     * Ruby keywords.
     */
    public BetterRubyCodegen() {
        outputFolder = Path.of("generated-code", "ruby").toString();
        embeddedTemplateDir = templateDir = "templates/ruby";

        modelTemplateFiles.put("models/model.mustache", ".rb");
        modelTemplateFiles.put("models/model_rbs.mustache", ".rbs");
        apiTemplateFiles.put("api/api.mustache", ".rb");
        apiTemplateFiles.put("api/api_rbs.mustache", ".rbs");

        modelPackage = "models";
        apiPackage = "api";

        cliOptions.add(CliOption.newString(CodegenConstants.GEM_NAME,
                CodegenConstants.GEM_NAME_DESC));
        cliOptions.add(CliOption.newString("gemVersion",
                "Version of the generated gem (default: 1.0.0).")
                .defaultValue("1.0.0"));
        cliOptions.add(CliOption.newString(CodegenConstants.MODULE_NAME,
                CodegenConstants.MODULE_NAME_DESC));
        cliOptions.add(CliOption.newString("authors",
                "Comma-separated authors written to the gemspec (default: the API title)."));
        cliOptions.add(CliOption.newString("repositoryUrl",
                "Source repository URL, written to the gemspec as source_code_uri."));
        cliOptions.add(CliOption.newString("homepageUrl",
                "Home page URL, written to the gemspec as homepage."));
        cliOptions.add(CliOption.newString("documentationUrl",
                "Documentation URL, written to the gemspec as documentation_uri."));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "Issue tracker URL, written to the gemspec as bug_tracker_uri."));
        cliOptions.add(CliOption.newString("apiErrorParent",
                "Fully-qualified superclass for the generated ApiException, and the SDK-wide "
                        + "error base under which all serialization/HTTP errors are rooted. "
                        + "Set this to a hand-written base so a single `rescue <base>` "
                        + "catches every SDK error. Defaults to a generated "
                        + "<moduleName>::<errorPrefix>Exception root.")
                .defaultValue(DEFAULT_API_ERROR_PARENT));
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "ruby-plus";
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Ruby client with Faraday.";
    }

    /**
     * Declares Ruby as the target language so that the framework
     * can apply language-specific post-processing steps.
     */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.RUBY;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "spec";
    }

    /** {@inheritDoc} */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return RubyModelDescriptor.DESCRIPTOR;
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "ruby:4.0@sha256:34cb94836236c710488cf96895df06baedd934d4b313a164d26854794d5912d9";
    }

    /** {@inheritDoc} */
    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            // Start from a clean install dir so a leftover vendor/ or
            // Gemfile.lock (e.g. from an integration-test run sharing this
            // directory, or a previous formatter attempt) cannot poison the
            // bundle install.
            "rm -rf vendor .bundle Gemfile.lock",
            "bundle config set --local path /cache/bundle",
            "bundle install --quiet",
            // rubocop -A exits 1 when it auto-corrects offenses and 2 on a real
            // error; tolerate only the success-with-corrections case so genuine
            // failures still fail loud (subshell isolates $? from the && chain).
            //
            // Beyond Layout, the cops named here are the ones a fixed Mustache
            // template cannot get right on its own: an operation with no
            // parameters renders `def x()` from the same line that renders `def
            // x(a, b)`, a hash whose last entry is conditional renders a
            // trailing comma, and so on. Correcting them at generation time is
            // what lets .rubocop.yml stop excluding them, so the cops stay live
            // and a genuine violation still fails RubyLintingSpec. The list is
            // an allowlist: every cop on it was verified to leave the tree with
            // no offence of its own and no new offence from another cop.
            "( bundle exec rubocop -A --cache false --only Layout"
                    + ",Minitest/AssertMatch"
                    + ",Minitest/AssertPredicate"
                    + ",Minitest/RefuteRespondTo"
                    + ",Style/DefWithParentheses"
                    + ",Style/IfUnlessModifier"
                    + ",Style/Lambda"
                    + ",Style/MethodCallWithoutArgsParentheses"
                    + ",Style/RedundantBegin"
                    + ",Style/RedundantException"
                    + ",Style/RedundantInterpolation"
                    + ",Style/RegexpLiteral"
                    + ",Style/RescueModifier"
                    + ",Style/StringConcatenation"
                    + ",Style/StringLiterals"
                    + ",Style/TrailingCommaInHashLiteral"
                    + " || [ $? -eq 1 ] )",
            // The lock is left out of the tree: it names the formatter image's
            // platform, and the test image (musl) cannot install from it.
            "rm -rf vendor .bundle Gemfile.lock"
        };
    }

    /**
     * Resolves gem name and module path, then registers all
     * supporting files: gem entry-point, configuration classes,
     * error hierarchy, serializers, authenticators, test harness,
     * RuboCop config, Steepfile, and Makefile. File paths use
     * the Zeitwerk-compatible snake_case layout under lib/.
     */
    @Override
    protected void planFiles() {
        final String resolvedModuleName = Optional.ofNullable(
                (String) additionalProperties.get(CodegenConstants.MODULE_NAME))
                .orElse(moduleName);
        final String resolvedGemName = Optional.ofNullable(
                (String) additionalProperties.get(CodegenConstants.GEM_NAME))
                .orElseGet(() -> NamingConvention.SNAKE_CASE.apply(
                        resolvedModuleName.replaceAll("[^\\w]+", "")));
        final String modulePath = NamingConvention.SNAKE_CASE.apply(
                resolvedModuleName.replaceAll("::", "/"));
        final String libPath = Path.of(LIB_FOLDER, modulePath).toString();
        final String errorsPath = Path.of(libPath, "errors").toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("gem.mustache", LIB_FOLDER, resolvedGemName + ".rb");
            filePlan.add("configuration.mustache", libPath, "configuration.rb");
            filePlan.add("system_clock.mustache", libPath, "system_clock.rb");
            filePlan.add("transport_options.mustache", libPath, "transport_options.rb");
            filePlan.add("server_configuration.mustache", libPath, "server_configuration.rb");
            filePlan.add("server_variable.mustache", libPath, "server_variable.rb");
            filePlan.add("servers.mustache", libPath, "servers.rb");
            filePlan.add("errors/api_error.mustache", errorsPath, "api_exception.rb");
            filePlan.add("errors/client_error.mustache", errorsPath, "client_exception.rb");
            filePlan.add("errors/server_error.mustache", errorsPath, "server_exception.rb");
            filePlan.add("errors/bad_request_error.mustache", errorsPath, "bad_request_exception.rb");
            filePlan.add("errors/unauthorized_error.mustache", errorsPath, "unauthorized_exception.rb");
            filePlan.add("errors/forbidden_error.mustache", errorsPath, "forbidden_exception.rb");
            filePlan.add("errors/not_found_error.mustache", errorsPath, "not_found_exception.rb");
            filePlan.add("errors/conflict_error.mustache", errorsPath, "conflict_exception.rb");
            filePlan.add("errors/payment_required_error.mustache", errorsPath, "payment_required_exception.rb");
            filePlan.add("errors/method_not_allowed_error.mustache", errorsPath, "method_not_allowed_exception.rb");
            filePlan.add("errors/request_timeout_error.mustache", errorsPath, "request_timeout_exception.rb");
            filePlan.add("errors/gone_error.mustache", errorsPath, "gone_exception.rb");
            filePlan.add("errors/payload_too_large_error.mustache", errorsPath, "payload_too_large_exception.rb");
            filePlan.add("errors/unsupported_media_type_error.mustache", errorsPath, "unsupported_media_type_exception.rb");
            filePlan.add("errors/locked_error.mustache", errorsPath, "locked_exception.rb");
            filePlan.add("errors/not_implemented_error.mustache", errorsPath, "not_implemented_exception.rb");
            filePlan.add("errors/bad_gateway_error.mustache", errorsPath, "bad_gateway_exception.rb");
            filePlan.add("errors/service_unavailable_error.mustache", errorsPath, "service_unavailable_exception.rb");
            filePlan.add("errors/gateway_timeout_error.mustache", errorsPath, "gateway_timeout_exception.rb");
            filePlan.add("errors/unprocessable_entity_error.mustache", errorsPath, "unprocessable_entity_exception.rb");
            filePlan.add("errors/too_many_requests_error.mustache", errorsPath, "too_many_requests_exception.rb");
            filePlan.add("errors/internal_server_error.mustache", errorsPath, "internal_server_error_exception.rb");
            filePlan.add("errors/network_error.mustache", errorsPath, "network_exception.rb");
            filePlan.add("errors/network_timeout_error.mustache", errorsPath, "network_timeout_exception.rb");
            filePlan.add("errors/stream_error.mustache", errorsPath, "stream_exception.rb");
            filePlan.add(
                    "errors/cancelled_error.mustache", errorsPath, "cancelled_exception.rb");
            filePlan.add("errors/response_too_large_error.mustache", errorsPath, "response_too_large_exception.rb");
            filePlan.add("errors/pagination_error.mustache", errorsPath, "pagination_exception.rb");
            filePlan.add("errors/serialization_error.mustache", errorsPath, "serialization_exception.rb");
            filePlan.add("errors/oauth2_server_error.mustache", errorsPath, "oauth2_server_exception.rb");
            filePlan.add("errors/oauth2_token_error.mustache", errorsPath, "oauth2_token_exception.rb");
            filePlan.add("version.mustache", libPath, "version.rb");
            filePlan.add("types.mustache", libPath, "types.rb");
            filePlan.add("header_selector.mustache", libPath, "header_selector.rb");
            filePlan.add("object_serializer.mustache", libPath, "object_serializer.rb");
            filePlan.add("value_serializer.mustache", libPath, "value_serializer.rb");
            filePlan.add("constraint_validator.mustache", libPath, "constraint_validator.rb");
            filePlan.add("trace_context_util.mustache", libPath, "trace_context_util.rb");
            filePlan.add("call_info.mustache", libPath, "call_info.rb");
            filePlan.add("call_outcome.mustache", libPath, "call_outcome.rb");
            filePlan.add("call_hook.mustache", libPath, "call_hook.rb");
            filePlan.add("api_response.mustache", libPath, "api_http_response.rb");
            filePlan.add("api_result.mustache", libPath, "api_result.rb");
            filePlan.add("response_headers.mustache", libPath, "response_headers.rb");
            filePlan.add("api_stream_response.mustache", libPath, "api_stream_response.rb");
            filePlan.add("body_source.mustache", libPath, "body_source.rb");
            filePlan.add("cancellation_token.mustache", libPath, "cancellation_token.rb");
            filePlan.add("byte_stream.mustache", libPath, "byte_stream.rb");
            filePlan.add("stream_body.mustache", libPath, "stream_body.rb");
            filePlan.add("event_stream.mustache", libPath, "event_stream.rb");
            filePlan.add("server_sent_event.mustache", libPath, "server_sent_event.rb");
            filePlan.add("stream_options.mustache", libPath, "stream_options.rb");
            filePlan.add("json_lines_stream.mustache", libPath, "json_lines_stream.rb");
            filePlan.add("sse_stream.mustache", libPath, "sse_stream.rb");
            filePlan.add("page.mustache", libPath, "page.rb");
            filePlan.add("link_header.mustache", libPath, "link_header.rb");
            filePlan.add("paginator.mustache", libPath, "paginator.rb");
            filePlan.add("api_client.mustache", libPath, "api_client.rb");
            filePlan.add("default_api_client.mustache", libPath, "default_api_client.rb");
            filePlan.add("base_api.mustache", Path.of(libPath, "api").toString(), "base_api.rb");
            filePlan.add("authenticator.mustache", Path.of(libPath, "auth").toString(), "authenticator.rb");
            filePlan.add(
                    "auth/all_of_authenticator.mustache",
                    Path.of(libPath, "auth").toString(),
                    "all_of_authenticator.rb");
            filePlan.add(
                    "auth/all_of_http_aware_authenticator.mustache",
                    Path.of(libPath, "auth").toString(),
                    "all_of_http_aware_authenticator.rb");
            filePlan.add("gemfile.mustache", "", "Gemfile");
            filePlan.add("gemspec.mustache", "", resolvedGemName + ".gemspec");
            filePlan.add("rubocop.mustache", "", ".rubocop.yml");
            filePlan.add("steepfile.mustache", "", "Steepfile");
            filePlan.add("vendor_rbs.mustache", "sig", "vendor.rbs");
            filePlan.add("infrastructure_rbs.mustache", "sig", "infrastructure.rbs");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("rakefile.mustache", "", "Rakefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("yardopts.mustache", "", ".yardopts");
            filePlan.add("gitignore.mustache", "", ".gitignore");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* A script outside lib/: the Makefile runs it with -Ilib and the Steepfile's
             * examples target type-checks it against sig/. */
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.rb");
        });
    }

    /**
     * Exposes the package metadata options to the gemspec and the README: the
     * authors (comma separated) and the repository, homepage, documentation and
     * issue-tracker URLs, each as a single-quote-safe literal body so the
     * templates can write it with a triple mustache. The licence is the SPDX
     * {@code licenseId} the shared generator already carries.
     */
    private void putManifestMetadata() {
        final String authors = getPropertyOrDefault("authors", "");
        final List<Map<String, String>> authorList = new ArrayList<>();
        for (final String author : Splitter.on(',').split(authors)) {
            if (!author.trim().isEmpty()) {
                authorList.add(Map.of("name", escapeSingleQuoted(author.trim())));
            }
        }
        additionalProperties.put("authorList", authorList);
        additionalProperties.put("hasAuthorList", !authorList.isEmpty());
        for (final String key :
                new String[] {"repositoryUrl", "homepageUrl", "documentationUrl", "issueTrackerUrl"}) {
            final String value = getPropertyOrDefault(key, "").trim();
            if (value.isEmpty()) {
                // An absent option stays absent: an empty string would still open a section.
                additionalProperties.remove(key);
                continue;
            }
            additionalProperties.put(key, value);
            additionalProperties.put(key + "Literal", escapeSingleQuoted(value));
        }
    }

    /**
     * Names the keyword argument of every client credential (F857). The shared pass lists one
     * entry per security scheme with a camel-case {@code paramName}; Ruby spells an argument in
     * snake case, so each entry gains {@code argName}.
     */
    @Override
    public void processOpenAPI(final io.swagger.v3.oas.models.OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        RubyTemplateValues.putHeader(additionalProperties, docText());
        RubyTemplateValues.putOptions(additionalProperties);
        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> schemes =
                (List<Map<String, Object>>) additionalProperties.get("clientSchemes");
        if (schemes != null) {
            nameCredentialArguments(schemes, this::isReservedWord);
        }
    }

    /**
     * Gives each client credential a Ruby keyword argument name: the snake-case form of the scheme
     * name. A name that is a Ruby keyword, one of the client's own arguments or an earlier
     * credential's name gets the suffix {@code _credential}, then a number, so every argument can
     * be read back as a local variable.
     *
     * @param schemes the shared {@code clientSchemes} entries; each gains {@code argName}
     * @param reserved tells whether a name is a Ruby keyword
     */
    static void nameCredentialArguments(
            final List<Map<String, Object>> schemes,
            final java.util.function.Predicate<String> reserved) {
        final Set<String> taken = new HashSet<>(Arrays.asList("authenticator", "transport_options"));
        for (final Map<String, Object> scheme : schemes) {
            final String base = NamingConvention.SNAKE_CASE.apply(String.valueOf(scheme.get("schemeId")));
            String name = base;
            int counter = 1;
            while (reserved.test(name) || taken.contains(name)) {
                name = base + "_credential" + (counter > 1 ? "_" + counter : "");
                counter++;
            }
            taken.add(name);
            scheme.put("argName", name);
        }
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        RubyClientValues.put(data, key -> data.containsKey(key) ? data.get(key) : additionalProperties.get(key));
        for (int i = 0; i < schemeEnvironmentEntries.size(); i++) {
            final Map<String, Object> entry = schemeEnvironmentEntries.get(i);
            entry.put("separator", i == schemeEnvironmentEntries.size() - 1 ? "" : ",");
        }
        return data;
    }

    @Override
    public void processOpts() {
        super.processOpts();

        moduleName = getPropertyOrDefault(CodegenConstants.MODULE_NAME, moduleName);
        gemName =
                Optional.ofNullable((String) additionalProperties.get(CodegenConstants.GEM_NAME))
                        .orElseGet(() -> NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("[^\\w]+", "")));
        additionalProperties.put(CodegenConstants.GEM_NAME, gemName);
        final String gemVersion =
                versionFromOptionOrSpec("gemVersion", DEFAULT_GEM_VERSION, io.github.mridang.codegen.generators.files.PackageVersions::isGemVersion);
        additionalProperties.put("gemVersion", gemVersion);
        additionalProperties.put("userAgentDefault", gemName + "/" + gemVersion + " (ruby)");
        putManifestMetadata();
        // One row per generated scheme authenticator: its constant and the
        // environment variable each of its credentials falls back to. The
        // generated authenticator test reads it; it is filled while the
        // authenticators are rendered, after the options are processed.
        additionalProperties.put("schemeEnvironmentEntries", schemeEnvironmentEntries);

        // SDK-wide error base. ApiException (and through it the whole HTTP/OAuth
        // error tree) and the serializer errors all subclass this, so a single
        // `rescue <apiErrorParent>` catches every SDK error. When unset, the
        // generator emits its own branded root
        // `<moduleName>::<errorPrefix>Exception < StandardError` unconditionally and
        // roots the whole error tree (ApiException, SerializationException,
        // SchemaMismatchError, OAuth) under it — so callers can rescue that one
        // class to catch HTTP *and* serialization failures, under the same name
        // every other SDK gives its root. An SDK with a hand-written base points
        // this at that class so the two roots collapse into one.
        String apiErrorParent =
                getPropertyOrDefault("apiErrorParent", DEFAULT_API_ERROR_PARENT);
        final boolean customApiErrorParent =
                !DEFAULT_API_ERROR_PARENT.equals(apiErrorParent);
        if (!customApiErrorParent) {
            // No hand-written base supplied: brand our own root rather than
            // leaving the tree at the bare StandardError. The name is absolute:
            // the error files open the gem's module, so a relative
            // `Zitadel::Client::ZitadelError` resolves its first segment
            // lexically and finds the client class `Zitadel::Client::Zitadel`
            // when clientClassName repeats the top-level module's name.
            apiErrorParent =
                    "::" + moduleName + "::Errors::" + additionalProperties.get("errorPrefix") + errorSuffix();
        }
        additionalProperties.put("apiErrorParent", apiErrorParent);

        // The error base (whether our branded `<moduleName>::<errorPrefix>Exception` or a custom
        // hand-written class) lives outside the entrypoint's fixed-order requires,
        // so api_error.rb must load it before evaluating `class ApiException < <parent>`.
        // Make api_error.rb self-sufficient with a `require_relative`. The base
        // lives in the same dir as api_error.rb, so the relative file name is the
        // snake_case of the parent's unqualified class name (Zitadel::Client::
        // ZitadelError -> zitadel_error; PetstoreClient::OpenAPIException ->
        // open_api_error).
        final int sep = apiErrorParent.lastIndexOf("::");
        final String parentSimpleName =
                sep < 0 ? apiErrorParent : apiErrorParent.substring(sep + 2);
        final String apiErrorParentFile = NamingConvention.SNAKE_CASE.apply(parentSimpleName);
        additionalProperties.put("apiErrorParentFile", apiErrorParentFile);
        additionalProperties.put("apiErrorParentSimpleName", parentSimpleName);
        // The branded default root lives inside this gem's module, so we own its
        // RBS declaration too. A custom hand-written base ships its own sig, so
        // suppress ours to avoid a duplicate/conflicting declaration.
        additionalProperties.put("brandedErrorRoot", !customApiErrorParent);

        // Nested-module rendering for files that may be `require`d standalone
        // (e.g. lib/.../version.rb pulled in by the gemspec before Zeitwerk has
        // defined the namespace). A compact `module Zitadel::Client` crashes
        // when `Zitadel` is not yet defined, so emit fully nested modules:
        //   module Zitadel
        //     module Client
        //       VERSION = '...'
        // The parts below let the version template build that nesting generically
        // for any `::`-separated moduleName.
        final java.util.List<String> moduleParts =
            com.google.common.base.Splitter.on("::").splitToList(moduleName);
        final StringBuilder nestedOpen = new StringBuilder();
        final StringBuilder nestedClose = new StringBuilder();
        for (int i = 0; i < moduleParts.size(); i++) {
            nestedOpen.append("  ".repeat(i)).append("module ").append(moduleParts.get(i)).append('\n');
        }
        for (int i = moduleParts.size() - 1; i >= 0; i--) {
            nestedClose.append("  ".repeat(i)).append("end");
            if (i > 0) {
                nestedClose.append('\n');
            }
        }
        // RBS resolves `module Zitadel::Client` only once `Zitadel` itself is
        // declared, so the signatures declare every enclosing module first.
        final StringBuilder parentsRbs = new StringBuilder();
        for (int i = 1; i < moduleParts.size(); i++) {
            parentsRbs.append("module ").append(String.join("::", moduleParts.subList(0, i)))
                    .append("\nend\n\n");
        }
        additionalProperties.put("moduleNameParentsRbs", parentsRbs.toString());
        additionalProperties.put("moduleNameNestedOpen", nestedOpen.toString());
        additionalProperties.put("moduleNameNestedClose", nestedClose.toString());
        additionalProperties.put("moduleNameNestedIndent", "  ".repeat(moduleParts.size()));

        setModelPackage("models");
        setApiPackage("api");

        final String modulePath = NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
        final String libPath = Path.of(LIB_FOLDER, modulePath).toString();

        // Lib-relative require root, mirroring the module nesting (e.g.
        // moduleName "Zitadel::Client" -> "zitadel/client"). This is the path
        // under lib/ where intra-gem files live and MUST be used for `require`
        // statements; gemName (e.g. "zitadel-client") differs whenever the
        // module name has multiple segments and would produce a LoadError.
        additionalProperties.put("modulePath", modulePath.replace('\\', '/'));

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        filePlan.add("client.mustache", libPath, clientClassFile + ".rb");

        // The generator owns the SDK-wide error base file in both cases: the
        // branded default `<moduleName>::<errorPrefix>Exception` and a custom
        // hand-written base (e.g. ZitadelError). Emitting it unconditionally guarantees a single
        // branded root the whole error tree (ApiException, SerializationException,
        // SchemaMismatchError, OAuth) parents under, so one `rescue` catches
        // every SDK error.
        filePlan.add(
                        "errors/error_parent.mustache",
                        Path.of(libPath, "errors").toString(),
                        apiErrorParentFile + ".rb");

        // The Steepfile type-checks the tests whenever any are emitted.
        additionalProperties.put("emitUnitTests", emitUnitTests());
        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            // The dev-dependency manifest: one line per dependency an emitted test
            // imports. Every client keep-lists its own package manifest, so this
            // generator-owned file is the only thing keeping the two in step.
            filePlan.add(
                            "dev_dependencies.mustache",
                            ".openapi-generator",
                            "DEV-DEPENDENCIES");
            filePlan.add("test/test_helper.mustache", "test", "test_helper.rb");
            filePlan.add(
                            "test/default_api_client_unit_test.mustache",
                            "test",
                            "default_api_client_unit_test.rb");
            filePlan.add(
                            "test/transport_options_test.mustache",
                            "test",
                            "transport_options_test.rb");
            filePlan.add(
                            "test/header_selector_test.mustache",
                            "test",
                            "header_selector_test.rb");
            filePlan.add(
                            "test/value_serializer_test.mustache",
                            "test",
                            "value_serializer_test.rb");
            filePlan.add(
                            "test/trace_context_util_test.mustache",
                            "test",
                            "trace_context_util_test.rb");
            filePlan.add(
                            "test/configuration_test.mustache",
                            "test",
                            "configuration_test.rb");
            filePlan.add(
                            "test/call_hook_test.mustache",
                            "test",
                            "call_hook_test.rb");
            filePlan.add(
                            "test/call_hook_recipe_test.mustache",
                            "test",
                            "call_hook_recipe_test.rb");
            filePlan.add(
                            "test/scheme_authenticator_test.mustache",
                            "test",
                            "scheme_authenticator_test.rb");
        });
        // The generated client has no gem_rbs_collection, so steep cannot see Faraday's
        // types from a vendored gem signature the way the real SDKs do. Emit a stub
        // mirroring the gem's surface (and class hierarchy) for every client, so the
        // shipped SDK type-checks on its own whether or not its tests are generated;
        // sig/vendor.rbs still adds the Connection#proxy= reopen the gem omits.
        filePlan.add("faraday_rbs.mustache", "sig", "faraday.rbs");
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(
                            "test/api/pet_api_test.mustache",
                            Path.of("test", "api").toString(),
                            "pet_api_test.rb");
            filePlan.add(
                            "test/api/store_api_test.mustache",
                            Path.of("test", "api").toString(),
                            "store_api_test.rb");
            filePlan.add(
                            "test/default_api_client_test.mustache",
                            "test",
                            "default_api_client_test.rb");
            filePlan.add(
                            "test/object_serializer_test.mustache",
                            "test",
                            "object_serializer_test.rb");
            filePlan.add(
                            "test/base_api_test.mustache",
                            "test",
                            "base_api_test.rb");
            filePlan.add(
                            "test/metadata_test.mustache",
                            "test",
                            "metadata_test.rb");
            filePlan.add(
                            "test/model_doc_test.mustache",
                            "test",
                            "model_doc_test.rb");
            filePlan.add(
                            "test/composed_schema_test.mustache",
                            "test",
                            "composed_schema_test.rb");
            filePlan.add(
                            "test/client_test.mustache",
                            "test",
                            "client_test.rb");
            filePlan.add(
                            "test/api_error_test.mustache",
                            "test",
                            "api_error_test.rb");
            filePlan.add(
                            "test/event_stream_test.mustache",
                            "test",
                            "event_stream_test.rb");
            filePlan.add(
                            "test/api_result_test.mustache",
                            "test",
                            "api_result_test.rb");
            filePlan.add(
                            "test/server_configuration_test.mustache",
                            "test",
                            "server_configuration_test.rb");
            filePlan.add(
                            "test/server_variable_test.mustache",
                            "test",
                            "server_variable_test.rb");
            filePlan.add("test/readme_test.mustache", "test", "readme_test.rb");
            filePlan.add("test/skills_test.mustache", "test", "skills_test.rb");
        });
    }

    /**
     * Records the wire name of the README's {@code format: byte} example
     * property, so the example can build the JSON it deserializes instead
     * of reading an undefined variable.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        putDefaultedTypes(result);
        spellModels(result);
        final Object classname = additionalProperties.get("byteExampleClassname");
        final Object propertyName = additionalProperties.get("byteExamplePropertyName");
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model == null || model.vars == null || !model.classname.equals(classname)) {
                    continue;
                }
                for (final CodegenProperty prop : model.vars) {
                    if (prop.name.equals(propertyName)) {
                        additionalProperties.put("byteExampleBaseName", prop.baseName);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Gives every model the other models its field defaults name ({@code defaultedTypes}), which the model file
     * requires before its class body evaluates the defaults.
     */
    private static void putDefaultedTypes(final Map<String, ModelsMap> models) {
        final List<CodegenModel> decidedModels = new ArrayList<>();
        final Set<String> names = new HashSet<>();
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final Object view = model == null ? null : model.vendorExtensions.get("decided");
                if (view instanceof DecidedModel) {
                    decidedModels.add(model);
                    names.add(((DecidedModel) view).typeName());
                }
            }
        }
        for (final CodegenModel model : decidedModels) {
            ((DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided")))
                    .resolveDefaultedTypes(names);
        }
    }

    /** Puts the superclass of every model and the declaration of every attribute beside them. */
    private void spellModels(final Map<String, ModelsMap> models) {
        final String module = String.valueOf(additionalProperties.get("moduleName"));
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final Object view = model == null ? null : model.vendorExtensions.get("decided");
                if (!(view instanceof DecidedModel)) {
                    continue;
                }
                model.vendorExtensions.put("rubySuperclass", superclassText(((DecidedModel) view).parent()));
                for (final CodegenProperty property : model.vars) {
                    final Object field = property.vendorExtensions.get("decided");
                    if (field instanceof DecidedModel.Field) {
                        property.vendorExtensions.put("rubyAttribute",
                                attributeText((DecidedModel.Field) field, module));
                    }
                }
            }
        }
    }

    /** The superclass of a model class: its parent model, or the plain struct. */
    static String superclassText(@Nullable final String parent) {
        return parent == null || parent.isEmpty() ? "Dry::Struct" : parent;
    }

    /** What follows {@code attribute :} in a model class: the name, the dry type and the default. */
    static String attributeText(final DecidedModel.Field field, final String module) {
        final boolean tuple = field.shape() != null && field.shape().tuple();
        final String instance = "Types::Instance(::" + module + "::Models::" + field.typeText() + ")";
        final String type;
        if (!field.required()) {
            type = (tuple ? instance : "Types::Any") + ".optional.meta(omittable: true)";
        } else if (tuple) {
            type = instance + (field.nullable() ? ".optional" : "");
        } else {
            type = field.nullable() ? "Types::Any" : "Types::Required";
        }
        final String declared = field.defaultText();
        final String fallback = declared == null || declared.isEmpty()
                ? ""
                : ".default(" + (field.emptyDefault() ? field.name() + "_default.freeze" : declared) + ")";
        return field.name() + ", " + type + fallback;
    }

    /** Sentinel return type for a top-level {@code format: byte} response. */
    private static final String BYTE_RETURN_TYPE = "ByteArray";

    /**
     * Re-types a top-level bare {@code format: byte} response so the transport
     * base64-decodes it instead of handing back the raw base64 string.
     *
     * <p>Such a response (a {@code type: string, format: byte} schema carried as
     * {@code application/json}) arrives on the wire as a JSON string literal
     * ({@code "dGVzdC1pbWFnZQ=="}). Its Ruby surface type is {@code String}, but
     * the deserialize path must JSON-parse <em>and</em> base64-decode it to raw
     * bytes. {@code String} is indistinguishable from a plain string response, so
     * we route the deserialize type through the {@code ByteArray} sentinel (which
     * {@code ObjectSerializer#convert_to_type} base64-decodes) while leaving the
     * public method/RBS return type as {@code String}. Nested {@code format: byte}
     * model fields already decode correctly via {@code OPENAPI_FORMATS}; only the
     * top-level bare response needs this. Mirrors the python {@code bytes} /
     * java {@code byte[]} return types.
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> early = (Map<String, Object>) objs.get("operations");
        if (early != null && early.get("operation") != null) {
            for (final CodegenOperation op : (List<CodegenOperation>) early.get("operation")) {
                DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource");
                MultipartFileParts.retypeFileOrBinary(op, false, "BodySource", "Array<BodySource>", "BodySource");
            }
        }
        objs = super.postProcessOperationsWithModels(objs, allModels);
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null) {
            return objs;
        }
        final List<CodegenOperation> ops =
                (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return objs;
        }
        for (final CodegenOperation op : ops) {
            printStreamReturn(op, decidedOperation(op).stream());
            // A top-level byte response: the return schema itself is
            // `format: byte` (not a byte *field* of a model, which decodes via
            // OPENAPI_FORMATS, and not `binary`, which streams as a File).
            if (op.returnProperty != null
                    && "byte".equals(op.returnProperty.dataFormat)
                    && !op.returnProperty.isArray
                    && !op.returnProperty.isMap) {
                if (op.vendorExtensions == null) {
                    op.vendorExtensions = new HashMap<>();
                }
                op.vendorExtensions.put("deserializeReturnType", BYTE_RETURN_TYPE);
            }

            // When an operation declares MORE THAN ONE request content-type
            // (e.g. setPetAvatar's image/jpeg, image/png, application/json) the
            // wire Content-Type collapses to the first declared type
            // (effectiveConsumes) and the remaining types are unreachable. This
            // flag lets the api template emit an OPTIONAL `content_type:` keyword
            // selector so the caller can pick among the declared types; when
            // unset it defaults to the first (current behaviour). Mustache cannot
            // count list elements, so the "two-or-more" decision is computed here
            // in the language-scoped codegen rather than in the template.
            if (offersRequestContentTypeSelector(op)) {
                if (op.vendorExtensions == null) {
                    op.vendorExtensions = new HashMap<>();
                }
                op.vendorExtensions.put("hasMultipleConsumes", true);
            }
            spellSignatureTypes(op);
            spellParameters(op);
            spellCallTail(op);
        }
        return objs;
    }

    /** Puts the RBS spelling of every type the signature file of the operation writes beside the type. */
    @SuppressWarnings("unchecked")
    private void spellSignatureTypes(final CodegenOperation op) {
        final String returnType = toRbsApiType(Objects.requireNonNullElse(op.returnType, ""));
        op.vendorExtensions.put("rbsReturnType", returnType);
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> decided = (Map<String, Object>) decorators;
        final String module = "::" + additionalProperties.get("moduleName") + "::";
        op.vendorExtensions.put("rbsMethodReturn", rbsReturn(op, decided, module, returnType, "void"));
        op.vendorExtensions.put("rbsResultType", rbsReturn(op, decided, module, returnType, "nil"));
        op.vendorExtensions.put("rbsContentTypeParameter",
                op.vendorExtensions.get("hasMultipleConsumes") == null ? "" : ", ?request_content_type: String?");
        op.vendorExtensions.put("rbsServerParameter",
                op.servers == null || op.servers.isEmpty() ? "" : ", ?server: " + decided.get("serverClassName") + "?");
        spellCall(op, decided);
        final Object arguments = decided.get("signatureArgsNoServer");
        if (arguments instanceof List) {
            for (final Map<String, Object> argument : (List<Map<String, Object>>) arguments) {
                argument.put("rbsParameter", rbsParameter(argument));
            }
        }
        final Object pagination = decided.get("pagination");
        if (pagination instanceof Map) {
            final Map<String, Object> paging = (Map<String, Object>) pagination;
            paging.put("rbsItemType",
                    toRbsApiType(String.valueOf(Objects.requireNonNullElse(paging.get("itemType"), ""))));
            paging.put("rbsPagerCursor", rbsPagerCursor(paging));
        }
    }

    /** Puts the text of every signature and call of the operation that depends on a decision beside its parts. */
    @SuppressWarnings("unchecked")
    static void spellCall(final CodegenOperation op, final Map<String, Object> decorators) {
        final boolean choice = op.vendorExtensions.get("hasMultipleConsumes") != null;
        final boolean server = op.servers != null && !op.servers.isEmpty();
        op.vendorExtensions.put("rubyContentTypeParameter", choice ? ", request_content_type: nil" : "");
        op.vendorExtensions.put("rubyContentTypeArgument",
                choice ? ", request_content_type: request_content_type" : "");
        op.vendorExtensions.put("rubyServerParameter", server ? ", server: nil" : "");
        op.vendorExtensions.put("rubyServerArgument", server ? ", server: server" : "");
        op.vendorExtensions.put("rubyRequestContentType", choice
                ? "resolved_content_type"
                : "'" + Objects.requireNonNullElse(decorators.get("effectiveConsumes"), "") + "'");
        final Object paging = decorators.get("pagination");
        final Object cursor = paging instanceof Map ? ((Map<?, ?>) paging).get("requestParamName") : null;
        for (final String key : List.of("signatureArgs", "signatureArgsNoServer")) {
            final Object list = decorators.get(key);
            if (list instanceof List) {
                for (final Map<String, Object> argument : (List<Map<String, Object>>) list) {
                    spellArgument(argument, cursor, hasOptionParameters(decorators));
                }
            }
        }
    }

    private static boolean hasOptionParameters(final Map<String, Object> decorators) {
        return Boolean.TRUE.equals(decorators.get("hasOptionsParam"));
    }

    /** The texts of one signature argument: its forwarding to a page and its documentation. */
    static void spellArgument(
            final Map<String, Object> argument, @Nullable final Object cursor, final boolean optionParameters) {
        final Object name = argument.get("paramName");
        final boolean options = Boolean.TRUE.equals(argument.get("isOptions"));
        final boolean optional = Boolean.TRUE.equals(argument.get("nullable"));
        argument.put("rubyCursorArgument",
                options ? "paged_options.copy_with(" + cursor + ": page_cursor)" : String.valueOf(name));
        if (options) {
            final Object type = argument.get("dataType");
            argument.put("rubyPagedOptions", optional ? "options || Options::" + type + ".new" : "options");
            argument.put("rubyOptionsDoc", "[" + type
                    + "] per-call options: the optional timeout, headers and max_retries"
                    + (optionParameters ? ", plus the query, header, form and cookie parameters" : ""));
        }
    }

    /** Puts the Ruby expressions that write each parameter of the operation into the request beside it. */
    private void spellParameters(final CodegenOperation op) {
        final String module = "::" + additionalProperties.get("moduleName") + "::";
        for (final List<CodegenParameter> parameters : List.of(
                op.pathParams, op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            for (final CodegenParameter parameter : parameters) {
                parameter.vendorExtensions.put("ruby", parameterTexts(parameter, module));
            }
        }
    }

    /**
     * How one parameter is written into a request, by where the text is printed.
     *
     * @param parameter the parameter, with its decided view attached
     * @param module the qualifier of the SDK's own classes, as {@code ::Module::}
     * @return the texts, by name
     */
    static Map<String, String> parameterTexts(final CodegenParameter parameter, final String module) {
        final DecidedParameter decided = (DecidedParameter) Objects.requireNonNull(
                parameter.vendorExtensions.get("decided"));
        final String name = parameter.paramName;
        final String serializer = module + "ValueSerializer.";
        final Object wire = parameter.vendorExtensions.get("wireLiteral");
        final String styling = "nil, '" + Objects.requireNonNullElse(parameter.style, "") + "', "
                + parameter.isExplode + ").to_s";
        final String content = module + "ObjectSerializer.serialize(";
        final Map<String, String> texts = new HashMap<>();
        final String value = encodedValue(parameter, decided.valueBase64(), module, "options." + name);
        texts.put("value", value);
        texts.put("orValueMissing", decided.queryRequiredNullable() ? "" : " || options." + name + ".nil?");
        texts.put("allowReserved", String.valueOf(decided.allowReserved()));
        final boolean formAllowReserved = Boolean.TRUE.equals(decided.valueFormAllowReserved());
        texts.put("formAllowReserved", String.valueOf(formAllowReserved));
        final String format = decided.valueCollectionFormat();
        texts.put("collectionFormat",
                format == null || format.isEmpty() ? "nil" : ":" + parameter.collectionFormat);
        texts.put("formValue", formValue(decided, formAllowReserved, serializer,
                encodedValue(parameter, decided.valueBase64(), module, "options&." + name)));
        texts.put("optionalFormValue", formValue(decided, formAllowReserved, serializer, value));
        texts.put("headerValue", decided.queryContent()
                ? content + "options." + name + ")"
                : serializer + "serialize_styled('" + wire + "', " + value + ", :header, '"
                        + parameter.dataType + "', " + styling);
        texts.put("cookieValue", decided.queryContent()
                ? serializer + "encode_content_cookie(" + content + "options." + name + "))"
                : serializer + "serialize_styled('" + wire + "', options." + name + ", :cookie, '"
                        + parameter.dataType + "', " + styling);
        texts.put("pathPlaceholder", "{" + wire + "}");
        final String styledPath = serializer + "serialize_styled('" + wire + "', "
                + encodedValue(parameter, parameter.isByteArray, module, name) + ", :path, '"
                + parameter.dataType + "', " + styling;
        texts.put("pathValue", decided.queryContent()
                ? serializer + "encode_path_segment(" + content + name + "))"
                : decided.pathAllowReserved() ? serializer + "allow_reserved_in_path(" + styledPath + ")" : styledPath);
        return texts;
    }

    private static String encodedValue(
            final CodegenParameter parameter, final boolean base64, final String module, final String value) {
        if (base64) {
            return module + "ObjectSerializer.encode_base64_param(" + value + ")";
        }
        return parameter.isUuid ? module + "ObjectSerializer.validate_uuid(" + value + ")" : value;
    }

    private static String formValue(
            final DecidedParameter decided,
            final boolean allowReserved,
            final String serializer,
            final String value) {
        final String reserved = allowReserved ? serializer + "maybe_allow_reserved(" + value + ", true)" : value;
        if (!isTruthy(decided.valuePartEncoded())) {
            return reserved;
        }
        final Object type = decided.valuePartContentType();
        final StringBuilder headers = new StringBuilder();
        final Object declared = decided.valuePartHeaders();
        if (declared instanceof List) {
            for (final Object header : (List<?>) declared) {
                final Map<?, ?> entry = (Map<?, ?>) header;
                headers.append(headers.length() == 0 ? "" : ", ")
                        .append("['").append(entry.get("name")).append("', '").append(entry.get("value")).append("']");
            }
        }
        return serializer + "encoded_part(" + reserved + ", "
                + (isTruthy(type) ? "'" + type + "'" : "nil") + ", [" + headers + "])";
    }

    private static boolean isTruthy(@Nullable final Object value) {
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    /** Puts the arguments that close the request call of the operation beside it. */
    private void spellCallTail(final CodegenOperation op) {
        final Object view = op.vendorExtensions.get("decidedCall");
        if (!(view instanceof DecidedCall)) {
            return;
        }
        final DecidedCall call = (DecidedCall) view;
        op.vendorExtensions.put("rubyDocReturn", docReturnText(op, call));
        op.vendorExtensions.put("rubyInvokeMethod",
                call.callStreamsBinary() ? "invoke_api_for_stream" : "invoke_api_for_result");
        op.vendorExtensions.put("rubySuccessType", successTypeText(op, call));
        op.vendorExtensions.put("rubyAuthenticator", authenticatorText(
                call, "::" + additionalProperties.get("moduleName") + "::"));
        op.vendorExtensions.put("rubySpecOperationId", escapeSingleQuoted(
                op.operationIdOriginal == null || op.operationIdOriginal.isEmpty()
                        ? String.valueOf(op.operationId)
                        : op.operationIdOriginal));
        final Object decorators = op.vendorExtensions.get("op");
        op.vendorExtensions.put("rubyStreamItemType", call.callStreamTyped() && decorators instanceof Map
                ? "'" + ((Map<?, ?>) decorators).get("streamItem") + "'"
                : "nil");
        op.vendorExtensions.put("rubyStreamTerminator",
                Boolean.TRUE.equals(additionalProperties.get("hasSseTerminator"))
                        ? "'" + additionalProperties.get("sseTerminator") + "'"
                        : "nil");
    }

    /** The type the documentation of an operation's method says it returns. */
    static String docReturnText(final CodegenOperation op, final DecidedCall call) {
        if (op.isResponseFile) {
            return "StringIO";
        }
        return call.callReturns() ? op.returnType : "nil";
    }

    /** What an operation decodes its response as: a type name, nothing, or a type per success status. */
    static String successTypeText(final CodegenOperation op, final DecidedCall call) {
        if (call.callMultipleSuccesses()) {
            final List<String> entries = new ArrayList<>();
            final Object responses = call.callSuccessResponses();
            if (responses instanceof List) {
                for (final Object response : (List<?>) responses) {
                    final Map<?, ?> success = (Map<?, ?>) response;
                    final Object status = success.get("statusCode");
                    final String key = Boolean.TRUE.equals(success.get("isRange"))
                            ? "'" + status + "'"
                            : String.valueOf(status);
                    entries.add(key + " => '" + success.get("returnType") + "'");
                }
            }
            return "{ " + String.join(", ", entries) + " }";
        }
        final Object retyped = op.vendorExtensions.get("deserializeReturnType");
        if (retyped != null) {
            return "'" + retyped + "'";
        }
        return call.callReturns() ? "'" + op.returnType + "'" : "nil";
    }

    /** How an operation selects the authenticator of its request. */
    static String authenticatorText(final DecidedCall call, final String module) {
        if (!call.callNamesSchemes()) {
            return call.callAnonymous() ? module + "Api::BaseApi::NO_AUTH" : "nil";
        }
        if (!call.callCombinesSchemes()) {
            return "scheme_authenticator(" + quotedSchemes(call.callSchemeOrder()) + ")";
        }
        final List<String> alternatives = new ArrayList<>();
        final Object declared = call.callSecurityAlternatives();
        if (declared instanceof List) {
            for (final Object alternative : (List<?>) declared) {
                alternatives.add("[" + quotedSchemes(((Map<?, ?>) alternative).get("schemeIds")) + "]");
            }
        }
        return "requirement_authenticator(" + String.join(", ", alternatives) + ")";
    }

    private static String quotedSchemes(@Nullable final Object schemes) {
        final List<String> quoted = new ArrayList<>();
        if (schemes instanceof List) {
            for (final Object scheme : (List<?>) schemes) {
                quoted.add("'" + escapeSingleQuoted(String.valueOf(((Map<?, ?>) scheme).get("schemeId"))) + "'");
            }
        }
        return String.join(", ", quoted);
    }

    /** How this language writes the arguments of an operation's signature and of a page request. */
    @Override
    protected ArgumentSyntax argumentSyntax() {
        return new ArgumentSyntax()
                .form("parameter", "*", "%{name}")
                .form("parameter", "body?", "%{name} = nil")
                .form("parameter", "options?", "%{name} = nil")
                .form("pageArgument", "*", "%{name}")
                .form("pageArgument", "options", "paged_options");
    }

    /** One argument of a signature as the signature file declares it. */
    String rbsParameter(final Map<String, Object> argument) {
        final String dataType = String.valueOf(Objects.requireNonNullElse(argument.get("dataType"), ""));
        final Object name = argument.get("paramName");
        final boolean optional = Boolean.TRUE.equals(argument.get("nullable"));
        if (Boolean.TRUE.equals(argument.get("isOptions"))) {
            return optional ? "?Options::" + dataType + "? options" : "Options::" + dataType + " options";
        }
        if (Boolean.TRUE.equals(argument.get("isBody"))) {
            return toRbsApiType(dataType) + (optional ? "? " : " ") + name;
        }
        return Boolean.TRUE.equals(argument.get("isPath")) ? toRbsApiType(dataType) + " " + name : "";
    }

    /** What a method of the operation returns in the signature file; {@code nothing} when it returns no value. */
    static String rbsReturn(
            final CodegenOperation op,
            final Map<String, Object> decorators,
            final String module,
            final String returnType,
            final String nothing) {
        if (Boolean.TRUE.equals(decorators.get("streamsBinary"))) {
            return module + "ByteStream";
        }
        if (op.isResponseFile) {
            return "::StringIO";
        }
        return op.returnType == null || op.returnType.isEmpty() ? nothing : returnType;
    }

    /** The cursor type of the paginator an operation returns: what its next page is asked for by. */
    String rbsPagerCursor(final Map<String, Object> paging) {
        if (Boolean.TRUE.equals(paging.get("isToken")) || Boolean.TRUE.equals(paging.get("isId"))) {
            return toRbsApiType(String.valueOf(Objects.requireNonNullElse(paging.get("cursorType"), "")));
        }
        if (Boolean.TRUE.equals(paging.get("isOffset")) || Boolean.TRUE.equals(paging.get("isPage"))) {
            return "Integer";
        }
        return Boolean.TRUE.equals(paging.get("isUrlPaged")) ? "nil" : "";
    }

    /** A streamed success response is returned as the stream type that carries it (D119). */
    @SuppressWarnings("unchecked")
    static void printStreamReturn(final CodegenOperation op, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        if (!stream.binary() && !stream.events()) {
            return;
        }
        op.returnType = stream.binary() ? "ByteStream" : stream.sse() ? "SseStream" : "JsonLinesStream";
        op.returnBaseType = op.returnType;
        op.isResponseFile = false;
    }

    /**
     * Registers the authenticator tests, each only when the spec's security
     * schemes produce the authenticator it exercises. Registered here, not in
     * processOpts: the scheme flags are only set once the spec is parsed.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.DEVICE_AUTHORIZATION, () -> {
            /* D191: one constant per file, so the device authorization value has a file of its own. */
            filePlan.add(
                    "auth/oauth/device_authorization.mustache", getOAuthDir(), "device_authorization.rb");
        });
        filePlan.when(FileCondition.TESTS, () -> {
        addTestIf(FileCondition.BEARER, "bearer_authenticator_test");
        addTestIf(FileCondition.API_KEY, "api_key_authenticator_test");
        addTestIf(FileCondition.BASIC, "basic_authenticator_test");
        addTestIf(FileCondition.ANY_OAUTH_OR_OPENID, "oauth2_token_manager_test");
        addTestIf(FileCondition.AUTHORIZATION_CODE, "oauth2_auth_code_authenticator_test",
                "oauth2_authorization_code_authenticator_test");
        addTestIf(FileCondition.IMPLICIT, "oauth2_implicit_authenticator_test");
        addTestIf(FileCondition.CLIENT_CREDENTIALS, "oauth2_client_credentials_authenticator_test");
        addTestIf(FileCondition.PASSWORD, "oauth2_password_authenticator_test");
        addTestIf(FileCondition.OPENID_CONNECT, "openid_connect_authenticator_test");
        });
    }

    private void addTestIf(FileCondition condition, String template) {
        addTestIf(condition, template, template);
    }

    private void addTestIf(FileCondition condition, String template, String file) {
        filePlan.when(condition, () -> {
            filePlan.add("test/" + template + ".mustache", "test", file + ".rb");
        });
    }

    /** An RBS generic is written with square brackets: an array is {@code Array[T]}, a set {@code Set[T]}. */
    @Override
    protected String docArrayType(String item, @Nullable String container, boolean parameter) {
        return (container != null && container.startsWith("Set") ? "Set[" : "Array[") + item + "]";
    }

    @Override
    protected String docMapType(String value, boolean parameter) {
        return "Hash[String, " + value + "]";
    }

    /** RBS spells "any value" as {@code untyped}; {@code mixed} is not an RBS type. */
    @Override
    protected String docUntypedValueType() {
        return "untyped";
    }

    /** A leaf of a documentation type is its RBS type. */
    @Override
    protected String docLeafType(@Nullable String dataType, Map<String, Object> vendorExtensions) {
        return io.github.mridang.codegen.generators.model.RbsSpelling.of(dataType);
    }

    /** {@inheritDoc} */
    @Override
    protected boolean shouldEscapeQuotationMark() {
        return false;
    }

    /**
     * Overrides the base class because Ruby's block comment is the
     * {@code =begin}/{@code =end} pair. An interpolation sequence (a hash
     * followed by an opening brace) is left as written: the templates put
     * spec text only in line comments and single-quoted literals, where it
     * does not interpolate. Cannot be standardized because other languages
     * use C-style block comments (handled by the base class).
     */
    @Override
    public String escapeUnsafeCharacters(String input) {
        return input.replace("=end", "=_end").replace("=begin", "=_begin");
    }

    /**
     * Overrides the base class to add RBS type-conversion
     * lambdas that quote Ruby text and write Ruby numbers.
     */
    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "rubyQuoted",
                        (fragment, writer) -> writer.write(escapeSingleQuoted(fragment.execute())))
                ;
    }

    /**
     * Escapes text for a Ruby single-quoted string literal, where only a
     * backslash and the single quote itself are escape sequences. Cannot be
     * standardized because the other languages quote differently.
     */
    static String escapeSingleQuoted(String input) {
        return input.replace("\\", "\\\\").replace("'", "\\'");
    }

    /**
     * Renders a raw string as a Ruby string literal that evaluates to exactly
     * that string. A single-quoted literal is used unless the text holds a
     * control character, which only a double-quoted literal can spell as an
     * escape sequence. Cannot be standardized because the other languages
     * quote and escape differently.
     */
    static String toRubyStringLiteral(String text) {
        boolean hasControl = false;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < 0x20 || text.charAt(i) == 0x7F) {
                hasControl = true;
                break;
            }
        }
        if (!hasControl) {
            return "'" + escapeSingleQuoted(text) + "'";
        }
        final StringBuilder sb = new StringBuilder(text.length() + 8).append('"');
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '"') {
                sb.append("\\\"");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else if (c < 0x20 || c == 0x7F) {
                sb.append(String.format(java.util.Locale.ROOT, "\\u{%X}", (int) c));
            } else if (c == '#' && i + 1 < text.length() && "{$@".indexOf(text.charAt(i + 1)) >= 0) {
                sb.append("\\#");
            } else {
                sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    /**
     * Turns an arbitrary spec value into a legal Ruby constant name: upper
     * case, every non-identifier character replaced by an underscore, and a
     * leading letter guaranteed. Cannot be standardized because constant
     * naming rules are Ruby-specific.
     */
    static String toRubyConstantName(String input) {
        final String cleaned = input.toUpperCase(java.util.Locale.ROOT)
                .replaceAll("[^A-Z0-9_]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        if (cleaned.isEmpty()) {
            return "EMPTY";
        }
        return Character.isDigit(cleaned.charAt(0)) ? "N" + cleaned : cleaned;
    }

    /**
     * Escapes spec text for the single-quoted Ruby literals the templates
     * emit: a backslash and a single quote are escaped, a double quote and
     * {@code #{...}} are left as written because single-quoted strings do
     * not interpolate. Cannot be standardized because the other languages
     * quote differently.
     */
    @Nullable
    @Override
    public String escapeText(@Nullable String input) {
        if (input == null) {
            return null;
        }
        final String flattened = input.replaceAll("[\\t\\n\\r]", " ");
        return escapeSingleQuoted(flattened).replace("=end", "=_end").replace("=begin", "=_begin");
    }


    /*
     * Overrides the base class to move {@code .rbs} type-signature
     * files from {@code lib/} to {@code sig/} as required by Ruby's
     * Steep type-checking tooling. The base class handles this via
     * {@link WithTypeSignatureSupport} dispatch.
     */

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        final String modulePath =
                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
        return Path.of(LIB_FOLDER, modulePath, "auth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".rb";
    }

    /**
     * Renders a per-scheme authenticator Ruby source file using
     * the scheme_authenticator.mustache template.
     *
     * <p>Every scheme reads its own credentials from the environment (F862): a
     * value given to the constructor wins, then the scheme's own variable
     * ({@code envVars}, one per credential), read once when the authenticator is
     * built, an empty variable counting as unset. The wrapper hands the variable
     * names to its base for a bearer, basic or API-key scheme, and resolves them
     * itself for an OAuth one, which fails with {@code ArgumentError} when a
     * credential is missing.
     */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        // The scheme authenticators are written before processOpenAPI returns, and they open with the header.
        RubyTemplateValues.putHeader(additionalProperties, docText());
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("isOAuth", spec.isOAuth());
        ctx.put("imports", List.of());
        final Map<String, String> envByParam = environmentByParameter(ctx);
        final SchemeConstructor ctor = schemeConstructor(spec, envByParam);
        ctx.put("constructorSignature", ctor.signature);
        ctx.put("superArgs", ctor.superArgs);
        ctx.put("resolutions", ctor.resolutions);
        ctx.put("superArgs", ctor.superArgs);
        ctx.put("rbsSignature", ctor.rbsSignature);
        final Object metadataUrl = ctx.get("oauth2MetadataUrl");
        if (metadataUrl != null) {
            ctx.put("metadataUrlLiteral", toRubyStringLiteral(String.valueOf(metadataUrl)));
        }
        final Map<String, Object> entry = new HashMap<>();
        /* D190: authscheme700 reads the metadata URL constant of the first scheme that declares one. */
        entry.put(
                "metadataUrlTest",
                metadataUrl != null
                        && claimFirstScheme("metadata_url", spec));
        entry.put("metadataUrlLiteral", ctx.get("metadataUrlLiteral"));
        entry.put("className", ctx.get("className"));
        entry.put("namespace", spec.isOAuth() ? "Auth::OAuth" : "Auth");
        entry.put("isOAuth", spec.isOAuth());
        entry.put("baseClass", spec.baseClass());
        final List<Map<String, String>> credentials = new ArrayList<>();
        for (final Map.Entry<String, String> e : envByParam.entrySet()) {
            credentials.add(Map.of("name", e.getKey(), "envName", e.getValue(),
                    "separator", credentials.size() == envByParam.size() - 1 ? "" : ", "));
        }
        entry.put("credentials", credentials);
        /* D191: authoauthtwodevice706 builds the first device authorization wrapper. */
        final boolean device = spec.kind() == SchemeKind.DEVICE_AUTHORIZATION;
        entry.put(
                "deviceTest",
                device && claimFirstScheme("device", spec));
        if (device) {
            entry.put("deviceFile", NamingConvention.SNAKE_CASE.apply(String.valueOf(ctx.get("className"))));
            entry.put("deviceAuthorizationUrl", spec.authorizationUrl());
            entry.put("deviceTokenUrl", spec.tokenUrl());
            entry.put("deviceScopes", formatRubyScopes(spec.scopes()));
        }
        entry.put("deviceTests", io.github.mridang.codegen.generators.OptionalBlock.when(
                Boolean.TRUE.equals(entry.get("deviceTest"))));
        entry.put("metadataUrlTests", io.github.mridang.codegen.generators.OptionalBlock.when(
                Boolean.TRUE.equals(entry.get("metadataUrlTest"))));
        entry.put("firstEnvName", credentials.isEmpty() ? "" : credentials.get(0).get("envName"));
        if (spec.isPrimary()) {
            schemeEnvironmentEntries.add(entry);
        }
        RubyClientValues.putScheme(ctx);
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /**
     * The environment variable of each credential of one scheme, keyed by the
     * constructor parameter's snake_case name, from the {@code envVars} the
     * shared generator puts in the scheme's context.
     */
    private static Map<String, String> environmentByParameter(Map<String, Object> ctx) {
        final Map<String, String> byParam = new LinkedHashMap<>();
        final Object envVars = ctx.get("envVars");
        if (!(envVars instanceof List<?>)) {
            return byParam;
        }
        for (final Object entry : (List<?>) envVars) {
            final Map<?, ?> row = (Map<?, ?>) entry;
            byParam.put(
                    NamingConvention.SNAKE_CASE.apply(String.valueOf(row.get("field"))),
                    String.valueOf(row.get("envName")));
        }
        return byParam;
    }

    /** The constructor of one scheme authenticator, as the templates print it. */
    private static final class SchemeConstructor {
        private final String signature;
        private final String rbsSignature;
        private final List<String> superArgs;
        private final List<String> resolutions;

        private SchemeConstructor(
                String signature,
                String rbsSignature,
                List<String> superArgs,
                List<String> resolutions) {
            this.signature = signature;
            this.rbsSignature = rbsSignature;
            this.superArgs = superArgs;
            this.resolutions = resolutions;
        }
    }

    private SchemeConstructor schemeConstructor(
            SchemeAuthSpec spec, Map<String, String> envByParam) {
        final List<String> superArgs = new ArrayList<>(RubySchemeArguments.SUPER.of(spec));
        final List<String> resolutions = new ArrayList<>();
        final StringBuilder signature = new StringBuilder("host");
        final StringBuilder rbs = new StringBuilder("String host");
        final String base = spec.baseClass();
        if ("BearerAuthenticator".equals(base)) {
            signature.append(", token = nil, token_provider: nil, env: ENV");
            rbs.append(", ?String? token, ?token_provider: (^() -> String)?, ?env: untyped");
            superArgs.add("token_provider: token_provider");
            superArgs.add("env: env");
            superArgs.add("token_env: " + rubyLiteral(envByParam.get("token")));
        } else if ("BasicAuthenticator".equals(base) || "DigestAuthenticator".equals(base)) {
            signature.append(", username = nil, password = nil, env: ENV");
            rbs.append(", ?String? username, ?String? password, ?env: untyped");
            superArgs.add("env: env");
            superArgs.add("username_env: " + rubyLiteral(envByParam.get("username")));
            superArgs.add("password_env: " + rubyLiteral(envByParam.get("password")));
        } else if ("ApiKeyAuthenticator".equals(base)) {
            signature.append(", api_key = nil, env: ENV");
            rbs.append(", ?String? api_key, ?env: untyped");
            superArgs.add("env: env");
            superArgs.add("api_key_env: " + rubyLiteral(envByParam.get("api_key")));
        } else {
            for (final Map.Entry<String, String> param : envByParam.entrySet()) {
                signature.append(", ").append(param.getKey()).append(" = nil");
                rbs.append(", ?String? ").append(param.getKey());
                resolutions.add(
                        param.getKey()
                                + " = require_credential("
                                + param.getKey()
                                + ", "
                                + rubyLiteral(param.getValue())
                                + ", "
                                + rubyLiteral(param.getKey())
                                + ", env)");
            }
            signature.append(", env: ENV");
            rbs.append(", ?env: untyped");
        }
        return new SchemeConstructor(signature.toString(), rbs.toString(), superArgs, resolutions);
    }

    private static String rubyLiteral(@Nullable String text) {
        return "'" + Objects.toString(text, "") + "'";
    }

    /**
     * Writes the RBS signature of a scheme authenticator, whose constructor
     * takes the optional credentials and the {@code env} seam.
     */
    @Override
    protected void postWriteSchemeAuthenticator(SchemeAuthSpec spec, String writtenPath) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("isOAuth", spec.isOAuth());
        final Map<String, String> envByParam = environmentByParameter(ctx);
        ctx.put("rbsSignature", schemeConstructor(spec, envByParam).rbsSignature);
        RubyClientValues.putScheme(ctx);
        final int lastDot = writtenPath.lastIndexOf('.');
        final String companionPath =
                (lastDot >= 0 ? writtenPath.substring(0, lastDot) : writtenPath)
                        + getSignatureFileExtension();
        writeFile(companionPath, renderOptionsTemplate(getAuthenticatorSignatureTemplate(), ctx));
        postProcessFile(Path.of(companionPath).toFile(), "source");
    }

    static String formatRubyScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                RubyModelDescriptor.DESCRIPTOR::stringLiteral);
    }


    /**
     * Puts an underscore after every third digit counted from the right, of a whole number such as
     * {@code -9000000000} (which gives {@code -9_000_000_000}). A regular expression for the groups
     * recursed once per group, so a long literal overflowed the stack; this is one pass.
     */
    static String groupThousands(String number) {
        final StringBuilder grouped = new StringBuilder(number.length() + number.length() / 3);
        for (int i = 0; i < number.length(); i++) {
            final char c = number.charAt(i);
            grouped.append(c);
            final int digitsAfter = number.length() - 1 - i;
            if (c >= '0' && c <= '9' && digitsAfter > 0 && digitsAfter % 3 == 0) {
                grouped.append('_');
            }
        }
        return grouped.toString();
    }

    /**
     * Groups the digits of a whole-number literal of five or more digits with {@code _}, the
     * form Style/NumericLiterals asks for (9_000_000_000); the value is unchanged.
     */
    static String rubyNumberLiteral(String literal) {
        final String text = literal.trim();
        return text.matches("-?\\d{5,}") ? groupThousands(text) : text;
    }

    /**
     * Converts a Ruby type string to its RBS equivalent for use
     * in API return-type signatures, qualifying non-primitive
     * types with the Models:: namespace and replacing generics
     * syntax.
     */
    private String toRbsApiType(@Nullable String type) {
        return Optional.ofNullable(type)
                .map(
                        t ->
                                io.github.mridang.codegen.generators.model.RbsSpelling.word(
                                                io.github.mridang.codegen.generators.model.RbsSpelling.word(
                                                        qualifyModelTypes(t),
                                                        "Boolean",
                                                        "bool"),
                                                "Object",
                                                "untyped")
                                        .replace("<", "[")
                                        .replace(">", "]"))
                .orElse("void");
    }

    /**
     * Walks a type string token-by-token, qualifying each
     * non-primitive type with the {@code Models::} prefix so
     * that RBS signatures resolve correctly within the gem
     * namespace.
     */
    private String qualifyModelTypes(String type) {
        final StringBuilder result = new StringBuilder();
        final StringBuilder token = new StringBuilder();
        for (int i = 0; i < type.length(); i++) {
            final char c = type.charAt(i);
            if (c == '<' || c == '>' || c == ',' || c == ' ') {
                if (token.length() > 0) {
                    result.append(qualifySingleType(token.toString()));
                    token.setLength(0);
                }
                result.append(c);
            } else {
                token.append(c);
            }
        }
        if (token.length() > 0) {
            result.append(qualifySingleType(token.toString()));
        }
        return result.toString();
    }

    /**
     * Prefixes a single type name with {@code Models::} unless
     * it is a language-specific primitive that needs no
     * qualification.
     */
    private String qualifySingleType(String type) {
        if (languageSpecificPrimitives.contains(type)) {
            return type;
        }
        if ("BodySource".equals(type)) {
            return "::" + Optional.ofNullable((String) additionalProperties.get(CodegenConstants.MODULE_NAME))
                    .orElse(moduleName) + "::BodySource";
        }
        return "Models::" + type;
    }

    /** {@inheritDoc} */
    @Override
    protected String serverEnumMemberName(String name) {
        return toRubyConstantName(name);
    }

    /** How the constraint validator of the language is written. */
    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .functionName(NamingConvention.SNAKE_CASE::apply)
                .patternName((model, property) -> (NamingConvention.SNAKE_CASE.apply(model) + "_" + property)
                        .toUpperCase(java.util.Locale.ROOT))
                .limitLiteral(BetterRubyCodegen::rubyNumberLiteral);
    }

    /**
     * Whether the operation gets a {@code _pages} method. A paged operation's Options object can
     * copy itself with other values, so every page is sent with its own cursor.
     */
    private static boolean hasPagesMethod(final CodegenOperation op) {
        final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        return decorators instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) decorators).get("hasPagesMethod"));
    }

    /** {@inheritDoc} */
    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final CodegenOperation op = options.operation();
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        // Every model the decided types of the parameters name is required.
        final List<String> modelRequires = new ArrayList<>();
        for (final CodegenParameter p : optionsParams) {
            for (final String model : decidedModels(p)) {
                final String req =
                        "require_relative '../../models/" + NamingConvention.SNAKE_CASE.apply(model) + "'";
                if (!modelRequires.contains(req)) {
                    modelRequires.add(req);
                }
            }
        }

        final StringBuilder sig = new StringBuilder();
        boolean first = true;
        for (final CodegenParameter p : optionsParams) {
            if (!p.required) continue;
            if (!first) sig.append(", ");
            first = false;
            sig.append(p.paramName).append(":");
        }
        for (final CodegenParameter p : optionsParams) {
            if (p.required) continue;
            if (!first) sig.append(", ");
            first = false;
            sig.append(p.paramName).append(": nil");
        }
        // The per-call request options, on every Options object: a timeout in
        // milliseconds, extra headers, a retry count and a raw query that apply
        // to this call alone (nil keeps the client's value). There is no
        // per-call authenticator (F857): an operation uses the credential of
        // the scheme its spec names, held by the client.
        if (!first) sig.append(", ");
        sig.append("timeout: nil, headers: nil, max_retries: nil, raw_query: nil");

        // Single grouped attr_accessor line (Style/AccessorGrouping): all
        // option params plus the per-call request options.
        final StringBuilder accessors = new StringBuilder();
        boolean firstAcc = true;
        for (final CodegenParameter p : optionsParams) {
            if (!firstAcc) accessors.append(", ");
            firstAcc = false;
            accessors.append(':').append(p.paramName);
        }
        if (!firstAcc) accessors.append(", ");
        accessors.append(":timeout, :headers, :max_retries, :raw_query");

        context.put("moduleName", moduleName);
        context.put("hasAnyRequired", context.get("hasRequiredParams"));
        context.put("initializeSignature", sig.toString());
        context.put("accessorList", accessors.toString());
        context.put("modelRequires", modelRequires);
        context.put("hasModelRequires", !modelRequires.isEmpty());
        generateOptionsRbsFile(op, optionsParams, options.className());
        return true;
    }

    /**
     * Qualifies an RBS type string with the {@code Models::} prefix for every model the
     * decided type of the parameter names, at any depth: a model that is the value of a map
     * is qualified like a model that is the whole type.
     */
    static String qualifyRbsModels(String rbsType, Collection<String> models) {
        String qualified = rbsType;
        for (final String model : models) {
            qualified = Pattern.compile("(?<![\\w:])" + Pattern.quote(model) + "\\b")
                    .matcher(qualified)
                    .replaceAll(Matcher.quoteReplacement("Models::" + model));
        }
        return qualified;
    }

    /**
     * The RBS type of an Options field. An uploaded file is read, never
     * reopened by path, so any readable IO is accepted, an in-memory StringIO
     * included, not just a File.
     */
    private String optionRbsType(CodegenParameter p) {
        if (p.dataType != null && p.dataType.contains("BodySource")) {
            /* A multipart file part (D234) is the SDK's BodySource, not a model. */
            return io.github.mridang.codegen.generators.model.RbsSpelling.of(p.dataType).replaceAll("\\bBodySource\\b", qualifySingleType("BodySource"));
        }
        final String rbsType = qualifyRbsModels(String.valueOf(p.vendorExtensions.get("docType")), decidedModels(p));
        final boolean upload = p.isFile || p.isBinary
                || (p.items != null && (p.items.isFile || p.items.isBinary));
        final String type =
                upload ? rbsType.replaceAll("\\bFile\\b", "(::IO | ::StringIO)") : rbsType;
        // A required nullable query parameter keeps its keyword required but
        // accepts nil: the RBS type is the nullable form of the type.
        return isRequiredNullableQuery(p) ? type + "?" : type;
    }

    /**
     * Generates the RBS type-signature file for an Options class.
     * The file is written alongside the source file and relocated
     * to {@code sig/} by {@link #postProcessFile}.
     */
    private void generateOptionsRbsFile(
            CodegenOperation op,
            List<CodegenParameter> optionsParams,
            String className) {
        final List<Map<String, Object>> params = new ArrayList<>();
        for (final CodegenParameter p : optionsParams) {
            final Map<String, Object> param = new HashMap<>();
            param.put("paramName", p.paramName);
            param.put("rbsType", optionRbsType(p));
            param.put("nullableMarks", io.github.mridang.codegen.generators.OptionalBlock.when(!p.required));
            params.add(param);
        }

        final StringBuilder sig = new StringBuilder();
        boolean first = true;
        for (final CodegenParameter p : optionsParams) {
            if (!p.required) continue;
            if (!first) sig.append(", ");
            first = false;
            final String rbsType = optionRbsType(p);
            sig.append(p.paramName).append(": ").append(rbsType);
        }
        for (final CodegenParameter p : optionsParams) {
            if (p.required) continue;
            if (!first) sig.append(", ");
            first = false;
            final String rbsType = optionRbsType(p);
            sig.append('?').append(p.paramName).append(": ").append(rbsType).append('?');
        }
        if (!first) sig.append(", ");
        sig.append("?timeout: Numeric?, ?headers: Hash[String, String]?, ?max_retries: Integer?, ?raw_query: String?");

        final Map<String, Object> context = new HashMap<>();
        context.put("className", className);
        context.put("moduleName", moduleName);
        context.put("params", params);
        context.put("initializeSignature", sig.toString());
        context.put("copyMethods", io.github.mridang.codegen.generators.OptionalBlock.when(hasPagesMethod(op)));

        final String content = renderOptionsTemplate("api/options_rbs.mustache", context);

        final String modulePath =
                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
        final String rbsFileName = NamingConvention.SNAKE_CASE.apply(className);
        final String rbsPath =
                Path.of(
                                getOutputDir(),
                                LIB_FOLDER,
                                modulePath,
                                "api",
                                "options",
                                rbsFileName + ".rbs")
                        .toString();
        writeFile(rbsPath, content);
        postProcessFile(Path.of(rbsPath).toFile(), "source");
    }

    /**
     * Every operation gets an Options object (F827), so each call has a slot for
     * the optional per-call {@code timeout}, {@code headers}, {@code max_retries}
     * and {@code raw_query} even when it has no parameter of its own.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_error.mustache";
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        final String modulePath =
                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
        return Path.of(
                        getOutputDir(),
                        LIB_FOLDER,
                        modulePath,
                        "errors",
                        NamingConvention.SNAKE_CASE.apply(className) + ".rb")
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String modulePath =
                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        return Path.of(getOutputDir(), LIB_FOLDER, modulePath, "api", "options", fileName + ".rb")
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected void enrichOptionsMetadata(
            Map<String, String> meta, String operationId, String optionsClassName) {
        final String modulePath =
                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        meta.put("requirePath", modulePath + "/api/options/" + fileName);
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "lib";
    }

    /**
     * A model named like a Ruby class the Steep signatures use takes the Model suffix: in the models
     * module the constant shadowed the built-in, so Array[String] resolved to the non-generic model
     * and the type check failed. File is not listed; it is a plain model name in the petstore.
     */
    @Override
    protected Set<String> sdkOwnTypeNames() {
        return Set.of(
                "Array", "Hash", "Set", "Object", "String", "Integer", "Float", "Boolean",
                "BigDecimal", "Date", "Time", "IPAddr");
    }

    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* A header of any other schema (a date, a uuid) is read as the string it is on the wire, so its
         * reader is typed String; a date-time is a Time. A number is read as the type its schema maps to. */
        return ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.MARKED, (kind, declared) -> {
                    switch (kind) {
                        case STRING:
                            return ResponseHeaderDialect.Value.of(
                                    "String", ResponseHeaderDialect.Parser.NONE, kind.key());
                        case DATE_TIME:
                            return ResponseHeaderDialect.Value.of(
                                    "Time", ResponseHeaderDialect.Parser.DATE_TIME, kind.key());
                        case NUMBER:
                            return "BigDecimal".equals(declared)
                                    ? ResponseHeaderDialect.Value.of(
                                            declared, ResponseHeaderDialect.Parser.DECIMAL, "decimal")
                                    : ResponseHeaderDialect.Value.of(
                                            declared, ResponseHeaderDialect.Parser.DOUBLE, "float");
                        default:
                            return ResponseHeaderDialect.Value.of(
                                    declared, ResponseHeaderDialect.Parser.NONE, kind.key());
                    }
                })
                .fields((item, list) -> list ? "Array<" + item + ">" : item)
                .docTypes((item, list) -> io.github.mridang.codegen.generators.model.RbsSpelling.of(list ? "Array<" + item + ">" : item));
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("moduleName", moduleName);
        final String modulePath = NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
        final String fileName = NamingConvention.SNAKE_CASE.apply(headers.className());
        final Path dir = Path.of(getOutputDir(), LIB_FOLDER, modulePath, "api", "options");
        final Map<String, String> files = new LinkedHashMap<>();
        files.put("api/response_headers.mustache", dir.resolve(fileName + ".rb").toString());
        files.put("api/response_headers_rbs.mustache", dir.resolve(fileName + ".rbs").toString());
        return files;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void responseHeadersWritten(String className) {
        additionalProperties.put("hasAnyOptionsClasses", true);
        final List<String> requires = (List<String>) additionalProperties
                .computeIfAbsent("optionsRequires", k -> new ArrayList<String>());
        final String require = NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"))
                + "/api/options/" + NamingConvention.SNAKE_CASE.apply(className);
        if (!requires.contains(require)) {
            requires.add(require);
        }
    }

}

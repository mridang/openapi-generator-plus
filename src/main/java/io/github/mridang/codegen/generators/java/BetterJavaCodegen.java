package io.github.mridang.codegen.generators.java;

import java.util.regex.Pattern;
import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.ServerPlacement;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.PresenceSyntax;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.ArgumentSyntax;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;


/**
 * Generates a Java API client that uses Apache HttpClient 5 for
 * transport and Jackson for JSON serialization. Targets Java 17+
 * and follows camelCase naming for variables and methods. Output
 * is formatted with Google Java Format to ensure consistent style
 * across all generated source files.
 */
@SuppressWarnings("unused")
public class BetterJavaCodegen extends AbstractBetterCodegen {

    protected String sourceFolder = Path.of("src", "main", "java").toString();
    protected String invokerPackage = "org.openapitools";

    /**
     * Initializes all Java-specific type mappings, import mappings,
     * language primitives, and template file registrations. Uses
     * standard Java types from java.time and java.math for date,
     * time, and numeric schemas.
     */
    public BetterJavaCodegen() {
        outputFolder = "generated-code/java";
        embeddedTemplateDir = templateDir = "templates/java";

        modelTemplateFiles.put("models/model.mustache", ".java");
        apiTemplateFiles.put("api/api.mustache", ".java");
        apiTemplateFiles.put("api/api_interface.mustache", "Interface.java");


        cliOptions.add(CliOption.newString(CodegenConstants.SOURCE_FOLDER,
                CodegenConstants.SOURCE_FOLDER_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.INVOKER_PACKAGE,
                CodegenConstants.INVOKER_PACKAGE_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.GROUP_ID,
                CodegenConstants.GROUP_ID_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.ARTIFACT_ID,
                CodegenConstants.ARTIFACT_ID_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.ARTIFACT_VERSION,
                CodegenConstants.ARTIFACT_VERSION_DESC));
        cliOptions.add(CliOption.newString("repositoryUrl",
                "Source repository URL, written to the pom scm and url elements and the README"));
        cliOptions.add(CliOption.newString("homepageUrl",
                "Project homepage URL (defaults to repositoryUrl)"));
        cliOptions.add(CliOption.newString("authors",
                "Comma-separated author names, written to the pom developers"));
        cliOptions.add(CliOption.newString("documentationUrl",
                "Documentation URL, written to the README"));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "Issue tracker URL, written to the pom issueManagement and the README"));
    }

    /**
     * Java's model names, casing, reserved words and escape are declared in its descriptor and
     * applied by the shared layer.
     */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return JavaModelDescriptor.DESCRIPTOR;
    }

    /**
     * A property whose description is blank has no description. The model template prints a
     * description whenever one is present, so a blank one would print an empty Javadoc block, which
     * javadoc rejects with MissingSummary under -Werror.
     */
    @Override
    public void postProcessModelProperty(CodegenModel model, CodegenProperty property) {
        super.postProcessModelProperty(model, property);
        if (property.description != null && property.description.isBlank()) {
            property.description = null;
        }
    }

    @Override
    public String getName() {
        return "java-plus";
    }


    /** Every argument can be passed null, so the server selector leads a required Options object too. */
    @Override
    protected ServerPlacement serverPlacement() {
        return ServerPlacement.MOVED_BEFORE_OPTIONS;
    }

    @Override
    public String getHelp() {
        return "Generates a minimal Java client with Jackson and Apache HttpClient.";
    }

    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.JAVA;
    }

    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                model.vendorExtensions.put("deserializerName",
                        nestedName(model.classname, "Deserializer", generatedModelNames()));
                model.vendorExtensions.put("javaModel", new JavaModelView(model, docText()));
                modelsMap.put("javaModels", List.of(model));
                model.vendorExtensions.put("serializerName",
                        nestedName(model.classname, "Serializer", generatedModelNames()));
            }
        }
        return result;
    }

    /**
     * The name of the deserializer nested in a model. It repeats the model's name, except where the class
     * file of the nested type would then be too long for the file system. Such a model takes the short name,
     * with a number appended while a generated model has that name, which the nested type would shadow.
     */
    static String nestedName(String classname, String role, Set<String> models) {
        if (classname.length() <= MAX_REPEATED_NAME_LENGTH) {
            return classname + role;
        }
        String name = role;
        for (int i = 2; models.contains(name); i++) {
            name = role + i;
        }
        return name;
    }

    /** A class file is named {@code Outer$Nested.class}, and a file name holds at most 255 bytes. */
    private static final int MAX_REPEATED_NAME_LENGTH = 100;

    @Override
    protected String runtimePackage() {
        return invokerPackage;
    }

    /**
     * Derives the per-operation {@code hasMultipleConsumes} signal that the api
     * template uses to decide whether to emit the optional request-content-type
     * selector overloads.
     *
     * <p>An operation may declare more than one request {@code Content-Type}
     * (e.g. {@code setPetAvatar} declares {@code image/jpeg}, {@code image/png}
     * and {@code application/json}). The generated method historically pinned the
     * request header to {@code effectiveConsumes} — the first declared type — so
     * the remaining declared types were unreachable. When more than one type is
     * declared, the template emits an additional overload carrying an OPTIONAL
     * {@code requestContentType} argument that overrides the header; when it is
     * omitted (or {@code null}) the method keeps sending the first declared type
     * unchanged, so existing call sites compile and behave exactly as before.
     *
     * <p>Mustache cannot test "{@code consumes} has more than one element", so we
     * derive that boolean here, mirroring the language-scoped pattern used by the
     * Go and Python generators. This is a plain vendor-extension flag (not an
     * {@code x-*} extension and not a shared cross-language decorator), scoped to
     * the Java generator only.
     *
     * @param objs the operations map for the current api file
     * @param allModels every model referenced by the operations
     * @return the (possibly mutated) operations map, after delegating to the
     *     superclass post-processing
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations != null) {
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    ensureSummary(op);
                    final boolean hasMultipleConsumes = offersRequestContentTypeSelector(op);
                    op.vendorExtensions.put("hasMultipleConsumes", hasMultipleConsumes);
                    DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource");
                    MultipartFileParts.retype(op, MultipartFileParts.Rule.FORM_FILE_OR_BINARY, "BodySource", "List<BodySource>", "BodySource");
                }
                objs.put("hasBodyReturn", anyBodyReturn(ops));
            }
        }
        final OperationsMap processed = super.postProcessOperationsWithModels(objs, allModels);
        /* After the shared pass: it is the one that drops the inherited global security from an
         * operation, and an operation whose only security is inherited takes no options object. */
        if (operations != null) {
            final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    op.vendorExtensions.put("hasOptionalBodyOnly", hasOptionalBodyOnly(op));
                    printStreamReturn(op, decidedOperation(op).stream());
                    mirrorOperationView(op);
                    JavaOperationView.attach(op, docText(), String.valueOf(additionalProperties.get("sseTerminator")));
                }
                putSignatureImports(processed, ops, path -> true);
            }
            JavaApiView.attach(processed, docText());
        }
        return processed;
    }

    /**
     * Puts the decided view of the operation on its servers. A server carries vendor extensions of
     * its own, so a template inside the loop over the servers would otherwise not find the view.
     */
    static void mirrorOperationView(CodegenOperation op) {
        if (op.servers != null) {
            op.servers.forEach(
                    server -> server.vendorExtensions.put("decided", op.vendorExtensions.get("decided")));
        }
    }

    /**
     * Gives an operation with no summary a generated one. A Javadoc block needs a summary
     * sentence before its block tags, so an empty summary would fail the build under -Werror.
     */
    static void ensureSummary(CodegenOperation op) {
        if (op.summary == null || op.summary.isBlank()) {
            op.summary = "Calls " + op.operationId + ".";
        }
    }

    /* The unwrapping helper is called only by a body-returning operation; an API group of
     * void operations would otherwise declare an unused private method. */
    static boolean anyBodyReturn(List<CodegenOperation> ops) {
        return ops.stream().anyMatch(op -> op.returnType != null);
    }

    /**
     * Whether an operation takes nothing but an optional request body: no path, query, header,
     * form or cookie parameter, no authentication, no per-operation server and one request
     * content type. Only such an operation gets the no-argument overload (F324); with any other
     * argument an overload that omits the body would make a literal {@code null} ambiguous.
     */
    static boolean hasOptionalBodyOnly(CodegenOperation op) {
        return op.bodyParam != null
                && !op.bodyParam.required
                && isEmpty(op.pathParams)
                && isEmpty(op.queryParams)
                && isEmpty(op.headerParams)
                && isEmpty(op.formParams)
                && isEmpty(op.cookieParams)
                && !op.hasAuthMethods
                && isEmpty(op.servers)
                && (op.consumes == null || op.consumes.size() <= 1);
    }

    /** A paged operation returns a paginator of its items and cursor. */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        view.put("paginatorType", "Paginator<" + paged.itemType() + ", "
                + (paged.urlPaged() ? "Void" : paged.cursorType()) + ">");
    }

    /** A streamed success response is returned as the stream type that carries it (D119). */
    @SuppressWarnings("unchecked")
    static void printStreamReturn(final CodegenOperation op, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else if (stream.events()) {
            op.returnType = stream.sse()
                    ? "SseStream<" + d.get("streamItem") + ">"
                    : "JsonLinesStream<" + d.get("streamItem") + ">";
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
        }
    }

    private static boolean isEmpty(@Nullable List<?> list) {
        return list == null || list.isEmpty();
    }

    /**
     * Puts the per-operation server argument before the options argument, so an
     * operation takes its required parameters, then the server, then the
     * optional-parameters object. Adding security (which adds the options
     * object) never moves an existing argument. Also publishes
     * {@code callArgsNullServer}: the server-less argument list with a literal
     * {@code null} standing in for the server, used by the overloads that omit
     * the server.
     */
    @Override
    @SuppressWarnings("unchecked")
    protected void populateOperationDecorators(CodegenOperation op) {
        super.populateOperationDecorators(op);
        if (op == null) {
            return;
        }
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        final Object noServer = d.get("signatureArgsNoServer");
        if (noServer instanceof List) {
            final List<Map<String, Object>> withNullServer = new ArrayList<>();
            boolean placed = false;
            for (final Map<String, Object> arg : (List<Map<String, Object>>) noServer) {
                if (Boolean.TRUE.equals(arg.get("isOptions"))) {
                    withNullServer.add(nullServerArg());
                    placed = true;
                }
                withNullServer.add(arg);
            }
            if (!placed) {
                withNullServer.add(nullServerArg());
            }
            d.put("callArgsNullServer", withNullServer);
        }
    }

    private static Map<String, Object> nullServerArg() {
        final Map<String, Object> arg = new HashMap<>();
        arg.put("kind", "server");
        arg.put("isServer", true);
        arg.put("isOptions", false);
        arg.put("paramName", "null");
        return arg;
    }

    /**
     * Every operation gets a {@code <Operation>Options} object, so each call has a slot for the
     * per-call timeout, headers and retry budget even when the operation has no query, header,
     * form or cookie parameter and no security (F827).
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    @Override
    protected String getTestFixturesDir() {
        return "src/test/resources";
    }

    @Override
    protected String getSpecDir() {
        return "src/spec/java";
    }

    /** Formats every Java file in place with google-java-format. */
    private static final String GJF_REPLACE =
            "find . -name '*.java' -print0 | xargs -0 java"
                    + " --add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED"
                    + " --add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED"
                    + " --add-exports=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED"
                    + " --add-exports=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED"
                    + " --add-exports=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED"
                    + " -jar /tmp/gjf.jar --replace";

    @Override
    protected String getFormatterDockerImage() {
        return "eclipse-temurin:21-jdk@sha256:b9142586f9712700c6c9e07adcedfb18608b1a3a056e4001423a3354adfa9d80";
    }

    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            /* -f fails on an HTTP error rather than saving the error page as
             * /tmp/gjf.jar (which would later fail as a corrupt jar); --retry
             * rides out transient GitHub-release hiccups; -S shows the error.
             * Every formatter container shares the cache volume and runs its shell
             * as PID 1, so $$ is the same in all of them. mktemp gives each download
             * its own name, and mv publishes a finished jar in one step. */
            "[ -f /cache/gjf-1.28.0.jar ] || { t=$(mktemp /cache/gjf-1.28.0.jar.XXXXXX) && curl -fSL --retry 5 --retry-delay 2"
                + " --retry-all-errors -o \"$t\""
                + " https://github.com/google/google-java-format/releases/download/v1.28.0/google-java-format-1.28.0-all-deps.jar"
                + " && chmod 644 \"$t\" && mv \"$t\" /cache/gjf-1.28.0.jar || { rm -f \"$t\"; false; }; }",
            "cp /cache/gjf-1.28.0.jar /tmp/gjf.jar",
            GJF_REPLACE,
            /* A second pass: removing an unused import in the first pass can
             * leave two blank lines behind, which only a second pass collapses.
             * Without it the output is not a fixed point of google-java-format
             * and `mvn spotless:check` in the generated project fails. */
            GJF_REPLACE
        };
    }

    /**
     * Processes user-supplied codegen options after they are
     * resolved. Reads the invoker package, Maven coordinates,
     * and source folder, then registers all supporting files
     * for the client skeleton, exceptions, auth, serialization,
     * and optional test scaffolding.
     */
    @Override
    protected void planFiles() {
        final String sf = Optional.ofNullable((String) additionalProperties.get(CodegenConstants.SOURCE_FOLDER))
                .orElse(sourceFolder);
        final String pkg = Optional.ofNullable((String) additionalProperties.get(CodegenConstants.INVOKER_PACKAGE))
                .orElse(invokerPackage);
        final String invokerFolder = Path.of(sf, pkg.replace(".", "/")).toString();
        final String errorsFolder = Path.of(invokerFolder, "errors").toString();
        final String apiFolder = Path.of(
                sf, getPropertyOrDefault(CodegenConstants.API_PACKAGE, pkg + ".api").replace(".", "/")).toString();
        /* GraalVM native-image reflection metadata. The generator knows every
         * model class it emits, so it lists them in a reflect-config.json under
         * META-INF/native-image (auto-detected by native-image) — without it,
         * Jackson cannot reflectively (de)serialize the model POJOs in a native
         * image and fails at runtime. */
        final String nativeImageFolder = Path.of(
            "src/main/resources", "META-INF", "native-image", pkg.replace(".", "/")).toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("reference.mustache", "", "REFERENCE.md");
            filePlan.add("reflect_config.mustache", nativeImageFolder, "reflect-config.json");
            filePlan.add("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".java");
            filePlan.add("api_exception.mustache", errorsFolder, "ApiException.java");
            filePlan.add("errors/ErrorFactory.mustache", errorsFolder, "ErrorFactory.java");
            filePlan.add("errors/SerializationException.mustache", errorsFolder, "SerializationException.java");
            filePlan.add("errors/OAuth2ServerException.mustache", errorsFolder, "OAuth2ServerException.java");
            filePlan.add("errors/OAuth2TokenException.mustache", errorsFolder, "OAuth2TokenException.java");
            filePlan.add("errors/ClientException.mustache", errorsFolder, "ClientException.java");
            filePlan.add("errors/ServerException.mustache", errorsFolder, "ServerException.java");
            filePlan.add("errors/BadRequestException.mustache", errorsFolder, "BadRequestException.java");
            filePlan.add("errors/UnauthorizedException.mustache", errorsFolder, "UnauthorizedException.java");
            filePlan.add("errors/ForbiddenException.mustache", errorsFolder, "ForbiddenException.java");
            filePlan.add("errors/NotFoundException.mustache", errorsFolder, "NotFoundException.java");
            filePlan.add("errors/ConflictException.mustache", errorsFolder, "ConflictException.java");
            filePlan.add("errors/PaymentRequiredException.mustache", errorsFolder, "PaymentRequiredException.java");
            filePlan.add("errors/MethodNotAllowedException.mustache", errorsFolder, "MethodNotAllowedException.java");
            filePlan.add("errors/RequestTimeoutException.mustache", errorsFolder, "RequestTimeoutException.java");
            filePlan.add("errors/GoneException.mustache", errorsFolder, "GoneException.java");
            filePlan.add("errors/PayloadTooLargeException.mustache", errorsFolder, "PayloadTooLargeException.java");
            filePlan.add("errors/UnsupportedMediaTypeException.mustache", errorsFolder, "UnsupportedMediaTypeException.java");
            filePlan.add("errors/LockedException.mustache", errorsFolder, "LockedException.java");
            filePlan.add("errors/NotImplementedException.mustache", errorsFolder, "NotImplementedException.java");
            filePlan.add("errors/BadGatewayException.mustache", errorsFolder, "BadGatewayException.java");
            filePlan.add("errors/ServiceUnavailableException.mustache", errorsFolder, "ServiceUnavailableException.java");
            filePlan.add("errors/GatewayTimeoutException.mustache", errorsFolder, "GatewayTimeoutException.java");
            filePlan.add("errors/UnprocessableEntityException.mustache", errorsFolder, "UnprocessableEntityException.java");
            filePlan.add("errors/TooManyRequestsException.mustache", errorsFolder, "TooManyRequestsException.java");
            filePlan.add("errors/InternalServerErrorException.mustache", errorsFolder, "InternalServerErrorException.java");
            filePlan.add("errors/NetworkException.mustache", errorsFolder, "NetworkException.java");
            filePlan.add("errors/NetworkTimeoutException.mustache", errorsFolder, "NetworkTimeoutException.java");
            filePlan.add("errors/StreamException.mustache", errorsFolder, "StreamException.java");
            filePlan.add("errors/ResponseTooLargeException.mustache", errorsFolder, "ResponseTooLargeException.java");
            filePlan.add("errors/PaginationException.mustache", errorsFolder, "PaginationException.java");
            filePlan.add("api_client.mustache", invokerFolder, "ApiClient.java");
            filePlan.add("default_api_client.mustache", invokerFolder, "DefaultApiClient.java");
            filePlan.add("api_response.mustache", invokerFolder, "ApiHttpResponse.java");
            filePlan.add("api_result.mustache", invokerFolder, "ApiResult.java");
            filePlan.add(
                "api_stream_response.mustache", invokerFolder, "ApiStreamResponse.java");
            filePlan.add("body_source.mustache", invokerFolder, "BodySource.java");
            filePlan.add(
                    "cancellation_token.mustache", invokerFolder, "CancellationToken.java");
            filePlan.add("clock.mustache", invokerFolder, "Clock.java");
            filePlan.add("system_clock.mustache", invokerFolder, "SystemClock.java");
            filePlan.add("byte_stream.mustache", invokerFolder, "ByteStream.java");
            filePlan.add("secret_string.mustache", invokerFolder, "SecretString.java");
            filePlan.add(FileCondition.THREE_STATE, "patch_value.mustache", invokerFolder, "PatchValue.java");
            filePlan.add("event_stream.mustache", invokerFolder, "EventStream.java");
            filePlan.add(
                "server_sent_event.mustache", invokerFolder, "ServerSentEvent.java");
            filePlan.add("stream_options.mustache", invokerFolder, "StreamOptions.java");
            filePlan.add("request_options.mustache", invokerFolder, "RequestOptions.java");
            filePlan.add(
                "json_lines_stream.mustache", invokerFolder, "JsonLinesStream.java");
            filePlan.add("sse_stream.mustache", invokerFolder, "SseStream.java");
            filePlan.add("paginator.mustache", invokerFolder, "Paginator.java");
            filePlan.add("page.mustache", invokerFolder, "Page.java");
            filePlan.add("paginator_factory.mustache", apiFolder, "PaginatorFactory.java");
            filePlan.add("link_header.mustache", apiFolder, "LinkHeader.java");
            filePlan.add("base_api.mustache", apiFolder, "BaseApi.java");
            filePlan.add("configuration.mustache", invokerFolder, "Configuration.java");
            filePlan.add("transport_options.mustache", invokerFolder, "TransportOptions.java");
            filePlan.add("server_configuration.mustache", invokerFolder, "ServerConfiguration.java");
            filePlan.add("server_variable.mustache", invokerFolder, "ServerVariable.java");
            filePlan.add("servers.mustache", invokerFolder, "Servers.java");
            filePlan.add("object_serializer.mustache", invokerFolder, "ObjectSerializer.java");
            filePlan.add("value_serializer.mustache", apiFolder, "ValueSerializer.java");
            filePlan.add("header_selector.mustache", apiFolder, "HeaderSelector.java");
            filePlan.add(
                "constraint_validator.mustache", apiFolder, "ConstraintValidator.java");
            filePlan.add("trace_context_util.mustache", invokerFolder, "TraceContextUtil.java");
            filePlan.add("call_hook.mustache", invokerFolder, "CallHook.java");
            filePlan.add("call_info.mustache", invokerFolder, "CallInfo.java");
            filePlan.add("call_observer.mustache", invokerFolder, "CallObserver.java");
            filePlan.add("call_outcome.mustache", invokerFolder, "CallOutcome.java");
            filePlan.add("retry_info.mustache", invokerFolder, "RetryInfo.java");
            filePlan.add(
                "open_telemetry_call_hook.mustache", invokerFolder, "OpenTelemetryCallHook.java");
            filePlan.add("pom.mustache", "", "pom.xml");
            filePlan.add(
                "checkstyle_suppressions.mustache", "", "checkstyle-suppressions.xml");
            filePlan.add("authenticator.mustache", Path.of(invokerFolder, "auth").toString(), "Authenticator.java");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES");
        
        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            /* Only the test runner reads it, so it ships with the tests and not without them. */
            filePlan.add(
                "junit_platform_properties.mustache",
                "src/test/resources",
                "junit-platform.properties");
        });
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* The examples are a test source root of their own (the pom adds it with
             * build-helper), so they compile with the tests and never ship in the jar. */
            filePlan.add(
                "examples/Quickstart.mustache",
                Path.of("src", "examples", "java", pkg.replace(".", "/"), "examples").toString(),
                "Quickstart.java");
        });
    }

    /**
     * Hands the templates the security schemes that a client can be created with.
     */
    @Override
    public void processOpenAPI(OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        additionalProperties.put("clientSchemes", javaClientSchemes(openAPI));
    }

    /**
     * Object's methods a zero-argument accessor must not take: wait, notify, notifyAll and
     * getClass are final, and hashCode, toString, clone and finalize would clash with the
     * Object signatures. A parameter named like one keeps its field name; only the accessor is
     * renamed, with a Value suffix, as the builder method names are.
     */
    @Override
    protected Set<String> rootObjectMemberNames() {
        return OBJECT_METHOD_NAMES;
    }

    private static final Set<String> OBJECT_METHOD_NAMES =
            Set.of("wait", "notify", "notifyAll", "getClass", "hashCode", "toString", "clone", "finalize");

    /** Names the client builder itself declares, so a scheme setter never takes one of them. */
    private static final Set<String> BUILDER_METHOD_NAMES =
            Set.of("builder", "build", "transportOptions", "scheme", "host", "schemes");

    /**
     * Adds what the java client builder needs to each shared client scheme (F857): the
     * {@code importName} of the scheme's authenticator class (OAuth 2 and OpenID Connect schemes
     * live in the {@code auth.oauth} package) and the {@code methodName} of the builder setter,
     * the camel-case scheme name with {@code Credential} appended when it is a Java reserved
     * word or one of the builder's own method names.
     */
    private List<Map<String, Object>> javaClientSchemes(final OpenAPI openAPI) {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object shared = additionalProperties.get("clientSchemes");
        if (!(shared instanceof List<?>)) {
            return out;
        }
        for (final Object item : (List<?>) shared) {
            if (!(item instanceof Map<?, ?>)) {
                continue;
            }
            final Map<String, Object> scheme = new java.util.LinkedHashMap<>();
            for (final Map.Entry<?, ?> entry : ((Map<?, ?>) item).entrySet()) {
                scheme.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            final String schemeId = String.valueOf(scheme.get("schemeId"));
            final String paramName = String.valueOf(scheme.get("paramName"));
            final SecurityScheme definition =
                    openAPI.getComponents().getSecuritySchemes().get(schemeId);
            final boolean oauth =
                    definition != null
                            && (definition.getType() == SecurityScheme.Type.OAUTH2
                                    || definition.getType() == SecurityScheme.Type.OPENIDCONNECT);
            scheme.put(
                    "importName",
                    invokerPackage
                            + ".auth"
                            + (oauth ? ".oauth." : ".")
                            + scheme.get("className"));
            scheme.put(
                    "methodName",
                    isReservedWord(paramName) || BUILDER_METHOD_NAMES.contains(paramName)
                            ? paramName + "Credential"
                            : paramName);
            out.add(scheme);
        }
        return out;
    }

    /** Javadoc reads prose as HTML, so prose of the document is unescaped and then escaped for it. */
    @Override
    protected String docProseText(String text) {
        return docText().comment(DocText.Unescape.DOUBLE_QUOTED.apply(text));
    }

    @Override
    protected String docLineText(String text) {
        return docProseText(text);
    }

    @Override
    protected String docBlockText(String text) {
        return javadocCode(text, docText());
    }

    /** A required property that may be null is tracked as set, because null is a value it accepts. */
    @Override
    protected PresenceSyntax fieldSyntax() {
        return new PresenceSyntax()
                .form("markSetOnCopy", "*", "")
                .form("markSetOnCopy", "requiredNullable", "builder.%{name}IsSet = true;")
                .form("markSetOnSet", "*", "")
                .form("markSetOnSet", "requiredNullable", "this.%{name}IsSet = true;")
                .form("setFlag", "*", "")
                .form("setFlag", "requiredNullable", "private boolean %{name}IsSet;")
                // The builder of a PATCH body keeps a property that was never set apart from one set to null (D460).
                .form("markSetOnCopy", PresenceSyntax.THREE_STATE, "builder.%{name}IsSet = !this.%{name}.isAbsent();")
                .form("markSetOnSet", PresenceSyntax.THREE_STATE, "this.%{name}IsSet = true;")
                .form("setFlag", PresenceSyntax.THREE_STATE, "private boolean %{name}IsSet;")
                .form("requireSet", "*", "")
                .form("requireSet", "requiredNullable", "%{name}")
                .form("superArgument", "*", "builder.%{name}")
                .form("superArgument", "required",
                        "java.util.Objects.requireNonNull(builder.%{name}, \"%{name} is required\")")
                .form("superArgument", "requiredNullable", "builder.%{name}");
    }

    /** An Options object the caller may leave out is tested for null before a field of it is read. */
    @Override
    protected PresenceSyntax parameterSyntax() {
        return new PresenceSyntax()
                .options("guard", "", "options != null && ")
                .options("nullCheck", "java.util.Objects.isNull(options) || ", "")
                .form("optionsGuard", "*", "%{guard}")
                .form("optionsNullCheck", "*", "%{nullCheck}");
    }

    @Override
    protected ArgumentSyntax argumentSyntax() {
        return new ArgumentSyntax()
                .form("nullableMark", "*", "")
                .form("nullableMark", "*?", "@Nullable ")
                .form("nullOptions", "*", "%{name}")
                .form("nullOptions", "options", "null")
                .form("pageOptions", "*", "%{name}")
                .form("pageOptions", "options", "pageOptions")
                .form("unlessOptions", "*", "%{name}")
                .form("unlessOptions", "options", "")
                .form("pageOptionsDeclaration", "*", "")
                .form("pageOptionsDeclaration", "options",
                        "final %{type} pageOptions = options.copy();")
                .form("pageOptionsDeclaration", "options?",
                        "final %{type} pageOptions = options == null ? new %{type}() : options.copy();")
                .form("optionsImport", "*", "")
                .form("optionsImport", "options", "import " + apiPackage() + ".options.%{type};");
    }

    /** Java ships an adapter on the OpenTelemetry API, an optional dependency of the SDK. */
    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    /**
     * Registers the {@code javadocDescription} lambda. An OpenAPI description is
     * free prose and may contain angle brackets; javadoc and checkstyle both
     * read those as HTML, and an unclosed tag makes the whole doc comment
     * unparseable.
     */
    @Override
    protected com.google.common.collect.ImmutableMap.Builder<
                    String, com.samskivert.mustache.Mustache.Lambda>
            addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "javadocDescription",
                        (fragment, writer) -> writer.write(docText().comment(fragment.execute())))
                .put(
                        "javadocCode",
                        (fragment, writer) -> writer.write(javadocCode(fragment.execute(), docText())))
                .put(
                        "javaString",
                        (fragment, writer) ->
                                writer.write(JavaModelDescriptor.DESCRIPTOR.stringBody(fragment.execute())));
    }

    /**
     * A literal value in a javadoc comment. It is inline code, except when it holds the end of a comment
     * or a Unicode escape: an inline code tag interprets nothing, so such a value is escaped as prose is
     * (#370, #635).
     *
     * @param value the raw text
     * @param docText how the language writes prose into a comment
     * @return the text for the comment
     */
    static String javadocCode(String value, io.github.mridang.codegen.generators.model.DocText docText) {
        return value.contains("*/") || value.contains("\\u") ? docText.comment(value) : "{@code " + value + "}";
    }

    @Override
    public void processOpts() {
        super.processOpts();

        sourceFolder = getPropertyOrDefault(CodegenConstants.SOURCE_FOLDER, sourceFolder);
        invokerPackage = getPropertyOrDefault(CodegenConstants.INVOKER_PACKAGE, invokerPackage);
        additionalProperties.put("invokerPackage", invokerPackage);
        // Without an explicit package the models and APIs would sit in the unnamed package
        // (`package ;`, and imports of bare names), which Java cannot compile. They default
        // beneath the invoker package, as the client already does.
        apiPackage = getPropertyOrDefault(CodegenConstants.API_PACKAGE, invokerPackage + ".api");
        modelPackage = getPropertyOrDefault(CodegenConstants.MODEL_PACKAGE, invokerPackage + ".model");

        final String groupId = getPropertyOrDefault(CodegenConstants.GROUP_ID, invokerPackage);
        additionalProperties.put("groupId", groupId);
        // Derive the artifactId from the spec (the invoker package's last
        // segment, e.g. com.example.petstore -> petstore-client) rather than
        // the openapi-generator default "openapi-java-client", so the Maven
        // coordinates reflect the API like the other SDKs' package names do.
        final String defaultArtifactId =
                invokerPackage.substring(invokerPackage.lastIndexOf('.') + 1) + "-client";
        final String artifactId =
                getPropertyOrDefault(CodegenConstants.ARTIFACT_ID, defaultArtifactId);
        additionalProperties.put("artifactId", artifactId);
        final String artifactVersion =
                versionFromOptionOrSpec(
                        CodegenConstants.ARTIFACT_VERSION, "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isMavenVersion);
        additionalProperties.put("artifactVersion", artifactVersion);
        // The homepage defaults to the repository, and the comma-separated authors become a
        // list the pom renders as one developer each (F894).
        final Object repositoryUrl = additionalProperties.get("repositoryUrl");
        if (repositoryUrl != null
                && !String.valueOf(repositoryUrl).isBlank()
                && additionalProperties.get("homepageUrl") == null) {
            additionalProperties.put("homepageUrl", repositoryUrl);
        }
        final Object authors = additionalProperties.get("authors");
        if (authors != null && !String.valueOf(authors).isBlank()) {
            final List<Map<String, String>> authorList = new ArrayList<>();
            for (final String author : String.valueOf(authors).split(",", -1)) {
                if (!author.isBlank()) {
                    authorList.add(Map.of("name", author.strip()));
                }
            }
            additionalProperties.put("authorList", authorList);
        }
        // The User-Agent product token is the published Maven artifactId, the
        // name a user types into their build file, not the Java package.
        putUserAgentDefault(artifactId, artifactVersion);

        final String invokerFolder =
                Path.of(sourceFolder, invokerPackage.replace(".", "/")).toString();
        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        filePlan.add(
                        "client.mustache", invokerFolder, clientClassName + ".java");
        filePlan.add(
                        "client_interface.mustache",
                        invokerFolder,
                        clientInterfaceName() + ".java");

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            final String testFolder =
                    Path.of("src", "test", "java", invokerPackage.replace(".", "/")).toString();
            final String testApiFolder =
                    Path.of("src", "test", "java", apiPackage.replace(".", "/")).toString();
            filePlan.add(
                            "test/DefaultApiClientUnitTest.mustache",
                            testFolder,
                            "DefaultApiClientUnitTest.java");
            filePlan.add(
                            "test/TransportOptionsTest.mustache",
                            testFolder,
                            "TransportOptionsTest.java");
            filePlan.add(
                            "test/HeaderSelectorTest.mustache",
                            testApiFolder,
                            "HeaderSelectorTest.java");
            filePlan.add(
                            "test/ValueSerializerTest.mustache",
                            testApiFolder,
                            "ValueSerializerTest.java");
            filePlan.add(
                            "test/TraceContextUtilTest.mustache",
                            testFolder,
                            "TraceContextUtilTest.java");
            filePlan.add(
                            "test/CallHookTest.mustache", testFolder, "CallHookTest.java");
            filePlan.add(
                            "test/ConfigurationTest.mustache",
                            testFolder,
                            "ConfigurationTest.java");
            filePlan.add(
                            "test/ServerConfigurationTest.mustache",
                            testFolder,
                            "ServerConfigurationTest.java");
            filePlan.add(
                            "test/ServerVariableTest.mustache",
                            testFolder,
                            "ServerVariableTest.java");
            filePlan.add(
                            "test/ApiResultTest.mustache",
                            testFolder,
                            "ApiResultTest.java");
            filePlan.add(
                            "test/EventStreamTest.mustache",
                            testFolder,
                            "EventStreamTest.java");
        });

        filePlan.when(FileCondition.TESTS, () -> {
            final String testFolder =
                    Path.of("src", "test", "java", invokerPackage.replace(".", "/")).toString();
            final String testApiFolder =
                    Path.of("src", "test", "java", apiPackage.replace(".", "/")).toString();
            filePlan.add(
                            "test/api/PetApiTest.mustache", testApiFolder, "PetApiTest.java");
            filePlan.add(
                            "test/api/StoreApiTest.mustache", testApiFolder, "StoreApiTest.java");
            filePlan.add("test/PaginatorTest.mustache", testApiFolder, "PaginatorTest.java");
            filePlan.add(
                            "test/OpenTelemetryCallHookTest.mustache",
                            testFolder,
                            "OpenTelemetryCallHookTest.java");
            filePlan.add(
                            "test/DefaultApiClientTest.mustache",
                            testFolder,
                            "DefaultApiClientTest.java");
            filePlan.add("test/SecretStringTest.mustache", testFolder, "SecretStringTest.java");
            filePlan.add(
                            "test/ObjectSerializerTest.mustache",
                            testFolder,
                            "ObjectSerializerTest.java");
            filePlan.add(
                            "test/ChasmContainer.mustache", testFolder, "ChasmContainer.java");
            filePlan.add(
                            "test/SquidContainer.mustache", testFolder, "SquidContainer.java");
            filePlan.add(
                            "test/BaseApiTest.mustache",
                            testFolder,
                            "BaseApiTest.java");
            filePlan.add(
                            "test/ClientTest.mustache",
                            testFolder,
                            "ClientTest.java");
            filePlan.add(
                            "test/ApiExceptionTest.mustache",
                            testFolder,
                            "ApiExceptionTest.java");
            filePlan.add(
                            "test/ReadmeTest.mustache",
                            testFolder,
                            "ReadmeTest.java");
            filePlan.add(
                            "test/SkillsTest.mustache",
                            testFolder,
                            "SkillsTest.java");
            final String testModelsFolder = Path.of(testFolder, "models").toString();
            filePlan.add(
                            "test/MetadataTest.mustache",
                            testModelsFolder,
                            "MetadataTest.java");
            filePlan.add(
                            "test/ComposedSchemaTest.mustache",
                            testModelsFolder,
                            "ComposedSchemaTest.java");

        });
    }

    @Override
    protected String getSourceFolder() {
        return sourceFolder;
    }

    /**
     * Registers base auth supporting files and, when test generation
     * is enabled, the OAuth test class files.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.DIGEST, () -> {
            /* The challenge contract the dispatch hands the method and request target to (D192). */
            filePlan.add(
                            "auth/challenge_authenticator.mustache",
                            getAuthDir(),
                            "ChallengeAuthenticator.java");
        });

        filePlan.when(FileCondition.TESTS, () -> {
            final String testFolder =
                    Path.of("src", "test", "java", invokerPackage.replace(".", "/")).toString();
            final String testAuthFolder =
                    Path.of(testFolder, "auth").toString();
            final String testAuthOauthFolder =
                    Path.of(testFolder, "auth", "oauth").toString();
            filePlan.when(FileCondition.BASIC, () -> {
                filePlan.add(
                                "test/BasicAuthenticatorTest.mustache",
                                testAuthFolder,
                                "BasicAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.BEARER, () -> {
                filePlan.add(
                                "test/BearerAuthenticatorTest.mustache",
                                testAuthFolder,
                                "BearerAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.API_KEY, () -> {
                filePlan.add(
                                "test/ApiKeyAuthenticatorTest.mustache",
                                testAuthFolder,
                                "ApiKeyAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.ANY_STATIC_SCHEME, () -> {
                filePlan.add(
                                "test/SchemeAuthenticatorTest.mustache",
                                testAuthFolder,
                                "SchemeAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.ANY_OAUTH_OR_OPENID, () -> {
                filePlan.add(
                                "test/OAuth2TokenManagerTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2TokenManagerTest.java");
            });
            filePlan.when(FileCondition.AUTHORIZATION_CODE, () -> {
                filePlan.add(
                                "test/OAuth2AuthCodeAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2AuthorizationCodeAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.IMPLICIT, () -> {
                filePlan.add(
                                "test/OAuth2ImplicitAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2ImplicitAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.CLIENT_CREDENTIALS, () -> {
                filePlan.add(
                                "test/OAuth2ClientCredentialsAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2ClientCredentialsAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.PASSWORD, () -> {
                filePlan.add(
                                "test/OAuth2PasswordAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2PasswordAuthenticatorTest.java");
            });
            filePlan.when(FileCondition.OPENID_CONNECT, () -> {
                filePlan.add(
                                "test/OpenIdConnectAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OpenIdConnectAuthenticatorTest.java");
            });
        });
    }

    @Override
    protected String getAuthDir() {
        return Path.of(sourceFolder, invokerPackage.replace(".", "/"), "auth").toString();
    }

    @Override
    protected String toAuthFilename(String stem) {
        return pascalAuthFilename(stem, ".java");
    }

    /**
     * Renders a per-scheme authenticator Java source file using
     * the scheme_authenticator.mustache template.
     */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("package", invokerPackage + (spec.isOAuth() ? ".auth.oauth" : ".auth"));
        final List<String> imports;
        if (spec.isOAuth()) {
            imports = List.of(invokerPackage + ".auth.Authenticator", "java.util.List");
        } else {
            imports = List.of();
        }
        ctx.put("imports", imports);
        final Map<String, String> envNameByField = new HashMap<>();
        for (final Map<String, Object> entry : schemeEnvVars(ctx)) {
            envNameByField.put((String) entry.get("field"), (String) entry.get("envName"));
        }
        final List<Map<String, Object>> constructorParams = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, Object> param = new HashMap<>();
            param.put("type", "String");
            param.put("name", name);
            final String envName = envNameByField.get(name);
            param.put("hasEnv", envName != null);
            if (envName != null) {
                param.put("envName", envName);
            }
            constructorParams.add(param);
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("isBearerWrapper", spec.kind() == SchemeKind.BEARER);
        ctx.put("isDigestWrapper", spec.kind() == SchemeKind.DIGEST);
        ctx.put("schemeNameLiteral", JavaModelDescriptor.DESCRIPTOR.stringBody(spec.schemeName()));
        ctx.put("superArgs", schemeSuperArgs(spec, envNameByField));
        recordOAuth2MetadataUrl(ctx, spec.isPrimary(), JavaModelDescriptor.DESCRIPTOR::stringBody,
                c -> Map.of("qualifiedClassName", c.get("package") + "." + c.get("className")));
        JavaSchemeView.attachScheme(ctx);
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    static String formatJavaScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "List.of()", "List.of(", ")",
                JavaModelDescriptor.DESCRIPTOR::stringLiteral);
    }

    /** The per-field environment variable entries {@link #baseSchemeContext} gave this scheme. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> schemeEnvVars(Map<String, Object> ctx) {
        final Object own = ctx.get("envVars");
        return own instanceof List ? (List<Map<String, Object>>) own : List.of();
    }

    /**
     * The arguments a scheme wrapper hands to its base authenticator: each credential that has an
     * environment variable goes through {@code resolveCredential} (the caller's value, else the
     * variable, else a refusal).
     */
    private List<String> schemeSuperArgs(SchemeAuthSpec spec, Map<String, String> envNameByField) {
        final List<String> resolved = new ArrayList<>();
        for (final String arg : JavaSchemeArguments.SUPER.of(spec)) {
            final String envName = envNameByField.get(arg);
            resolved.add(
                    envName == null
                            ? arg
                            : "resolveCredential("
                                    + arg
                                    + ", \""
                                    + arg
                                    + "\", \""
                                    + JavaModelDescriptor.DESCRIPTOR.stringBody(envName)
                                    + "\", environment)");
        }
        return resolved;
    }


    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            param.put("getterName", accessorName(p.paramName));
            param.remove("description");
            if (p.description != null && !p.description.isBlank()) {
                param.put("description", endWithPeriod(p.description.strip()));
            }
            /* A collection is copied into an immutable view, and a byte array is copied in and out,
             * so the Options object never shares what the caller holds. */
            final String copyFactory = collectionCopyFactory(p);
            param.put("isMutableCollection", copyFactory != null);
            param.put("isByteArrayParam", "byte[]".equals(p.dataType));
            if (copyFactory != null) {
                param.put("copyFactory", copyFactory);
            }
        }

        final Set<String> extraImports = libraryImportsOf(
                optionsParams.stream().map(p -> p.dataType).toList());

        context.put("package", apiPackage() + ".options");
        context.put("modelPackage", modelPackage());
        context.put("extraImports", new ArrayList<>(extraImports));
        JavaOptionsView.attach(context, options.rows(), docText());
        return true;
    }

    /**
     * Returns the immutable-copy factory ({@code List.copyOf}, {@code Set.copyOf},
     * or {@code Map.copyOf}) for a collection-typed options parameter, or
     * {@code null} when the parameter is not a stored-by-reference collection.
     *
     * <p>Used by {@code api/options.mustache} to emit defensive copies so the
     * generated Options classes do not trip SpotBugs EI_EXPOSE_REP/EI_EXPOSE_REP2
     * under the default (no custom exclude filter) analysis.
     */
    @Nullable
    static String collectionCopyFactory(CodegenParameter p) {
        if (p.isMap) {
            return p.dataType == null || p.dataType.startsWith("Map<") ? "java.util.Map" : null;
        }
        if (p.isArray) {
            if (p.dataType != null && p.dataType.startsWith("Set<")) {
                return "java.util.Set";
            }
            return p.dataType == null || p.dataType.startsWith("List<") ? "java.util.List" : null;
        }
        return null;
    }

    /** Gives the template of a schema error type the lists it loops over. */
    @Override
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        if (templateName.equals(errorSchemaTemplate())) {
            JavaSchemeView.attachError(context);
        }
        return super.renderOptionsTemplate(templateName, context);
    }

    @Override
    protected String manifestDescriptionText(String description) {
        return io.github.mridang.codegen.generators.model.DocText.Escape.XML.apply(description);
    }

    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final Map<String, Object> result = super.postProcessSupportingFileData(objs);
        result.put("javaFiles", new JavaFilesView(result, additionalProperties, docText()));
        result.put("javaDocs", new JavaDocsView(result, additionalProperties, docText()));
        return result;
    }

    @Override
    protected String errorSchemaTemplate() {
        return "errors/SchemaException.mustache";
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(outputFolder, sourceFolder, invokerPackage.replace('.', '/'), "errors", className + ".java")
                .toString();
    }

    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        return Path.of(
                        outputFolder,
                        sourceFolder,
                        apiPackage().replace('.', '/'),
                        "options",
                        optionsClassName + ".java")
                .toString();
    }

    @Override
    protected boolean plansModelImports() {
        return true;
    }

    @Override
    protected List<String> templateUses(
            final DecidedModel view, final Map<ModelId, DecidedModel> all) {
        return JavaModelDescriptor.fixedUses(view, all);
    }

    /**
     * Each model declares a nested static class Builder, and Java rejects a nested class with the
     * name of its enclosing class, so a model named Builder takes the Model suffix.
     */
    @Override
    protected Set<String> sdkOwnTypeNames() {
        return Set.of("Builder");
    }

    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS,
                        (kind, declared) -> {
                            return switch (kind) {
                                case INTEGER ->
                                        headerValue(
                                                "Integer", ResponseHeaderDialect.Parser.INTEGER);
                                case LONG -> headerValue("Long", ResponseHeaderDialect.Parser.LONG);
                                case BOOLEAN ->
                                        headerValue(
                                                "Boolean", ResponseHeaderDialect.Parser.BOOLEAN);
                                case DATE_TIME ->
                                        headerValue(
                                                "OffsetDateTime",
                                                ResponseHeaderDialect.Parser.DATE_TIME);
                                case NUMBER -> {
                                    if ("Float".equals(declared)) {
                                        yield headerValue(
                                                "Float", ResponseHeaderDialect.Parser.FLOAT);
                                    }
                                    yield "BigDecimal".equals(declared)
                                            ? headerValue(
                                                    "BigDecimal",
                                                    ResponseHeaderDialect.Parser.DECIMAL)
                                            : headerValue(
                                                    "Double", ResponseHeaderDialect.Parser.DOUBLE);
                                }
                                default -> ResponseHeaderDialect.Value.text("String");
                            };
                        })
                .fields((item, list) -> list ? "List<" + item + ">" : item)
                .descriptions(text -> text.isBlank() ? null : endWithPeriod(text.strip()));
    }

    private static ResponseHeaderDialect.Value headerValue(String type, ResponseHeaderDialect.Parser parser) {
        return ResponseHeaderDialect.Value.of(type, parser, "parse" + type);
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("javaHeaders", new JavaResponseHeadersView(headers, docText()));
        context.put("package", apiPackage() + ".options");
        return super.responseHeadersFiles(op, headers, context);
    }



    @Override
    protected void completeSuccessResponses(final Map<String, Object> decorators) {
        final Object rows = decorators.get("successResponses");
        if (!(rows instanceof List)) {
            return;
        }
        for (final Object value : (List<?>) rows) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> row = (Map<String, Object>) value;
            /* A model is written fully qualified, as it may share its name with a type of the API class. */
            final String qualifier = isModelMember(row) ? modelPackage() + "." : "";
            row.put("decodeType", qualifier + row.get("returnType"));
        }
    }

    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkOpen", "minLength", "minLength(")
                .rule("checkOpen", "maxLength", "maxLength(")
                .rule("checkOpen", "pattern", "pattern(")
                .rule("checkOpen", "minimum", "minimum(")
                .rule("checkOpen", "maximum", "maximum(")
                .rule("checkOpen", "exclusiveMinimum", "exclusiveMinimum(")
                .rule("checkOpen", "exclusiveMaximum", "exclusiveMaximum(")
                .rule("checkOpen", "multipleOf", "multipleOf(")
                .rule("checkOpen", "minItems", "minSize(")
                .rule("checkOpen", "maxItems", "maxSize(")
                .rule("checkOpen", "minProperties", "minEntries(")
                .rule("checkOpen", "maxProperties", "maxEntries(")
                .rule("checkOperand", "pattern", "%{literal}")
                .rule("checkOperand", "minimum,+integerLimit", "new java.math.BigDecimal(\"%{integerLimit}\")")
                .rule("checkOperand", "maximum,+integerLimit", "new java.math.BigDecimal(\"%{integerLimit}\")")
                .rule("checkOperand", "exclusiveMinimum,+integerLimit", "new java.math.BigDecimal(\"%{integerLimit}\")")
                .rule("checkOperand", "exclusiveMaximum,+integerLimit", "new java.math.BigDecimal(\"%{integerLimit}\")")
                .rule("checkOperand", "minimum", "%{limitDouble}")
                .rule("checkOperand", "maximum", "%{limitDouble}")
                .rule("checkOperand", "exclusiveMinimum", "%{limitDouble}")
                .rule("checkOperand", "exclusiveMaximum", "%{limitDouble}")
                .rule("checkOperand", "multipleOf", "%{limitDouble}")
                .rule("checkOperand", "", "%{limit}")
                .literal(pattern -> "\"" + JavaModelDescriptor.DESCRIPTOR.stringBody(pattern) + "\"");
    }


    @Override
    protected String serverEnumValuesLiteral(List<String> values) {
        return values.stream()
                .map(value -> modelDescriptor().stringLiteral(value))
                .collect(Collectors.joining(", ", "List.of(", ")"));
    }

    @Override
    protected String serverEnumValueSuffix() {
        return ".getValue()";
    }

    @Override
    protected ReferenceSyntax referenceSyntax() {
        final Set<String> models = generatedModelNames();
        return new ReferenceSyntax()
                .argument("*", "%{value}")
                .argument("*?", "null")
                .bodyAfterRequiredOptions()
                .everyStreamArgument()
                .parameter("*", "%{type} %{name}")
                .options("new %{type}(%{fields})", "%{value}")
                .literals(this::callerText)
                .imports((values, types) -> referenceImports(values, types, models));
    }

    /** The types of the class library an example imports instead of writing their package. */
    private static final Pattern LIBRARY_TYPE = Pattern.compile("(?<![\\w.])((?:java|kotlin)\\.[a-z.]+\\.)([A-Z]\\w*)");

    /** A literal with the library types it names written without their package. */
    private String callerText(String text) {
        return ReferenceSyntax.outsideStrings(text, plain -> LIBRARY_TYPE.matcher(plain).replaceAll(match -> {
            final String name = match.group(2);
            if (generatedModelNames().contains(name)) {
                return java.util.regex.Matcher.quoteReplacement(match.group());
            }
            libraryTypes.put(name, match.group(1) + name);
            return name;
        }));
    }

    /** The library types the examples name so far, by their simple name. */
    private final Map<String, String> libraryTypes = new HashMap<>();

    /** The import lines of an example: the models, the Options classes and the library types it names. */
    private List<String> referenceImports(List<String> values, List<String> types, Set<String> models) {
        final List<String> code = new ArrayList<>(values);
        code.addAll(types);
        final List<String> lines = new ArrayList<>();
        ReferenceSyntax.namesIn(code, models::contains)
                .forEach(name -> lines.add("import " + modelPackage() + "." + name + ";"));
        ReferenceSyntax.namesIn(code, name -> !models.contains(name) && importMapping.containsKey(name)
                        && !importMapping.get(name).contains("{"))
                .forEach(name -> lines.add("import " + importMapping.get(name) + ";"));
        ReferenceSyntax.namesIn(types, name -> !models.contains(name) && name.endsWith("Options"))
                .forEach(name -> lines.add("import " + apiPackage() + ".options." + name + ";"));
        ReferenceSyntax.namesIn(code, name -> !models.contains(name) && libraryTypes.containsKey(name))
                .forEach(name -> lines.add("import " + libraryTypes.get(name) + ";"));
        ReferenceSyntax.namesIn(types, List.of("BodySource", "SecretString")::contains)
                .forEach(name -> lines.add("import " + invokerPackage + "." + name + ";"));
        return lines;
    }

    @Override
    protected Map<String, String> referenceForms() {
        return Map.of(
                "new java.util.ArrayList<>(java.util.List.of({0}))", "java.util.List.of({0})",
                "new java.util.LinkedHashSet<>(java.util.List.of({0}))", "java.util.Set.of({0})",
                "new java.util.HashMap<>(java.util.Map.ofEntries({0}))", "java.util.Map.ofEntries({0})");
    }
}

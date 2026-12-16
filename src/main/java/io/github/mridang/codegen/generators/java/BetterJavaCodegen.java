package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.files.FileCondition;

import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.utils.ModelUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Java API client that uses Apache HttpClient 5 for
 * transport and Jackson for JSON serialization. Targets Java 17+
 * and follows camelCase naming for variables and methods. Output
 * is formatted with Google Java Format to ensure consistent style
 * across all generated source files.
 */
@SuppressWarnings("unused")
public class BetterJavaCodegen extends AbstractBetterCodegen {

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterJavaCodegen.class);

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

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "java-plus";
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Java client with Jackson and Apache HttpClient.";
    }

    /** {@inheritDoc} */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.JAVA;
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                model.vendorExtensions.put("deserializerName",
                        nestedName(model.classname, "Deserializer", generatedModelNames()));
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
                    if (op.vendorExtensions == null) {
                        op.vendorExtensions = new HashMap<>();
                    }
                    ensureSummary(op);
                    final boolean hasMultipleConsumes = offersRequestContentTypeSelector(op);
                    op.vendorExtensions.put("hasMultipleConsumes", hasMultipleConsumes);
                    markBinaryUpload(op);
                    markMultipartFiles(op);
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
                    markBinaryStream(op);
                    writeResponseHeadersFile(op);
                }
                putSignatureImports(processed, ops, path -> true);
            }
        }
        return processed;
    }

    /**
     * D168: writes the {@code <Operation>ResponseHeaders} class of an operation whose success
     * responses declare headers, beside its Options class. Each row gets the Java type of its
     * field ({@code javaType}) and the name of the parser of one value ({@code parser}); a header
     * whose schema has no parser of its own (a date, a UUID) is read as a string; a date-time is
     * an {@code OffsetDateTime}.
     */
    @SuppressWarnings("unchecked")
    private void writeResponseHeadersFile(CodegenOperation op) {
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)
                || !Boolean.TRUE.equals(((Map<String, Object>) decorators).get("hasResponseHeaders"))) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        final Object className = d.get("responseHeadersClassName");
        final Object declaredRows = d.get("responseHeaders");
        if (!(className instanceof String) || !(declaredRows instanceof List)) {
            return;
        }
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Set<String> parsers = new LinkedHashSet<>();
        boolean hasArray = false;
        boolean hasBigDecimal = false;
        boolean hasScalar = false;
        boolean hasSplitList = false;
        boolean hasSetCookie = false;
        for (final Map<String, Object> source : (List<Map<String, Object>>) declaredRows) {
            final Map<String, Object> row = new HashMap<>(source);
            /* Set-Cookie is read line by line, never split on a comma: a cookie's Expires holds one. */
            final boolean setCookie = isSetCookie(String.valueOf(source.get("wireName")));
            final String item;
            switch (setCookie ? "set-cookie" : String.valueOf(source.get("kind"))) {
                case "integer":
                    item = "Integer";
                    break;
                case "long":
                    item = "Long";
                    break;
                case "boolean":
                    item = "Boolean";
                    break;
                case "date-time":
                    item = "OffsetDateTime";
                    break;
                case "number":
                    final String declared = String.valueOf(source.get("itemDataType"));
                    item = "Float".equals(declared) || "BigDecimal".equals(declared) ? declared : "Double";
                    break;
                default:
                    item = "String";
                    break;
            }
            final boolean isArray = setCookie || Boolean.TRUE.equals(source.get("isArray"));
            hasArray |= isArray;
            hasSetCookie |= setCookie;
            hasScalar |= !isArray;
            hasSplitList |= isArray && !setCookie;
            hasBigDecimal |= "BigDecimal".equals(item);
            row.put("isArray", isArray);
            row.put("setCookie", setCookie);
            row.put("javaType", isArray ? "List<" + item + ">" : item);
            row.put("parser", "parse" + item);
            if (source.get("description") instanceof String && !((String) source.get("description")).isBlank()) {
                row.put("javadoc", endWithPeriod(((String) source.get("description")).strip()));
            }
            parsers.add(item);
            rows.add(row);
        }
        final Map<String, Object> context = new HashMap<>();
        context.put("package", apiPackage() + ".options");
        context.put("className", className);
        context.put("operationId", op.operationId);
        context.put("headers", rows);
        context.put("hasArray", hasArray);
        context.put("hasScalar", hasScalar);
        context.put("hasSplitList", hasSplitList);
        context.put("hasSetCookie", hasSetCookie);
        context.put("hasParser", hasScalar || hasSplitList);
        context.put("hasBigDecimal", hasBigDecimal);
        for (final String item
                : new String[] {"Integer", "Long", "Boolean", "Float", "Double", "BigDecimal", "OffsetDateTime"}) {
            context.put("uses" + item, parsers.contains(item));
        }
        final boolean usesIntegral = parsers.contains("Integer") || parsers.contains("Long");
        final boolean usesDecimal =
                parsers.contains("Float") || parsers.contains("Double") || parsers.contains("BigDecimal");
        context.put("usesIntegral", usesIntegral);
        context.put("usesDecimal", usesDecimal);
        context.put("usesPattern", usesIntegral || usesDecimal);
        context.put("usesParsed", usesIntegral || usesDecimal || parsers.contains("Boolean")
                || parsers.contains("OffsetDateTime"));
        final String filePath = getOptionsFilePath(op.operationId, (String) className);
        writeFile(filePath, renderOptionsTemplate("api/response_headers.mustache", context));
        postProcessFile(Path.of(filePath).toFile(), "source");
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

    /**
     * Hands the README and SKILLS the first operation that returns a {@code ByteStream}, as
     * {@code binaryStreamOperation} (with {@code binaryStreamGroup}, its operations map, and
     * {@code hasBinaryStreamOperation}), so the Streaming example calls a real operation of the
     * spec under generation. The first paged operation is handed over the same way, as
     * {@code pagedOperation}. Nothing is rendered when the spec has none.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final String[] flags = {"streamsBinary", "streamsSse", "streamsJsonLines", "hasPagesMethod"};
        final String[] names = {"binaryStream", "sseStream", "jsonLinesStream", "paged"};
        for (int kind = 0; kind < flags.length; kind++) {
            CodegenOperation found = null;
            Object group = null;
            final Object apiInfo = objs.get("apiInfo");
            if (apiInfo instanceof Map) {
                final Object apis = ((Map<String, Object>) apiInfo).get("apis");
                if (apis instanceof List) {
                    for (final Object api : (List<Object>) apis) {
                        final Object operations = ((Map<String, Object>) api).get("operations");
                        if (!(operations instanceof Map)) {
                            continue;
                        }
                        final Object list = ((Map<String, Object>) operations).get("operation");
                        if (!(list instanceof List)) {
                            continue;
                        }
                        for (final Object candidate : (List<Object>) list) {
                            final CodegenOperation op = (CodegenOperation) candidate;
                            final Object decorators =
                                    op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
                            if (found == null
                                    && decorators instanceof Map
                                    && Boolean.TRUE.equals(((Map<String, Object>) decorators).get(flags[kind]))) {
                                found = op;
                                group = operations;
                            }
                        }
                    }
                }
            }
            final String name = names[kind];
            objs.put("has" + Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Operation", found != null);
            if (found != null) {
                objs.put(name + "Operation", found);
                objs.put(name + "Group", group);
            }
        }
        return super.postProcessSupportingFileData(objs);
    }

    /**
     * A binary success response is returned as a {@code ByteStream} by the one operation method
     * (D119), so the return type becomes {@code ByteStream} and the decorator
     * {@code streamsBinary} tells the templates to call {@code invokeApiForStream}.
     */
    @SuppressWarnings("unchecked")
    static void markBinaryStream(final CodegenOperation op) {
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        final Object kind = d.get("streamKind");
        final boolean binary = "binary".equals(kind);
        d.put("streamsBinary", binary);
        if (binary) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        }
        final boolean sse = "sse".equals(kind) && Boolean.TRUE.equals(d.get("streamOnly"));
        final boolean jsonLines = "jsonlines".equals(kind) && Boolean.TRUE.equals(d.get("streamOnly"));
        d.put("streamsSse", sse);
        d.put("streamsJsonLines", jsonLines);
        if (sse || jsonLines) {
            final boolean text = sse && Boolean.TRUE.equals(d.get("streamEventIsText"));
            final Object declared = d.get("streamItemType");
            final String item = !text && declared != null ? declared.toString() : "String";
            final boolean typed = !"String".equals(item);
            d.put("streamTyped", typed);
            d.put("streamItemJava", item);
            op.returnType = (sse ? "SseStream<" : "JsonLinesStream<") + item + ">";
            op.returnBaseType = sse ? "SseStream" : "JsonLinesStream";
        }
    }

    /**
     * A multipart file parameter of an operation is a {@code BodySource} (a list of them for a
     * multi-file field), in every signature, so a file is streamed rather than read whole. Only
     * the operation's parameters change: a model keeps {@code InputStream} for the same property.
     *
     * @param op the operation to mark
     */
    static void markMultipartFiles(final CodegenOperation op) {
        if (!op.isMultipart) {
            return;
        }
        retypeFileParams(op.formParams);
        retypeFileParams(op.allParams);
    }

    private static void retypeFileParams(@Nullable final List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter p : params) {
            final boolean file =
                    p.isFormParam
                            && (p.isFile
                                    || p.isBinary
                                    || (p.isArray
                                            && p.items != null
                                            && (p.items.isFile || p.items.isBinary)));
            if (!file) {
                continue;
            }
            final String type = p.isArray ? "List<BodySource>" : "BodySource";
            p.dataType = type;
            p.baseType = "BodySource";
            p.datatypeWithEnum = type;
        }
    }

    /**
     * A raw binary request body is a {@code BodySource}: the operation takes it, in every
     * signature, instead of an {@code InputStream}. It runs before the shared pass, which copies
     * the body type into the signature arguments. Multipart and every other body kind keep the
     * type the spec maps.
     */
    static void markBinaryUpload(final CodegenOperation op) {
        final CodegenParameter body = op.bodyParam;
        if (body == null
                || !body.isBinary
                || op.isMultipart
                || (op.formParams != null && !op.formParams.isEmpty())) {
            return;
        }
        body.dataType = "BodySource";
        body.baseType = "BodySource";
        body.datatypeWithEnum = "BodySource";
        if (op.allParams != null) {
            for (final CodegenParameter p : op.allParams) {
                if (p.isBodyParam) {
                    p.dataType = "BodySource";
                    p.baseType = "BodySource";
                    p.datatypeWithEnum = "BodySource";
                }
            }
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
        if (op == null || op.vendorExtensions == null) {
            return;
        }
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        final Object pagination = d.get("pagination");
        if (pagination instanceof Map) {
            final Map<String, Object> p = (Map<String, Object>) pagination;
            p.put(
                    "javaPaginatorType",
                    "Paginator<" + p.get("itemType") + ", "
                            + (Boolean.TRUE.equals(p.get("isUrlPaged")) ? "Void" : p.get("cursorType")) + ">");
        }
        for (final String key : new String[] {"signatureArgs", "signatureArgsNoOptions"}) {
            final Object list = d.get(key);
            if (list instanceof List) {
                d.put(key, serverBeforeOptions((List<Map<String, Object>>) list));
            }
        }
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

    /** Returns a copy of the list with the server entry moved before the options entry. */
    static List<Map<String, Object>> serverBeforeOptions(List<Map<String, Object>> args) {
        final List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> server = null;
        for (final Map<String, Object> arg : args) {
            if (Boolean.TRUE.equals(arg.get("isServer"))) {
                server = arg;
            }
        }
        for (final Map<String, Object> arg : args) {
            if (arg == server) {
                continue;
            }
            if (server != null && Boolean.TRUE.equals(arg.get("isOptions"))) {
                out.add(server);
            }
            out.add(arg);
        }
        if (server != null && !out.contains(server)) {
            out.add(server);
        }
        return out;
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

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "src/test/resources";
    }

    /** {@inheritDoc} */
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

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "eclipse-temurin:21-jdk@sha256:b9142586f9712700c6c9e07adcedfb18608b1a3a056e4001423a3354adfa9d80";
    }

    /** {@inheritDoc} */
    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            /* -f fails on an HTTP error rather than saving the error page as
             * /tmp/gjf.jar (which would later fail as a corrupt jar); --retry
             * rides out transient GitHub-release hiccups; -S shows the error. */
            "[ -f /cache/gjf-1.28.0.jar ] || { curl -fSL --retry 5 --retry-delay 2"
                + " --retry-all-errors -o /cache/gjf-1.28.0.jar.part"
                + " https://github.com/google/google-java-format/releases/download/v1.28.0/google-java-format-1.28.0-all-deps.jar"
                + " && mv /cache/gjf-1.28.0.jar.part /cache/gjf-1.28.0.jar; }",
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
        /* GraalVM native-image reflection metadata. The generator knows every
         * model class it emits, so it lists them in a reflect-config.json under
         * META-INF/native-image (auto-detected by native-image) — without it,
         * Jackson cannot reflectively (de)serialize the model POJOs in a native
         * image and fails at runtime. */
        final String nativeImageFolder = Path.of(
            "src/main/resources", "META-INF", "native-image", pkg.replace(".", "/")).toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("reflect_config.mustache", nativeImageFolder, "reflect-config.json");
            filePlan.add("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".java");
            filePlan.add("api_error.mustache", errorsFolder, "ApiException.java");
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
            filePlan.add("event_stream.mustache", invokerFolder, "EventStream.java");
            filePlan.add(
                "server_sent_event.mustache", invokerFolder, "ServerSentEvent.java");
            filePlan.add("stream_options.mustache", invokerFolder, "StreamOptions.java");
            filePlan.add(
                "json_lines_stream.mustache", invokerFolder, "JsonLinesStream.java");
            filePlan.add("sse_stream.mustache", invokerFolder, "SseStream.java");
            filePlan.add("paginator.mustache", invokerFolder, "Paginator.java");
            filePlan.add("page.mustache", invokerFolder, "Page.java");
            filePlan.add("link_header.mustache", invokerFolder, "LinkHeader.java");
            filePlan.add("base_api.mustache", Path.of(invokerFolder, "api").toString(), "BaseApi.java");
            filePlan.add("configuration.mustache", invokerFolder, "Configuration.java");
            filePlan.add("transport_options.mustache", invokerFolder, "TransportOptions.java");
            filePlan.add("server_configuration.mustache", invokerFolder, "ServerConfiguration.java");
            filePlan.add("server_variable.mustache", invokerFolder, "ServerVariable.java");
            filePlan.add("servers.mustache", invokerFolder, "Servers.java");
            filePlan.add("object_serializer.mustache", invokerFolder, "ObjectSerializer.java");
            filePlan.add("value_serializer.mustache", Path.of(invokerFolder, "api").toString(), "ValueSerializer.java");
            filePlan.add("header_selector.mustache", Path.of(invokerFolder, "api").toString(), "HeaderSelector.java");
            filePlan.add(
                "constraint_validator.mustache", Path.of(invokerFolder, "api").toString(), "ConstraintValidator.java");
            filePlan.add("trace_context_util.mustache", invokerFolder, "TraceContextUtil.java");
            filePlan.add("call_hook.mustache", invokerFolder, "CallHook.java");
            filePlan.add("call_info.mustache", invokerFolder, "CallInfo.java");
            filePlan.add("call_observer.mustache", invokerFolder, "CallObserver.java");
            filePlan.add("call_outcome.mustache", invokerFolder, "CallOutcome.java");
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
     * Harvests API-key header names from the spec's {@code securitySchemes}
     * (type=apiKey, in=header) and exposes them as
     * {@code apiKeyHeaderNames} for {@code DefaultApiClient.java} so they
     * are added to the sensitive-header allowlist stripped on cross-origin
     * redirects (Bucket 3.1).
     */
    @Override
    public void processOpenAPI(OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        final List<Map<String, String>> apiKeyHeaderNames = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        if (openAPI.getComponents() != null
                && openAPI.getComponents().getSecuritySchemes() != null) {
            for (Map.Entry<String, SecurityScheme> entry :
                    openAPI.getComponents().getSecuritySchemes().entrySet()) {
                final SecurityScheme scheme = entry.getValue();
                if (scheme.getType() == SecurityScheme.Type.APIKEY
                        && scheme.getIn() == SecurityScheme.In.HEADER
                        && scheme.getName() != null
                        && !scheme.getName().isEmpty()) {
                    final String lower = scheme.getName().toLowerCase(java.util.Locale.ROOT);
                    if (seen.add(lower)) {
                        final Map<String, String> e = new HashMap<>();
                        e.put("name", escapeJavaLiteral(scheme.getName()));
                        e.put("lowerName", escapeJavaLiteral(lower));
                        apiKeyHeaderNames.add(e);
                    }
                }
            }
        }
        additionalProperties.put("apiKeyHeaderNames", apiKeyHeaderNames);
        additionalProperties.put("hasApiKeyHeaderNames", !apiKeyHeaderNames.isEmpty());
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
                        "javaString",
                        (fragment, writer) ->
                                writer.write(escapeForJavaString(fragment.execute())));
    }

    /**
     * Escapes raw text for use inside a Java string literal: backslash, double
     * quote and every control character.
     *
     * @param text the raw text
     * @return the text escaped for a Java string literal
     */
    private static String escapeForJavaString(@Nullable String text) {
        if (text == null) {
            return "";
        }
        final StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == '"') {
                out.append("\\\"");
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c < 0x20 || c == 0x7F) {
                out.append(String.format(java.util.Locale.ROOT, "\\u%04X", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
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
                        CodegenConstants.ARTIFACT_VERSION, "1.0.0", AbstractBetterCodegen::isMavenVersion);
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
        additionalProperties.put(
                "userAgentDefault", artifactId + "/" + artifactVersion + " (java)");

        final String invokerFolder =
                Path.of(sourceFolder, invokerPackage.replace(".", "/")).toString();
        final String clientClassName = (String) additionalProperties.get("clientClassName");
        filePlan.add(
                        "client.mustache", invokerFolder, clientClassName + ".java");
        filePlan.add(
                        "client_interface.mustache",
                        invokerFolder,
                        clientClassName + "Interface.java");

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            final String testFolder =
                    Path.of("src", "test", "java", invokerPackage.replace(".", "/")).toString();
            final String testApiFolder = Path.of(testFolder, "api").toString();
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
            final String testApiFolder = Path.of(testFolder, "api").toString();
            filePlan.add(
                            "test/api/PetApiTest.mustache", testApiFolder, "PetApiTest.java");
            filePlan.add(
                            "test/api/StoreApiTest.mustache", testApiFolder, "StoreApiTest.java");
            filePlan.add(
                            "test/OpenTelemetryCallHookTest.mustache",
                            testFolder,
                            "OpenTelemetryCallHookTest.java");
            filePlan.add(
                            "test/DefaultApiClientTest.mustache",
                            testFolder,
                            "DefaultApiClientTest.java");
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

    /** {@inheritDoc} */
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

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return Path.of(sourceFolder, invokerPackage.replace(".", "/"), "auth").toString();
    }

    /** {@inheritDoc} */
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
        ctx.put("isBearerWrapper", "BearerAuthenticator".equals(spec.baseClass()));
        ctx.put("isDigestWrapper", "DigestAuthenticator".equals(spec.baseClass()));
        ctx.put("schemeNameLiteral", escapeJavaLiteral(spec.schemeName()));
        ctx.put("superArgs", schemeSuperArgs(spec, envNameByField));
        recordOAuth2MetadataUrl(ctx, spec.isPrimary());
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /** The per-scheme authenticators that declare an oauth2MetadataUrl, for the test template (D190). */
    private final List<Map<String, Object>> oauth2MetadataUrlSchemes = new ArrayList<>();

    /**
     * Adds the escaped {@code oauth2MetadataUrlLiteral} to a scheme context that declares a metadata
     * URL, for every flow's class (the template reads it there), and lists only the primary
     * authenticator of the scheme under {@code oauth2MetadataUrlSchemes} for the generated test (D190).
     */
    private void recordOAuth2MetadataUrl(Map<String, Object> ctx, boolean primary) {
        if (!Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))) {
            return;
        }
        final String literal = escapeJavaLiteral((String) ctx.get("oauth2MetadataUrl"));
        ctx.put("oauth2MetadataUrlLiteral", literal);
        if (!primary) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>();
        entry.put("qualifiedClassName", ctx.get("package") + "." + ctx.get("className"));
        entry.put("oauth2MetadataUrlLiteral", literal);
        oauth2MetadataUrlSchemes.add(entry);
        additionalProperties.put("oauth2MetadataUrlSchemes", oauth2MetadataUrlSchemes);
    }

    private static String formatJavaScopes(@Nullable Map<String, String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return "List.of()";
        }
        return "List.of(\"" + String.join("\", \"", scopes.keySet()) + "\")";
    }

    /**
     * Escapes text for the body of a Java string literal.
     *
     * @param text raw text, possibly null
     * @return the text with backslashes, quotes and control characters escaped
     */
    static String escapeJavaLiteral(@Nullable String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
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
        for (final String arg : buildJavaSuperArgs(spec)) {
            final String envName = envNameByField.get(arg);
            resolved.add(
                    envName == null
                            ? arg
                            : "resolveCredential("
                                    + arg
                                    + ", \""
                                    + arg
                                    + "\", \""
                                    + escapeJavaLiteral(envName)
                                    + "\", environment)");
        }
        return resolved;
    }

    private List<String> buildJavaSuperArgs(SchemeAuthSpec spec) {
        if ("BasicAuthenticator".equals(spec.baseClass())
                || "DigestAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "username", "password");
        }
        if ("BearerAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "token");
        }
        if ("ApiKeyAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "\"" + escapeJavaLiteral(java.util.Objects.toString(spec.keyParamName(), "")) + "\"", "apiKey",
                    "ApiKeyLocation." + spec.keyIn());
        }
        if ("OAuth2ClientCredentialsAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "clientId", "clientSecret",
                    "\"" + spec.tokenUrl() + "\"", formatJavaScopes(spec.scopes()));
        }
        if ("OAuth2PasswordAuthenticator".equals(spec.baseClass())) {
            final String refreshArg = spec.refreshUrl() != null
                    ? "\"" + spec.refreshUrl() + "\"" : "(String) null";
            return List.of("host", "clientId", "clientSecret",
                    "\"" + spec.tokenUrl() + "\"", "username", "password",
                    formatJavaScopes(spec.scopes()), refreshArg);
        }
        if ("OAuth2AuthorizationCodeAuthenticator".equals(spec.baseClass())) {
            final String refreshArg = spec.refreshUrl() != null
                    ? "\"" + spec.refreshUrl() + "\"" : "(String) null";
            return List.of("host", "clientId", "clientSecret",
                    "\"" + spec.authorizationUrl() + "\"", "\"" + spec.tokenUrl() + "\"",
                    "redirectUri", formatJavaScopes(spec.scopes()), refreshArg);
        }
        if ("OAuth2ImplicitAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "clientId",
                    "\"" + spec.authorizationUrl() + "\"", formatJavaScopes(spec.scopes()));
        }
        if ("OAuth2DeviceAuthorizationAuthenticator".equals(spec.baseClass())) {
            final String refreshArg = spec.refreshUrl() != null
                    ? "\"" + spec.refreshUrl() + "\"" : "(String) null";
            return List.of("host", "clientId",
                    "\"" + spec.authorizationUrl() + "\"", "\"" + spec.tokenUrl() + "\"",
                    formatJavaScopes(spec.scopes()), refreshArg);
        }
        if ("OpenIdConnectAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "\"" + spec.openIdConnectUrl() + "\"",
                    "clientId", "clientSecret", "redirectUri", "List.of()");
        }
        return List.of();
    }

    /** {@inheritDoc} */
    @Override
    protected String generateOptionsFileContent(
            CodegenOperation op, List<CodegenParameter> optionsParams, String className) {
        final List<Map<String, Object>> params = new ArrayList<>();
        final List<Map<String, Object>> requiredParams = new ArrayList<>();
        /* The shared pass captures the named examples only after the Options files are written, so
         * capture them here first or an optional parameter's examples never reach its setter (F893). */
        capturePluralExamplesForParameters(optionsParams);
        for (final CodegenParameter p : optionsParams) {
            final Map<String, Object> param = new HashMap<>();
            param.put("paramName", p.paramName);
            param.put("getterName", accessorName(p.paramName));
            param.put("baseName", p.baseName);
            param.put("dataType", p.dataType);
            param.put("required", p.required);
            param.put("requiredNullable", isRequiredNullableQuery(p));
            // Thread the spec parameter's deprecated flag into the Options field so
            // the generated field and accessor carry @Deprecated (and a @deprecated
            // Javadoc tag), mirroring the model-property deprecation idiom. A param
            // declared deprecated:true in the spec otherwise shows callers no
            // deprecation warning on the Options object.
            param.put("deprecated", p.isDeprecated);
            // Thread the spec parameter description into the Options field so the
            // generated accessor Javadoc documents what the parameter means,
            // matching the per-parameter documentation the other SDKs carry.
            if (p.description != null && !p.description.isBlank()) {
                param.put("description", endWithPeriod(p.description.strip()));
            }
            // Array/map params are stored and returned by reference, so SpotBugs
            // flags EI_EXPOSE_REP/EI_EXPOSE_REP2 on the generated accessor and
            // constructor. Rather than suppress (a class-level @SuppressFBWarnings
            // for a member-level bug is itself reported as US_USELESS_SUPPRESSION
            // under default SpotBugs), the template defensively copies the
            // collection into an immutable view, which SpotBugs recognizes as
            // exposure-safe — no suppression and no config relaxation needed.
            final String copyFactory = collectionCopyFactory(p);
            param.put("isMutableCollection", copyFactory != null);
            // A format: byte parameter is a mutable byte[]; it is copied in and
            // out so the options object never shares the caller's array.
            param.put("isByteArrayParam", "byte[]".equals(p.dataType));
            // Named examples of an optional parameter belong on its setter, as the
            // required ones belong on the operation (F893).
            final Object pluralExamples =
                    p.vendorExtensions == null ? null : p.vendorExtensions.get("pluralExamples");
            if (pluralExamples instanceof List && !((List<?>) pluralExamples).isEmpty()) {
                param.put("pluralExamples", pluralExamples);
            }
            if (copyFactory != null) {
                param.put("copyFactory", copyFactory);
            }
            params.add(param);
            if (p.required) {
                requiredParams.add(param);
            }
        }

        final Set<String> modelTypes = new LinkedHashSet<>();
        for (final CodegenParameter p : optionsParams) {
            if (!p.isPrimitiveType
                    && !p.isArray
                    && !p.isMap
                    && p.baseType != null
                    && !languageSpecificPrimitives.contains(p.baseType)
                    && !typeMapping.containsValue(p.baseType)) {
                modelTypes.add(p.baseType);
            }
            // A $ref to a top-level enum carries its enum type name in dataType
            // (baseType is null); the generated enum lives in the models package
            // and must be imported by the Options class.
            if (p.isEnumRef
                    && p.dataType != null
                    && !languageSpecificPrimitives.contains(p.dataType)
                    && !typeMapping.containsValue(p.dataType)) {
                modelTypes.add(p.dataType);
            }
            // An object-typed (style form/deepObject) or content-encoded
            // parameter may carry the model name only in dataType.
            if (!p.isArray
                    && !p.isMap
                    && p.dataType != null
                    && p.dataType.matches("[A-Z][A-Za-z0-9_]*")
                    && !languageSpecificPrimitives.contains(p.dataType)
                    && !typeMapping.containsValue(p.dataType)
                    && !importMapping.containsKey(p.dataType)) {
                modelTypes.add(p.dataType);
            }
            if ((p.isArray || p.isMap)
                    && p.items != null
                    && p.items.baseType != null
                    && !p.items.isPrimitiveType
                    && !languageSpecificPrimitives.contains(p.items.baseType)
                    && !typeMapping.containsValue(p.items.baseType)) {
                modelTypes.add(p.items.baseType);
            }
        }

        final Set<String> extraImports = libraryImportsOf(
                optionsParams.stream().map(p -> p.dataType).collect(Collectors.toList()));

        final String apiPkg = apiPackage();
        final Map<String, Object> context = new HashMap<>();
        context.put("package", apiPkg + ".options");
        context.put("modelPackage", modelPackage());
        context.put("className", className);
        context.put("operationId", op.operationId);
        // A paged operation's Options object can copy itself, so every page is sent with its own cursor.
        final Object opDecorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        context.put(
                "hasCopy",
                opDecorators instanceof Map
                        && Boolean.TRUE.equals(((Map<?, ?>) opDecorators).get("hasPagesMethod")));
        context.put("params", params);
        context.put("requiredParams", requiredParams);
        context.put("modelImports", new ArrayList<>(modelTypes));
        context.put("hasModelImports", !modelTypes.isEmpty());
        context.put("extraImports", new ArrayList<>(extraImports));
        context.put("hasExtraImports", !extraImports.isEmpty());
        return renderOptionsTemplate("api/options.mustache", context);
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

    /** {@inheritDoc} */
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

    /** The imports of every model file come from the shared generator's plan. */
    @Override
    protected boolean plansModelImports() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> templateUses(
            final DecidedModel view, final Map<ModelId, DecidedModel> all) {
        return JavaModelDescriptor.fixedUses(view, all);
    }

    /**
     * Whether a wire header name is Set-Cookie, ignoring ASCII case. Header names are ASCII, so the
     * case-insensitive region match needs no locale-sensitive case mapping.
     */
    private static boolean isSetCookie(final String name) {
        return name.length() == "set-cookie".length() && name.regionMatches(true, 0, "set-cookie", 0, name.length());
    }

    /**
     * Each model declares a nested static class Builder, and Java rejects a nested class with the
     * name of its enclosing class, so a model named Builder takes the Model suffix.
     */
    @Override
    protected Set<String> sdkOwnTypeNames() {
        return Set.of("Builder");
    }
}

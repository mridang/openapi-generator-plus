package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.NamingConvention;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.CodegenModel;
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

    private static final Set<String> NUMERIC_DATA_TYPES =
            Set.of("Integer", "Long", "Double", "Float", "Short", "BigDecimal");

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

        typeMapping.put("array", "List");
        typeMapping.put("map", "Map");
        typeMapping.put("set", "Set");
        typeMapping.put("boolean", "Boolean");
        typeMapping.put("string", "String");
        typeMapping.put("int", "Integer");
        typeMapping.put("integer", "Integer");
        typeMapping.put("long", "Long");
        typeMapping.put("short", "Short");
        typeMapping.put("float", "Float");
        typeMapping.put("double", "Double");
        typeMapping.put("number", "BigDecimal");
        typeMapping.put("decimal", "BigDecimal");
        typeMapping.put("char", "String");
        typeMapping.put("object", "Object");
        typeMapping.put("AnyType", "Object");
        typeMapping.put("binary", "InputStream");
        typeMapping.put("ByteArray", "byte[]");
        typeMapping.put("byte", "byte[]");
        typeMapping.put("file", "InputStream");
        typeMapping.put("date", "LocalDate");
        typeMapping.put("DateTime", "OffsetDateTime");
        typeMapping.put("date-time", "OffsetDateTime");
        typeMapping.put("time", "LocalTime");
        typeMapping.put("duration", "Duration");
        typeMapping.put("UUID", "UUID");
        typeMapping.put("URI", "URI");
        typeMapping.put("BigDecimal", "BigDecimal");

        importMapping.put("List", "java.util.List");
        importMapping.put("Set", "java.util.Set");
        importMapping.put("Map", "java.util.Map");
        importMapping.put("ArrayList", "java.util.ArrayList");
        importMapping.put("Arrays", "java.util.Arrays");
        importMapping.put("LinkedHashSet", "java.util.LinkedHashSet");
        importMapping.put("HashMap", "java.util.HashMap");
        importMapping.put("LocalDate", "java.time.LocalDate");
        importMapping.put("OffsetDateTime", "java.time.OffsetDateTime");
        importMapping.put("LocalTime", "java.time.LocalTime");
        importMapping.put("Duration", "java.time.Duration");
        importMapping.put("BigDecimal", "java.math.BigDecimal");
        importMapping.put("UUID", "java.util.UUID");
        importMapping.put("URI", "java.net.URI");
        importMapping.put("InputStream", "java.io.InputStream");
        importMapping.put("JsonProperty", "com.fasterxml.jackson.annotation.JsonProperty");
        importMapping.put("JsonValue", "com.fasterxml.jackson.annotation.JsonValue");
        importMapping.put("JsonCreator", "com.fasterxml.jackson.annotation.JsonCreator");
        importMapping.put("JsonInclude", "com.fasterxml.jackson.annotation.JsonInclude");
        importMapping.put("JsonTypeName", "com.fasterxml.jackson.annotation.JsonTypeName");
        importMapping.put("JsonTypeInfo", "com.fasterxml.jackson.annotation.JsonTypeInfo");
        importMapping.put("JsonSubTypes", "com.fasterxml.jackson.annotation.JsonSubTypes");

        languageSpecificPrimitives =
                new HashSet<>(
                        Arrays.asList(
                                "int", "long", "float", "double", "boolean", "byte", "short",
                                "char", "Integer", "Long", "Float", "Double", "Boolean", "String",
                                "Object", "byte[]", "void", "BodySource"));

        instantiationTypes.put("array", "ArrayList");
        instantiationTypes.put("set", "LinkedHashSet");
        instantiationTypes.put("map", "HashMap");

        reservedWords = new HashSet<>(loadReservedWords("/reserved-words/java.txt"));
        // The literals are not keywords but are just as illegal as an
        // identifier, so a property named null/true/false must be escaped.
        reservedWords.addAll(Set.of("null", "true", "false", "_"));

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
                putListImportWhenReferenced(processed, ops);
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
     * Names of {@code java.lang} types that generated sources use unqualified. A model of the
     * same name would shadow them across the whole models package.
     */
    private static final Set<String> JAVA_LANG_CLASHES =
            Set.of(
                    "Error", "Exception", "Throwable", "String", "Object", "Integer", "Long",
                    "Short", "Byte", "Double", "Float", "Boolean", "Character", "Number", "Void",
                    "Class", "Enum", "Record", "Override", "Deprecated", "Thread", "System");

    /**
     * Prefixes a model named like a {@code java.lang} type with {@code Model}: {@code Error}
     * would shadow {@code java.lang.Error} (error-prone JavaLangClash) and {@code String} or
     * {@code Object} would break every model that uses them. {@code Result} has no java.lang
     * counterpart and keeps its own name.
     */
    @Override
    public String toModelName(String name) {
        final String modelName = super.toModelName(name);
        if (JAVA_LANG_CLASHES.contains(modelName)) {
            return "Model" + modelName;
        }
        return modelName;
    }

    /**
     * Escapes a Java reserved word with a {@code Value} suffix, so {@code default} becomes
     * {@code defaultValue} and {@code TRY} (an enum constant) becomes {@code TRY_VALUE}. The shared
     * {@code _} prefix is not usable: Checkstyle's ParameterName and MemberName need a leading
     * lowercase letter, so every escaped constructor parameter and field failed the static
     * analysis. A bare underscore has no stem, so it becomes {@code underscoreValue}.
     */
    @Override
    public String escapeReservedWord(String name) {
        final String stem = name.replaceFirst("^_+", "");
        if (stem.isEmpty()) {
            return "underscoreValue";
        }
        return stem.chars().noneMatch(Character::isLowerCase) ? stem + "_VALUE" : stem + "Value";
    }

    /**
     * Names an inline enum after the property's own name, not its {@code Value} escape: the
     * {@code class} property's enum is {@code ClassEnum}, as it was before the escape changed. The
     * wire name decides whether the property was escaped, so a real property named
     * {@code defaultValue} keeps the name {@code DefaultValueEnum}.
     */
    @Override
    public String toEnumName(CodegenProperty property) {
        final String wire = property.baseName == null ? property.name : property.baseName;
        final String cased = applyVarNameCasing(sanitizeName(wire));
        final String name = isReservedWord(cased) ? cased : property.name;
        return Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Enum";
    }

    /**
     * Applies the {@link #toModelName} prefix to $ref property and parameter types. A schema reference
     * names a component model, so it is resolved before the type mapping (issue #300): a model named
     * {@code File} is referenced as {@code File}, not as the {@code InputStream} a binary format maps to.
     */
    @Override
    @SuppressWarnings("rawtypes")
    public String getSchemaType(Schema schema) {
        if (schema != null && schema.get$ref() != null) {
            final String model = toModelName(ModelUtils.getSimpleRef(schema.get$ref()));
            return "Error".equals(model) ? "Model" + model : model;
        }
        final String type = super.getSchemaType(schema);
        if ("Error".equals(type)) {
            return "Model" + type;
        }
        return type;
    }

    /**
     * The arguments an operation adds to its own signature: the per-call {@code options} object,
     * the {@code server} override and the {@code requestContentType} selector. A path or body
     * parameter named like one is suffixed so the method never has two parameters of one name
     * (F1055).
     */
    @Override
    protected Set<String> getInjectedArgumentNames() {
        // timeout, maxRetries and headers are the per-call settings every Options object
        // carries, so a parameter named like one becomes timeoutParam and so on.
        return Set.of(
                "options",
                "server",
                "requestContentType",
                "timeout",
                "maxRetries",
                "headers");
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

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getVarCasing() {
        return NamingConvention.CAMEL_CASE;
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getOperationIdCasing() {
        return NamingConvention.CAMEL_CASE;
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getEnumCasing() {
        return NamingConvention.UPPER_SNAKE_CASE;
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

    /** {@inheritDoc} */
    @Override
    protected String getUniqueItemsSetType() {
        return "LinkedHashSet<";
    }

    /** {@inheritDoc} */
    @Override
    protected String getArrayTypeTemplate() {
        return "%1$s<%2$s>";
    }

    /** {@inheritDoc} */
    @Override
    protected String getMapTypeTemplate() {
        return "%1$s<%2$s, %3$s>";
    }

    /**
     * Processes user-supplied codegen options after they are
     * resolved. Reads the invoker package, Maven coordinates,
     * and source folder, then registers all supporting files
     * for the client skeleton, exceptions, auth, serialization,
     * and optional test scaffolding.
     */
    @Override
    protected List<SupportingFileSpec> getSupportingFileSpecs() {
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
        final List<SupportingFileSpec> specs = new ArrayList<>(List.of(
            new SupportingFileSpec("readme.mustache", "", "README.md"),
            new SupportingFileSpec("skills.mustache", "", "SKILLS.md"),
            new SupportingFileSpec("reflect_config.mustache", nativeImageFolder, "reflect-config.json"),
            new SupportingFileSpec("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".java"),
            new SupportingFileSpec("api_error.mustache", errorsFolder, "ApiException.java"),
            new SupportingFileSpec("errors/ErrorFactory.mustache", errorsFolder, "ErrorFactory.java"),
            new SupportingFileSpec("errors/SerializationException.mustache", errorsFolder, "SerializationException.java"),
            new SupportingFileSpec("errors/OAuth2ServerException.mustache", errorsFolder, "OAuth2ServerException.java"),
            new SupportingFileSpec("errors/OAuth2TokenException.mustache", errorsFolder, "OAuth2TokenException.java"),
            new SupportingFileSpec("errors/ClientException.mustache", errorsFolder, "ClientException.java"),
            new SupportingFileSpec("errors/ServerException.mustache", errorsFolder, "ServerException.java"),
            new SupportingFileSpec("errors/BadRequestException.mustache", errorsFolder, "BadRequestException.java"),
            new SupportingFileSpec("errors/UnauthorizedException.mustache", errorsFolder, "UnauthorizedException.java"),
            new SupportingFileSpec("errors/ForbiddenException.mustache", errorsFolder, "ForbiddenException.java"),
            new SupportingFileSpec("errors/NotFoundException.mustache", errorsFolder, "NotFoundException.java"),
            new SupportingFileSpec("errors/ConflictException.mustache", errorsFolder, "ConflictException.java"),
            new SupportingFileSpec("errors/PaymentRequiredException.mustache", errorsFolder, "PaymentRequiredException.java"),
            new SupportingFileSpec("errors/MethodNotAllowedException.mustache", errorsFolder, "MethodNotAllowedException.java"),
            new SupportingFileSpec("errors/RequestTimeoutException.mustache", errorsFolder, "RequestTimeoutException.java"),
            new SupportingFileSpec("errors/GoneException.mustache", errorsFolder, "GoneException.java"),
            new SupportingFileSpec("errors/PayloadTooLargeException.mustache", errorsFolder, "PayloadTooLargeException.java"),
            new SupportingFileSpec("errors/UnsupportedMediaTypeException.mustache", errorsFolder, "UnsupportedMediaTypeException.java"),
            new SupportingFileSpec("errors/LockedException.mustache", errorsFolder, "LockedException.java"),
            new SupportingFileSpec("errors/NotImplementedException.mustache", errorsFolder, "NotImplementedException.java"),
            new SupportingFileSpec("errors/BadGatewayException.mustache", errorsFolder, "BadGatewayException.java"),
            new SupportingFileSpec("errors/ServiceUnavailableException.mustache", errorsFolder, "ServiceUnavailableException.java"),
            new SupportingFileSpec("errors/GatewayTimeoutException.mustache", errorsFolder, "GatewayTimeoutException.java"),
            new SupportingFileSpec("errors/UnprocessableEntityException.mustache", errorsFolder, "UnprocessableEntityException.java"),
            new SupportingFileSpec("errors/TooManyRequestsException.mustache", errorsFolder, "TooManyRequestsException.java"),
            new SupportingFileSpec("errors/InternalServerErrorException.mustache", errorsFolder, "InternalServerErrorException.java"),
            new SupportingFileSpec("errors/NetworkException.mustache", errorsFolder, "NetworkException.java"),
            new SupportingFileSpec("errors/NetworkTimeoutException.mustache", errorsFolder, "NetworkTimeoutException.java"),
            new SupportingFileSpec("errors/StreamException.mustache", errorsFolder, "StreamException.java"),
            new SupportingFileSpec("errors/ResponseTooLargeException.mustache", errorsFolder, "ResponseTooLargeException.java"),
            new SupportingFileSpec("errors/PaginationException.mustache", errorsFolder, "PaginationException.java"),
            new SupportingFileSpec("api_client.mustache", invokerFolder, "ApiClient.java"),
            new SupportingFileSpec("default_api_client.mustache", invokerFolder, "DefaultApiClient.java"),
            new SupportingFileSpec("api_response.mustache", invokerFolder, "ApiHttpResponse.java"),
            new SupportingFileSpec("api_result.mustache", invokerFolder, "ApiResult.java"),
            new SupportingFileSpec(
                "api_stream_response.mustache", invokerFolder, "ApiStreamResponse.java"),
            new SupportingFileSpec("body_source.mustache", invokerFolder, "BodySource.java"),
            new SupportingFileSpec(
                    "cancellation_token.mustache", invokerFolder, "CancellationToken.java"),
            new SupportingFileSpec("clock.mustache", invokerFolder, "Clock.java"),
            new SupportingFileSpec("system_clock.mustache", invokerFolder, "SystemClock.java"),
            new SupportingFileSpec("byte_stream.mustache", invokerFolder, "ByteStream.java"),
            new SupportingFileSpec("event_stream.mustache", invokerFolder, "EventStream.java"),
            new SupportingFileSpec(
                "server_sent_event.mustache", invokerFolder, "ServerSentEvent.java"),
            new SupportingFileSpec("stream_options.mustache", invokerFolder, "StreamOptions.java"),
            new SupportingFileSpec(
                "json_lines_stream.mustache", invokerFolder, "JsonLinesStream.java"),
            new SupportingFileSpec("sse_stream.mustache", invokerFolder, "SseStream.java"),
            new SupportingFileSpec("paginator.mustache", invokerFolder, "Paginator.java"),
            new SupportingFileSpec("page.mustache", invokerFolder, "Page.java"),
            new SupportingFileSpec("link_header.mustache", invokerFolder, "LinkHeader.java"),
            new SupportingFileSpec("base_api.mustache", Path.of(invokerFolder, "api").toString(), "BaseApi.java"),
            new SupportingFileSpec("configuration.mustache", invokerFolder, "Configuration.java"),
            new SupportingFileSpec("transport_options.mustache", invokerFolder, "TransportOptions.java"),
            new SupportingFileSpec("server_configuration.mustache", invokerFolder, "ServerConfiguration.java"),
            new SupportingFileSpec("server_variable.mustache", invokerFolder, "ServerVariable.java"),
            new SupportingFileSpec("servers.mustache", invokerFolder, "Servers.java"),
            new SupportingFileSpec("object_serializer.mustache", invokerFolder, "ObjectSerializer.java"),
            new SupportingFileSpec("value_serializer.mustache", Path.of(invokerFolder, "api").toString(), "ValueSerializer.java"),
            new SupportingFileSpec("header_selector.mustache", Path.of(invokerFolder, "api").toString(), "HeaderSelector.java"),
            new SupportingFileSpec(
                "constraint_validator.mustache", Path.of(invokerFolder, "api").toString(), "ConstraintValidator.java"),
            new SupportingFileSpec("trace_context_util.mustache", invokerFolder, "TraceContextUtil.java"),
            new SupportingFileSpec("call_hook.mustache", invokerFolder, "CallHook.java"),
            new SupportingFileSpec("call_info.mustache", invokerFolder, "CallInfo.java"),
            new SupportingFileSpec("call_observer.mustache", invokerFolder, "CallObserver.java"),
            new SupportingFileSpec("call_outcome.mustache", invokerFolder, "CallOutcome.java"),
            new SupportingFileSpec(
                "open_telemetry_call_hook.mustache", invokerFolder, "OpenTelemetryCallHook.java"),
            new SupportingFileSpec("pom.mustache", "", "pom.xml"),
            new SupportingFileSpec(
                "checkstyle_suppressions.mustache", "", "checkstyle-suppressions.xml"),
            new SupportingFileSpec("authenticator.mustache", Path.of(invokerFolder, "auth").toString(), "Authenticator.java"),
            new SupportingFileSpec("makefile.mustache", "", "Makefile"),
            new SupportingFileSpec("editorconfig.mustache", "", ".editorconfig"),
            new SupportingFileSpec("gitignore.mustache", "", ".gitignore"),
            new SupportingFileSpec(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES")
        ));
        if (emitUnitTests()) {
            /* Only the test runner reads it, so it ships with the tests and not without them. */
            specs.add(new SupportingFileSpec(
                "junit_platform_properties.mustache",
                "src/test/resources",
                "junit-platform.properties"));
        }
        if (generateExamples) {
            /* The examples are a test source root of their own (the pom adds it with
             * build-helper), so they compile with the tests and never ship in the jar. */
            specs.add(new SupportingFileSpec(
                "examples/Quickstart.mustache",
                Path.of("src", "examples", "java", pkg.replace(".", "/"), "examples").toString(),
                "Quickstart.java"));
        }
        return specs;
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
                        (fragment, writer) -> writer.write(docComment(fragment.execute())))
                .put(
                        "javaString",
                        (fragment, writer) ->
                                writer.write(escapeForJavaString(fragment.execute())));
    }

    /** The javadoc continuation marker (see {@link #docComment}). */
    @Override
    protected String docCommentPrefix() {
        return " * ";
    }

    /** Neutralises the comment terminator and HTML in one line of javadoc prose. */
    @Override
    protected String escapeDocCommentLine(String line) {
        return escapeForJavadoc(line);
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

    /**
     * Neutralises the angle brackets and ampersands javadoc reads as HTML. An inline
     * {@code literal} tag is used rather than an HTML entity because the
     * formatting spec forbids entities in generated source, and because the
     * rendered text is then the prose the document actually wrote.
     *
     * @param text the doc-comment prose to escape
     * @return the prose with each angle bracket wrapped in an inline literal tag
     */
    private static String escapeForJavadoc(@Nullable String text) {
        if (text == null) {
            return "";
        }
        /* A literal comment terminator would end the doc comment early, so
         * its slash is moved into an inline literal tag as well. A bare
         * ampersand is a bad HTML entity to doclint, so it is wrapped too;
         * it goes first so the tags added below are not rewritten. */
        return text.replace("&", "{@literal &}")
                .replace("<", "{@literal <}")
                .replace(">", "{@literal >}")
                .replace("*/", "*{@literal /}");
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
        supportingFiles.add(
                new SupportingFile(
                        "client.mustache", invokerFolder, clientClassName + ".java"));
        supportingFiles.add(
                new SupportingFile(
                        "client_interface.mustache",
                        invokerFolder,
                        clientClassName + "Interface.java"));

        if (emitUnitTests()) {
            final String testFolder =
                    Path.of("src", "test", "java", invokerPackage.replace(".", "/")).toString();
            final String testApiFolder = Path.of(testFolder, "api").toString();
            supportingFiles.add(
                    new SupportingFile(
                            "test/DefaultApiClientUnitTest.mustache",
                            testFolder,
                            "DefaultApiClientUnitTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/TransportOptionsTest.mustache",
                            testFolder,
                            "TransportOptionsTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/HeaderSelectorTest.mustache",
                            testApiFolder,
                            "HeaderSelectorTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ValueSerializerTest.mustache",
                            testApiFolder,
                            "ValueSerializerTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/TraceContextUtilTest.mustache",
                            testFolder,
                            "TraceContextUtilTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/CallHookTest.mustache", testFolder, "CallHookTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ConfigurationTest.mustache",
                            testFolder,
                            "ConfigurationTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ServerConfigurationTest.mustache",
                            testFolder,
                            "ServerConfigurationTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ServerVariableTest.mustache",
                            testFolder,
                            "ServerVariableTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ApiResultTest.mustache",
                            testFolder,
                            "ApiResultTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/EventStreamTest.mustache",
                            testFolder,
                            "EventStreamTest.java"));
        }

        if (generateTests) {
            final String testFolder =
                    Path.of("src", "test", "java", invokerPackage.replace(".", "/")).toString();
            final String testApiFolder = Path.of(testFolder, "api").toString();
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/PetApiTest.mustache", testApiFolder, "PetApiTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/StoreApiTest.mustache", testApiFolder, "StoreApiTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/OpenTelemetryCallHookTest.mustache",
                            testFolder,
                            "OpenTelemetryCallHookTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/DefaultApiClientTest.mustache",
                            testFolder,
                            "DefaultApiClientTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ObjectSerializerTest.mustache",
                            testFolder,
                            "ObjectSerializerTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ChasmContainer.mustache", testFolder, "ChasmContainer.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/SquidContainer.mustache", testFolder, "SquidContainer.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/BaseApiTest.mustache",
                            testFolder,
                            "BaseApiTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ClientTest.mustache",
                            testFolder,
                            "ClientTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ApiExceptionTest.mustache",
                            testFolder,
                            "ApiExceptionTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ReadmeTest.mustache",
                            testFolder,
                            "ReadmeTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/SkillsTest.mustache",
                            testFolder,
                            "SkillsTest.java"));
            final String testModelsFolder = Path.of(testFolder, "models").toString();
            supportingFiles.add(
                    new SupportingFile(
                            "test/MetadataTest.mustache",
                            testModelsFolder,
                            "MetadataTest.java"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ComposedSchemaTest.mustache",
                            testModelsFolder,
                            "ComposedSchemaTest.java"));

        }
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return sourceFolder;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean setsDiscriminatorParent() {
        return true;
    }

    /**
     * Builds the argument list a classic allOf child passes to its base
     * constructor: the base's own properties, in the base's order, read from
     * the child's builder. A required non-nullable property is checked here,
     * so the base constructor can take it as non-null.
     */
    @Override
    protected void decorateClassicDiscriminatorChild(
            final CodegenModel child, final CodegenModel base) {
        final List<String> args = new ArrayList<>();
        for (final CodegenProperty property : base.vars) {
            final String value = "builder." + property.name;
            if (property.required && !property.isNullable) {
                args.add(
                        "java.util.Objects.requireNonNull("
                                + value
                                + ", \""
                                + property.name
                                + " is required\")");
            } else {
                args.add(value);
            }
        }
        child.vendorExtensions.put("superArgs", String.join(", ", args));
    }

    /** {@inheritDoc} */
    @Override
    protected boolean setsDiscriminatorDefaultOnChildren() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean demotesDiscriminatorFromRequiredVars() {
        return true;
    }

    /**
     * Returns the default value expression for a schema type.
     * Arrays default to empty ArrayList or LinkedHashSet for
     * unique items; maps default to empty HashMap. String enum
     * schemas with a default return the raw value so that
     * {@code updateCodegenPropertyEnum} can match it to an enum
     * var and produce {@code StatusEnum.PLACED}. Non-enum scalar
     * schemas carrying a {@code default} render it as a Java
     * literal (quoted string, numeric, {@code L}/{@code F}-suffixed
     * long/float, or boolean) so the model field is initialized to
     * the schema default. This makes an absent JSON key fall back
     * to the default while an explicit JSON null is still preserved
     * (Jackson overwrites the initializer only when the key is
     * present). All other types return null.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    @Override
    public String toDefaultValue(Schema schema) {
        final Schema unaliased = ModelUtils.unaliasSchema(this.openAPI, schema);
        if (hasJsonNullDefault(unaliased)) {
            return "null";
        }
        final String dateDefault = toDateDefaultValue(unaliased);
        if (dateDefault != null) {
            return dateDefault;
        }
        if (ModelUtils.isArraySchema(unaliased) || ModelUtils.isMapSchema(unaliased)) {
            final String containerDefault = toContainerDefaultValue(unaliased);
            if (containerDefault != null) {
                return containerDefault;
            }
        }
        if (ModelUtils.isArraySchema(unaliased)) {
            if (Boolean.TRUE.equals(unaliased.getUniqueItems())) {
                return "new LinkedHashSet<>()";
            }
            return "new ArrayList<>()";
        } else if (ModelUtils.isMapSchema(unaliased)) {
            return "new HashMap<>()";
        }
        if (ModelUtils.isStringSchema(unaliased)
                && unaliased.getDefault() != null
                && unaliased.getEnum() != null
                && !unaliased.getEnum().isEmpty()) {
            return unaliased.getDefault().toString();
        }
        if (unaliased.getDefault() != null) {
            if (ModelUtils.isStringSchema(unaliased)) {
                return "\"" + escapeForJavaString(String.valueOf(unaliased.getDefault())) + "\"";
            }
            if (ModelUtils.isLongSchema(unaliased)) {
                return unaliased.getDefault() + "L";
            }
            if (ModelUtils.isFloatSchema(unaliased)) {
                return unaliased.getDefault() + "F";
            }
            // A {@code number} with {@code format: double} maps to
            // {@code Double}; the D suffix makes an integral default such as
            // {@code 2} a double literal (a bare int does not box to Double).
            if (ModelUtils.isDoubleSchema(unaliased)) {
                return unaliased.getDefault() + "D";
            }
            // A format-less {@code number} (and the explicit
            // {@code decimal} type) maps to {@code BigDecimal}, which
            // has no numeric-literal conversion. A bare literal like
            // {@code 12.5} would not compile, so wrap the default in a
            // {@code BigDecimal(String)} constructor. Using a string
            // also preserves the exact decimal value.
            if (ModelUtils.isNumberSchema(unaliased)
                    || ModelUtils.isDecimalSchema(unaliased)) {
                return "new java.math.BigDecimal(\""
                        + escapeText(String.valueOf(unaliased.getDefault()))
                        + "\")";
            }
            if (ModelUtils.isIntegerSchema(unaliased)
                    || ModelUtils.isBooleanSchema(unaliased)) {
                return unaliased.getDefault().toString();
            }
        }
        return null;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean rendersInlineEnumDefaults() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    @SuppressWarnings("rawtypes")
    protected String formatArrayDefault(
            final Schema schema, final String itemType, final List<String> elements) {
        final String container = Boolean.TRUE.equals(schema.getUniqueItems())
                ? "new java.util.LinkedHashSet<>(" : "new java.util.ArrayList<>(";
        return container + "java.util.List.of(" + String.join(", ", elements) + "))";
    }

    /** {@inheritDoc} */
    @Override
    protected String formatEnumDefault(final String enumType, final String member) {
        return enumType + "." + member;
    }

    /** {@inheritDoc} */
    @Override
    protected String enumRawType(final EnumValueKind kind, final boolean isLong) {
        switch (kind) {
            case INTEGER:
                return isLong ? "long" : "int";
            case NUMBER:
                return "double";
            case BOOLEAN:
                return "boolean";
            case STRING:
            default:
                return "String";
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>A 64-bit integer takes the {@code L} suffix: a value past the int range does not compile
     * without it.
     */
    @Override
    public String formatEnumLiteral(
            final EnumValueKind kind, final String value, final boolean isLong) {
        final String literal = formatEnumLiteral(kind, value);
        return kind == EnumValueKind.INTEGER && isLong ? literal + "L" : literal;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The union wrapper has one {@code of<Variant>} factory per branch; a {@code Long} branch
     * takes a long literal.
     */
    @Override
    @Nullable
    protected String formatUnionDefault(
            final String unionType, final int branch, final String branchType, final String literal) {
        if (!branchType.matches("[A-Za-z][A-Za-z0-9]*")) {
            return null;
        }
        final String typed = "Long".equals(branchType) && literal.matches("-?[0-9]+")
                ? literal + "L" : literal;
        return unionType + ".of" + branchType + "(" + typed + ")";
    }

    /** {@inheritDoc} */
    @Override
    protected String formatDateDefault(final java.time.LocalDate date) {
        return "java.time.LocalDate.parse(\"" + date + "\")";
    }

    /** {@inheritDoc} */
    @Override
    protected String formatDateTimeDefault(final java.time.OffsetDateTime dateTime) {
        return "java.time.OffsetDateTime.parse(\"" + dateTime + "\")";
    }

    /** Builds the model with its builder, one setter per property the default sets. */
    @Override
    protected String formatModelDefault(
            final String modelType, final List<ModelDefaultField> fields) {
        final StringBuilder literal = new StringBuilder(modelType).append(".builder()");
        for (final ModelDefaultField field : fields) {
            literal.append('.').append(field.varName).append('(').append(field.literal).append(')');
        }
        return literal.append(".build()").toString();
    }

    /** {@inheritDoc} */
    @Override
    @SuppressWarnings("rawtypes")
    protected String formatMapDefault(
            final Schema schema,
            final String valueType,
            final List<Map.Entry<String, String>> entries) {
        final List<String> pairs = new ArrayList<>();
        for (final Map.Entry<String, String> entry : entries) {
            pairs.add("java.util.Map.entry(" + entry.getKey() + ", " + entry.getValue() + ")");
        }
        return "new java.util.HashMap<>(java.util.Map.ofEntries(" + String.join(", ", pairs) + "))";
    }

    /**
     * Keeps the enum-reference default value (e.g.
     * {@code StatusEnum.PLACED}) as produced by
     * {@code updateCodegenPropertyEnum}, rather than converting it
     * to a string literal as the base-class implementation would.
     */
    @Override
    protected void fixEnumDefaultValue(CodegenProperty prop, CodegenModel model) {
        // no-op: StatusEnum.PLACED is the correct Java form
    }

    /**
     * Preserves all-uppercase identifiers (e.g. {@code MAX_RETRIES},
     * {@code HTTP_METHOD}) as-is instead of camelCasing them.
     * Java treats these as intentional constant names that should
     * not be transformed. Cannot be standardized because other
     * languages either always apply casing or lowercase first.
     */
    @Override
    protected UppercaseIdentifierStrategy getUppercaseIdentifierStrategy() {
        return UppercaseIdentifierStrategy.PRESERVE;
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> getNumericDataTypes() {
        return NUMERIC_DATA_TYPES;
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> getUniversalModelPropertyImports() {
        return List.of("JsonProperty", "JsonInclude", "JsonTypeName");
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> getEnumPropertyImports() {
        return List.of("JsonValue", "JsonCreator");
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> getArrayPropertyImports() {
        return List.of("ArrayList", "Arrays");
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> getUniqueArrayPropertyImports() {
        return List.of("LinkedHashSet");
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> getMapPropertyImports() {
        return List.of("HashMap");
    }

    /**
     * Replaces the {@code ArrayList} default value with a
     * {@code LinkedHashSet} for unique-item array properties.
     * All import additions are handled by the base-class
     * declaration methods.
     */
    @Override
    public void postProcessModelProperty(CodegenModel model, CodegenProperty property) {
        super.postProcessModelProperty(model, property);
        if (!model.isEnum && property.isArray && property.getUniqueItems()
                && property.defaultValue != null) {
            property.defaultValue =
                    property.defaultValue.replace("new ArrayList<>(", "new LinkedHashSet<>(");
        }
        decorateForBuilder(property);
    }

    /**
     * Records what the immutable model needs from a property: how its collection is copied and
     * the name of its builder method. The builder method is named after the property, which is
     * already escaped when it is a reserved word (see {@link #escapeReservedWord}).
     */
    private static void decorateForBuilder(CodegenProperty property) {
        recordCollectionCopy(property);
        property.vendorExtensions.put("builderName", property.name);
    }

    /**
     * Adds Jackson enum serialization imports (JsonValue,
     * JsonCreator) to enum models and properties. Cannot be
     * standardized because Jackson is Java-specific.
     */
    @Override
    public ModelsMap postProcessModelsEnum(ModelsMap objs) {
        objs = super.postProcessModelsEnum(objs);
        for (final ModelMap modelMap : objs.getModels()) {
            final CodegenModel model = modelMap.getModel();
            if (model.isEnum) {
                model.imports.add("JsonValue");
                model.imports.add("JsonCreator");
            }
            for (final CodegenProperty property : model.vars) {
                if (property.isEnum) {
                    model.imports.add("JsonValue");
                    model.imports.add("JsonCreator");
                }
            }
        }
        return objs;
    }

    /**
     * Adds Jackson discriminator and polymorphism imports
     * (JsonTypeInfo, JsonSubTypes) for models with discriminators,
     * and JsonValue/JsonCreator for oneOf/anyOf models. Cannot
     * be standardized because Jackson is Java-specific.
     */
    @SuppressWarnings("rawtypes")
    @Override
    public CodegenModel fromModel(String name, Schema schema) {
        final CodegenModel model = super.fromModel(name, schema);
        if (model.discriminator != null) {
            model.imports.add("JsonTypeInfo");
            model.imports.add("JsonSubTypes");
        }
        if (!model.oneOf.isEmpty() || !model.anyOf.isEmpty()) {
            model.imports.add("JsonValue");
            model.imports.add("JsonCreator");
            /* oneOf/anyOf variant types (e.g. List<byte[]>) are referenced
             * only in the ONE_OF_SCHEMAS TypeReference tokens, not as model
             * fields, so the property-driven import collection misses them.
             * A pure-union wrapper has no vars, so without this its
             * collection variants compile with an unresolved `List`/`Map`/
             * `Set`. Add the simple import name (resolved to its FQN by the
             * import mapping, exactly like a normal field type). */
            final java.util.Set<String> variants = new java.util.HashSet<>();
            variants.addAll(model.oneOf);
            variants.addAll(model.anyOf);
            for (final String variant : variants) {
                if (variant.contains("List<") || variant.equals("List")) {
                    model.imports.add("List");
                }
                if (variant.contains("Map<") || variant.equals("Map")) {
                    model.imports.add("Map");
                }
                if (variant.contains("Set<") || variant.equals("Set")) {
                    model.imports.add("Set");
                }
            }
        }
        markUnionVariantFlags(model);
        /* requiredVars are copies of the properties the hook above decorated, so they are
         * decorated here for the required-argument constructor. */
        for (final CodegenProperty required : model.requiredVars) {
            decorateForBuilder(required);
        }
        // The model description is rendered as the type's header Javadoc, whose
        // summary sentence must end with a period under google_checks
        // (SummaryJavadoc). That Javadoc sits above the class-level
        // @SuppressWarnings, so the suppression cannot cover it; normalize the
        // spec-supplied text to be compliant instead.
        model.description = endWithPeriod(model.description);
        return model;
    }

    /**
     * Records how a collection-typed property is copied into the immutable model:
     * {@code copyKind} is {@code List}, {@code Set} or {@code Map} (the
     * {@code Collections.unmodifiableX} suffix) and {@code copyImpl} the mutable class the
     * copy is made with. Scalars get neither.
     */
    private static void recordCollectionCopy(CodegenProperty property) {
        final String type = property.isEnum ? property.datatypeWithEnum : property.dataType;
        if (type == null) {
            return;
        }
        if (type.startsWith("Set<")) {
            property.vendorExtensions.put("copyKind", "Set");
            property.vendorExtensions.put("copyImpl", "LinkedHashSet");
        } else if (type.startsWith("List<")) {
            property.vendorExtensions.put("copyKind", "List");
            property.vendorExtensions.put("copyImpl", "ArrayList");
        } else if (type.startsWith("Map<")) {
            property.vendorExtensions.put("copyKind", "Map");
            property.vendorExtensions.put("copyImpl", "LinkedHashMap");
        }
    }

    /**
     * The Java spelling of a union variant's base name (F878, #299): {@code List<String>} is
     * {@code ListOfString} and {@code byte[]} is {@code ByteArray}, so the shared walker numbers
     * {@code String} and {@code String2}. An absent type is {@code Object}.
     */
    @Override
    protected String unionVariantBaseName(final CodegenProperty variant) {
        final String type = variant.dataType == null ? "Object" : variant.dataType;
        final StringBuilder name = new StringBuilder();
        for (final String word :
                type.replace("[]", " Array ").replace("<", " Of ").split("[^A-Za-z0-9]+", -1)) {
            if (!word.isEmpty()) {
                name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return name.toString();
    }

    /**
     * Marks the variants of a oneOf or anyOf union for the typed factories and accessors (F878):
     * {@code isPlainVariant} is true when the variant is a bare class name, so an
     * {@code instanceof} test is legal for it. The names come from the shared walker.
     */
    static void markUnionVariantFlags(CodegenModel model) {
        if (model.getComposedSchemas() == null) {
            return;
        }
        final List<List<CodegenProperty>> unions = new ArrayList<>();
        if (model.getComposedSchemas().getOneOf() != null) {
            unions.add(model.getComposedSchemas().getOneOf());
        }
        if (model.getComposedSchemas().getAnyOf() != null) {
            unions.add(model.getComposedSchemas().getAnyOf());
        }
        for (final List<CodegenProperty> variants : unions) {
            for (final CodegenProperty variant : variants) {
                final String type = variant.dataType == null ? "Object" : variant.dataType;
                variant.vendorExtensions.put("isPlainVariant", type.matches("[A-Za-z_][A-Za-z0-9_.]*"));
                /* Object accepts every non-null value, so its test is a null check: Error Prone
                 * (BadInstanceof) rejects instanceof Object as equivalent to a null check. */
                variant.vendorExtensions.put("isObjectVariant", "Object".equals(type));
            }
        }
    }

    /**
     * Appends a trailing period to a Javadoc summary string when it does not
     * already end with sentence-ending punctuation, so generated header Javadoc
     * satisfies google_checks {@code SummaryJavadoc}. Returns the input
     * unchanged when it is {@code null} or blank.
     */
    @Nullable
    private static String endWithPeriod(@Nullable String text) {
        if (text == null) {
            return null;
        }
        final String trimmed = text.stripTrailing();
        if (trimmed.isEmpty()) {
            return text;
        }
        final char last = trimmed.charAt(trimmed.length() - 1);
        if (last == '.' || last == '!' || last == '?') {
            return text;
        }
        return trimmed + ".";
    }

    /**
     * Registers base auth supporting files and, when test generation
     * is enabled, the OAuth test class files.
     */
    @Override
    protected void registerAuthSupportingFiles() {
        super.registerAuthSupportingFiles();
        if (hasDigestAuth) {
            /* The challenge contract the dispatch hands the method and request target to (D192). */
            supportingFiles.add(
                    new SupportingFile(
                            "auth/challenge_authenticator.mustache",
                            getAuthDir(),
                            "ChallengeAuthenticator.java"));
        }

        if (generateTests) {
            final String testFolder =
                    Path.of("src", "test", "java", invokerPackage.replace(".", "/")).toString();
            final String testAuthFolder =
                    Path.of(testFolder, "auth").toString();
            final String testAuthOauthFolder =
                    Path.of(testFolder, "auth", "oauth").toString();
            if (hasBasicAuth) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/BasicAuthenticatorTest.mustache",
                                testAuthFolder,
                                "BasicAuthenticatorTest.java"));
            }
            if (hasBearerAuth) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/BearerAuthenticatorTest.mustache",
                                testAuthFolder,
                                "BearerAuthenticatorTest.java"));
            }
            if (hasApiKeyAuth) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/ApiKeyAuthenticatorTest.mustache",
                                testAuthFolder,
                                "ApiKeyAuthenticatorTest.java"));
            }
            if (hasBasicAuth || hasBearerAuth || hasApiKeyAuth) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/SchemeAuthenticatorTest.mustache",
                                testAuthFolder,
                                "SchemeAuthenticatorTest.java"));
            }
            if (hasAnyOAuth2 || hasOpenIdConnect) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/OAuth2TokenManagerTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2TokenManagerTest.java"));
            }
            if (hasOAuth2AuthorizationCode) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/OAuth2AuthCodeAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2AuthorizationCodeAuthenticatorTest.java"));
            }
            if (hasOAuth2Implicit) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/OAuth2ImplicitAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2ImplicitAuthenticatorTest.java"));
            }
            if (hasOAuth2ClientCredentials) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/OAuth2ClientCredentialsAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2ClientCredentialsAuthenticatorTest.java"));
            }
            if (hasOAuth2Password) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/OAuth2PasswordAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OAuth2PasswordAuthenticatorTest.java"));
            }
            if (hasOpenIdConnect) {
                supportingFiles.add(
                        new SupportingFile(
                                "test/OpenIdConnectAuthenticatorTest.mustache",
                                testAuthOauthFolder,
                                "OpenIdConnectAuthenticatorTest.java"));
            }
        }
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
     * An enum-typed discriminator default is the enum member with the mapping's wire value, because
     * a string literal does not convert to the enum type (incompatible types in Java).
     */
    @Nullable
    @Override
    protected String discriminatorDefaultFor(final CodegenProperty prop, final String literal) {
        if (!prop.isEnum && !prop.isEnumRef) {
            return literal;
        }
        final String member = enumMemberForQuotedLiteral(prop, literal);
        if (member == null) {
            return null;
        }
        final String enumType = prop.datatypeWithEnum != null ? prop.datatypeWithEnum : prop.dataType;
        return enumType + "." + member;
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

        final Set<String> extraImports = optionsExtraImports(optionsParams, importMapping);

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
        context.put(
                "hasBodySource",
                optionsParams.stream()
                        .anyMatch(p -> p.dataType != null && p.dataType.contains("BodySource")));
        return renderOptionsTemplate("api/options.mustache", context);
    }

    /**
     * The java.* imports an options class needs for its parameters' types, excluding the types its
     * template header already imports (List, Map, Set). InputStream is not in that header, so a
     * binary parameter gets its import here; without it the class does not compile.
     */
    static Set<String> optionsExtraImports(
            List<CodegenParameter> params, Map<String, String> importMapping) {
        final Set<String> headerImported = Set.of("List", "Map", "Set");
        final Set<String> extraImports = new LinkedHashSet<>();
        for (final CodegenParameter p : params) {
            for (final Map.Entry<String, String> mapping : importMapping.entrySet()) {
                if (headerImported.contains(mapping.getKey())
                        || !mapping.getValue().startsWith("java.")) {
                    continue;
                }
                if (typeReferencesName(p.dataType, mapping.getKey())
                        || (p.items != null
                                && typeReferencesName(p.items.dataType, mapping.getKey()))) {
                    extraImports.add(mapping.getValue());
                }
            }
        }
        return extraImports;
    }

    /**
     * Returns {@code true} when {@code type} references the simple type name
     * {@code name} as a whole word — matching a bare {@code OffsetDateTime} as
     * well as the element type inside a generic such as
     * {@code List<OffsetDateTime>}, while never matching a substring of a longer
     * identifier. Used to decide which {@code java.*} imports an Options class
     * needs for its parameter types.
     */
    private static boolean typeReferencesName(@Nullable String type, String name) {
        if (type == null) {
            return false;
        }
        int from = 0;
        while ((from = type.indexOf(name, from)) >= 0) {
            final int end = from + name.length();
            final boolean leftBoundary = from == 0 || !isJavaIdentifierPart(type.charAt(from - 1));
            final boolean rightBoundary =
                    end == type.length() || !isJavaIdentifierPart(type.charAt(end));
            if (leftBoundary && rightBoundary) {
                return true;
            }
            from = end;
        }
        return false;
    }

    private static boolean isJavaIdentifierPart(char c) {
        return Character.isJavaIdentifierPart(c);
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

    /**
     * Adds the {@code java.util.List} import to an operations file when an operation's return or
     * parameter type names it, such as {@code List<Map<String, X>>}. The shared pass does not
     * import a list nested inside a map, so the API interface would not compile without it.
     */
    @SuppressWarnings("unchecked")
    static void putListImportWhenReferenced(OperationsMap objs, List<CodegenOperation> ops) {
        if (ops.stream().noneMatch(BetterJavaCodegen::referencesList)) {
            return;
        }
        final List<Map<String, String>> imports =
                (List<Map<String, String>>) objs.getOrDefault("imports", new ArrayList<>());
        final boolean present =
                imports.stream().anyMatch(entry -> "List".equals(entry.get("classname")));
        if (!present) {
            final Map<String, String> entry = new HashMap<>();
            entry.put("import", "java.util.List");
            entry.put("classname", "List");
            imports.add(entry);
        }
        objs.put("imports", imports);
    }

    /** Whether an operation's return or parameter type names {@code List}. */
    static boolean referencesList(CodegenOperation op) {
        return typeReferencesName(op.returnType, "List")
                || op.allParams.stream().anyMatch(p -> typeReferencesName(p.dataType, "List"));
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

    // =========================================================================
    // Import derivation (issue #297). Only the model and enum files are claimed: their import
    // block is rebuilt from the identifiers they use. The API, Options, test and build files keep
    // what their templates write.
    // =========================================================================

    /** The comment and string delimiters of a Java source file. */
    private static final ImportDeriver.Delimiters JAVA_DELIMITERS =
            new ImportDeriver.Delimiters("//", "/*", "*/", "\"'");

    /**
     * The library types a model or enum file may use: simple name to the import path that brings it
     * in.
     */
    private static final Map<String, String> MODEL_LIBRARY_TYPES =
            Map.ofEntries(
                    Map.entry("List", "java.util.List"),
                    Map.entry("Set", "java.util.Set"),
                    Map.entry("Map", "java.util.Map"),
                    Map.entry("ArrayList", "java.util.ArrayList"),
                    Map.entry("LinkedHashSet", "java.util.LinkedHashSet"),
                    Map.entry("HashMap", "java.util.HashMap"),
                    Map.entry("Arrays", "java.util.Arrays"),
                    Map.entry("UUID", "java.util.UUID"),
                    Map.entry("URI", "java.net.URI"),
                    Map.entry("LocalDate", "java.time.LocalDate"),
                    Map.entry("LocalTime", "java.time.LocalTime"),
                    Map.entry("OffsetDateTime", "java.time.OffsetDateTime"),
                    Map.entry("Duration", "java.time.Duration"),
                    Map.entry("BigDecimal", "java.math.BigDecimal"),
                    Map.entry("InputStream", "java.io.InputStream"),
                    Map.entry("JsonProperty", "com.fasterxml.jackson.annotation.JsonProperty"),
                    Map.entry("JsonValue", "com.fasterxml.jackson.annotation.JsonValue"),
                    Map.entry("JsonCreator", "com.fasterxml.jackson.annotation.JsonCreator"),
                    Map.entry("JsonInclude", "com.fasterxml.jackson.annotation.JsonInclude"),
                    Map.entry("JsonTypeName", "com.fasterxml.jackson.annotation.JsonTypeName"),
                    Map.entry("JsonTypeInfo", "com.fasterxml.jackson.annotation.JsonTypeInfo"),
                    Map.entry("JsonSubTypes", "com.fasterxml.jackson.annotation.JsonSubTypes"),
                    Map.entry("Nullable", "javax.annotation.Nullable"));

    /** One non-static import line: {@code import a.b.C;}. A static import does not match. */
    private static final Pattern IMPORT_LINE = Pattern.compile("import\\s+([\\w.]+)\\s*;");

    /** {@inheritDoc} */
    @Override
    protected Map<String, String> libraryTypeImports() {
        return MODEL_LIBRARY_TYPES;
    }

    /**
     * Empty. Every import a model or enum file gets is named by an identifier the scan sees (a
     * {@code @Nullable} annotation, a {@code JsonProperty} annotation, a collection type), and the
     * formatter that runs after the derivation removes any import nothing uses.
     */
    @Override
    protected Set<String> neverDropImports() {
        return Set.of();
    }

    /** {@inheritDoc} */
    @Nullable
    @Override
    protected ImportDeriver.Delimiters importDelimiters(String relativePath) {
        return isModelSourceFile(relativePath) ? JAVA_DELIMITERS : null;
    }

    /** {@inheritDoc} */
    @Override
    protected String formatImportLine(String importPath) {
        return "import " + importPath + ";";
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> presentImports(String relativePath, String fileText) {
        final List<String> lines = Arrays.asList(fileText.split("\n", -1));
        final int packageLine = packageLineIndex(lines);
        final Set<String> present = new TreeSet<>();
        if (packageLine < 0) {
            return present;
        }
        for (String line : lines.subList(packageLine + 1, importBlockEnd(lines, packageLine))) {
            final Matcher matcher = IMPORT_LINE.matcher(line.strip());
            if (matcher.matches()) {
                present.add(matcher.group(1));
            }
        }
        return present;
    }

    /**
     * Replaces the import block that follows the package line with the derived imports, one per
     * line in sorted order, with the static imports first as google-java-format puts them. The
     * block is the run of blank and import lines after the package line. An existing import of a
     * library type or of the model package is replaced by the derived list; any other import is
     * kept, so nothing the file needs is lost. Every line outside the block is left as it is.
     */
    @Override
    protected String rewriteImportBlock(
            String relativePath, String fileText, SortedSet<String> imports) {
        final List<String> lines = new ArrayList<>(Arrays.asList(fileText.split("\n", -1)));
        final int packageLine = packageLineIndex(lines);
        if (packageLine < 0) {
            return fileText;
        }
        final int end = importBlockEnd(lines, packageLine);
        final Set<String> managed = new HashSet<>(MODEL_LIBRARY_TYPES.values());
        final SortedSet<String> paths = new TreeSet<>(imports);
        final List<String> statics = new ArrayList<>();
        for (String line : lines.subList(packageLine + 1, end)) {
            final String stripped = line.strip();
            if (stripped.startsWith("import static ")) {
                statics.add(stripped);
                continue;
            }
            final Matcher matcher = IMPORT_LINE.matcher(stripped);
            if (matcher.matches()
                    && !managed.contains(matcher.group(1))
                    && !isModelClass(matcher.group(1))) {
                paths.add(matcher.group(1));
            }
        }
        paths.removeIf(this::isModelClass);

        final List<String> body = new ArrayList<>(statics);
        if (!statics.isEmpty() && !paths.isEmpty()) {
            body.add("");
        }
        for (String path : paths) {
            body.add(formatImportLine(path));
        }
        final List<String> rewritten = new ArrayList<>(lines.subList(0, packageLine + 1));
        rewritten.add("");
        rewritten.addAll(body);
        if (!body.isEmpty()) {
            rewritten.add("");
        }
        rewritten.addAll(lines.subList(end, lines.size()));
        return String.join("\n", rewritten);
    }

    /** Whether a file is a model or enum source file: a {@code .java} file in the model package. */
    private boolean isModelSourceFile(String relativePath) {
        final String packagePath =
                Path.of(getSourceFolder(), modelPackage.replace('.', '/')).toString();
        final String folder = packagePath.replace('\\', '/') + "/";
        if (!relativePath.startsWith(folder)) {
            return false;
        }
        final String fileName = relativePath.substring(folder.length());
        return fileName.endsWith(".java") && fileName.indexOf('/') < 0;
    }

    /** Whether an import names a class in the model package, which a model file never imports. */
    private boolean isModelClass(String importPath) {
        final String prefix = modelPackage + ".";
        return importPath.startsWith(prefix) && importPath.indexOf('.', prefix.length()) < 0;
    }

    /** The index of the package line, or -1 when the text has none. */
    private static int packageLineIndex(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith("package ")) {
                return i;
            }
        }
        return -1;
    }

    /** The index one past the import block: the blank and import lines after the package line. */
    private static int importBlockEnd(List<String> lines, int packageLine) {
        int end = packageLine + 1;
        while (end < lines.size()) {
            final String line = lines.get(end).strip();
            if (!line.isEmpty() && !line.startsWith("import ")) {
                break;
            }
            end++;
        }
        return end;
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

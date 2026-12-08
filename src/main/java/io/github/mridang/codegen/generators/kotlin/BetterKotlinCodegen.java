package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.SchemeAuthSpec;
import io.swagger.v3.oas.models.media.Schema;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Kotlin API client that uses OkHttp for transport
 * and kotlinx.serialization for JSON serialization. Targets
 * Kotlin 2.0+ and follows camelCase naming for variables and
 * methods. Output is formatted with ktlint inside Docker to
 * enforce consistent style across all generated source files.
 */
@SuppressWarnings("unused")
public class BetterKotlinCodegen extends AbstractBetterCodegen {

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterKotlinCodegen.class);

    private static final Set<String> NUMERIC_DATA_TYPES =
            Set.of("Int", "Long", "Double", "Float", "Short", "BigDecimal");

    protected String sourceFolder = Path.of("src", "main", "kotlin").toString();
    protected String invokerPackage = "org.openapitools";

    /**
     * Initializes all Kotlin-specific type mappings, import
     * mappings, language primitives, and template file
     * registrations. Uses standard Kotlin types and
     * kotlinx.serialization annotations for model schemas.
     */
    public BetterKotlinCodegen() {
        outputFolder = "generated-code/kotlin";
        embeddedTemplateDir = templateDir = "templates/kotlin";

        modelTemplateFiles.put("models/model.mustache", ".kt");
        apiTemplateFiles.put("api/api.mustache", ".kt");
        apiTemplateFiles.put("api/api_interface.mustache", "Interface.kt");

        typeMapping.put("array", "List");
        typeMapping.put("map", "Map");
        typeMapping.put("set", "Set");
        typeMapping.put("boolean", "Boolean");
        typeMapping.put("string", "String");
        typeMapping.put("int", "Int");
        typeMapping.put("integer", "Int");
        typeMapping.put("long", "Long");
        typeMapping.put("short", "Short");
        typeMapping.put("float", "Float");
        typeMapping.put("double", "Double");
        typeMapping.put("number", "BigDecimal");
        typeMapping.put("decimal", "BigDecimal");
        typeMapping.put("char", "String");
        typeMapping.put("object", "Any");
        typeMapping.put("AnyType", "Any");
        typeMapping.put("binary", "ByteArray");
        typeMapping.put("ByteArray", "ByteArray");
        typeMapping.put("byte", "ByteArray");
        typeMapping.put("file", "ByteArray");
        typeMapping.put("File", "ByteArray");
        typeMapping.put("date", "LocalDate");
        typeMapping.put("DateTime", "OffsetDateTime");
        typeMapping.put("date-time", "OffsetDateTime");
        typeMapping.put("time", "LocalTime");
        typeMapping.put("duration", "Duration");
        typeMapping.put("UUID", "Uuid");
        typeMapping.put("URI", "URI");
        typeMapping.put("BigDecimal", "BigDecimal");

        importMapping.put("List", "kotlin.collections.List");
        importMapping.put("Set", "kotlin.collections.Set");
        importMapping.put("Map", "kotlin.collections.Map");
        importMapping.put("HashMap", "kotlin.collections.HashMap");
        importMapping.put("ArrayList", "kotlin.collections.ArrayList");
        importMapping.put("LinkedHashSet", "kotlin.collections.LinkedHashSet");
        importMapping.put("LocalDate", "java.time.LocalDate");
        importMapping.put("OffsetDateTime", "java.time.OffsetDateTime");
        importMapping.put("LocalTime", "java.time.LocalTime");
        importMapping.put("Duration", "java.time.Duration");
        importMapping.put("BigDecimal", "java.math.BigDecimal");
        importMapping.put("Uuid", "kotlin.uuid.Uuid");
        importMapping.put("URI", "java.net.URI");

        languageSpecificPrimitives =
                new HashSet<>(
                        Arrays.asList(
                                "Int",
                                "Long",
                                "Float",
                                "Double",
                                "Boolean",
                                "String",
                                "Any",
                                "ByteArray",
                                "Short",
                                "Byte",
                                "Char",
                                "Unit", "BodySource"));

        instantiationTypes.put("array", "ArrayList");
        instantiationTypes.put("set", "LinkedHashSet");
        instantiationTypes.put("map", "HashMap");

        reservedWords = loadReservedWords("/reserved-words/kotlin.txt");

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
                "Source repository URL, written to the POM (scm) and the README"));
        cliOptions.add(CliOption.newString("homepageUrl",
                "Project homepage URL; defaults to repositoryUrl"));
        cliOptions.add(CliOption.newString("authors",
                "Comma-separated author names, written to the POM developers"));
        cliOptions.add(CliOption.newString("documentationUrl",
                "Documentation URL, written to the README"));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "Issue tracker URL, written to the POM (issueManagement) and the README"));
    }

    /**
     * Resolves the package link options (F894): {@code homepageUrl} falls back to
     * {@code repositoryUrl}, and {@code authors} becomes the {@code authorList} the
     * templates iterate. A blank value counts as not set.
     */
    void resolvePackageLinks() {
        for (final String key :
                List.of("repositoryUrl", "homepageUrl", "documentationUrl", "issueTrackerUrl")) {
            final Object value = additionalProperties.get(key);
            if (value == null || value.toString().isBlank()) {
                additionalProperties.remove(key);
            }
        }
        if (!additionalProperties.containsKey("homepageUrl")
                && additionalProperties.containsKey("repositoryUrl")) {
            additionalProperties.put("homepageUrl", additionalProperties.get("repositoryUrl"));
        }
        final List<Map<String, String>> authorList = new ArrayList<>();
        final Object authors = additionalProperties.get("authors");
        if (authors != null) {
            for (final String name :
                    com.google.common.base.Splitter.on(',')
                            .trimResults()
                            .omitEmptyStrings()
                            .split(authors.toString())) {
                authorList.add(Map.of("name", name));
            }
        }
        additionalProperties.put("authorList", authorList);
        additionalProperties.put("hasAuthors", !authorList.isEmpty());
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "kotlin-plus";
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Kotlin client with OkHttp and kotlinx.serialization.";
    }

    /** {@inheritDoc} */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.KOTLIN;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "src/test/resources";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "src/spec/kotlin";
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

    /**
     * An enum entry named after a Kotlin keyword ({@code try} is {@code TRY}) takes the shared
     * leading underscore, which ktlint rejects; {@code TRY} is a legal Kotlin identifier.
     */
    @Override
    public String toEnumVarName(String value, String datatype) {
        final String name = super.toEnumVarName(value, datatype);
        return name.startsWith("_") && name.length() > 1 ? name.substring(1) : name;
    }

    /**
     * Escapes the {@code $} template sigil of a Kotlin string literal; the
     * backslash, the quote and the control characters are escaped by the
     * shared enum literal escape.
     */
    @Override
    protected List<String[]> getEnumStringEscapes() {
        return List.<String[]>of(
                new String[] {"\\$", "\\\\\\$"},
                new String[] {"\uFEFF", "\\\\uFEFF"});
    }

    /**
     * Escapes raw spec text for the body of a Kotlin double-quoted string
     * literal so the literal evaluates to exactly the spec's characters: the
     * backslash, the quote, the template sigil {@code $} and the control
     * characters newline, carriage return and tab are escaped.
     *
     * @param raw the unescaped text
     * @return the literal body, without the surrounding quotes
     */
    static String escapeKotlinString(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        final StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            final char c = raw.charAt(i);
            if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '"') {
                sb.append("\\\"");
            } else if (c == '$') {
                sb.append("\\$");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Splits an already-escaped string literal body into a concatenation of
     * short literals, one per line, so a long spec text stays under the line
     * length limit. A chunk never ends inside an escape sequence.
     */
    private static String chunkKotlinString(String body) {
        final int max = 80;
        if (body.length() <= max) {
            return body;
        }
        final StringBuilder sb = new StringBuilder();
        int start = 0;
        while (start < body.length()) {
            int end = Math.min(start + max, body.length());
            while (end < body.length() && end > start + 1 && endsInsideEscape(body, start, end)) {
                end--;
            }
            if (start > 0) {
                sb.append("\" +\n                        \"");
            }
            sb.append(body, start, end);
            start = end;
        }
        return sb.toString();
    }

    /** True when {@code body[start, end)} ends with an odd run of backslashes. */
    private static boolean endsInsideEscape(String body, int start, int end) {
        int count = 0;
        for (int i = end - 1; i >= start && body.charAt(i) == '\\'; i--) {
            count++;
        }
        return count % 2 != 0;
    }

    /**
     * Neutralises the comment delimiters in prose placed inside a KDoc block.
     * Kotlin block comments nest, so an opening delimiter is as harmful as a
     * closing one.
     */
    private static String escapeKdoc(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("*/", "* /").replace("/*", "/ *");
    }

    /** The KDoc continuation marker (see {@link #docComment}). */
    @Override
    protected String docCommentPrefix() {
        return " * ";
    }

    /** Neutralises the comment delimiters of one line of KDoc prose. */
    @Override
    protected String escapeDocCommentLine(String line) {
        return escapeKdoc(line);
    }

    /**
     * Registers the Kotlin escaping lambdas: {@code kotlinString} escapes raw
     * text for a string literal body, {@code kotlinDollar} escapes only the
     * template sigil in text that is already string-escaped, and {@code kdoc}
     * neutralises comment delimiters in doc prose.
     */
    @Override
    protected com.google.common.collect.ImmutableMap.Builder<
                    String, com.samskivert.mustache.Mustache.Lambda>
            addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "kotlinString",
                        (fragment, writer) ->
                                writer.write(escapeKotlinString(fragment.execute())))
                .put(
                        "kotlinDollar",
                        (fragment, writer) ->
                                writer.write(fragment.execute().replace("$", "\\$")))
                .put(
                        "kotlinChunked",
                        (fragment, writer) -> writer.write(chunkKotlinString(fragment.execute())))
                .put(
                        "kdoc",
                        (fragment, writer) -> writer.write(docComment(fragment.execute())));
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "eclipse-temurin:21-jdk@sha256:b9142586f9712700c6c9e07adcedfb18608b1a3a056e4001423a3354adfa9d80";
    }

    /** {@inheritDoc} */
    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            /* -f: fail (non-zero) on an HTTP error instead of silently saving
             * the error/redirect page to /tmp/ktlint — that "success with a
             * garbage file" is what produced the intermittent
             * "/tmp/ktlint: Syntax error: redirection unexpected" (an HTML
             * error body executed as a script). --retry rides out transient
             * GitHub-release hiccups; -S surfaces the curl error on failure. */
            "[ -x /cache/ktlint-1.5.0 ] || { curl -fSL --retry 5 --retry-delay 2"
                + " --retry-all-errors -o /cache/ktlint-1.5.0.part.$$"
                + " https://github.com/pinterest/ktlint/releases/download/1.5.0/ktlint"
                + " && chmod +x /cache/ktlint-1.5.0.part.$$"
                + " && mv /cache/ktlint-1.5.0.part.$$ /cache/ktlint-1.5.0; }",
            "/cache/ktlint-1.5.0 --format '**/*.kt'"
        };
    }

    /** The limit ktlint_official enforces with its default max_line_length. */
    @Override
    protected int maxLineLength() {
        return KTLINT_MAX_LINE_LENGTH;
    }

    /** The limit ktlint_official enforces with its default max_line_length (ktlint cannot wrap a longer code line). */
    static final int KTLINT_MAX_LINE_LENGTH = 140;

    /**
     * Marks a line that ktlint cannot wrap with {@code @Suppress} on the declaration that contains it.
     * ktlint 1.x has no comment directive for max-line-length, so the annotation is the only mark. A
     * comment line belongs to the declaration below it, any other line to the declaration above it.
     */
    @Override
    @Nullable
    protected List<String> markLongLine(String relativePath, List<String> lines, int index) {
        if (!relativePath.endsWith(".kt")) {
            return null;
        }
        final String text = lines.get(index).trim();
        if (text.startsWith("import ") || text.startsWith("package ")) {
            return new ArrayList<>(lines);
        }
        final int declaration = declarationContaining(lines, index);
        for (int above = declaration - 1;
                above >= 0 && lines.get(above).trim().startsWith("@");
                above--) {
            if (lines.get(above).trim().equals(KTLINT_MAX_LINE_LENGTH_SUPPRESS)) {
                return new ArrayList<>(lines);
            }
        }
        final List<String> marked = new ArrayList<>(lines);
        final String indent = lines.get(declaration).substring(0, leadingBlanks(lines.get(declaration)));
        marked.add(declaration, indent + KTLINT_MAX_LINE_LENGTH_SUPPRESS);
        if (declaration > 0 && endsADeclaration(lines.get(declaration - 1))) {
            marked.add(declaration, "");
        }
        return marked;
    }

    /**
     * Whether the line above an annotated declaration closes a declaration, so that ktlint wants an
     * empty line between the two (SpacingBetweenDeclarationsWithAnnotations). A line that opens a
     * block, a comment and an annotation do not need one.
     */
    private static boolean endsADeclaration(final String line) {
        final String text = line.trim();
        if (text.isEmpty()) {
            return false;
        }
        return !(text.endsWith("{") || text.endsWith("(") || text.endsWith("[")
                || text.endsWith(",") || text.endsWith("=") || text.startsWith("@")
                || text.startsWith("*") || text.startsWith("/*") || text.startsWith("//"));
    }

    private static final String KTLINT_MAX_LINE_LENGTH_SUPPRESS =
            "@Suppress(\"ktlint:standard:max-line-length\")";

    private static final Set<String> DECLARATION_MODIFIERS =
            Set.of(
                    "public", "private", "internal", "protected", "override", "open", "final", "data",
                    "sealed", "abstract", "const", "lateinit", "inline", "suspend", "operator", "infix",
                    "tailrec", "external", "actual", "expect", "value", "enum", "annotation", "companion");

    private static final Set<String> DECLARATION_KEYWORDS =
            Set.of("val", "var", "fun", "class", "object", "interface", "typealias", "constructor");

    private static int declarationContaining(final List<String> lines, final int index) {
        final String text = lines.get(index).trim();
        final boolean comment = text.startsWith("*") || text.startsWith("/*") || text.startsWith("//");
        final int step = comment ? 1 : -1;
        for (int line = index; line >= 0 && line < lines.size(); line += step) {
            if (startsDeclaration(lines.get(line))) {
                return line;
            }
        }
        throw new IllegalStateException(
                "No declaration contains line " + (index + 1) + " of a generated Kotlin file");
    }

    /**
     * Whether a line opens a declaration: leading white space, any number of modifiers each followed by
     * white space, then a declaration keyword on a word of its own. The words are read in one scan; a
     * regular expression for the repeated modifiers recursed once per modifier and overflowed the stack.
     */
    static boolean startsDeclaration(final String line) {
        int start = skipWhitespace(line, 0);
        while (true) {
            int end = start;
            while (end < line.length() && isWordChar(line.charAt(end))) {
                end++;
            }
            if (end == start) {
                return false;
            }
            final String word = line.substring(start, end);
            if (DECLARATION_KEYWORDS.contains(word)) {
                return true;
            }
            if (!DECLARATION_MODIFIERS.contains(word) || end == line.length()
                    || !isWhitespace(line.charAt(end))) {
                return false;
            }
            start = skipWhitespace(line, end);
        }
    }

    private static int skipWhitespace(final String line, final int from) {
        int i = from;
        while (i < line.length() && isWhitespace(line.charAt(i))) {
            i++;
        }
        return i;
    }

    /** The characters {@code \s} matches in Java. */
    private static boolean isWhitespace(final char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }

    /** The characters {@code \w} matches in Java. */
    private static boolean isWordChar(final char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    private static int leadingBlanks(final String line) {
        int n = 0;
        while (n < line.length() && line.charAt(n) == ' ') {
            n++;
        }
        return n;
    }

    /**
     * A schema named like a built-in type ({@code String}, {@code Any},
     * {@code Int}) would shadow it across the whole models package, so it is
     * generated with a {@code Model} prefix.
     */
    @Override
    protected String getModelNameCollisionPrefix() {
        return "Model";
    }

    /**
     * Kotlin standard-library types that a schema name must not shadow in the
     * models package, where fields use them unqualified (a model named
     * {@code List} would turn every {@code List<T>} field into the model).
     */
    private static final Set<String> KOTLIN_BUILT_IN_TYPES =
            Set.of(
                    "Error",
                    "Exception",
                    "Throwable",
                    "Result",
                    "Nothing",
                    "Number",
                    "Array",
                    "List",
                    "Map",
                    "Set",
                    "Pair",
                    "Triple",
                    "Comparable");

    /**
     * A schema named after a standard-library type ({@code Error},
     * {@code Result}, {@code List}, ...) takes the {@code Model} prefix, like
     * the primitive names; the wire name is unchanged (F173).
     */
    @Override
    public String toModelName(String name) {
        final String modelName = super.toModelName(name);
        return KOTLIN_BUILT_IN_TYPES.contains(modelName) ? "Model" + modelName : modelName;
    }

    /**
     * Applies {@link #toModelName} to a reference to a schema named like a
     * standard-library type. The base class returns the raw schema name for a
     * {@code $ref}, so without this a property typed {@code Result} would
     * resolve to {@code kotlin.Result} while the model file declares
     * {@code ModelResult}. Only references are rewritten: the mapped
     * {@code List}, {@code Map} and {@code Set} types keep their names.
     */
    @SuppressWarnings("rawtypes")
    @Override
    public String getSchemaType(Schema schema) {
        final String type = super.getSchemaType(schema);
        if (schema != null && schema.get$ref() != null && KOTLIN_BUILT_IN_TYPES.contains(type)) {
            return toModelName(type);
        }
        return type;
    }

    /**
     * The names the generated operations add to their own signature or declare as
     * locals, so a path or body parameter that carries one is suffixed instead of
     * redeclaring it (F1055).
     */
    @Override
    protected Set<String> getInjectedArgumentNames() {
        return Set.of(
                "options",
                "server",
                "requestContentType",
                "auth",
                "timeout",
                "headers",
                "maxRetries",
                "path",
                "url",
                "headerParams",
                "queryParams",
                "formBody",
                "serverUrl",
                "declaredConsumes",
                "effectiveRequestContentType");
    }

    /** {@inheritDoc} */
    @Override
    protected String getUniqueItemsSetType() {
        return "LinkedHashSet<";
    }

    /**
     * Preserves all-uppercase identifiers (e.g. {@code MAX_RETRIES},
     * {@code HTTP_METHOD}) as-is instead of camelCasing them.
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
    protected String enumRawType(final EnumValueKind kind, final boolean isLong) {
        switch (kind) {
            case INTEGER:
                return isLong ? "Long" : "Int";
            case NUMBER:
                return "Double";
            case BOOLEAN:
                return "Boolean";
            case STRING:
            default:
                return "String";
        }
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

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "src/main/kotlin";
    }

    /** {@inheritDoc} */
    @Override
    protected boolean setsDiscriminatorDefaultOnChildren() {
        return true;
    }

    /**
     * Processes user-supplied codegen options after they are
     * resolved. Reads the invoker package, build coordinates,
     * and source folder, then registers all supporting files
     * for the client skeleton, exceptions, auth, serialization,
     * and optional test scaffolding.
     */
    @Override
    protected List<SupportingFileSpec> getSupportingFileSpecs() {
        final String sf = Optional.ofNullable((String) additionalProperties.get("sourceFolder"))
                .orElse(sourceFolder);
        final String pkg = Optional.ofNullable((String) additionalProperties.get("invokerPackage"))
                .orElse(invokerPackage);
        final String invokerFolder = Path.of(sf, pkg.replace(".", "/")).toString();
        final String errorsFolder = Path.of(invokerFolder, "errors").toString();
        final String jvmInvokerFolder =
                Path.of("src", "jvmMain", "kotlin", pkg.replace(".", "/")).toString();
        final List<SupportingFileSpec> specs = new ArrayList<>(List.of(
            new SupportingFileSpec("readme.mustache", "", "README.md"),
            new SupportingFileSpec("skills.mustache", "", "SKILLS.md"),
            new SupportingFileSpec("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".kt"),
            new SupportingFileSpec("api_error.mustache", errorsFolder, "ApiException.kt"),
            new SupportingFileSpec("errors/ErrorFactory.mustache", errorsFolder, "ErrorFactory.kt"),
            new SupportingFileSpec("errors/SerializationException.mustache", errorsFolder, "SerializationException.kt"),
            new SupportingFileSpec("errors/OAuth2ServerException.mustache", errorsFolder, "OAuth2ServerException.kt"),
            new SupportingFileSpec("errors/OAuth2TokenException.mustache", errorsFolder, "OAuth2TokenException.kt"),
            new SupportingFileSpec("errors/ClientException.mustache", errorsFolder, "ClientException.kt"),
            new SupportingFileSpec("errors/ServerException.mustache", errorsFolder, "ServerException.kt"),
            new SupportingFileSpec("errors/BadRequestException.mustache", errorsFolder, "BadRequestException.kt"),
            new SupportingFileSpec("errors/UnauthorizedException.mustache", errorsFolder, "UnauthorizedException.kt"),
            new SupportingFileSpec("errors/ForbiddenException.mustache", errorsFolder, "ForbiddenException.kt"),
            new SupportingFileSpec("errors/NotFoundException.mustache", errorsFolder, "NotFoundException.kt"),
            new SupportingFileSpec("errors/ConflictException.mustache", errorsFolder, "ConflictException.kt"),
            new SupportingFileSpec("errors/PaymentRequiredException.mustache", errorsFolder, "PaymentRequiredException.kt"),
            new SupportingFileSpec("errors/MethodNotAllowedException.mustache", errorsFolder, "MethodNotAllowedException.kt"),
            new SupportingFileSpec("errors/RequestTimeoutException.mustache", errorsFolder, "RequestTimeoutException.kt"),
            new SupportingFileSpec("errors/GoneException.mustache", errorsFolder, "GoneException.kt"),
            new SupportingFileSpec("errors/PayloadTooLargeException.mustache", errorsFolder, "PayloadTooLargeException.kt"),
            new SupportingFileSpec("errors/UnsupportedMediaTypeException.mustache", errorsFolder, "UnsupportedMediaTypeException.kt"),
            new SupportingFileSpec("errors/LockedException.mustache", errorsFolder, "LockedException.kt"),
            new SupportingFileSpec("errors/NotImplementedException.mustache", errorsFolder, "NotImplementedException.kt"),
            new SupportingFileSpec("errors/BadGatewayException.mustache", errorsFolder, "BadGatewayException.kt"),
            new SupportingFileSpec("errors/ServiceUnavailableException.mustache", errorsFolder, "ServiceUnavailableException.kt"),
            new SupportingFileSpec("errors/GatewayTimeoutException.mustache", errorsFolder, "GatewayTimeoutException.kt"),
            new SupportingFileSpec("errors/UnprocessableEntityException.mustache", errorsFolder, "UnprocessableEntityException.kt"),
            new SupportingFileSpec("errors/TooManyRequestsException.mustache", errorsFolder, "TooManyRequestsException.kt"),
            new SupportingFileSpec("errors/InternalServerErrorException.mustache", errorsFolder, "InternalServerErrorException.kt"),
            new SupportingFileSpec("errors/NetworkException.mustache", errorsFolder, "NetworkException.kt"),
            new SupportingFileSpec("errors/NetworkTimeoutException.mustache", errorsFolder, "NetworkTimeoutException.kt"),
            new SupportingFileSpec("errors/StreamException.mustache", errorsFolder, "StreamException.kt"),
            new SupportingFileSpec("errors/ResponseTooLargeException.mustache", errorsFolder, "ResponseTooLargeException.kt"),
            new SupportingFileSpec("errors/PaginationException.mustache", errorsFolder, "PaginationException.kt"),
            new SupportingFileSpec("clock.mustache", invokerFolder, "Clock.kt"),
            new SupportingFileSpec("system_clock.mustache", invokerFolder, "SystemClock.kt"),
            new SupportingFileSpec("api_client.mustache", invokerFolder, "ApiClient.kt"),
            new SupportingFileSpec("default_api_client.mustache", invokerFolder, "DefaultApiClient.kt"),
            new SupportingFileSpec("api_response.mustache", invokerFolder, "ApiHttpResponse.kt"),
            new SupportingFileSpec("api_result.mustache", invokerFolder, "ApiResult.kt"),
            new SupportingFileSpec("api_stream_response.mustache", invokerFolder, "ApiStreamResponse.kt"),
            new SupportingFileSpec("body_source.mustache", invokerFolder, "BodySource.kt"),
            new SupportingFileSpec("byte_stream.mustache", invokerFolder, "ByteStream.kt"),
            new SupportingFileSpec("event_stream.mustache", invokerFolder, "EventStream.kt"),
            new SupportingFileSpec("server_sent_event.mustache", invokerFolder, "ServerSentEvent.kt"),
            new SupportingFileSpec("stream_options.mustache", invokerFolder, "StreamOptions.kt"),
            new SupportingFileSpec("json_lines_stream.mustache", invokerFolder, "JsonLinesStream.kt"),
            new SupportingFileSpec("sse_stream.mustache", invokerFolder, "SseStream.kt"),
            new SupportingFileSpec("paginator.mustache", invokerFolder, "Paginator.kt"),
            new SupportingFileSpec("page.mustache", invokerFolder, "Page.kt"),
            new SupportingFileSpec("link_header.mustache", invokerFolder, "LinkHeader.kt"),
            new SupportingFileSpec("base_api.mustache", Path.of(invokerFolder, "api").toString(), "BaseApi.kt"),
            new SupportingFileSpec("configuration.mustache", invokerFolder, "Configuration.kt"),
            new SupportingFileSpec("transport_options.mustache", invokerFolder, "TransportOptions.kt"),
            new SupportingFileSpec("server_configuration.mustache", invokerFolder, "ServerConfiguration.kt"),
            new SupportingFileSpec("servers.mustache", invokerFolder, "Servers.kt"),
            new SupportingFileSpec("object_serializer.mustache", invokerFolder, "ObjectSerializer.kt"),
            new SupportingFileSpec("value_serializer.mustache", invokerFolder, "ValueSerializer.kt"),
            new SupportingFileSpec("header_selector.mustache", invokerFolder, "HeaderSelector.kt"),
            new SupportingFileSpec("constraint_validator.mustache", invokerFolder, "ConstraintValidator.kt"),
            new SupportingFileSpec("trace_context_util.mustache", invokerFolder, "TraceContextUtil.kt"),
            new SupportingFileSpec("call_hook.mustache", invokerFolder, "CallHook.kt"),
            new SupportingFileSpec("open_telemetry_call_hook.mustache", jvmInvokerFolder, "OpenTelemetryCallHook.kt"),
            new SupportingFileSpec("http_client_factory_jvm.mustache", jvmInvokerFolder, "HttpClientFactory.kt"),
            new SupportingFileSpec("trace_context_util_jvm.mustache", jvmInvokerFolder, "TraceContextUtil.kt"),
            new SupportingFileSpec("build_gradle.mustache", "", "build.gradle.kts"),
            new SupportingFileSpec("settings_gradle.mustache", "", "settings.gradle.kts"),
            new SupportingFileSpec("gradle_properties.mustache", "", "gradle.properties"),
            new SupportingFileSpec("authenticator.mustache", Path.of(invokerFolder, "auth").toString(), "Authenticator.kt"),
            new SupportingFileSpec("makefile.mustache", "", "Makefile"),
            new SupportingFileSpec("editorconfig.mustache", "", ".editorconfig"),
            new SupportingFileSpec("detekt_yml.mustache", "", "detekt.yml"),
            new SupportingFileSpec("gitignore.mustache", "", ".gitignore"),
            new SupportingFileSpec(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES")
        ));
        if (generateExamples) {
            /* The examples are a source root of the jvmTest compilation (build.gradle.kts adds
             * it next to src/spec/kotlin), so they compile and are linted with the tests and
             * never ship in the jar. */
            specs.add(new SupportingFileSpec(
                "examples/Quickstart.mustache",
                Path.of("src", "examples", "kotlin", pkg.replace(".", "/"), "examples").toString(),
                "Quickstart.kt"));
        }
        return specs;
    }

    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    @Override
    public void processOpts() {
        super.processOpts();

        sourceFolder = getPropertyOrDefault("sourceFolder", sourceFolder);
        invokerPackage = getPropertyOrDefault("invokerPackage", invokerPackage);
        additionalProperties.put("invokerPackage", invokerPackage);
        // Without an explicit package the models and APIs would sit in the root package, so
        // `package` is empty and imports name a bare class or a leading-dot path, which Kotlin
        // cannot compile. They default beneath the invoker package, as the client already does.
        apiPackage = getPropertyOrDefault("apiPackage", invokerPackage + ".api");
        modelPackage = getPropertyOrDefault("modelPackage", invokerPackage + ".model");

        final String groupId = getPropertyOrDefault("groupId", invokerPackage);
        additionalProperties.put("groupId", groupId);
        // Derive the artifactId from the spec (the invoker package's last
        // segment, e.g. com.example.petstore -> petstore-client) rather than
        // the openapi-generator default "openapi-kotlin-client", so the Gradle
        // project name reflects the API like the other SDKs' package names do.
        final String defaultArtifactId =
                invokerPackage.substring(invokerPackage.lastIndexOf('.') + 1) + "-client";
        final String artifactId =
                getPropertyOrDefault("artifactId", defaultArtifactId);
        additionalProperties.put("artifactId", artifactId);
        final String artifactVersion =
                versionFromOptionOrSpec("artifactVersion", "1.0.0", AbstractBetterCodegen::isMavenVersion);
        additionalProperties.put("artifactVersion", artifactVersion);
        additionalProperties.put(
                "userAgentDefault", artifactId + "/" + artifactVersion + " (kotlin)");

        resolvePackageLinks();
        final String invokerFolder =
                Path.of(sourceFolder, invokerPackage.replace(".", "/")).toString();
        final String clientClassName = (String) additionalProperties.get("clientClassName");
        supportingFiles.add(
                new SupportingFile(
                        "client.mustache", invokerFolder, clientClassName + ".kt"));
        supportingFiles.add(
                new SupportingFile(
                        "client_interface.mustache",
                        invokerFolder,
                        clientClassName + "Interface.kt"));

        final String testFolder =
                Path.of("src", "test", "kotlin", invokerPackage.replace(".", "/")).toString();

        if (emitUnitTests()) {
            supportingFiles.add(
                    new SupportingFile(
                            "test/DefaultApiClientUnitTest.mustache",
                            testFolder,
                            "DefaultApiClientUnitTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/TransportOptionsTest.mustache",
                            testFolder,
                            "TransportOptionsTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/HeaderSelectorTest.mustache",
                            testFolder,
                            "HeaderSelectorTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ValueSerializerTest.mustache",
                            testFolder,
                            "ValueSerializerTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/TraceContextUtilTest.mustache",
                            testFolder,
                            "TraceContextUtilTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/CallHookTest.mustache",
                            testFolder,
                            "CallHookTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/OpenTelemetryCallHookTest.mustache",
                            testFolder,
                            "OpenTelemetryCallHookTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ConfigurationTest.mustache",
                            testFolder,
                            "ConfigurationTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ServerConfigurationTest.mustache",
                            testFolder,
                            "ServerConfigurationTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ServerVariableTest.mustache",
                            testFolder,
                            "ServerVariableTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ApiResultTest.mustache",
                            testFolder,
                            "ApiResultTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/EventStreamTest.mustache",
                            testFolder,
                            "EventStreamTest.kt"));
        }

        if (generateTests) {
            final String testApiFolder = Path.of(testFolder, "api").toString();
            supportingFiles.add(
                    new SupportingFile(
                            "test/ChasmContainer.mustache", testFolder, "ChasmContainer.kt"));
            supportingFiles.add(
                    new SupportingFile("test/FakeClock.mustache", testFolder, "FakeClock.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/SquidContainer.mustache", testFolder, "SquidContainer.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/FakeHttpEngine.mustache", testFolder, "FakeHttpEngine.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/PetApiTest.mustache", testApiFolder, "PetApiTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/StoreApiTest.mustache", testApiFolder, "StoreApiTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/DefaultApiClientTest.mustache",
                            testFolder,
                            "DefaultApiClientTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ObjectSerializerTest.mustache",
                            testFolder,
                            "ObjectSerializerTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/BaseApiTest.mustache", testFolder, "BaseApiTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ClientTest.mustache",
                            testFolder,
                            "ClientTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ApiExceptionTest.mustache",
                            testFolder,
                            "ApiExceptionTest.kt"));
            final String testModelsFolder = Path.of(testFolder, "models").toString();
            supportingFiles.add(
                    new SupportingFile(
                            "test/MetadataTest.mustache",
                            testModelsFolder,
                            "MetadataTest.kt"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ComposedSchemaTest.mustache",
                            testModelsFolder,
                            "ComposedSchemaTest.kt"));
        }
    }

    /**
     * Registers the authenticator tests once the spec has been parsed. The
     * scheme flags are only set by {@code detectSecuritySchemes}, which runs in
     * {@code processOpenAPI} after {@code processOpts}; reading them in
     * {@code processOpts} saw every flag as false and never emitted the
     * Basic, Bearer and API-key tests.
     */
    @Override
    protected void registerAuthSupportingFiles() {
        super.registerAuthSupportingFiles();
        if (!generateTests) {
            return;
        }
        final String testFolder =
                Path.of("src", "test", "kotlin", invokerPackage.replace(".", "/")).toString();
        final String testBasicAuthFolder = Path.of(testFolder, "auth").toString();
        final String testAuthFolder = Path.of(testFolder, "auth", "oauth").toString();
        if (hasBasicAuth) {
            supportingFiles.add(new SupportingFile(
                    "test/BasicAuthenticatorTest.mustache", testBasicAuthFolder, "BasicAuthenticatorTest.kt"));
        }
        if (hasBearerAuth) {
            supportingFiles.add(new SupportingFile(
                    "test/BearerAuthenticatorTest.mustache", testBasicAuthFolder, "BearerAuthenticatorTest.kt"));
        }
        if (hasApiKeyAuth) {
            supportingFiles.add(new SupportingFile(
                    "test/ApiKeyAuthenticatorTest.mustache", testBasicAuthFolder, "ApiKeyAuthenticatorTest.kt"));
        }
        if (hasAnyOAuth2 || hasOpenIdConnect) {
            supportingFiles.add(new SupportingFile(
                    "test/OAuth2TokenManagerTest.mustache", testAuthFolder, "OAuth2TokenManagerTest.kt"));
        }
        if (hasOAuth2AuthorizationCode) {
            supportingFiles.add(new SupportingFile(
                    "test/OAuth2AuthCodeAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2AuthorizationCodeAuthenticatorTest.kt"));
        }
        if (hasOAuth2Implicit) {
            supportingFiles.add(new SupportingFile(
                    "test/OAuth2ImplicitAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2ImplicitAuthenticatorTest.kt"));
        }
        if (hasOAuth2ClientCredentials) {
            supportingFiles.add(new SupportingFile(
                    "test/OAuth2ClientCredentialsAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2ClientCredentialsAuthenticatorTest.kt"));
        }
        if (hasOAuth2Password) {
            supportingFiles.add(new SupportingFile(
                    "test/OAuth2PasswordAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2PasswordAuthenticatorTest.kt"));
        }
        if (hasOpenIdConnect) {
            supportingFiles.add(new SupportingFile(
                    "test/OpenIdConnectAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OpenIdConnectAuthenticatorTest.kt"));
        }
    }

    /**
     * Returns the default value expression for a schema type.
     * Arrays default to empty mutableListOf or mutableSetOf;
     * maps default to empty mutableMapOf. All other types
     * return null to let the language default apply.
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
                return "mutableSetOf()";
            }
            return "mutableListOf()";
        } else if (ModelUtils.isMapSchema(unaliased)) {
            return "mutableMapOf()";
        }
        if (ModelUtils.isStringSchema(unaliased)
                && unaliased.getDefault() != null
                && unaliased.getEnum() != null
                && !unaliased.getEnum().isEmpty()) {
            return unaliased.getDefault().toString();
        }
        if (unaliased.getDefault() != null) {
            // A non-enum scalar default must be materialised on deserialize: an
            // absent property is populated with this value while an explicit JSON
            // null is preserved by kotlinx-serialization (the default applies only
            // when the key is missing). String defaults become quoted literals;
            // numeric and boolean defaults are emitted verbatim.
            if (ModelUtils.isStringSchema(unaliased)) {
                return "\"" + escapeKotlinString(String.valueOf(unaliased.getDefault())) + "\"";
            }
            final String raw = String.valueOf(unaliased.getDefault());
            if (ModelUtils.isLongSchema(unaliased)) {
                return raw + "L";
            }
            // Each numeric default is a literal of the field's exact type:
            // Float needs the f suffix, Double a decimal point, and the
            // format-less number (BigDecimal) an exact-text constructor.
            if (ModelUtils.isFloatSchema(unaliased)) {
                return withDecimalPoint(raw) + "f";
            }
            if (ModelUtils.isDoubleSchema(unaliased)) {
                return withDecimalPoint(raw);
            }
            if (ModelUtils.isNumberSchema(unaliased)) {
                return "java.math.BigDecimal(\"" + raw + "\")";
            }
            if (ModelUtils.isIntegerSchema(unaliased) || ModelUtils.isBooleanSchema(unaliased)) {
                return raw;
            }
        }
        return null;
    }

    /** {@inheritDoc} */
    @Override
    @Nullable
    protected String formatUnionDefault(
            final String unionType, final int branch, final String branchType, final String literal) {
        if (!branchType.matches("[A-Za-z][A-Za-z0-9]*")) {
            return null;
        }
        final String typed = "Long".equals(branchType) && literal.matches("-?[0-9]+")
                ? literal + "L" : literal;
        return unionType + ".from" + branchType + "(" + typed + ")";
    }

    /** {@inheritDoc} */
    @Override
    protected String formatEnumDefault(final String enumType, final String member) {
        return enumType + "." + member;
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

    /** Calls the model's constructor with a named argument per property the default sets. */
    @Override
    protected String formatModelDefault(
            final String modelType, final List<ModelDefaultField> fields) {
        final List<String> arguments = new ArrayList<>();
        for (final ModelDefaultField field : fields) {
            arguments.add(field.varName + " = " + field.literal);
        }
        return modelType + "(" + String.join(", ", arguments) + ")";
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
        final String factory = Boolean.TRUE.equals(schema.getUniqueItems()) ? "setOf(" : "listOf(";
        /* Several elements that are calls (a date, a model) wrap one per line: detekt's
         * ParameterWrapping rejects them run on the constructor line. */
        if (elements.size() > 1 && elements.stream().anyMatch(each -> each.contains("("))) {
            final StringBuilder wrapped = new StringBuilder(factory).append('\n');
            for (final String element : elements) {
                wrapped.append("        ").append(element).append(",\n");
            }
            return wrapped.append("    )").toString();
        }
        return factory + String.join(", ", elements) + ")";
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
            pairs.add(entry.getKey() + " to " + entry.getValue());
        }
        return "mapOf(" + String.join(", ", pairs) + ")";
    }

    /** Appends {@code .0} to an integral numeric literal. */
    private static String withDecimalPoint(String raw) {
        return raw.contains(".") || raw.contains("e") || raw.contains("E") ? raw : raw + ".0";
    }

    /**
     * Keeps the enum-reference default value (e.g.
     * {@code StatusEnum.PLACED}) as produced by
     * {@code updateCodegenPropertyEnum}, rather than converting it
     * to a string literal as the base-class implementation would.
     */
    @Override
    protected void fixEnumDefaultValue(CodegenProperty prop, CodegenModel model) {
        // no-op: StatusEnum.PLACED is the correct Kotlin form
    }

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return Path.of(sourceFolder, invokerPackage.replace(".", "/"), "auth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return pascalAuthFilename(stem, ".kt");
    }

    /**
     * An enum-typed discriminator default is the enum entry with the mapping's wire value, because a
     * string does not satisfy the enum type (initializer type mismatch in Kotlin).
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

    /** Kotlin hard keywords, which a client argument named after a scheme must back-quote. */
    private static final Set<String> KOTLIN_HARD_KEYWORDS = Set.of(
            "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in",
            "interface", "is", "null", "object", "package", "return", "super", "this", "throw",
            "true", "try", "typealias", "typeof", "val", "var", "when", "while");

    /**
     * Completes the shared {@code clientSchemes} property (F857) with what the client template
     * needs to name each credential: {@code argName}, the scheme's camel-case argument with a
     * Kotlin hard keyword back-quoted, and {@code authPackage}, the package of the scheme's
     * authenticator, which is {@code auth.oauth} for OAuth 2 and OpenID Connect.
     */
    @Override
    public void processOpenAPI(final io.swagger.v3.oas.models.OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        final Object shared = additionalProperties.get("clientSchemes");
        final io.swagger.v3.oas.models.Components components = openAPI.getComponents();
        if (!(shared instanceof List) || components == null) {
            return;
        }
        final Map<String, io.swagger.v3.oas.models.security.SecurityScheme> declared =
                components.getSecuritySchemes() == null
                        ? Map.of()
                        : components.getSecuritySchemes();
        for (final Object entry : (List<?>) shared) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> scheme = (Map<String, Object>) entry;
            final String arg = (String) scheme.get("paramName");
            scheme.put("argName", KOTLIN_HARD_KEYWORDS.contains(arg) ? "`" + arg + "`" : arg);
            final io.swagger.v3.oas.models.security.SecurityScheme source =
                    declared.get((String) scheme.get("schemeId"));
            final boolean oauth =
                    source != null
                            && (source.getType()
                                            == io.swagger.v3.oas.models.security.SecurityScheme.Type
                                                    .OAUTH2
                                    || source.getType()
                                            == io.swagger.v3.oas.models.security.SecurityScheme.Type
                                                    .OPENIDCONNECT);
            scheme.put("authPackage", invokerPackage + (oauth ? ".auth.oauth" : ".auth"));
        }
    }

    /**
     * Every operation takes an Options object, so each call has a slot for its own timeout,
     * headers and retry budget (F827), even an operation with no parameter and no security.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        final String pkg = invokerPackage + (spec.isOAuth() ? ".auth.oauth" : ".auth");
        ctx.put("package", pkg);
        final List<String> imports = new ArrayList<>();
        if (spec.isOAuth()) {
            imports.add(invokerPackage + ".auth.Authenticator");
            imports.add(invokerPackage + ".auth.CredentialEnvironment");
        }
        ctx.put("imports", imports);
        final Map<String, String> envNames = envNamesByField(ctx);
        final List<Map<String, String>> constructorParams = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, String> param = new HashMap<>();
            param.put("name", name);
            param.put("type", "host".equals(name) ? "String" : "String? = null");
            param.put("doc", "host".equals(name)
                    ? "the base URL of the API"
                    : "the " + name + " credential; left out, it is read once from `"
                            + envNames.get(name) + "` (an empty value counts as unset)");
            constructorParams.add(param);
        }
        if ("BearerAuthenticator".equals(spec.baseClass())) {
            constructorParams.add(providerParam("tokenProvider"));
        } else if ("ApiKeyAuthenticator".equals(spec.baseClass())) {
            constructorParams.add(providerParam("apiKeyProvider"));
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", buildKotlinSuperArgs(spec, envNames));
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
    private void recordOAuth2MetadataUrl(final Map<String, Object> ctx, final boolean primary) {
        if (!Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))) {
            return;
        }
        final String literal = escapeKotlinString((String) ctx.get("oauth2MetadataUrl"));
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

    private static Map<String, String> providerParam(final String name) {
        final Map<String, String> param = new HashMap<>();
        param.put("name", name);
        param.put("type", "(suspend () -> String)? = null");
        param.put("doc", "returns the current credential on every request, used when neither"
                + " the argument nor the environment variable is set");
        return param;
    }

    /**
     * The environment variable of each credential field of one scheme, by constructor field name
     * (F862). The names come from the shared {@code envVars} the base context carries.
     */
    @SuppressWarnings("unchecked")
    static Map<String, String> envNamesByField(final Map<String, Object> ctx) {
        final Map<String, String> byField = new HashMap<>();
        final Object envVars = ctx.get("envVars");
        if (envVars instanceof List) {
            for (final Object entry : (List<Object>) envVars) {
                final Map<String, Object> scheme = (Map<String, Object>) entry;
                byField.put(String.valueOf(scheme.get("field")), String.valueOf(scheme.get("envName")));
            }
        }
        return byField;
    }

    /**
     * The expression that resolves one credential of an OAuth or OpenID Connect scheme: the
     * argument, else its environment variable, else a failure naming the variable (F862).
     */
    private static String resolvedCredential(
            final String field, final Map<String, String> envNames) {
        return "CredentialEnvironment.require(" + field + ", \"" + envNames.get(field) + "\", \""
                + field + "\")";
    }

    private static String formatKotlinScopes(@Nullable Map<String, String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return "listOf()";
        }
        return "listOf(\"" + String.join("\", \"", scopes.keySet()) + "\")";
    }

    private List<String> buildKotlinSuperArgs(SchemeAuthSpec spec, Map<String, String> env) {
        if ("BasicAuthenticator".equals(spec.baseClass())
                || "DigestAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "username", "password",
                    "\"" + env.get("username") + "\"", "\"" + env.get("password") + "\"");
        }
        if ("BearerAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "token?.takeIf { it.isNotEmpty() }", "tokenProvider", "\"" + env.get("token") + "\"");
        }
        if ("ApiKeyAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "\"" + escapeKotlinString(java.util.Objects.toString(spec.keyParamName(), "")) + "\"", "apiKey",
                    "ApiKeyLocation." + spec.keyIn(), "apiKeyProvider",
                    "\"" + env.get("apiKey") + "\"");
        }
        if ("OAuth2ClientCredentialsAuthenticator".equals(spec.baseClass())) {
            return List.of("host", resolvedCredential("clientId", env),
                    resolvedCredential("clientSecret", env),
                    "\"" + spec.tokenUrl() + "\"", formatKotlinScopes(spec.scopes()));
        }
        if ("OAuth2PasswordAuthenticator".equals(spec.baseClass())) {
            final String refreshArg = spec.refreshUrl() != null
                    ? "\"" + spec.refreshUrl() + "\"" : "null";
            return List.of("host", resolvedCredential("clientId", env),
                    resolvedCredential("clientSecret", env),
                    "\"" + spec.tokenUrl() + "\"",
                    resolvedCredential("username", env), resolvedCredential("password", env),
                    formatKotlinScopes(spec.scopes()), refreshArg);
        }
        if ("OAuth2AuthorizationCodeAuthenticator".equals(spec.baseClass())) {
            final String refreshArg = spec.refreshUrl() != null
                    ? "\"" + spec.refreshUrl() + "\"" : "null";
            return List.of("host", resolvedCredential("clientId", env),
                    resolvedCredential("clientSecret", env),
                    "\"" + spec.authorizationUrl() + "\"", "\"" + spec.tokenUrl() + "\"",
                    resolvedCredential("redirectUri", env), formatKotlinScopes(spec.scopes()),
                    refreshArg);
        }
        if ("OAuth2ImplicitAuthenticator".equals(spec.baseClass())) {
            return List.of("host", resolvedCredential("clientId", env),
                    "\"" + spec.authorizationUrl() + "\"", formatKotlinScopes(spec.scopes()));
        }
        if ("OAuth2DeviceAuthorizationAuthenticator".equals(spec.baseClass())) {
            final String refreshArg = spec.refreshUrl() != null
                    ? "\"" + spec.refreshUrl() + "\"" : "null";
            return List.of("host", resolvedCredential("clientId", env),
                    "\"" + spec.authorizationUrl() + "\"", "\"" + spec.tokenUrl() + "\"",
                    formatKotlinScopes(spec.scopes()), refreshArg);
        }
        if ("OpenIdConnectAuthenticator".equals(spec.baseClass())) {
            return List.of("host", "\"" + spec.openIdConnectUrl() + "\"",
                    resolvedCredential("clientId", env), resolvedCredential("clientSecret", env),
                    resolvedCredential("redirectUri", env), "listOf()");
        }
        return List.of();
    }

    /** {@inheritDoc} */
    @Override
    protected String generateOptionsFileContent(
            CodegenOperation op, List<CodegenParameter> optionsParams, String className) {
        final List<Map<String, Object>> params = new ArrayList<>();
        final List<Map<String, Object>> requiredParams = new ArrayList<>();
        final List<Map<String, Object>> optionalParams = new ArrayList<>();
        for (final CodegenParameter p : optionsParams) {
            final Map<String, Object> param = new HashMap<>();
            param.put("paramName", p.paramName);
            // An Options class is never serialized, so a free-form parameter keeps its plain type here
            // (the @Contextual marker is only for model properties and would need an import it lacks).
            param.put("dataType", p.dataType == null ? null : p.dataType.replace("@Contextual ", ""));
            param.put("required", p.required);
            param.put("requiredNullable", isRequiredNullableQuery(p));
            // Thread the spec parameter's `deprecated` flag onto the Options
            // field so the Kotlin template can emit a `@Deprecated` annotation
            // and KDoc `@deprecated` tag, mirroring how model properties already
            // surface deprecation (see models/model.mustache `{{#deprecated}}`).
            // A query/header/form/cookie param marked `deprecated: true` in the
            // spec otherwise reaches the caller via the Options object with no
            // deprecation warning; the type is left unchanged (e.g. the
            // allowEmptyValue `status` string stays a String?), only the marker
            // is added.
            param.put("deprecated", p.isDeprecated);
            // Thread the spec parameter description onto the Options field so
            // the Kotlin template can emit a per-property KDoc, matching the
            // other SDKs (Java, Node, C#, Go, Swift, Dart, Rust, ...). Only set
            // when non-blank so the template's {{#description}} gate stays false
            // for parameters without a description.
            if (p.description != null && !p.description.isBlank()) {
                param.put("description", p.description);
            }
            // The named examples of the parameter go into the same KDoc, as they
            // do for a required parameter on the operation (F893).
            final List<Map<String, Object>> examples = kdocExamples(p);
            if (!examples.isEmpty()) {
                param.put("pluralExamples", examples);
                param.put("hasPluralExamples", true);
            }
            params.add(param);
            if (p.required) {
                requiredParams.add(param);
            } else {
                optionalParams.add(param);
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
            // (baseType is null); its generated type must be imported.
            if (p.isEnumRef
                    && p.dataType != null
                    && !languageSpecificPrimitives.contains(p.dataType)
                    && !typeMapping.containsValue(p.dataType)) {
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
            // An object-valued query/header parameter (style form/deepObject, or
            // OAS `content`) may carry its model type only in dataType.
            if (p.dataType != null
                    && p.dataType.matches("[A-Z][A-Za-z0-9_]*")
                    && !languageSpecificPrimitives.contains(p.dataType)
                    && !typeMapping.containsValue(p.dataType)
                    && !importMapping.containsKey(p.dataType)
                    && (p.isModel || p.isEnumRef || p.getContent() != null || p.isFreeFormObject
                            || "deepObject".equals(p.style) || "form".equals(p.style)
                            || "simple".equals(p.style))) {
                modelTypes.add(p.dataType);
            }
        }

        // Parameters typed as a JVM stdlib surface (e.g. an OffsetDateTime
        // date-time query param) need their fully-qualified import in the
        // Options class. Kotlin's collection/primitive types are auto-imported,
        // so only `java.*` mappings (java.time/java.math/java.io/java.net) are
        // emitted; List/Map/Set map to kotlin.collections and are skipped.
        final Set<String> extraImports = new LinkedHashSet<>();
        boolean usesUuid = false;
        for (final CodegenParameter p : optionsParams) {
            if (p.dataType != null && p.dataType.contains("BodySource")) {
                extraImports.add(invokerPackage + ".BodySource");
            }
            for (final Map.Entry<String, String> mapping : importMapping.entrySet()) {
                if (!mapping.getValue().startsWith("java.") && !mapping.getValue().startsWith("kotlin.uuid.")) {
                    continue;
                }
                if (typeReferencesName(p.dataType, mapping.getKey())
                        || (p.items != null
                                && typeReferencesName(p.items.dataType, mapping.getKey()))) {
                    extraImports.add(mapping.getValue());
                    usesUuid |= mapping.getValue().startsWith("kotlin.uuid.");
                }
            }
        }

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
        context.put("optionalParams", optionalParams);
        context.put("modelImports", new ArrayList<>(modelTypes));
        context.put("hasModelImports", !modelTypes.isEmpty());
        context.put("extraImports", new ArrayList<>(extraImports));
        context.put("hasExtraImports", !extraImports.isEmpty());
        context.put("usesUuid", usesUuid);
        return renderOptionsTemplate("api/options.mustache", context);
    }

    /**
     * D168: writes the {@code <Operation>ResponseHeaders} class of an operation whose success
     * response declares headers, next to its Options class (package {@code <api>.options}). Each
     * row gets the name of the parse helper for its kind, and the class only declares the helpers
     * its rows use.
     *
     * @param op the operation
     * @param opDeco the operation decorator map holding the D168 rows
     */
    @SuppressWarnings("unchecked")
    private void writeResponseHeadersFile(CodegenOperation op, Map<String, Object> opDeco) {
        if (!Boolean.TRUE.equals(opDeco.get("hasResponseHeaders"))) {
            return;
        }
        final String className = String.valueOf(opDeco.get("responseHeadersClassName"));
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Set<String> parsers = new LinkedHashSet<>();
        final Set<String> extraImports = new LinkedHashSet<>();
        final Object declared = opDeco.get("responseHeaders");
        if (!(declared instanceof List)) {
            return;
        }
        for (final Map<String, Object> source : (List<Map<String, Object>>) declared) {
            final Map<String, Object> row = new HashMap<>(source);
            final String itemType = String.valueOf(source.get("itemDataType"));
            /* Set-Cookie is read line by line as a list of strings, never split on a comma. */
            final boolean setCookie = isSetCookie(String.valueOf(source.get("wireName")));
            final String parser;
            switch (setCookie ? "" : String.valueOf(source.get("kind"))) {
                case "integer":
                    parser = "parseInteger";
                    break;
                case "long":
                    parser = "parseLong";
                    break;
                case "boolean":
                    parser = "parseBoolean";
                    break;
                case "date-time":
                    parser = "parseDateTime";
                    break;
                case "number":
                    parser = itemType.endsWith("BigDecimal")
                            ? "parseDecimal" : itemType.endsWith("Float") ? "parseFloat" : "parseDouble";
                    break;
                default:
                    parser = null;
                    break;
            }
            if (parser != null) {
                parsers.add(parser);
                row.put("parser", parser);
            }
            if (source.get("description") != null) {
                row.put("description", kdocLine(String.valueOf(source.get("description"))));
            }
            /* A header read as a string is typed String whatever its format (a uuid, a date), so
             * the value is assignable; a date-time is an OffsetDateTime. */
            final String item = !setCookie && "date-time".equals(source.get("kind"))
                    ? "OffsetDateTime"
                    : parser == null ? "String" : itemType;
            final boolean isArray = setCookie || Boolean.TRUE.equals(source.get("isArray"));
            final String fieldType = isArray ? "List<" + item + ">" : item;
            row.put("setCookie", setCookie);
            row.put("fieldType", fieldType);
            for (final Map.Entry<String, String> mapping : importMapping.entrySet()) {
                if (mapping.getValue().startsWith("java.") && typeReferencesName(fieldType, mapping.getKey())) {
                    extraImports.add(mapping.getValue());
                }
            }
            if ("parseDateTime".equals(parser)) {
                extraImports.add("java.time.format.DateTimeParseException");
            }
            rows.add(row);
        }
        final Map<String, Object> context = new HashMap<>();
        context.put("package", apiPackage() + ".options");
        context.put("className", className);
        context.put("operationId", op.operationId);
        context.put("rows", rows);
        context.put("extraImports", new ArrayList<>(new java.util.TreeSet<>(extraImports)));
        for (final String parser : parsers) {
            context.put(parser, true);
        }
        context.put("hasParser", !parsers.isEmpty());
        context.put("needsIntegerPattern", parsers.contains("parseInteger") || parsers.contains("parseLong"));
        context.put("needsDecimalPattern", parsers.contains("parseDouble") || parsers.contains("parseFloat")
                || parsers.contains("parseDecimal"));
        final String filePath = getOptionsFilePath(op.operationId, className);
        writeFile(filePath, renderOptionsTemplate("api/response_headers.mustache", context));
        postProcessFile(Path.of(filePath).toFile(), "source");
    }

    /**
     * The named examples of a parameter as KDoc-safe single-line entries: a
     * comment terminator or a line break inside a summary or value would end or
     * break the comment.
     */
    private static List<Map<String, Object>> kdocExamples(CodegenParameter p) {
        final List<Map<String, Object>> result = new ArrayList<>();
        if (p.examples == null || p.examples.isEmpty()) {
            return result;
        }
        for (final Map<String, Object> example : buildPluralExamplesList(p.examples)) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("summary", kdocLine(String.valueOf(example.get("summary"))));
            entry.put("value", kdocLine(String.valueOf(example.get("value"))));
            result.add(entry);
        }
        return result;
    }

    private static String kdocLine(String text) {
        final String safe = text.replace("*/", "* /").replace("/*", "/ *");
        return safe.replaceAll("\\s*[\\r\\n]+\\s*", " ");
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
            final boolean leftBoundary =
                    from == 0 || !Character.isJavaIdentifierPart(type.charAt(from - 1));
            final boolean rightBoundary =
                    end == type.length() || !Character.isJavaIdentifierPart(type.charAt(end));
            if (leftBoundary && rightBoundary) {
                return true;
            }
            from = end;
        }
        return false;
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/SchemaException.mustache";
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(outputFolder, sourceFolder, invokerPackage.replace('.', '/'), "errors", className + ".kt")
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        return Path.of(
                        outputFolder,
                        sourceFolder,
                        apiPackage().replace('.', '/'),
                        "options",
                        optionsClassName + ".kt")
                .toString();
    }

    /**
     * Restores plain {@code String} for {@code format: uri-reference} and
     * {@code format: uri-template} properties so only absolute
     * {@code format: uri} maps to {@code io.ktor.http.Url}.
     */
    @Override
    public void postProcessModelProperty(CodegenModel model, CodegenProperty property) {
        super.postProcessModelProperty(model, property);
        keepStringForUriSubformats(property, "String");

        // OpenAPI Generator 7.12 has no isDuration flag on CodegenProperty, so
        // surface format:duration to the model template under a plain flag. The
        // template uses it to apply @Contextual, routing the java.time.Duration
        // property through the protobuf-JSON DurationSerializer registered in the
        // SerializersModule.
        property.vendorExtensions.put("isDuration", "duration".equals(property.dataFormat));
        property.vendorExtensions.put("isLocalTime", "LocalTime".equals(property.dataType));
        if (property.isContainer && property.dataType != null) {
            property.dataType = annotateContextualElements(property.dataType);
        }
        if (property.dataType != null) {
            property.dataType = annotateAnyAsContextual(property.dataType);
        }
    }

    /**
     * Flags every model whose value-semantics would be broken by the
     * {@code data class}-generated {@code equals}/{@code hashCode}.
     *
     * <p>Kotlin's synthesized data-class {@code equals} compares
     * {@code List}/{@code Map} structurally but {@code Array} and
     * {@code ByteArray} by reference identity. A property typed
     * {@code ByteArray} (a {@code format: byte}/{@code binary} field), an
     * {@code Array<T>}, or a {@code List<ByteArray>} (whose structural
     * {@code List} comparison still bottoms out in reference-equal
     * {@code ByteArray} elements) therefore makes two instances decoded from
     * identical JSON compare unequal and hash differently. This breaks their
     * use as {@code Set}/{@code Map} keys and round-trip equality.
     *
     * <p>For such models a per-property equality strategy is recorded so the
     * model template can emit explicit {@code equals}/{@code hashCode} that
     * route array/byte-array fields through {@code contentEquals}/
     * {@code contentHashCode} (element-wise for {@code List<ByteArray>}) while
     * leaving every other field on the ordinary {@code ==}/{@code hashCode}.
     */
    @Override
    public ModelsMap postProcessModels(ModelsMap objs) {
        final ModelsMap result = super.postProcessModels(objs);
        for (final ModelMap modelMap : result.getModels()) {
            final CodegenModel model = modelMap.getModel();
            /* A declaration whose one-line form runs past the limit writes its type on its own line after the
             * colon. The override marker is not known yet, so postProcessAllModels decides again for the
             * flattened properties once it is. */
            for (final List<CodegenProperty> props : List.of(model.vars, model.allVars, model.requiredVars, model.optionalVars)) {
                for (final CodegenProperty prop : props) {
                    if (prop.vendorExtensions == null) {
                        prop.vendorExtensions = new java.util.HashMap<>();
                    }
                    prop.vendorExtensions.put("wrapType", declarationExceedsLineLength(prop));
                }
            }
            boolean hasContentEqualsField = false;
            for (final CodegenProperty prop : model.vars) {
                if (markEquality(prop)) {
                    hasContentEqualsField = true;
                }
                if (markPasswordRedaction(prop)) {
                    hasContentEqualsField = true;
                }
            }
            // A model with an additionalProperties overflow bucket also needs the
            // hand-written equals/hashCode: the bucket is a @Transient property in
            // the class body (not the primary constructor), so the synthesized
            // data-class equals/hashCode silently exclude it — two instances with
            // different extra keys would otherwise compare equal. Emitting the
            // override lets the template fold the bucket into the comparison.
            if (hasContentEqualsField || model.isAdditionalPropertiesTrue) {
                modelMap.put("hasContentEqualsField", true);
            }
        }
        dropSamePackageImports(result);
        return result;
    }

    /**
     * Whether the one-line form of a property declaration runs past {@link #KTLINT_MAX_LINE_LENGTH}: the
     * indent, an {@code override} marker when the property overrides a base, {@code val name: Type?}
     * and the default ({@code = null,} unless the property names one). ktlint cannot wrap a declaration,
     * so a declaration past the limit has its type written on its own line by the template; the test
     * is on the whole declaration, not on the type alone (RC-6c).
     */
    static boolean declarationExceedsLineLength(final CodegenProperty prop) {
        final String name = prop.name == null ? "" : prop.name;
        final String type = prop.dataType == null ? "" : prop.dataType;
        final int tail = prop.defaultValue == null
                ? " = null,".length()
                : " = ".length() + prop.defaultValue.length() + ",".length();
        final int override = prop.vendorExtensions != null
                && Boolean.TRUE.equals(prop.vendorExtensions.get("overridesBase"))
                ? "override ".length() : 0;
        final int width = "  ".length() + override + "val ".length() + name.length()
                + ": ".length() + type.length() + "?".length() + tail;
        return width > KTLINT_MAX_LINE_LENGTH;
    }

    /**
     * The Kotlin spelling of a union variant's base name (F878, #299): the simple class name of
     * the type, with {@code <} written as {@code Of} ({@code ListOfByteArray}). The shared walker
     * numbers two variants that would share a name ({@code String}, {@code String2}).
     */
    @Override
    protected String unionVariantBaseName(final CodegenProperty variant) {
        final String simple = simpleVariantType(variant);
        final StringBuilder name = new StringBuilder();
        for (final String word : simple.replace("<", " Of ").split("[^A-Za-z0-9]+", -1)) {
            if (!word.isEmpty()) {
                name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return name.toString();
    }

    private static String simpleVariantType(final CodegenProperty variant) {
        final String type = variant.dataType == null ? "Any" : variant.dataType;
        return type.indexOf('<') < 0 && type.indexOf('.') > 0
                ? type.substring(type.lastIndexOf('.') + 1)
                : type;
    }

    /**
     * Marks each variant of a oneOf or anyOf union with {@code isPlainVariant}, true when the
     * variant is a bare class name, so an {@code is} test is legal for it (a generic type is
     * erased). The names come from the shared walker.
     *
     * @param model the model whose composed variants to mark
     */
    static void markUnionVariantFlags(final CodegenModel model) {
        if (model.getComposedSchemas() == null) {
            return;
        }
        markPlainVariants(model.getComposedSchemas().getOneOf());
        markPlainVariants(model.getComposedSchemas().getAnyOf());
    }

    private static void markPlainVariants(@Nullable final List<CodegenProperty> variants) {
        if (variants == null) {
            return;
        }
        for (final CodegenProperty variant : variants) {
            final String simple = simpleVariantType(variant);
            variant.vendorExtensions.put(
                    "isPlainVariant",
                    simple.matches("[A-Za-z_][A-Za-z0-9_]*") && !"Any".equals(simple));
        }
    }

    /**
     * Marks each variant whose one-line {@code as<Variant>} accessor would pass the line limit
     * ({@code accessorWraps}), from the name the shared walker gave it. ktlint cannot wrap a
     * signature, so such an accessor is written with its return type on its own line.
     */
    private static void markAccessorWraps(final CodegenModel model) {
        if (model.getComposedSchemas() == null) {
            return;
        }
        for (final List<CodegenProperty> variants :
                List.of(
                        model.getComposedSchemas().getOneOf() == null
                                ? List.<CodegenProperty>of()
                                : model.getComposedSchemas().getOneOf(),
                        model.getComposedSchemas().getAnyOf() == null
                                ? List.<CodegenProperty>of()
                                : model.getComposedSchemas().getAnyOf())) {
            for (final CodegenProperty variant : variants) {
                final String unique = String.valueOf(variant.vendorExtensions.get("variantName"));
                final String type = variant.dataType == null ? "Any" : variant.dataType;
                variant.vendorExtensions.put(
                        "accessorWraps",
                        oneLineAccessorLength(unique, type) > KTLINT_MAX_LINE_LENGTH);
            }
        }
    }

    /**
     * The length of the one-line {@code as<Variant>} accessor at class-member depth, which is
     * {@code    fun as<Name>(): <Type>? = actualInstance as? <Type>} up to its {@code =}. ktlint cannot
     * wrap a signature, so an accessor past the limit is written with its return type on its own line.
     */
    static int oneLineAccessorLength(final String name, final String type) {
        return "    fun as".length() + name.length() + "(): ".length() + type.length() + "? =".length();
    }

    /**
     * Puts the per-operation server before the optional-parameters object in
     * every operation signature: required parameters, then server, then the
     * options object. Adding security (which adds the options object) never
     * moves an existing argument.
     *
     * @param objs the operations of one API class
     * @param allModels every model
     * @return the processed operations
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        if (objs.getOperations() != null) {
            for (final CodegenOperation op : objs.getOperations().getOperation()) {
                markBinaryUpload(op);
                markMultipartFiles(op);
            }
        }
        final OperationsMap result = super.postProcessOperationsWithModels(objs, allModels);
        boolean anyBodySource = false;
        boolean anyPaginator = false;
        final List<Map<String, String>> imports = importsOf(result);
        boolean anyBinaryStream = false;
        boolean anySseStream = false;
        boolean anyJsonLinesStream = false;
        if (result.getOperations() != null) {
            for (final CodegenOperation op : result.getOperations().getOperation()) {
                if (op.vendorExtensions == null) {
                    continue;
                }
                final Object deco = op.vendorExtensions.get("op");
                markBinaryStream(op);
                anyPaginator |= markPaginator(op, imports);
                anyBodySource |= op.bodyParam != null && "BodySource".equals(op.bodyParam.dataType);
                anyBodySource |= usesMultipartFile(op);
                anyBinaryStream |= "ByteStream".equals(op.returnType);
                anySseStream |= "SseStream".equals(op.returnBaseType);
                anyJsonLinesStream |= "JsonLinesStream".equals(op.returnBaseType);
                if (deco instanceof Map) {
                    final Map<String, Object> opDeco = (Map<String, Object>) deco;
                    writeResponseHeadersFile(op, opDeco);
                }
            }
        }
        result.put("hasBodySource", anyBodySource);
        result.put("hasPaginator", anyPaginator);
        result.put("hasBinaryStream", anyBinaryStream);
        result.put("hasSseStream", anySseStream);
        result.put("hasJsonLinesStream", anyJsonLinesStream);
        result.put("hasEventStream", anySseStream || anyJsonLinesStream);
        return result;
    }

    /**
     * The import entries of an API class, or an empty list when the map holds none.
     *
     * @param result the processed operations
     * @return the live list of import entries
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, String>> importsOf(final OperationsMap result) {
        final Object imports = result.get("imports");
        return imports instanceof List ? (List<Map<String, String>>) imports : new ArrayList<>();
    }

    /**
     * A paged operation returns a {@code Paginator<Item, Cursor>} ({@code Unit} as the cursor of a list
     * followed by a URL) from a plain method named {@code <operation>Pages}. The type is handed to the
     * templates as {@code kotlinPaginatorType}, and the item model is imported when the API class does
     * not already import it.
     *
     * @param op the operation to mark
     * @param imports the import entries of the API class
     * @return whether the operation has a paged method
     */
    @SuppressWarnings("unchecked")
    boolean markPaginator(final CodegenOperation op, final List<Map<String, String>> imports) {
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return false;
        }
        final Object pagination = ((Map<String, Object>) decorators).get("pagination");
        if (!(pagination instanceof Map)) {
            return false;
        }
        final Map<String, Object> p = (Map<String, Object>) pagination;
        p.put(
                "kotlinPaginatorType",
                "Paginator<" + p.get("itemType") + ", "
                        + (Boolean.TRUE.equals(p.get("isUrlPaged")) ? "Unit" : p.get("cursorType")) + ">");
        final Object model = p.get("itemModel");
        if (model != null) {
            final String name = modelPackage() + "." + model;
            boolean present = false;
            for (final Map<String, String> entry : imports) {
                present |= name.equals(entry.get("import"));
            }
            if (!present) {
                final Map<String, String> entry = new HashMap<>();
                entry.put("import", name);
                entry.put("classname", String.valueOf(model));
                imports.add(entry);
            }
        }
        return true;
    }

    /**
     * A multipart file part is a {@code BodySource} too, so the operation takes it in every
     * signature and the body is streamed rather than read whole. A file array is a
     * {@code List<BodySource>}. Only the operation's parameters change: a model keeps
     * {@code ByteArray}, because its serializer and equality need the bytes.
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
            if (!p.isFormParam || !isFileParam(p)) {
                continue;
            }
            final String type = p.isArray ? "List<BodySource>" : "BodySource";
            p.dataType = type;
            p.baseType = "BodySource";
            p.datatypeWithEnum = type;
        }
    }

    /** Whether a form parameter is a file: a binary field or an array of them. */
    private static boolean isFileParam(final CodegenParameter p) {
        return p.isFile
                || p.isBinary
                || (p.isArray && p.items != null && (p.items.isFile || p.items.isBinary));
    }

    /** Whether an operation takes a {@code BodySource} as its raw body or as a multipart file part. */
    private static boolean usesMultipartFile(final CodegenOperation op) {
        if (!op.isMultipart || op.formParams == null) {
            return false;
        }
        return op.formParams.stream().anyMatch(p -> p.dataType != null && p.dataType.contains("BodySource"));
    }

    /**
     * A raw binary request body is a {@code BodySource}: the operation takes it, in every
     * signature, instead of a {@code ByteArray}. It runs before the shared pass, which copies the
     * body type into the signature arguments. Multipart and every other body kind keep the type
     * the spec maps.
     *
     * @param op the operation to mark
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

    /**
     * A binary success response is returned as a {@code ByteStream} by the one operation method
     * (D119), so the return type becomes {@code ByteStream} and the decorator
     * {@code streamsBinary} tells the templates to call {@code invokeApiForStream}.
     *
     * @param op the operation to mark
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
            d.put("streamTyped", !"String".equals(item));
            d.put("streamItemKotlin", item);
            op.returnType = (sse ? "SseStream<" : "JsonLinesStream<") + item + ">";
            op.returnBaseType = sse ? "SseStream" : "JsonLinesStream";
        }
    }

    /**
     * Hands the README and SKILLS the first operation of each stream kind, as
     * {@code binaryStreamOperation}, {@code sseStreamOperation} and
     * {@code jsonLinesStreamOperation} (each with a {@code ...Group}, its operations map, and a
     * {@code has...Operation} flag), so the Streaming examples call a real operation of the spec
     * under generation. Nothing is rendered for a kind the spec has no operation of.
     *
     * @param objs the supporting file data
     * @return the data with the streaming example operations added
     */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(final Map<String, Object> objs) {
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
                                    && Boolean.TRUE.equals(
                                            ((Map<String, Object>) decorators).get(flags[kind]))) {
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

    /** The java.time classes the JDK marks value-based, by simple name. */
    private static final java.util.Set<String> VALUE_BASED_TIME_TYPES =
            java.util.Set.of(
                    "Duration",
                    "Instant",
                    "LocalDate",
                    "LocalDateTime",
                    "LocalTime",
                    "OffsetDateTime",
                    "OffsetTime",
                    "ZonedDateTime");

    /**
     * The Kotlin expression that compares two values of a nested byte-array type, such as
     * {@code Map<String, List<ByteArray>>}, level by level: lists by size and element, maps by keys
     * and value, byte arrays by content. {@code d} numbers the lambda variables of each level.
     */
    static String deepByteArrayEquals(final String type, final String a, final String b, final int d) {
        final String t = type.trim();
        if (t.equals("ByteArray")) {
            return a + ".contentEquals(" + b + ")";
        }
        if (t.startsWith("List<") && t.endsWith(">")) {
            final String x = "x" + d;
            final String y = "y" + d;
            return a + ".size == " + b + ".size && " + a + ".zip(" + b + ").all { (" + x + ", " + y
                    + ") -> " + deepByteArrayEquals(t.substring(5, t.length() - 1), x, y, d + 1) + " }";
        }
        if (t.startsWith("Map<") && t.endsWith(">")) {
            final String inner = t.substring(4, t.length() - 1);
            final String value = inner.substring(topLevelComma(inner) + 1).trim();
            final String k = "k" + d;
            final String v = "v" + d;
            return a + ".keys == " + b + ".keys && " + a + ".all { (" + k + ", " + v + ") -> "
                    + deepByteArrayEquals(value, v, b + "[" + k + "]!!", d + 1) + " }";
        }
        return a + " == " + b;
    }

    /**
     * The Kotlin expression that hashes one value of a nested byte-array type in the order
     * {@link #deepByteArrayEquals} compares it. A map contributes an order-independent sum of its
     * entries, which matches its key-based equality.
     */
    static String deepByteArrayHash(final String type, final String v, final int d) {
        final String t = type.trim();
        if (t.equals("ByteArray")) {
            return v + ".contentHashCode()";
        }
        if (t.startsWith("List<") && t.endsWith(">")) {
            final String acc = "acc" + d;
            final String e = "e" + d;
            return v + ".fold(0) { " + acc + ", " + e + " -> 31 * " + acc + " + "
                    + deepByteArrayHash(t.substring(5, t.length() - 1), e, d + 1) + " }";
        }
        if (t.startsWith("Map<") && t.endsWith(">")) {
            final String inner = t.substring(4, t.length() - 1);
            final String value = inner.substring(topLevelComma(inner) + 1).trim();
            final String k = "k" + d;
            final String vv = "v" + d;
            return v + ".entries.fold(0) { acc" + d + ", (" + k + ", " + vv + ") -> acc" + d
                    + " + (31 * " + k + ".hashCode() + " + deepByteArrayHash(value, vv, d + 1) + ") }";
        }
        return v + ".hashCode()";
    }

    /** The index of the comma that separates a map's key type from its value type, outside brackets. */
    private static int topLevelComma(final String inner) {
        int depth = 0;
        for (int i = 0; i < inner.length(); i++) {
            final char c = inner.charAt(i);
            if (c == '<') {
                depth++;
            } else if (c == '>') {
                depth--;
            } else if (c == ',' && depth == 0) {
                return i;
            }
        }
        return inner.length();
    }

    /**
     * Records the per-property equality strategy on {@code prop} and reports
     * whether the property forces hand-written {@code equals}/{@code hashCode}.
     *
     * @param prop the property to classify
     * @return true when the property needs content-based comparison
     */
    static boolean markEquality(CodegenProperty prop) {
        final String dataType = prop.dataType == null ? "" : prop.dataType;
        final boolean byteArray = "ByteArray".equals(dataType);
        final boolean array = dataType.startsWith("Array<");
        final boolean listByteArray = dataType.matches("List<ByteArray>");
        // A MAP whose values are byte arrays needs the same treatment as a
        // list of them. Kotlin's Map.equals compares values with ==, which
        // for ByteArray is identity, so two maps holding equal bytes under
        // equal keys would compare unequal. Compare per key instead.
        final boolean mapByteArray = dataType.matches("Map<[^,<>]+, ByteArray>");
        // Any other shape that holds byte arrays (a list of maps, a map of lists, a list of
        // lists) is compared and hashed by a recursive expression built from its type.
        final boolean deepByteArray =
                !byteArray && !array && !listByteArray && !mapByteArray && dataType.contains("ByteArray");
        prop.vendorExtensions.put("eqByteArray", byteArray || array);
        prop.vendorExtensions.put("eqListByteArray", listByteArray);
        prop.vendorExtensions.put("eqDeepByteArray", deepByteArray);
        if (deepByteArray) {
            prop.vendorExtensions.put(
                    "eqDeepEquals", deepByteArrayEquals(dataType, prop.name, "other." + prop.name, 1));
            prop.vendorExtensions.put("eqDeepHash", deepByteArrayHash(dataType, prop.name, 1));
            prop.vendorExtensions.put("eqDeepHashIt", deepByteArrayHash(dataType, "it", 1));
        }
        prop.vendorExtensions.put("eqMapByteArray", mapByteArray);
        // BigDecimal.equals/hashCode depend on the scale (1.5 != 1.50), unlike
        // the decimal types of the other SDKs: compare by numeric value. A numeric
        // enum keeps BigDecimal as its dataType but is declared with its enum class,
        // so it is compared as an enum (the enum class has no stripTrailingZeros).
        final boolean decimal = "BigDecimal".equals(dataType) && !prop.isEnum;
        prop.vendorExtensions.put("eqDecimal", decimal);
        // The same holds for the elements of a list, set or map of decimals: they are
        // compared by numeric value, so [1.5] equals [1.50] (F455).
        final String bare = dataType.endsWith("?") ? dataType.substring(0, dataType.length() - 1) : dataType;
        // The same exclusion applies to the items of a container: a list of numeric enums is a List of an enum.
        final boolean enumItems = (prop.items != null && prop.items.isEnum)
                || (prop.additionalProperties != null && prop.additionalProperties.isEnum);
        final boolean decimalList = "List<BigDecimal>".equals(bare) && !enumItems;
        final boolean decimalSet =
                ("Set<BigDecimal>".equals(bare) || "LinkedHashSet<BigDecimal>".equals(bare)) && !enumItems;
        final boolean decimalMap = "Map<String, BigDecimal>".equals(bare) && !enumItems;
        prop.vendorExtensions.put("eqDecimalList", decimalList);
        prop.vendorExtensions.put("eqDecimalSet", decimalSet);
        prop.vendorExtensions.put("eqDecimalMap", decimalMap);
        prop.vendorExtensions.put("eqDecimalContainer", decimalList || decimalSet || decimalMap);
        prop.vendorExtensions.put("eqDecimalNullable", !prop.required || prop.isNullable);
        // java.time types are value-based: Kotlin 2.2 warns that `==` on a nullable one is an
        // identity-sensitive operation, so a nullable field is compared with an explicit null
        // check and equals() instead (#124).
        final String simple = bare.startsWith("java.time.") ? bare.substring("java.time.".length()) : bare;
        prop.vendorExtensions.put(
                "eqValueBased",
                VALUE_BASED_TIME_TYPES.contains(simple) && (!prop.required || prop.isNullable));
        return byteArray
                || array
                || listByteArray
                || mapByteArray
                || deepByteArray
                || decimal
                || decimalList
                || decimalSet
                || decimalMap;
    }

    /**
     * Turns an {@code allOf} family with a discriminator into a sealed
     * interface plus data-class subtypes.
     *
     * <p>A discriminated base (a discriminator on a plain object schema, not a
     * {@code oneOf} wrapper) is flagged {@code isDiscriminatedBase}: the model
     * template emits it as a {@code sealed interface} whose serializer picks the
     * subtype by the discriminator value. Each subtype that names such a base
     * keeps its parent and gets the base fields flattened into its own
     * constructor, with {@code overridesBase} set on the ones the interface
     * declares. A subtype whose parent is not a discriminated base drops the
     * parent, so it stays an ordinary data class.
     *
     * @param objs every model, by schema name
     * @return the processed models
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                markUnionVariantFlags(modelMap.getModel());
                markAccessorWraps(modelMap.getModel());
            }
        }
        final Map<String, CodegenModel> bases = new HashMap<>();
        for (final ModelsMap models : result.values()) {
            for (final ModelMap modelMap : models.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final boolean wrapper =
                        (model.oneOf != null && !model.oneOf.isEmpty())
                                || (model.anyOf != null && !model.anyOf.isEmpty());
                if (model.discriminator != null && model.parent == null && !model.isEnum && !wrapper) {
                    modelMap.put("isDiscriminatedBase", true);
                    bases.put(model.classname, model);
                }
            }
        }
        for (final ModelsMap models : result.values()) {
            for (final ModelMap modelMap : models.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.parent == null) {
                    continue;
                }
                final CodegenModel base = bases.get(model.parent);
                if (base == null) {
                    model.parent = null;
                    continue;
                }
                final Set<String> declared = new HashSet<>();
                for (final CodegenProperty prop : base.vars) {
                    if (!prop.isEnum) {
                        declared.add(prop.name);
                    }
                }
                final List<CodegenProperty> flattened = new ArrayList<>(model.allVars);
                boolean hasContentEqualsField = false;
                for (final CodegenProperty prop : flattened) {
                    postProcessModelProperty(model, prop);
                    prop.vendorExtensions.put("overridesBase", declared.contains(prop.name));
                    prop.vendorExtensions.put("wrapType", declarationExceedsLineLength(prop));
                    if (markEquality(prop)) {
                        hasContentEqualsField = true;
                    }
                    if (markPasswordRedaction(prop)) {
                        hasContentEqualsField = true;
                    }
                }
                model.vars = flattened;
                if (hasContentEqualsField) {
                    modelMap.put("hasContentEqualsField", true);
                }
            }
        }
        return result;
    }

    /**
     * Marks a {@code format: password} property so the model's hand-written
     * {@code toString} prints {@code ***} instead of the secret. The synthesized
     * data-class {@code toString} would print it verbatim, so a model that
     * carries such a property always gets the explicit override.
     *
     * @param prop the property to inspect
     * @return {@code true} when the property is a password
     */
    private static boolean markPasswordRedaction(final CodegenProperty prop) {
        if (prop.isPassword) {
            prop.vendorExtensions.put("redactInToString", true);
            return true;
        }
        return false;
    }

    /**
     * Every model sits in the one models package, so a model file never imports a sibling model:
     * the import would be unused, and ktlint reports it.
     */
    @Override
    protected boolean modelFilesImportModels() {
        return false;
    }

    /**
     * Drops imports that name a type in the model's own package. A model that
     * references a sibling schema gets {@code import <modelPackage>.Sibling},
     * which Kotlin resolves without it; ktlint's {@code no-unused-imports}
     * reports every one of them.
     *
     * @param models the post-processed models whose import list to prune
     */
    private void dropSamePackageImports(ModelsMap models) {
        final String ownPackagePrefix = modelPackage() + ".";
        final List<Map<String, String>> imports = models.getImports();
        if (imports == null) {
            return;
        }
        final List<Map<String, String>> kept = new ArrayList<>();
        for (final Map<String, String> entry : imports) {
            final String imported = entry.get("import");
            final boolean samePackage =
                    imported != null
                            && imported.startsWith(ownPackagePrefix)
                            && imported.indexOf('.', ownPackagePrefix.length()) < 0;
            if (!samePackage) {
                kept.add(entry);
            }
        }
        models.setImports(kept);
    }

    /**
     * Annotates the element types of a container that kotlinx.serialization can only
     * serialize through a contextual serializer ({@code BigDecimal}, the {@code java.time}
     * types, {@code Uuid} and {@code URI}) in a model property. A scalar property gets
     * {@code @Contextual} on the property itself; inside {@code List<...>} or
     * {@code Map<..., ...>} the annotation has to sit on the type argument, or the
     * compiler fails with "Serializer has not been found". Idempotent.
     */
    private static String annotateContextualElements(String dataType) {
        return dataType.replaceAll(
                "(?<=[<,]\\s{0,1})(BigDecimal|OffsetDateTime|LocalDate|LocalTime|Duration|Uuid|URI)(?![A-Za-z0-9_])",
                "@Contextual $1");
    }

    /**
     * Rewrites the bare token {@code Any} in a Kotlin type string to
     * {@code @Contextual Any}, leaving other identifiers untouched
     * (e.g. {@code Anywhere}, {@code MyAnyClass}). Idempotent. Applied to model
     * properties only, so {@code Any}, {@code List<Any>} and {@code Map<String, Any>}
     * serialize through kotlinx.serialization's contextual serializer, which
     * {@code ObjectSerializer.createDefaultJson()} registers. {@code fromProperty}
     * also types operation responses and parameters, where the marker is not valid Kotlin.
     */
    private static String annotateAnyAsContextual(String dataType) {
        if (dataType.contains("@Contextual")) {
            return dataType;
        }
        // Word-boundary replace of bare "Any" not already annotated.
        return dataType.replaceAll("(?<![A-Za-z0-9_@])Any(?![A-Za-z0-9_])", "@Contextual Any");
    }

    /**
     * Whether a wire header name is Set-Cookie, ignoring ASCII case. Header names are ASCII, so the
     * case-insensitive region match needs no locale-sensitive case mapping.
     */
    private static boolean isSetCookie(final String name) {
        return name.length() == "set-cookie".length() && name.regionMatches(true, 0, "set-cookie", 0, name.length());
    }

    // =========================================================================
    // Import derivation for model and enum files (issue #297, theme 1). Only the files in the model
    // package folder are claimed; the API, test and manifest files keep the walker's import lists.
    // =========================================================================

    /** The kotlinx-serialization names the model template uses, each imported from its package. */
    private static final List<String> SERIALIZATION_NAMES =
            List.of(
                    "Contextual",
                    "ExperimentalSerializationApi",
                    "SerialName",
                    "Serializable",
                    "UseSerializers",
                    "serializer");

    /**
     * The serialization function the generated code calls on a receiver, as {@code SerializersModule.serializer}
     * (an extension function), so its import is a use even after the dot.
     */
    @Override
    protected Set<String> dottedLibraryUses() {
        return Set.of("serializer");
    }

    /** Kotlin line comments start with two slashes; strings and char literals use quotes. */
    private static final ImportDeriver.Delimiters DELIMITERS =
            new ImportDeriver.Delimiters("//", "/*", "*/", "\"'");

    private static final Pattern IMPORT_LINE =
            Pattern.compile("import\\s+([\\w.]+)(?:\\s+as\\s+\\w+)?");

    /**
     * The library types a model file may name, by simple name: the import-mapped types outside
     * {@code kotlin.collections}, which Kotlin imports by default, plus the kotlinx-serialization
     * names and the invoker's serializer.
     */
    @Override
    protected Map<String, String> libraryTypeImports() {
        final Map<String, String> table = new TreeMap<>();
        for (final Map.Entry<String, String> entry : importMapping().entrySet()) {
            if (!entry.getValue().startsWith("kotlin.collections.")) {
                table.put(entry.getKey(), entry.getValue());
            }
        }
        for (final String name : SERIALIZATION_NAMES) {
            table.put(name, "kotlinx.serialization." + name);
        }
        table.put("JsonClassDiscriminator", "kotlinx.serialization.json.JsonClassDiscriminator");
        table.put("Base64ByteArraySerializer", invokerPackage + ".Base64ByteArraySerializer");
        return table;
    }

    /**
     * The file-level {@code @file:UseSerializers} annotation names the invoker's serializer in every
     * model file, and nothing else names it, so the import always stays.
     */
    @Override
    protected Set<String> neverDropImports() {
        return Collections.singleton(invokerPackage + ".Base64ByteArraySerializer");
    }

    /** Kotlin's import line: {@code import com.example.Type}. */
    @Override
    protected String formatImportLine(String importPath) {
        return "import " + importPath;
    }

    /** The model and enum files of the model package; every other file keeps its imports. */
    @Override
    @Nullable
    protected ImportDeriver.Delimiters importDelimiters(String relativePath) {
        return isModelSourceFile(relativePath) ? DELIMITERS : null;
    }

    /** The imports the file has now, read from its import block. */
    @Override
    protected Set<String> presentImports(String relativePath, String fileText) {
        final List<String> lines = Arrays.asList(fileText.split("\n", -1));
        final Set<String> present = new HashSet<>();
        final int[] block = importBlock(lines);
        for (int i = block[0]; i >= 0 && i < block[1]; i++) {
            final Matcher matcher = IMPORT_LINE.matcher(lines.get(i).trim());
            if (matcher.matches()) {
                present.add(matcher.group(1));
            }
        }
        return present;
    }

    /**
     * Replaces the file's import block with the derived imports, in ktlint's
     * {@code ktlint_official} order: other packages, then {@code java}, {@code javax} and
     * {@code kotlin}. An import of a type in the file's own package is left out, since Kotlin
     * resolves it without one. Every other line of the file is kept as it is. A file with no import
     * block gets one after its package line.
     */
    @Override
    protected String rewriteImportBlock(
            String relativePath, String fileText, SortedSet<String> imports) {
        final List<String> lines =
                new ArrayList<>(Arrays.asList(fileText.split("\n", -1)));
        final int packageIndex = indexOfPackageLine(lines);
        if (packageIndex < 0) {
            return fileText;
        }
        final String ownPackage =
                lines.get(packageIndex).trim().substring("package ".length()).trim();
        final List<String> wanted = new ArrayList<>();
        for (final String path : orderedImports(imports, ownPackage)) {
            wanted.add(formatImportLine(path));
        }
        final int[] block = importBlock(lines);
        if (block[0] < 0) {
            if (!wanted.isEmpty()) {
                lines.add(packageIndex + 1, "");
                lines.addAll(packageIndex + 2, wanted);
            }
        } else {
            int end = block[1];
            if (wanted.isEmpty() && end < lines.size() && lines.get(end).isBlank()) {
                end++;
            }
            lines.subList(block[0], end).clear();
            lines.addAll(block[0], wanted);
        }
        return String.join("\n", lines);
    }

    /** The imports outside the file's own package, sorted the way ktlint orders them. */
    private static List<String> orderedImports(SortedSet<String> imports, String ownPackage) {
        final List<String> kept = new ArrayList<>();
        for (final String path : imports) {
            final int dot = path.lastIndexOf('.');
            final String packageOfPath = dot < 0 ? "" : path.substring(0, dot);
            if (!packageOfPath.equals(ownPackage)) {
                kept.add(path);
            }
        }
        kept.sort(
                Comparator.comparingInt(BetterKotlinCodegen::importGroup)
                        .thenComparing(Comparator.<String>naturalOrder()));
        return kept;
    }

    /**
     * The first and end index of the import block: from the first import line through the last one
     * of the run of import and blank lines it starts. The start is {@code -1} when there is none.
     */
    private static int[] importBlock(List<String> lines) {
        int first = -1;
        int last = -1;
        for (int i = 0; i < lines.size(); i++) {
            final String line = lines.get(i).trim();
            if (line.startsWith("import ")) {
                if (first < 0) {
                    first = i;
                }
                last = i;
            } else if (first >= 0 && !line.isEmpty()) {
                break;
            }
        }
        return first < 0 ? new int[] {-1, -1} : new int[] {first, last + 1};
    }

    private static int indexOfPackageLine(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().startsWith("package ")) {
                return i;
            }
        }
        return -1;
    }

    /** Whether the file is a direct child of the model package folder: models and enums. */
    private boolean isModelSourceFile(String relativePath) {
        final String packagePath = modelPackage().replace('.', '/');
        final String folder =
                Path.of(getSourceFolder(), packagePath).toString().replace('\\', '/') + "/";
        int at = 0;
        if (!relativePath.startsWith(folder)) {
            at = relativePath.indexOf("/" + folder);
            if (at < 0) {
                return false;
            }
            at++;
        }
        final String name = relativePath.substring(at + folder.length());
        return name.endsWith(".kt") && name.indexOf('/') < 0;
    }

    /** The ktlint_official import groups: other packages, then java, javax and kotlin. */
    private static int importGroup(String path) {
        if (path.startsWith("java.")) {
            return 1;
        }
        if (path.startsWith("javax.")) {
            return 2;
        }
        return path.startsWith("kotlin.") ? 3 : 0;
    }
}

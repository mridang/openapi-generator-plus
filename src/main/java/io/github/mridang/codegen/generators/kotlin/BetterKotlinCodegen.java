package io.github.mridang.codegen.generators.kotlin;

import org.openapitools.codegen.CodegenServer;
import io.github.mridang.codegen.generators.operation.ArgumentSyntax;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.PresenceSyntax;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.io.UncheckedIOException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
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

    protected String sourceFolder = Path.of("src", "main", "kotlin").toString();
    protected String invokerPackage = "org.openapitools";

    /**
     * Registers the Kotlin templates and options. The type and import mappings, the primitives and
     * the reserved words come from {@link KotlinModelDescriptor}.
     */
    public BetterKotlinCodegen() {
        outputFolder = "generated-code/kotlin";
        embeddedTemplateDir = templateDir = "templates/kotlin";

        modelTemplateFiles.put("models/model.mustache", ".kt");
        apiTemplateFiles.put("api/api.mustache", ".kt");
        apiTemplateFiles.put("api/api_interface.mustache", "Interface.kt");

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
    protected ModelDescriptor modelDescriptor() {
        return KotlinModelDescriptor.DESCRIPTOR;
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

    /** {@inheritDoc} */
    @Override
    protected String urlTemplateText(String path) {
        return chunkKotlinString(escapeKotlinString(path));
    }

    /** {@inheritDoc} */
    @Override
    protected String manifestDescriptionText(String description, String appName) {
        return chunkKotlinString(description.isEmpty()
                ? "Generated API client for " + appName
                : description.replace("$", "\\$"));
    }

    /** How the constraint validator of the language is written. */
    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkFunction", "minItems", "minSize")
                .rule("checkFunction", "maxItems", "maxSize")
                .rule("checkFunction", "minProperties", "minEntries")
                .rule("checkFunction", "maxProperties", "maxEntries")
                .rule("checkFunction", "", "%{keyword}")
                .rule("checkArgument", "pattern", "%{literal}")
                .rule("checkArgument", "+limitDouble", "%{limitDouble}")
                .rule("checkArgument", "", "%{limit}")
                .literal(pattern -> "\"" + escapeKotlinString(pattern) + "\"");
    }

    /** {@inheritDoc} */
    @Override
    protected ArgumentSyntax argumentSyntax() {
        return new ArgumentSyntax()
                .form("nullMark", "*", "")
                .form("nullMark", "*?", "?")
                .form("nullDefault", "*", "")
                .form("nullDefault", "*?", "? = null")
                .form("pageOptions", "*", "")
                .form("pageOptions", "options", "        val pageOptions = %{name}\n")
                .form("pageOptions", "options?", "        val pageOptions = %{name} ?: %{type}()\n")
                .form("pageArgument", "*", "%{name}")
                .form("pageArgument", "options", "pageOptions.copy(")
                .form("optionsImport", "*", "")
                .form("optionsImport", "options", "import " + apiPackage() + ".options.%{type}\n");
    }

    /** {@inheritDoc} */
    @Override
    protected String docProseText(String text) {
        return docText().comment(text);
    }

    /** {@inheritDoc} */
    @Override
    protected String docBlockText(String text) {
        return docText().comment(text);
    }

    /** {@inheritDoc} */
    @Override
    protected String docLineText(String text) {
        return docText().comment(docText().singleLine(io.github.mridang.codegen.generators.model.DocText.Unescape.DOUBLE_QUOTED.apply(text)));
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
                                writer.write(escapeKotlinString(fragment.execute())));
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

    /**
     * Zero: the guard marks no line. The generated project switches ktlint's max-line-length rule off
     * (owner decision), so a long line is no longer a lint failure and needs no suppression mark.
     */
    @Override
    protected int maxLineLength() {
        return 0;
    }

    /** The limit ktlint_official enforces with its default max_line_length (ktlint cannot wrap a longer code line). */
    static final int KTLINT_MAX_LINE_LENGTH = 140;

    /** A property declared at class-member depth: its indent, {@code val name:} and what follows. */
    private static final Pattern MEMBER_PROPERTY =
            Pattern.compile("^(  )((?:override )?val [^\\s:]+:) (.+)$");

    /** A union accessor on one line: its indent, {@code fun asX():}, the return type and the body. */
    private static final Pattern MEMBER_ACCESSOR =
            Pattern.compile("^( +)(fun as\\w+\\(\\):) (.+\\?) = (actualInstance as\\? .+)$");

    /**
     * Wraps the long declarations of the model files before the formatter runs: ktlint cannot wrap
     * them and aborts on such a line, so {@link #markLongLine}, which runs after it, is too late.
     */
    @Override
    public void postProcess() {
        final Path root = Path.of(getOutputDir());
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .filter(file -> isModelSourceFile(root.relativize(file).toString().replace('\\', '/')))
                    .forEach(BetterKotlinCodegen::wrapLongDeclarations);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list the generated files in " + root, e);
        }
        super.postProcess();
    }

    private static void wrapLongDeclarations(final Path file) {
        try {
            final List<String> lines = List.of(Files.readString(file, StandardCharsets.UTF_8).split("\n", -1));
            final List<String> wrapped = wrapDeclarations(lines);
            if (!wrapped.equals(lines)) {
                Files.writeString(file, String.join("\n", wrapped), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot wrap the long lines of " + file, e);
        }
    }

    /**
     * A model property past the limit takes its type on its own line after the colon, and a union
     * accessor whose signature passes it takes its return type and body on their own lines. Every
     * other line is kept.
     */
    static List<String> wrapDeclarations(final List<String> lines) {
        final List<String> result = new ArrayList<>();
        for (final String line : lines) {
            if (line.length() <= KTLINT_MAX_LINE_LENGTH) {
                result.add(line);
                continue;
            }
            final Matcher property = MEMBER_PROPERTY.matcher(line);
            final Matcher accessor = MEMBER_ACCESSOR.matcher(line);
            if (property.matches()) {
                result.add(property.group(1) + property.group(2));
                result.add(property.group(1) + "      " + property.group(3));
            } else if (accessor.matches() && line.indexOf(" actualInstance as?") > KTLINT_MAX_LINE_LENGTH) {
                result.add(accessor.group(1) + accessor.group(2));
                result.add(accessor.group(1) + "  " + accessor.group(3) + " =");
                result.add(accessor.group(1) + "  " + accessor.group(4));
            } else {
                result.add(line);
            }
        }
        return result;
    }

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
        final int step = comment || text.startsWith("@") ? 1 : -1;
        for (int line = index; line >= 0 && line < lines.size(); line += step) {
            if (startsDeclaration(lines.get(line))) {
                return line;
            }
        }
        /* A long annotation or continuation line above the first declaration of the file has none above
         * it, so it belongs to the declaration below. */
        for (int line = index; line < lines.size(); line++) {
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

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "src/main/kotlin";
    }

    /**
     * Processes user-supplied codegen options after they are
     * resolved. Reads the invoker package, build coordinates,
     * and source folder, then registers all supporting files
     * for the client skeleton, exceptions, auth, serialization,
     * and optional test scaffolding.
     */
    @Override
    protected void planFiles() {
        final String sf = Optional.ofNullable((String) additionalProperties.get("sourceFolder"))
                .orElse(sourceFolder);
        final String pkg = Optional.ofNullable((String) additionalProperties.get("invokerPackage"))
                .orElse(invokerPackage);
        final String invokerFolder = Path.of(sf, pkg.replace(".", "/")).toString();
        final String errorsFolder = Path.of(invokerFolder, "errors").toString();
        final String jvmInvokerFolder =
                Path.of("src", "jvmMain", "kotlin", pkg.replace(".", "/")).toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".kt");
            filePlan.add("api_error.mustache", errorsFolder, "ApiException.kt");
            filePlan.add("errors/ErrorFactory.mustache", errorsFolder, "ErrorFactory.kt");
            filePlan.add("errors/SerializationException.mustache", errorsFolder, "SerializationException.kt");
            filePlan.add("errors/OAuth2ServerException.mustache", errorsFolder, "OAuth2ServerException.kt");
            filePlan.add("errors/OAuth2TokenException.mustache", errorsFolder, "OAuth2TokenException.kt");
            filePlan.add("errors/ClientException.mustache", errorsFolder, "ClientException.kt");
            filePlan.add("errors/ServerException.mustache", errorsFolder, "ServerException.kt");
            filePlan.add("errors/BadRequestException.mustache", errorsFolder, "BadRequestException.kt");
            filePlan.add("errors/UnauthorizedException.mustache", errorsFolder, "UnauthorizedException.kt");
            filePlan.add("errors/ForbiddenException.mustache", errorsFolder, "ForbiddenException.kt");
            filePlan.add("errors/NotFoundException.mustache", errorsFolder, "NotFoundException.kt");
            filePlan.add("errors/ConflictException.mustache", errorsFolder, "ConflictException.kt");
            filePlan.add("errors/PaymentRequiredException.mustache", errorsFolder, "PaymentRequiredException.kt");
            filePlan.add("errors/MethodNotAllowedException.mustache", errorsFolder, "MethodNotAllowedException.kt");
            filePlan.add("errors/RequestTimeoutException.mustache", errorsFolder, "RequestTimeoutException.kt");
            filePlan.add("errors/GoneException.mustache", errorsFolder, "GoneException.kt");
            filePlan.add("errors/PayloadTooLargeException.mustache", errorsFolder, "PayloadTooLargeException.kt");
            filePlan.add("errors/UnsupportedMediaTypeException.mustache", errorsFolder, "UnsupportedMediaTypeException.kt");
            filePlan.add("errors/LockedException.mustache", errorsFolder, "LockedException.kt");
            filePlan.add("errors/NotImplementedException.mustache", errorsFolder, "NotImplementedException.kt");
            filePlan.add("errors/BadGatewayException.mustache", errorsFolder, "BadGatewayException.kt");
            filePlan.add("errors/ServiceUnavailableException.mustache", errorsFolder, "ServiceUnavailableException.kt");
            filePlan.add("errors/GatewayTimeoutException.mustache", errorsFolder, "GatewayTimeoutException.kt");
            filePlan.add("errors/UnprocessableEntityException.mustache", errorsFolder, "UnprocessableEntityException.kt");
            filePlan.add("errors/TooManyRequestsException.mustache", errorsFolder, "TooManyRequestsException.kt");
            filePlan.add("errors/InternalServerErrorException.mustache", errorsFolder, "InternalServerErrorException.kt");
            filePlan.add("errors/NetworkException.mustache", errorsFolder, "NetworkException.kt");
            filePlan.add("errors/NetworkTimeoutException.mustache", errorsFolder, "NetworkTimeoutException.kt");
            filePlan.add("errors/StreamException.mustache", errorsFolder, "StreamException.kt");
            filePlan.add("errors/ResponseTooLargeException.mustache", errorsFolder, "ResponseTooLargeException.kt");
            filePlan.add("errors/PaginationException.mustache", errorsFolder, "PaginationException.kt");
            filePlan.add("clock.mustache", invokerFolder, "Clock.kt");
            filePlan.add("system_clock.mustache", invokerFolder, "SystemClock.kt");
            filePlan.add("api_client.mustache", invokerFolder, "ApiClient.kt");
            filePlan.add("default_api_client.mustache", invokerFolder, "DefaultApiClient.kt");
            filePlan.add("api_response.mustache", invokerFolder, "ApiHttpResponse.kt");
            filePlan.add("api_result.mustache", invokerFolder, "ApiResult.kt");
            filePlan.add("api_stream_response.mustache", invokerFolder, "ApiStreamResponse.kt");
            filePlan.add("body_source.mustache", invokerFolder, "BodySource.kt");
            filePlan.add("byte_stream.mustache", invokerFolder, "ByteStream.kt");
            filePlan.add("event_stream.mustache", invokerFolder, "EventStream.kt");
            filePlan.add("server_sent_event.mustache", invokerFolder, "ServerSentEvent.kt");
            filePlan.add("stream_options.mustache", invokerFolder, "StreamOptions.kt");
            filePlan.add("json_lines_stream.mustache", invokerFolder, "JsonLinesStream.kt");
            filePlan.add("sse_stream.mustache", invokerFolder, "SseStream.kt");
            filePlan.add("paginator.mustache", invokerFolder, "Paginator.kt");
            filePlan.add("page.mustache", invokerFolder, "Page.kt");
            filePlan.add("link_header.mustache", invokerFolder, "LinkHeader.kt");
            filePlan.add("base_api.mustache", Path.of(invokerFolder, "api").toString(), "BaseApi.kt");
            filePlan.add("configuration.mustache", invokerFolder, "Configuration.kt");
            filePlan.add("transport_options.mustache", invokerFolder, "TransportOptions.kt");
            filePlan.add("server_configuration.mustache", invokerFolder, "ServerConfiguration.kt");
            filePlan.add("servers.mustache", invokerFolder, "Servers.kt");
            filePlan.add("object_serializer.mustache", invokerFolder, "ObjectSerializer.kt");
            filePlan.add("value_serializer.mustache", invokerFolder, "ValueSerializer.kt");
            filePlan.add("header_selector.mustache", invokerFolder, "HeaderSelector.kt");
            filePlan.add("constraint_validator.mustache", invokerFolder, "ConstraintValidator.kt");
            filePlan.add("trace_context_util.mustache", invokerFolder, "TraceContextUtil.kt");
            filePlan.add("call_hook.mustache", invokerFolder, "CallHook.kt");
            filePlan.add("open_telemetry_call_hook.mustache", jvmInvokerFolder, "OpenTelemetryCallHook.kt");
            filePlan.add("http_client_factory_jvm.mustache", jvmInvokerFolder, "HttpClientFactory.kt");
            filePlan.add("trace_context_util_jvm.mustache", jvmInvokerFolder, "TraceContextUtil.kt");
            filePlan.add("build_gradle.mustache", "", "build.gradle.kts");
            filePlan.add("settings_gradle.mustache", "", "settings.gradle.kts");
            filePlan.add("gradle_properties.mustache", "", "gradle.properties");
            filePlan.add("authenticator.mustache", Path.of(invokerFolder, "auth").toString(), "Authenticator.kt");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("detekt_yml.mustache", "", "detekt.yml");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* The examples are a source root of the jvmTest compilation (build.gradle.kts adds
             * it next to src/spec/kotlin), so they compile and are linted with the tests and
             * never ship in the jar. */
            filePlan.add(
                "examples/Quickstart.mustache",
                Path.of("src", "examples", "kotlin", pkg.replace(".", "/"), "examples").toString(),
                "Quickstart.kt");
        });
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
        // Owner decision: ktlint's max-line-length rule is off in generated Kotlin projects only.
        additionalProperties.put("ktlintMaxLineLength", "disabled");
        // Operation names are identical in every language, so a colliding name such as status_0 stays;
        // ktlint's function-naming rule would reject it.
        additionalProperties.put("ktlintFunctionNaming", "disabled");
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
                versionFromOptionOrSpec("artifactVersion", "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isMavenVersion);
        additionalProperties.put("artifactVersion", artifactVersion);
        additionalProperties.put(
                "userAgentDefault", artifactId + "/" + artifactVersion + " (kotlin)");

        resolvePackageLinks();
        final String invokerFolder =
                Path.of(sourceFolder, invokerPackage.replace(".", "/")).toString();
        final String clientClassName = (String) additionalProperties.get("clientClassName");
        filePlan.add(
                        "client.mustache", invokerFolder, clientClassName + ".kt");
        filePlan.add(
                        "client_interface.mustache",
                        invokerFolder,
                        clientClassName + "Interface.kt");

        final String testFolder =
                Path.of("src", "test", "kotlin", invokerPackage.replace(".", "/")).toString();

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            filePlan.add(
                            "test/DefaultApiClientUnitTest.mustache",
                            testFolder,
                            "DefaultApiClientUnitTest.kt");
            filePlan.add(
                            "test/TransportOptionsTest.mustache",
                            testFolder,
                            "TransportOptionsTest.kt");
            filePlan.add(
                            "test/HeaderSelectorTest.mustache",
                            testFolder,
                            "HeaderSelectorTest.kt");
            filePlan.add(
                            "test/ValueSerializerTest.mustache",
                            testFolder,
                            "ValueSerializerTest.kt");
            filePlan.add(
                            "test/TraceContextUtilTest.mustache",
                            testFolder,
                            "TraceContextUtilTest.kt");
            filePlan.add(
                            "test/CallHookTest.mustache",
                            testFolder,
                            "CallHookTest.kt");
            filePlan.add(
                            "test/OpenTelemetryCallHookTest.mustache",
                            testFolder,
                            "OpenTelemetryCallHookTest.kt");
            filePlan.add(
                            "test/ConfigurationTest.mustache",
                            testFolder,
                            "ConfigurationTest.kt");
            filePlan.add(
                            "test/ServerConfigurationTest.mustache",
                            testFolder,
                            "ServerConfigurationTest.kt");
            filePlan.add(
                            "test/ServerVariableTest.mustache",
                            testFolder,
                            "ServerVariableTest.kt");
            filePlan.add(
                            "test/ApiResultTest.mustache",
                            testFolder,
                            "ApiResultTest.kt");
            filePlan.add(
                            "test/EventStreamTest.mustache",
                            testFolder,
                            "EventStreamTest.kt");
        });

        filePlan.when(FileCondition.TESTS, () -> {
            final String testApiFolder = Path.of(testFolder, "api").toString();
            filePlan.add(
                            "test/ChasmContainer.mustache", testFolder, "ChasmContainer.kt");
            filePlan.add("test/FakeClock.mustache", testFolder, "FakeClock.kt");
            filePlan.add(
                            "test/SquidContainer.mustache", testFolder, "SquidContainer.kt");
            filePlan.add(
                            "test/FakeHttpEngine.mustache", testFolder, "FakeHttpEngine.kt");
            filePlan.add(
                            "test/api/PetApiTest.mustache", testApiFolder, "PetApiTest.kt");
            filePlan.add(
                            "test/api/StoreApiTest.mustache", testApiFolder, "StoreApiTest.kt");
            filePlan.add(
                            "test/DefaultApiClientTest.mustache",
                            testFolder,
                            "DefaultApiClientTest.kt");
            filePlan.add(
                            "test/ObjectSerializerTest.mustache",
                            testFolder,
                            "ObjectSerializerTest.kt");
            filePlan.add(
                            "test/BaseApiTest.mustache", testFolder, "BaseApiTest.kt");
            filePlan.add(
                            "test/ClientTest.mustache",
                            testFolder,
                            "ClientTest.kt");
            filePlan.add(
                            "test/ApiExceptionTest.mustache",
                            testFolder,
                            "ApiExceptionTest.kt");
            final String testModelsFolder = Path.of(testFolder, "models").toString();
            filePlan.add(
                            "test/MetadataTest.mustache",
                            testModelsFolder,
                            "MetadataTest.kt");
            filePlan.add(
                            "test/ComposedSchemaTest.mustache",
                            testModelsFolder,
                            "ComposedSchemaTest.kt");
        });
    }

    /**
     * Registers the authenticator tests once the spec has been parsed. The
     * scheme flags are only set by {@code detectSecuritySchemes}, which runs in
     * {@code processOpenAPI} after {@code processOpts}; reading them in
     * {@code processOpts} saw every flag as false and never emitted the
     * Basic, Bearer and API-key tests.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.TESTS, () -> {
        final String testFolder =
                Path.of("src", "test", "kotlin", invokerPackage.replace(".", "/")).toString();
        final String testBasicAuthFolder = Path.of(testFolder, "auth").toString();
        final String testAuthFolder = Path.of(testFolder, "auth", "oauth").toString();
        filePlan.when(FileCondition.BASIC, () -> {
            filePlan.add(
                    "test/BasicAuthenticatorTest.mustache", testBasicAuthFolder, "BasicAuthenticatorTest.kt");
        });
        filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                    "test/BearerAuthenticatorTest.mustache", testBasicAuthFolder, "BearerAuthenticatorTest.kt");
        });
        filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                    "test/ApiKeyAuthenticatorTest.mustache", testBasicAuthFolder, "ApiKeyAuthenticatorTest.kt");
        });
        filePlan.when(FileCondition.ANY_OAUTH_OR_OPENID, () -> {
            filePlan.add(
                    "test/OAuth2TokenManagerTest.mustache", testAuthFolder, "OAuth2TokenManagerTest.kt");
        });
        filePlan.when(FileCondition.AUTHORIZATION_CODE, () -> {
            filePlan.add(
                    "test/OAuth2AuthCodeAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2AuthorizationCodeAuthenticatorTest.kt");
        });
        filePlan.when(FileCondition.IMPLICIT, () -> {
            filePlan.add(
                    "test/OAuth2ImplicitAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2ImplicitAuthenticatorTest.kt");
        });
        filePlan.when(FileCondition.CLIENT_CREDENTIALS, () -> {
            filePlan.add(
                    "test/OAuth2ClientCredentialsAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2ClientCredentialsAuthenticatorTest.kt");
        });
        filePlan.when(FileCondition.PASSWORD, () -> {
            filePlan.add(
                    "test/OAuth2PasswordAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OAuth2PasswordAuthenticatorTest.kt");
        });
        filePlan.when(FileCondition.OPENID_CONNECT, () -> {
            filePlan.add(
                    "test/OpenIdConnectAuthenticatorTest.mustache",
                    testAuthFolder,
                    "OpenIdConnectAuthenticatorTest.kt");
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
        return pascalAuthFilename(stem, ".kt");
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
        if (spec.kind() == SchemeKind.BEARER) {
            constructorParams.add(providerParam("tokenProvider"));
        } else if (spec.kind() == SchemeKind.API_KEY) {
            constructorParams.add(providerParam("apiKeyProvider"));
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", KotlinSchemeArguments.SUPER.of(spec, envNames));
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
    static String resolvedCredential(
            final String field, final Map<String, String> envNames) {
        return "CredentialEnvironment.require(" + field + ", \"" + envNames.get(field) + "\", \""
                + field + "\")";
    }

    static String formatKotlinScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "listOf()", "listOf(", ")",
                KotlinModelDescriptor.DESCRIPTOR::stringLiteral);
    }


    /** {@inheritDoc} */
    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            /* An Options class is never serialized, so a free-form parameter keeps its plain type. */
            param.put("dataType", p.dataType == null ? null : p.dataType.replace("@Contextual ", ""));
            if (p.description != null && p.description.isBlank()) {
                param.remove("description");
            }
            final List<Map<String, Object>> examples = kdocExamples(p);
            param.put("hasPluralExamples", !examples.isEmpty());
            if (examples.isEmpty()) {
                param.remove("pluralExamples");
            } else {
                param.put("pluralExamples", examples);
            }
        }

        final Set<String> modelTypes = new LinkedHashSet<>();
        for (final CodegenParameter p : optionsParams) {
            modelTypes.addAll(decidedModels(p));
        }

        // Kotlin's collection types are imported by default, so only the other library types are written.
        final Set<String> extraImports = libraryImportsOf(
                        optionsParams.stream().map(p -> p.dataType).collect(Collectors.toList()))
                .stream()
                .filter(path -> !path.startsWith("kotlin.collections."))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        final boolean usesUuid = extraImports.stream().anyMatch(path -> path.startsWith("kotlin.uuid."));

        context.put("package", apiPackage() + ".options");
        context.put("modelPackage", modelPackage());
        context.put("modelImports", new ArrayList<>(modelTypes));
        context.put("hasModelImports", !modelTypes.isEmpty());
        context.put("extraImports", new ArrayList<>(extraImports));
        context.put("hasExtraImports", !extraImports.isEmpty());
        context.put("usesUuid", usesUuid);
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* A header read as a string is typed String whatever its format (a uuid, a date), so the value is
         * assignable; a date-time is an OffsetDateTime. */
        return ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS, (kind, declared) -> {
                    switch (kind) {
                        case INTEGER:
                            return ResponseHeaderDialect.Value.of(
                                    declared, ResponseHeaderDialect.Parser.INTEGER, "parseInteger");
                        case LONG:
                            return ResponseHeaderDialect.Value.of(
                                    declared, ResponseHeaderDialect.Parser.LONG, "parseLong");
                        case BOOLEAN:
                            return ResponseHeaderDialect.Value.of(
                                    declared, ResponseHeaderDialect.Parser.BOOLEAN, "parseBoolean");
                        case DATE_TIME:
                            return ResponseHeaderDialect.Value.of(
                                    "OffsetDateTime", ResponseHeaderDialect.Parser.DATE_TIME, "parseDateTime");
                        case NUMBER:
                            if (declared.endsWith("BigDecimal")) {
                                return ResponseHeaderDialect.Value.of(
                                        declared, ResponseHeaderDialect.Parser.DECIMAL, "parseDecimal");
                            }
                            return declared.endsWith("Float")
                                    ? ResponseHeaderDialect.Value.of(
                                            declared, ResponseHeaderDialect.Parser.FLOAT, "parseFloat")
                                    : ResponseHeaderDialect.Value.of(
                                            declared, ResponseHeaderDialect.Parser.DOUBLE, "parseDouble");
                        default:
                            return ResponseHeaderDialect.Value.text("String");
                    }
                })
                .fields((item, list) -> list ? "List<" + item + ">" : item)
                .descriptions(text -> kdocLine(text));
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        final Set<String> extraImports = new java.util.TreeSet<>();
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            for (final Map.Entry<String, String> mapping : importMapping.entrySet()) {
                if (mapping.getValue().startsWith("java.")
                        && typeReferencesName(header.fieldType(), mapping.getKey())) {
                    extraImports.add(mapping.getValue());
                }
            }
        }
        if (headers.usesDateTime()) {
            extraImports.add("java.time.format.DateTimeParseException");
        }
        context.put("package", apiPackage() + ".options");
        context.put("extraImports", new ArrayList<>(extraImports));
        context.put("kotlinHeaderReads", headers.headers().stream()
                .map(header -> headerRead(header) + "\n")
                .collect(Collectors.joining()));
        return super.responseHeadersFiles(op, headers, context);
    }

    /**
     * The argument that reads one declared header into the response headers type.
     *
     * @param header the declared header
     * @return the named argument with its trailing comma, without a trailing line break
     */
    static String headerRead(DecidedResponseHeaders.Header header) {
        final String name = "\"" + header.wireName() + "\"";
        final String start = "                " + header.varName() + " =";
        final String lines = "headers.getAll(" + name + ").takeIf { it.isNotEmpty() }";
        if (header.isSetCookie()) {
            return start + " " + lines + ",";
        }
        final String parser = header.parser();
        if (header.isArray()) {
            return String.join("\n",
                    start,
                    "                    " + lines,
                    "                        ?.flatMap { it.split(',') }",
                    "                        ?.map { " + (parser == null ? "it.trim()"
                            : parser + "(" + name + ", it.trim())") + " },");
        }
        return start + " header(headers, " + name + ")"
                + (parser == null ? "" : "?.let { " + parser + "(" + name + ", it) }") + ",";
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
        for (final Map<String, Object> example : io.github.mridang.codegen.generators.model.DocExamples.named(p.examples)) {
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
     * {@inheritDoc}
     *
     * <p>Replaces each model file's imports with what the types it prints need. Every model is in the one
     * models package, so no model is imported, and Kotlin imports its collection types by default. The
     * template's fixed serialization imports are pruned by ktlint where a file does not use them.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(final Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final Object decided = modelMap.getModel().vendorExtensions.get("decided");
                if (decided instanceof DecidedModel) {
                    modelsMap.setImports(planModelImports((DecidedModel) decided).libraries().stream()
                            .filter(path -> !path.startsWith("kotlin.collections."))
                            .map(path -> Map.of("import", path.replace("{base}", runtimePackage())))
                            .collect(Collectors.toList()));
                    spellModel(modelMap.getModel(), (DecidedModel) decided);
                }
            }
        }
        return result;
    }

    /** How a property is compared in a written {@code equals}, by the comparison its type needs. */
    private static final Map<DecidedModel.Equality.Mode, PresenceSyntax> EQUALS_SYNTAX = Map.of(
            DecidedModel.Equality.Mode.DEFAULT, new PresenceSyntax()
                    .form("text", "*", "    if (%{name} != other.%{name}) return false"),
            DecidedModel.Equality.Mode.VALUE_BASED, new PresenceSyntax().form("text", "*", String.join("\n",
                    "    if (%{name} == null) {",
                    "      if (other.%{name} != null) return false",
                    "    } else if (!%{name}.equals(other.%{name})) {",
                    "      return false",
                    "    }")),
            DecidedModel.Equality.Mode.CONTENT, nullCheckedEquals(
                    "if (!%{name}.contentEquals(other.%{name})) return false"),
            DecidedModel.Equality.Mode.LIST_CONTENT, nullCheckedEquals(
                    "if (%{name}.size != other.%{name}.size) return false",
                    "if (!%{name}.zip(other.%{name}).all { (a, b) -> a.contentEquals(b) }) return false"),
            DecidedModel.Equality.Mode.MAP_CONTENT, new PresenceSyntax()
                    .form("text", "required", String.join("\n",
                            "    if (%{name}.keys != other.%{name}.keys) return false",
                            "    if (!%{name}.all { (k, v) -> v.contentEquals(other.%{name}[k]) }) return false"))
                    .form("text", "nullable", nullChecked(
                            "if (%{name}.keys != other.%{name}!!.keys) return false",
                            "if (!%{name}.all { (k, v) -> v.contentEquals(other.%{name}!![k]) }) return false"))
                    .form("text", "*", nullChecked(
                            "if (%{name}.keys != other.%{name}!!.keys) return false",
                            "if (!%{name}.all { (k, v) -> v.contentEquals(other.%{name}!![k]) }) return false")),
            DecidedModel.Equality.Mode.NUMERIC, nullCheckedEquals(
                    "if (%{name}.compareTo(other.%{name}) != 0) return false"),
            DecidedModel.Equality.Mode.DEEP, new PresenceSyntax()
                    .form("text", "required", "    if (!(%{deepEquals})) return false")
                    .form("text", "*", String.join("\n",
                            "    if (%{name} == null) {",
                            "      if (other.%{name} != null) return false",
                            "    } else if (other.%{name} == null || !(%{deepEquals})) {",
                            "      return false",
                            "    }"))
                    .form("text", "nullable", String.join("\n",
                            "    if (%{name} == null) {",
                            "      if (other.%{name} != null) return false",
                            "    } else if (other.%{name} == null || !(%{deepEquals})) {",
                            "      return false",
                            "    }")));

    /** How a property is hashed in a written {@code hashCode}, by the comparison its type needs. */
    private static final Map<DecidedModel.Equality.Mode, PresenceSyntax> HASH_SYNTAX = Map.of(
            DecidedModel.Equality.Mode.DEFAULT, hashes("%{name}.hashCode()", "(%{name}?.hashCode() ?: 0)"),
            DecidedModel.Equality.Mode.VALUE_BASED, hashes("%{name}.hashCode()", "(%{name}?.hashCode() ?: 0)"),
            DecidedModel.Equality.Mode.CONTENT,
            hashes("%{name}.contentHashCode()", "(%{name}?.contentHashCode() ?: 0)"),
            DecidedModel.Equality.Mode.LIST_CONTENT, hashes(
                    "%{name}.fold(0) { acc, e -> 31 * acc + e.contentHashCode() }",
                    "(%{name}?.fold(0) { acc, e -> 31 * acc + e.contentHashCode() } ?: 0)"),
            // The per-entry hashes are XORed, so the result does not depend on map order.
            DecidedModel.Equality.Mode.MAP_CONTENT, hashes(
                    "%{name}.entries.fold(0) { acc, e -> acc xor (e.key.hashCode() * 31 + e.value.contentHashCode()) }",
                    "(%{name}?.entries?.fold(0) { acc, e -> acc xor (e.key.hashCode() * 31 + e.value.contentHashCode()) } ?: 0)"),
            // stripTrailingZeros makes 1.5 and 1.50 hash alike, matching compareTo in equals.
            DecidedModel.Equality.Mode.NUMERIC, hashes(
                    "%{name}.stripTrailingZeros().hashCode()", "(%{name}?.stripTrailingZeros()?.hashCode() ?: 0)"),
            DecidedModel.Equality.Mode.DEEP, hashes("(%{deepHash})", "(%{name}?.let { %{deepHashIt} } ?: 0)"));

    private static String nullChecked(String... comparisons) {
        final List<String> lines = new ArrayList<>();
        lines.add("    if (%{name} != null) {");
        lines.add("      if (other.%{name} == null) return false");
        for (final String comparison : comparisons) {
            lines.add("      " + comparison);
        }
        lines.add("    } else if (other.%{name} != null) {");
        lines.add("      return false");
        lines.add("    }");
        return String.join("\n", lines);
    }

    private static PresenceSyntax nullCheckedEquals(String... comparisons) {
        final String checked = nullChecked(comparisons);
        return new PresenceSyntax()
                .form("text", "required", "    " + String.join("\n    ", comparisons))
                .form("text", "nullable", checked)
                .form("text", "*", checked);
    }

    private static PresenceSyntax hashes(String present, String mayBeNull) {
        final String line = "    result = 31 * result + ";
        return new PresenceSyntax()
                .form("text", "required", line + present)
                .form("text", "nullable", line + mayBeNull)
                .form("text", "*", line + mayBeNull);
    }

    /**
     * The statement that compares one property in the written {@code equals} of a model.
     *
     * @param field the decided property
     * @return the lines, without a trailing line break
     */
    static String equalsStatement(DecidedModel.Field field) {
        return writeEquality(EQUALS_SYNTAX, field);
    }

    /**
     * The statement that folds one property into the written {@code hashCode} of a model.
     *
     * @param field the decided property
     * @return the line, without a trailing line break
     */
    static String hashStatement(DecidedModel.Field field) {
        return writeEquality(HASH_SYNTAX, field);
    }

    private static String writeEquality(
            Map<DecidedModel.Equality.Mode, PresenceSyntax> syntax, DecidedModel.Field field) {
        final DecidedModel.Equality equality = field.equality();
        final Map<String, Object> values = Map.of(
                "name", field.name(),
                "deepEquals", equality.deepEquals(),
                "deepHash", equality.deepHash(),
                "deepHashIt", equality.deepHashIt());
        return Objects.requireNonNull(Objects.requireNonNull(syntax.get(equality.mode()))
                .write(field.required(), field.nullable(), false, values::get)
                .get("text"));
    }

    /**
     * Gives the model and each of its properties the Kotlin texts its template prints where the
     * text depends on a decision.
     *
     * @param model the model
     * @param view the decided view of the model
     */
    private static void spellModel(CodegenModel model, DecidedModel view) {
        for (final CodegenProperty property : model.allVars) {
            final Object decided = property.vendorExtensions.get("decided");
            if (decided instanceof DecidedModel.Field) {
                final DecidedModel.Field field = (DecidedModel.Field) decided;
                property.vendorExtensions.put("kotlinEquals", equalsStatement(field));
                property.vendorExtensions.put("kotlinHash", hashStatement(field));
                property.vendorExtensions.put("kotlinWritesNullLine", writesNullLine(field));
                property.vendorExtensions.put("kotlinModifier", field.inherited() ? "override " : "");
                property.vendorExtensions.put("kotlinInitializer", initializer(field));
                property.vendorExtensions.put("kotlinToStringValue", toStringValue(field));
            }
        }
        model.vendorExtensions.put("kotlinSerializerArgument",
                view.positional() ? "(with = " + model.classname + ".Serializer::class)" : "");
        final boolean bytes = view.additionalShape() != null && view.additionalShape().bytes();
        model.vendorExtensions.put("kotlinAdditionalValueType",
                view.typedAdditionalProperties() ? view.additionalPropertiesType() : "@Contextual Any?");
        model.vendorExtensions.put("kotlinAdditionalEquals", bytes ? BYTES_ADDITIONAL_EQUALS : ADDITIONAL_EQUALS);
        model.vendorExtensions.put("kotlinAdditionalHash", bytes
                ? "    result = 31 * result + additionalProperties.entries.sumOf "
                        + "{ (k, v) -> k.hashCode() xor v.contentHashCode() }"
                : "    result = 31 * result + additionalProperties.hashCode()");
        final String fallback = view.discriminatorDefault();
        model.vendorExtensions.put("kotlinMissingDiscriminator",
                missingDiscriminator(model.classname, view.discriminator(), fallback));
        model.vendorExtensions.put("kotlinUnknownDiscriminator", unknownDiscriminator(model.classname, fallback));
    }

    private static final String ADDITIONAL_EQUALS =
            "    if (additionalProperties != other.additionalProperties) return false";

    private static final String BYTES_ADDITIONAL_EQUALS = String.join("\n",
            "    // ByteArray values compare by content, not by reference.",
            "    if (additionalProperties.keys != other.additionalProperties.keys) return false",
            "    if (!additionalProperties.all { (k, v) -> v.contentEquals(other.additionalProperties[k]) }) return false");

    /**
     * The annotation line that makes a null of the property written, with its line break. A required
     * property needs it only when it has a default, which makes it optional to the serializer.
     *
     * @param field the decided property
     * @return the line, or nothing
     */
    static String writesNullLine(DecidedModel.Field field) {
        final boolean omissible = !field.required() || field.defaultText() != null;
        return field.writesNull() && omissible
                ? "  " + field.annotations().get("writesNull") + "\n" : "";
    }

    /**
     * What follows the type of a property's constructor parameter.
     *
     * @param field the decided property
     * @return the default, null for an optional property without one, or nothing
     */
    static String initializer(DecidedModel.Field field) {
        final String text = field.defaultText();
        if (text != null) {
            return " = " + text;
        }
        return field.required() ? "" : " = null";
    }

    /**
     * The expression that prints a property in the written {@code toString}.
     *
     * @param field the decided property
     * @return the expression
     */
    static String toStringValue(DecidedModel.Field field) {
        return field.redacted() ? "\"***\"" : "renderForToString(" + field.name() + ")";
    }

    /**
     * What a discriminated serializer does with a payload that has no discriminator property.
     *
     * @param classname the type that is decoded
     * @param discriminator the wire name of the discriminator property
     * @param fallback the default variant, or null when the schema maps none
     * @return the right-hand side of the elvis operator, on its own lines
     */
    static String missingDiscriminator(
            String classname, @Nullable String discriminator, @Nullable String fallback) {
        if (fallback != null) {
            return "          ?: \"\"";
        }
        return String.join("\n",
                "          ?: throw kotlinx.serialization.SerializationException(",
                "            \"" + classname + " is missing the '" + discriminator + "' discriminator property\")");
    }

    /**
     * The branch a discriminated serializer takes for a discriminator value it does not list.
     *
     * @param classname the type that is decoded
     * @param fallback the default variant, or null when the schema maps none
     * @return the {@code else} branch, on its own lines
     */
    static String unknownDiscriminator(String classname, @Nullable String fallback) {
        if (fallback != null) {
            return String.join("\n",
                    "        // defaultMapping (D187): a missing or unlisted value is the default variant.",
                    "        else -> jsonDecoder.json.decodeFromJsonElement(" + fallback + ".serializer(), obj)");
        }
        return String.join("\n",
                "        else -> throw kotlinx.serialization.SerializationException(",
                "          \"Unknown " + classname + " discriminator value: '$discriminator'\")");
    }

    @Override
    protected String runtimePackage() {
        return invokerPackage;
    }

    /**
     * Gives every parameter of the operation the two expressions that read it from the options
     * object: the one that tests it for null and the one that uses its value. An options object
     * that may be absent is read through {@code ?.} and, once tested, through {@code !!.}.
     *
     * @param op the operation, after its decorators were populated
     */
    static void spellOptionReads(CodegenOperation op) {
        final Object decorators = op.vendorExtensions.get("op");
        final boolean required = decorators instanceof Map
                && Boolean.TRUE.equals(((Map<?, ?>) decorators).get("optionsParamRequired"));
        for (final List<CodegenParameter> params : List.of(
                op.allParams, op.queryParams, op.headerParams, op.cookieParams)) {
            for (final CodegenParameter param : params) {
                param.vendorExtensions.put("optionProbe", "options" + (required ? "." : "?.") + param.paramName);
                param.vendorExtensions.put("optionRead", "options" + (required ? "." : "!!.") + param.paramName);
            }
        }
    }

    /**
     * Gives the operation and each of its parameters the statements the request prelude prints:
     * the check of a required value and the lines that write the value into the path, the query,
     * the headers, the cookies or the form body.
     *
     * @param op the operation, after its parameters carry their decisions and option reads
     * @param classname the API class the operation is declared in
     */
    static void spellRequest(CodegenOperation op, String classname) {
        final String call = classname + "." + op.operationId;
        final Object view = op.vendorExtensions.get("decidedCall");
        final boolean passed = view instanceof DecidedCall
                && truthy(((DecidedCall) view).callHasOptions())
                && truthy(((DecidedCall) view).callOptionsRequired());
        op.vendorExtensions.put("kotlinOptionsAccess", passed ? "." : "?.");
        op.vendorExtensions.put("kotlinPathStart",
                op.pathParams.isEmpty() ? " = \"" + op.path + "\"" : " =\n                \"" + op.path + "\"");
        final StringBuilder checks = new StringBuilder();
        for (final CodegenParameter param : op.pathParams) {
            if (param.required) {
                checks.append(requiredCheck(decisions(param), param.paramName, "", call));
            }
            param.vendorExtensions.put("kotlinPathValue", pathValue(decisions(param), param));
        }
        if (op.bodyParam != null && op.bodyParam.required) {
            checks.append(presenceCheck(op.bodyParam.paramName, "", call));
        }
        op.queryParams.forEach(param -> checks.append(queryRequiredCheck(decisions(param), param, call)));
        Stream.of(op.headerParams, op.formParams, op.cookieParams)
                .flatMap(List::stream)
                .filter(param -> param.required)
                .forEach(param -> checks.append(requiredCheck(decisions(param), param.paramName, "options.", call)));
        op.vendorExtensions.put("kotlinRequiredChecks", checks.toString());
        for (final CodegenParameter param : op.queryParams) {
            param.vendorExtensions.put("kotlinWrite", queryWrite(decisions(param), param));
        }
        for (final CodegenParameter param : op.headerParams) {
            param.vendorExtensions.put("kotlinWrite", guarded(param, "            headerParams[\"" + wire(param)
                    + "\"] = " + serialized(decisions(param), param, "header") + " as String"));
        }
        for (final CodegenParameter param : op.cookieParams) {
            param.vendorExtensions.put("kotlinWrite", cookieWrite(decisions(param), param));
        }
        for (final CodegenParameter param : op.formParams) {
            param.vendorExtensions.put("kotlinWrite", formWrite(decisions(param), param));
        }
    }

    /**
     * Gives the operation the texts its method, its documentation and its invocation print where
     * the text depends on a decision about the operation.
     *
     * @param op the operation, after its decorators were populated
     * @param classname the API class the operation is declared in
     * @param sseTerminator the data of the event that ends a stream, empty when there is none
     */
    static void spellCall(CodegenOperation op, String classname, String sseTerminator) {
        final Object found = op.vendorExtensions.get("decidedCall");
        if (!(found instanceof DecidedCall)) {
            return;
        }
        final DecidedCall call = (DecidedCall) found;
        final Object decorators = op.vendorExtensions.get("op");
        final Map<?, ?> view = decorators instanceof Map ? (Map<?, ?>) decorators : Map.of();
        final Map<String, Object> out = op.vendorExtensions;
        final boolean selects = call.callSelectsContentType();
        out.put("kotlinContentTypeParam", selects ? ", requestContentType: String?" : "");
        out.put("kotlinContentTypeDefault", selects ? ", requestContentType: String? = null" : "");
        out.put("kotlinContentTypeArg", selects ? ", requestContentType" : "");
        out.put("kotlinContentTypeNamed", selects ? ", requestContentType = requestContentType" : "");
        out.put("kotlinContentTypeLine", selects ? "\n            requestContentType," : "");
        out.put("kotlinContentTypeDoc", selects
                ? "     * @param requestContentType one of the declared request content-types; when null the first "
                        + "declared type is used (defaults to the first declared content-type)\n"
                : "");
        out.put("kotlinContentType",
                selects ? "effectiveRequestContentType" : "\"" + view.get("effectiveConsumes") + "\"");
        out.put("kotlinOptionsDoc", call.callHasOptions()
                ? "     * @param options options for query, header, form, cookie parameters and the per-call timeout, "
                        + "headers, maxRetries and rawQuery"
                : "     * @param options the per-call timeout, headers, maxRetries and rawQuery");
        out.put("kotlinDeprecatedDoc", op.isDeprecated ? "     * @deprecated This operation is deprecated.\n" : "");
        out.put("kotlinDeprecated", op.isDeprecated ? "    @Deprecated(\"This operation is deprecated.\")\n" : "");
        out.put("kotlinBodyArgument", bodyArgument(op));
        out.put("kotlinAuthenticator", authenticator(call));
        out.put("kotlinStreamInvoker", call.callStreamsSse() ? "invokeApiForSse" : "invokeApiForJsonLines");
        out.put("kotlinStreamDecoder", call.callStreamTyped()
                ? "{ objectSerializer.deserialize<" + view.get("streamItem") + ">(it) }" : "null");
        if (call.callStreamsSse()) {
            out.put("kotlinStreamFraming", "                terminator = "
                    + (sseTerminator.isEmpty() ? "null" : "\"" + sseTerminator + "\"") + ",\n");
        } else {
            out.put("kotlinStreamFraming",
                    call.callStreamRecordSeparated() ? "                recordSeparated = true,\n" : "");
        }
        final boolean returns = call.callReturns();
        out.put("kotlinReturnKeyword", returns ? "return " : "");
        out.put("kotlinReturnDoc", returns ? "     * @return " + op.returnType + "\n" : "");
        out.put("kotlinUnwrap", returns ? String.join("\n",
                "",
                "        ).let { result ->",
                "            result.data ?: throw ApiException(",
                "                result.statusCode,",
                "                \"Expected a response body for " + op.operationId + " but received none\",",
                "                result.headers,",
                "                result.rawBody,",
                "            )",
                "        }") : "\n        )");
        if (call.callStreamsBinary()) {
            out.put("kotlinInvoker", "invokeApiForStream");
            out.put("kotlinCallName", "");
        } else {
            out.put("kotlinInvoker", returns
                    ? "invokeApiForResult<\n            " + op.returnType + ",\n        >" : "invokeApiForResult<Unit>");
            out.put("kotlinCallName", "                \"" + classname + "." + op.operationId + "\",\n");
        }
        // Inside a loop over the servers, vendorExtensions is the server's own map.
        for (final CodegenServer server : op.servers) {
            for (final String key : SERVER_SCOPED) {
                server.vendorExtensions.put(key, out.get(key));
            }
        }
    }

    private static final List<String> SERVER_SCOPED =
            List.of("kotlinContentTypeDefault", "kotlinContentTypeNamed", "kotlinReturnKeyword");

    private static String bodyArgument(CodegenOperation op) {
        if (op.getHasFormParams()) {
            return "formBody";
        }
        return op.bodyParam == null ? "null" : op.bodyParam.paramName;
    }

    private static String authenticator(DecidedCall call) {
        if (!call.callNamesSchemes()) {
            return call.callAnonymous() ? "NoAuth" : "null";
        }
        if (!call.callCombinesSchemes()) {
            return "schemeAuthenticator(" + schemeList(call.callSchemeOrder()) + ")";
        }
        final Object alternatives = call.callSecurityAlternatives();
        final List<?> requirements = alternatives instanceof List ? (List<?>) alternatives : List.of();
        return "requirementAuthenticator(" + requirements.stream()
                .map(requirement -> "arrayOf(" + schemeList(((Map<?, ?>) requirement).get("schemeIds")) + ")")
                .collect(Collectors.joining(", ")) + ")";
    }

    private static String schemeList(@Nullable Object schemes) {
        if (!(schemes instanceof List)) {
            return "";
        }
        return ((List<?>) schemes).stream()
                .map(scheme -> "\"" + escapeKotlinString(String.valueOf(((Map<?, ?>) scheme).get("schemeId"))) + "\"")
                .collect(Collectors.joining(", "));
    }

    private static DecidedParameter decisions(CodegenParameter param) {
        return (DecidedParameter) Objects.requireNonNull(param.vendorExtensions.get("decided"));
    }

    private static boolean truthy(@Nullable Object value) {
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    private static String wire(CodegenParameter param) {
        return String.valueOf(param.vendorExtensions.get("wireLiteral"));
    }

    private static String missing(String name, String call) {
        return "            \"Missing the required parameter '" + name + "' when calling " + call + "\"\n        }\n";
    }

    private static String presenceCheck(String name, String owner, String call) {
        return "        requireNotNull(" + owner + name + ") {\n" + missing(name, call);
    }

    private static String requiredCheck(DecidedParameter decided, String name, String owner, String call) {
        final String present = presenceCheck(name, owner, call);
        return decided.stringTyped()
                ? present + "        require(" + owner + name + ".isNotEmpty()) {\n" + missing(name, call)
                : present;
    }

    private static String queryRequiredCheck(DecidedParameter decided, CodegenParameter param, String call) {
        if (!param.required) {
            return "";
        }
        if (!decided.queryRequiredNullable()) {
            return requiredCheck(decided, param.paramName, "options.", call);
        }
        return decided.stringTyped()
                ? "        require(options." + param.paramName + "?.isNotEmpty() != false) {\n"
                        + "            \"Missing the required parameter '" + param.paramName + "' when calling " + call
                        + "\"\n        }\n"
                : "";
    }

    private static String serialized(DecidedParameter decided, CodegenParameter param, String location) {
        final Object read = param.vendorExtensions.get("optionRead");
        return decided.queryContent()
                ? "ValueSerializer.serializeContent(\"" + wire(param) + "\", " + read + ", \"" + location + "\")"
                : "ValueSerializer.serializeStyled(\"" + wire(param) + "\", " + read + ", \"" + location + "\", \""
                        + param.dataType + "\", null, \"" + param.style + "\", " + param.isExplode + ")";
    }

    private static String pathValue(DecidedParameter decided, CodegenParameter param) {
        final String value = decided.queryContent()
                ? "ValueSerializer.serializeContent(\"" + wire(param) + "\", " + param.paramName
                        + ", \"path\") as String"
                : "ValueSerializer.serializeStyled(\"" + wire(param) + "\", " + param.paramName + ", \"path\", \""
                        + param.dataType + "\", null, \"" + param.style + "\", " + param.isExplode + ") as String";
        return decided.pathAllowReserved() ? "ValueSerializer.allowReservedInPath(" + value + ")" : value;
    }

    /** The lines that write an optional value only when the caller set it, and a required one always. */
    private static String guarded(CodegenParameter param, String statement) {
        return param.required ? statement
                : "        if (" + param.vendorExtensions.get("optionProbe") + " != null) {\n" + statement
                        + "\n        }";
    }

    private static String queryWrite(DecidedParameter decided, CodegenParameter param) {
        final String wire = wire(param);
        final String joining = truthy(decided.valueCollectionFormat())
                ? "\"" + param.collectionFormat + "\"" : "null";
        final String styling = ", \"query\", \"" + param.dataType + "\", " + joining + ", \"" + param.style + "\", "
                + param.isExplode + ")";
        final String reserved = ", " + decided.allowReserved() + ")";
        final String name = param.paramName;
        switch (decided.query()) {
            case DEEP_OBJECT:
                return guarded(param, "            queryParams.putAll(ValueSerializer.serializeDeepObject(\"" + wire
                        + "\", " + param.vendorExtensions.get("optionRead") + "))");
            case CONTENT:
                return guarded(param, "            queryParams[\"" + wire + "\"] = objectSerializer.serialize("
                        + param.vendorExtensions.get("optionRead") + ")");
            case REQUIRED_NULLABLE:
                return String.join("\n",
                        "        val " + name + "Value = options." + name,
                        "        if (" + name + "Value == null) {",
                        "            queryParams[\"" + wire + "\"] = \"\"",
                        "        } else {",
                        "            ValueSerializer.putQuery(queryParams, \"" + wire
                                + "\", ValueSerializer.serializeStyled(\"" + wire + "\", " + name + "Value" + styling
                                + reserved,
                        "        }");
            case STYLED_ALLOW_EMPTY:
                return String.join("\n",
                        "        if (options != null) {",
                        "            val " + name + "Styled = ValueSerializer.serializeStyled(\"" + wire + "\", options."
                                + name + styling,
                        "            ValueSerializer.putQuery(queryParams, \"" + wire + "\", " + name + "Styled" + reserved,
                        "        }");
            default:
                return guarded(param, "            ValueSerializer.putQuery(queryParams, \"" + wire
                        + "\", ValueSerializer.serializeStyled(\"" + wire + "\", "
                        + param.vendorExtensions.get("optionRead") + styling + reserved);
        }
    }

    private static String cookieWrite(DecidedParameter decided, CodegenParameter param) {
        final String open = param.required ? "        run {"
                : "        if (" + param.vendorExtensions.get("optionProbe") + " != null) {";
        final String name = param.paramName;
        if (decided.cookieStyle()) {
            return String.join("\n",
                    open,
                    "            val " + name + "Pairs = ValueSerializer.cookiePairs(\"" + wire(param) + "\", "
                            + param.vendorExtensions.get("optionRead") + ", " + param.isExplode + ")",
                    "            if (" + name + "Pairs.isNotEmpty()) {",
                    "                cookieParts.add(" + name + "Pairs)",
                    "            }",
                    "        }");
        }
        return String.join("\n",
                open,
                "            // RFC 6265 — validate the assembled cookie name/value before it is",
                "            // joined into the Cookie header, exactly as the auth-cookie path in",
                "            // BaseApi does. A CR/LF or other control character in the serialized",
                "            // value must fail closed here to prevent request-header injection,",
                "            // rather than being interpolated raw into the Cookie header.",
                "            val cookieName = \"" + wire(param) + "\"",
                "            val cookieValue = " + serialized(decided, param, "cookie") + " as String",
                "            require(isValidCookieName(cookieName)) {",
                "                \"Cookie name '$cookieName' contains characters forbidden by RFC 6265\"",
                "            }",
                "            require(isValidCookieValue(cookieValue)) {",
                "                \"Cookie value for '$cookieName' contains characters outside the RFC 6265 cookie-octet set; "
                        + "percent-encode the value before passing it\"",
                "            }",
                "            cookieParts.add(\"$cookieName=$cookieValue\")",
                "        }");
    }

    private static String formWrite(DecidedParameter decided, CodegenParameter param) {
        final boolean nullableOptions = truthy(decided.valueOptionsNullable());
        final String indent = param.required ? "        " : "            ";
        final String owner = param.required || !nullableOptions ? "options." : "options!!.";
        final String value = owner + param.paramName;
        final String wire = wire(param);
        final boolean reserved = truthy(decided.valueFormAllowReserved());
        final String statement;
        if (truthy(decided.valueFormStyled())) {
            statement = indent + "ValueSerializer.putQuery(formBody, \"" + wire
                    + "\", ValueSerializer.serializeStyled(\"" + wire + "\", " + value + ", \"query\", \""
                    + param.dataType + "\", null, \"" + param.style + "\", " + param.isExplode + "), " + reserved + ")";
        } else if (truthy(decided.valuePartEncoded())) {
            statement = String.join("\n",
                    indent + "formBody[\"" + wire + "\"] =",
                    indent + "    ValueSerializer.encodedPart(",
                    indent + "        " + value + ",",
                    indent + "        " + partContentType(decided.valuePartContentType()) + ",",
                    indent + "        linkedMapOf(" + partHeaders(decided.valuePartHeaders()) + "),",
                    indent + "    )");
        } else {
            statement = indent + "formBody[\"" + wire + "\"] = "
                    + (reserved ? "ValueSerializer.maybeAllowReserved(" + value + ", true)" : value);
        }
        return param.required ? statement
                : "        if (options" + (nullableOptions ? "?" : "") + "." + param.paramName + " != null) {\n"
                        + statement + "\n        }";
    }

    private static String partContentType(@Nullable Object contentType) {
        return truthy(contentType) ? "\"" + escapeKotlinString(String.valueOf(contentType)) + "\"" : "null";
    }

    private static String partHeaders(@Nullable Object headers) {
        if (!(headers instanceof List)) {
            return "";
        }
        return ((List<?>) headers).stream()
                .map(header -> (Map<?, ?>) header)
                .map(header -> "\"" + escapeKotlinString(String.valueOf(header.get("name"))) + "\" to \""
                        + escapeKotlinString(String.valueOf(header.get("value"))) + "\"")
                .collect(Collectors.joining(", "));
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
                DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource");
                MultipartFileParts.retype(op, MultipartFileParts.Rule.FORM_FILE_OR_BINARY, "BodySource", "List<BodySource>", "BodySource");
            }
        }
        final OperationsMap result = super.postProcessOperationsWithModels(objs, allModels);
        boolean anyBodySource = false;
        final List<Map<String, String>> imports = importsOf(result);
        boolean anyBinaryStream = false;
        boolean anySseStream = false;
        boolean anyJsonLinesStream = false;
        if (result.getOperations() != null) {
            for (final CodegenOperation op : result.getOperations().getOperation()) {
                if (op.vendorExtensions == null) {
                    continue;
                }
                printStreamReturn(op, decidedOperation(op).stream());
                spellOptionReads(op);
                spellRequest(op, result.getOperations().getClassname());
                spellCall(op, result.getOperations().getClassname(),
                        String.valueOf(additionalProperties.getOrDefault("sseTerminator", "")));
                addPagedItemImport(op, imports);
                anyBodySource |= op.bodyParam != null && "BodySource".equals(op.bodyParam.dataType);
                anyBodySource |= usesMultipartFile(op);
                anyBinaryStream |= "ByteStream".equals(op.returnType);
                anySseStream |= "SseStream".equals(op.returnBaseType);
                anyJsonLinesStream |= "JsonLinesStream".equals(op.returnBaseType);
            }
        }
        if (result.getOperations() != null) {
            /* The template imports BodySource and the collection types are imported by default. */
            putSignatureImports(result, result.getOperations().getOperation(),
                    path -> !path.startsWith(invokerPackage + ".") && !path.startsWith("kotlin.collections."));
        }
        result.put("hasBodySource", anyBodySource);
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

    /** A paged operation returns a paginator of its items and cursor. */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        view.put("paginatorType", "Paginator<" + paged.itemType() + ", "
                + (paged.urlPaged() ? "Unit" : paged.cursorType()) + ">");
    }

    /**
     * Imports the model of the items of a paged operation when the API class does not already import it: the
     * paginator type is the only place that names it.
     */
    void addPagedItemImport(final CodegenOperation op, final List<Map<String, String>> imports) {
        final DecidedPagination paged = pagedBy(op);
        final String model = paged == null ? null : paged.itemModel();
        if (model == null) {
            return;
        }
        final String name = modelPackage() + "." + model;
        for (final Map<String, String> entry : imports) {
            if (name.equals(entry.get("import"))) {
                return;
            }
        }
        final Map<String, String> entry = new HashMap<>();
        entry.put("import", name);
        entry.put("classname", model);
        imports.add(entry);
    }

    /** Whether an operation takes a {@code BodySource} as its raw body or as a multipart file part. */
    private static boolean usesMultipartFile(final CodegenOperation op) {
        if (!op.isMultipart || op.formParams == null) {
            return false;
        }
        return op.formParams.stream().anyMatch(p -> p.dataType != null && p.dataType.contains("BodySource"));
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

    /** {@inheritDoc} */
    @Override
    protected void completeSuccessResponses(final Map<String, Object> decorators) {
        final Object variants = decorators.get("successVariants");
        if (!(variants instanceof List)) {
            return;
        }
        for (final Object value : (List<?>) variants) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> variant = (Map<String, Object>) value;
            /* The models a container member names are imported with the operation's models. */
            variant.put("importLine", Boolean.TRUE.equals(variant.get("isModel"))
                    ? "import " + modelPackage() + "." + variant.get("returnType")
                    : "");
        }
    }

    @Override
    protected String serverEnumValuesLiteral(List<String> values) {
        if (values.isEmpty()) {
            return "emptyList()";
        }
        return values.stream()
                .map(value -> modelDescriptor().stringLiteral(value))
                .collect(Collectors.joining(", ", "listOf(", ")"));
    }

    @Override
    protected String serverEnumValueSuffix() {
        return ".value";
    }
}

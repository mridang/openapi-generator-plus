package io.github.mridang.codegen;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import com.google.common.base.Splitter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.openapitools.codegen.config.CodegenConfigurator;
import org.openapitools.codegen.config.CodegenConfiguratorUtils;

/**
 * The arguments of a {@code generate} command that names more than one language, read into what a run needs. The
 * flags are those of the stock {@code generate} command, with two changes: {@code -g} is a comma list of languages,
 * and then {@code -o} is the parent folder, each language writing to {@code <o>/<language>}. One flag is not in the
 * stock command: {@code --allowed-ref-origins} (D980). A configuration file given as {@code -c <language>=<file>} belongs to that language alone; {@code -c <file>} belongs to all.
 *
 * <p>Whether the stock command should run instead is decided here too: for any other command, for a generator that
 * is not ours, and, for one language, for a flag this table does not know.
 */
public final class GenerateArguments {

    /** What {@code Main} does with the arguments. */
    public enum Kind {
        /** Pass the arguments, unchanged, to the stock command line. */
        DELEGATE,
        /** Generate the languages in this run. */
        GENERATE,
        /** Refuse the arguments; {@link #message()} says why. */
        ERROR
    }

    private static final Map<String, Flag> FLAGS = new LinkedHashMap<>();

    static {
        value("generator-name", "g", (p, v) -> p.generator = v);
        value("input-spec", "i", (p, v) -> p.spec = v);
        value("output", "o", (p, v) -> p.output = v);
        value("config", "c", (p, v) -> p.configs.add(v));
        value("template-dir", "t", configure(c -> { }, (c, v) -> c.setTemplateDir(v)));
        value("engine", "e", configure(c -> { }, (c, v) -> c.setTemplatingEngineName(v)));
        value("library", "l", configure(c -> { }, (c, v) -> c.setLibrary(v)));
        value("auth", "a", GenerateArguments::authorise);
        value("api-name-suffix", null, configure(c -> { }, (c, v) -> c.setApiNameSuffix(v)));
        value("api-package", null, configure(c -> { }, (c, v) -> c.setApiPackage(v)));
        value("artifact-id", null, configure(c -> { }, (c, v) -> c.setArtifactId(v)));
        value("artifact-version", null, configure(c -> { }, (c, v) -> c.setArtifactVersion(v)));
        value("git-host", null, configure(c -> { }, (c, v) -> c.setGitHost(v)));
        value("git-repo-id", null, configure(c -> { }, (c, v) -> c.setGitRepoId(v)));
        value("git-user-id", null, configure(c -> { }, (c, v) -> c.setGitUserId(v)));
        value("group-id", null, configure(c -> { }, (c, v) -> c.setGroupId(v)));
        value("http-user-agent", null, configure(c -> { }, (c, v) -> c.setHttpUserAgent(v)));
        value("ignore-file-override", null, configure(c -> { }, (c, v) -> c.setIgnoreFileOverride(v)));
        value("invoker-package", null, configure(c -> { }, (c, v) -> c.setInvokerPackage(v)));
        value("model-name-prefix", null, configure(c -> { }, (c, v) -> c.setModelNamePrefix(v)));
        value("model-name-suffix", null, configure(c -> { }, (c, v) -> c.setModelNameSuffix(v)));
        value("model-package", null, configure(c -> { }, (c, v) -> c.setModelPackage(v)));
        value("package-name", null, configure(c -> { }, (c, v) -> c.setPackageName(v)));
        value("release-note", null, configure(c -> { }, (c, v) -> c.setReleaseNote(v)));
        value("strict-spec", null, configure(c -> { }, (c, v) -> c.setStrictSpecBehavior(Boolean.parseBoolean(v))));
        kvp("additional-properties", "p", CodegenConfiguratorUtils::applyAdditionalPropertiesKvpList);
        kvp("global-property", "D", CodegenConfiguratorUtils::applyGlobalPropertiesKvpList);
        kvp("type-mappings", null, CodegenConfiguratorUtils::applyTypeMappingsKvpList);
        kvp("import-mappings", null, CodegenConfiguratorUtils::applyImportMappingsKvpList);
        kvp("schema-mappings", null, CodegenConfiguratorUtils::applySchemaMappingsKvpList);
        kvp("instantiation-types", null, CodegenConfiguratorUtils::applyInstantiationTypesKvpList);
        kvp("reserved-words-mappings", null, CodegenConfiguratorUtils::applyReservedWordsMappingsKvpList);
        kvp("server-variables", null, CodegenConfiguratorUtils::applyServerVariablesKvpList);
        kvp("name-mappings", null, CodegenConfiguratorUtils::applyNameMappingsKvpList);
        kvp("parameter-name-mappings", null, CodegenConfiguratorUtils::applyParameterNameMappingsKvpList);
        kvp("model-name-mappings", null, CodegenConfiguratorUtils::applyModelNameMappingsKvpList);
        kvp("enum-name-mappings", null, CodegenConfiguratorUtils::applyEnumNameMappingsKvpList);
        kvp("operation-id-name-mappings", null, CodegenConfiguratorUtils::applyOperationIdNameMappingsKvpList);
        kvp("openapi-normalizer", null, CodegenConfiguratorUtils::applyOpenapiNormalizerKvpList);
        kvp("inline-schema-name-mappings", null, CodegenConfiguratorUtils::applyInlineSchemaNameMappingsKvpList);
        kvp("inline-schema-options", null, CodegenConfiguratorUtils::applyInlineSchemaOptionsKvpList);
        kvp("language-specific-primitives", null, CodegenConfiguratorUtils::applyLanguageSpecificPrimitivesCsvList);
        kvp("openapi-generator-ignore-list", null, CodegenConfiguratorUtils::applyOpenapiGeneratorIgnoreListCsvList);
        value("allowed-ref-origins", null, (p, v) -> p.options.allowedRefOrigins(v));
        flag("skip-overwrite", "s", configure(c -> c.setSkipOverwrite(true), (c, v) -> { }));
        flag("skip-validate-spec", null, (p, v) -> p.options.validateSpec(false));
        flag("dry-run", null, (p, v) -> p.options.dryRun(true));
        flag("verbose", "v", configure(c -> c.setVerbose(true), (c, v) -> { }));
        flag("log-to-stderr", null, configure(c -> c.setLogToStderr(true), (c, v) -> { }));
        flag("generate-alias-as-model", null, configure(c -> c.setGenerateAliasAsModel(true), (c, v) -> { }));
        flag("enable-post-process-file", null, configure(c -> c.setEnablePostProcessFile(true), (c, v) -> { }));
        flag("minimal-update", null, configure(c -> c.setEnableMinimalUpdate(true), (c, v) -> { }));
        flag("remove-operation-id-prefix", null, configure(c -> c.setRemoveOperationIdPrefix(true), (c, v) -> { }));
        flag("skip-operation-example", null, configure(c -> c.setSkipOperationExample(true), (c, v) -> { }));
    }

    private final Kind kind;

    private final String message;

    private final List<String> languages;

    private final List<GenerationRun.Job> jobs;

    private final GenerationRun.Options options;

    @Nullable private final String spec;

    private GenerateArguments(Kind kind, String message, @Nullable String spec, List<String> languages,
            List<GenerationRun.Job> jobs, GenerationRun.Options options) {
        this.kind = kind;
        this.message = message;
        this.spec = spec;
        this.languages = languages;
        this.jobs = jobs;
        this.options = options;
    }

    /**
     * What to do with the arguments.
     *
     * @return the kind
     */
    public Kind kind() {
        return kind;
    }

    /**
     * Why the arguments were refused, or why the stock command runs.
     *
     * @return the reason
     */
    public String message() {
        return message;
    }

    /**
     * The languages in the order they were named.
     *
     * @return the names as written after {@code -g}
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "The list is built unmodifiable in the constructor")
    public List<String> languages() {
        return languages;
    }

    /**
     * The languages as jobs.
     *
     * @return the jobs, in the order of {@link #languages()}
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "The list is built unmodifiable in the constructor")
    public List<GenerationRun.Job> jobs() {
        return jobs;
    }

    /**
     * What the languages have in common.
     *
     * @return the options
     */
    public GenerationRun.Options options() {
        return options;
    }

    /**
     * The document to read.
     *
     * @return the path or URL given as {@code -i}; null unless the kind is generate
     */
    @Nullable public String spec() {
        return spec;
    }

    /**
     * The long names of the flags this table reads, without the leading dashes.
     *
     * @return the names
     */
    public static Set<String> knownFlags() {
        final Set<String> names = new TreeSet<>();
        for (String key : FLAGS.keySet()) {
            if (key.startsWith("--")) {
                names.add(key.substring(2));
            }
        }
        return Collections.unmodifiableSet(names);
    }

    /**
     * Reads the arguments of a program run.
     *
     * @param args the arguments after the program name
     * @param ours maps a language name to the name of the generator of this project that serves it, or nothing when
     *     the name is not one of ours
     * @return what to do
     */
    public static GenerateArguments parse(String[] args, Function<String, Optional<String>> ours) {
        if (args.length == 0 || !"generate".equals(args[0])) {
            return delegate("the command is not generate");
        }
        final Parsed parsed = new Parsed();
        final List<String> unknown = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            final String token = args[i];
            String name = token;
            String inline = null;
            if (token.startsWith("--") && token.indexOf('=') > 0) {
                name = token.substring(0, token.indexOf('='));
                inline = token.substring(token.indexOf('=') + 1);
            }
            final Flag flag = token.startsWith("-") ? FLAGS.get(name) : null;
            if (flag == null) {
                unknown.add(token);
                continue;
            }
            if (flag.takesValue) {
                final String value = inline != null ? inline : i + 1 < args.length ? args[++i] : null;
                if (value == null) {
                    return error("the flag " + name + " needs a value");
                }
                try {
                    flag.apply.accept(parsed, value);
                } catch (IllegalArgumentException e) {
                    return error(String.valueOf(e.getMessage()));
                }
            } else {
                flag.apply.accept(parsed, "");
            }
        }
        final String generator = parsed.generator;
        if (generator == null || generator.isBlank()) {
            return delegate("no generator is named");
        }
        final List<String> names = new ArrayList<>();
        for (String name : Splitter.on(',').omitEmptyStrings().trimResults().split(generator)) {
            names.add(name);
        }
        final boolean many = names.size() > 1;
        final Map<String, String> generators = new LinkedHashMap<>();
        for (String name : names) {
            final Optional<String> found = ours.apply(name);
            if (found.isEmpty()) {
                return many ? error(name + " is not a generator of this project") : delegate(name + " is not ours");
            }
            if (generators.put(name, found.get()) != null) {
                return error("the language " + name + " is named twice");
            }
        }
        if (!unknown.isEmpty()) {
            return many ? error("the flag " + unknown.get(0) + " is not known to a run of several languages")
                    : delegate("the flag " + unknown.get(0) + " is not known here");
        }
        final String spec = parsed.spec;
        if (spec == null || spec.isBlank()) {
            return many ? error("the input spec (-i) is needed") : delegate("no input spec");
        }
        final String output = parsed.output;
        if (many && (output == null || output.isBlank())) {
            return error("the output folder (-o) is needed: it is the parent of one folder per language");
        }
        return generate(parsed, names, generators, spec, many, output);
    }

    private static GenerateArguments generate(Parsed parsed, List<String> names, Map<String, String> generators,
            String spec, boolean many, @Nullable String output) {
        final Map<String, String> configFiles = new HashMap<>();
        String sharedConfig = null;
        for (String entry : parsed.configs) {
            final int eq = entry.indexOf('=');
            if (eq > 0 && generators.containsKey(entry.substring(0, eq))) {
                configFiles.put(entry.substring(0, eq), entry.substring(eq + 1));
            } else {
                sharedConfig = entry;
            }
        }
        final Consumer<CodegenConfigurator> customizer = configurator -> {
            for (Consumer<CodegenConfigurator> step : parsed.customizers) {
                step.accept(configurator);
            }
        };
        final List<GenerationRun.Job> jobs = new ArrayList<>();
        for (String name : names) {
            final Path folder = output == null || output.isBlank() ? Path.of(".")
                    : many ? Path.of(output, name) : Path.of(output);
            final String config = configFiles.getOrDefault(name, sharedConfig);
            jobs.add(new GenerationRun.Job(name, generators.getOrDefault(name, name), folder, Map.of(), customizer, config));
        }
        return new GenerateArguments(Kind.GENERATE, "", spec, names, jobs, parsed.options);
    }

    private static GenerateArguments delegate(String why) {
        return new GenerateArguments(Kind.DELEGATE, why, null, List.of(), List.of(), new GenerationRun.Options());
    }

    private static GenerateArguments error(String why) {
        return new GenerateArguments(Kind.ERROR, why, null, List.of(), List.of(), new GenerationRun.Options());
    }

    private static void value(String name, @Nullable String shortName, BiConsumer<Parsed, String> apply) {
        register(name, shortName, true, apply);
    }

    private static void flag(String name, @Nullable String shortName, BiConsumer<Parsed, String> apply) {
        register(name, shortName, false, apply);
    }

    private static void kvp(String name, @Nullable String shortName,
            BiConsumer<List<String>, CodegenConfigurator> applier) {
        register(name, shortName, true,
                (p, v) -> p.customizers.add(configurator -> applier.accept(List.of(v), configurator)));
    }

    private static void register(String name, @Nullable String shortName, boolean takesValue,
            BiConsumer<Parsed, String> apply) {
        final Flag flag = new Flag(takesValue, apply);
        FLAGS.put("--" + name, flag);
        if (shortName != null) {
            FLAGS.put("-" + shortName, flag);
        }
    }

    /** The languages parse the document with the authorisation, and the run reads it as written with it. */
    private static void authorise(Parsed parsed, String value) {
        if (!value.isEmpty()) {
            parsed.customizers.add(configurator -> configurator.setAuth(value));
            parsed.options.auth(value);
        }
    }

    /** A step that sets one option on the configurator of every language. */
    private static BiConsumer<Parsed, String> configure(Consumer<CodegenConfigurator> plain,
            BiConsumer<CodegenConfigurator, String> withValue) {
        return (p, v) -> p.customizers.add(configurator -> {
            plain.accept(configurator);
            if (!v.isEmpty()) {
                withValue.accept(configurator, v);
            }
        });
    }

    private static final class Flag {

        private final boolean takesValue;

        private final BiConsumer<Parsed, String> apply;

        Flag(boolean takesValue, BiConsumer<Parsed, String> apply) {
            this.takesValue = takesValue;
            this.apply = apply;
        }
    }

    private static final class Parsed {

        @Nullable String generator;

        @Nullable String spec;

        @Nullable String output;

        final List<String> configs = new ArrayList<>();

        final List<Consumer<CodegenConfigurator>> customizers = new ArrayList<>();

        final GenerationRun.Options options = new GenerationRun.Options();
    }
}

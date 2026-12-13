package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * What one run of the pipeline gets from the generator run that calls it, as opposed to what the
 * language always is (the {@link ModelDescriptor}): how the generator sanitises a raw word, the word
 * it uses for a symbol value, and the type names its own runtime takes, which depend on run-time
 * options. The same input and the same components give the same result on every run.
 */
public final class PipelineInput {

    /** Replaces each character the core cannot use with an underscore, and keeps no symbols. */
    public static final PipelineInput DEFAULT =
            new PipelineInput(s -> s.replaceAll("[^A-Za-z0-9_]", "_"), Map.of(), Set.of(), Map.of());

    private final UnaryOperator<String> sanitizer;
    private final Map<String, String> symbolNames;
    private final Set<String> runtimeTypeNames;
    private final Map<String, String> tokens;
    private final UnaryOperator<String> layout;
    private final Map<String, String> discriminatorDefaults;
    @javax.annotation.Nullable
    private final UnaryOperator<String> modelFileName;

    /**
     * @param sanitizer turns a raw word into one made of letters, digits and underscores only
     * @param symbolNames the word for a value that is one symbol ({@code +} gives {@code plus})
     * @param runtimeTypeNames the type names the generated runtime declares in this run
     */
    public PipelineInput(UnaryOperator<String> sanitizer, Map<String, String> symbolNames,
            Set<String> runtimeTypeNames) {
        this(sanitizer, symbolNames, runtimeTypeNames, Map.of(), UnaryOperator.identity());
    }

    public PipelineInput(UnaryOperator<String> sanitizer, Map<String, String> symbolNames,
            Set<String> runtimeTypeNames, Map<String, String> tokens) {
        this(sanitizer, symbolNames, runtimeTypeNames, tokens, UnaryOperator.identity());
    }

    public PipelineInput(UnaryOperator<String> sanitizer, Map<String, String> symbolNames,
            Set<String> runtimeTypeNames, UnaryOperator<String> layout) {
        this(sanitizer, symbolNames, runtimeTypeNames, Map.of(), layout);
    }

    /**
     * @param tokens the values of the {@code {name}} tokens in a descriptor's annotation text, such as
     *     {@code invokerPackage}: a value only the generation knows
     * @param layout fills the layout placeholders ({@code {package}}) of a default form's pattern
     */
    public PipelineInput(UnaryOperator<String> sanitizer, Map<String, String> symbolNames,
            Set<String> runtimeTypeNames, Map<String, String> tokens, UnaryOperator<String> layout) {
        this(sanitizer, symbolNames, runtimeTypeNames, tokens, layout, Map.of());
    }

    /**
     * @param discriminatorDefaults the {@code defaultMapping} of each discriminated schema, by schema name,
     *     as the name of the schema it references: the parser keeps no field for it (OpenAPI 3.2), so the
     *     generator reads it from the document and hands it in
     */
    public PipelineInput(UnaryOperator<String> sanitizer, Map<String, String> symbolNames,
            Set<String> runtimeTypeNames, Map<String, String> tokens, UnaryOperator<String> layout,
            Map<String, String> discriminatorDefaults) {
        this(sanitizer, symbolNames, runtimeTypeNames, tokens, layout, discriminatorDefaults, null);
    }

    /**
     * @param modelFileName the file stem the generator writes a model to, from its schema key, or null when the
     *     pipeline names files itself; a planned import names the same file the writer wrote
     */
    public PipelineInput(UnaryOperator<String> sanitizer, Map<String, String> symbolNames,
            Set<String> runtimeTypeNames, Map<String, String> tokens, UnaryOperator<String> layout,
            Map<String, String> discriminatorDefaults, @javax.annotation.Nullable UnaryOperator<String> modelFileName) {
        this.modelFileName = modelFileName;
        this.discriminatorDefaults = Collections.unmodifiableMap(new LinkedHashMap<>(discriminatorDefaults));
        this.tokens = Collections.unmodifiableMap(new LinkedHashMap<>(tokens));
        this.layout = Objects.requireNonNull(layout, "layout");
        this.sanitizer = Objects.requireNonNull(sanitizer, "sanitizer");
        this.symbolNames = Collections.unmodifiableMap(new LinkedHashMap<>(symbolNames));
        this.runtimeTypeNames = Collections.unmodifiableSet(new LinkedHashSet<>(runtimeTypeNames));
    }

    /** The pattern with the run's layout placeholders filled. */
    public String layout(String pattern) {
        return layout.apply(pattern);
    }

    /** The sanitised form of {@code raw}. */
    public String sanitize(String raw) {
        return sanitizer.apply(raw);
    }

    /** The word for a value that is one symbol, or null when the value is not one. */
    @Nullable
    public String symbolName(String value) {
        return symbolNames.get(value);
    }

    /** The type names the generated runtime declares in this run; a model may not take one. */
    public Set<String> runtimeTypeNames() {
        return runtimeTypeNames;
    }

    /** The values of the {@code {name}} tokens of a descriptor's annotation text. */
    public Map<String, String> tokens() {
        return tokens;
    }

    /** The file stem a model is written to from its schema key, or null when the pipeline names files itself. */
    @javax.annotation.Nullable
    public UnaryOperator<String> modelFileName() {
        return modelFileName;
    }

    /** The schema each discriminated schema falls back to when no mapping value matches, by schema name. */
    public Map<String, String> discriminatorDefaults() {
        return discriminatorDefaults;
    }
}

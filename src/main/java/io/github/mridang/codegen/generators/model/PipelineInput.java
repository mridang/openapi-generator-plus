package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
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
            new PipelineInput(s -> s.replaceAll("[^A-Za-z0-9_]", "_"), Map.of(), Set.of());

    private final UnaryOperator<String> sanitizer;
    private final Map<String, String> symbolNames;
    private final Set<String> runtimeTypeNames;
    private final UnaryOperator<String> layout;
    @Nullable
    private final BiFunction<String, String, String> defaults;

    /**
     * @param sanitizer turns a raw word into one made of letters, digits and underscores only
     * @param symbolNames the word for a value that is one symbol ({@code +} gives {@code plus})
     * @param runtimeTypeNames the type names the generated runtime declares in this run
     */
    public PipelineInput(UnaryOperator<String> sanitizer, Map<String, String> symbolNames,
            Set<String> runtimeTypeNames) {
        this.sanitizer = Objects.requireNonNull(sanitizer, "sanitizer");
        this.symbolNames = Collections.unmodifiableMap(new LinkedHashMap<>(symbolNames));
        this.runtimeTypeNames = Collections.unmodifiableSet(new LinkedHashSet<>(runtimeTypeNames));
        this.layout = UnaryOperator.identity();
        this.defaults = null;
    }

    private PipelineInput(PipelineInput from, UnaryOperator<String> layout,
            @Nullable BiFunction<String, String, String> defaults) {
        this.sanitizer = from.sanitizer;
        this.symbolNames = from.symbolNames;
        this.runtimeTypeNames = from.runtimeTypeNames;
        this.layout = Objects.requireNonNull(layout, "layout");
        this.defaults = defaults;
    }

    /** A copy that fills the layout placeholders of a pattern ({@code {modelPackage}}) with {@code layout}. */
    public PipelineInput withLayout(UnaryOperator<String> layout) {
        return new PipelineInput(this, layout, defaults);
    }

    /**
     * A copy that takes the default of a field that is no scalar literal (an enum member, a collection,
     * a model, a date) from the run's default hooks, which write it in the descriptor's default forms.
     * The function takes a model's key and a field's wire name and gives the default text or null.
     */
    public PipelineInput withDefaults(BiFunction<String, String, String> defaults) {
        return new PipelineInput(this, layout, Objects.requireNonNull(defaults, "defaults"));
    }

    /** True when the run supplies the defaults it writes itself ({@link #withDefaults}). */
    public boolean decidesDefaults() {
        return defaults != null;
    }

    /** The default text the run's hooks wrote for a field, or null when it has none. */
    @Nullable
    public String defaultText(String modelKey, String wireName) {
        return defaults == null ? null : defaults.apply(modelKey, wireName);
    }

    /** The pattern with this run's layout placeholders filled. */
    public String expandLayout(String pattern) {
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
}

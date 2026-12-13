package io.github.mridang.codegen.generators.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A printed type with what it refers to: the text the language writes, the generated models the text names,
 * and the identifiers the text needs from a library or from the language's built-in names.
 *
 * <p>An identifier is a path: a word that does not follow a {@code .}, a {@code :} or a backslash, with its
 * dotted members ({@code decimal.Decimal}, {@code uuid.UUID}). A placeholder such as {@code {0}} reads as the number 0, so a
 * suffix after it ({@code 0m}) is not a word, and a string literal names nothing. A path is resolved whole first (a descriptor
 * key may be dotted) and then by its root. A path that names a generated model, as a segment or as a whole, is
 * never an identifier, because a model is resolved through {@link #models()}.
 */
public final class TypeRef {

    private static final Pattern PATH = Pattern.compile("(?<![\\w.:\\\\])[A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)*");
    /** A layout or literal placeholder, such as {@code {0}} in a literal pattern. It stands for a value, not a word. */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\w+\\}");
    /** Keywords that open a constructed literal, which name nothing to import. */
    private static final Set<String> KEYWORDS = Set.of("new", "null", "true", "false");
    /** A single {@code =} after a name: the name is an argument's name, such as {@code using} in {@code using = X}. */
    private static final Pattern NAMED_ARGUMENT = Pattern.compile("\\s*=(?![=>])");
    /** A double-quoted or single-quoted literal, with its escapes: its words are text, not identifiers. */
    private static final Pattern LITERAL = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'");

    private final String text;
    private final Set<ModelId> models;
    private final Set<String> identifiers;

    private TypeRef(String text, Set<ModelId> models, Set<String> identifiers) {
        this.text = text;
        this.models = Collections.unmodifiableSet(models);
        this.identifiers = Collections.unmodifiableSet(identifiers);
    }

    /**
     * Makes the reference of one printed type.
     *
     * <p>A literal in the text (a string default) names nothing: its words are not identifiers.
     *
     * @param text the printed type
     * @param models the generated models the type names that a file imports, each once
     * @param modelNames the names of the generated models, which the text may print and which are not identifiers
     */
    public static TypeRef of(String text, Collection<ModelId> models, Collection<String> modelNames) {
        Set<String> identifiers = new LinkedHashSet<>();
        String scanned = PLACEHOLDER.matcher(LITERAL.matcher(text).replaceAll("\"\"")).replaceAll("0");
        Matcher m = PATH.matcher(scanned);
        while (m.find()) {
            if (!KEYWORDS.contains(m.group()) && !namesModel(m.group(), modelNames)
                    && !NAMED_ARGUMENT.matcher(scanned).region(m.end(), scanned.length()).lookingAt()) {
                identifiers.add(m.group());
            }
        }
        return new TypeRef(text, new LinkedHashSet<>(models), identifiers);
    }

    private static boolean namesModel(String path, Collection<String> modelNames) {
        for (String segment : path.split("\\.", -1)) {
            if (modelNames.contains(segment)) {
                return true;
            }
        }
        return false;
    }

    /** The printed type, as the language writes it. */
    public String text() {
        return text;
    }

    /** The generated models the type names, in the order the type names them. */
    public Set<ModelId> models() {
        return models;
    }

    /** The identifier paths the text needs from a library or the built-in names. */
    public Set<String> identifiers() {
        return identifiers;
    }

    @Override
    public String toString() {
        return "TypeRef(" + text + ")";
    }
}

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
 * dotted members ({@code decimal.Decimal}, {@code uuid.UUID}). A path is resolved whole first (a descriptor
 * key may be dotted) and then by its root. A path that names a generated model, as a segment or as a whole, is
 * never an identifier, because a model is resolved through {@link #models()}.
 */
public final class TypeRef {

    private static final Pattern STRING_LITERAL = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"");

    private static final Pattern PATH = Pattern.compile("(?<![\\w.:\\\\])[A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)*");

    private final String text;
    private final Set<ModelId> models;
    private final Set<String> identifiers;
    private final boolean strict;

    private TypeRef(String text, Set<ModelId> models, Set<String> identifiers, boolean strict) {
        this.strict = strict;
        this.text = text;
        this.models = Collections.unmodifiableSet(models);
        this.identifiers = Collections.unmodifiableSet(identifiers);
    }

    /**
     * Makes the reference of one printed type.
     *
     * @param text the printed type
     * @param models the generated models the type names, each once
     * @param modelNames the names those models print, which are not identifiers of the text
     */
    public static TypeRef of(String text, Collection<ModelId> models, Collection<String> modelNames) {
        Set<String> identifiers = new LinkedHashSet<>();
        // The words inside a string literal are text, not identifiers.
        Matcher m = PATH.matcher(text.indexOf('"') < 0 ? text : STRING_LITERAL.matcher(text).replaceAll("\"\""));
        while (m.find()) {
            if (!namesModel(m.group(), modelNames)) {
                identifiers.add(m.group());
            }
        }
        return new TypeRef(text, new LinkedHashSet<>(models), identifiers, true);
    }

    /**
     * Makes the reference of free text a file prints (a default, a literal, an annotation): the words that name a
     * library are imports, and any other word is code of the language, not an identifier the descriptor must know.
     */
    public static TypeRef ofText(String text, Collection<String> modelNames) {
        return ofText(text, Collections.<ModelId>emptyList(), modelNames);
    }

    /**
     * Makes the reference of free text that also names generated models.
     *
     * @param text the text a file prints
     * @param models the generated models the text names
     * @param modelNames the names those models print, which are not identifiers of the text
     */
    public static TypeRef ofText(String text, Collection<ModelId> models, Collection<String> modelNames) {
        TypeRef strictRef = of(text, models, modelNames);
        return new TypeRef(text, new LinkedHashSet<>(models), new LinkedHashSet<>(strictRef.identifiers), false);
    }

    /**
     * Makes the reference of a text that is read for the generated models it names only: no identifier of it
     * is an import, because the file that prints the text gets its libraries from elsewhere.
     *
     * @param text the text a file prints
     * @param models the generated models the text names
     */
    public static TypeRef ofModels(String text, Collection<ModelId> models) {
        return new TypeRef(text, new LinkedHashSet<>(models), new LinkedHashSet<>(), false);
    }

    /** Whether an identifier that is neither a library nor a built-in name is a defect of the reference. */
    public boolean strict() {
        return strict;
    }

    private static boolean namesModel(String path, Collection<String> modelNames) {
        if (path.indexOf('.') < 0) {
            return modelNames.contains(path);
        }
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

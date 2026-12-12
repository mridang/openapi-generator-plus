package io.github.mridang.codegen.generators;

import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntPredicate;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Derives the import list of one generated file from the identifiers the file actually uses.
 *
 * <p>The deriver knows a table of symbols: every generated model and enum (simple name to import
 * path) and the language's library types (simple name to import path). It scans the file text for
 * identifiers, ignoring anything inside a comment or a string literal, and an identifier that follows
 * a {@code .} is a member or a qualified name, so it is not a use of the symbol. Each known symbol the
 * file uses becomes an import. The file's own declared types are never imported. The never-drop set is
 * always part of the result, for imports that have no identifier to find, such as side-effect imports.
 *
 * <p>This class is pure Java and knows nothing of any one language's import syntax; a language supplies
 * its tables and its delimiters through the hooks of {@link AbstractBetterCodegen}.
 *
 * <p>Report-only mode ({@link #reportOnlyRequested()}) logs what would change without changing any file.
 */
public final class ImportDeriver {

    /** The system property that turns report-only mode on, for example {@code -DimportDeriverReport=true}. */
    public static final String REPORT_PROPERTY = "importDeriverReport";

    /** The environment variable that turns report-only mode on, for example {@code IMPORT_DERIVER_REPORT=true}. */
    public static final String REPORT_ENV = "IMPORT_DERIVER_REPORT";

    private static final Logger LOGGER = LoggerFactory.getLogger(ImportDeriver.class);

    private final Map<String, String> symbols;
    private final Set<String> managed;
    private final Set<String> neverDrop;
    private final Delimiters delimiters;
    private final Set<String> dottedUses;

    /**
     * Builds the deriver for one file kind.
     *
     * @param modelImports simple name to import path for every generated model and enum
     * @param libraryTypes simple name to import path for the language's library types
     * @param neverDrop imports that stay in the result even when no identifier of the file names them
     * @param delimiters the comment and string delimiters of the file's language
     * @throws IllegalStateException when one simple name maps to two different import paths
     */
    public ImportDeriver(
            Map<String, String> modelImports,
            Map<String, String> libraryTypes,
            Set<String> neverDrop,
            Delimiters delimiters) {
        this(modelImports, libraryTypes, neverDrop, delimiters, Collections.emptySet());
    }

    /**
     * Builds the deriver for one file kind, with the library names that a file may use after a dot.
     *
     * @param modelImports simple name to import path for every generated model and enum
     * @param libraryTypes simple name to import path for the language's library types
     * @param neverDrop imports that stay in the result even when no identifier of the file names them
     * @param delimiters the comment and string delimiters of the file's language
     * @param dottedUses library names a file uses after a dot, such as an extension function called on a
     *     receiver; any other identifier after a dot is a member and is not a use
     * @throws IllegalStateException when one simple name maps to two different import paths
     */
    public ImportDeriver(
            Map<String, String> modelImports,
            Map<String, String> libraryTypes,
            Set<String> neverDrop,
            Delimiters delimiters,
            Set<String> dottedUses) {
        this.dottedUses = Set.copyOf(dottedUses);
        this.symbols = new TreeMap<>();
        this.managed = new TreeSet<>();
        addAll(modelImports);
        addAll(libraryTypes);
        this.managed.addAll(this.symbols.values());
        this.neverDrop = Collections.unmodifiableSet(new TreeSet<>(neverDrop));
        this.delimiters = Objects.requireNonNull(delimiters, "delimiters");
    }

    private void addAll(Map<String, String> table) {
        for (Map.Entry<String, String> entry : table.entrySet()) {
            final String previous = symbols.putIfAbsent(entry.getKey(), entry.getValue());
            if (previous != null && !previous.equals(entry.getValue())) {
                throw new IllegalStateException(
                        "Two known symbols share the simple name \""
                                + entry.getKey()
                                + "\": "
                                + previous
                                + " and "
                                + entry.getValue()
                                + ". Rename one of them or import it under another name.");
            }
        }
    }

    /**
     * The imports a file needs, when the file declares no type of its own that is in the table.
     *
     * @param fileText the rendered file
     * @return the sorted, de-duplicated import paths
     */
    public SortedSet<String> derive(String fileText) {
        return derive(fileText, Collections.emptySet());
    }

    /**
     * The imports a file needs, leaving out the types the file declares itself.
     *
     * @param fileText the rendered file
     * @param ownTypes the simple names of the types the file declares
     * @return the sorted, de-duplicated import paths
     */
    public SortedSet<String> derive(String fileText, Set<String> ownTypes) {
        final SortedSet<String> imports = new TreeSet<>(neverDrop);
        for (String identifier : identifiers(fileText)) {
            if (ownTypes.contains(identifier)) {
                continue;
            }
            final String path = symbols.get(identifier);
            if (path != null) {
                imports.add(path);
            }
        }
        return imports;
    }

    /**
     * What report-only mode would change in one file.
     *
     * @param fileText the rendered file
     * @param ownTypes the simple names of the types the file declares
     * @param present the import paths the file has now
     * @return the imports that would be added and the managed imports that would be dropped
     */
    public Plan plan(String fileText, Set<String> ownTypes, Set<String> present) {
        final SortedSet<String> derived = derive(fileText, ownTypes);
        final SortedSet<String> toAdd = new TreeSet<>();
        final SortedSet<String> toDrop = new TreeSet<>();
        for (String path : derived) {
            if (!present.contains(path)) {
                toAdd.add(path);
            }
        }
        for (String path : present) {
            if (managed.contains(path) && !derived.contains(path) && !neverDrop.contains(path)) {
                toDrop.add(path);
            }
        }
        return new Plan(derived, toAdd, toDrop);
    }

    /**
     * Whether the switch asks for report-only mode. This is the one place the switch is read: the system
     * property {@link #REPORT_PROPERTY} wins when it is set, else the environment variable
     * {@link #REPORT_ENV}. Off by default.
     *
     * @return {@code true} when report-only mode is requested
     */
    public static boolean reportOnlyRequested() {
        final String property = System.getProperty(REPORT_PROPERTY);
        if (property != null) {
            return Boolean.parseBoolean(property);
        }
        return Boolean.parseBoolean(System.getenv(REPORT_ENV));
    }

    /**
     * Logs one file's plan at info level, for report-only mode.
     *
     * @param relativePath the file's path under the output directory
     * @param plan the plan for that file
     */
    public static void report(String relativePath, Plan plan) {
        LOGGER.info(
                "import deriver {}: would add {}, would drop {}",
                relativePath,
                plan.toAdd(),
                plan.toDrop());
    }

    /**
     * Scans the file for identifiers outside comments and string literals. An identifier directly after
     * a {@code .} is skipped, and so is a number token.
     */
    private Set<String> identifiers(String text) {
        final Set<String> found = new HashSet<>();
        final int length = text.length();
        int i = 0;
        while (i < length) {
            final String longQuote = longQuoteAt(text, i);
            if (startsWithAt(text, delimiters.lineComment, i)) {
                final int end = text.indexOf('\n', i);
                i = end < 0 ? length : end;
            } else if (startsWithAt(text, delimiters.blockOpen, i)) {
                final String close = Objects.requireNonNull(delimiters.blockClose);
                final int end = text.indexOf(close, i + Objects.requireNonNull(delimiters.blockOpen).length());
                i = end < 0 ? length : end + close.length();
            } else if (longQuote != null) {
                i = skipLongString(text, i, longQuote);
            } else if (delimiters.quotes.indexOf(text.charAt(i)) >= 0) {
                i = skipString(text, i);
            } else if (Character.isDigit(text.charAt(i))) {
                i = scanWhile(text, i, ImportDeriver::isIdentifierPart);
            } else if (isIdentifierStart(text.charAt(i))) {
                final int start = i;
                i = scanWhile(text, i, ImportDeriver::isIdentifierPart);
                final String word = text.substring(start, i);
                if (delimiters.keysAreNotUses && isKeyDeclaration(text, start, i)) {
                    continue;
                }
                if (!follows(text, start, '.') || dottedUses.contains(word)) {
                    found.add(word);
                }
            } else {
                i++;
            }
        }
        return found;
    }

    /**
     * Whether the name spanning {@code [start, end)} is written as a key: followed by a single colon and
     * preceded by an opening brace or a comma, as an object-literal member or a parameter is.
     */
    private static boolean isKeyDeclaration(String text, int start, int end) {
        int after = end;
        while (after < text.length() && (text.charAt(after) == ' ' || text.charAt(after) == '\t')) {
            after++;
        }
        if (after >= text.length() || text.charAt(after) != ':'
                || (after + 1 < text.length() && text.charAt(after + 1) == ':')) {
            return false;
        }
        int before = start - 1;
        while (before >= 0 && Character.isWhitespace(text.charAt(before))) {
            before--;
        }
        return before >= 0 && (text.charAt(before) == '{' || text.charAt(before) == ',');
    }

    private static boolean startsWithAt(String text, @Nullable String token, int at) {
        return token != null && text.startsWith(token, at);
    }

    @Nullable
    private String longQuoteAt(String text, int at) {
        for (String token : delimiters.longQuotes) {
            if (text.startsWith(token, at)) {
                return token;
            }
        }
        return null;
    }

    private static int skipLongString(String text, int open, String token) {
        final int end = text.indexOf(token, open + token.length());
        return end < 0 ? text.length() : end + token.length();
    }

    private static int skipString(String text, int open) {
        final char quote = text.charAt(open);
        int i = open + 1;
        while (i < text.length()) {
            final char c = text.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == quote) {
                return i + 1;
            } else {
                i++;
            }
        }
        return text.length();
    }

    private static int scanWhile(String text, int from, IntPredicate keep) {
        int i = from;
        while (i < text.length() && keep.test(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean follows(String text, int start, char expected) {
        int i = start - 1;
        while (i >= 0 && Character.isWhitespace(text.charAt(i))) {
            i--;
        }
        return i >= 0 && text.charAt(i) == expected;
    }

    private static boolean isIdentifierStart(char c) {
        return Character.isLetter(c) || c == '_' || c == '$';
    }

    private static boolean isIdentifierPart(int c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    /** The comment and string delimiters of one language's files. */
    public static final class Delimiters {
        @Nullable private final String lineComment;
        @Nullable private final String blockOpen;
        @Nullable private final String blockClose;
        private final String quotes;
        private final List<String> longQuotes;
        private final boolean keysAreNotUses;

        /**
         * @param lineComment the token that starts a comment running to the end of the line, such as
         *     {@code //} or {@code #}, or {@code null} for none
         * @param blockOpen the token that opens a block comment, or {@code null} for none
         * @param blockClose the token that closes a block comment, or {@code null} for none
         * @param quotes the characters that each open and close a string literal, such as {@code "'"}; a
         *     backslash inside a string skips the next character
         */
        public Delimiters(
                @Nullable String lineComment,
                @Nullable String blockOpen,
                @Nullable String blockClose,
                String quotes) {
            this(lineComment, blockOpen, blockClose, quotes, Collections.emptyList());
        }

        /**
         * @param lineComment the token that starts a comment running to the end of the line, or {@code null}
         * @param blockOpen the token that opens a block comment, or {@code null} for none
         * @param blockClose the token that closes a block comment, or {@code null} for none
         * @param quotes the single-character string delimiters
         * @param longQuotes the multi-line string delimiters, such as Python's triple quotes; each runs to the
         *     next occurrence of the same token, with no escapes
         */
        public Delimiters(
                @Nullable String lineComment,
                @Nullable String blockOpen,
                @Nullable String blockClose,
                String quotes,
                List<String> longQuotes) {
            this(lineComment, blockOpen, blockClose, quotes, longQuotes, false);
        }

        /**
         * @param lineComment the token that starts a comment running to the end of the line, or {@code null}
         * @param blockOpen the token that opens a block comment, or {@code null} for none
         * @param blockClose the token that closes a block comment, or {@code null} for none
         * @param quotes the single-character string delimiters
         * @param longQuotes the multi-line string delimiters, such as Python's triple quotes
         * @param keysAreNotUses whether a name written as an object-literal or parameter key ({@code {Name: value}},
         *     {@code (a, Name: T)}) is a declaration of that key and not a use of an imported {@code Name}; a
         *     language whose key is a name it might also import (TypeScript's {@code Email: "email"} enum member)
         *     sets it
         */
        public Delimiters(
                @Nullable String lineComment,
                @Nullable String blockOpen,
                @Nullable String blockClose,
                String quotes,
                List<String> longQuotes,
                boolean keysAreNotUses) {
            if ((blockOpen == null) != (blockClose == null)) {
                throw new IllegalArgumentException("A block comment needs both its open and close token");
            }
            this.lineComment = lineComment;
            this.blockOpen = blockOpen;
            this.blockClose = blockClose;
            this.quotes = Objects.requireNonNull(quotes, "quotes");
            this.longQuotes = List.copyOf(Objects.requireNonNull(longQuotes, "longQuotes"));
            this.keysAreNotUses = keysAreNotUses;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Delimiters)) {
                return false;
            }
            final Delimiters that = (Delimiters) other;
            return Objects.equals(lineComment, that.lineComment)
                    && Objects.equals(blockOpen, that.blockOpen)
                    && Objects.equals(blockClose, that.blockClose)
                    && quotes.equals(that.quotes)
                    && longQuotes.equals(that.longQuotes)
                    && keysAreNotUses == that.keysAreNotUses;
        }

        @Override
        public int hashCode() {
            return Objects.hash(lineComment, blockOpen, blockClose, quotes, longQuotes, keysAreNotUses);
        }
    }

    /** What the deriver found for one file: the derived imports and, for report-only mode, the changes. */
    public static final class Plan {
        private final SortedSet<String> derived;
        private final SortedSet<String> toAdd;
        private final SortedSet<String> toDrop;

        Plan(SortedSet<String> derived, SortedSet<String> toAdd, SortedSet<String> toDrop) {
            this.derived = derived;
            this.toAdd = toAdd;
            this.toDrop = toDrop;
        }

        /** The imports the file needs, sorted. */
        public SortedSet<String> derived() {
            return new TreeSet<>(derived);
        }

        /** The needed imports the file does not have yet. */
        public SortedSet<String> toAdd() {
            return new TreeSet<>(toAdd);
        }

        /** The known imports the file has but does not use. */
        public SortedSet<String> toDrop() {
            return new TreeSet<>(toDrop);
        }
    }
}

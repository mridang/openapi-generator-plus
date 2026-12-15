package io.github.mridang.codegen.generators.helpers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;

/**
 * A cheap static check of the names a generated SDK declares and uses. Nothing is compiled.
 *
 * <p>Two invariants hold for every language, for the names that begin with the given prefix (the
 * names of the spec under test; the SDK's own helper names are not judged). First, no two top-level declarations share one name in
 * one namespace of the language: a package, a namespace, a module directory, a Swift module, the
 * export barrel of a Node or Dart package, or the scope a Go dot-import merges. Second, every name
 * the output uses that begins with the given prefix is declared somewhere in the output. A type
 * nested in another type is not top-level, so it neither takes part in the first check nor needs
 * its outer type's namespace for the second.
 *
 * <p>The scan reads text only, so it is a screen, not a compiler: a declaration it cannot see
 * cannot collide, and a name written only in a comment is skipped. A finding is therefore always
 * worth reading, and a clean result is weaker than a green build.
 */
public final class GeneratedNameChecker {

    /** One kind of source file and the way its declarations and namespaces are read. */
    private static final class Dialect {
        final Set<String> extensions;
        final Pattern types;
        final boolean typesNeedExport;
        @Nullable final Pattern aliases;
        @Nullable final Pattern members;
        @Nullable final Pattern namespace;
        final String scopeBy;

        Dialect(
                String extensions,
                String types,
                boolean typesNeedExport,
                @Nullable String aliases,
                @Nullable String members,
                @Nullable String namespace,
                String scopeBy) {
            this.extensions = Set.of(extensions.split(","));
            this.types = Pattern.compile(types, Pattern.MULTILINE);
            this.typesNeedExport = typesNeedExport;
            this.aliases = aliases == null ? null : Pattern.compile(aliases, Pattern.MULTILINE);
            this.members = members == null ? null : Pattern.compile(members, Pattern.MULTILINE);
            this.namespace = namespace == null ? null : Pattern.compile(namespace, Pattern.MULTILINE);
            this.scopeBy = scopeBy;
        }
    }

    private static final String MODIFIERS =
            "(?:(?:public|protected|private|internal|abstract|final|static|sealed|non-sealed|open|"
                    + "data|enum|annotation|inner|value|partial|readonly|record|unsafe|new|fileprivate|"
                    + "indirect|override|mutating)\\s+)*";

    private static final Map<String, Dialect> DIALECTS = new HashMap<>();

    static {
        DIALECTS.put(
                "java",
                new Dialect(
                        "java",
                        "^[ \\t]*(?:@\\w+(?:\\([^)]*\\))?\\s+)*" + MODIFIERS
                                + "(?:class|interface|enum|record|@interface)\\s+(\\w+)",
                        false,
                        null,
                        null,
                        "^[ \\t]*package\\s+([\\w.]+)",
                        "namespace"));
        DIALECTS.put(
                "kotlin",
                new Dialect(
                        "kt",
                        "^[ \\t]*" + MODIFIERS + "(?:class|interface|object|typealias)\\s+(\\w+)",
                        false,
                        null,
                        null,
                        "^[ \\t]*package\\s+([\\w.]+)",
                        "namespace"));
        DIALECTS.put(
                "csharp",
                new Dialect(
                        "cs",
                        "^[ \\t]*" + MODIFIERS + "(?:class|interface|enum|struct|record)\\s+(\\w+)",
                        false,
                        null,
                        "^[ \\t]*(?!return\\b|await\\b|new\\b|throw\\b|var\\b|yield\\b)"
                                + "(?:(?:public|private|internal|protected|static|async|virtual|override|abstract|sealed|partial)\\s+)*"
                                + "[\\w<>\\[\\],.?()]+(?:\\s+[\\w<>\\[\\],.?]+)*?\\s+(\\w+)\\s*[(<=;]",
                        "^[ \\t]*namespace\\s+([\\w.]+)",
                        "namespace"));
        DIALECTS.put(
                "php",
                new Dialect(
                        "php",
                        "^[ \\t]*" + MODIFIERS + "(?:class|interface|trait|enum)\\s+(\\w+)",
                        false,
                        null,
                        null,
                        "^[ \\t]*namespace\\s+([\\w\\\\]+)",
                        "namespace"));
        DIALECTS.put(
                "python",
                new Dialect(
                        "py,pyi",
                        "^[ \\t]*class\\s+(\\w+)",
                        false,
                        "^[ \\t]*([A-Z]\\w*)\\s*(?::[^=\\n]+)?=\\s",
                        null,
                        null,
                        "directory"));
        DIALECTS.put(
                "ruby",
                new Dialect(
                        "rb,rbs",
                        "^[ \\t]*class\\s+(\\w+)",
                        false,
                        "^[ \\t]*([A-Z]\\w*)\\s*=\\s",
                        "^[ \\t]*module\\s+(\\w+)",
                        null,
                        "directory"));
        DIALECTS.put(
                "node",
                new Dialect(
                        "ts",
                        "^[ \\t]*(export\\s+)?(?:declare\\s+)?(?:abstract\\s+)?"
                                + "(?:class|interface|type|enum|const|function)\\s+(\\w+)",
                        true,
                        null,
                        null,
                        null,
                        "first"));
        DIALECTS.put(
                "dart",
                new Dialect(
                        "dart",
                        "^[ \\t]*(?:(?:abstract|sealed|final|base|interface|mixin)\\s+)*"
                                + "(?:class|enum|mixin|typedef|extension\\s+type)\\s+(\\w+)",
                        false,
                        null,
                        null,
                        null,
                        "first"));
        DIALECTS.put(
                "go",
                new Dialect(
                        "go",
                        "^type\\s+(\\w+)",
                        false,
                        "^\\t([A-Z]\\w*)\\s*=\\s",
                        "^(?:func\\s+(?:\\([^)]*\\)\\s*)?|\\t)(\\w+)\\s*(?:\\(|\\s+\\w+\\s*=|=)",
                        null,
                        "directory"));
        DIALECTS.put(
                "rust",
                new Dialect(
                        "rs",
                        "^[ \\t]*(?:pub(?:\\([^)]*\\))?\\s+)?(?:struct|enum|trait|type|union)\\s+(\\w+)",
                        false,
                        null,
                        null,
                        null,
                        "directory"));
        DIALECTS.put(
                "swift",
                new Dialect(
                        "swift",
                        "^[ \\t]*" + MODIFIERS
                                + "(?:class|struct|enum|protocol|typealias|actor)\\s+(\\w+)",
                        false,
                        null,
                        null,
                        null,
                        "module"));
        DIALECTS.put(
                "elixir",
                new Dialect(
                        "ex",
                        "^[ \\t]*defmodule\\s+([A-Z][\\w.]*)",
                        false,
                        null,
                        null,
                        null,
                        "global"));
    }

    private static final Pattern GO_DOT_IMPORT = Pattern.compile("^[ \\t]*(?:import\\s+)?\\.\\s+\"([^\"]+)\"", Pattern.MULTILINE);

    private final String language;
    private final String prefix;
    private final Dialect dialect;
    private final Map<String, String> sources = new TreeMap<>();
    private final Set<String> declared = new HashSet<>();
    private final List<String> findings = new ArrayList<>();

    private GeneratedNameChecker(String language, String prefix, Path root) throws IOException {
        this.language = language;
        this.prefix = prefix;
        final Dialect found = DIALECTS.get(language);
        if (found == null) {
            throw new IllegalArgumentException("unknown language " + language);
        }
        this.dialect = found;
        try (Stream<Path> walk = Files.walk(root)) {
            for (final Path file : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                final String relative = root.relativize(file).toString().replace('\\', '/');
                final String name = file.getFileName().toString();
                final int dot = name.lastIndexOf('.');
                if (dot < 0 || !dialect.extensions.contains(name.substring(dot + 1))) {
                    continue;
                }
                try {
                    sources.put(relative, Files.readString(file, StandardCharsets.UTF_8));
                } catch (IOException notUtf8Text) {
                    /* A binary file declares nothing. */
                }
            }
        }
    }

    /**
     * Checks the names of one generated SDK.
     *
     * @param language the language name, e.g. {@code node} or {@code csharp}
     * @param prefix the prefix of the names that must be declared when used, e.g. {@code Coinc}
     * @param root the generated output directory
     * @return one line per finding; empty when no name is declared twice and every name is declared
     * @throws IOException if the output cannot be read
     */
    public static List<String> check(String language, String prefix, Path root) throws IOException {
        final GeneratedNameChecker checker = new GeneratedNameChecker(language, prefix, root);
        checker.checkFileNames();
        checker.checkDuplicates();
        checker.checkReferences();
        return checker.findings;
    }

    /** The languages this checker reads. */
    public static Set<String> languages() {
        return new TreeSet<>(DIALECTS.keySet());
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("usage: GeneratedNameChecker <language> <name-prefix> <sdk-dir>");
            System.exit(2);
        }
        final List<String> findings = check(args[0], args[1], Path.of(args[2]));
        findings.forEach(System.out::println);
        System.exit(findings.isEmpty() ? 0 : 1);
    }

    private void checkFileNames() {
        final Map<String, Set<String>> byLowerCase = new TreeMap<>();
        final Map<String, Set<String>> byBaseName = new TreeMap<>();
        for (final String file : sources.keySet()) {
            byLowerCase.computeIfAbsent(file.toLowerCase(Locale.ROOT), k -> new TreeSet<>()).add(file);
            if ("swift".equals(language)) {
                final String base = file.substring(file.lastIndexOf('/') + 1);
                byBaseName.computeIfAbsent(scopeOf(file, "") + "/" + base, k -> new TreeSet<>()).add(file);
            }
        }
        byLowerCase.values().stream()
                .filter(files -> files.size() > 1)
                .forEach(files -> findings.add(language + " files that differ only in case: " + files));
        byBaseName.values().stream()
                .filter(files -> files.size() > 1)
                .forEach(files -> findings.add(language + " two files of one module with one name: " + files));
    }

    private void checkDuplicates() {
        // scope -> name -> files that declare it at the top level of the file
        final Map<String, Map<String, Set<String>>> byScope = new TreeMap<>();
        final Map<String, Set<String>> dotImports = new TreeMap<>();
        for (final Map.Entry<String, String> source : sources.entrySet()) {
            final String file = source.getKey();
            final String text = source.getValue();
            final String namespace = namespaceOf(text);
            final String scope = scopeOf(file, namespace);
            for (final String[] declaration : topLevel(text, dialect.types, dialect.typesNeedExport)) {
                final String name = declaration[0];
                byScope.computeIfAbsent(scope, k -> new TreeMap<>())
                        .computeIfAbsent(key(name), k -> new TreeSet<>())
                        .add(file);
            }
            if (dialect.aliases != null) {
                for (final String[] declaration : topLevel(text, dialect.aliases, false)) {
                    byScope.computeIfAbsent(scope, k -> new TreeMap<>())
                            .computeIfAbsent(declaration[0], k -> new TreeSet<>())
                            .add(file);
                }
            }
            if ("go".equals(language)) {
                final Matcher imports = GO_DOT_IMPORT.matcher(text);
                while (imports.find()) {
                    dotImports.computeIfAbsent(scope, k -> new TreeSet<>()).add(imports.group(1));
                }
            }
            collectDeclared(text);
        }
        byScope.forEach(
                (scope, names) ->
                        names.forEach(
                                (name, files) -> {
                                    if (name.startsWith(prefix) && (files.size() > 1 || declaredTwiceIn(files, name))) {
                                        findings.add(
                                                language
                                                        + " declares "
                                                        + name
                                                        + " twice in "
                                                        + displayScope(scope)
                                                        + ": "
                                                        + files);
                                    }
                                }));
        dotImports.forEach(
                (scope, imported) -> {
                    for (final String path : imported) {
                        final String target = byScope.keySet().stream()
                                .filter(s -> s.equals(path) || path.endsWith("/" + s) || s.endsWith("/" + path.substring(path.lastIndexOf('/') + 1)))
                                .findFirst()
                                .orElse(null);
                        if (target == null || target.equals(scope)) {
                            continue;
                        }
                        final Map<String, Set<String>> here = byScope.get(scope);
                        final Map<String, Set<String>> there = byScope.get(target);
                        if (here == null || there == null) {
                            continue;
                        }
                        here.forEach(
                                (name, files) -> {
                                    final Set<String> other = there.get(name);
                                    if (other != null && name.startsWith(prefix)) {
                                        final Set<String> both = new TreeSet<>(files);
                                        both.addAll(other);
                                        findings.add(
                                                language
                                                        + " declares "
                                                        + name
                                                        + " in "
                                                        + scope
                                                        + " and in the dot-imported "
                                                        + target
                                                        + ": "
                                                        + both);
                                    }
                                });
                    }
                });
    }

    /** True when a single file declares the name twice at its top level. */
    private boolean declaredTwiceIn(Set<String> files, String name) {
        if (files.size() != 1 || "node".equals(language)) {
            return false;
        }
        final String text = sources.getOrDefault(files.iterator().next(), "");
        int count = 0;
        for (final String[] declaration : topLevel(text, dialect.types, dialect.typesNeedExport)) {
            if (key(declaration[0]).equals(name)) {
                count++;
            }
        }
        return count > 1;
    }

    private void checkReferences() {
        for (final Map.Entry<String, String> source : sources.entrySet()) {
            final Set<String> unresolved = new TreeSet<>();
            final Matcher token =
                    Pattern.compile("\\b" + Pattern.quote(prefix) + "\\w*").matcher(withoutStrings(withoutComments(source.getValue())));
            while (token.find()) {
                if (!declared.contains(token.group())) {
                    unresolved.add(token.group());
                }
            }
            for (final String name : unresolved) {
                findings.add(language + " uses " + name + " but declares no such name: " + source.getKey());
            }
        }
    }

    private void collectDeclared(String text) {
        for (final String[] declaration : all(text, dialect.types)) {
            declared.add(declaration[0]);
            declared.add(declaration[0].substring(declaration[0].lastIndexOf('.') + 1));
        }
        if (dialect.aliases != null) {
            all(text, dialect.aliases).forEach(declaration -> declared.add(declaration[0]));
        }
        if (dialect.members != null) {
            all(text, dialect.members).forEach(declaration -> declared.add(declaration[0]));
        }
    }

    /** The declarations of a pattern in a file, each as {name, indentation}. */
    private List<String[]> all(String text, Pattern pattern) {
        final List<String[]> out = new ArrayList<>();
        final Matcher matcher = pattern.matcher(withoutComments(text));
        while (matcher.find()) {
            final String name = matcher.group(matcher.groupCount());
            final String line = matcher.group();
            int indent = 0;
            while (indent < line.length() && Character.isWhitespace(line.charAt(indent))) {
                indent++;
            }
            out.add(new String[] {name, Integer.toString(indent), matcher.groupCount() > 1 ? matcher.group(1) : null});
        }
        return out;
    }

    /** The declarations at the smallest indentation of the file: its top level. */
    private List<String[]> topLevel(String text, Pattern pattern, boolean needExport) {
        final List<String[]> found = new ArrayList<>();
        for (final String[] declaration : all(text, pattern)) {
            if (needExport && declaration[2] == null) {
                continue;
            }
            found.add(declaration);
        }
        int minimum = Integer.MAX_VALUE;
        for (final String[] declaration : found) {
            minimum = Math.min(minimum, Integer.parseInt(declaration[1]));
        }
        final List<String[]> top = new ArrayList<>();
        for (final String[] declaration : found) {
            if (Integer.parseInt(declaration[1]) == minimum) {
                top.add(declaration);
            }
        }
        return top;
    }

    /** Elixir modules are compared by their full name; every other language by the name. */
    private String key(String name) {
        return name;
    }

    private String namespaceOf(String text) {
        if (dialect.namespace == null) {
            return "";
        }
        final Matcher matcher = dialect.namespace.matcher(text);
        return matcher.find() ? matcher.group(1) : "";
    }

    /** The namespace a file's top-level names live in. */
    private String scopeOf(String file, String namespace) {
        switch (dialect.scopeBy) {
            case "namespace":
                return namespace;
            case "directory":
                return file.contains("/") ? file.substring(0, file.lastIndexOf('/')) : "";
            case "first":
                return file.contains("/") ? file.substring(0, file.indexOf('/')) : "";
            case "module":
                final String[] parts = file.split("/", -1);
                return parts.length > 2 ? parts[0] + "/" + parts[1] : parts[0];
            default:
                return "";
        }
    }

    private static String displayScope(String scope) {
        return scope.isEmpty() ? "the SDK" : scope;
    }

    /** Drops the text of string literals, which name an operation or a field and never a type. */
    private static String withoutStrings(String text) {
        return STRING_LITERAL.matcher(text).replaceAll("\"\"");
    }

    private static final Pattern STRING_LITERAL =
            Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*'");

    /** Drops whole-line comments, so a name written only in prose is not a use. */
    private static String withoutComments(String text) {
        final StringBuilder out = new StringBuilder();
        boolean block = false;
        for (final String line : text.split("\n", -1)) {
            final String trimmed = line.trim();
            if (block) {
                if (trimmed.contains("*/")) {
                    block = false;
                }
                out.append('\n');
                continue;
            }
            if (trimmed.startsWith("/*")) {
                block = !trimmed.contains("*/");
                out.append('\n');
                continue;
            }
            if (trimmed.startsWith("//")
                    || trimmed.startsWith("*")
                    || (trimmed.startsWith("#") && !trimmed.startsWith("#["))) {
                out.append('\n');
                continue;
            }
            out.append(line).append('\n');
        }
        return out.toString();
    }
}

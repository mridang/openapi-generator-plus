package io.github.mridang.codegen.generators.helpers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
 * A cheap static check that every local file a generated SDK imports, exports, includes or
 * requires exists in the output. Nothing is compiled and nothing is run.
 *
 * <p>Each language has its own rule for what counts as a local reference and where it resolves.
 * Only references that can be decided from the text alone are checked: a reference to an external
 * package, to the standard library or to a third-party gem is skipped, never guessed at.
 */
public final class GeneratedReferenceChecker {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Pattern DART_DIRECTIVE =
            Pattern.compile("^\\s*(?:import|export|part)\\s+['\"]([^'\"]+)['\"]", Pattern.MULTILINE);
    private static final Pattern RUST_MOD =
            Pattern.compile(
                    "^\\s*(?:pub(?:\\([^)]*\\))?\\s+)?mod\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*;",
                    Pattern.MULTILINE);
    private static final Pattern PHP_USE =
            Pattern.compile("^use\\s+([A-Za-z_\\\\][^;{]*?)\\s*;", Pattern.MULTILINE);
    private static final Pattern NODE_SPECIFIER =
            Pattern.compile(
                    "(?:\\bfrom\\s+|^\\s*import\\s+|\\bimport\\(\\s*|\\brequire\\(\\s*)['\"]([^'\"]+)['\"]",
                    Pattern.MULTILINE);
    private static final Pattern PY_RELATIVE =
            Pattern.compile("^\\s*from\\s+(\\.+)([A-Za-z_][\\w.]*)?\\s+import\\b", Pattern.MULTILINE);
    private static final Pattern PY_ABSOLUTE =
            Pattern.compile(
                    "^\\s*(?:from\\s+([A-Za-z_][\\w.]*)\\s+import\\b|import\\s+([A-Za-z_][\\w.]*))",
                    Pattern.MULTILINE);
    private static final Pattern GO_IMPORT =
            Pattern.compile(
                    "^\\s*(?:import\\s+)?(?:[A-Za-z_]\\w*\\s+|\\.\\s+|_\\s+)?\"([^\"]+)\"\\s*$",
                    Pattern.MULTILINE);
    private static final Pattern JAVA_IMPORT =
            Pattern.compile("^\\s*import\\s+(?:static\\s+)?([^;]+?)\\s*;", Pattern.MULTILINE);
    private static final Pattern KOTLIN_IMPORT =
            Pattern.compile("^\\s*import\\s+(\\S+?)(?:\\s+as\\s+\\w+)?\\s*$", Pattern.MULTILINE);
    private static final Pattern CS_NAMESPACE =
            Pattern.compile("^\\s*namespace\\s+([\\w.]+)", Pattern.MULTILINE);
    private static final Pattern CS_USING =
            Pattern.compile("^\\s*using\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern CSPROJ_ITEM =
            Pattern.compile("<(?:Compile|None|Content|EmbeddedResource)\\s+Include=\"([^\"*]+)\"");
    private static final Pattern RUBY_REQUIRE_RELATIVE =
            Pattern.compile("^\\s*require_relative\\s+['\"]([^'\"]+)['\"]", Pattern.MULTILINE);
    private static final Pattern RUBY_REQUIRE =
            Pattern.compile("^\\s*require\\s+['\"]([^'\"]+)['\"]", Pattern.MULTILINE);
    private static final Pattern EX_DEFMODULE =
            Pattern.compile("^\\s*defmodule\\s+([A-Z][\\w.]*)", Pattern.MULTILINE);
    private static final Pattern EX_REFERENCE =
            Pattern.compile("^\\s*(?:alias|import|use|require)\\s+([A-Z][\\w.]*)", Pattern.MULTILINE);
    private static final Pattern SWIFT_PATH = Pattern.compile("\\bpath:\\s*\"([^\"]+)\"");

    private final String generator;
    private final Set<String> files = new TreeSet<>();
    private final Map<String, String> texts = new TreeMap<>();
    private final List<String> problems = new ArrayList<>();

    private GeneratedReferenceChecker(String generator, Path root) throws IOException {
        this.generator = generator;
        try (Stream<Path> walk = Files.walk(root)) {
            for (final Path file : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                final String relative = root.relativize(file).toString().replace('\\', '/');
                files.add(relative);
                try {
                    texts.put(relative, Files.readString(file, StandardCharsets.UTF_8));
                } catch (IOException notUtf8Text) {
                    /* Binary artefacts hold no references to check. */
                }
            }
        }
    }

    /**
     * Checks the local references of one generated SDK.
     *
     * @param generator the registered generator name, e.g. {@code dart-plus}
     * @param root the generated output directory
     * @return one line per reference that does not resolve; empty when every reference resolves
     * @throws IOException if the output cannot be read
     */
    public static List<String> check(String generator, Path root) throws IOException {
        final GeneratedReferenceChecker checker = new GeneratedReferenceChecker(generator, root);
        switch (generator) {
            case "dart-plus":
                checker.checkDart();
                break;
            case "rust-plus":
                checker.checkRust();
                break;
            case "php-plus":
                checker.checkPhp();
                break;
            case "node-plus":
                checker.checkNode();
                break;
            case "python-plus":
                checker.checkPython();
                break;
            case "go-plus":
                checker.checkGo();
                break;
            case "java-plus":
                checker.checkJava();
                break;
            case "kotlin-plus":
                checker.checkKotlin();
                break;
            case "csharp-plus":
                checker.checkCSharp();
                break;
            case "ruby-plus":
                checker.checkRuby();
                break;
            case "elixir-plus":
                checker.checkElixir();
                break;
            case "swift-plus":
                checker.checkSwift();
                break;
            default:
                throw new IllegalArgumentException("no reference rules for " + generator);
        }
        return checker.problems;
    }

    private void checkDart() {
        final Matcher name = Pattern.compile("(?m)^name:\\s*(\\S+)").matcher(text("pubspec.yaml"));
        final String pkg = name.find() ? name.group(1) : null;
        for (final String file : filesEnding(".dart")) {
            for (final String spec : captures(DART_DIRECTIVE, file)) {
                if (spec.startsWith("dart:")) {
                    continue;
                }
                String target;
                if (spec.startsWith("package:")) {
                    final String rest = spec.substring("package:".length());
                    final int slash = rest.indexOf('/');
                    if (pkg == null || slash < 0 || !rest.substring(0, slash).equals(pkg)) {
                        continue;
                    }
                    target = resolve("lib", rest.substring(slash + 1));
                } else {
                    target = resolve(dirOf(file), spec);
                }
                requireFile(file, spec, target);
            }
        }
    }

    private void checkRust() {
        for (final String file : filesEnding(".rs")) {
            final String stem = baseName(file);
            final String moduleDir =
                    stem.equals("lib") || stem.equals("main") || stem.equals("mod")
                            ? dirOf(file)
                            : join(dirOf(file), stem);
            for (final String module : captures(RUST_MOD, file)) {
                final String flat = join(moduleDir, module + ".rs");
                final String nested = join(moduleDir, module + "/mod.rs");
                if (!files.contains(flat) && !files.contains(nested)) {
                    problem(file, "mod " + module + "; has no " + flat + " or " + nested);
                }
            }
        }
    }

    private void checkPhp() {
        final Map<String, String> psr4 = new TreeMap<>();
        try {
            final JsonNode composer = JSON.readTree(text("composer.json"));
            for (final String section : List.of("autoload", "autoload-dev")) {
                composer
                        .path(section)
                        .path("psr-4")
                        .properties()
                        .forEach(
                                entry ->
                                        psr4.put(
                                                stripTrailing(entry.getKey(), '\\'),
                                                stripTrailing(entry.getValue().asText(), '/')));
            }
        } catch (IOException malformed) {
            problem("composer.json", "cannot be parsed: " + malformed.getMessage());
            return;
        }
        for (final String file : filesEnding(".php")) {
            for (String name : captures(PHP_USE, file)) {
                name = name.replaceAll("\\s+as\\s+\\w+$", "").replaceFirst("^\\\\", "");
                if (name.contains(" ")) {
                    continue;
                }
                String prefix = null;
                String dir = null;
                for (final Map.Entry<String, String> mapping : psr4.entrySet()) {
                    final String candidate = mapping.getKey();
                    if (name.startsWith(candidate + "\\")
                            && (prefix == null || candidate.length() > prefix.length())) {
                        prefix = candidate;
                        dir = mapping.getValue();
                    }
                }
                if (prefix != null && dir != null) {
                    final String relative = name.substring(prefix.length() + 1).replace('\\', '/');
                    requireFile(file, "use " + name, join(dir, relative + ".php"));
                }
            }
        }
    }

    private void checkNode() {
        for (final String file : filesEnding(".ts", ".tsx", ".js", ".jsx", ".mjs", ".cjs")) {
            for (final String spec : captures(NODE_SPECIFIER, file)) {
                if (!spec.startsWith("./") && !spec.startsWith("../")) {
                    continue;
                }
                final String base = resolve(dirOf(file), spec);
                if (base == null) {
                    problem(file, "'" + spec + "' leaves the output directory");
                    continue;
                }
                final String stem = base.replaceAll("\\.(?:m|c)?jsx?$", "");
                final List<String> candidates =
                        List.of(
                                base,
                                base + ".ts",
                                base + ".tsx",
                                base + ".js",
                                base + ".mjs",
                                base + ".cjs",
                                base + "/index.ts",
                                base + "/index.js",
                                stem + ".ts",
                                stem + ".tsx");
                if (candidates.stream().noneMatch(files::contains)) {
                    problem(file, "'" + spec + "' does not resolve to a file in the output");
                }
            }
        }
    }

    private void checkPython() {
        final Set<String> packages = new TreeSet<>();
        for (final String file : files) {
            if (file.endsWith("/__init__.py") && file.indexOf('/') == file.lastIndexOf('/')) {
                packages.add(file.substring(0, file.indexOf('/')));
            }
        }
        for (final String file : filesEnding(".py")) {
            final Matcher relative = PY_RELATIVE.matcher(text(file));
            while (relative.find()) {
                String base = dirOf(file);
                for (int level = 1; level < relative.group(1).length(); level++) {
                    base = dirOf(base);
                }
                final String name = relative.group(2);
                if (name == null) {
                    requireFile(file, relative.group(0).trim(), join(base, "__init__.py"));
                } else {
                    final String target = join(base, name.replace('.', '/'));
                    if (!files.contains(target + ".py") && !files.contains(target + "/__init__.py")) {
                        problem(file, "'from " + relative.group(1) + name + "' has no module in the output");
                    }
                }
            }
            final Matcher absolute = PY_ABSOLUTE.matcher(text(file));
            while (absolute.find()) {
                final String name = absolute.group(1) != null ? absolute.group(1) : absolute.group(2);
                if (!packages.contains(name.split("\\.", -1)[0])) {
                    continue;
                }
                final String target = name.replace('.', '/');
                if (!files.contains(target + ".py") && !files.contains(target + "/__init__.py")) {
                    problem(file, "'" + name + "' has no module in the output");
                }
            }
        }
    }

    private void checkGo() {
        for (final String goMod : filesNamed("go.mod")) {
            final Matcher module = Pattern.compile("(?m)^module\\s+(\\S+)").matcher(text(goMod));
            if (!module.find()) {
                problem(goMod, "declares no module path");
                continue;
            }
            final String path = module.group(1);
            final String root = dirOf(goMod);
            for (final String file : filesEnding(".go")) {
                if (!root.isEmpty() && !file.startsWith(root + "/")) {
                    continue;
                }
                for (final String imported : captures(GO_IMPORT, file)) {
                    if (!imported.equals(path) && !imported.startsWith(path + "/")) {
                        continue;
                    }
                    final String packageDir =
                            join(root, imported.equals(path) ? "" : imported.substring(path.length() + 1));
                    final boolean hasPackage =
                            files.stream()
                                    .anyMatch(f -> f.endsWith(".go") && dirOf(f).equals(packageDir));
                    if (!hasPackage) {
                        problem(file, "import \"" + imported + "\" has no Go package at " + packageDir);
                    }
                }
            }
        }
    }

    private void checkJava() {
        for (final String file : filesEnding(".java")) {
            for (final String raw : captures(JAVA_IMPORT, file)) {
                String name = raw.replaceAll("\\s+", "");
                final boolean wildcard = name.endsWith(".*");
                if (wildcard) {
                    name = name.substring(0, name.length() - 2);
                }
                if (!isLocal(name)) {
                    continue;
                }
                final String[] segments = name.split("\\.", -1);
                if (Arrays.stream(segments).anyMatch(String::isEmpty)) {
                    problem(file, "import " + raw + " is malformed: an empty package segment");
                } else if (segments.length < 2 && !wildcard) {
                    problem(file, "import " + raw + " names no package, which Java cannot import");
                } else if (wildcard) {
                    final String dir = String.join("/", segments);
                    if (files.stream().noneMatch(f -> ("/" + f).contains("/" + dir + "/"))) {
                        problem(file, "import " + raw + " has no directory in the output");
                    }
                } else {
                    boolean found = false;
                    for (int k = segments.length; k >= 2 && !found; k--) {
                        final String candidate = String.join("/", Arrays.copyOf(segments, k)) + ".java";
                        found = files.stream().anyMatch(f -> f.equals(candidate) || f.endsWith("/" + candidate));
                    }
                    if (!found) {
                        problem(file, "import " + raw + " has no .java file in the output");
                    }
                }
            }
        }
    }

    private void checkKotlin() {
        final List<String> kotlinFiles = filesEnding(".kt");
        for (final String file : kotlinFiles) {
            for (final String raw : captures(KOTLIN_IMPORT, file)) {
                String name = raw;
                final boolean wildcard = name.endsWith(".*");
                if (wildcard) {
                    name = name.substring(0, name.length() - 2);
                }
                if (!isLocal(name)) {
                    continue;
                }
                final String[] segments = name.split("\\.", -1);
                if (Arrays.stream(segments).anyMatch(String::isEmpty)) {
                    problem(file, "import " + raw + " is malformed: an empty package segment");
                    continue;
                }
                final String last = segments[segments.length - 1];
                final String dir = String.join("/", segments);
                final String packageDir = wildcard || segments.length == 1 ? dir : String.join("/", Arrays.copyOf(segments, segments.length - 1));
                if (segments.length > 1 || wildcard) {
                    final boolean hasDirectory =
                            kotlinFiles.stream()
                                    .anyMatch(f -> ("/" + dirOf(f) + "/").endsWith("/" + packageDir + "/"));
                    if (!hasDirectory) {
                        problem(file, "import " + raw + " has no package directory in the output");
                        continue;
                    }
                }
                if (!wildcard && Character.isUpperCase(last.charAt(0))) {
                    final Pattern declaration =
                            Pattern.compile("\\b(?:class|object|interface|typealias)\\s+" + Pattern.quote(last) + "\\b");
                    final boolean declared =
                            kotlinFiles.stream().anyMatch(f -> declaration.matcher(text(f)).find())
                                    || files.stream().anyMatch(f -> f.endsWith("/" + last + ".kt") || f.equals(last + ".kt"));
                    if (!declared) {
                        problem(file, "import " + raw + " names no declaration in the output");
                    }
                }
            }
        }
    }

    private void checkCSharp() {
        final Set<String> declared = new TreeSet<>();
        for (final String file : filesEnding(".cs")) {
            declared.addAll(captures(CS_NAMESPACE, file));
        }
        final Set<String> roots = new TreeSet<>();
        declared.forEach(ns -> roots.add(ns.split("\\.", -1)[0]));
        for (final String file : filesEnding(".cs")) {
            for (final String namespace : captures(CS_USING, file)) {
                if (!declared.contains(namespace) && roots.contains(namespace.split("\\.", -1)[0])) {
                    problem(file, "using " + namespace + " names no namespace in the output");
                }
            }
        }
        for (final String project : filesEnding(".csproj")) {
            for (final String item : captures(CSPROJ_ITEM, project)) {
                requireFile(project, item, resolve(dirOf(project), item.replace('\\', '/')));
            }
        }
    }

    private void checkRuby() {
        final Set<String> libTop = new TreeSet<>();
        for (final String file : files) {
            if (file.startsWith("lib/")) {
                libTop.add(stripSuffix(file.substring("lib/".length()).split("/", -1)[0], ".rb"));
            }
        }
        for (final String file : filesEnding(".rb")) {
            for (final String spec : captures(RUBY_REQUIRE_RELATIVE, file)) {
                requireFile(file, spec, resolve(dirOf(file), withSuffix(spec, ".rb")));
            }
            for (final String spec : captures(RUBY_REQUIRE, file)) {
                if (libTop.contains(spec.split("/", -1)[0])) {
                    requireFile(file, spec, "lib/" + withSuffix(spec, ".rb"));
                }
            }
        }
    }

    private void checkElixir() {
        final Set<String> declared = new TreeSet<>();
        final List<String> elixirFiles = new ArrayList<>(filesEnding(".ex", ".exs"));
        for (final String file : elixirFiles) {
            declared.addAll(captures(EX_DEFMODULE, file));
        }
        final Set<String> roots = new TreeSet<>();
        declared.forEach(module -> roots.add(module.split("\\.", -1)[0]));
        for (final String file : elixirFiles) {
            for (final String module : captures(EX_REFERENCE, file)) {
                if (!module.endsWith(".") && roots.contains(module.split("\\.", -1)[0]) && !declared.contains(module)) {
                    problem(file, module + " is referenced but no defmodule in the output declares it");
                }
            }
        }
    }

    private void checkSwift() {
        for (final String manifest : filesNamed("Package.swift")) {
            for (final String path : captures(SWIFT_PATH, manifest)) {
                final String target = resolve(dirOf(manifest), path);
                if (target == null || files.stream().noneMatch(f -> f.startsWith(target + "/"))) {
                    problem(manifest, "target path \"" + path + "\" has no directory in the output");
                }
            }
        }
    }

    /**
     * Whether an import names a package of this SDK rather than an external one. The SDK's own
     * packages are under {@code org.openapitools}. A name with no dot, or with an empty first
     * segment, cannot be a standard or third-party package, so it is local and gets checked.
     */
    private static boolean isLocal(String name) {
        final String[] segments = name.split("\\.", -1);
        return name.startsWith("org.openapitools.") || segments.length == 1 || segments[0].isEmpty();
    }

    private void requireFile(String file, String spec, @Nullable String target) {
        if (target == null || !files.contains(target)) {
            problem(file, "'" + spec + "' does not resolve to a file in the output");
        }
    }

    private void problem(String file, String message) {
        problems.add("  " + generator + ": " + file + ": " + message);
    }

    private String text(String file) {
        return texts.getOrDefault(file, "");
    }

    private List<String> captures(Pattern pattern, String file) {
        final List<String> found = new ArrayList<>();
        final Matcher matcher = pattern.matcher(text(file));
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    private List<String> filesEnding(String... suffixes) {
        final List<String> matching = new ArrayList<>();
        for (final String file : files) {
            for (final String suffix : suffixes) {
                if (file.endsWith(suffix)) {
                    matching.add(file);
                    break;
                }
            }
        }
        return matching;
    }

    private List<String> filesNamed(String name) {
        final List<String> matching = new ArrayList<>();
        for (final String file : files) {
            if (file.equals(name) || file.endsWith("/" + name)) {
                matching.add(file);
            }
        }
        return matching;
    }

    /** Joins {@code relative} onto {@code base} and removes {@code .} and {@code ..}. */
    @Nullable
    static String resolve(String base, String relative) {
        final List<String> parts = new ArrayList<>();
        for (final String segment : join(base, relative).split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                if (parts.isEmpty()) {
                    return null;
                }
                parts.remove(parts.size() - 1);
            } else {
                parts.add(segment);
            }
        }
        return String.join("/", parts);
    }

    private static String join(String dir, String name) {
        return dir.isEmpty() ? name : dir + "/" + name;
    }

    private static String dirOf(String path) {
        final int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    private static String baseName(String path) {
        final String name = path.substring(path.lastIndexOf('/') + 1);
        return name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
    }

    private static String withSuffix(String spec, String suffix) {
        return spec.endsWith(suffix) ? spec : spec + suffix;
    }

    private static String stripSuffix(String value, String suffix) {
        return value.endsWith(suffix) ? value.substring(0, value.length() - suffix.length()) : value;
    }

    private static String stripTrailing(String value, char trailing) {
        String result = value;
        while (result.endsWith(String.valueOf(trailing))) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}

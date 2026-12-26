package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.GenerationPool;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.annotation.Nullable;

/**
 * Splits the crate of a very large Rust SDK into a workspace, once its files are written: the models go
 * into crates of at most a few thousand models each (see {@link RustModelChunks}), the modules the models
 * read go into one core crate, and the SDK crate keeps everything else and re-exports both, so every public
 * path stays the one a single crate would have. A model file is moved as it is: the crate that holds it
 * re-exports the core modules and the models of the crates before it at its root, so {@code crate::date_time}
 * and {@code super::Pet} still name the same items.
 */
final class RustWorkspaceLayout {

    /** The pattern of the model files of a split SDK, relative to its root. */
    static final String MODEL_CRATE_SOURCES = "crates/models_*/src/**";

    /** A character a module path cannot hold. */
    private static final Pattern NOT_A_PATH_CHARACTER = Pattern.compile("[^a-z_0-9:]");

    /** What separates the modules of a path. */
    private static final Pattern PATH_SEPARATOR = Pattern.compile("::");

    private static final Pattern DECLARED = Pattern.compile("(?m)^pub (?:struct|enum|type|trait) ([A-Za-z0-9_]+)");
    private static final Pattern SIBLING = Pattern.compile("super::([A-Za-z0-9_]+)");
    private static final Pattern CRATE_PATH = Pattern.compile("crate::[a-z_0-9:]+");
    private static final Pattern NAME = Pattern.compile("[a-z_0-9]+");
    private static final String BASE64 = "base64_serde";

    /** The private modules only the core reads, which the SDK crate does not import again. */
    private static final Set<String> READ_BY_THE_CORE_ALONE = Set.of("decode_path");

    private RustWorkspaceLayout() {}

    /** One line of a module index: its visibility, whether it declares or re-exports, and the module it names. */
    private record Declaration(String visibility, String kind, String name, String rest) {
        @Nullable
        static Declaration of(String line) {
            String visibility = "";
            String text = line;
            for (final String prefix : List.of("pub(crate) ", "pub ")) {
                if (text.startsWith(prefix)) {
                    visibility = prefix;
                    text = text.substring(prefix.length());
                    break;
                }
            }
            for (final String kind : List.of("mod", "use")) {
                if (text.startsWith(kind + " ")) {
                    final String after = text.substring(kind.length() + 1);
                    int end = 0;
                    while (end < after.length() && (Character.isLowerCase(after.charAt(end)) || Character.isDigit(after.charAt(end)) || after.charAt(end) == '_')) {
                        end++;
                    }
                    if (end > 0 && NAME.matcher(after.substring(0, end)).matches()) {
                        return new Declaration(visibility, kind, after.substring(0, end), after.substring(end));
                    }
                }
            }
            return null;
        }
    }

    /**
     * Splits the crate under {@code out} when its models need more than one crate.
     *
     * @param out the output directory of the SDK
     * @param maxInOneCrate the most models that stay one crate
     * @param perCrate the size a crate is filled to
     * @param render renders a template of the {@code workspace} directory from a context
     * @return whether the crate was split
     */
    static boolean split(
            Path out, int maxInOneCrate, int perCrate, BiFunction<String, Map<String, Object>, String> render) {
        try {
            return new Split(out, maxInOneCrate, perCrate, render).run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final class Split {
        private final Path out;
        private final Path src;
        private final int maxInOneCrate;
        private final int perCrate;
        private final BiFunction<String, Map<String, Object>, String> render;
        private String crateName = "";
        private String version = "1.0.0";
        private String rustVersion = "";

        Split(Path out, int maxInOneCrate, int perCrate, BiFunction<String, Map<String, Object>, String> render) {
            this.out = out;
            this.src = out.resolve("src");
            this.maxInOneCrate = maxInOneCrate;
            this.perCrate = perCrate;
            this.render = render;
        }

        boolean run() throws IOException {
            final Path models = src.resolve("models");
            if (!Files.isDirectory(models)) {
                return false;
            }
            final List<String> stems = modelStems(models);
            final Map<String, String> text = new HashMap<>();
            final Map<String, String> declaredIn = new HashMap<>();
            // The files do not depend on each other: the pool reads and matches them, and the maps are filled
            // here in the order of the stems, so the first file that declares a name is the one that is kept.
            final List<Model> read = GenerationPool.shared().map(stems, stem -> model(models.resolve(stem + ".rs")));
            for (int i = 0; i < stems.size(); i++) {
                final String stem = stems.get(i);
                text.put(stem, read.get(i).content());
                for (final String declared : read.get(i).declared()) {
                    declaredIn.putIfAbsent(declared, stem);
                }
            }
            final Map<String, Set<String>> dependencies = new TreeMap<>();
            final List<Set<String>> needed = GenerationPool.shared().map(
                    stems, stem -> siblings(stem, Objects.requireNonNull(text.get(stem)), declaredIn));
            for (int i = 0; i < stems.size(); i++) {
                dependencies.put(stems.get(i), needed.get(i));
            }
            final List<List<String>> chunks = RustModelChunks.plan(dependencies, maxInOneCrate, perCrate);
            if (chunks.size() < 2) {
                return false;
            }
            readManifest();
            final String shared = sharedManifestTables();
            final Set<String> coreFiles = coreFiles(text);
            writeCore(coreFiles, shared);
            final List<Set<Integer>> needs = RustModelChunks.crateDependencies(chunks, dependencies);
            final List<Map<String, Object>> crates = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++) {
                final String name = crateName + "_models_" + (i + 1);
                final Path dir = out.resolve("crates").resolve("models_" + (i + 1));
                Files.createDirectories(dir.resolve("src"));
                for (final String stem : chunks.get(i)) {
                    Files.move(models.resolve(stem + ".rs"), dir.resolve("src").resolve(stem + ".rs"));
                }
                final Map<String, Object> ctx = context(name, shared);
                ctx.put("modules", chunks.get(i).stream().map(s -> row("name", s)).toList());
                ctx.put("coreModules", names(usedBy(chunks.get(i), text)));
                ctx.put("base64CoreNames", OptionalBlock.of(base64Used(chunks.get(i), text) ? ctx.get("coreName") : null));
                ctx.put("earlierCrates", needs.get(i).stream()
                        .map(j -> row("name", crateName + "_models_" + (j + 1), "dir", "models_" + (j + 1)))
                        .toList());
                Files.writeString(dir.resolve("Cargo.toml"), render.apply("workspace/chunk_cargo_toml.mustache", ctx));
                Files.writeString(dir.resolve("src").resolve("lib.rs"), render.apply("workspace/chunk_lib.mustache", ctx));
                crates.add(row("name", name, "dir", "models_" + (i + 1)));
            }
            finishRoot(crates);
            return true;
        }

        /** A model file: its text and the names of the public types it declares, in the order it declares them. */
        private record Model(String content, List<String> declared) { }

        private static Model model(Path file) {
            final String content;
            try {
                content = Files.readString(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            final List<String> declared = new ArrayList<>();
            final Matcher m = DECLARED.matcher(content);
            while (m.find()) {
                declared.add(m.group(1));
            }
            return new Model(content, declared);
        }

        /** The other model files the text of one file refers to. */
        private static Set<String> siblings(String stem, String content, Map<String, String> declaredIn) {
            final Set<String> needs = new TreeSet<>();
            final Matcher m = SIBLING.matcher(content);
            while (m.find()) {
                final String file = declaredIn.get(m.group(1));
                if (file != null && !file.equals(stem)) {
                    needs.add(file);
                }
            }
            return needs;
        }

        private List<String> modelStems(Path models) throws IOException {
            final List<String> stems = new ArrayList<>();
            try (Stream<Path> files = Files.list(models)) {
                files.map(p -> Objects.requireNonNull(p.getFileName()).toString())
                        .filter(n -> n.endsWith(".rs") && !n.equals("mod.rs") && !n.equals(BASE64 + ".rs"))
                        .map(n -> n.substring(0, n.length() - 3))
                        .sorted()
                        .forEach(stems::add);
            }
            return stems;
        }

        private void finishRoot(List<Map<String, Object>> crates) throws IOException {
            final Map<String, Object> ctx = context(crateName, "");
            ctx.put("modelCrates", crates);
            Files.writeString(
                    src.resolve("models").resolve("mod.rs"), render.apply("workspace/root_models_mod.mustache", ctx));
            Files.writeString(
                    out.resolve("Cargo.toml"),
                    Files.readString(out.resolve("Cargo.toml"), StandardCharsets.UTF_8)
                            + "\n"
                            + render.apply("workspace/root_cargo_toml.mustache", ctx));
            rewriteLib();
            rewriteErrors();
        }

        private Map<String, Object> context(String name, String shared) {
            final Map<String, Object> ctx = new HashMap<>();
            ctx.put("crateName", name);
            ctx.put("version", version);
            ctx.put("rustVersionValues", OptionalBlock.of(rustVersion.isEmpty() ? null : rustVersion));
            ctx.put("rustVersion", rustVersion);
            ctx.put("sharedTables", shared);
            ctx.put("coreName", crateName + "_core");
            return ctx;
        }

        private static Map<String, Object> row(String key, Object value) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put(key, value);
            return row;
        }

        private static Map<String, Object> row(String k1, Object v1, String k2, Object v2) {
            final Map<String, Object> row = row(k1, v1);
            row.put(k2, v2);
            return row;
        }

        private static List<Map<String, Object>> names(Set<String> values) {
            return values.stream().map(v -> row("name", v)).toList();
        }

        private void readManifest() throws IOException {
            for (final String line : Files.readAllLines(out.resolve("Cargo.toml"), StandardCharsets.UTF_8)) {
                final String t = line.trim();
                if (t.equals("[dependencies]")) {
                    break;
                }
                if (t.startsWith("name = ") && crateName.isEmpty()) {
                    crateName = t.substring(7).replace("\"", "");
                } else if (t.startsWith("version = ")) {
                    version = t.substring(10).replace("\"", "");
                } else if (t.startsWith("rust-version = ")) {
                    rustVersion = t.substring(15).replace("\"", "");
                }
            }
        }

        /** The lint and dependency tables of the SDK manifest, which the core and model crates need as well. */
        private String sharedManifestTables() throws IOException {
            final StringBuilder shared = new StringBuilder();
            final List<String> pending = new ArrayList<>();
            boolean keep = false;
            for (final String line : Files.readAllLines(out.resolve("Cargo.toml"), StandardCharsets.UTF_8)) {
                if (line.startsWith("[")) {
                    keep = line.equals("[lints.clippy]") || line.equals("[dependencies]");
                    if (keep) {
                        pending.forEach(p -> shared.append(p).append('\n'));
                    }
                    pending.clear();
                }
                if (keep) {
                    shared.append(line).append('\n');
                } else if (line.startsWith("#") || (line.isBlank() && !pending.isEmpty())) {
                    pending.add(line);
                } else {
                    pending.clear();
                }
            }
            return shared.toString();
        }

        /**
         * The files the models read, as paths under {@code src}: the modules their {@code crate::} paths name,
         * and every module those name, so the core crate never needs the models back.
         */
        private Set<String> coreFiles(Map<String, String> text) throws IOException {
            final Deque<String> todo = new ArrayDeque<>();
            for (final String content : text.values()) {
                queue(todo, content);
            }
            todo.push(BASE64);
            // It implements the trait of the core for the exception types of the core, which only the core can do.
            todo.push("errors::api_error_info");
            final Set<String> seen = new HashSet<>();
            final Set<String> files = new TreeSet<>();
            while (!todo.isEmpty()) {
                final String module = todo.pop();
                if (!seen.add(module)) {
                    continue;
                }
                final String file = fileOf(module);
                if (file == null) {
                    continue;
                }
                files.add(file);
                queue(todo, Files.readString(src.resolve(file), StandardCharsets.UTF_8));
            }
            return files;
        }

        /** Queues every module path a text names with {@code crate::}, and each item of a braced list. */
        private static void queue(Deque<String> todo, String content) {
            final Matcher m = CRATE_PATH.matcher(content);
            while (m.find()) {
                String base = m.group().substring("crate::".length());
                while (base.endsWith(":")) {
                    base = base.substring(0, base.length() - 1);
                }
                if (m.end() >= content.length() || content.charAt(m.end()) != '{') {
                    todo.push(base);
                    continue;
                }
                int depth = 0;
                int close = m.end();
                while (close < content.length()) {
                    if (content.charAt(close) == '{') {
                        depth++;
                    } else if (content.charAt(close) == '}' && --depth == 0) {
                        break;
                    }
                    close++;
                }
                for (final String item : topLevelItems(content.substring(m.end() + 1, Math.min(close, content.length())))) {
                    todo.push(item.equals("self") ? base : base + "::" + item);
                }
            }
        }

        /** The first path segment of each item of a braced {@code use} list. */
        private static List<String> topLevelItems(String braced) {
            final List<String> items = new ArrayList<>();
            int depth = 0;
            final StringBuilder current = new StringBuilder();
            for (int position = 0; position < braced.length(); position++) {
                final char c = braced.charAt(position);
                if (c == '{') {
                    depth++;
                }
                if (c == '}') {
                    depth--;
                }
                if (c == ',' && depth == 0) {
                    items.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(c);
                }
            }
            items.add(current.toString());
            return items.stream()
                    .map(i -> NOT_A_PATH_CHARACTER.matcher(i.trim().split("\\{", -1)[0]).replaceAll(""))
                    .map(i -> i.endsWith("::") ? i.substring(0, i.length() - 2) : i)
                    .filter(i -> !i.isEmpty())
                    .toList();
        }

        /** The file of a module path, longest existing prefix first, relative to {@code src}; the models are not core. */
        @Nullable
        private String fileOf(String module) {
            if (module.equals(BASE64)) {
                return "models/" + BASE64 + ".rs";
            }
            final String[] parts = PATH_SEPARATOR.split(module, -1);
            for (int n = parts.length; n > 0; n--) {
                final String joined = String.join("/", java.util.Arrays.copyOf(parts, n));
                if (Files.isRegularFile(src.resolve(joined + ".rs"))) {
                    return joined + ".rs";
                }
                if (Files.isRegularFile(src.resolve(joined).resolve("mod.rs"))) {
                    return joined + "/mod.rs";
                }
            }
            return null;
        }

        private Set<String> usedBy(List<String> chunk, Map<String, String> text) {
            final Set<String> used = new TreeSet<>();
            for (final String stem : chunk) {
                final Matcher m = CRATE_PATH.matcher(Objects.requireNonNull(text.get(stem)));
                while (m.find()) {
                    used.add(PATH_SEPARATOR.split(m.group().substring("crate::".length()), -1)[0].replace(":", ""));
                }
            }
            return used;
        }

        private boolean base64Used(List<String> chunk, Map<String, String> text) {
            return chunk.stream().anyMatch(stem -> Objects.requireNonNull(text.get(stem)).contains("super::" + BASE64));
        }

        /**
         * Moves the core files into the core crate. A file that is a module of its own moves as it is; the
         * {@code errors} module moves only the files the core reads, with the lines of its index that name them.
         */
        private void writeCore(Set<String> files, String shared) throws IOException {
            final Path core = out.resolve("crates").resolve("core");
            Files.createDirectories(core.resolve("src"));
            final Set<String> topLevel = new TreeSet<>();
            for (final String file : files) {
                final String[] parts = file.split("/", -1);
                if (parts[0].equals("models")) {
                    Files.move(src.resolve(file), core.resolve("src").resolve(parts[1]));
                    topLevel.add(BASE64);
                    continue;
                }
                topLevel.add(parts[0].endsWith(".rs") ? parts[0].substring(0, parts[0].length() - 3) : parts[0]);
                if (parts.length > 1 && parts[0].equals("errors")) {
                    if (!parts[1].equals("mod.rs")) {
                        movedErrors.add(parts[1].substring(0, parts[1].length() - 3));
                    }
                    continue;
                }
                final Path target = core.resolve("src").resolve(file);
                Files.createDirectories(Objects.requireNonNull(target.getParent()));
                Files.move(src.resolve(file), target);
            }
            moveErrors(core);
            moved.addAll(topLevel);
            final Map<String, Object> ctx = context(crateName + "_core", shared);
            ctx.put("modules", names(topLevel));
            Files.writeString(core.resolve("Cargo.toml"), render.apply("workspace/core_cargo_toml.mustache", ctx));
            Files.writeString(core.resolve("src").resolve("lib.rs"), render.apply("workspace/core_lib.mustache", ctx));
            try (Stream<Path> walk = Files.walk(core.resolve("src"))) {
                for (final Path file : walk.filter(f -> f.toString().endsWith(".rs")).toList()) {
                    Files.writeString(
                            file,
                            Files.readString(file, StandardCharsets.UTF_8).replace("pub(crate)", "pub"),
                            StandardCharsets.UTF_8);
                }
            }
        }

        private final Set<String> moved = new TreeSet<>();
        private final Set<String> movedErrors = new TreeSet<>();

        /** Moves the error files the core reads, with the lines of {@code errors/mod.rs} that name them. */
        private void moveErrors(Path core) throws IOException {
            final Path errors = src.resolve("errors");
            if (movedErrors.isEmpty() || !Files.isRegularFile(errors.resolve("mod.rs"))) {
                return;
            }
            final Path target = core.resolve("src").resolve("errors");
            Files.createDirectories(target);
            final List<String> keep = new ArrayList<>();
            for (final String line : Files.readAllLines(errors.resolve("mod.rs"), StandardCharsets.UTF_8)) {
                final Declaration d = Declaration.of(line);
                if (d != null && movedErrors.contains(d.name())) {
                    keep.add(line);
                }
            }
            for (final String stem : movedErrors) {
                Files.move(errors.resolve(stem + ".rs"), target.resolve(stem + ".rs"));
            }
            Files.write(target.resolve("mod.rs"), keep, StandardCharsets.UTF_8);
        }

        /** The SDK crate declares no module that moved; it re-exports it from the core crate. */
        private void rewriteLib() throws IOException {
            final Path lib = src.resolve("lib.rs");
            final List<String> lines = new ArrayList<>();
            for (final String line : Files.readAllLines(lib, StandardCharsets.UTF_8)) {
                final Declaration d = Declaration.of(line);
                if (d != null && d.kind().equals("mod") && d.rest().equals(";") && moved.contains(d.name())
                        && !d.name().equals("errors")) {
                    if (!READ_BY_THE_CORE_ALONE.contains(d.name())) {
                        lines.add(d.visibility() + "use " + crateName + "_core::" + d.name() + ";");
                    }
                } else {
                    lines.add(line);
                }
            }
            Files.write(lib, lines, StandardCharsets.UTF_8);
        }

        private void rewriteErrors() throws IOException {
            final Path mod = src.resolve("errors").resolve("mod.rs");
            if (!Files.isRegularFile(mod)) {
                return;
            }
            final List<String> lines = new ArrayList<>();
            for (final String line : Files.readAllLines(mod, StandardCharsets.UTF_8)) {
                final Declaration d = Declaration.of(line);
                if (d != null && d.kind().equals("mod") && movedErrors.contains(d.name())) {
                    if (!d.visibility().isEmpty()) {
                        lines.add("pub use " + crateName + "_core::errors::" + d.name() + ";");
                    }
                } else {
                    lines.add(line);
                }
            }
            Files.write(mod, lines, StandardCharsets.UTF_8);
        }
    }
}

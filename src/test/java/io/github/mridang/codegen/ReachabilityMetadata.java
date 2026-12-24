package io.github.mridang.codegen;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Writes the metadata that tells GraalVM native-image what the generator reaches by reflection and which resources
 * it reads, for the Gradle task {@code refreshNativeMetadata}: {@code ReachabilityMetadata <agent-folder>
 * <output-file> <class-root>...}, where a class root is a jar or a folder of classes.
 *
 * <p>The tracing agent sees only what one run touches, and a document it never saw reaches other view classes and
 * other templates. So the metadata is the union of two parts. The closed part is every class a template, a script or
 * the document copier can meet and every folder of templates, listed from the class roots; it does not depend on a
 * document. The observed part is what the agent recorded about the libraries (Jackson, Logback, the parser).
 */
public final class ReachabilityMetadata {

    /**
     * The packages of the class roots whose classes are met by name or through a template, as path prefixes. Those of
     * Swagger are the document models and what Jackson makes from an annotation or a mix-in to read and write them.
     */
    private static final List<String> PACKAGES = List.of("io/github/mridang/codegen/", "org/openapitools/codegen/",
            "io/swagger/models/", "io/swagger/v3/core/", "io/swagger/v3/oas/models/", "io/swagger/v3/parser/");

    /** A folder of the upstream jar with the classes of Lombok, a compiler plugin, under another file name. */
    private static final String HIDDEN_CLASSES = "SCL.lombok";

    /** The JDK packages whose public types a normaliser script may use. */
    private static final List<String> SCRIPT_PACKAGES = List.of("java/util", "java/util/function", "java/util/stream");

    /** The JDK types a template or a script meets as a value, besides the collections. */
    private static final List<String> VALUES = List.of("java.lang.Boolean", "java.lang.Byte", "java.lang.CharSequence",
            "java.lang.Character", "java.lang.Comparable", "java.lang.Double", "java.lang.Enum", "java.lang.Float",
            "java.lang.Integer", "java.lang.Iterable", "java.lang.Long", "java.lang.Number", "java.lang.Object",
            "java.lang.Record", "java.lang.Short", "java.lang.String", "java.math.BigDecimal", "java.math.BigInteger",
            "java.net.URI", "java.net.URL", "java.time.LocalDate", "java.time.LocalDateTime",
            "java.time.OffsetDateTime", "java.time.ZonedDateTime", "org.slf4j.Logger",
            "ch.qos.logback.classic.Logger");

    private static final List<String> EVERY_MEMBER = List.of("allDeclaredConstructors", "allDeclaredFields",
            "allDeclaredMethods", "allPublicMethods");

    private static final ObjectMapper JSON = new ObjectMapper();

    private ReachabilityMetadata() {
    }

    /**
     * Writes the metadata.
     *
     * @param args the folder with one agent output folder per run, the file to write, and the class roots
     * @throws IOException when a file cannot be read or written
     */
    public static void main(String[] args) throws IOException {
        final List<Path> roots = new ArrayList<>();
        for (String root : Arrays.asList(args).subList(2, args.length)) {
            roots.add(Path.of(root));
        }
        final List<JsonNode> observed = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of(args[0]))) {
            for (Path file : files.filter(f -> f.endsWith("reachability-metadata.json")).sorted().toList()) {
                observed.add(JSON.readTree(file.toFile()));
            }
        }
        if (observed.isEmpty()) {
            throw new IllegalStateException("The agent wrote nothing under " + args[0]);
        }
        final Path output = Path.of(args[1]);
        Files.createDirectories(Objects.requireNonNull(output.getParent()));
        Files.writeString(output, render(types(roots), folders(roots), observed));
    }

    /**
     * Every class whose members are all registered.
     *
     * @param roots the jars and folders to list
     * @return the class names, sorted
     * @throws IOException when a root cannot be read
     */
    static Set<String> types(Collection<Path> roots) throws IOException {
        final Set<String> types = new TreeSet<>(VALUES);
        for (String file : files(roots)) {
            if (file.endsWith(".class") && !file.endsWith("-info.class")
                    && PACKAGES.stream().anyMatch(file::startsWith)) {
                types.add(className(file));
            }
        }
        final Path jdk = FileSystems.getFileSystem(URI.create("jrt:/")).getPath("modules", "java.base");
        for (String folder : SCRIPT_PACKAGES) {
            try (Stream<Path> files = Files.list(jdk.resolve(folder))) {
                files.map(file -> jdk.relativize(file).toString()).filter(file -> file.endsWith(".class"))
                        .map(ReachabilityMetadata::className).filter(ReachabilityMetadata::isMet).forEach(types::add);
            }
        }
        return types;
    }

    /**
     * Every folder of resources a generator reads: the folders at the top of a root that hold files and no class. A
     * package of a library is no such folder, or its class files would be put into the binary a second time.
     *
     * @param roots the jars and folders to list
     * @return the folder names, sorted
     * @throws IOException when a root cannot be read
     */
    static Set<String> folders(Collection<Path> roots) throws IOException {
        final Set<String> folders = new TreeSet<>();
        final Set<String> packages = new TreeSet<>(Set.of("META-INF", HIDDEN_CLASSES));
        for (String file : files(roots)) {
            final int slash = file.indexOf('/');
            if (slash > 0) {
                (file.endsWith(".class") ? packages : folders).add(file.substring(0, slash));
            }
        }
        folders.removeAll(packages);
        return folders;
    }

    /** A public type, or a collection, a map, an entry or an iterator of any visibility. */
    private static boolean isMet(String name) {
        try {
            final Class<?> type = Class.forName(name, false, null);
            return java.lang.reflect.Modifier.isPublic(type.getModifiers())
                    || Stream.of(Collection.class, Map.class, Map.Entry.class, java.util.Iterator.class)
                            .anyMatch(met -> met.isAssignableFrom(type));
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String className(String file) {
        return file.substring(0, file.length() - ".class".length()).replace('/', '.');
    }

    private static Set<String> files(Collection<Path> roots) throws IOException {
        final Set<String> files = new TreeSet<>();
        for (Path root : roots) {
            if (Files.isDirectory(root)) {
                files.addAll(filesUnder(root));
            } else {
                try (FileSystem jar = FileSystems.newFileSystem(root)) {
                    files.addAll(filesUnder(jar.getPath("/")));
                }
            }
        }
        return files;
    }

    private static List<String> filesUnder(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).map(file -> root.relativize(file).toString().replace('\\', '/'))
                    .toList();
        }
    }

    /**
     * The metadata as text, one entry on a line and sorted, so that a refresh shows as a readable difference.
     *
     * @param types the classes whose members are all registered
     * @param folders the folders whose files are all included
     * @param observed what the agent wrote, one document per run
     * @return the JSON document
     * @throws IOException when an entry cannot be written
     */
    static String render(Set<String> types, Set<String> folders, List<JsonNode> observed) throws IOException {
        final Map<String, ObjectNode> reflection = new TreeMap<>();
        for (String type : types) {
            final ObjectNode entry = JSON.createObjectNode().put("type", type);
            EVERY_MEMBER.forEach(flag -> entry.put(flag, true));
            reflection.put(JSON.writeValueAsString(entry.get("type")), entry);
        }
        for (String callback : callbacks(types)) {
            final ObjectNode proxy = JSON.createObjectNode();
            proxy.putObject("type").putArray("proxy").add(callback);
            reflection.put(JSON.writeValueAsString(proxy.get("type")), proxy);
        }
        final Set<String> resources = new TreeSet<>();
        for (String folder : folders) {
            resources.add(glob(folder + "/**"));
        }
        resources.add(glob("META-INF/services/*"));
        final Predicate<String> included = file -> file.startsWith("META-INF/services/")
                || (file.indexOf('/') > 0 && folders.contains(file.substring(0, file.indexOf('/'))));
        for (JsonNode document : observed) {
            for (JsonNode entry : document.path("reflection")) {
                final String type = JSON.writeValueAsString(entry.get("type"));
                if (!types.contains(entry.path("type").asText())) {
                    reflection.merge(type, entry.deepCopy(), ReachabilityMetadata::merge);
                }
            }
            for (JsonNode entry : document.path("resources")) {
                if (!included.test(entry.path("glob").asText())) {
                    resources.add(JSON.writeValueAsString(entry));
                }
            }
        }
        final List<String> lines = new ArrayList<>();
        for (ObjectNode entry : reflection.values()) {
            lines.add(JSON.writeValueAsString(entry));
        }
        return "{\n\"reflection\": [\n" + String.join(",\n", lines) + "\n],\n\"resources\": [\n"
                + String.join(",\n", resources) + "\n]\n}\n";
    }

    /**
     * The JDK interfaces of one method among the types. A script hands a JavaScript function to {@code forEach} or
     * {@code filter}, and the engine makes a proxy of the interface from it.
     */
    private static Set<String> callbacks(Set<String> types) {
        final Set<String> callbacks = new TreeSet<>();
        for (String type : types) {
            if (type.startsWith("java.")) {
                try {
                    if (Class.forName(type, false, null).isAnnotationPresent(FunctionalInterface.class)) {
                        callbacks.add(type);
                    }
                } catch (ClassNotFoundException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return callbacks;
    }

    private static String glob(String pattern) throws IOException {
        return JSON.writeValueAsString(JSON.createObjectNode().put("glob", pattern));
    }

    /** Adds the members one run reached to the ones another run reached, in a fixed order. */
    private static ObjectNode merge(ObjectNode into, ObjectNode more) {
        more.properties().forEach(property -> {
            if (property.getValue() instanceof ArrayNode added && into.get(property.getKey()) instanceof ArrayNode old) {
                final Map<String, JsonNode> members = new TreeMap<>();
                old.forEach(member -> members.put(member.toString(), member));
                added.forEach(member -> members.put(member.toString(), member));
                into.set(property.getKey(), JSON.createArrayNode().addAll(members.values()));
            } else {
                into.set(property.getKey(), property.getValue());
            }
        });
        return into;
    }
}

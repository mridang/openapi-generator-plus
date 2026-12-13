package io.github.mridang.codegen.generators.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Builds the import lines of one file from the type references the file prints. Each reference
 * resolves in this order: a generated model (its file line, when the language imports one), a library
 * identifier of {@link ModelDescriptor#importFor()} (its line, from the descriptor's import line form),
 * or a built-in name of {@link ModelDescriptor#builtinTypes()} (no line), or a path under one of the package roots
 * of {@link ModelDescriptor#qualifiedRoots()} (no line, the path names its type). Anything else is a defect in
 * the descriptor or in the reference and throws, naming the identifier, so no import is ever missing silently. A language
 * whose imports are grouped by module ({@link ModelDescriptor#importGroupLine()}) writes one line per module, names sorted.
 */
public final class ImportPlanner {

    /** The names and file names of the generated models a file may import. */
    public interface Targets {

        /** The name the model is printed with. */
        String name(ModelId id);

        /** The file the model is written to, without its directory. */
        String file(ModelId id);
    }

    /** Separates a library module from the name it exports, in a grouped library entry: {@code module#name}. */
    public static final String MODULE_SEPARATOR = "#";

    private final ModelDescriptor descriptor;
    private final Map<String, String> libraries;
    private final Map<String, String> lines;
    private final Targets targets;
    private final String base;

    /**
     * @param descriptor the language's rules, with its import table and import line form
     * @param base the base package that a {@code {base}} placeholder in the import table stands for
     * @param targets the names and files of the generated models
     */
    public ImportPlanner(ModelDescriptor descriptor, String base, Targets targets) {
        this.descriptor = descriptor;
        this.libraries = descriptor.importFor();
        this.lines = descriptor.importsFor(base);
        this.targets = targets;
        this.base = base;
    }

    /**
     * Plans the imports of a file.
     *
     * @throws IllegalStateException when a reference needs an identifier that is neither a generated model nor
     *     a library or built-in name of the language
     */
    public Plan plan(Collection<TypeRef> refs) {
        SortedSet<String> names = new TreeSet<>();
        SortedSet<String> out = new TreeSet<>();
        Map<String, SortedSet<String>> grouped = new TreeMap<>();
        for (TypeRef ref : refs) {
            for (ModelId id : ref.models()) {
                if (descriptor.generatedImportLine() != null) {
                    out.add(descriptor.generatedImportLine()
                            .replace("{base}", base)
                            .replace("{name}", targets.name(id))
                            .replace("{file}", targets.file(id)));
                }
            }
            for (String identifier : ref.identifiers()) {
                if (isQualified(identifier)) {
                    continue;
                }
                if (descriptor.builtinTypes().contains(identifier)
                        || descriptor.builtinTypes().contains(root(identifier))) {
                    continue;
                }
                String key = libraries.containsKey(identifier) ? identifier : root(identifier);
                if (libraries.containsKey(key)) {
                    names.add(libraries.get(key));
                    if (descriptor.importGroupLine() != null) {
                        String target = Objects.requireNonNull(lines.get(key));
                        int sep = target.indexOf(MODULE_SEPARATOR);
                        grouped.computeIfAbsent(target.substring(0, sep), m -> new TreeSet<>())
                                .add(target.substring(sep + MODULE_SEPARATOR.length()));
                    } else {
                        out.add(descriptor.importLine().replace("{0}", lines.get(key)));
                    }
                } else {
                    throw new IllegalStateException(descriptor.language() + " has no import or built-in name for '"
                            + identifier + "' in the type '" + ref.text() + "'");
                }
            }
        }
        String groupLine = descriptor.importGroupLine();
        for (Map.Entry<String, SortedSet<String>> group : grouped.entrySet()) {
            out.add(Objects.requireNonNull(groupLine)
                    .replace("{module}", group.getKey())
                    .replace("{names}", String.join(", ", group.getValue())));
        }
        return new Plan(names, new ArrayList<>(out));
    }

    /** A path under a package root the language writes in full, which names its own type. */
    private boolean isQualified(String path) {
        for (String root : descriptor.qualifiedRoots()) {
            String named = "{base}".equals(root) ? base : root;
            if (!named.isEmpty() && path.startsWith(named + ".")) {
                return true;
            }
        }
        return false;
    }

    /** The first segment of a dotted path, which names the package a path is read from. */
    private static String root(String path) {
        int dot = path.indexOf('.');
        return dot < 0 ? path : path.substring(0, dot);
    }

    /** The result of planning: the library names the descriptor's table gives, and the import lines in order. */
    public static final class Plan {

        private final SortedSet<String> libraries;
        private final List<String> lines;

        private Plan(SortedSet<String> libraries, List<String> lines) {
            this.libraries = libraries;
            this.lines = lines;
        }

        /** The import names of the library identifiers, as the descriptor's table holds them, sorted. */
        public SortedSet<String> libraries() {
            return libraries;
        }

        /** The import lines, sorted and without duplicates. */
        public List<String> lines() {
            return lines;
        }
    }
}

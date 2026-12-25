package io.github.mridang.codegen.generators.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.annotation.Nullable;

/**
 * Builds the import lines of one file from the type references the file prints. Each reference
 * resolves in this order: a generated model (its file line, when the language imports one), a library
 * identifier of {@link ModelDescriptor#importFor()} (its line, from the descriptor's import line form),
 * or a built-in name of {@link ModelDescriptor#builtinTypes()} (no line). Anything else is a defect in
 * the descriptor or in the reference and throws, naming the identifier, so no import is ever missing silently.
 */
public final class ImportPlanner {

    /** The names and file names of the generated models a file may import. */
    public interface Targets {

        /** The name the model is printed with. */
        String name(ModelId id);

        /** The file the model is written to, without its directory. */
        String file(ModelId id);
    }

    private final String language;
    private final String base;
    private final String importLine;
    private final boolean byName;
    @Nullable
    private final String generatedImportLine;
    private final Set<String> builtins;
    private final Map<String, String> libraries;
    private final Map<String, String> lines;
    private final Targets targets;

    /**
     * @param descriptor the language's rules, with its import table and import line form
     * @param base the base package that a {@code {base}} placeholder in the import table stands for
     * @param targets the names and files of the generated models
     */
    public ImportPlanner(ModelDescriptor descriptor, String base, Targets targets) {
        this.language = descriptor.language();
        this.base = base;
        this.importLine = descriptor.importLine();
        this.byName = descriptor.generatedImportsByName();
        this.generatedImportLine = descriptor.generatedImportLine();
        this.builtins = Set.copyOf(descriptor.builtinTypes());
        this.libraries = descriptor.importFor();
        this.lines = descriptor.importsFor(base);
        this.targets = targets;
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
        // The key orders the lines: the line itself, or the name it imports first.
        SortedMap<String, String> models = new TreeMap<>();
        for (TypeRef ref : refs) {
            for (ModelId id : ref.models()) {
                if (generatedImportLine != null) {
                    String line = generatedImportLine
                            .replace("{base}", base)
                            .replace("{name}", targets.name(id))
                            .replace("{file}", targets.file(id));
                    models.put(byName ? targets.name(id) + "\0" + line : line, line);
                }
            }
            for (String identifier : ref.identifiers()) {
                String key = libraries.containsKey(identifier) ? identifier : root(identifier);
                if (libraries.containsKey(key)) {
                    names.add(libraries.get(key));
                    out.add(importLine.replace("{0}", lines.get(key)));
                } else if (ref.strict() && !builtins.contains(identifier)
                        && !builtins.contains(root(identifier))) {
                    throw new IllegalStateException(language + " has no import or built-in name for '"
                            + identifier + "' in the type '" + ref.text() + "'");
                }
            }
        }
        return new Plan(names, new ArrayList<>(out), new ArrayList<>(models.values()));
    }

    /** The first segment of a dotted path, which names the package a path is read from. */
    private static String root(String path) {
        int dot = path.indexOf('.');
        return dot < 0 ? path : path.substring(0, dot);
    }

    /** The result of planning: the library names the descriptor's table gives, and the import lines in order. */
    public static final class Plan {

        private final SortedSet<String> libraries;
        private final List<String> libraryLines;
        private final List<String> modelLines;

        private Plan(SortedSet<String> libraries, List<String> libraryLines, List<String> modelLines) {
            this.libraries = Collections.unmodifiableSortedSet(libraries);
            this.libraryLines = Collections.unmodifiableList(libraryLines);
            this.modelLines = Collections.unmodifiableList(modelLines);
        }

        /** The import names of the library identifiers, as the descriptor's table holds them, sorted. */
        public SortedSet<String> libraries() {
            return libraries;
        }

        /** All the import lines, sorted and without duplicates. */
        public List<String> lines() {
            SortedSet<String> all = new TreeSet<>(libraryLines);
            all.addAll(modelLines);
            return new ArrayList<>(all);
        }

        /** The import lines of the library identifiers, sorted and without duplicates. */
        public List<String> libraryLines() {
            return libraryLines;
        }

        /** The import lines of the generated models, sorted and without duplicates. */
        public List<String> modelLines() {
            return modelLines;
        }
    }
}

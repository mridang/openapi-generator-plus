package io.github.mridang.codegen.generators.files;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Decides which supporting files an SDK gets. A language declares its layout (the template, folder
 * and file name of each row, and the named conditions the row depends on) and the plan decides,
 * once the document has been read, which rows are written. No language tests an option or a
 * security scheme itself to register a file.
 */
public final class FilePlan {

    /** One file of the plan: a template rendered to {@code name} in {@code folder}. */
    public static final class PlannedFile {
        private final String template;
        private final String folder;
        private final String name;
        private final Set<FileCondition> conditions;

        PlannedFile(String template, String folder, String name, Set<FileCondition> conditions) {
            this.template = template;
            this.folder = folder;
            this.name = name;
            this.conditions = conditions;
        }

        public String template() {
            return template;
        }

        public String folder() {
            return folder;
        }

        public String name() {
            return name;
        }
    }

    private final List<PlannedFile> rows = new ArrayList<>();
    private Set<FileCondition> scope = Set.of();

    /** Forgets every row, for a generator that is configured again. */
    public void clear() {
        rows.clear();
    }

    /** Adds a file that is written whenever the enclosing {@link #when} scope holds. */
    public FilePlan add(String template, String folder, String name) {
        rows.add(new PlannedFile(template, folder, name, scope));
        return this;
    }

    /** Adds the rows of {@code body} on the condition that {@code condition} holds, nesting allowed. */
    public FilePlan when(FileCondition condition, Runnable body) {
        final Set<FileCondition> outer = scope;
        final EnumSet<FileCondition> inner = EnumSet.noneOf(FileCondition.class);
        inner.addAll(outer);
        inner.add(condition);
        scope = Collections.unmodifiableSet(inner);
        try {
            body.run();
        } finally {
            scope = outer;
        }
        return this;
    }

    /** Adds one file on a single condition. */
    public FilePlan add(FileCondition condition, String template, String folder, String name) {
        return when(condition, () -> add(template, folder, name));
    }

    /**
     * The files a generation writes, in declaration order.
     *
     * @param facts the facts that hold for this generation; the union conditions are derived
     */
    public List<PlannedFile> files(Set<FileCondition> facts) {
        final Set<FileCondition> closed = FileCondition.close(facts);
        final List<PlannedFile> written = new ArrayList<>();
        for (final PlannedFile row : rows) {
            if (closed.containsAll(row.conditions)) {
                written.add(row);
            }
        }
        return written;
    }
}

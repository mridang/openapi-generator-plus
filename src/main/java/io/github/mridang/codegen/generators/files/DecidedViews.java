package io.github.mridang.codegen.generators.files;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** Views of documentation text, attached next to the template data they are about. */
public final class DecidedViews {

    private DecidedViews() {}

    /**
     * Attaches to every entry of the template data that carries documentation text (an example, an
     * extension, a summary) the view that writes that text as the language's documentation.
     *
     * @param data the template data, or a value inside it
     * @param prose how the language writes a line of prose in documentation
     * @param block how the language writes a value that may run over several lines
     */
    public static void docs(@Nullable Object data, UnaryOperator<String> prose, UnaryOperator<String> block) {
        docs(data, prose, block, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    @SuppressWarnings("unchecked")
    private static void docs(@Nullable Object data, UnaryOperator<String> prose, UnaryOperator<String> block,
            Set<Object> seen) {
        if (data instanceof Map && seen.add(data)) {
            final Map<String, Object> entry = (Map<String, Object>) data;
            for (final Object value : new ArrayList<>(entry.values())) {
                if (value instanceof Map || value instanceof List) {
                    docs(value, prose, block, seen);
                }
            }
            if ((entry.containsKey("value") || entry.containsKey("summary")) && !entry.containsKey("decidedDoc")) {
                try {
                    entry.put("decidedDoc", new Doc(entry, prose, block));
                } catch (UnsupportedOperationException immutable) {
                    /* An entry that cannot be extended is not one a template prints as documentation. */
                }
            }
        } else if (data instanceof List && seen.add(data)) {
            for (final Object value : (List<Object>) data) {
                docs(value, prose, block, seen);
            }
        }
    }

    /** The documentation text of one example or extension, as the language writes it. */
    public static final class Doc {
        private final Map<String, Object> entry;
        private final UnaryOperator<String> prose;
        private final UnaryOperator<String> block;

        Doc(Map<String, Object> entry, UnaryOperator<String> prose, UnaryOperator<String> block) {
            this.entry = entry;
            this.prose = prose;
            this.block = block;
        }

        private String text(String key) {
            final Object value = entry.get(key);
            return value == null ? "" : value.toString();
        }

        /** The heading, as prose. */
        public String docHeading() {
            return prose.apply(text("heading"));
        }

        /** The summary, as prose. */
        public String docSummary() {
            return prose.apply(text("summary"));
        }

        /** The description, as prose. */
        public String docDescription() {
            return prose.apply(text("description"));
        }

        /** The description, as a block. */
        public String docDescriptionBlock() {
            return block.apply(text("description"));
        }

        /** The name, as prose. */
        public String docName() {
            return prose.apply(text("name"));
        }

        /** The value, as a block. */
        public String docValue() {
            return block.apply(text("value"));
        }
    }

}

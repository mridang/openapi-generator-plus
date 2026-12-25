package io.github.mridang.codegen.generators.files;

import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.OptionalBlock;
import javax.annotation.Nullable;
import java.util.Collection;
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
        final Collection<?> values = valuesOf(data);
        if (values == null) {
            return;
        }
        // Most data is one flat entry, which needs no record of what was seen.
        if (values.stream().anyMatch(value -> valuesOf(value) != null)) {
            final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            seen.add(data);
            nested(values, prose, block, seen);
        }
        attach(data, prose, block);
    }

    /** The values a map or a list holds, or null for any other value. */
    @Nullable
    private static Collection<?> valuesOf(@Nullable Object data) {
        return data instanceof Map<?, ?> map ? map.values() : data instanceof List<?> list ? list : null;
    }

    /** Attaches the views inside each value that was not seen. The holder of the values was, so it does not change. */
    private static void nested(Collection<?> values, UnaryOperator<String> prose, UnaryOperator<String> block,
            Set<Object> seen) {
        for (final Object value : values) {
            final Collection<?> inner = valuesOf(value);
            if (inner != null && seen.add(value)) {
                nested(inner, prose, block, seen);
                attach(value, prose, block);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void attach(@Nullable Object data, UnaryOperator<String> prose, UnaryOperator<String> block) {
        if (!(data instanceof Map)) {
            return;
        }
        final Map<String, Object> entry = (Map<String, Object>) data;
        if ((entry.containsKey("value") || entry.containsKey("summary")) && !entry.containsKey("decidedDoc")) {
            try {
                entry.put("decidedDoc", new Doc(entry, prose, block));
            } catch (UnsupportedOperationException immutable) {
                /* An entry that cannot be extended is not one a template prints as documentation. */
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

        /** The summary with the description in brackets, as prose, for an example that is written on one line. */
        public String docLabel() {
            return prose.apply(DocExamples.label(entry));
        }

        /** The description, as prose. */
        public String docDescription() {
            return prose.apply(text("description"));
        }

        /** The description, as prose, none when there is none. */
        public List<String> docDescriptions() {
            return OptionalBlock.of(text("description").isEmpty() ? null : docDescription());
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

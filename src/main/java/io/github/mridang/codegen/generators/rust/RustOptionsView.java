package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** What the logicless template of an Options struct loops over, as {@code rustOptions}. */
public final class RustOptionsView {

    private final Map<String, Object> context;
    private final List<Field> fields = new ArrayList<>();

    RustOptionsView(DecidedOptions options, DocText docText) {
        this.context = options.context();
        for (final Map<String, Object> row : options.rows()) {
            fields.add(new Field(row, docText));
        }
    }

    private boolean is(String key) {
        return Boolean.TRUE.equals(context.get(key));
    }

    private List<Field> where(Predicate<Field> test) {
        final List<Field> found = new ArrayList<>();
        fields.stream().filter(test).forEach(found::add);
        return found;
    }

    public List<Boolean> modelImports() {
        return OptionalBlock.when(is("hasModelParams"));
    }

    public List<Boolean> bodySourceImports() {
        return OptionalBlock.when(is("hasBodySourceParams"));
    }

    /** A struct with a required field cannot derive Default. */
    public List<Boolean> withoutDefault() {
        return OptionalBlock.when(is("hasRequiredParams"));
    }

    public boolean withDefault() {
        return !is("hasRequiredParams");
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** The constructor of a struct with required and optional fields. */
    public boolean someRequired() {
        return is("hasRequiredParams") && is("hasOptionalParams");
    }

    /** The constructor of a struct whose fields are all required. */
    public boolean allRequired() {
        return is("hasRequiredParams") && !is("hasOptionalParams");
    }

    public List<Field> fields() {
        return List.copyOf(fields);
    }

    public List<Field> requiredFields() {
        return where(field -> field.required);
    }

    public List<Field> optionalFields() {
        return where(field -> !field.required);
    }

    /** One field of the struct. */
    public static final class Field {
        private final Map<String, Object> row;
        private final DocText docText;
        private final boolean required;

        Field(Map<String, Object> row, DocText docText) {
            this.row = row;
            this.docText = docText;
            this.required = Boolean.TRUE.equals(row.get("required"));
        }

        public String name() {
            return String.valueOf(row.get("name"));
        }

        public String dataType() {
            return String.valueOf(row.get("dataType"));
        }

        public List<String> descriptions() {
            final Object description = row.get("description");
            return OptionalBlock.of(description == null ? null : docText.comment(String.valueOf(description)));
        }

        /** The named examples, each with its description as a doc comment. */
        public List<Object> examples() {
            final List<Object> examples = new ArrayList<>();
            final Object named = row.get("pluralExamples");
            if (named instanceof List) {
                for (final Object example : (List<?>) named) {
                    final Map<Object, Object> copy = new HashMap<>((Map<?, ?>) example);
                    final Object description = copy.get("description");
                    copy.put(
                            "descriptionDoc",
                            description == null ? "" : docText.comment(String.valueOf(description)));
                    examples.add(copy);
                }
            }
            return examples;
        }

        public List<Boolean> deprecations() {
            return OptionalBlock.when(Boolean.TRUE.equals(row.get("deprecated")));
        }

        private boolean nullable() {
            return Boolean.TRUE.equals(row.get("requiredNullable"));
        }

        /** The field is an {@code Option}: it may be left out, or has to be given but may be null. */
        public boolean asOption() {
            return !required || nullable();
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
        public java.util.Map<String, List<Boolean>> unless() {
            return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
        }

        public boolean asValue() {
            return required && !nullable();
        }

        public boolean takenByConstructor() {
            return required;
        }

        public boolean startsEmpty() {
            return !required;
        }
    }
}

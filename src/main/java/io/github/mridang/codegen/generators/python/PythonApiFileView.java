package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.StringUtils;

/**
 * What the logicless api template reads of the file as a whole, as {@code pyFile}: the group being
 * written, the imports that are optional, its server types and the lines of its tag. It reads the
 * template data when the template asks.
 */
public final class PythonApiFileView {

    private final Map<String, Object> file;
    private final Map<String, Object> operations;
    private final UnaryOperator<String> tagLine;

    PythonApiFileView(Map<String, Object> file, Map<String, Object> operations, UnaryOperator<String> tagLine) {
        this.file = file;
        this.operations = operations;
        this.tagLine = tagLine;
    }

    /** The operations of the file, as the one group the template writes. */
    public List<Map<String, Object>> groups() {
        return List.of(operations);
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(file, operations);
    }


    public List<?> optionsImports() {
        final Object imports = file.get("optionsImports");
        return imports instanceof List ? (List<?>) imports : List.of();
    }



    /** The name of the parent of the tag, as no item or one, safe for a docstring line. */
    public List<String> tagParents() {
        final Object parent = operations.get("tagParent");
        return OptionalBlock.of(OptionalBlock.isSet(parent) ? tagLine.apply(String.valueOf(parent)) : null);
    }

    /** The external documentation of the tag, as no item or one. */
    public List<Object> tagLinks() {
        return OptionalBlock.of(operations.get("tagExternalDocs"));
    }

    /** The name of the tag as the class prints it, {@code Pet} for the module {@code pet}. */
    public String tagName() {
        return StringUtils.camelize(Objects.toString(operations.get("baseName"), tagText("baseName")));
    }

    /** The import of the no-authentication marker, which an api file needs when one of its operations has none. */
    public List<Boolean> authNoneImport() {
        return OptionalBlock.when(flagSet("hasAnySecurityNoneOp"));
    }

    /** The summary of the tag as one line of documentation, as no item or one. */
    public List<String> tagSummaryLines() {
        return OptionalBlock.of(flagSet("tagSummary") ? tagLine.apply(tagText("tagSummary")) : null);
    }

    /** The description of the tag as one line of documentation, as no item or one. */
    public List<String> tagDescriptionLines() {
        return OptionalBlock.of(flagSet("tagDescription") ? tagLine.apply(tagText("tagDescription")) : null);
    }

    /** Whether a value is set, read the way the flags of this view are read: the file first, then the operations. */
    private boolean flagSet(String key) {
        return OptionalBlock.isSet(file.containsKey(key) ? file.get(key) : operations.get(key));
    }

    /** The text of a value of the file, or of the operations when the file has none. */
    private String tagText(String key) {
        return Objects.toString(file.containsKey(key) ? file.get(key) : operations.get(key), "");
    }

    /** The server types of the file, each variant and variable saying which of its blocks it gets. */
    public List<Map<String, Object>> serverTypes() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> type : maps(operations.get("serverTypeDefs"))) {
            final List<Map<String, Object>> variants = new ArrayList<>();
            for (final Map<String, Object> variant : maps(type.get("variants"))) {
                final List<Map<String, Object>> variables = maps(variant.get("serverVariables"));
                for (final Map<String, Object> variable : variables) {
                    variable.put(
                            "pyEnums", OptionalBlock.when(OptionalBlock.isSet(variable.get("hasEnumValues"))));
                }
                variant.put("serverVariables", variables);
                variant.put("pyWithoutVariables", OptionalBlock.when(variables.isEmpty()));
                variant.put("pyDescribed", OptionalBlock.when(OptionalBlock.isSet(variant.get("hasDescription"))));
                variants.add(variant);
            }
            type.put("variants", variants);
            out.add(type);
        }
        return out;
    }

    private static List<Map<String, Object>> maps(@Nullable Object list) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (list instanceof List) {
            for (final Object entry : (List<?>) list) {
                final Map<String, Object> copy = new HashMap<>();
                ((Map<?, ?>) entry).forEach((key, value) -> copy.put(String.valueOf(key), value));
                out.add(copy);
            }
        }
        return out;
    }
}

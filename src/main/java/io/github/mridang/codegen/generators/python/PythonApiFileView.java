package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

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

    public List<Boolean> serverTypeImports() {
        return OptionalBlock.when(PythonParameterView.present(operations.get("hasServerTypeDefs")));
    }

    public List<Boolean> anonymousImports() {
        return OptionalBlock.when(PythonParameterView.present(file.get("hasAnySecurityNoneOp")));
    }

    public List<?> optionsImports() {
        final Object imports = file.get("optionsImports");
        return imports instanceof List ? (List<?>) imports : List.of();
    }

    public List<Boolean> tagSummaries() {
        return OptionalBlock.when(PythonParameterView.present(operations.get("tagSummary")));
    }

    public List<Boolean> tagDescriptions() {
        return OptionalBlock.when(PythonParameterView.present(operations.get("tagDescription")));
    }

    /** The name of the parent of the tag, as no item or one, safe for a docstring line. */
    public List<String> tagParents() {
        final Object parent = operations.get("tagParent");
        return OptionalBlock.of(PythonParameterView.present(parent) ? tagLine.apply(String.valueOf(parent)) : null);
    }

    /** The external documentation of the tag, as no item or one. */
    public List<Object> tagLinks() {
        return OptionalBlock.of(operations.get("tagExternalDocs"));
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
                            "pyEnums", OptionalBlock.when(PythonParameterView.present(variable.get("hasEnumValues"))));
                }
                variant.put("serverVariables", variables);
                variant.put("pyWithoutVariables", OptionalBlock.when(variables.isEmpty()));
                variant.put("pyDescribed", OptionalBlock.when(PythonParameterView.present(variant.get("hasDescription"))));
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

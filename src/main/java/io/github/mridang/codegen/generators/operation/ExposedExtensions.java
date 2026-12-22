package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.DocExamples;
import io.swagger.v3.oas.models.Operation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/** The vendor extensions of an operation that the caller asked the SDK to expose. */
public final class ExposedExtensions {
    private static final java.util.regex.Pattern COMMA = java.util.regex.Pattern.compile(",");

    private ExposedExtensions() {
    }

    /**
     * D170: the operation's vendor extensions named by the {@code exposedExtensions} option,
     * in the option's order, as rows of {@code name} and {@code value} (the plain value or
     * compact JSON).
     */
    public static List<Map<String, Object>> of(Operation operation, @Nullable Object option) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (operation.getExtensions() == null) {
            return rows;
        }
        for (final String name : names(option)) {
            if (!operation.getExtensions().containsKey(name)) {
                continue;
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("name", name);
            row.put("value", DocExamples.render(operation.getExtensions().get(name)));
            rows.add(row);
        }
        return rows;
    }

    /** The names listed in the {@code exposedExtensions} option, each starting with {@code x-}. */
    private static List<String> names(@Nullable Object raw) {
        final List<String> names = new ArrayList<>();
        if (raw == null) {
            return names;
        }
        for (final String part : COMMA.split(String.valueOf(raw), -1)) {
            final String name = part.trim();
            if (name.startsWith("x-") && !names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }
}

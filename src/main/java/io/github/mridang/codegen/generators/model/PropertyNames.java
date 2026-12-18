package io.github.mridang.codegen.generators.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The identifiers of one model's properties, unique without regard to case. Two wire names that
 * become the same identifier (C# {@code Name} and {@code name}, PHP {@code End} and {@code end})
 * would declare one member twice, so the later one takes the next free suffix.
 */
public final class PropertyNames {
    private final Map<String, String> byWireName = new HashMap<>();
    private final Set<String> taken = new HashSet<>();

    /** @param reserved the members every model already has, which no property may take */
    public PropertyNames(Set<String> reserved) {
        for (final String name : reserved) {
            taken.add(name.toLowerCase(Locale.ROOT));
        }
    }

    /** The identifier of a wire name: the one it has, or else {@code cased}, numbered while it is taken. */
    public String assign(String wireName, String cased) {
        final String known = byWireName.get(wireName);
        if (known != null) {
            return known;
        }
        String unique = cased;
        for (int n = 2; taken.contains(unique.toLowerCase(Locale.ROOT)); n++) {
            unique = cased + n;
        }
        taken.add(unique.toLowerCase(Locale.ROOT));
        byWireName.put(wireName, unique);
        return unique;
    }
}

package io.github.mridang.codegen.generators.model;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Keeps the member names of one enum distinct from each other and from what the enum type declares itself. */
public final class EnumMembers {

    private EnumMembers() {
    }

    /**
     * Renames, in declaration order, every entry whose {@code key} value
     * repeats an earlier entry's, appending {@code _<n>} (or {@code <n>}
     * when the name has no underscore) with the smallest {@code n >= 2}
     * that is still free. The comparison ignores case: {@code ASC} and
     * {@code Asc} are one name for the purpose of this check, because
     * case-insensitive compilers and analysers (C# CA1708, Windows and
     * macOS file systems) treat them as the same identifier. Wire values
     * are untouched.
     *
     * @param entries the enum entries, mutated in place
     * @param key the map key holding the constant name
     */
    @SuppressWarnings("unchecked")
    public static void dedupe(List<? extends Map<String, ?>> entries, String key) {
        final Set<String> taken = new HashSet<>();
        for (final Map<String, ?> entry : entries) {
            final Object current = entry.get(key);
            if (current != null) {
                taken.add(caseFolded(String.valueOf(current)));
            }
        }
        final Set<String> seen = new HashSet<>();
        for (final Map<String, ?> entry : entries) {
            final Object current = entry.get(key);
            if (current == null) {
                continue;
            }
            final String name = String.valueOf(current);
            if (seen.add(caseFolded(name))) {
                continue;
            }
            final String separator = name.contains("_") ? "_" : "";
            String unique = name;
            for (int n = 2; taken.contains(caseFolded(unique)); n++) {
                unique = name + separator + n;
            }
            taken.add(caseFolded(unique));
            seen.add(caseFolded(unique));
            ((Map<String, Object>) entry).put(key, unique);
        }
    }

    private static String caseFolded(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Gives every entry whose name is one the enum type declares itself the numbered suffix a duplicate gets.
     *
     * @param enumVars the enum entries, mutated in place
     * @param reserved the names no member may take
     */
    public static void renameReserved(List<? extends Map<String, Object>> enumVars, Set<String> reserved) {
        if (reserved.isEmpty()) {
            return;
        }
        final Set<String> taken = new HashSet<>();
        for (final Map<String, Object> entry : enumVars) {
            taken.add(String.valueOf(entry.get("name")));
        }
        for (final Map<String, Object> entry : enumVars) {
            final String name = String.valueOf(entry.get("name"));
            if (!reserved.contains(name)) {
                continue;
            }
            final String separator = name.contains("_") ? "_" : "";
            String unique = name + separator + 2;
            for (int n = 3; taken.contains(unique); n++) {
                unique = name + separator + n;
            }
            taken.add(unique);
            entry.put("name", unique);
        }
    }
}

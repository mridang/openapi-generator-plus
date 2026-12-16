package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EnumMembersTest {

    @Test
    @DisplayName("a later enum constant that repeats a name gets a numeric suffix")
    void duplicateEnumNamesAreSuffixedInOrder() {
        final List<Map<String, Object>> vars = new ArrayList<>();
        for (final String name : List.of("A_B", "A_B", "C", "C", "A_B_2")) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("name", name);
            vars.add(entry);
        }
        EnumMembers.dedupe(vars, "name");
        assertEquals(
                List.of("A_B", "A_B_3", "C", "C2", "A_B_2"),
                vars.stream().map(v -> v.get("name")).collect(Collectors.toList()));
    }

    @Test
    @DisplayName("enum constants whose names differ only by case are suffixed, as case-insensitive tools reject them")
    void enumNamesThatDifferOnlyByCaseAreSuffixedInOrder() {
        final List<Map<String, Object>> vars = new ArrayList<>();
        for (final String name : List.of("ASC", "DESC", "Asc", "Desc")) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("name", name);
            vars.add(entry);
        }
        EnumMembers.dedupe(vars, "name");
        assertEquals(
                List.of("ASC", "DESC", "Asc2", "Desc2"),
                vars.stream().map(v -> v.get("name")).collect(Collectors.toList()));
    }

    @Test
    @DisplayName("a member named like something the enum type declares is numbered")
    void aReservedMemberNameIsNumbered() {
        final List<Map<String, Object>> vars = new ArrayList<>();
        for (final String name : List.of("values", "OK")) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("name", name);
            vars.add(entry);
        }
        EnumMembers.renameReserved(vars, Set.of("values"));
        assertEquals(
                List.of("values2", "OK"),
                vars.stream().map(v -> v.get("name")).collect(Collectors.toList()));
    }
}

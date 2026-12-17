package io.github.mridang.codegen.generators.operation;

import java.util.ArrayList;
import java.util.Collections;
import io.github.mridang.codegen.generators.model.TypeNode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;

/**
 * What an operation returns when its 2xx responses declare different schemas: one row per status code and one
 * variant per distinct printed type.
 */
public final class SuccessResponses {

    private final List<Map<String, Object>> rows;
    private final List<Map<String, Object>> variants;

    private SuccessResponses(List<Map<String, Object>> rows, List<Map<String, Object>> variants) {
        this.rows = rows;
        this.variants = variants;
    }

    /**
     * Decides the rows and the variants. Two status codes whose schemas print as the same type share a
     * variant, and the variants are named as the variants of a union are (#299).
     *
     * @param recorded the status-to-schema entries of the operation ({@code status}, {@code ref}), in the order
     *     the rows are written; null or anything but a list means the operation has one success schema
     * @param typeOf the decided member of a schema reference
     * @param namesOf the variant names of the printed types, one per type and in the same order
     * @return the decided responses
     */
    public static SuccessResponses of(@Nullable Object recorded, Function<String, Member> typeOf,
            Function<List<String>, List<String>> namesOf) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (!(recorded instanceof List<?>)) {
            return new SuccessResponses(rows, new ArrayList<>());
        }
        Map<String, List<String>> codesByType = new LinkedHashMap<>();
        Set<String> modelTypes = new HashSet<>();
        Map<String, Set<String>> modelsByType = new HashMap<>();
        for (Object item : (List<?>) recorded) {
            Map<?, ?> entry = (Map<?, ?>) item;
            String status = String.valueOf(entry.get("status"));
            Member member = typeOf.apply(String.valueOf(entry.get("ref")));
            String type = member.text();
            modelsByType.put(type, member.models());
            if (member.isModel()) {
                modelTypes.add(type);
            }
            codesByType.computeIfAbsent(type, t -> new ArrayList<>()).add(status);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("statusCode", status);
            row.put("returnType", type);
            row.put("member", member);
            io.github.mridang.codegen.generators.files.DecidedViews.row(row);
            row.put("isRange", status.endsWith("XX"));
            row.put("variantIndex", new ArrayList<>(codesByType.keySet()).indexOf(type));
            rows.add(row);
        }
        List<String> types = new ArrayList<>(codesByType.keySet());
        List<String> names = namesOf.apply(Collections.unmodifiableList(types));
        List<Map<String, Object>> variants = new ArrayList<>();
        Map<String, String> nameByType = new HashMap<>();
        for (int i = 0; i < types.size(); i++) {
            Map<String, Object> variant = new LinkedHashMap<>();
            variant.put("returnType", types.get(i));
            variant.put("isModel", modelTypes.contains(types.get(i)));
            variant.put("models", modelsByType.get(types.get(i)));
            variant.put("statusCodes", codesByType.get(types.get(i)));
            variant.put("variantName", names.get(i));
            variants.add(variant);
            nameByType.put(types.get(i), names.get(i));
        }
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            row.put("variantName", nameByType.get(String.valueOf(row.get("returnType"))));
            row.put("isFirst", i == 0);
            row.put("isLast", i == rows.size() - 1);
        }
        return new SuccessResponses(rows, variants);
    }

    /** One schema of a success union: the type the operation prints for it, as the shared generator decided it. */
    public static final class Member {
        private final String text;
        @Nullable
        private final TypeNode node;
        private final Set<String> models;

        /**
         * @param text the printed type
         * @param node the structural type the text prints, or null when the language prints its own
         * @param models the class names of the models the type names
         */
        public Member(String text, @Nullable TypeNode node, Set<String> models) {
            this.text = text;
            this.node = node;
            this.models = Collections.unmodifiableSet(new TreeSet<>(models));
        }

        /** A member of a language with no decided types. */
        public static Member printed(String text) {
            return new Member(text, null, Collections.emptySet());
        }

        /** The printed type. */
        public String text() {
            return text;
        }

        /** The structural type the text prints, or null. */
        @Nullable
        public TypeNode node() {
            return node;
        }

        /** The class names of the models the type names, sorted. */
        public Set<String> models() {
            return models;
        }

        /** True when the member is a model itself, not a container of one, a scalar or a free-form value. */
        public boolean isModel() {
            return node == null || node instanceof TypeNode.Ref;
        }
    }

    /**
     * Writes the decisions where the templates read them: {@code hasMultiple2xx}, {@code successResponses},
     * {@code successVariants} and {@code successUnionType}.
     *
     * @param decorators the operation decorators
     * @param returnType the return type of the operation as printed
     */
    public void writeTo(Map<String, Object> decorators, @Nullable String returnType) {
        decorators.put("hasMultiple2xx", !rows.isEmpty());
        decorators.put("successResponses", rows);
        decorators.put("successVariants", variants);
        decorators.put("successUnionType", rows.isEmpty() ? null : returnType);
    }
}

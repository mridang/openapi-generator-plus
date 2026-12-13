package io.github.mridang.codegen.generators.naming;

import io.github.mridang.codegen.generators.model.Model;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.PipelineInput;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The one place where a name is decided. It runs once per language, over the parsed spec, after
 * every schema-creating step and before any codegen runs. Generation only looks names up.
 *
 * <p>The spec is never rewritten: a property key or an enum value stays the wire name, and the
 * registry keeps a side table from (role, scope, wire name) to the identifier for that role. Every
 * name is made by {@link NamePipeline}; the per-language rules (reserved words, casing, the digit
 * prefix, the length limit, case-sensitive file systems) come from the language's descriptor.
 *
 * <p>Collisions are settled in declaration order, never in hash order. Types and files share one
 * package-wide scope. Fields and enum members each have their own scope per type. A lookup that
 * finds no entry throws; there is no fallback to the raw name.
 */
public final class NameRegistry {

    /** The package-wide scope that types and files share. */
    public static final String PACKAGE = "";

    /** What a name is for. */
    public enum Role {
        /** A model type, enum type, union type or wrapper alias. */
        TYPE,
        /** The file or module that holds a type. */
        FILE,
        /** A field of one object type. */
        FIELD,
        /** A member of one enum type. */
        ENUM_MEMBER
    }

    /** The key of one entry in the side table. */
    static final class Key {

        private final Role role;
        private final String scope;
        private final String wire;

        Key(Role role, String scope, String wire) {
            this.role = Objects.requireNonNull(role, "role");
            this.scope = Objects.requireNonNull(scope, "scope");
            this.wire = Objects.requireNonNull(wire, "wire");
        }

        Role role() {
            return role;
        }

        String scope() {
            return scope;
        }

        String wire() {
            return wire;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key)) {
                return false;
            }
            Key k = (Key) o;
            return role == k.role && scope.equals(k.scope) && wire.equals(k.wire);
        }

        @Override
        public int hashCode() {
            return Objects.hash(role, scope, wire);
        }
    }

    private final Map<Key, String> names;

    private NameRegistry(Map<Key, String> names) {
        this.names = Collections.unmodifiableMap(names);
    }

    /**
     * Returns the identifier for one wire name.
     *
     * @throws IllegalStateException when the registry holds no name for that role, scope and wire
     *     name; a miss is a defect in the naming pass, never a reason to fall back to the raw name
     */
    public String lookup(Role role, String scope, String wire) {
        String name = names.get(new Key(role, scope, wire));
        if (name == null) {
            throw new IllegalStateException(
                    "No " + role + " name for '" + wire + "' in scope '" + scope + "'");
        }
        return name;
    }

    /** The number of entries, for tests and for the inventory count. */
    public int size() {
        return names.size();
    }

    /** One declaration, kept in the order the spec declared it. */
    private static final class Declaration {

        private final Key key;
        private final String canonicalKey;
        @Nullable private final Model.Member member;
        private final boolean numeric;

        Declaration(Key key, String canonicalKey, @Nullable Model.Member member, boolean numeric) {
            this.key = key;
            this.canonicalKey = canonicalKey;
            this.member = member;
            this.numeric = numeric;
        }
    }

    /** Collects the declarations of one spec and settles every name in one pass. */
    public static final class Builder {

        private final ModelDescriptor descriptor;
        private final PipelineInput input;
        private final boolean ignoreFileCase;
        private final Map<String, List<Declaration>> byScope = new LinkedHashMap<>();

        /**
         * @param descriptor the language's name rules
         * @param input the sanitiser and the symbol words of the language
         */
        public Builder(ModelDescriptor descriptor, PipelineInput input) {
            this.descriptor = Objects.requireNonNull(descriptor, "descriptor");
            this.input = Objects.requireNonNull(input, "input");
            this.ignoreFileCase = !descriptor.caseSensitiveFiles();
        }

        /** Declares a type in the package scope, with its canonical key. */
        public Builder type(String wire, String canonicalKey) {
            return add(new Key(Role.TYPE, PACKAGE, wire), canonicalKey, null, false);
        }

        /** Declares the file of a type in the package scope. */
        public Builder file(String wire, String canonicalKey) {
            return add(new Key(Role.FILE, PACKAGE, wire), canonicalKey, null, false);
        }

        /** Declares a field of one object type. Declaration order is the collision order. */
        public Builder field(String typeScope, String wire, String canonicalKey) {
            return add(new Key(Role.FIELD, typeScope, wire), canonicalKey, null, false);
        }

        /** Declares a member of one enum type. Declaration order is the collision order. */
        public Builder enumMember(String typeScope, Model.Member member, boolean numeric,
                String canonicalKey) {
            return add(new Key(Role.ENUM_MEMBER, typeScope, member.wireValue()), canonicalKey,
                    member, numeric);
        }

        private Builder add(Key key, String canonicalKey, @Nullable Model.Member member,
                boolean numeric) {
            Objects.requireNonNull(canonicalKey, "canonicalKey");
            String scopeId = key.role() + "\u0000" + key.scope();
            List<Declaration> scope = byScope.computeIfAbsent(scopeId, s -> new ArrayList<>());
            scope.add(new Declaration(key, canonicalKey, member, numeric));
            return this;
        }

        /**
         * Settles every name. Each scope is resolved in the order it was declared in, so the first
         * declared name keeps its base and each later clash gets the next number.
         *
         * @throws IllegalStateException when the same wire name is declared twice in one scope
         */
        public NameRegistry build() {
            Map<Key, String> out = new HashMap<>();
            for (List<Declaration> scope : byScope.values()) {
                resolveScope(scope, out);
            }
            return new NameRegistry(out);
        }

        private void resolveScope(List<Declaration> scope, Map<Key, String> out) {
            Set<Key> seen = new HashSet<>();
            for (Declaration d : scope) {
                if (!seen.add(d.key)) {
                    throw new IllegalStateException("Duplicate " + d.key.role() + " '"
                            + d.key.wire() + "' in scope '" + d.key.scope() + "'");
                }
            }
            Role role = scope.get(0).key.role();
            List<String> settled;
            if (role == Role.ENUM_MEMBER) {
                List<Model.Member> members = new ArrayList<>(scope.size());
                for (Declaration d : scope) {
                    members.add(Objects.requireNonNull(d.member, "enum member"));
                }
                settled = NamePipeline.enumMembers(members, scope.get(0).numeric, descriptor, input);
            } else {
                List<String> bases = new ArrayList<>(scope.size());
                for (Declaration d : scope) {
                    bases.add(base(role, d));
                }
                boolean ignoreCase = role == Role.FILE && ignoreFileCase;
                settled = NamePipeline.resolveInOrder(bases, descriptor, ignoreCase);
            }
            for (int i = 0; i < scope.size(); i++) {
                out.put(scope.get(i).key, settled.get(i));
            }
        }

        private String base(Role role, Declaration d) {
            String wire = d.key.wire();
            if (role == Role.TYPE) {
                return NamePipeline.typeName(wire, descriptor, input);
            }
            if (role == Role.FILE) {
                return NamePipeline.apply(wire, CasingKind.FILE, descriptor, d.canonicalKey);
            }
            return NamePipeline.fieldName(wire, descriptor, input);
        }
    }
}

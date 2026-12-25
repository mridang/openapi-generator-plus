package io.github.mridang.codegen.generators;

import io.github.mridang.codegen.generators.model.PropertyNames;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Where the building of a model, an operation or a response stands. Each thread has its own, so that several
 * operations can be built at a time.
 */
final class BuildPosition {

    /**
     * The name of the model whose properties are being built, so an inline enum element names the
     * enum the model declares (D225). Empty outside a model.
     */
    String model = "";

    /**
     * The variable names of the model whose properties are being built. Two wire names that
     * become the same identifier (C# {@code Name} and {@code name}, PHP {@code End} and
     * {@code end}, Rust {@code name} and {@code Name}) would declare one member twice, so the
     * later one takes the next free suffix. The wire name is kept by the property's baseName, and
     * a name that does not collide is unchanged.
     */
    @Nullable PropertyNames propertyNames;

    /** True only while a property's own name is being built (the first name it asks for). */
    boolean namingProperty;

    /** True once the property being built has had its name resolved against its model. */
    boolean propertyNamed;

    /** How many {@code fromProperty} calls are open, so the outermost one is the model property. */
    int propertyDepth;

    /**
     * The schemas of the headers of the response being built, and their items, by identity. The base class
     * types a header through {@code getTypeDeclaration} like any other schema, so this is what tells the shared
     * generator that the schema is in header position.
     */
    final Set<Schema<?>> responseHeaderSchemas = Collections.newSetFromMap(new IdentityHashMap<>());

    private BuildPosition() {}

    /** The positions of one generator, one per thread. */
    static final class PerThread {

        private final ThreadLocal<BuildPosition> positions = ThreadLocal.withInitial(BuildPosition::new);

        /** The position of the calling thread. */
        BuildPosition here() {
            return positions.get();
        }
    }

    /** A set the operations add to while they are built, and that is read once they all are. Its order is open. */
    static <T> Set<T> collected() {
        return Collections.synchronizedSet(new HashSet<>());
    }

    /** As {@link #collected}, for objects that are told apart by identity. */
    static <T> Set<T> collectedByIdentity() {
        return Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    /** As {@link #collectedByIdentity}, with a value for each object. */
    static <K, V> Map<K, V> notedByIdentity() {
        return Collections.synchronizedMap(new IdentityHashMap<>());
    }
}

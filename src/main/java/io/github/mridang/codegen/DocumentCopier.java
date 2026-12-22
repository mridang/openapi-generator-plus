package io.github.mridang.codegen;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * An exact copy of a parsed OpenAPI document, so that a document is parsed one time and each language starts from
 * its own copy. A language changes the document it gets, so the copies cannot be shared.
 *
 * <p>The copy has the same shape as the original and no object in common with it, except values that cannot
 * change. Two paths that reach one object in the original reach one object in the copy, because the document keys
 * on identity in places (a schema that is both a component and the value of a property is one schema). A map keeps
 * the order of its entries and the class it has. Every field of a model object is copied, whatever it is called, so
 * a field of a later version of the model library is not forgotten.
 *
 * <p>A value of a type this class does not know is never shared and never guessed: the copy fails and names the
 * type and where it was found, so the type can be added on purpose.
 */
public final class DocumentCopier {

    private static final String MODELS = "io.swagger.v3.oas.models";

    private static final String PARSER = "io.swagger.v3.parser";

    private final IdentityHashMap<Object, Object> copies = new IdentityHashMap<>();

    private DocumentCopier() {
    }

    /**
     * Copies a document, or any object graph of the model library.
     *
     * @param original the document; it is only read
     * @param <T> its type
     * @return the copy
     * @throws IllegalStateException when the graph holds a value of a type that is not known to be safe to copy
     */
    @SuppressWarnings("unchecked")
    public static <T> T copy(T original) {
        return (T) Objects.requireNonNull(new DocumentCopier().copyOf(original, "document"));
    }

    /**
     * Copies a document and also gives the pairs of the copy, from each mutable object of the original to its copy.
     *
     * @param original the document; it is only read
     * @param pairs filled with one entry per mutable object of the original, keyed by identity; use an {@link
     *     IdentityHashMap}
     * @param <T> its type
     * @return the copy
     */
    @SuppressWarnings("unchecked")
    static <T> T copy(T original, IdentityHashMap<Object, Object> pairs) {
        final DocumentCopier copier = new DocumentCopier();
        final Object result = Objects.requireNonNull(copier.copyOf(original, "document"));
        pairs.putAll(copier.copies);
        return (T) result;
    }

    @SuppressWarnings("JavaUtilDate")
    @Nullable private Object copyOf(@Nullable Object value, String where) {
        if (value == null) {
            return null;
        }
        final Class<?> type = value.getClass();
        if (isImmutable(type)) {
            return value;
        }
        final Object known = copies.get(value);
        if (known != null) {
            return known;
        }
        if (value instanceof JsonNode jsonNode) {
            final Object node = jsonNode.deepCopy();
            copies.put(value, node);
            return node;
        }
        if (value instanceof Date date) {
            final Object copy = date.clone();
            copies.put(value, copy);
            return copy;
        }
        if (type.isArray()) {
            return copyArray(value, where);
        }
        if (value instanceof Map) {
            return copyMap((Map<?, ?>) value, where);
        }
        if (value instanceof Collection) {
            return copyCollection((Collection<?>) value, where);
        }
        if (type.getName().startsWith(MODELS) || type.getName().startsWith(PARSER)) {
            return copyObject(value, where);
        }
        throw new IllegalStateException("The document holds a value of type " + type.getName() + " at " + where
                + ", which the document copier does not know. Add it to the copier on purpose.");
    }

    private Object copyArray(Object array, String where) {
        final Class<?> component = array.getClass().getComponentType();
        final int length = Array.getLength(array);
        final Object copy = Array.newInstance(component, length);
        copies.put(array, copy);
        for (int i = 0; i < length; i++) {
            Array.set(copy, i, component.isPrimitive() ? Array.get(array, i) : copyOf(Array.get(array, i), where + "[" + i + "]"));
        }
        return copy;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object copyMap(Map<?, ?> map, String where) {
        final Map target = newMap(map, where);
        copies.put(map, target);
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            final Object key = copyOf(entry.getKey(), where + ".key");
            target.put(key, copyOf(entry.getValue(), where + "." + entry.getKey()));
        }
        copyDeclaredFields(map, target, where);
        return target;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object copyCollection(Collection<?> collection, String where) {
        final Collection target = newCollection(collection, where);
        copies.put(collection, target);
        int index = 0;
        for (Object element : collection) {
            target.add(copyOf(element, where + "[" + index++ + "]"));
        }
        copyDeclaredFields(collection, target, where);
        return target;
    }

    private Object copyObject(Object value, String where) {
        final Object target = instantiate(value.getClass(), where);
        copies.put(value, target);
        copyDeclaredFields(value, target, where);
        return target;
    }

    /** Copies the fields that a model class adds to the map or the collection it extends. */
    private void copyDeclaredFields(Object from, Object to, String where) {
        for (Class<?> type = from.getClass(); type != null && !isJdk(type) && type != Object.class;
                type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    final Object value = field.get(from);
                    field.set(to, field.getType().isPrimitive() ? value : copyOf(value, where + "." + field.getName()));
                } catch (ReflectiveOperationException | RuntimeException e) {
                    if (e instanceof IllegalStateException illegalStateException) {
                        throw illegalStateException;
                    }
                    throw new IllegalStateException("Cannot copy the field " + type.getName() + "." + field.getName()
                            + " at " + where, e);
                }
            }
        }
    }

    private static Object instantiate(Class<?> type, String where) {
        try {
            final Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Cannot make a new " + type.getName() + " at " + where
                    + ": it needs a constructor without arguments", e);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map newMap(Map<?, ?> map, String where) {
        final Class<?> type = map.getClass();
        if (type == LinkedHashMap.class) {
            return new LinkedHashMap<>();
        }
        if (type == HashMap.class) {
            return new HashMap<>();
        }
        if (type == TreeMap.class) {
            return new TreeMap<>(((SortedMap) map).comparator());
        }
        if (isJdk(type)) {
            throw new IllegalStateException("The document holds a map of type " + type.getName() + " at " + where
                    + ", which the document copier does not know. Add it to the copier on purpose.");
        }
        return (Map) instantiate(type, where);
    }

    @SuppressFBWarnings(
            value = "BC_BAD_CAST_TO_ABSTRACT_COLLECTION",
            justification = "The class was just compared with TreeSet, so the collection is sorted")
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Collection newCollection(Collection<?> collection, String where) {
        final Class<?> type = collection.getClass();
        if (type == ArrayList.class) {
            return new ArrayList<>(collection.size());
        }
        if (type == LinkedHashSet.class) {
            return new LinkedHashSet<>();
        }
        if (type == HashSet.class) {
            return new HashSet<>();
        }
        if (type == TreeSet.class) {
            return new TreeSet<>(((SortedSet) collection).comparator());
        }
        if (isJdk(type)) {
            throw new IllegalStateException("The document holds a collection of type " + type.getName() + " at " + where
                    + ", which the document copier does not know. Add it to the copier on purpose.");
        }
        return (Collection) instantiate(type, where);
    }

    private static boolean isJdk(Class<?> type) {
        final String name = type.getName();
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.");
    }

    /** Whether no code can change a value of this type, so the copy may share it. */
    private static boolean isImmutable(Class<?> type) {
        return type == String.class || type == Boolean.class || type == Integer.class || type == Long.class
                || type == Short.class || type == Byte.class || type == Float.class || type == Double.class
                || type == Character.class || type == BigDecimal.class || type == BigInteger.class
                || type == UUID.class || type == Pattern.class || type == Locale.class || type == Class.class
                || type.isEnum() || (type.getSuperclass() != null && type.getSuperclass().isEnum())
                || type.getName().startsWith("java.time.") || type == java.net.URI.class
                || type == Collections.emptyList().getClass() || type == Collections.emptyMap().getClass()
                || type == Collections.emptySet().getClass();
    }

    /**
     * The types of the objects in a graph that copy as lists, sets and maps, for a check that a document holds only
     * types the copier knows.
     *
     * @param original the document
     * @return the names of the collection and map classes found, sorted
     */
    static Set<String> containerTypes(Object original) {
        final Set<String> names = new java.util.TreeSet<>();
        final IdentityHashMap<Object, Object> pairs = new IdentityHashMap<>();
        copy(original, pairs);
        for (Object key : pairs.keySet()) {
            if (key instanceof Map || key instanceof Collection) {
                names.add(key.getClass().getName());
            }
        }
        return names;
    }
}

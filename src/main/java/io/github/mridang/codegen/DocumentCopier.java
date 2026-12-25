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
import java.util.Arrays;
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
 * type and where it was found, so the type can be added on purpose. The place is put together only while a
 * failure travels up, so a copy that succeeds makes no text for it.
 */
public final class DocumentCopier {

    private static final String MODELS = "io.swagger.v3.oas.models";

    private static final String PARSER = "io.swagger.v3.parser";

    /** The instance fields of a class and the classes above it, up to the first class of the JDK. */
    private static final ClassValue<List<Field>> FIELDS = new ClassValue<>() {
        @Override
        protected List<Field> computeValue(Class<?> type) {
            final List<Field> fields = new ArrayList<>();
            for (Class<?> level = type; level != null && !isJdk(level); level = level.getSuperclass()) {
                for (Field field : level.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers())) {
                        field.setAccessible(true);
                        fields.add(field);
                    }
                }
            }
            return List.copyOf(fields);
        }
    };

    /** The constructor without arguments of a class that is not of the JDK. */
    private static final ClassValue<Constructor<?>> CONSTRUCTORS = new ClassValue<>() {
        @Override
        protected Constructor<?> computeValue(Class<?> type) {
            try {
                final Constructor<?> constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                return constructor;
            } catch (NoSuchMethodException e) {
                throw new IllegalArgumentException(type.getName() + " has no constructor without arguments", e);
            }
        }
    };

    /** What {@code Arrays.asList} gives, which the normaliser puts in a document; the copy is an ordinary list. */
    private static final Class<?> ARRAY_AS_LIST = Arrays.asList().getClass();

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
    public static <T> T copy(T original) {
        return new DocumentCopier().copyRoot(original);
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
    static <T> T copy(T original, IdentityHashMap<Object, Object> pairs) {
        final DocumentCopier copier = new DocumentCopier();
        final T result = copier.copyRoot(original);
        pairs.putAll(copier.copies);
        return result;
    }

    @SuppressWarnings("unchecked")
    private <T> T copyRoot(T original) {
        try {
            return (T) Objects.requireNonNull(copyOf(original));
        } catch (CopyFailure e) {
            throw new IllegalStateException(e.messageFrom("document"), e.getCause());
        }
    }

    /** The instance fields that a copy of this class carries over; the same list on every call. */
    static List<Field> fieldsOf(Class<?> type) {
        return FIELDS.get(type);
    }

    /**
     * A copy that failed. It leaves the place where the bad value sits and each level it passes on its way up puts
     * its own step in front, so the text of the place exists only when there is a failure to report.
     */
    private static final class CopyFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final String before;

        private final String after;

        private final StringBuilder place = new StringBuilder();

        CopyFailure(String before, String after, @Nullable Throwable cause) {
            super(before, cause);
            this.before = before;
            this.after = after;
        }

        CopyFailure under(String step) {
            place.insert(0, step);
            return this;
        }

        String messageFrom(String root) {
            return before + " at " + root + place + after;
        }
    }

    @SuppressWarnings("JavaUtilDate")
    @Nullable private Object copyOf(@Nullable Object value) {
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
            return copyArray(value);
        }
        if (value instanceof Map) {
            return copyMap((Map<?, ?>) value);
        }
        if (value instanceof Collection) {
            return copyCollection((Collection<?>) value);
        }
        if (type.getName().startsWith(MODELS) || type.getName().startsWith(PARSER)) {
            return copyObject(value);
        }
        throw unknown("a value", type);
    }

    private static CopyFailure unknown(String what, Class<?> type) {
        return new CopyFailure("The document holds " + what + " of type " + type.getName(),
                ", which the document copier does not know. Add it to the copier on purpose.", null);
    }

    private Object copyArray(Object array) {
        final Class<?> component = array.getClass().getComponentType();
        final int length = Array.getLength(array);
        final Object copy = Array.newInstance(component, length);
        copies.put(array, copy);
        for (int i = 0; i < length; i++) {
            try {
                Array.set(copy, i, component.isPrimitive() ? Array.get(array, i) : copyOf(Array.get(array, i)));
            } catch (CopyFailure e) {
                throw e.under("[" + i + "]");
            }
        }
        return copy;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object copyMap(Map<?, ?> map) {
        final Map target = newMap(map);
        copies.put(map, target);
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            final Object key;
            try {
                key = copyOf(entry.getKey());
            } catch (CopyFailure e) {
                throw e.under(".key");
            }
            try {
                target.put(key, copyOf(entry.getValue()));
            } catch (CopyFailure e) {
                throw e.under("." + entry.getKey());
            }
        }
        copyDeclaredFields(map, target);
        return target;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object copyCollection(Collection<?> collection) {
        final Collection target = newCollection(collection);
        copies.put(collection, target);
        int index = 0;
        for (Object element : collection) {
            try {
                target.add(copyOf(element));
            } catch (CopyFailure e) {
                throw e.under("[" + index + "]");
            }
            index++;
        }
        copyDeclaredFields(collection, target);
        return target;
    }

    private Object copyObject(Object value) {
        final Object target = instantiate(value.getClass());
        copies.put(value, target);
        copyDeclaredFields(value, target);
        return target;
    }

    /** Copies the fields that a model class adds to the map or the collection it extends. */
    private void copyDeclaredFields(Object from, Object to) {
        for (Field field : fieldsOf(from.getClass())) {
            try {
                final Object value = field.get(from);
                field.set(to, field.getType().isPrimitive() ? value : copyOf(value));
            } catch (CopyFailure e) {
                throw e.under("." + field.getName());
            } catch (ReflectiveOperationException | RuntimeException e) {
                throw new CopyFailure("Cannot copy the field " + field.getDeclaringClass().getName() + "."
                        + field.getName(), "", e);
            }
        }
    }

    private static Object instantiate(Class<?> type) {
        try {
            return CONSTRUCTORS.get(type).newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new CopyFailure("Cannot make a new " + type.getName(), ": it needs a constructor without arguments", e);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map newMap(Map<?, ?> map) {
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
            throw unknown("a map", type);
        }
        return (Map) instantiate(type);
    }

    @SuppressFBWarnings(
            value = "BC_BAD_CAST_TO_ABSTRACT_COLLECTION",
            justification = "The class was just compared with TreeSet, so the collection is sorted")
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Collection newCollection(Collection<?> collection) {
        final Class<?> type = collection.getClass();
        if (type == ArrayList.class || type == ARRAY_AS_LIST) {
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
            throw unknown("a collection", type);
        }
        return (Collection) instantiate(type);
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
                || type == Collections.emptySet().getClass() || type == SpecWarnings.Warning.class;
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

package io.github.mridang.codegen.wasm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.AbstractCollection;
import java.util.AbstractList;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.Queue;
import java.util.SequencedCollection;
import java.util.SequencedMap;
import java.util.SequencedSet;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeReflection;

/**
 * Tells the WebAssembly compiler which classes are read by name while an SDK is generated. The templates read the
 * members of the values they are given, and which members depends on the document. A list recorded from runs over
 * some documents would miss the members that only other documents reach, so whole packages are named here instead.
 */
public final class GeneratorFeature implements Feature {

    /** The classes whose members a template reads, or that Jackson reads and writes. */
    private static final Pattern READ_BY_NAME = Pattern.compile(
            "io/github/mridang/codegen/(?!wasm/).*"
                    + "|org/openapitools/codegen/(Codegen|IJson|InlineModelResolver|SupportingFile|VendorExtension)[^/]*"
                    + "|org/openapitools/codegen/(api|model)/.*"
                    + "|io/swagger/v3/oas/models/.*"
                    + "|io/swagger/v3/core/jackson/.*"
                    + "|io/swagger/models/.*"
                    + "|com/fasterxml/jackson/databind/(JsonNode|node/.*)"
                    + "|com/fasterxml/jackson/core/TreeNode");

    /**
     * The types of the Java class library that the values in a template have. A template asks one for its size, for
     * one, and a list is asked through the interface when its own class is not public.
     */
    private static final List<Class<?>> VALUES = List.of(
            AbstractCollection.class, AbstractList.class, AbstractMap.class, AbstractSet.class, ArrayDeque.class,
            ArrayList.class, BigDecimal.class, BigInteger.class, Boolean.class, Byte.class, CharSequence.class,
            Character.class, Collection.class, Comparable.class, ConcurrentHashMap.class, ConcurrentMap.class,
            Deque.class, Double.class, Enum.class, EnumMap.class, EnumSet.class, Float.class, HashMap.class,
            HashSet.class, Integer.class, Iterable.class, LinkedHashMap.class, LinkedHashSet.class, LinkedList.class,
            List.class, LocalDate.class, Long.class, Map.class, Map.Entry.class, NavigableMap.class, NavigableSet.class,
            Number.class, OffsetDateTime.class, Optional.class, Queue.class, SequencedCollection.class,
            SequencedMap.class, SequencedSet.class, Set.class, Short.class, SortedMap.class, SortedSet.class,
            String.class, TreeMap.class, TreeSet.class, URI.class, UUID.class);

    private static final String CLASS = ".class";

    @Override
    public void beforeAnalysis(BeforeAnalysisAccess access) {
        for (Class<?> value : VALUES) {
            RuntimeReflection.register(value);
            for (Method method : value.getDeclaredMethods()) {
                if (Modifier.isPublic(method.getModifiers()) && method.getParameterCount() == 0) {
                    RuntimeReflection.register(method);
                }
            }
        }
        for (Path entry : access.getApplicationClassPath()) {
            if (Files.isDirectory(entry)) {
                register(access, entry);
            } else if (entry.toString().endsWith(".jar")) {
                try (FileSystem jar = FileSystems.newFileSystem(entry)) {
                    register(access, jar.getPath("/"));
                } catch (IOException e) {
                    throw new UncheckedIOException("Cannot read " + entry, e);
                }
            }
        }
    }

    private static void register(BeforeAnalysisAccess access, Path root) {
        final List<String> names;
        try (Stream<Path> files = Files.walk(root)) {
            names = files.map(file -> root.relativize(file).toString().replace('\\', '/'))
                    .filter(name -> name.endsWith(CLASS))
                    .map(name -> name.substring(0, name.length() - CLASS.length()))
                    .filter(name -> READ_BY_NAME.matcher(name).matches())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + root, e);
        }
        for (String name : names) {
            final Class<?> type = access.findClassByName(name.replace('/', '.'));
            if (type != null) {
                register(type);
            }
        }
    }

    /**
     * Registers what the class declares itself. The inherited members of a thread, for one, lead the compiler to the
     * scheduler of the JVM, which has no counterpart in WebAssembly.
     */
    private static void register(Class<?> type) {
        try {
            RuntimeReflection.register(type);
            RuntimeReflection.register(type.getDeclaredConstructors());
            RuntimeReflection.register(type.getDeclaredMethods());
            RuntimeReflection.register(type.getDeclaredFields());
        } catch (NoClassDefFoundError e) {
            // The class names an optional library that is not there, so no code can use it either.
            return;
        }
    }
}

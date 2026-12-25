package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.TypeRef;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import javax.annotation.Nullable;

/**
 * One operation as the shared generator decided it: its names, its verb and path, its doc text, its signature
 * with the types it prints and the models its file imports. It is immutable. The names, the verb, the path and
 * the doc text are decided first; the signature and the models follow with {@link #withSignature} and
 * {@link #withModels}, because a language may still retype a parameter before they are printed.
 */
public final class DecidedOperation {

    private final String methodName;
    private final String typeStem;
    private final Http http;
    private final Docs docs;
    private final List<Argument> arguments;
    @Nullable
    private final TypeRef returnType;
    private final SortedSet<String> models;
    @Nullable
    private final DecidedBody body;
    @Nullable
    private final DecidedStream stream;
    @Nullable
    private final DecidedPagination pagination;

    DecidedOperation(String methodName, String typeStem, Http http, Docs docs) {
        this(methodName, typeStem, http, docs, List.of(), null, new TreeSet<>(), null, null, null);
    }

    private DecidedOperation(String methodName, String typeStem, Http http, Docs docs, List<Argument> arguments,
            @Nullable TypeRef returnType, SortedSet<String> models, @Nullable DecidedBody body,
            @Nullable DecidedStream stream, @Nullable DecidedPagination pagination) {
        this.body = body;
        this.stream = stream;
        this.pagination = pagination;
        this.methodName = methodName;
        this.typeStem = typeStem;
        this.http = http;
        this.docs = docs;
        this.arguments = List.copyOf(arguments);
        this.returnType = returnType;
        this.models = Collections.unmodifiableSortedSet(new TreeSet<>(models));
    }

    DecidedOperation withSignature(List<Argument> signature, @Nullable TypeRef returns) {
        return new DecidedOperation(methodName, typeStem, http, docs, signature, returns, models,
                body, stream, pagination);
    }

    DecidedOperation withModels(Set<String> names) {
        return new DecidedOperation(methodName, typeStem, http, docs, arguments, returnType, new TreeSet<>(names),
                body, stream, pagination);
    }

    /**
     * The same operation with its request body and its streaming decided.
     *
     * @param decidedBody the request body
     * @param decidedStream the streaming
     * @return the operation
     */
    public DecidedOperation withStream(DecidedBody decidedBody, DecidedStream decidedStream) {
        return new DecidedOperation(methodName, typeStem, http, docs, arguments, returnType, models,
                decidedBody, decidedStream, pagination);
    }

    /**
     * The same operation with its paging decided, which replaces any earlier answer.
     *
     * @param paged the paging, or null when the operation gets no paged method
     * @return the operation
     */
    public DecidedOperation withPagination(@Nullable DecidedPagination paged) {
        return new DecidedOperation(methodName, typeStem, http, docs, arguments, returnType, models,
                body, stream, paged);
    }

    /** The request body, or null before it is decided. */
    @Nullable
    public DecidedBody body() {
        return body;
    }

    /** How the operation streams, or null before it is decided. */
    @Nullable
    public DecidedStream stream() {
        return stream;
    }

    /** How the operation pages, or null when it has no paged method or before it is decided. */
    @Nullable
    public DecidedPagination pagination() {
        return pagination;
    }

    /** The name of the method, as the language writes it. */
    public String methodName() {
        return methodName;
    }

    /** The stem of the type names of the operation, the same in every SDK. */
    public String typeStem() {
        return typeStem;
    }

    /** The name of the operation's Options class. */
    public String optionsClassName() {
        return typeStem + "Options";
    }

    /** The name of the operation's Server class. */
    public String serverClassName() {
        return typeStem + "Server";
    }

    /** The verb and the path of the operation. */
    public Http http() {
        return http;
    }

    /** The doc text of the operation. */
    public Docs docs() {
        return docs;
    }

    /**
     * The arguments of the method in signature order, required first, with the server selector where the
     * operation declares servers. The authentication argument is not part of it.
     */
    public List<Argument> arguments() {
        return arguments;
    }

    /** The type the method returns, or null when it returns nothing. */
    @Nullable
    public TypeRef returnType() {
        return returnType;
    }

    /** The class names of the generated models the operation uses, sorted. */
    public SortedSet<String> models() {
        return models;
    }

    /**
     * The verb and the path of an operation.
     *
     * @param method the HTTP method
     * @param path the path template of the resource
     * @param declared whether the operation carries its method itself (an OpenAPI 3.2 QUERY operation or
     *     one of {@code additionalOperations}), so the method is kept exactly as declared
     */
    public record Http(@Nullable String method, @Nullable String path, boolean declared) {
        /** HTTP methods that never change server state (RFC 9110 and the QUERY draft). */
        private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS", "TRACE", "QUERY");

        /** HTTP methods whose repetition has the same effect as one call. */
        private static final Set<String> IDEMPOTENT =
                Set.of("GET", "HEAD", "OPTIONS", "TRACE", "QUERY", "PUT", "DELETE");

        /**
         * The safe methods, sorted, for the transports that list them.
         *
         * @return the methods
         */
        public static List<String> safeMethods() {
            return List.copyOf(new TreeSet<>(SAFE));
        }

        /**
         * The idempotent methods, sorted, for the transports that list them.
         *
         * @return the methods
         */
        public static List<String> idempotentMethods() {
            return List.copyOf(new TreeSet<>(IDEMPOTENT));
        }

        /** Whether the method is safe (read-only). The single classification every transport shares (F838). */
        public boolean safe() {
            return method != null && SAFE.contains(method.toUpperCase(Locale.ROOT));
        }

        /** Whether the method is idempotent, so a transport may replay it after a stale connection. */
        public boolean idempotent() {
            return method != null && IDEMPOTENT.contains(method.toUpperCase(Locale.ROOT));
        }
    }

    /**
     * The doc text of an operation, without the HTML entities the document may carry.
     *
     * @param notes the description, as the openapi-generator base class escaped it for code
     * @param unescapedNotes the description as the document wrote it
     */
    public record Docs(@Nullable String summary, @Nullable String notes, @Nullable String unescapedNotes) {}

    /**
     * One argument of an operation's method.
     *
     * @param name the name of the argument, as the language writes it
     * @param type the printed type of the argument
     * @param optional whether a caller may leave the argument out
     * @param nullable whether the schema of the argument admits null, whether or not a caller must pass
     *     it
     */
    public record Argument(
            Role role,
            @Nullable String name,
            @Nullable TypeRef type,
            boolean optional,
            boolean nullable) {
        /** What an argument carries. */
        public enum Role {
            PATH("path"), BODY("body"), SERVER("server"), OPTIONS("options");

            private final String key;

            Role(String key) {
                this.key = key;
            }

            /** The word the templates know the role by. */
            public String key() {
                return key;
            }
        }

    }
}

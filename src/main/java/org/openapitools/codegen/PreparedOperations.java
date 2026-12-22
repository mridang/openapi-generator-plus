package org.openapitools.codegen;

import io.github.mridang.codegen.generators.files.GenerationPool;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.servers.Server;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The operations of a document, built on the {@link GenerationPool} before upstream asks for them.
 *
 * <p>Upstream walks the paths, builds one operation after another and puts each into its group, where the order
 * decides which of two equal names is numbered. Only the building runs in parallel here. The walk stays the
 * upstream one: it takes the finished operations through {@link #asConfig}, in the order of the document.
 */
final class PreparedOperations {

    /** One call of {@code fromOperation} that upstream is going to make. */
    private static final class Call {

        private final String path;

        private final String method;

        @Nullable
        private final List<Server> servers;

        Call(String path, String method, @Nullable List<Server> servers) {
            this.path = path;
            this.method = method;
            this.servers = servers;
        }
    }

    private final CodegenConfig config;

    /** The results that were not taken yet, by the operation of the document, in the order of the calls. */
    private final IdentityHashMap<Operation, Deque<CodegenOperation>> finished = new IdentityHashMap<>();

    /**
     * Builds every operation of the paths. An operation whose building fails is left out, so that upstream builds
     * it again and reports the failure where a serial run does.
     *
     * @param config the generator, which can build several operations at a time
     * @param paths the paths of the document
     */
    PreparedOperations(CodegenConfig config, Map<String, PathItem> paths) {
        this.config = config;
        final IdentityHashMap<Operation, List<Call>> calls = new IdentityHashMap<>();
        final List<Operation> order = new ArrayList<>();
        paths.forEach((path, item) -> {
            add(calls, order, path, "get", item.getGet(), item);
            add(calls, order, path, "head", item.getHead(), item);
            add(calls, order, path, "put", item.getPut(), item);
            add(calls, order, path, "post", item.getPost(), item);
            add(calls, order, path, "delete", item.getDelete(), item);
            add(calls, order, path, "patch", item.getPatch(), item);
            add(calls, order, path, "options", item.getOptions(), item);
            add(calls, order, path, "trace", item.getTrace(), item);
        });
        final List<GenerationPool.Outcome<Deque<CodegenOperation>>> outcomes = GenerationPool.shared()
                .mapSettled(order, operation -> build(operation, calls.getOrDefault(operation, List.of())));
        for (int i = 0; i < order.size(); i++) {
            final Deque<CodegenOperation> built = outcomes.get(i).value();
            if (built != null) {
                finished.put(order.get(i), built);
            }
        }
    }

    /** Notes the calls for one operation: one per tag, and one for an operation without a tag. */
    private static void add(IdentityHashMap<Operation, List<Call>> calls, List<Operation> order, String path, String method,
            @Nullable Operation operation, PathItem item) {
        if (operation == null || (operation.getExtensions() != null
                && Boolean.TRUE.equals(operation.getExtensions().get(CodegenConstants.X_INTERNAL)))) {
            return;
        }
        takeParametersOfPath(operation, item);
        final List<Call> mine = calls.computeIfAbsent(operation, key -> {
            order.add(key);
            return new ArrayList<>();
        });
        final int tags = operation.getTags() == null || operation.getTags().isEmpty() ? 1 : operation.getTags().size();
        for (int i = 0; i < tags; i++) {
            mine.add(new Call(path, method, item.getServers()));
        }
    }

    /** Gives an operation the parameters of its path, as the walk does before it builds the operation. */
    private static void takeParametersOfPath(Operation operation, PathItem item) {
        if (item.getParameters() == null) {
            return;
        }
        final Set<String> own = new HashSet<>();
        if (operation.getParameters() != null) {
            operation.getParameters().forEach(parameter -> own.add(idOf(parameter)));
        }
        for (final Parameter parameter : item.getParameters()) {
            if (!own.contains(idOf(parameter))) {
                operation.addParametersItem(parameter);
            }
        }
    }

    private static String idOf(Parameter parameter) {
        return parameter.get$ref() == null ? parameter.getName() + ":" + parameter.getIn() : parameter.get$ref();
    }

    private Deque<CodegenOperation> build(Operation operation, List<Call> calls) {
        final Deque<CodegenOperation> built = new ArrayDeque<>(calls.size());
        for (final Call call : calls) {
            built.add(config.fromOperation(call.path, call.method, operation, call.servers));
        }
        return built;
    }

    /**
     * The generator as upstream sees it during the walk: it hands over the finished operations and passes every
     * other call on.
     *
     * @return the view
     */
    CodegenConfig asConfig() {
        return (CodegenConfig) Proxy.newProxyInstance(CodegenConfig.class.getClassLoader(),
                new Class<?>[] {CodegenConfig.class}, (proxy, method, arguments) -> {
                    if ("fromOperation".equals(method.getName()) && arguments != null) {
                        final Deque<CodegenOperation> built = finished.get((Operation) arguments[2]);
                        if (built != null && !built.isEmpty()) {
                            return built.remove();
                        }
                    }
                    try {
                        return method.invoke(config, arguments);
                    } catch (InvocationTargetException e) {
                        throw e.getCause() == null ? e : e.getCause();
                    }
                });
    }
}

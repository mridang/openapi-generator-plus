package io.github.mridang.codegen.generators.java;

import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

/**
 * The lists the logicless Java templates of one operation loop over, read as {@code
 * vendorExtensions.javaOp}. Every decision about what the code and the documentation of an operation
 * print is made here; a list of no items or one item is an optional block. The answers are read when
 * the template is rendered.
 */
public final class JavaOperationView {

    /** The key the view is kept under in the vendor extensions. */
    static final String KEY = "javaOp";

    private final CodegenOperation operation;
    private final DocText docText;

    JavaOperationView(CodegenOperation operation, DocText docText) {
        this.operation = operation;
        this.docText = docText;
    }

    /**
     * Puts the view on the operation and on its servers, which carry vendor extensions of their own.
     *
     * @param operation the operation
     * @param docText how prose is written into a comment
     */
    static void attach(CodegenOperation operation, DocText docText) {
        final JavaOperationView view = new JavaOperationView(operation, docText);
        operation.vendorExtensions.put(KEY, view);
        if (operation.servers != null) {
            operation.servers.forEach(server -> server.vendorExtensions.put(KEY, view));
        }
    }

    private DecidedCall call() {
        return (DecidedCall) Objects.requireNonNull(operation.vendorExtensions.get("decidedCall"));
    }

    private Map<?, ?> decorators() {
        final Object op = operation.vendorExtensions.get("op");
        return op instanceof Map ? (Map<?, ?>) op : Map.of();
    }

    static boolean truthy(@Nullable Object value) {
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    private static boolean some(@Nullable List<?> list) {
        return list != null && !list.isEmpty();
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    /** The notes of the operation as documentation prose, when it has any. */
    public List<String> notes() {
        final DecidedOperationView view =
                (DecidedOperationView) Objects.requireNonNull(operation.vendorExtensions.get("decided"));
        return OptionalBlock.of(view.opNotesDoc());
    }

    /** The summaries of the declared responses as documentation prose. */
    public List<Object> responseSummaryDocs() {
        final DecidedOperationView view =
                (DecidedOperationView) Objects.requireNonNull(operation.vendorExtensions.get("decided"));
        final Object summaries = view.opResponseSummaryDocs();
        return summaries instanceof List ? new ArrayList<Object>((List<?>) summaries) : List.of();
    }

    /** One item when the documentation names the scopes the operation needs. */
    public List<Boolean> scopeNotes() {
        return when(truthy(decorators().get("hasScopeSummary")));
    }

    /** One item when the operation returns a value. */
    public List<Boolean> returning() {
        return when(call().callReturns());
    }

    /** One item when the operation returns nothing. */
    public List<Boolean> returningNothing() {
        return when(!call().callReturns());
    }

    /** One item when the operation is deprecated. */
    public List<Boolean> deprecated() {
        return when(operation.isDeprecated);
    }

    /** The external documentation of the operation, with its description escaped for Javadoc. */
    public List<Map<String, String>> externalDocumentation() {
        if (operation.externalDocs == null) {
            return List.of();
        }
        final String description = operation.externalDocs.getDescription();
        final String url = operation.externalDocs.getUrl();
        return List.of(Map.of(
                "url", url == null ? "" : url,
                "description",
                docText.comment(DocText.Unescape.DOUBLE_QUOTED.apply(description == null ? "" : description))));
    }

    /** The first server of the operation, when it declares servers of its own. */
    public List<CodegenServer> firstServers() {
        return some(operation.servers) ? OptionalBlock.of(operation.servers.get(0)) : List.of();
    }

    private boolean hasDeclaredOptions() {
        return some(operation.queryParams) || some(operation.headerParams)
                || some(operation.formParams) || some(operation.cookieParams);
    }

    /** One item when the operation declares a parameter that travels on the options object. */
    public List<Boolean> declaredOptions() {
        return when(hasDeclaredOptions());
    }

    /** One item when the options object exists only for the per-call settings. */
    public List<Boolean> settingsOptions() {
        return when(!hasDeclaredOptions() && truthy(decorators().get("optionsForEveryOperation")));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(String key) {
        final Object rows = decorators().get(key);
        return rows instanceof List ? (List<Map<String, Object>>) rows : List.of();
    }

    /** The examples of the operation; the first one opens a paragraph. */
    public List<Object> examples() {
        final List<Object> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("operationExamples")) {
            final Map<String, Object> item = new HashMap<>(row);
            item.put("openingExamples", when(out.isEmpty()));
            item.put("followingExamples", when(!out.isEmpty()));
            item.put("exampleDescriptions", when(truthy(row.get("hasDescription"))));
            out.add(item);
        }
        return out;
    }

    /** The exposed vendor extensions of the operation, escaped for Javadoc; the first opens a paragraph. */
    public List<Object> extensions() {
        final List<Object> out = new ArrayList<>();
        for (final Map<String, Object> row : rows("exposedExtensions")) {
            final Map<String, Object> item = new HashMap<>();
            item.put("openingExtensions", when(out.isEmpty()));
            item.put("followingExtensions", when(!out.isEmpty()));
            item.put("name", docText.comment(Objects.toString(row.get("name"), "")));
            item.put("value", docText.comment(Objects.toString(row.get("value"), "")));
            out.add(item);
        }
        return out;
    }

    /** The path parameters as the documentation lists them. */
    public List<DocumentedParameter> pathParameterDocs() {
        final List<DocumentedParameter> out = new ArrayList<>();
        if (operation.pathParams != null) {
            operation.pathParams.forEach(p -> out.add(new DocumentedParameter(p)));
        }
        return out;
    }

    /** The request body as the documentation lists it, when there is one. */
    public List<DocumentedParameter> bodyParameterDocs() {
        return operation.bodyParam == null ? List.of() : List.of(new DocumentedParameter(operation.bodyParam));
    }

    /** A parameter as its line of documentation reads it. */
    public static final class DocumentedParameter implements Mustache.CustomContext {
        private final CodegenParameter parameter;

        DocumentedParameter(CodegenParameter parameter) {
            this.parameter = parameter;
        }

        @Override
        @Nullable
        public Object get(String name) {
            switch (name) {
                case "paramName":
                    return parameter.paramName;
                case "vendorExtensions":
                    return parameter.vendorExtensions;
                case "deprecatedMarks":
                    return OptionalBlock.when(parameter.isDeprecated);
                default:
                    return null;
            }
        }
    }
}

package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.github.mridang.codegen.generators.model.CodeNames;
import io.github.mridang.codegen.generators.model.TypeRef;
import io.github.mridang.codegen.generators.operation.DecidedOperation.Argument;
import io.swagger.v3.oas.models.Operation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.apache.commons.text.StringEscapeUtils;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;

/**
 * Decides the {@link DecidedOperation} of each operation, the same way for every language. It reads the
 * operation the openapi-generator base class built and never writes to it: the adapter copies the decisions to
 * where the templates read them.
 */
public final class SharedOperationGenerator {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final CodeNames names;

    /**
     * @param names the names of the language under generation
     */
    public SharedOperationGenerator(CodeNames names) {
        this.names = names;
    }

    /**
     * The verb and the path of an operation of the document. A QUERY operation or one of
     * {@code additionalOperations} sits in a path item of its own, keyed {@code "<path> <METHOD>"}, with its
     * method carried on the operation (D159, D160).
     *
     * @param path the key of the path item
     * @param method the method the path item declares the operation under
     * @param operation the operation
     * @return the verb and the path to generate
     */
    public static DecidedOperation.Http http(String path, String method, Operation operation) {
        String declared = OpenApi32ParserExtension.declaredMethod(operation);
        return declared == null
                ? new DecidedOperation.Http(method, path, false)
                : new DecidedOperation.Http(declared, OpenApi32ParserExtension.resourcePath(path), true);
    }

    /**
     * Decides the names, the verb, the path and the doc text of an operation.
     *
     * @param op the operation, with the doc text as the base class left it
     * @param declaredMethod whether the operation carries its method itself, see {@link #http}
     * @return the decided operation, without a signature or models yet
     */
    public DecidedOperation decide(CodegenOperation op, boolean declaredMethod) {
        return new DecidedOperation(
                op.operationId == null ? "" : op.operationId,
                names.operationTypeName(op.operationId == null ? "" : op.operationId, op.operationIdOriginal),
                new DecidedOperation.Http(op.httpMethod, op.path, declaredMethod),
                new DecidedOperation.Docs(docText(op.summary), docText(op.notes), docText(op.unescapedNotes)));
    }

    /**
     * The text of a description, summary or response message. The base class escapes HTML characters, and a
     * comment in source code shows the characters themselves.
     *
     * @param text the text as the base class left it
     * @return the text without HTML entities, or null for null
     */
    @Nullable
    public static String docText(@Nullable String text) {
        return StringEscapeUtils.unescapeHtml4(text);
    }

    /**
     * Decides the signature of an operation: the path parameters in order, the body, the server selector of an
     * operation that declares servers, and the Options object, ordered required first. The server selector
     * sits ahead of the Options object, so an optional server keeps its position when the Options object is
     * optional too. An operation takes an Options object when it has a query, header, form or cookie
     * parameter, when it has authentication (the object carries the per-call authenticator) or when the
     * language mints one for every operation; the object is optional unless it has a required field.
     *
     * @param decided the operation as decided so far
     * @param op the operation, with the types as the language prints them
     * @param optionsFieldRequired whether the Options object has a required field
     * @param optionsForEveryOperation whether the language mints an Options object for every operation
     * @param modelNames the class names of the generated models, which a printed type may name
     * @return the operation with its arguments and return type
     */
    public DecidedOperation withSignature(DecidedOperation decided, CodegenOperation op,
            boolean optionsFieldRequired, boolean optionsForEveryOperation, Collection<String> modelNames) {
        List<Argument> arguments = new ArrayList<>();
        if (op.pathParams != null) {
            for (CodegenParameter p : op.pathParams) {
                arguments.add(new Argument(Argument.Role.PATH, p.paramName, ref(p.dataType, modelNames),
                        false, p.isNullable));
            }
        }
        if (op.bodyParam != null) {
            arguments.add(new Argument(Argument.Role.BODY, op.bodyParam.paramName,
                    ref(op.bodyParam.dataType, modelNames), !op.bodyParam.required, op.bodyParam.isNullable));
        }
        if (nonEmpty(op.servers)) {
            arguments.add(new Argument(Argument.Role.SERVER, "server",
                    ref(decided.serverClassName(), modelNames), true, false));
        }
        if (nonEmpty(op.queryParams) || nonEmpty(op.headerParams) || nonEmpty(op.formParams)
                || nonEmpty(op.cookieParams) || op.hasAuthMethods || optionsForEveryOperation) {
            arguments.add(new Argument(Argument.Role.OPTIONS, "options",
                    ref(decided.optionsClassName(), modelNames), !optionsFieldRequired, false));
        }
        return decided.withSignature(requiredFirst(arguments, Argument::optional), ref(op.returnType, modelNames));
    }

    private static boolean nonEmpty(@Nullable List<?> list) {
        return list != null && !list.isEmpty();
    }

    @Nullable
    private static TypeRef ref(@Nullable String text, Collection<String> modelNames) {
        return text == null ? null : TypeRef.ofText(text, modelNames);
    }

    /**
     * Orders parameters required first, then optional, keeping the spec order inside each group. A required
     * parameter after an optional one is a syntax error in TypeScript (TS1016) and Python ("Parameter without
     * a default cannot follow a parameter with a default"). Every signature and request wrapper reads this one
     * order, so no language re-sorts its own parameters.
     *
     * @param items the parameters in spec order
     * @param optional whether a parameter is optional
     * @param <T> the type of a parameter
     * @return the parameters, required first
     */
    public static <T> List<T> requiredFirst(List<T> items, Predicate<T> optional) {
        List<T> ordered = new ArrayList<>(items.size());
        for (T item : items) {
            if (!optional.test(item)) {
                ordered.add(item);
            }
        }
        for (T item : items) {
            if (optional.test(item)) {
                ordered.add(item);
            }
        }
        return ordered;
    }

    /**
     * Decides which generated models an operation uses: what every parameter, the body, the return type and
     * each response's type names (a streamed operation's item type is its 2xx response type).
     *
     * @param decided the operation as decided so far
     * @param op the operation, with the types as the language prints them
     * @param knownModels the class names of every model in the document
     * @return the operation with its models
     */
    public DecidedOperation withModels(DecidedOperation decided, CodegenOperation op, Set<String> knownModels) {
        Set<String> found = new TreeSet<>();
        Set<CodegenProperty> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (op.allParams != null) {
            for (CodegenParameter param : op.allParams) {
                collectParameter(param, found, seen);
            }
        }
        collectParameter(op.bodyParam, found, seen);
        add(found, op.returnBaseType);
        collectProperty(op.returnProperty, found, seen);
        if (op.responses != null) {
            for (CodegenResponse response : op.responses) {
                if (response != null) {
                    add(found, response.baseType);
                    collectProperty(response.items, found, seen);
                }
            }
        }
        found.retainAll(knownModels);
        return decided.withModels(found);
    }

    /**
     * The names that may be models a parameter refers to: its base type, the identifiers of its printed type
     * and its items. A parameter whose schema is an inline composition has no base type, only the printed
     * type. The caller keeps the names that are models.
     *
     * @param parameter the parameter
     * @return the candidate names, sorted
     */
    public static SortedSet<String> parameterModelCandidates(CodegenParameter parameter) {
        SortedSet<String> found = new TreeSet<>();
        collectParameter(parameter, found, Collections.newSetFromMap(new IdentityHashMap<>()));
        return found;
    }

    private static void collectParameter(
            @Nullable CodegenParameter param, Set<String> found, Set<CodegenProperty> seen) {
        if (param == null) {
            return;
        }
        add(found, param.baseType);
        if (param.dataType != null) {
            Matcher identifiers = IDENTIFIER.matcher(param.dataType);
            while (identifiers.find()) {
                found.add(identifiers.group());
            }
        }
        collectProperty(param.items, found, seen);
    }

    private static void collectProperty(
            @Nullable CodegenProperty prop, Set<String> found, Set<CodegenProperty> seen) {
        if (prop == null || !seen.add(prop)) {
            return;
        }
        add(found, prop.complexType);
        if (prop.complexType == null && prop.isModel) {
            add(found, prop.baseType);
        }
        collectProperty(prop.items, found, seen);
        collectProperty(prop.additionalProperties, found, seen);
    }

    private static void add(Set<String> found, @Nullable String name) {
        if (name != null) {
            found.add(name);
        }
    }

    /**
     * Decides the imports of one operations file from its operations: an entry for a model no operation of the
     * file uses is dropped, a model an operation uses is added, and an entry that is not a model is kept unless
     * the base class only took a library type for a model. The entries are sorted by class name.
     *
     * @param existing the imports the base class collected
     * @param operations the decided operations of the file
     * @param knownModels the class names of every model in the document
     * @param mappings the imports the language declares for a name
     * @param modelImport the import of a model class
     * @return the imports of the file
     */
    public static List<Map<String, String>> imports(List<Map<String, String>> existing,
            Collection<DecidedOperation> operations, Set<String> knownModels, Map<String, String> mappings,
            UnaryOperator<String> modelImport) {
        Set<String> used = new TreeSet<>();
        operations.forEach(operation -> used.addAll(operation.models()));
        List<Map<String, String>> imports = new ArrayList<>();
        Set<String> present = new HashSet<>();
        for (Map<String, String> entry : existing) {
            String classname = entry.get("classname");
            if (classname != null && knownModels.contains(classname) && !used.contains(classname)) {
                continue;
            }
            if (classname != null && !knownModels.contains(classname)
                    && modelImport.apply(classname).equals(entry.get("import"))) {
                continue;
            }
            imports.add(entry);
            if (classname != null) {
                present.add(classname);
            }
        }
        for (String name : used) {
            if (!present.contains(name)) {
                String mapping = mappings.get(name);
                Map<String, String> entry = new LinkedHashMap<>();
                entry.put("import", mapping != null ? mapping : modelImport.apply(name));
                entry.put("classname", name);
                imports.add(entry);
            }
        }
        imports.sort(Comparator.comparing(entry -> entry.getOrDefault("classname", "")));
        return imports;
    }

    /**
     * Whether an import line names a type. The base class also collects lines for names that start with a
     * lower-case letter, which are not types.
     *
     * @param importLine the import line, or null
     * @return false when the last name of the line starts with a lower-case letter
     */
    public static boolean importsType(@Nullable String importLine) {
        if (importLine == null) {
            return true;
        }
        int lastSpace = importLine.lastIndexOf(' ');
        String name = importLine.substring((lastSpace >= 0 ? lastSpace : importLine.lastIndexOf('.')) + 1);
        return name.isEmpty() || !Character.isLowerCase(name.charAt(0));
    }
}

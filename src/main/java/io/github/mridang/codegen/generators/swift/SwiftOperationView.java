package io.github.mridang.codegen.generators.swift;

import com.samskivert.mustache.Mustache;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;

/**
 * What the Swift API templates print for one operation, decided for logicless templates: every
 * optional part is a list of no items or one, and every item of a list carries its own separator.
 */
public final class SwiftOperationView {

    private static final String SEPARATOR = ", ";

    private final CodegenOperation operation;
    private final Map<String, Object> decorators;

    @SuppressWarnings("unchecked")
    SwiftOperationView(CodegenOperation operation) {
        this.operation = operation;
        final Object decorator = operation.vendorExtensions.get("op");
        this.decorators = decorator instanceof Map ? (Map<String, Object>) decorator : Map.of();
    }

    /** Whether a template engine would have opened a section on the value. */
    static boolean truthy(@Nullable Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        return value != null && !value.toString().isEmpty();
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(truthy(decorators.get(key)));
    }

    /** One item when the operation is deprecated. */
    public List<Boolean> deprecations() {
        return OptionalBlock.when(operation.isDeprecated);
    }

    /** One item when the operation is only offered as a stream of events. */
    public List<Boolean> streams() {
        return when("streamOnly");
    }

    /** One item when the operation answers with one result. */
    public List<Boolean> calls() {
        return OptionalBlock.when(!truthy(decorators.get("streamOnly")));
    }

    /** One item when the operation has a paged method. */
    public List<Boolean> pages() {
        return when("hasPagesMethod");
    }

    /** One item when the caller chooses the request content type. */
    public List<Boolean> contentTypeChoices() {
        return when("hasMultipleConsumes");
    }

    /** One item when the operation declares error responses. */
    public List<Boolean> errorResponseHeadings() {
        return when("hasErrorResponses");
    }

    /** The return type, as a block of no items when the operation returns nothing. */
    public List<String> returns() {
        final String type = operation.returnType;
        return OptionalBlock.of(type == null || type.isEmpty() ? null : type);
    }

    /** The arguments of the full signature, each with the separator that follows it. */
    public List<Item> signature() {
        final Object call = operation.vendorExtensions.get("decidedCall");
        final List<DecidedCall.Argument> arguments = ((DecidedCall) Objects.requireNonNull(call)).callSignature();
        return items(arguments, argument -> argument::get);
    }

    /** What separates the signature from an argument that follows it: nothing when it is empty. */
    public String afterSignature() {
        return signature().isEmpty() ? "" : SEPARATOR;
    }

    /** The required arguments of the signature, each with the separator that follows it. */
    public List<Item> requiredSignature() {
        final Object required = decorators.get("signatureArgsRequired");
        final List<?> arguments = required instanceof List ? (List<?>) required : List.of();
        return items(arguments, argument -> ((Map<?, ?>) argument)::get);
    }

    static <T> List<Item> items(List<T> values, Function<T, Function<String, Object>> reader) {
        final List<Item> items = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            items.add(new Item(reader.apply(values.get(i)), i == values.size() - 1 ? "" : SEPARATOR));
        }
        return items;
    }

    /** One entry of a printed list: the entries of the value it wraps, and the separator after it. */
    public static final class Item implements Mustache.CustomContext {

        private final Function<String, Object> values;
        private final String separator;

        Item(Function<String, Object> values, String separator) {
            this.values = values;
            this.separator = separator;
        }

        @Override
        @Nullable
        public Object get(String name) {
            return "separator".equals(name) ? separator : values.apply(name);
        }
    }
}

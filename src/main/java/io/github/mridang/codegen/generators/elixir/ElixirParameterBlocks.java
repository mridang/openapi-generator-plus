package io.github.mridang.codegen.generators.elixir;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenParameter;

/** The blocks of one parameter in the logicless API template. */
public final class ElixirParameterBlocks {

    private final CodegenParameter param;
    private final UnaryOperator<String> comment;

    ElixirParameterBlocks(CodegenParameter param, UnaryOperator<String> comment) {
        this.param = param;
        this.comment = comment;
    }

    private DecidedParameter decided() {
        return (DecidedParameter) java.util.Objects.requireNonNull(param.vendorExtensions.get("decided"));
    }

    /** The description as comment text, none when the parameter has none. */
    public List<String> descriptions() {
        return OptionalBlock.of(isSet(param.description) ? comment.apply(String.valueOf(param.description)) : null);
    }

    /** What the path holds where this parameter's value goes. */
    public String placeholder() {
        return "{" + param.vendorExtensions.get("wireLiteral") + "}";
    }




    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided(), this);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(decided(), this);
    }


    public boolean emptyListGuards() {
        return param.isExplode;
    }

    /** The guard that refuses an empty list of an exploded parameter, none when the parameter is not exploded. */
    public String listGuard() {
        return emptyListGuards() ? " and options." + ElixirOperationBlocks.escaped(param.paramName) + " != []" : "";
    }

    /** The text the description adds after the parameter name in the parameter list, none when it has none. */
    public String descriptionSuffix() {
        final List<String> described = descriptions();
        return described.isEmpty() ? "" : " - " + described.getFirst();
    }



    public boolean requiredFieldsFlag() {
        return param.required;
    }

    public boolean optionalFieldsFlag() {
        return !param.required;
    }

    /** The named examples of the parameter, none when it has none. */
    public List<?> exNamedExamples() {
        final Object examples = param.vendorExtensions.get("pluralExamples");
        return examples instanceof List ? (List<?>) examples : List.of();
    }
}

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
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided());
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(decided());
    }


    public List<Boolean> emptyListGuards() {
        return OptionalBlock.when(param.isExplode);
    }



    public List<Boolean> requiredFields() {
        return OptionalBlock.when(param.required);
    }

    public List<Boolean> optionalFields() {
        return OptionalBlock.when(!param.required);
    }

    /** The named examples of the parameter, none when it has none. */
    public List<?> exNamedExamples() {
        final Object examples = param.vendorExtensions.get("pluralExamples");
        return examples instanceof List ? (List<?>) examples : List.of();
    }
}

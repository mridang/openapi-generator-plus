package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.operation.OperationProse;
import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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



    public boolean emptyListGuards() {
        return param.isExplode;
    }

    /** The guard that refuses an empty list of an exploded parameter, none when the parameter is not exploded. */
    public String listGuard() {
        return emptyListGuards() ? " and options." + param.paramName + " != []" : "";
    }

    /** The text the description adds after the parameter name in the parameter list, none when it has none. */
    public String descriptionSuffix() {
        final List<String> described = descriptions();
        return described.isEmpty() ? "" : " - " + described.getFirst() + OperationProse.parameterNote(param);
    }



    /** Whether a cookie parameter is written as a plain value, which every cookie without a style is. */
    public boolean unstyledCookie() {
        return !decided().cookieStyle();
    }

    /** The statement that adds a required form field to the request body, none for an optional field. */
    public List<String> requiredFormFieldLines() {
        return OptionalBlock.of(param.required ? "request_body = request_body ++ [{\"" + wire() + "\", " + formValue()
                + "}]" : null);
    }

    /** The statement that adds an optional form field to the request body when the option is given. */
    public List<String> optionalFormFieldLines() {
        return OptionalBlock.of(param.required ? null : "request_body = if not is_nil(options) and not is_nil(options."
                + param.paramName + "), do: request_body ++ [{\"" + wire() + "\", " + formValue()
                + "}], else: request_body");
    }

    /** The wire name of the parameter, as the inside of a string literal. */
    private String wire() {
        return Objects.toString(param.vendorExtensions.get("wireLiteral"), "");
    }

    /** The value that a form field of the request body sends, as the Elixir expression that writes it. */
    private String formValue() {
        final Object texts = param.vendorExtensions.get("elixirText");
        return texts instanceof Map ? Objects.toString(((Map<?, ?>) texts).get("formValue"), "") : "";
    }

    /** The named examples of the parameter, none when it has none. */
    public List<?> exNamedExamples() {
        final Object examples = param.vendorExtensions.get("pluralExamples");
        return examples instanceof List ? (List<?>) examples : List.of();
    }
}

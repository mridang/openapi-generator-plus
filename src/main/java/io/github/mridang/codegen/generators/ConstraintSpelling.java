package io.github.mridang.codegen.generators;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenModel;

/**
 * How a language spells the names and literals its client-side validator writes. The spelled values
 * are put beside the values they come from, so a template prints them as they are.
 */
public final class ConstraintSpelling {

    private final UnaryOperator<String> functionName;
    private final BiFunction<String, String, String> patternName;
    private final UnaryOperator<String> limit;
    private final UnaryOperator<String> pattern;

    /**
     * @param functionName the part of a validating function's name that names the model
     * @param patternName the name of a compiled pattern, from the model and the property
     * @param limit a bound as a numeric literal of the language
     * @param pattern a pattern as the language's regular expression takes it
     */
    public ConstraintSpelling(UnaryOperator<String> functionName, BiFunction<String, String, String> patternName,
            UnaryOperator<String> limit, UnaryOperator<String> pattern) {
        this.functionName = functionName;
        this.patternName = patternName;
        this.limit = limit;
        this.pattern = pattern;
    }

    /** Every name and literal as it is written in the document. */
    public static ConstraintSpelling plain() {
        return new ConstraintSpelling(name -> name, (model, property) -> property, text -> text, text -> text);
    }

    /**
     * Spells the names and literals of one model that {@link ConstraintChecks#mark} found to validate.
     *
     * @param model the model, with its {@code constraintProps}
     */
    @SuppressWarnings("unchecked")
    public void spell(CodegenModel model) {
        model.vendorExtensions.put("validatorName", functionName.apply(model.classname));
        final List<Map<String, Object>> properties = (List<Map<String, Object>>) Objects.requireNonNull(
                model.vendorExtensions.get("constraintProps"));
        for (final Map<String, Object> property : properties) {
            spellNested(property, "nestedModel", "nestedValidatorName");
            spellNested(property, "nestedItemsModel", "nestedItemsValidatorName");
            for (final Map<String, Object> check
                    : (List<Map<String, Object>>) Objects.requireNonNull(property.get("checks"))) {
                check.put("comparableLimit", Objects.requireNonNullElse(check.get(
                        Boolean.TRUE.equals(check.get("limitBeyondDouble")) ? "limitDouble" : "limit"), ""));
                check.put("limitLiteral", limit.apply(String.valueOf(check.getOrDefault("limit", ""))));
                check.put("patternName", patternName.apply(model.classname, String.valueOf(property.get("name"))));
                check.put("patternText", pattern.apply(String.valueOf(check.getOrDefault("pattern", ""))));
            }
        }
    }

    private void spellNested(Map<String, Object> property, String from, String to) {
        final Object nested = property.get(from);
        if (nested != null) {
            property.put(to, functionName.apply(nested.toString()));
        }
    }
}

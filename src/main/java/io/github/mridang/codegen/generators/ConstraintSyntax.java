package io.github.mridang.codegen.generators;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenModel;

/**
 * How a language writes its client-side validator. A language declares text and the names it uses;
 * which text a check gets is decided here, and the written values are put on the check, so a
 * validator template loops over the checks and prints them.
 *
 * <p>A rule belongs to a key of the check and has a condition: a comma-separated list of terms, all
 * of which must hold. A term is a JSON Schema keyword (the check is of that keyword) or {@code +name}
 * (the check carries a value under {@code name} that is not {@code false}), and either may be negated
 * with {@code !}. An empty condition always holds. The first rule of a key whose condition holds
 * writes the key. Its text may contain {@code %{limit}}, {@code %{limitDouble}}, {@code %{keyword}},
 * {@code %{Keyword}} (the keyword with a capital), {@code %{pattern}} (the pattern as written in the
 * document) and {@code %{literal}} (the pattern as a string literal of the language).
 *
 * <p>Besides the declared keys every check carries {@code comparableLimit}, {@code limitLiteral},
 * {@code patternName} and {@code patternText}, and every model {@code validatorName}.
 */
public final class ConstraintSyntax {

    private final Map<String, List<Rule>> keys = new LinkedHashMap<>();
    private UnaryOperator<String> functionName = UnaryOperator.identity();
    private BiFunction<String, String, String> patternName = (model, property) -> property;
    private UnaryOperator<String> limitLiteral = UnaryOperator.identity();
    private UnaryOperator<String> patternText = UnaryOperator.identity();
    private UnaryOperator<String> literal = UnaryOperator.identity();

    private static final class Rule {
        private final String condition;
        private final String text;

        Rule(String condition, String text) {
            this.condition = condition;
            this.text = text;
        }
    }

    private ConstraintSyntax() {}

    /**
     * A declaration with no rules and every name as it is written in the document.
     *
     * @return the declaration
     */
    public static ConstraintSyntax declare() {
        return new ConstraintSyntax();
    }

    /**
     * Adds a rule after the rules the key already has.
     *
     * @param key the key of the check the template prints
     * @param condition when the rule holds
     * @param text what the rule writes
     * @return this declaration
     */
    public ConstraintSyntax rule(String key, String condition, String text) {
        keys.computeIfAbsent(key, k -> new ArrayList<>()).add(new Rule(condition, text));
        return this;
    }

    /**
     * Declares the part of a validating function's name that names the model.
     *
     * @param name the part of a validating function's name that names the model
     * @return this declaration
     */
    public ConstraintSyntax functionName(UnaryOperator<String> name) {
        this.functionName = name;
        return this;
    }

    /**
     * Declares the name of a compiled pattern, from the model and the property.
     *
     * @param name the name of a compiled pattern, from the model and the property
     * @return this declaration
     */
    public ConstraintSyntax patternName(BiFunction<String, String, String> name) {
        this.patternName = name;
        return this;
    }

    /**
     * Declares a bound as a numeric literal of the language.
     *
     * @param spelling a bound as a numeric literal of the language
     * @return this declaration
     */
    public ConstraintSyntax limitLiteral(UnaryOperator<String> spelling) {
        this.limitLiteral = spelling;
        return this;
    }

    /**
     * Declares a pattern as the language's regular expression takes it.
     *
     * @param spelling a pattern as the language's regular expression takes it
     * @return this declaration
     */
    public ConstraintSyntax patternText(UnaryOperator<String> spelling) {
        this.patternText = spelling;
        return this;
    }

    /**
     * Declares a pattern as a string literal of the language, for {@code %{literal}}.
     *
     * @param spelling a pattern as a string literal of the language, for {@code %{literal}}
     * @return this declaration
     */
    public ConstraintSyntax literal(UnaryOperator<String> spelling) {
        this.literal = spelling;
        return this;
    }

    /**
     * Writes the names and checks of the models {@link ConstraintChecks#mark} found to validate.
     *
     * @param models the models, each with its {@code constraintProps}
     */
    @SuppressWarnings("unchecked")
    public void spell(List<CodegenModel> models) {
        for (final CodegenModel model : models) {
            model.vendorExtensions.put("validatorName", functionName.apply(model.classname));
            for (final Map<String, Object> property : (List<Map<String, Object>>) Objects.requireNonNull(
                    model.vendorExtensions.get("constraintProps"))) {
                spellNested(property, "nestedModel", "nestedValidatorName");
                spellNested(property, "nestedItemsModel", "nestedItemsValidatorName");
                for (final Map<String, Object> check
                        : (List<Map<String, Object>>) Objects.requireNonNull(property.get("checks"))) {
                    check.put("comparableLimit", Objects.requireNonNullElse(check.get(
                            Boolean.TRUE.equals(check.get("limitBeyondDouble")) ? "limitDouble" : "limit"), ""));
                    check.put("limitLiteral", limitLiteral.apply(String.valueOf(check.getOrDefault("limit", ""))));
                    check.put("patternName",
                            patternName.apply(model.classname, String.valueOf(property.get("name"))));
                    check.put("patternText", patternText.apply(String.valueOf(check.getOrDefault("pattern", ""))));
                    write(check);
                }
            }
        }
    }

    private void spellNested(Map<String, Object> property, String from, String to) {
        final Object nested = property.get(from);
        if (nested != null) {
            property.put(to, functionName.apply(nested.toString()));
        }
    }

    /**
     * Writes the declared keys of one check.
     *
     * @param check the check, with its {@code keyword}
     */
    public void write(Map<String, Object> check) {
        for (final Map.Entry<String, List<Rule>> key : keys.entrySet()) {
            final Rule rule = key.getValue().stream()
                    .filter(candidate -> holds(candidate.condition, check))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "No syntax for " + key.getKey() + " of the constraint " + check.get("keyword")));
            check.put(key.getKey(), expand(rule.text, check));
        }
    }

    private static boolean holds(String condition, Map<String, Object> check) {
        if (condition.isEmpty()) {
            return true;
        }
        for (final String term : condition.split(",", -1)) {
            final boolean negated = term.startsWith("!");
            final String name = negated ? term.substring(1) : term;
            final boolean is = name.startsWith("+")
                    ? check.get(name.substring(1)) != null && !Boolean.FALSE.equals(check.get(name.substring(1)))
                    : name.equals(check.get("keyword"));
            if (is == negated) {
                return false;
            }
        }
        return true;
    }

    private String expand(String text, Map<String, Object> check) {
        final StringBuilder out = new StringBuilder();
        int from = 0;
        for (int open = text.indexOf("%{"); open >= 0; open = text.indexOf("%{", from)) {
            final int close = text.indexOf('}', open);
            out.append(text, from, open).append(placeholder(text.substring(open + 2, close), check));
            from = close + 1;
        }
        return out.append(text, from, text.length()).toString();
    }

    private String placeholder(String name, Map<String, Object> check) {
        final String keyword = String.valueOf(check.get("keyword"));
        switch (name) {
            case "keyword":
                return keyword;
            case "Keyword":
                return Character.toUpperCase(keyword.charAt(0)) + keyword.substring(1);
            case "limit":
            case "limitDouble":
            case "integerLimit":
            case "pattern":
                return String.valueOf(check.get(name));
            case "literal":
                return literal.apply(String.valueOf(check.get("pattern")));
            default:
                throw new IllegalArgumentException("Unknown constraint placeholder " + name);
        }
    }
}

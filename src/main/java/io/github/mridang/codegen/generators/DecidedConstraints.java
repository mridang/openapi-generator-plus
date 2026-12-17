package io.github.mridang.codegen.generators;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * The view a template reads the client-side validation of a model through: the model, each property
 * that is validated, and each check of a property.
 */
public final class DecidedConstraints {

    /** How a language spells the names and literals its validator writes. */
    public static final class Spelling {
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
        public Spelling(UnaryOperator<String> functionName, BiFunction<String, String, String> patternName,
                UnaryOperator<String> limit, UnaryOperator<String> pattern) {
            this.functionName = functionName;
            this.patternName = patternName;
            this.limit = limit;
            this.pattern = pattern;
        }

        /** Every name and literal as it is written in the document. */
        public static Spelling plain() {
            return new Spelling(name -> name, (model, property) -> property, text -> text, text -> text);
        }
    }

    private DecidedConstraints() {}

    /**
     * Attaches the views to the validated properties of a model and to their checks, under
     * {@code decided}, and the view of the model itself under {@code decidedChecks}.
     *
     * @param model a model that {@link ConstraintChecks#mark} found to validate
     * @param spelling how the language spells names and literals
     */
    @SuppressWarnings("unchecked")
    public static void attach(CodegenModel model, Spelling spelling) {
        final List<Map<String, Object>> properties =
                (List<Map<String, Object>>) java.util.Objects.requireNonNull(model.vendorExtensions.get("constraintProps"));
        for (final Map<String, Object> property : properties) {
            property.put("decided", new Property(property, spelling));
            for (final Map<String, Object> check : (List<Map<String, Object>>) java.util.Objects.requireNonNull(property.get("checks"))) {
                check.put("decided", new Check(check, property, model.classname, spelling));
            }
        }
        model.vendorExtensions.put("decidedChecks",
                new Model(properties, spelling.functionName.apply(model.classname)));
    }

    /** The validation of one model. */
    public static final class Model {
        private final Object properties;
        private final String functionName;

        Model(Object properties, String functionName) {
            this.properties = properties;
            this.functionName = functionName;
        }

        /** The properties of the model that are validated. */
        public Object validatedProperties() {
            return properties;
        }

        /** The part of the validating function's name that names the model. */
        public String validatorName() {
            return functionName;
        }
    }

    /** The validation of one property. */
    public static final class Property {
        private final Map<String, Object> data;
        private final Spelling spelling;

        Property(Map<String, Object> data, Spelling spelling) {
            this.data = data;
            this.spelling = spelling;
        }

        /** The checks of the property's own value. */
        @Nullable
        public Object propertyChecks() {
            return data.get("checks");
        }

        /** Whether the property holds a model that validates. */
        public boolean propertyHoldsModel() {
            return Boolean.TRUE.equals(data.get("hasNestedModel"));
        }

        /** Whether the property holds a list of models that validate. */
        public boolean propertyHoldsModels() {
            return Boolean.TRUE.equals(data.get("hasNestedItemsModel"));
        }

        /** The part of the nested model's validating function that names it. */
        @Nullable
        public String nestedValidatorName() {
            final Object nested = data.get("nestedModel");
            return nested == null ? null : spelling.functionName.apply(nested.toString());
        }

        /** The part of the items' validating function that names their model. */
        @Nullable
        public String nestedItemsValidatorName() {
            final Object nested = data.get("nestedItemsModel");
            return nested == null ? null : spelling.functionName.apply(nested.toString());
        }
    }

    /** One check of a property's value. */
    public static final class Check {
        private final Map<String, Object> data;
        private final String keyword;
        private final boolean decimal;
        private final String patternName;
        private final Spelling spelling;

        Check(Map<String, Object> data, Map<String, Object> property, String model, Spelling spelling) {
            this.data = data;
            this.keyword = String.valueOf(data.get("keyword"));
            this.decimal = Boolean.TRUE.equals(property.get("decimalNumber"));
            this.patternName = spelling.patternName.apply(model, String.valueOf(property.get("name")));
            this.spelling = spelling;
        }

        /** Whether the check is a least length. */
        public boolean checkMinLength() {
            return keyword.equals("minLength");
        }

        /** Whether the check is a greatest length. */
        public boolean checkMaxLength() {
            return keyword.equals("maxLength");
        }

        /** Whether the check is a pattern. */
        public boolean checkPattern() {
            return keyword.equals("pattern");
        }

        /** Whether the check is an inclusive lower bound. */
        public boolean checkMinimum() {
            return keyword.equals("minimum");
        }

        /** Whether the check is an inclusive upper bound. */
        public boolean checkMaximum() {
            return keyword.equals("maximum");
        }

        /** Whether the check is an exclusive lower bound. */
        public boolean checkExclusiveMinimum() {
            return keyword.equals("exclusiveMinimum");
        }

        /** Whether the check is an exclusive upper bound. */
        public boolean checkExclusiveMaximum() {
            return keyword.equals("exclusiveMaximum");
        }

        /** Whether the check is a divisor. */
        public boolean checkMultipleOf() {
            return keyword.equals("multipleOf");
        }

        /** Whether the check is a least number of items. */
        public boolean checkMinItems() {
            return keyword.equals("minItems");
        }

        /** Whether the check is a greatest number of items. */
        public boolean checkMaxItems() {
            return keyword.equals("maxItems");
        }

        /** Whether the check is a least number of properties. */
        public boolean checkMinProperties() {
            return keyword.equals("minProperties");
        }

        /** Whether the check is a greatest number of properties. */
        public boolean checkMaxProperties() {
            return keyword.equals("maxProperties");
        }

        /** Whether the checked value is an arbitrary-precision number. */
        public boolean checkDecimal() {
            return decimal;
        }

        /** The bound as a double compares with it: in exponent form where a double cannot hold it. */
        @Nullable
        public Object checkComparableLimit() {
            return data.get(Boolean.TRUE.equals(data.get("limitBeyondDouble")) ? "limitDouble" : "limit");
        }

        /** The bound as a numeric literal of the language. */
        public String checkLimitLiteral() {
            return spelling.limit.apply(String.valueOf(data.get("limit")));
        }

        /** The name of the compiled pattern of the property. */
        public String checkPatternName() {
            return patternName;
        }

        /** The pattern as the language's regular expression takes it. */
        public String checkPatternText() {
            return spelling.pattern.apply(String.valueOf(data.get("pattern")));
        }
    }
}

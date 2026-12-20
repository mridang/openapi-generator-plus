package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.go.GoOperationView.set;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.openapitools.codegen.CodegenParameter;

/**
 * Which of the request-writing blocks of the Go api templates one parameter gets. The templates read
 * it as {@code vendorExtensions.go} and loop over the lists: the list of the block that applies has
 * one item and the others have none.
 */
public final class GoParameterView {

    private final CodegenParameter parameter;

    GoParameterView(CodegenParameter parameter) {
        this.parameter = parameter;
    }

    private DecidedParameter decided() {
        return (DecidedParameter) Objects.requireNonNull(parameter.vendorExtensions.get("decided"),
                parameter.paramName);
    }

    private boolean content() {
        return set(decided().paramGoContent());
    }

    /** One item when the value is encoded by the serializer of the media type it declares. */
    public List<Boolean> contentValues() {
        return OptionalBlock.when(content());
    }

    /** One item when the value is styled. */
    public List<Boolean> styledValues() {
        return OptionalBlock.when(!content());
    }

    /** One item when a path value is a date that is styled by its declared style. */
    public List<Boolean> datePaths() {
        return OptionalBlock.when(!content() && decided().paramDate());
    }

    /** One item when a path value is styled as it is. */
    public List<Boolean> styledPaths() {
        return OptionalBlock.when(!content() && !decided().paramDate());
    }

    /** How the values of an array are joined, when the parameter declares it. */
    public List<String> collectionFormats() {
        final String format = decided().paramCollectionFormat();
        return OptionalBlock.of(format == null || format.isEmpty() ? null : format);
    }

    /** One item when a query parameter may be sent empty. */
    public List<Boolean> allowEmptyQueries() {
        return OptionalBlock.when(decided().queryStyledAllowEmpty());
    }

    /** One item when a query parameter is a deepObject. */
    public List<Boolean> deepObjectQueries() {
        return OptionalBlock.when(decided().queryDeepObject());
    }

    /** One item when the value may be absent, so it is tested before it is read. */
    public List<Boolean> presenceTests() {
        return OptionalBlock.when(!decided().valueAlwaysSet());
    }

    /** One item when a query parameter is encoded by a media type. */
    public List<Boolean> contentQueries() {
        return OptionalBlock.when(decided().queryContent());
    }

    /** One item when a query parameter is required and nullable. */
    public List<Boolean> requiredNullableQueries() {
        return OptionalBlock.when(decided().queryRequiredNullable());
    }

    /** One item when a required query parameter is styled. */
    public List<Boolean> requiredStyledQueries() {
        return OptionalBlock.when(decided().queryStyled() && parameter.required);
    }

    /** One item when an optional query parameter is styled. */
    public List<Boolean> optionalStyledQueries() {
        return OptionalBlock.when(decided().queryStyled() && !parameter.required);
    }

    /** One item when a required value is encoded by a media type. */
    public List<Boolean> requiredContentValues() {
        return OptionalBlock.when(content() && parameter.required);
    }

    /** One item when an optional value is encoded by a media type. */
    public List<Boolean> optionalContentValues() {
        return OptionalBlock.when(content() && !parameter.required);
    }

    /** One item when a required value is styled. */
    public List<Boolean> requiredStyledValues() {
        return OptionalBlock.when(!content() && parameter.required);
    }

    /** One item when an optional value is styled. */
    public List<Boolean> optionalStyledValues() {
        return OptionalBlock.when(!content() && !parameter.required);
    }

    /** One item when the parameter must be given. */
    public List<Boolean> requiredValues() {
        return OptionalBlock.when(parameter.required);
    }

    /** One item when the parameter may be left out. */
    public List<Boolean> optionalValues() {
        return OptionalBlock.when(!parameter.required);
    }

    /** One item when a cookie is written as its own pairs by the cookie style. */
    public List<Boolean> cookiePairs() {
        return OptionalBlock.when(decided().cookieStyle());
    }

    /** One item when a cookie is one value under its name. */
    public List<Boolean> cookieValues() {
        return OptionalBlock.when(!decided().cookieStyle());
    }

    /** One item when a required form field is styled by its encoding. */
    public List<Boolean> requiredStyledFields() {
        return OptionalBlock.when(parameter.required && decided().formStyled() && !checked());
    }

    /** One item when a required form field is written as it is. */
    public List<Boolean> requiredPlainFields() {
        return OptionalBlock.when(parameter.required && !decided().formStyled() && !checked());
    }

    /** One item when an optional form field is a file. */
    public List<Boolean> optionalFileFields() {
        return OptionalBlock.when(!parameter.required && decided().paramFile() && !checked());
    }

    /** One item when an optional form field is not a file. */
    public List<Boolean> optionalValueFields() {
        return OptionalBlock.when(!parameter.required && !decided().paramFile() && !checked());
    }

    /**
     * Whether a multipart part lets the caller choose its content type or supply a header (D297, D298). Such a
     * part is written by {@code checkedPart}, which checks the choice and the supplied values.
     */
    private boolean checked() {
        return decided().partTypeOption() != null || !decided().partHeaderOptions().isEmpty();
    }

    /** One item when a required form field is checked: its content type or a supplied header is checked. */
    public List<Boolean> requiredCheckedFields() {
        return OptionalBlock.when(parameter.required && checked());
    }

    /** One item when an optional form field is checked: its content type or a supplied header is checked. */
    public List<Boolean> optionalCheckedFields() {
        return OptionalBlock.when(!parameter.required && checked());
    }

    /**
     * The checked part of the field (D297, D298): the value, the declared type, the content type option, the
     * allowed types, the fixed headers and the supplied headers, each as a Go expression.
     */
    public List<Map<String, Object>> checkedParts() {
        if (!checked()) {
            return List.of();
        }
        final DecidedParameter decided = decided();
        final Object nested = decided.valuePartNested();
        final String name = "options." + parameter.nameInPascalCase;
        final List<String> choices = decided.partChoices();
        final StringBuilder allowed = new StringBuilder();
        for (final String choice : choices) {
            allowed.append(allowed.length() == 0 ? "" : ", ").append('"')
                    .append(BetterGoCodegen.goStringBody(choice)).append('"');
        }
        final StringBuilder fixed = new StringBuilder();
        final Object headers = decided.partHeaders();
        if (headers instanceof List) {
            for (final Object header : (List<?>) headers) {
                final Map<?, ?> row = (Map<?, ?>) header;
                fixed.append(fixed.length() == 0 ? "" : ", ").append("{\"")
                        .append(BetterGoCodegen.goStringBody(String.valueOf(row.get("name")))).append("\", \"")
                        .append(BetterGoCodegen.goStringBody(String.valueOf(row.get("value")))).append("\"}");
            }
        }
        final StringBuilder supplied = new StringBuilder();
        for (final DecidedParameter.PartHeaderOption header : decided.partHeaderOptions()) {
            supplied.append(", partHeader{name: \"")
                    .append(BetterGoCodegen.goStringBody(header.name())).append("\", value: options.")
                    .append(BetterGoCodegen.optionsFieldName(header.option().getterName())).append('}');
        }
        final DecidedParameter typeOption = decided.partTypeOption();
        return List.of(Map.of(
                "checkedValue", parameter.required || decided().paramFile() ? name : "*" + name,
                "declaredType", Objects.toString(decided.partContentType(), ""),
                "chosenOption", typeOption == null ? "nil"
                        : "options." + BetterGoCodegen.optionsFieldName(typeOption.getterName()),
                "allowedTypes", choices.isEmpty() ? "nil" : "[]string{" + allowed + "}",
                "fixedHeaders", fixed.length() == 0 ? "nil" : "[][2]string{" + fixed + "}",
                "suppliedHeaders", supplied.toString(),
                "nestedPrefix", nested == null ? "" : "withNestedEncoding(",
                "nestedSuffix", nested == null ? "" : ", " + GoOperationView.nestedExpression(nested) + ")"));
    }

    /** One item when a form field is styled by its encoding. */
    public List<Boolean> styledFields() {
        return OptionalBlock.when(decided().formStyled());
    }

    /** One item when a form field is written as it is. */
    public List<Boolean> plainFields() {
        return OptionalBlock.when(!decided().formStyled());
    }

    /** One item when a path value keeps its reserved characters. */
    public List<Boolean> reservedPaths() {
        return OptionalBlock.when(decided().pathAllowReserved());
    }

    /** One item when a form value keeps its reserved characters. */
    public List<Boolean> reservedFields() {
        return OptionalBlock.when(decided().formAllowReserved());
    }

    /** The media type and headers of the part, when the encoding of the form field declares them. */
    public List<Map<String, Object>> encodedParts() {
        if (!decided().partEncoded()) {
            return List.of();
        }
        final Object headers = decided().partHeaders();
        final Object nested = decided().valuePartNested();
        return List.of(Map.of(
                "contentType", Objects.toString(decided().partContentType(), ""),
                "headers", headers instanceof List ? headers : List.of(),
                "nestedPrefix", nested == null ? "" : "withNestedEncoding(",
                "nestedSuffix", nested == null ? "" : ", " + GoOperationView.nestedExpression(nested) + ")"));
    }

    /** One item when the parameter is a file. */
    public List<Boolean> files() {
        return OptionalBlock.when(decided().paramFile());
    }
}

package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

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

    /** The call that keeps reserved characters of a path value literal, opened before the value. */
    public String pathOpen() {
        return decided().pathAllowReserved() ? "allowReservedInPath(" : "";
    }

    /** The close of the call that keeps reserved characters of a path value literal. */
    public String pathClose() {
        return decided().pathAllowReserved() ? ")" : "";
    }

    /** The call that keeps reserved characters of a form field literal, opened before the value. */
    public String formOpen() {
        return decided().formAllowReserved() ? "maybeAllowReserved(" : "";
    }

    /** The close of the call that keeps reserved characters of a form field literal. */
    public String formClose() {
        return decided().formAllowReserved() ? ", true)" : "";
    }

    /** The nil check a deep-object query needs before its value is read: none when the value is always set. */
    public String nilGuard() {
        return decided().valueAlwaysSet() ? "" : "if options != nil && options." + parameter.nameInPascalCase + " != nil ";
    }

    private boolean content() {
        return isSet(decided().paramGoContent());
    }

    /** One item when the value is encoded by the serializer of the media type it declares. */
    public boolean contentValuesFlag() {
        return content();
    }

    /** One item when the value is styled. */
    public boolean styledValuesFlag() {
        return !content();
    }

    /** One item when a path value is a date that is styled by its declared style. */
    public boolean datePaths() {
        return !content() && decided().paramDate();
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** One item when a path value is styled as it is. */
    public boolean styledPathsFlag() {
        return !content() && !decided().paramDate();
    }

    /** How the values of an array are joined, when the parameter declares it. */
    public List<String> collectionFormats() {
        final String format = decided().paramCollectionFormat();
        return OptionalBlock.of(format == null || format.isEmpty() ? null : format);
    }






    /** One item when a required query parameter is styled. */
    public boolean requiredStyledQueries() {
        return decided().queryStyled() && parameter.required;
    }

    /** One item when an optional query parameter is styled. */
    public boolean optionalStyledQueries() {
        return decided().queryStyled() && !parameter.required;
    }

    /** One item when a required value is encoded by a media type. */
    public boolean requiredContentValues() {
        return content() && parameter.required;
    }

    /** One item when an optional value is encoded by a media type. */
    public boolean optionalContentValues() {
        return content() && !parameter.required;
    }

    /** One item when a required value is styled. */
    public boolean requiredStyledValues() {
        return !content() && parameter.required;
    }

    /** One item when an optional value is styled. */
    public boolean optionalStyledValues() {
        return !content() && !parameter.required;
    }

    /** One item when the parameter must be given. */
    public boolean requiredValues() {
        return parameter.required;
    }

    /** One item when the parameter may be left out. */
    public boolean optionalValues() {
        return !parameter.required;
    }



    /** One item when a required form field is styled by its encoding. */
    public boolean requiredStyledFields() {
        return parameter.required && decided().formStyled() && !checked();
    }

    /** One item when a required form field is written as it is. */
    public boolean requiredPlainFields() {
        return parameter.required && !decided().formStyled() && !checked();
    }

    /** One item when an optional form field is a file. */
    public boolean optionalFileFields() {
        return !parameter.required && decided().paramFile() && !checked();
    }

    /** One item when an optional form field is not a file. */
    public boolean optionalValueFields() {
        return !parameter.required && !decided().paramFile() && !checked();
    }

    /**
     * Whether a multipart part lets the caller choose its content type or supply a header (D297, D298). Such a
     * part is written by {@code checkedPart}, which checks the choice and the supplied values.
     */
    private boolean checked() {
        return decided().partTypeOption() != null || !decided().partHeaderOptions().isEmpty();
    }

    /** One item when a required form field is checked: its content type or a supplied header is checked. */
    public boolean requiredCheckedFields() {
        return parameter.required && checked();
    }

    /** One item when an optional form field is checked: its content type or a supplied header is checked. */
    public boolean optionalCheckedFields() {
        return !parameter.required && checked();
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
        final Object nested = decided.partNested();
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





    /** The call that writes an encoded form part, opened before the value: empty unless the part declares an encoding. */
    public String encodedOpen() {
        if (!decided().partEncoded()) {
            return "";
        }
        return nestedPrefix() + "newEncodedPart(";
    }

    /** The close of the call that writes an encoded form part: its media type, its fixed headers and its nesting. */
    public String encodedClose() {
        if (!decided().partEncoded()) {
            return "";
        }
        final StringBuilder close = new StringBuilder(", \"")
                .append(Objects.toString(decided().partContentType(), "")).append('"');
        final Object headers = decided().partHeaders();
        if (headers instanceof List) {
            for (final Object header : (List<?>) headers) {
                final Map<?, ?> row = (Map<?, ?>) header;
                close.append(", [2]string{\"").append(Objects.toString(row.get("name"), "")).append("\", \"")
                        .append(Objects.toString(row.get("value"), "")).append("\"}");
            }
        }
        return close.append(')').append(nestedSuffix()).toString();
    }

    private String nestedPrefix() {
        return decided().partNested() == null ? "" : "withNestedEncoding(";
    }

    private String nestedSuffix() {
        final Object nested = decided().partNested();
        return nested == null ? "" : ", " + GoOperationView.nestedExpression(nested) + ")";
    }

    /** One item when the parameter is a file. */
    public boolean files() {
        return decided().paramFile();
    }
}

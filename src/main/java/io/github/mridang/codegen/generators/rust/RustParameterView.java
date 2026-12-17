package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.openapitools.codegen.CodegenParameter;

/**
 * What the logicless API template loops over for one parameter, as {@code vendorExtensions.rust}.
 * Each list has one item when its text is printed for the parameter and none otherwise.
 */
public final class RustParameterView {

    private final CodegenParameter parameter;

    RustParameterView(CodegenParameter parameter) {
        this.parameter = parameter;
    }

    private DecidedParameter decided() {
        return (DecidedParameter) Objects.requireNonNull(parameter.vendorExtensions.get("decided"));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    public List<Boolean> required() {
        return when(parameter.required);
    }

    public List<Boolean> optional() {
        return when(!parameter.required);
    }

    public List<Boolean> array() {
        return when(parameter.isArray);
    }

    public List<Boolean> single() {
        return when(!parameter.isArray);
    }

    public List<Boolean> stringTyped() {
        return when(decided().stringTyped());
    }

    public List<Boolean> requiredString() {
        return when(parameter.required && decided().stringTyped());
    }

    public List<Boolean> requiredStyledString() {
        return when(parameter.required && !decided().queryContent() && decided().stringTyped());
    }

    public List<Boolean> content() {
        return when(decided().queryContent());
    }

    public List<Boolean> styled() {
        return when(!decided().queryContent());
    }

    /** The collection format a styled value is serialized with, empty when it has none. */
    public String collectionFormat() {
        return RustTexts.given(decided().paramCollectionFormat()) ? RustTexts.text(parameter.collectionFormat) : "";
    }

    /** The placeholder of a path parameter in the path template. */
    public String placeholder() {
        final Object wire = parameter.vendorExtensions.get("wireLiteral");
        return "{" + RustTexts.text(wire) + "}";
    }

    public List<Boolean> pathAllowReserved() {
        return when(decided().pathAllowReserved());
    }

    public List<Boolean> pathEncoded() {
        return when(!decided().pathAllowReserved());
    }

    public List<Boolean> queryStyledAllowEmpty() {
        return when(decided().queryStyledAllowEmpty());
    }

    public List<Boolean> requiredDeepObject() {
        return when(parameter.required && decided().queryDeepObject());
    }

    public List<Boolean> optionalDeepObject() {
        return when(!parameter.required && decided().queryDeepObject());
    }

    public List<Boolean> requiredQueryContent() {
        return when(parameter.required && decided().queryContent());
    }

    public List<Boolean> optionalQueryContent() {
        return when(!parameter.required && decided().queryContent());
    }

    public List<Boolean> queryRequiredNullable() {
        return when(decided().queryRequiredNullable());
    }

    public List<Boolean> queryStyled() {
        return when(decided().queryStyled());
    }

    public List<Boolean> cookieStyle() {
        return when(decided().cookieStyle());
    }

    public List<Boolean> cookieSerialized() {
        return when(!decided().cookieStyle());
    }

    /** A form-urlencoded field that is written as one JSON text. */
    public List<Boolean> formJson() {
        return when(decided().partEncoded());
    }

    public List<Boolean> formStyled() {
        return when(decided().formStyled());
    }

    public List<Boolean> formPlain() {
        return when(!decided().formStyled() && !decided().partEncoded());
    }

    private boolean file() {
        return decided().paramFile();
    }

    private boolean textValue() {
        return parameter.isPrimitiveType || decided().paramEnumReference();
    }

    private boolean fileItems() {
        return parameter.items != null && parameter.items.isFile;
    }

    public List<Boolean> fileListPart() {
        return when(parameter.isArray && fileItems());
    }

    public List<Boolean> textListPart() {
        return when(parameter.isArray && !fileItems());
    }

    public List<Boolean> filePart() {
        return when(!parameter.isArray && file());
    }

    public List<Boolean> textPart() {
        return when(!parameter.isArray && !file() && textValue());
    }

    public List<Boolean> jsonPart() {
        return when(!parameter.isArray && !file() && !textValue());
    }

    public List<Boolean> encoded() {
        return when(decided().partEncoded());
    }

    /** The declared Content-Type of an encoded part, when it has one. */
    public List<Object> partContentTypes() {
        final Object type = decided().partContentType();
        return OptionalBlock.of(RustTexts.given(type) ? type : null);
    }

    public List<Boolean> noPartContentType() {
        return when(!RustTexts.given(decided().partContentType()));
    }

    public List<Map<String, Object>> partHeaders() {
        return RustTexts.separated(decided().partHeaders());
    }
}

package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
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

    /** Whether the part carries a nested encoding (OpenAPI 3.2, #69), which replaces the part's other forms. */
    private boolean nested() {
        return decided().valuePartNested() != null;
    }

    /** Whether the nested encoding of the part lays out its body by position. */
    private boolean nestedByPosition() {
        return nested() && RustOperationView.nestedPositional(asMap(decided().valuePartNested()));
    }

    private static java.util.Map<?, ?> asMap(@Nullable final Object value) {
        return value instanceof java.util.Map ? (java.util.Map<?, ?>) value : java.util.Map.of();
    }

    public List<Boolean> fileListPart() {
        return when(parameter.isArray && fileItems() && !nested());
    }

    public List<Boolean> textListPart() {
        return when(parameter.isArray && !fileItems() && !nested());
    }

    public List<Boolean> filePart() {
        return when(!parameter.isArray && file() && !nested());
    }

    public List<Boolean> textPart() {
        return when(!parameter.isArray && !file() && textValue() && !nested());
    }

    /** One item when a single named body is nested (OpenAPI 3.2, #69). */
    public List<Boolean> nestedNamedPart() {
        return when(!parameter.isArray && nested() && !nestedByPosition());
    }

    /** One item when a list of named bodies is nested, one body per element. */
    public List<Boolean> nestedNamedList() {
        return when(parameter.isArray && nested() && !nestedByPosition());
    }

    /** One item when a positional body is nested, its value being the list of its items. */
    public List<Boolean> nestedPositional() {
        return when(nestedByPosition());
    }

    /** The (name, PartEncoding) literals of the named properties of the nested body. */
    public String nestedNamed() {
        return String.join(", ", RustOperationView.nestedNamedEntries(asMap(decided().valuePartNested())));
    }

    /** The PartEncoding literals of the leading positions of the nested body. */
    public String nestedPrefix() {
        return String.join(", ", RustOperationView.nestedPrefixes(asMap(decided().valuePartNested())));
    }

    /** The later-position literal of the nested body, or None. */
    public String nestedItem() {
        return RustOperationView.nestedItem(asMap(decided().valuePartNested()));
    }

    /** The part expression of one element of a positional nested body. */
    public String nestedElementPart() {
        return parameter.items == null ? "" : RustOperationView.itemPart(parameter.items, "element");
    }

    public List<Boolean> jsonPart() {
        return when(!parameter.isArray && !file() && !textValue() && !nested());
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

    /** Whether the caller chooses the content type or a header of an encoded part (D296, D297). */
    private boolean choosesPart() {
        return decided().partEncoded()
                && (decided().partTypeOption() != null || !decided().partHeaderOptions().isEmpty());
    }

    public List<Boolean> staticEncoded() {
        return when(decided().partEncoded() && !choosesPart());
    }

    public List<Boolean> dynamicEncoded() {
        return when(choosesPart());
    }

    /**
     * The content type argument of a part the caller may choose: the checked choice of the caller, or the
     * declared Content-Type, or {@code None}.
     */
    public String partContentTypeArgument() {
        if (decided().partTypeOption() == null) {
            final Object type = decided().partContentType();
            return RustTexts.given(type)
                    ? "Some(\"" + RustTexts.inString(RustTexts.text(type)) + "\".to_string())"
                    : "None";
        }
        final List<String> allowed = new ArrayList<>();
        for (final String type : decided().partChoices()) {
            allowed.add("\"" + RustTexts.inString(type) + "\"");
        }
        return "value_serializer::part_content_type(\"" + RustTexts.inString(parameter.baseName)
                + "\", opts." + optionName("partTypeOption") + ".as_deref(), &[" + String.join(", ", allowed) + "])?";
    }

    /** The headers argument of a part the caller may add headers to: the fixed ones, then the supplied ones. */
    public String partHeadersArgument() {
        final List<String> fixed = new ArrayList<>();
        for (final Object row : RustTexts.items(decided().partHeaders())) {
            final Map<String, Object> header = RustTexts.copy(row);
            fixed.add("(\"" + RustTexts.inString(RustTexts.text(header.get("name"))) + "\", \""
                    + RustTexts.inString(RustTexts.text(header.get("value"))) + "\")");
        }
        final List<String> supplied = new ArrayList<>();
        for (final Object row : RustTexts.items(parameter.vendorExtensions.get("partHeaderOptions"))) {
            final Map<String, Object> entry = RustTexts.copy(row);
            supplied.add("(\"" + RustTexts.inString(RustTexts.text(entry.get("name"))) + "\", opts."
                    + ((CodegenParameter) Objects.requireNonNull(entry.get("param"))).paramName + ".as_deref())");
        }
        return "value_serializer::part_headers(\"" + RustTexts.inString(parameter.baseName) + "\", &["
                + String.join(", ", fixed) + "], &[" + String.join(", ", supplied) + "])?";
    }

    /** The Options field name the shared layer gave to one of the part's options. */
    private String optionName(String key) {
        return ((CodegenParameter) Objects.requireNonNull(parameter.vendorExtensions.get(key))).paramName;
    }
}

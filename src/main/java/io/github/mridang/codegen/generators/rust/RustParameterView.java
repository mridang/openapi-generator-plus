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

    public boolean requiredFlag() {
        return parameter.required;
    }

    public boolean optionalFlag() {
        return !parameter.required;
    }

    public boolean arrayFlag() {
        return parameter.isArray;
    }

    public boolean singleFlag() {
        return !parameter.isArray;
    }


    public boolean requiredString() {
        return parameter.required && decided().stringTyped();
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    public boolean requiredStyledString() {
        return parameter.required && !decided().queryContent() && decided().stringTyped();
    }



    /** The collection format a styled value is serialized with, empty when it has none. */
    public String collectionFormat() {
        return OptionalBlock.isSet(decided().paramCollectionFormat()) ? RustTexts.text(parameter.collectionFormat) : "";
    }

    /** The placeholder of a path parameter in the path template. */
    public String placeholder() {
        final Object wire = parameter.vendorExtensions.get("wireLiteral");
        return "{" + RustTexts.text(wire) + "}";
    }




    public boolean requiredDeepObject() {
        return parameter.required && decided().queryDeepObject();
    }

    public boolean optionalDeepObject() {
        return !parameter.required && decided().queryDeepObject();
    }

    public boolean requiredQueryContent() {
        return parameter.required && decided().queryContent();
    }

    public boolean optionalQueryContent() {
        return !parameter.required && decided().queryContent();
    }







    public boolean formPlain() {
        return !decided().formStyled() && !decided().partEncoded();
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
        return decided().partNested() != null;
    }

    /** Whether the nested encoding of the part lays out its body by position. */
    private boolean nestedByPosition() {
        return nested() && RustOperationView.nestedPositional(asMap(decided().partNested()));
    }

    private static java.util.Map<?, ?> asMap(@Nullable final Object value) {
        return value instanceof java.util.Map ? (java.util.Map<?, ?>) value : java.util.Map.of();
    }

    public boolean fileListPart() {
        return parameter.isArray && fileItems() && !nested();
    }

    public boolean textListPart() {
        return parameter.isArray && !fileItems() && !nested();
    }

    public boolean filePart() {
        return !parameter.isArray && file() && !nested();
    }

    public boolean textPart() {
        return !parameter.isArray && !file() && textValue() && !nested();
    }

    /** One item when a single named body is nested (OpenAPI 3.2, #69). */
    public boolean nestedNamedPart() {
        return !parameter.isArray && nested() && !nestedByPosition();
    }

    /** One item when a list of named bodies is nested, one body per element. */
    public boolean nestedNamedList() {
        return parameter.isArray && nested() && !nestedByPosition();
    }

    /** One item when a positional body is nested, its value being the list of its items. */
    public boolean nestedPositional() {
        return nestedByPosition();
    }

    /** The (name, PartEncoding) literals of the named properties of the nested body. */
    public String nestedNamed() {
        return String.join(", ", RustOperationView.nestedNamedEntries(asMap(decided().partNested())));
    }

    /** The PartEncoding literals of the leading positions of the nested body. */
    public String nestedPrefix() {
        return String.join(", ", RustOperationView.nestedPrefixes(asMap(decided().partNested())));
    }

    /** The later-position literal of the nested body, or None. */
    public String nestedItem() {
        return RustOperationView.nestedItem(asMap(decided().partNested()));
    }

    /** The part expression of one element of a positional nested body. */
    public String nestedElementPart() {
        return parameter.items == null ? "" : RustOperationView.itemPart(parameter.items, "element");
    }

    public boolean jsonPart() {
        return !parameter.isArray && !file() && !textValue() && !nested();
    }

    public boolean encoded() {
        return decided().partEncoded();
    }

    /** The declared Content-Type of an encoded part as a Some argument, or None when it has none. */
    public String staticPartContentType() {
        final Object type = decided().partContentType();
        return OptionalBlock.isSet(type) ? "Some(\"" + RustTexts.text(type) + "\")" : "None";
    }

    /** The text that opens the encoder of an encoded part, empty when the part is not encoded. */
    public String partEncoderOpener() {
        if (staticEncoded()) {
            return "MultipartValue::encoded(";
        }
        return dynamicEncoded() ? "MultipartValue::encoded_chosen(" : "";
    }

    /** The item list argument of a styled value: the items of an array, otherwise None. */
    public String itemsArgument() {
        return parameter.isArray ? "Some(&items)" : "None";
    }

    /** The value argument of a styled path value: None for an array, the serialized value otherwise. */
    public String pathValueArgument() {
        return parameter.isArray
                ? "None"
                : "Some(&object_serializer::stringify_param(&" + RustTexts.text(parameter.paramName) + ", \""
                        + RustTexts.text(parameter.style) + "\", " + parameter.isExplode + ")?)";
    }

    /** The value argument of a styled query value: None for an array, the serialized value otherwise. */
    public String queryValueArgument() {
        return parameter.isArray
                ? "None"
                : "Some(&object_serializer::stringify_param(val, \"" + RustTexts.text(parameter.style) + "\", "
                        + parameter.isExplode + ")?)";
    }

    /** The value argument of a cookie: the JSON of a content parameter, or the plain value. */
    public String cookieValueArgument() {
        return decided().queryContent()
                ? "Some(&object_serializer::encode_content_cookie(&object_serializer::serialize(val)?))"
                : "Some(&object_serializer::stringify(val))";
    }


    public List<Map<String, Object>> partHeaders() {
        return RustTexts.separated(decided().partHeaders());
    }

    /** Whether the caller chooses the content type or a header of an encoded part (D297, D298). */
    private boolean choosesPart() {
        return decided().partEncoded()
                && (decided().partTypeOption() != null || !decided().partHeaderOptions().isEmpty());
    }

    public boolean staticEncoded() {
        return decided().partEncoded() && !choosesPart();
    }

    public boolean dynamicEncoded() {
        return choosesPart();
    }

    /**
     * The content type argument of a part the caller may choose: the checked choice of the caller, or the
     * declared Content-Type, or {@code None}.
     */
    public String partContentTypeArgument() {
        if (decided().partTypeOption() == null) {
            final Object type = decided().partContentType();
            return OptionalBlock.isSet(type)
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

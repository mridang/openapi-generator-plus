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

    /** The whole query a required parameter gives, when it is one. */
    public List<Object> requiredQueryStrings() {
        return parameter.required ? decided().queryStrings() : List.of();
    }

    /** The whole query an optional parameter gives, when it is one. */
    public List<Object> optionalQueryStrings() {
        return parameter.required ? List.of() : decided().queryStrings();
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

    /** The text a part form of the parameter is written as, empty when the language declares none. */
    private String partForm(final String name) {
        return decided().paramText().getOrDefault(name, "");
    }

    /**
     * The value expression of a multipart part: a list of files, a list of texts, one file, one text, one JSON
     * body or a nested encoding (OpenAPI 3.2, #69), by the kind of the parameter.
     */
    public String partValueExpression() {
        final String value = partForm("partValue");
        final String borrowed = partForm("partBorrowed");
        final String wrapped = "-> Result<MultipartValue, crate::errors::configuration_exception::"
                + "ConfigurationException> { Ok(";
        if (fileListPart()) {
            return "MultipartValue::List(" + value + ".iter().map(|b| MultipartValue::File(b.clone())).collect())";
        }
        if (textListPart()) {
            return "MultipartValue::List(" + value
                    + ".iter().map(|v| MultipartValue::Text(object_serializer::stringify(v))).collect())";
        }
        if (filePart()) {
            return "MultipartValue::File(" + value + ".clone())";
        }
        if (textPart()) {
            return "MultipartValue::Text(object_serializer::stringify(" + borrowed + "))";
        }
        if (nestedNamedPart()) {
            return "MultipartValue::Nested { body: crate::api_client::NestedBody::Named { json: "
                    + "object_serializer::serialize(" + borrowed + ")?, named: &[" + nestedNamed() + "] } }";
        }
        if (nestedNamedList()) {
            return "MultipartValue::List(" + value + ".iter().map(|element| " + wrapped
                    + "MultipartValue::Nested { body: crate::api_client::NestedBody::Named { json: "
                    + "object_serializer::serialize(element)?, named: &[" + nestedNamed()
                    + "] } }) }).collect::<Result<Vec<_>, _>>()?)";
        }
        if (nestedPositional()) {
            return "MultipartValue::Nested { body: crate::api_client::NestedBody::Ordered { items: " + value
                    + ".iter().map(|element| " + wrapped + nestedElementPart()
                    + ") }).collect::<Result<Vec<_>, _>>()?, prefix: &[" + nestedPrefix() + "], item: "
                    + nestedItem() + " } }";
        }
        return "MultipartValue::Json(object_serializer::serialize(" + borrowed + ")?)";
    }

    private String wireLiteral() {
        return RustTexts.text(parameter.vendorExtensions.get("wireLiteral"));
    }

    /** The item list argument of a styled value: the items of an array, otherwise None. */
    public String itemsArgument() {
        return parameter.isArray ? "Some(&items)" : "None";
    }

    /** The value argument of a styled path value: None for an array, the serialized value otherwise. */
    public String pathValueArgument() {
        return parameter.isArray
                ? "None"
                : "Some(&object_serializer::stringify_param(\"" + wireLiteral() + "\", &" + RustTexts.text(parameter.paramName) + ", \""
                        + RustTexts.text(parameter.style) + "\", " + parameter.isExplode + ")?)";
    }

    /** The value argument of a styled query value: None for an array, the serialized value otherwise. */
    public String queryValueArgument() {
        return parameter.isArray
                ? "None"
                : "Some(&object_serializer::stringify_param(\"" + wireLiteral() + "\", val, \"" + RustTexts.text(parameter.style) + "\", "
                        + parameter.isExplode + ")?)";
    }

    /** The value argument of a cookie: the JSON of a content parameter, or the plain value. */
    public String cookieValueArgument() {
        return decided().queryContent()
                ? "Some(&object_serializer::encode_content_cookie(&object_serializer::serialize(val)?))"
                : "Some(&object_serializer::stringify(val))";
    }


    /** The value argument of a required cookie, read from the options: the JSON of a content parameter, or the plain value. */
    public String requiredCookieValueArgument() {
        final String value = "&opts." + RustTexts.text(parameter.paramName);
        return decided().queryContent()
                ? "Some(&object_serializer::encode_content_cookie(&object_serializer::serialize(" + value + ")?))"
                : "Some(&object_serializer::stringify(" + value + "))";
    }

    public List<Map<String, Object>> partHeaders() {
        return RustTexts.separated(decided().partHeaders());
    }

    /** A header value as a raw literal, or as an escaped one when the text would close the raw literal. */
    static String rawLiteral(String value) {
        return value.contains("\"#") || value.indexOf('\r') >= 0
                ? RustModelDescriptor.DESCRIPTOR.stringLiteral(value) : "r#\"" + value + "\"#";
    }

    /**
     * What follows the value expression of a multipart part, up to the closing parenthesis of its encoder: the
     * declared content type and fixed headers of a static part, the checked choices of a part the caller shapes,
     * or nothing when the part is not encoded.
     */
    public String partTail() {
        if (staticEncoded()) {
            final StringBuilder headers = new StringBuilder();
            for (final Map<String, Object> header : partHeaders()) {
                headers.append("(\"").append(RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(header.get("name"))))
                        .append("\", ").append(rawLiteral(RustTexts.text(header.get("value")))).append(")")
                        .append(RustTexts.text(header.get("separator")));
            }
            return ", " + staticPartContentType() + ", &[" + headers + "])";
        }
        return dynamicEncoded() ? ", " + partContentTypeArgument() + ", " + partHeadersArgument() + ")" : "";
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
                    ? "Some(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(type)) + "\".to_string())"
                    : "None";
        }
        final List<String> allowed = new ArrayList<>();
        for (final String type : decided().partChoices()) {
            allowed.add("\"" + RustModelDescriptor.DESCRIPTOR.stringBody(type) + "\"");
        }
        return "value_serializer::part_content_type(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(parameter.baseName)
                + "\", opts." + optionName("partTypeOption") + ".as_deref(), &[" + String.join(", ", allowed) + "])?";
    }

    /** The headers argument of a part the caller may add headers to: the fixed ones, then the supplied ones. */
    public String partHeadersArgument() {
        final List<String> fixed = new ArrayList<>();
        for (final Object row : RustTexts.items(decided().partHeaders())) {
            final Map<String, Object> header = RustTexts.copy(row);
            fixed.add("(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(header.get("name"))) + "\", \""
                    + RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(header.get("value"))) + "\")");
        }
        final List<String> supplied = new ArrayList<>();
        for (final Object row : RustTexts.items(parameter.vendorExtensions.get("partHeaderOptions"))) {
            final Map<String, Object> entry = RustTexts.copy(row);
            supplied.add("(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(entry.get("name"))) + "\", opts."
                    + ((CodegenParameter) Objects.requireNonNull(entry.get("param"))).paramName + ".as_deref())");
        }
        return "value_serializer::part_headers(\"" + RustModelDescriptor.DESCRIPTOR.stringBody(parameter.baseName) + "\", &["
                + String.join(", ", fixed) + "], &[" + String.join(", ", supplied) + "])?";
    }

    /** The Options field name the shared layer gave to one of the part's options. */
    private String optionName(String key) {
        return ((CodegenParameter) Objects.requireNonNull(parameter.vendorExtensions.get(key))).paramName;
    }

    /** Whether the parameter is not sent as JSON content, so its value is written as plain text. */
    public boolean plainQueryValue() {
        return !decided().queryContent();
    }

    /** Whether the cookie is not written in the OpenAPI 3.2 cookie style. */
    public boolean plainCookie() {
        return !decided().cookieStyle();
    }

    /** The path replacement of a path value that does not allow reserved characters, printed for that value. */
    public List<String> plainPathReplaceLines() {
        return OptionalBlock.of(!decided().pathAllowReserved()
                ? "path = path.replace(\"" + placeholder() + "\", &v);" : null);
    }

    /** The items of an array path value, printed when the parameter is an array. */
    public List<String> pathItemsLines() {
        return OptionalBlock.of(arrayFlag()
                ? "let items: Vec<String> = " + RustTexts.text(parameter.paramName)
                        + ".iter().map(|i| object_serializer::to_path_value(i)).collect();" : null);
    }

    /** The items of an array part value, printed when the parameter is an array. */
    public List<String> partItemsLines() {
        return OptionalBlock.of(arrayFlag()
                ? "let items: Vec<String> = " + partForm("partValue")
                        + ".iter().map(object_serializer::stringify).collect();" : null);
    }

    /** The items of an array query value, printed when the parameter is an array. */
    public List<String> valueItemsLines() {
        return OptionalBlock.of(arrayFlag() ? "let items: Vec<String> = val.iter().map(object_serializer::stringify).collect();" : null);
    }

    /** The items of an array option, printed when the parameter is an array. */
    public List<String> optionItemsLines() {
        return OptionalBlock.of(arrayFlag()
                ? "let items: Vec<String> = opts." + RustTexts.text(parameter.paramName)
                        + ".iter().map(object_serializer::stringify).collect();" : null);
    }

    /** The object query pairs of a single value, printed when the parameter is not an array. */
    public List<String> objectPairsLines() {
        return OptionalBlock.of(singleFlag()
                ? "let object_pairs = object_serializer::object_query_pairs(\"" + wireLiteral() + "\", val, \""
                        + RustTexts.text(parameter.style) + "\", " + parameter.isExplode + ")?;" : null);
    }

    /** The absent object query pairs of an array, printed when the parameter is an array. */
    public List<String> absentObjectPairsLines() {
        return OptionalBlock.of(arrayFlag() ? "let object_pairs: Option<Vec<(String, String)>> = None;" : null);
    }

    /** The form pair of a plain option, printed when the form value is not styled or encoded. */
    public List<String> formOptionPushLines() {
        return OptionalBlock.of(formPlain()
                ? "form_pairs.push((\"" + wireLiteral() + "\".to_string(), serde_json::to_value(&opts."
                        + RustTexts.text(parameter.paramName) + ")?, " + decided().formAllowReserved() + "));" : null);
    }

    /** The form pair of a plain value, printed when the form value is not styled or encoded. */
    public List<String> formValuePushLines() {
        return OptionalBlock.of(formPlain()
                ? "form_pairs.push((\"" + wireLiteral() + "\".to_string(), serde_json::to_value(val)?, "
                        + decided().formAllowReserved() + "));" : null);
    }
}

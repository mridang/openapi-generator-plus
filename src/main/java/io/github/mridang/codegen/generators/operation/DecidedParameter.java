package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

/**
 * How a parameter is written into a request, decided once and the same way for every language. A template reads
 * it from {@code vendorExtensions.decided} inside a parameter and prints the branch the answer names.
 */
public final class DecidedParameter {

    /** How a query parameter is written. The constants are in order of precedence. */
    public enum Query {
        /** An object that is the whole query, written as the form body of its properties (OpenAPI 3.2). */
        QUERY_STRING,
        /** An object written as bracketed keys. */
        DEEP_OBJECT,
        /** A value written by the codec of the media type its {@code content} declares. */
        CONTENT,
        /** Required and nullable: written by its style, and a null is sent as an empty value. */
        REQUIRED_NULLABLE,
        /** Written by its style, and an absent value is sent as an empty value. */
        STYLED_ALLOW_EMPTY,
        /** Written by its style, and an absent value is left out. */
        STYLED;

        /**
         * Decides how the parameter is written when it is a query parameter.
         *
         * @param parameter the parameter
         * @return the kind
         */
        static Query of(CodegenParameter parameter) {
            if (parameter.vendorExtensions != null
                    && parameter.vendorExtensions.get(QueryStringEncoding.QUERY_STRING) != null) {
                return QUERY_STRING;
            }
            if (parameter.isDeepObject) {
                return DEEP_OBJECT;
            }
            if (parameter.getContent() != null && !parameter.getContent().isEmpty()) {
                return CONTENT;
            }
            if (parameter.isQueryParam && parameter.required && parameter.isNullable) {
                return REQUIRED_NULLABLE;
            }
            return parameter.isAllowEmptyValue ? STYLED_ALLOW_EMPTY : STYLED;
        }
    }

    private final CodegenParameter parameter;
    private io.github.mridang.codegen.generators.PresenceSyntax syntax =
            new io.github.mridang.codegen.generators.PresenceSyntax();
    private final Query query;
    private final boolean stringTyped;
    private final String getterName;
    private final boolean allowReserved;
    private final boolean cookieStyle;
    private final boolean pathAllowReserved;

    private DecidedParameter(CodegenParameter parameter, @Nullable String stringType, String getterName,
            boolean openApi32) {
        this.parameter = parameter;
        this.query = Query.of(parameter);
        this.stringTyped = parameter.isString && !parameter.isUuid && Objects.equals(parameter.dataType, stringType);
        this.getterName = getterName;
        this.allowReserved = flag(parameter, "allowReserved");
        this.cookieStyle = flag(parameter, "cookieStyle");
        this.pathAllowReserved = allowReserved && parameter.isPathParam && openApi32;
    }

    /**
     * Decides how a parameter is written.
     *
     * @param parameter the parameter, with the type as the language prints it
     * @param stringType the type the language prints for a plain string
     * @param getterName the parameter's name as it follows {@code get} in an accessor of the language
     * @param openApi32 whether the document declares OpenAPI 3.2
     * @return the decisions
     */
    public static DecidedParameter of(CodegenParameter parameter, @Nullable String stringType, String getterName,
            boolean openApi32) {
        return new DecidedParameter(parameter, stringType, getterName, openApi32);
    }

    /**
     * The name a message gives a parameter: the one the document writes, which is the same in every language.
     * A request body has no name in the document, so it goes by the name of the method's argument.
     *
     * @param parameter the parameter
     * @return the name
     */
    public static String missingName(CodegenParameter parameter) {
        final String name = parameter.isBodyParam ? parameter.paramName : parameter.baseName;
        return name == null ? Objects.toString(parameter.paramName, "") : name;
    }

    /**
     * The refusal of a call without a required parameter (FD-15).
     *
     * @param parameter the parameter
     * @param call the class and the operation as the language names them
     * @return the message
     */
    public static String missingMessage(CodegenParameter parameter, String call) {
        return "Missing the required parameter '" + missingName(parameter) + "' when calling " + call;
    }

    private static boolean flag(CodegenParameter parameter, String key) {
        return parameter.vendorExtensions != null && Boolean.TRUE.equals(parameter.vendorExtensions.get(key));
    }

    /**
     * Gives the parameter the forms the language writes by presence.
     *
     * @param forms the language's presence syntax
     * @return this parameter
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "the syntax is the language's declaration and is only read")
    public DecidedParameter withSyntax(io.github.mridang.codegen.generators.PresenceSyntax forms) {
        this.syntax = forms;
        return this;
    }

    /** Each form as a block of one line, or none when the form is empty. */
    public Map<String, List<String>> paramLines() {
        return OptionalBlock.lines(paramText());
    }

    /** The parameter in each form the language declares by presence, by form name. */
    public Map<String, String> paramText() {
        return syntax.write(parameter.required, parameter.isNullable, Boolean.TRUE.equals(optionsMayBeAbsent()),
                this::placeholder);
    }

    @Nullable
    private Object placeholder(String key) {
        if (key.startsWith("ext:")) {
            return parameter.vendorExtensions.get(key.substring(4));
        }
        return switch (key) {
            case "name" -> parameter.paramName;
            case "type" -> parameter.dataType;
            case "wire" -> parameter.baseName;
            default -> null;
        };
    }

    /** How the parameter is written when it is a query parameter. */
    public Query query() {
        return query;
    }

    public boolean queryString() {
        return query == Query.QUERY_STRING;
    }

    /**
     * One item when the parameter is the whole query: the {@code forms} of the properties whose encoding is not the
     * default, each with a {@code name} and a {@code form}, and the {@code reserved} properties whose reserved
     * characters stay literal.
     */
    public List<Object> queryStrings() {
        return queryString() ? List.of(parameter.vendorExtensions.get(QueryStringEncoding.QUERY_STRING)) : List.of();
    }

    public boolean queryDeepObject() {
        return query == Query.DEEP_OBJECT;
    }

    public boolean queryContent() {
        return query == Query.CONTENT;
    }

    public boolean queryRequiredNullable() {
        return query == Query.REQUIRED_NULLABLE;
    }

    public boolean queryStyledAllowEmpty() {
        return query == Query.STYLED_ALLOW_EMPTY;
    }

    public boolean queryStyled() {
        return query == Query.STYLED;
    }

    /**
     * Whether the parameter is printed as the language's string type. A blank check is valid only on that
     * type: a uri, uuid or date value can be a string schema the language maps to a type of its own.
     */
    public boolean stringTyped() {
        return stringTyped;
    }

    /** The name of the parameter as it follows {@code get} in an accessor of the language. */
    public String getterName() {
        return getterName;
    }

    /** Whether reserved characters of the value stay literal instead of percent-encoded. */
    public boolean allowReserved() {
        return allowReserved;
    }

    /** Whether a cookie parameter is written with the OpenAPI 3.2 {@code style: cookie} (D163). */
    public boolean cookieStyle() {
        return cookieStyle;
    }

    /** Whether reserved characters of a path value stay literal, which only OpenAPI 3.2 allows (D164). */
    public boolean pathAllowReserved() {
        return pathAllowReserved;
    }

    /** Whether reserved characters of a form-urlencoded field stay literal (D164). */
    public boolean formAllowReserved() {
        return allowReserved && parameter.isFormParam;
    }

    /** Whether a form-urlencoded field is written with the style and explode of its Encoding Object (D165). */
    public boolean formStyled() {
        return parameter.isFormParam && flag(parameter, "formStyled");
    }

    /** Whether a multipart part declares a Content-Type or fixed part headers (D166). */
    public boolean partEncoded() {
        return parameter.isFormParam && flag(parameter, "partEncoded");
    }

    /** The Content-Type a multipart part declares, or null when it declares none. */
    @Nullable
    public Object partContentType() {
        return partEncoded() ? parameter.vendorExtensions.get("partContentType") : null;
    }

    /** The fixed headers a multipart part declares, or an empty list when it declares none. */
    @Nullable
    public Object partHeaders() {
        return partEncoded() ? parameter.vendorExtensions.get("partHeaders") : java.util.Collections.emptyList();
    }

    /**
     * The media types the caller may choose between for this part, as its Encoding Object lists them (D297), or
     * an empty list when the part has no choice.
     */
    public java.util.List<String> partChoices() {
        Object choices = partEncoded() ? parameter.vendorExtensions.get("partChoices") : null;
        java.util.List<String> out = new java.util.ArrayList<>();
        if (choices instanceof java.util.List) {
            for (Object choice : (java.util.List<?>) choices) {
                out.add(String.valueOf(choice));
            }
        }
        return out;
    }

    /** The Options argument that carries the chosen content type of this part, or null when the part has none. */
    @Nullable
    public DecidedParameter partTypeOption() {
        Object option = partEncoded() ? parameter.vendorExtensions.get("partTypeOption") : null;
        return option instanceof CodegenParameter codegenParameter ? decidedOf(codegenParameter) : null;
    }

    /**
     * One part header the caller supplies (D298): the header name and the Options argument that carries its value.
     *
     * @param name the name of the header as the document writes it
     * @param option the Options argument that carries its value
     */
    public record PartHeaderOption(String name, DecidedParameter option) {}

    /** The part headers whose value the caller supplies, in declaration order (D298). */
    public java.util.List<PartHeaderOption> partHeaderOptions() {
        Object rows = partEncoded() ? parameter.vendorExtensions.get("partHeaderOptions") : null;
        java.util.List<PartHeaderOption> out = new java.util.ArrayList<>();
        if (rows instanceof java.util.List) {
            for (Object row : (java.util.List<?>) rows) {
                Map<?, ?> entry = (Map<?, ?>) row;
                CodegenParameter option = Objects.requireNonNull((CodegenParameter) entry.get("param"));
                out.add(new PartHeaderOption(String.valueOf(entry.get("name")), decidedOf(option)));
            }
        }
        return out;
    }

    private static DecidedParameter decidedOf(CodegenParameter option) {
        return (DecidedParameter) Objects.requireNonNull(option.vendorExtensions.get("decided"));
    }

    /** The described nested encoding of the part (OpenAPI 3.2, #69), or null when the part declares none. */
    @Nullable
    public Object partNested() {
        return partEncoded() ? parameter.vendorExtensions.get(PositionalParts.NESTED) : null;
    }

    /** The named examples of the parameter, or null when it has none. */
    @Nullable
    public Object namedExamples() {
        return parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("pluralExamples");
    }

    /** Whether a missing value of the parameter is detected by comparing it with empty text. */
    @Nullable
    public Object emptyTextGuard() {
        return parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("guardsEmpty");
    }

    /** Whether the Options object holding the parameter may be absent. */
    @Nullable
    public Object optionsMayBeAbsent() {
        Object decorators = parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("param");
        return decorators instanceof java.util.Map ? ((java.util.Map<?, ?>) decorators).get("optionsNullable") : null;
    }

    /** Whether the parameter is a calendar date. */
    public boolean paramDate() {
        return parameter.isDate;
    }

    /** Whether the parameter is a UUID. */
    public boolean paramUuid() {
        return parameter.isUuid;
    }

    /** Whether the parameter is base64 text. */
    public boolean paramByteArray() {
        return parameter.isByteArray;
    }

    /** How the language writes a description as one line of documentation. */
    private java.util.function.UnaryOperator<String> docLine = java.util.function.UnaryOperator.identity();

    /**
     * Sets how the language writes a description as one line of documentation.
     *
     * @param spelling how a description is written
     * @return this view
     */
    public DecidedParameter withDocLine(java.util.function.UnaryOperator<String> spelling) {
        this.docLine = spelling;
        return this;
    }

    /** The description as the language writes it in one line of documentation, empty when it has none. */
    public String paramDocLine() {
        return docLine.apply(parameter.description == null ? "" : parameter.description);
    }

    /** Whether the parameter is raw bytes. */
    public boolean paramBinary() {
        return parameter.isBinary;
    }

    /** Whether the parameter is a file. */
    public boolean paramFile() {
        return parameter.isFile;
    }

    /** Whether the parameter is a generated model. */
    public boolean paramModel() {
        return parameter.isModel;
    }

    /** Whether the parameter is a map. */
    public boolean paramMap() {
        return parameter.isMap;
    }

    /** Whether the parameter accepts null. */
    public boolean paramNullable() {
        return parameter.isNullable;
    }

    /** Whether the parameter is a named enum of the document. */
    public boolean paramEnumReference() {
        return parameter.isEnumRef;
    }

    /** How the values of an array parameter are joined, or null when the parameter declares no joining. */
    @Nullable
    public String paramCollectionFormat() {
        return parameter.collectionFormat;
    }

    /** Whether the Options object holding the parameter must be passed. */
    @Nullable
    public Object paramOptionsRequired() {
        Object decorators = parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("op");
        return decorators instanceof java.util.Map
                ? ((java.util.Map<?, ?>) decorators).get("optionsParamRequired")
                : null;
    }

    /** Whether the Swift SDK writes the parameter through the codec of the media type it declares. */
    @Nullable
    public Object paramSwiftContent() {
        return parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("swiftContent");
    }

    /** Whether the Go SDK writes the parameter through the codec of the media type it declares. */
    @Nullable
    public Object paramGoContent() {
        return parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("goContent");
    }

    /** Whether the value is a list. A deepObject writes a list under its indexes: {@code name[0]}. */
    public boolean valueList() {
        return parameter.isArray;
    }

    /**
     * Whether the value can never be absent: it is required, not nullable, and neither a list nor a
     * map. A language whose options hold such a value as it is (a Go struct) has no null to test for.
     */
    public boolean valueAlwaysSet() {
        return parameter.required && !parameter.isNullable && !parameter.isArray && !parameter.isMap
                && !parameter.isFreeFormObject && !parameter.isAnyType;
    }

    /** Whether the items of the value are binary data, each sent as base64. */
    public boolean valueBase64Items() {
        return parameter.items != null && parameter.items.isByteArray;
    }

    /** The mark a schema tag of a list ends with, after the tag of its items. */
    private static final String LIST_MARK = "[]";

    /**
     * What the value serializer of every language is told about the value ({@link #schemaTagOf}).
     */
    public String schemaTag() {
        return schemaTagOf(parameter);
    }

    /**
     * What the value serializer of every language is told about a value, from a closed vocabulary that does
     * not depend on the types of the language (#587): {@code date}, {@code time} or {@code uuid} for such a
     * string, the name of the generated type for a named enum, one of these with {@code []} for a list whose
     * items carry it, and otherwise the OpenAPI type ({@code string}, {@code integer}, {@code number},
     * {@code boolean}, {@code array}, {@code object}, or {@code any} for a schema without a type). The runtime
     * compares the tag with these words and never with a printed type.
     *
     * @param parameter the parameter
     * @return the tag
     */
    public static String schemaTagOf(CodegenParameter parameter) {
        if (parameter.isArray) {
            return listTag(parameter.items);
        }
        final String carried = carriedTag(parameter.isDate, parameter.isUuid, parameter.dataFormat,
                parameter.isEnumRef, parameter.dataType);
        if (carried != null) {
            return carried;
        }
        if (parameter.isMap || parameter.isModel || parameter.isFreeFormObject) {
            return "object";
        }
        if (parameter.isAnyType) {
            return "any";
        }
        if (parameter.isBoolean) {
            return "boolean";
        }
        if (parameter.isInteger || parameter.isLong || parameter.isShort || parameter.isUnboundedInteger) {
            return "integer";
        }
        return parameter.isNumber || parameter.isFloat || parameter.isDouble || parameter.isNumeric ? "number" : "string";
    }

    private static String listTag(@Nullable CodegenProperty items) {
        final String carried = items == null || items.isArray ? null
                : carriedTag(items.isDate, items.isUuid, items.dataFormat, items.isEnumRef, items.dataType);
        return carried == null ? "array" : carried + LIST_MARK;
    }

    /** The tag of a value whose text the serializer writes or checks in its own way, or null for any other value. */
    @Nullable
    private static String carriedTag(boolean date, boolean uuid, @Nullable String format, boolean enumReference,
            @Nullable String typeName) {
        if (date) {
            return "date";
        }
        if (uuid) {
            return "uuid";
        }
        if ("time".equals(format)) {
            return "time";
        }
        return enumReference ? typeName : null;
    }

    /** Whether the items of the value are full dates. */
    public boolean valueDateItems() {
        return parameter.items != null && parameter.items.isDate;
    }

    /** The flags of this view by name, each a block printed when the flag is set. */
    public java.util.Map<String, java.util.List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view by name, each a block printed when the flag is not set. */
    public java.util.Map<String, java.util.List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }
}

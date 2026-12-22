package io.github.mridang.codegen.generators.node;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ProbeGenerator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenServer;

/**
 * Validates {@link BetterNodeCodegen#quoteSingle(String)}, which turns an
 * apiKey scheme name into a TypeScript string literal. A legal header name
 * may contain a single quote or a backslash, which must not break the
 * generated source.
 */
class BetterNodeCodegenTest {

    private static void declareJsonContent(CodegenParameter parameter) {
        final java.util.LinkedHashMap<String, org.openapitools.codegen.CodegenMediaType> content =
                new java.util.LinkedHashMap<>();
        content.put("application/json", new org.openapitools.codegen.CodegenMediaType(null, null, null));
        parameter.setContent(content);
    }

    private static Map<String, String> requestValues(java.util.function.Consumer<CodegenParameter> kind) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = "kind";
        parameter.dataType = "string";
        parameter.style = "form";
        parameter.vendorExtensions.put("wireLiteral", "kind");
        kind.accept(parameter);
        parameter.vendorExtensions.put("decided",
                io.github.mridang.codegen.generators.operation.DecidedParameter.of(parameter, "string", "Kind", true));
        return BetterNodeCodegen.requestValues(parameter);
    }

    @Test
    @DisplayName("a query value is written by its style, its joining and whether reserved characters stay")
    void requestValuesOfAQueryParameter() {
        assertEquals("ValueSerializer.maybeAllowReserved(ValueSerializer.serializeStyled('kind', options.kind, 'query', 'string', null, 'form', false), false)",
                requestValues(p -> p.isQueryParam = true).get("query"));
        assertEquals("ValueSerializer.maybeAllowReserved(ValueSerializer.serializeStyled('kind', ValueSerializer.stringifyDate(options.kind), 'query', 'string', 'csv', 'form', false), true)",
                requestValues(p -> {
                    p.isQueryParam = true;
                    p.isDate = true;
                    p.collectionFormat = "csv";
                    p.vendorExtensions.put("allowReserved", true);
                }).get("query"));
    }

    @Test
    @DisplayName("a path value is content, styled or styled with its reserved characters")
    void requestValuesOfAPathParameter() {
        assertEquals("ValueSerializer.serializeStyled('kind', kind, 'path', 'string', null, 'form', false) as string",
                requestValues(p -> p.isPathParam = true).get("path"));
        assertEquals("ValueSerializer.allowReservedInPath(ValueSerializer.serializeStyled('kind', kind, 'path', 'string', null, 'form', false) as string)",
                requestValues(p -> {
                    p.isPathParam = true;
                    p.vendorExtensions.put("allowReserved", true);
                }).get("path"));
        assertEquals("ValueSerializer.encodePathSegment(ObjectSerializer.serialize(kind))",
                requestValues(p -> {
                    p.isPathParam = true;
                    declareJsonContent(p);
                }).get("path"));
    }

    @Test
    @DisplayName("a header or cookie value is content or styled, and the items of a list of dates are cut")
    void requestValuesOfHeadersAndCookies() {
        assertEquals("ValueSerializer.serializeStyled('kind', options.kind, 'header', 'string', null, 'form', false) as string",
                requestValues(p -> p.isHeaderParam = true).get("header"));
        assertEquals("ObjectSerializer.serialize(options.kind)", requestValues(p -> {
            p.isHeaderParam = true;
            declareJsonContent(p);
        }).get("header"));
        final Map<String, String> cookie = requestValues(p -> {
            p.isCookieParam = true;
            p.items = new CodegenProperty();
            p.items.isDate = true;
        });
        assertEquals("ValueSerializer.stringifyDates(options.kind)", cookie.get("cookiePairs"));
        assertEquals("`${ ValueSerializer.serializeStyled('kind', ValueSerializer.stringifyDates(options.kind), 'cookie', 'string', null, 'form', false) }`",
                cookie.get("cookie"));
        assertEquals("ValueSerializer.encodeCookieComponent(ObjectSerializer.serialize(options.kind))", requestValues(p -> {
            p.isCookieParam = true;
            declareJsonContent(p);
        }).get("cookie"));
    }

    @Test
    @DisplayName("a form field is raw, styled, reserved or an encoded part")
    void requestValuesOfFormFields() {
        assertEquals("options.kind", requestValues(p -> p.isFormParam = true).get("form"));
        assertEquals("ValueSerializer.maybeAllowReserved(ValueSerializer.serializeStyled('kind', options.kind, 'query', 'string', null, 'form', false), false)",
                requestValues(p -> {
                    p.isFormParam = true;
                    p.vendorExtensions.put("formStyled", true);
                }).get("form"));
        assertEquals("ValueSerializer.maybeAllowReserved(ValueSerializer.serializeStyled('kind', options.kind, 'form', 'string', null, 'form', true), true)",
                requestValues(p -> {
                    p.isFormParam = true;
                    p.vendorExtensions.put("allowReserved", true);
                }).get("form"));
        assertEquals("ValueSerializer.encodedPart(options.kind, null, [])", requestValues(p -> {
            p.isFormParam = true;
            p.vendorExtensions.put("partEncoded", true);
        }).get("form"));
        assertEquals("ValueSerializer.encodedPart(options.kind, 'text/csv', [['X-A', '1'], ['X-B', '2']])", requestValues(p -> {
            p.isFormParam = true;
            p.vendorExtensions.put("partEncoded", true);
            p.vendorExtensions.put("partContentType", "text/csv");
            p.vendorExtensions.put("partHeaders",
                    List.of(Map.of("name", "X-A", "value", "1"), Map.of("name", "X-B", "value", "2")));
        }).get("form"));
    }




    @Test
    @DisplayName("the parameter list and the calls between the methods follow the request wrapper")
    void signatureTextFollowsTheWrapperFields() {
        final CodegenOperation op = new CodegenOperation();
        op.vendorExtensions.put("op", Map.of(
                "requestWrapperFields", List.of(
                        Map.of("name", "id", "type", "string", "optional", false),
                        Map.of("name", "options", "type", "ListOptions", "optional", true, "isOptions", true)),
                "pagination", Map.of("requestParamName", "after")));
        final Map<String, String> text = new HashMap<>();
        BetterNodeCodegen.writeSignatureText(op, text);
        assertEquals("id: string, options?: ListOptions", text.get("signature"));
        assertEquals("id: string, options?: ListOptions, ", text.get("signatureLead"));
        assertEquals("id, options", text.get("args"));
        assertEquals("id, options, ", text.get("argsLead"));
        assertEquals("id, { ...options, after: cursor }", text.get("argsCursor"));
        assertEquals("id, { ...options, after: offset }", text.get("argsOffset"));
        assertEquals("id, { ...options, after: pageNumber }", text.get("argsPageNumber"));
        assertEquals("void", text.get("result"));
        op.returnType = "Item";
        BetterNodeCodegen.writeSignatureText(op, text);
        assertEquals("Item", text.get("result"));
    }



    private static Map<String, String> requestText(CodegenOperation op, Map<String, Object> decided) {
        op.vendorExtensions.put("op", decided);
        final Map<String, String> text = new HashMap<>();
        new BetterNodeCodegen().writeRequestText(op, text);
        return text;
    }

    @Test
    @DisplayName("the body argument is the form, the body parameter or null")
    void requestTextOfTheBody() {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "listItems";
        Map<String, String> text = requestText(op, Map.of("effectiveConsumes", "text/csv"));
        assertEquals("null", text.get("bodyArgument"));
        assertEquals("'text/csv'", text.get("contentType"));
        op.operationIdOriginal = "list-items";
        op.bodyParam = new CodegenParameter();
        op.bodyParam.paramName = "item";
        op.bodyParam.isModel = true;
        op.bodyParam.baseType = "Item";
        text = requestText(op, Map.of());
        assertEquals("item", text.get("bodyArgument"));
    }

    @Test
    @DisplayName("a form is sent as formBody, or as requestBody when the caller picks the content type")
    void requestTextOfAForm() {
        final CodegenOperation op = new CodegenOperation();
        op.formParams.add(new CodegenParameter());
        assertEquals("formBody", requestText(op, Map.of()).get("bodyArgument"));
        final Map<String, String> text =
                requestText(op, Map.of("hasContentTypeSelector", true, "effectiveConsumes", "text/csv"));
        assertEquals("requestBody", text.get("bodyArgument"));
        assertEquals("requestContentType ?? 'text/csv'", text.get("contentType"));
    }


    @Test
    @DisplayName("one of several success responses is matched by status and wrapped where the union needs it")
    void memberTextByStatusAndWrapping() {
        final Map<String, Object> plain = new HashMap<>(Map.of(
                "statusCode", "201", "decodeJson", "decode(json)", "decodeValue", "decode(value)"));
        BetterNodeCodegen.writeMemberText(plain);
        assertEquals("statusCode === 201", plain.get("nodeCondition"));
        assertEquals("decode(json)", plain.get("nodeFromJson"));
        assertEquals("decode(value)", plain.get("nodeFromValue"));
        final Map<String, Object> wrapped = new HashMap<>(Map.of("isRange", true, "wrapsReturn", true,
                "wrapClass", "Result", "decodeJson", "decode(json)", "decodeWrappedValue", "decode(value)"));
        BetterNodeCodegen.writeMemberText(wrapped);
        assertEquals("statusCode >= 200 && statusCode < 300", wrapped.get("nodeCondition"));
        assertEquals("new Result(decode(json))", wrapped.get("nodeFromJson"));
        assertEquals("new Result(decode(value))", wrapped.get("nodeFromValue"));
    }


    private static CodegenProperty leaf(java.util.function.Consumer<CodegenProperty> kind) {
        final CodegenProperty property = new CodegenProperty();
        property.isPrimitiveType = true;
        kind.accept(property);
        return property;
    }

    private static String argument(String type, String kind) {
        return "(x: unknown) => ObjectSerializer.deserializeLeaf<" + type + ">(x, '" + kind + "')\n";
    }

    @Test
    @DisplayName("an element is decoded by its primitive kind")
    void elementArgumentByPrimitiveKind() {
        assertEquals(argument("number", "int32"), BetterNodeCodegen.elementArgument(leaf(p -> p.isInteger = true)));
        assertEquals(argument("number", "int64"), BetterNodeCodegen.elementArgument(leaf(p -> p.isLong = true)));
        assertEquals(argument("bigint", "bigint"), BetterNodeCodegen.elementArgument(leaf(p -> {
            p.isLong = true;
            p.vendorExtensions.put("isBigint", true);
        })));
        assertEquals(argument("boolean", "boolean"), BetterNodeCodegen.elementArgument(leaf(p -> p.isBoolean = true)));
        assertEquals(argument("number", "double"), BetterNodeCodegen.elementArgument(leaf(p -> p.isDouble = true)));
        assertEquals(argument("number", "double"), BetterNodeCodegen.elementArgument(leaf(p -> p.isFloat = true)));
        assertEquals(argument("string", "string"), BetterNodeCodegen.elementArgument(leaf(p -> p.isString = true)));
        assertEquals(argument("Uint8Array", "byte"), BetterNodeCodegen.elementArgument(leaf(p -> p.isByteArray = true)));
        assertEquals(argument("Date | null", "date"), BetterNodeCodegen.elementArgument(leaf(p -> p.isDateTime = true)));
        assertEquals(argument("string | null", "plainDate"), BetterNodeCodegen.elementArgument(leaf(p -> p.isDate = true)));
        assertEquals("(x: unknown) => x as unknown\n", BetterNodeCodegen.elementArgument(leaf(p -> p.dataType = "unknown")));
    }

    @Test
    @DisplayName("a nullable element says so, a decimal one names its wire form")
    void elementArgumentNullableAndDecimal() {
        assertEquals("(x: unknown) => ObjectSerializer.deserializeLeaf<number>(x, 'int32', true)\n",
                BetterNodeCodegen.elementArgument(leaf(p -> {
                    p.isInteger = true;
                    p.isNullable = true;
                })));
        assertEquals("(x: unknown) => ObjectSerializer.deserializeDecimal(x, true)\n",
                BetterNodeCodegen.elementArgument(leaf(p -> {
                    p.vendorExtensions.put("isDecimalLeaf", true);
                    p.vendorExtensions.put("isStringDecimalLeaf", true);
                })));
        assertEquals("(x: unknown) => ObjectSerializer.deserializeDecimal(x, false, true)\n",
                BetterNodeCodegen.elementArgument(leaf(p -> {
                    p.vendorExtensions.put("isDecimalLeaf", true);
                    p.isNullable = true;
                })));
    }

    @Test
    @DisplayName("an element that is a model, an enum or a container is decoded as that")
    void elementArgumentModelsEnumsAndContainers() {
        final CodegenProperty model = new CodegenProperty();
        model.complexType = "Item";
        assertEquals("Item\n", BetterNodeCodegen.elementArgument(model));
        final CodegenProperty inline = leaf(p -> {
            p.isEnum = true;
            p.dataType = "'a'";
        });
        assertEquals("(x: unknown) => x as 'a'\n", BetterNodeCodegen.elementArgument(inline));
        final CodegenProperty named = leaf(p -> {
            p.isEnumRef = true;
            p.dataType = "Kind";
        });
        assertEquals("(x: unknown) => ObjectSerializer.deserializeEnum<Kind>(x, Kind as unknown as Record<string, unknown>)\n",
                BetterNodeCodegen.elementArgument(named));
        final CodegenProperty list = new CodegenProperty();
        list.isArray = true;
        list.items = model;
        assertEquals("(x: unknown) => ObjectSerializer.deserializeArray(x, Item\n)\n",
                BetterNodeCodegen.elementArgument(list));
        final CodegenProperty map = new CodegenProperty();
        map.isMap = true;
        map.items = list;
        assertEquals("(x: unknown) => ObjectSerializer.deserializeMap(x, (x: unknown) => ObjectSerializer.deserializeArray(x, Item\n)\n)\n",
                BetterNodeCodegen.elementArgument(map));
    }

    private static CodegenOperation returning(String type, java.util.function.Consumer<CodegenProperty> kind) {
        final CodegenOperation op = new CodegenOperation();
        op.returnType = type;
        op.returnBaseType = type;
        op.returnProperty = new CodegenProperty();
        kind.accept(op.returnProperty);
        return op;
    }

    @Test
    @DisplayName("the response decoder follows the return type")
    void responseDecoderByReturnType() {
        assertEquals("null", BetterNodeCodegen.responseDecoder(new CodegenOperation()));
        assertEquals("(json: unknown) => ObjectSerializer.deserialize(json, Item)!",
                BetterNodeCodegen.responseDecoder(returning("Item", p -> { })));
        assertEquals("(json: unknown) => ObjectSerializer.deserializeEnum<Kind>(json, Kind as unknown as Record<string, unknown>)",
                BetterNodeCodegen.responseDecoder(returning("Kind", p -> p.isEnumRef = true)));
        final CodegenOperation text = returning("string", p -> { });
        text.returnTypeIsPrimitive = true;
        assertEquals("(json: unknown) => json as string", BetterNodeCodegen.responseDecoder(text));
        text.returnProperty.isEnumRef = true;
        assertEquals("(json: unknown) => ObjectSerializer.deserializeEnum<string>(json, string as unknown as Record<string, unknown>)",
                BetterNodeCodegen.responseDecoder(text));
        final CodegenOperation bytes = returning("Uint8Array", p -> p.isByteArray = true);
        bytes.returnTypeIsPrimitive = true;
        assertEquals("(json: unknown) => ObjectSerializer.decodeBase64(json as string)",
                BetterNodeCodegen.responseDecoder(bytes));
        bytes.returnProperty.isBinary = true;
        assertEquals("(json: unknown) => ObjectSerializer.toBinary(json)", BetterNodeCodegen.responseDecoder(bytes));
        final CodegenOperation decimal = returning("Decimal", p -> p.vendorExtensions.put("isDecimalLeaf", true));
        decimal.returnTypeIsPrimitive = true;
        assertEquals("(json: unknown) => ObjectSerializer.deserializeDecimal(json, false)!",
                BetterNodeCodegen.responseDecoder(decimal));
        final CodegenOperation big = returning("bigint", p -> p.vendorExtensions.put("isBigint", true));
        big.returnTypeIsPrimitive = true;
        assertEquals("(json: unknown) => ObjectSerializer.deserializeLeaf<bigint>(json, 'bigint')",
                BetterNodeCodegen.responseDecoder(big));
    }

    @Test
    @DisplayName("a list, set or map response decodes each element")
    void responseDecoderContainers() {
        final CodegenProperty element = new CodegenProperty();
        element.complexType = "Item";
        final CodegenOperation op = returning("Array<Item>", p -> p.items = element);
        op.isArray = true;
        assertEquals("(json: unknown) => ObjectSerializer.deserializeArray(json, Item\n)",
                BetterNodeCodegen.responseDecoder(op));
        op.returnProperty.setUniqueItems(true);
        assertEquals("(json: unknown) => new Set(ObjectSerializer.deserializeArray(json, Item\n))",
                BetterNodeCodegen.responseDecoder(op));
        op.isArray = false;
        op.isMap = true;
        assertEquals("(json: unknown) => ObjectSerializer.deserializeMap(json, Item\n)",
                BetterNodeCodegen.responseDecoder(op));
    }

    @Test
    @DisplayName("the response kind is bytes, text or a model")
    void responseKindByReturnType() {
        assertEquals("undefined", BetterNodeCodegen.responseKind(new CodegenOperation()));
        final CodegenOperation bare = new CodegenOperation();
        bare.returnType = "Item";
        assertEquals("'model'", BetterNodeCodegen.responseKind(bare));
        assertEquals("'binary'", BetterNodeCodegen.responseKind(returning("Blob", p -> p.isBinary = true)));
        assertEquals("'binary'", BetterNodeCodegen.responseKind(returning("Blob", p -> p.isFile = true)));
        assertEquals("'model'", BetterNodeCodegen.responseKind(returning("Uint8Array", p -> p.isByteArray = true)));
        assertEquals("'string'", BetterNodeCodegen.responseKind(returning("string", p -> p.isString = true)));
        assertEquals("'model'", BetterNodeCodegen.responseKind(returning("Kind", p -> {
            p.isString = true;
            p.isEnumRef = true;
        })));
        assertEquals("'model'", BetterNodeCodegen.responseKind(returning("Item", p -> { })));
    }

    @Test
    @DisplayName("the request is authenticated as the operation's security says")
    void securityArgumentBySecurity() {
        final CodegenOperation op = new CodegenOperation();
        final Map<String, Object> decided = new HashMap<>();
        op.vendorExtensions.put("op", decided);
        assertEquals("undefined", BetterNodeCodegen.securityArgument(op));
        decided.put("securityNone", true);
        assertEquals("NO_AUTH", BetterNodeCodegen.securityArgument(op));
        decided.put("hasSecuritySchemes", true);
        decided.put("securitySchemeOrder", List.of(Map.of("schemeId", "basic"), Map.of("schemeId", "bearer")));
        assertEquals("this.resolveSchemeAuth(['basic', 'bearer'])", BetterNodeCodegen.securityArgument(op));
        decided.put("hasAllOfGroup", true);
        decided.put("securityAlternatives", List.of(
                Map.of("schemeIds", List.of(Map.of("schemeId", "key"), Map.of("schemeId", "basic"))),
                Map.of("schemeIds", List.of(Map.of("schemeId", "bearer")))));
        assertEquals("this.resolveRequirementAuth([['key', 'basic'], ['bearer']])",
                BetterNodeCodegen.securityArgument(op));
    }

    @Test
    void quotesAPlainName() {
        assertEquals("'X-Api-Key'", BetterNodeCodegen.quoteSingle("X-Api-Key"));
    }

    @Test
    void escapesQuoteAndBackslash() {
        assertEquals("'X-Api\\'Key\\\\'", BetterNodeCodegen.quoteSingle("X-Api'Key\\"));
    }

    @Test
    void leavesDollarLiteral() {
        assertEquals("'$apiKey'", BetterNodeCodegen.quoteSingle("$apiKey"));
    }

    @Test
    void uploadParametersAreBodySources() {
        final CodegenParameter file = new CodegenParameter();
        file.isFile = true;
        file.dataType = "Array<Uint8Array>";
        assertEquals("Array<BodySource>", BetterNodeCodegen.uploadType(file));
        file.dataType = "Uint8Array";
        assertEquals("BodySource", BetterNodeCodegen.uploadType(file));
    }

    @Test
    void nonUploadParametersKeepTheirType() {
        final CodegenParameter plain = new CodegenParameter();
        plain.dataType = "string";
        assertEquals("string", BetterNodeCodegen.uploadType(plain));
    }

    @Test
    void modelsNamedLikeTheGlobalErrorOrResultGetThePrefix() {
        final BetterNodeCodegen codegen = new BetterNodeCodegen();
        assertEquals("ModelError", codegen.toModelName("Error"));
        assertEquals("ModelResult", codegen.toModelName("Result"));
        assertEquals("Category", codegen.toModelName("Category"));
    }

    @Test
    void parametersNamedLikeInjectedArgumentsGetASuffix() {
        final BetterNodeCodegen codegen = new BetterNodeCodegen();
        assertEquals("optionsParam", codegen.toParamName("options"));
        assertEquals("requestOptionsParam", codegen.toParamName("requestOptions"));
        assertEquals("serverParam", codegen.toParamName("server"));
        assertEquals("pathParam", codegen.toParamName("path"));
        assertEquals("queryParamsParam", codegen.toParamName("queryParams"));
        assertEquals("petId", codegen.toParamName("petId"));
    }

    private static CodegenOperation operation(
            final boolean withServer, final boolean withQuery, final boolean optionsRequired) {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "getThing";
        final CodegenParameter pathParam = new CodegenParameter();
        pathParam.paramName = "thingId";
        pathParam.dataType = "number";
        op.pathParams.add(pathParam);
        if (withQuery) {
            final CodegenParameter query = new CodegenParameter();
            query.paramName = "filter";
            query.dataType = "string";
            op.queryParams.add(query);
        }
        if (withServer) {
            op.servers = new ArrayList<>(List.of(new CodegenServer()));
        }
        final Map<String, Object> decorator = new HashMap<>();
        decorator.put("optionsParamRequired", optionsRequired);
        op.vendorExtensions.put("op", decorator);
        return op;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> wrapperFields(final CodegenOperation op) {
        final Map<String, Object> decorator =
                java.util.Objects.requireNonNull((Map<String, Object>) op.vendorExtensions.get("op"));
        return java.util.Objects.requireNonNull(
                (List<Map<String, Object>>) decorator.get("requestWrapperFields"));
    }

    private static List<String> names(final List<Map<String, Object>> fields) {
        final List<String> names = new ArrayList<>();
        for (final Map<String, Object> field : fields) {
            names.add((String) field.get("name"));
        }
        return names;
    }

    @Test
    void theServerComesAfterTheRequiredParametersAndBeforeTheOptionsObject() {
        final CodegenOperation op = operation(true, true, false);
        new BetterNodeCodegen().populateRequestWrapper(op);
        assertEquals(
                List.of("thingId", "server", "options", "requestOptions"), names(wrapperFields(op)));
    }

    @Test
    void aServerOnlySignatureEndsWithTheRequestOptions() {
        final CodegenOperation op = operation(true, false, false);
        new BetterNodeCodegen().populateRequestWrapper(op);
        assertEquals(List.of("thingId", "server", "requestOptions"), names(wrapperFields(op)));
    }

    @Test
    void securityAddsNoArgumentToTheSignature() {
        final CodegenOperation op = operation(false, false, false);
        op.hasAuthMethods = true;
        new BetterNodeCodegen().populateRequestWrapper(op);
        assertEquals(List.of("thingId", "requestOptions"), names(wrapperFields(op)));
    }

    @Test
    void anOptionsObjectNeverCarriesAPerCallAuthenticator() {
        final CodegenOperation op = operation(false, true, false);
        op.hasAuthMethods = true;
        final Map<String, Object> context = new HashMap<>();
        final BetterNodeCodegen codegen = new BetterNodeCodegen();
        codegen.injectAuthFieldContext(op, context);
        assertEquals(false, context.get("hasAuthField"));
    }

    @Test
    void anOperationWithNoParametersOfItsOwnHasNoOptionsFile() {
        final CodegenOperation op = operation(false, false, false);
        op.hasAuthMethods = true;
        assertEquals(null, new BetterNodeCodegen().generateOptionsFileContent(op, List.of(), "GetThingOptions"));
    }

    @Test
    void aRequiredOptionsObjectComesBeforeTheOptionalServer() {
        final CodegenOperation op = operation(true, true, true);
        new BetterNodeCodegen().populateRequestWrapper(op);
        assertEquals(
                List.of("thingId", "options", "server", "requestOptions"), names(wrapperFields(op)));
        final Map<String, Object> server = wrapperFields(op).get(2);
        assertEquals("GetThingServer", server.get("type"));
        assertEquals(true, server.get("optional"));
    }

    @Test
    void anOptionalBodyComesAfterARequiredOptionsObject() {
        final CodegenOperation op = operation(false, true, true);
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "thingBody";
        body.dataType = "ThingBody";
        body.required = false;
        op.bodyParam = body;
        new BetterNodeCodegen().populateRequestWrapper(op);
        assertEquals(
                List.of("thingId", "options", "thingBody", "requestOptions"),
                names(wrapperFields(op)));
    }

    @Test
    void aServerBeforeAnOptionalOptionsObjectIsOptional() {
        final CodegenOperation op = operation(true, true, false);
        new BetterNodeCodegen().populateRequestWrapper(op);
        final Map<String, Object> server = wrapperFields(op).get(1);
        assertEquals("GetThingServer", server.get("type"));
        assertEquals(true, server.get("optional"));
    }

    @Test
    void anOperationWithoutAServerHasNoServerArgument() {
        final CodegenOperation op = operation(false, true, false);
        new BetterNodeCodegen().populateRequestWrapper(op);
        assertEquals(List.of("thingId", "options", "requestOptions"), names(wrapperFields(op)));
    }

    @Test
    void anIntegerEnumMemberTakesTheMemberCasingOfTheStringMembers() {
        final BetterNodeCodegen codegen = new BetterNodeCodegen();
        assertEquals("Number1", codegen.toEnumVarName("1", "number"));
        assertEquals("NumberMinus1", codegen.toEnumVarName("-1", "number"));
        assertEquals("Red", codegen.toEnumVarName("red", "String"));
        assertEquals("OnHold", codegen.toEnumVarName("on-hold", "String"));
    }

    @Test
    void aDateParameterAlsoAcceptsADate() {
        final CodegenParameter date = new CodegenParameter();
        date.isDate = true;
        date.dataType = "string";
        assertEquals("string | Date", BetterNodeCodegen.uploadType(date));
        assertEquals("string | Date", BetterNodeCodegen.dateInputType(date, "string"));
    }

    @Test
    void anArrayOfDatesAcceptsDates() {
        final CodegenParameter dates = new CodegenParameter();
        dates.isArray = true;
        dates.items = new org.openapitools.codegen.CodegenProperty();
        dates.items.isDate = true;
        dates.dataType = "Array<string>";
        assertEquals("Array<string | Date>", BetterNodeCodegen.uploadType(dates));
        dates.dataType = "Set<string>";
        assertEquals("Set<string | Date>", BetterNodeCodegen.uploadType(dates));
    }

    @Test
    void aPlainStringParameterIsNotWidenedToADate() {
        final CodegenParameter text = new CodegenParameter();
        text.dataType = "string";
        assertEquals("string", BetterNodeCodegen.uploadType(text));
    }

    private static BetterNodeCodegen configured(Map<String, Object> options) {
        final BetterNodeCodegen codegen = new BetterNodeCodegen();
        codegen.additionalProperties().putAll(options);
        codegen.processOpts();
        return codegen;
    }

    @Test
    void thePackageMetadataOptionsReachTheTemplates() {
        final Map<String, Object> props = configured(Map.of(
                "repositoryUrl", "https://example.com/acme/client.git",
                "homepageUrl", "https://example.com/client",
                "authors", "Acme \"Platform\" Team",
                "issueTrackerUrl", "https://example.com/client/issues",
                "documentationUrl", "https://docs.example.com/client",
                "license", "Apache-2.0")).additionalProperties();
        assertEquals("https://example.com/acme/client.git", props.get("repositoryUrl"));
        assertEquals("Acme \\\"Platform\\\" Team", props.get("authorsJson"));
        assertEquals("https://example.com/client", props.get("homepageUrlJson"));
        assertEquals("https://example.com/client/issues", props.get("issueTrackerUrlJson"));
        assertEquals("https://docs.example.com/client", props.get("documentationUrl"));
        assertEquals("Apache-2.0", props.get("licenseId"));
    }

    @Test
    void licenseIdWinsOverLicense() {
        final Map<String, Object> props = configured(Map.of("license", "Apache-2.0", "licenseId", "MIT"))
                .additionalProperties();
        assertEquals("MIT", props.get("licenseId"));
    }

    @Test
    void theLicenseDefaultsToMit() {
        assertEquals("MIT", configured(Map.of()).additionalProperties().get("licenseId"));
    }

    @Test
    void anUnsetOrBlankMetadataOptionLeavesNoSectionBehind() {
        final Map<String, Object> props = configured(Map.of("repositoryUrl", "  ", "homepageUrl", "")).additionalProperties();
        for (final String key : List.of("repositoryUrl", "repositoryUrlJson", "homepageUrl", "homepageUrlJson",
                "authors", "authorsJson", "issueTrackerUrl", "issueTrackerUrlJson", "documentationUrl")) {
            assertFalse(props.containsKey(key), key);
        }
    }

    @Test
    void jsonEscapingKeepsAManifestValueValid() {
        assertEquals("a\\\"b\\\\c\\nd", BetterNodeCodegen.jsonEscape("a\"b\\c\nd"));
        assertEquals("\\u0001", BetterNodeCodegen.jsonEscape("\u0001"));
    }

    private static final String DATE_SPEC =
            """
                                            openapi: 3.0.3
                                            info: {title: Dates, version: 1.0.0}
                                            paths:
                                              /bookings:
                                                post:
                                                  operationId: createBooking
                                                  parameters:
                                                    - {name: since, in: query, schema: {type: string, format: date}}
                                                    - name: days
                                                      in: query
                                                      schema: {type: array, items: {type: string, format: date}}
                                                  requestBody:
                                                    content:
                                                      application/json:
                                                        schema: {$ref: '#/components/schemas/Booking'}
                                                  responses:
                                                    '200':
                                                      description: ok
                                                      content:
                                                        application/json:
                                                          schema: {$ref: '#/components/schemas/Booking'}
                                            components:
                                              schemas:
                                                Booking:
                                                  type: object
                                                  required: [checkIn]
                                                  properties:
                                                    checkIn: {type: string, format: date}
                                                    holidays: {type: array, items: {type: string, format: date}}
                                                    ratio: {type: number, format: double}
                                                    stamp: {type: string, format: date-time}
                                            """;

    private static String generatedFile(Path out, String relative) throws IOException {
        return Files.readString(out.resolve(relative), StandardCharsets.UTF_8);
    }

    private static Path generateDateSpec(String name) throws IOException {
        final Path out = Path.of("target", "node-date-spec", name).toAbsolutePath();
        final Path spec = Files.createTempFile("node-dates", ".yaml");
        Files.writeString(spec, DATE_SPEC, StandardCharsets.UTF_8);
        ProbeGenerator.generate(
                "node-plus", Map.of("skipFormatter", "true", "npmName", "dates-client"), out, spec.toString());
        return out;
    }

    @Test
    void aDateFieldIsAPlainStringTheDecodeCheckValidates() throws IOException {
        final String model = generatedFile(generateDateSpec("model"), "src/models/booking.ts");
        assertTrue(model.contains("readonly checkIn!: string;"), model);
        assertTrue(
                model.contains("Object.assign(this, { checkIn: plainDate(this.checkIn, 'checkIn') });"),
                model);
        assertTrue(model.contains("readonly holidays?: Array<string>;"), model);
        assertTrue(model.contains("plainDate(__e, 'holidays element')"), model);
        assertTrue(model.contains("plainDate"), model);
        assertTrue(model.matches("(?s).*import \\{[^}]*\\bplainDate\\b[^}]*} from '../object-serializer.js';.*"), model);
        assertTrue(model.contains("readonly stamp?: Date;"), model);
    }

    @Test
    void theConstructorValidatesNothingAndTheDecodeCheckDoes() throws IOException {
        final String model = generatedFile(generateDateSpec("construct"), "src/models/booking.ts");
        final int constructor = model.indexOf("constructor(data?: Partial<Booking>) {");
        final int validate = model.indexOf("__validate(): void {");
        final int copy = model.indexOf("with(patch: Partial<Booking>)");
        assertTrue(constructor > 0 && constructor < validate && validate < copy, model);
        final String constructorBody = model.substring(constructor, validate);
        assertFalse(constructorBody.contains("throw "), constructorBody);
        assertFalse(constructorBody.contains("plainDate"), constructorBody);
        final String validateBody = model.substring(validate, copy);
        assertTrue(validateBody.contains("throw new TypeError('checkIn is required');"), validateBody);
        assertTrue(validateBody.contains("ratio must be a finite number"), validateBody);
    }

    @Test
    void aDateTimeFieldKeepsItsDecorators() throws IOException {
        final String model = generatedFile(generateDateSpec("datetime"), "src/models/booking.ts");
        final String stamp = model.substring(model.indexOf("@Expose({ name: 'stamp' })"));
        assertTrue(stamp.startsWith("@Expose({ name: 'stamp' })\n  @Type(() => Date)"), stamp);
        final String checkIn = model.substring(model.indexOf("@Expose({ name: 'checkIn' })"));
        assertTrue(checkIn.startsWith("@Expose({ name: 'checkIn' })\n  readonly checkIn!: string;"), checkIn);
    }

    @Test
    void aDoubleFieldMustBeFinite() throws IOException {
        final String model = generatedFile(generateDateSpec("double"), "src/models/booking.ts");
        assertTrue(model.contains("!Number.isFinite(this.ratio)"), model);
        assertTrue(model.contains("ratio must be a finite number"), model);
    }

    @Test
    void everyModelHasAWithCopyMethod() throws IOException {
        final String model = generatedFile(generateDateSpec("with"), "src/models/booking.ts");
        assertTrue(model.contains("with(patch: Partial<Booking>): Booking {"), model);
        assertTrue(model.contains("new Booking({ ...this, ...patch })"), model);
    }

    private static final String BYTE_SPEC =
            """
                                            openapi: 3.0.3
                                            info: {title: Bytes, version: 1.0.0}
                                            servers:
                                              - url: https://example.test
                                            paths:
                                              /scans:
                                                post:
                                                  operationId: uploadScan
                                                  requestBody:
                                                    content:
                                                      application/octet-stream:
                                                        schema: {type: string, format: binary}
                                                  responses:
                                                    '200':
                                                      description: ok
                                                      content:
                                                        application/octet-stream:
                                                          schema: {type: string, format: binary}
                                            components:
                                              schemas:
                                                Scan:
                                                  type: object
                                                  properties:
                                                    thumbnail: {type: string, format: byte}
                                            """;

    @Test
    void aBinaryValueIsAUint8ArrayAndNoGeneratedSourceNamesBuffer() throws IOException {
        final Path out = Path.of("target", "node-byte-spec", "bytes").toAbsolutePath();
        final Path spec = Files.createTempFile("node-bytes", ".yaml");
        Files.writeString(spec, BYTE_SPEC, StandardCharsets.UTF_8);
        ProbeGenerator.generate(
                "node-plus", Map.of("skipFormatter", "true", "npmName", "bytes-client"), out, spec.toString());
        final String scan = generatedFile(out, "src/models/scan.ts");
        assertTrue(scan.contains("Uint8Array"), scan);
        final String api = generatedFile(out, "src/api/default-api.ts");
        assertTrue(api.contains("ByteStream"), api);
        final Pattern buffer = Pattern.compile("\\bBuffer\\b");
        /* The only Buffer allowed is the TLS certificate authority in default-api-client.ts: the
         * typed local and the comment that explains it. Anything else named Buffer is a regression. */
        final Pattern caOption =
                Pattern.compile("caCert: Buffer \\| undefined;|TLS options take a Buffer for `ca`");
        final List<Path> sources;
        try (Stream<Path> files = Files.walk(out.resolve("src"))) {
            sources = files.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        }
        final List<String> offenders = new ArrayList<>();
        int exceptions = 0;
        for (final Path source : sources) {
            final String relative = out.relativize(source).toString().replace('\\', '/');
            final List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                final String line = lines.get(i);
                if (!buffer.matcher(line).find()) {
                    continue;
                }
                if (relative.equals("src/default-api-client.ts") && caOption.matcher(line).find()) {
                    exceptions++;
                } else {
                    offenders.add(relative + ":" + (i + 1) + ": " + line.strip());
                }
            }
        }
        assertEquals(List.of(), offenders, "Buffer outside the TLS certificate authority");
        assertEquals(2, exceptions, "the CA option and its comment in src/default-api-client.ts");
    }

    @Test
    void aDateParameterAcceptsADateInTheOptionsAndIsFormattedAsADate() throws IOException {
        final Path out = generateDateSpec("options");
        final String options = generatedFile(out, "src/api/options/create-booking-options.ts");
        assertTrue(options.contains("readonly since?: string | Date;"), options);
        assertTrue(options.contains("readonly days?: Array<string | Date>;"), options);
        final String api = generatedFile(out, "src/api/default-api.ts");
        assertTrue(api.contains("ValueSerializer.stringifyDate(options.since)"), api);
        assertTrue(api.contains("ValueSerializer.stringifyDates("), api);
    }

    private static final String MODEL_ARRAY_SPEC =
            """
                                                   openapi: 3.0.3
                                                   info: {title: Credit notes, version: 1.0.0}
                                                   paths:
                                                     /credit-notes/preview/lines:
                                                       get:
                                                         operationId: previewLines
                                                         parameters:
                                                           - {name: amount, in: query, schema: {type: integer}}
                                                           - name: lines
                                                             in: query
                                                             explode: true
                                                             schema:
                                                               type: array
                                                               items: {$ref: '#/components/schemas/LineItemParams'}
                                                         responses:
                                                           '200': {description: ok}
                                                   components:
                                                     schemas:
                                                       LineItemParams:
                                                         type: object
                                                         properties:
                                                           amount: {type: integer}
                                                   """;

    @Test
    void aModelArrayParameterImportsItsElementModelIntoTheOptionsFile() throws IOException {
        final Path out = Path.of("target", "node-model-array-spec", "options").toAbsolutePath();
        final Path spec = Files.createTempFile("node-model-array", ".yaml");
        Files.writeString(spec, MODEL_ARRAY_SPEC, StandardCharsets.UTF_8);
        ProbeGenerator.generate(
                "node-plus", Map.of("skipFormatter", "true", "npmName", "credit-notes-client"), out, spec.toString());
        final String options = generatedFile(out, "src/api/options/preview-lines-options.ts");
        assertTrue(options.contains("import type { LineItemParams } from '../../models/index.js';"), options);
        assertTrue(options.contains("readonly lines?: Array<LineItemParams>;"), options);
    }

    @Test
    void aNullStartCursorOfAPagedOperationIsReadAsNoCursor() throws IOException {
        final Path out = Path.of("target", "node-paginator-spec", "null-cursor").toAbsolutePath();
        final Path spec = Files.createTempFile("node-paginator", ".yaml");
        Files.writeString(spec, MODEL_ARRAY_SPEC, StandardCharsets.UTF_8);
        ProbeGenerator.generate(
                "node-plus", Map.of("skipFormatter", "true", "npmName", "credit-notes-client"), out, spec.toString());
        final String paginator = generatedFile(out, "src/paginator.ts");
        assertTrue(paginator.contains("    start: C | null | undefined,"), paginator);
        assertTrue(paginator.contains("let sent: C | undefined = start ?? undefined;"), paginator);
    }

    private static final String RENAMED_FIELD_SPEC =
            """
                                                     openapi: 3.0.3
                                                     info: {title: Renamed, version: 1.0.0}
                                                     paths:
                                                       /things:
                                                         get:
                                                           operationId: getThing
                                                           responses:
                                                             '200':
                                                               description: ok
                                                               content:
                                                                 application/json:
                                                                   schema: {$ref: '#/components/schemas/Thing'}
                                                     components:
                                                       schemas:
                                                         Thing:
                                                           type: object
                                                           properties:
                                                             equals: {type: string, enum: [a, b], default: a}
                                                     """;

    @Test
    void aFieldRenamedForItsNameReadsTheRenamedFieldInItsDefaultAndInEquals() throws IOException {
        final Path out = Path.of("target", "node-renamed-field-spec", "renamed").toAbsolutePath();
        final Path spec = Files.createTempFile("node-renamed-field", ".yaml");
        Files.writeString(spec, RENAMED_FIELD_SPEC, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true", "npmName", "renamed-client"), out,
                spec.toString());
        final String thing = generatedFile(out, "src/models/thing.ts");
        assertTrue(thing.contains("readonly equals2?: ThingEqualsEnum = ThingEqualsEnum.A;"), thing);
        assertTrue(thing.contains("if (this.equals2 === undefined) {"), thing);
        assertTrue(thing.contains("Thing.__deepEquals(this.equals2, (other as Thing).equals2)"), thing);
        assertFalse(thing.contains("this.equals,"), thing);
        assertFalse(thing.contains("this.equals ==="), thing);
    }

    private static final String SCHEME_SPEC =
            """
                                              openapi: 3.1.0
                                              info: {title: Acme Billing SDK, version: 1.0.0}
                                              paths:
                                                /invoices:
                                                  get:
                                                    operationId: listInvoices
                                                    security:
                                                      - partnerToken: []
                                                    responses:
                                                      '200': {description: ok}
                                              components:
                                                securitySchemes:
                                                  partnerToken: {type: http, scheme: bearer}
                                                  serviceToken: {type: http, scheme: bearer}
                                                  ledgerKey: {type: apiKey, in: header, name: X-Ledger-Key}
                                                  adminLogin: {type: http, scheme: basic}
                                                schemas:
                                                  Colour:
                                                    type: string
                                                    enum: [red, dark-green]
                                                  Paint:
                                                    type: object
                                                    properties:
                                                      colour:
                                                        $ref: '#/components/schemas/Colour'
                                                        default: dark-green
                                              """;

    private static Path generateSchemeSpec(String name, Map<String, Object> extra) throws IOException {
        final Path out = Path.of("target", "node-scheme-spec", name).toAbsolutePath();
        final Path spec = Files.createTempFile("node-schemes", ".yaml");
        Files.writeString(spec, SCHEME_SPEC, StandardCharsets.UTF_8);
        final Map<String, Object> options = new HashMap<>(Map.of("skipFormatter", "true"));
        options.putAll(extra);
        ProbeGenerator.generate("node-plus", options, out, spec.toString());
        return out;
    }

    @Test
    void aSchemeAuthenticatorReadsTheVariableTheSharedGeneratorNamedForIt() throws IOException {
        final Path out = generateSchemeSpec("env", Map.of("envVarPrefix", "acme"));
        final String partner = generatedFile(out, "src/auth/partner-token-authenticator.ts");
        assertTrue(partner.contains("resolveCredential(token, 'ACME_PARTNER_TOKEN_TOKEN', 'Bearer token')"), partner);
        final String service = generatedFile(out, "src/auth/service-token-authenticator.ts");
        assertTrue(service.contains("'ACME_SERVICE_TOKEN_TOKEN'"), service);
        final String ledger = generatedFile(out, "src/auth/ledger-key-authenticator.ts");
        assertTrue(ledger.contains("resolveCredential(apiKey, 'ACME_API_KEY', 'API key for \\'X-Ledger-Key\\'')"), ledger);
        final String admin = generatedFile(out, "src/auth/admin-login-authenticator.ts");
        assertTrue(admin.contains("resolveCredential(username, 'ACME_USERNAME', 'Basic auth username')"), admin);
        assertTrue(admin.contains("resolveCredential(password, 'ACME_PASSWORD', 'Basic auth password')"), admin);
    }

    @Test
    void theBaseAuthenticatorsDefaultToTheSharedPrefix() throws IOException {
        final Path out = generateSchemeSpec("prefix", Map.of());
        final String bearer = generatedFile(out, "src/auth/bearer-authenticator.ts");
        assertTrue(bearer.contains("const TOKEN_VARIABLE = 'ACME_BILLING_TOKEN';"), bearer);
        final String credentials = generatedFile(out, "src/auth/credentials.ts");
        assertFalse(credentials.contains("ENV_PREFIX"), credentials);
    }

    @Test
    void aReferencedEnumWithASiblingDefaultStartsAtThatDefault() throws IOException {
        final String paint = generatedFile(generateSchemeSpec("sibling", Map.of()), "src/models/paint.ts");
        assertTrue(paint.contains("readonly colour?: Colour = Colour.DarkGreen;"), paint);
        assertTrue(paint.contains("this.colour = Colour.DarkGreen;"), paint);
    }

    @Test
    void theClientTakesOneOptionalCredentialPerSchemeNamedAfterTheScheme() throws IOException {
        final String client = generatedFile(generateSchemeSpec("client", Map.of()), "src/client.ts");
        for (final String scheme : List.of("partnerToken", "serviceToken", "ledgerKey", "adminLogin")) {
            assertTrue(client.contains("readonly " + scheme + "?: Authenticator;"), client);
            assertTrue(client.contains("['" + scheme + "', '" + scheme + "'],"), client);
        }
        assertTrue(client.contains("readonly authenticator?: Authenticator;"), client);
        assertTrue(client.contains("throw new TypeError('At least one credential is required');"), client);
    }

    @Test
    void anOperationResolvesTheCredentialOfTheSchemeItsSpecNames() throws IOException {
        final Path out = generateSchemeSpec("operation", Map.of());
        final String api = generatedFile(out, "src/api/default-api.ts");
        assertTrue(api.contains("this.resolveSchemeAuth(['partnerToken'])"), api);
        assertTrue(api.contains("async listInvoices(requestOptions?: RequestOptions)"), api);
        assertFalse(api.contains("options?.auth"), api);
        assertFalse(
                Files.exists(out.resolve("src/api/options/list-invoices-options.ts")),
                "an operation with no parameters of its own has no Options file");
    }

    private static CodegenProperty leaf(String openApiType, String format) {
        CodegenProperty leaf = new CodegenProperty();
        leaf.openApiType = openApiType;
        leaf.dataFormat = format;
        leaf.isNumber = "number".equals(openApiType);
        leaf.dataType = "number".equals(openApiType) ? "number" : "string";
        return leaf;
    }

    /* A decimal response body is typed Decimal and its leaf is read from the exact text (#187). */
    @Test
    void aBareDecimalResponseIsTypedDecimal() {
        CodegenOperation op = new CodegenOperation();
        op.returnProperty = leaf("number", "decimal");
        op.returnType = "number";
        op.returnBaseType = "number";
        BetterNodeCodegen.markDecimalReturn(op);
        assertEquals("Decimal", op.returnType);
        assertEquals("Decimal", op.returnBaseType);
        assertEquals(true, op.returnProperty.vendorExtensions.get("isDecimalLeaf"));
        assertEquals(false, op.returnProperty.vendorExtensions.get("isStringDecimalLeaf"));
    }

    @Test
    void anArrayOfDecimalsIsAnArrayOfDecimal() {
        CodegenProperty array = new CodegenProperty();
        array.isArray = true;
        array.isContainer = true;
        array.items = leaf("string", "decimal");
        CodegenOperation op = new CodegenOperation();
        op.returnProperty = array;
        op.returnType = "Array<string>";
        op.returnBaseType = "string";
        BetterNodeCodegen.markDecimalReturn(op);
        assertEquals("Array<Decimal>", op.returnType);
        assertEquals(true, array.items.vendorExtensions.get("isStringDecimalLeaf"));
    }

    @Test
    void anArrayOfDoublesKeepsItsType() {
        CodegenProperty array = new CodegenProperty();
        array.isArray = true;
        array.isContainer = true;
        array.items = leaf("number", "double");
        CodegenOperation op = new CodegenOperation();
        op.returnProperty = array;
        op.returnType = "Array<number>";
        BetterNodeCodegen.markDecimalReturn(op);
        assertEquals("Array<number>", op.returnType);
        assertEquals(null, array.items.vendorExtensions.get("isDecimalLeaf"));
    }

    /** Exposes the protected reserved-word lookup of BetterNodeCodegen to this test. */
    private static final class ReservedWordProbe extends BetterNodeCodegen {
      boolean isReserved(String word) {
        return isReservedWord(word);
      }
    }

    @Test
    void reservesEvalAsAStrictModeRestrictedIdentifier() {
        assertTrue(new ReservedWordProbe().isReserved("eval"));
    }

  @Test
  void aMultipartOperationWithAFilePartUsesABodySource() {
    final CodegenOperation op = new CodegenOperation();
    op.isMultipart = true;
    final CodegenParameter file = new CodegenParameter();
    file.isFile = true;
    file.dataType = "Buffer";
    op.formParams = new java.util.ArrayList<>(java.util.List.of(file));
    assertTrue(BetterNodeCodegen.hasMultipartFileUpload(op));
    op.isMultipart = false;
    assertFalse(BetterNodeCodegen.hasMultipartFileUpload(op));
  }

  @Test
  void anArrayOfAnInlineEnumIsTypedAsAnArrayOfTheModelsEnum() {
    final io.swagger.v3.oas.models.media.StringSchema mode =
        new io.swagger.v3.oas.models.media.StringSchema();
    mode.setEnum(java.util.List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ArraySchema modes =
        new io.swagger.v3.oas.models.media.ArraySchema();
    modes.setItems(mode);
    modes.setDefault(java.util.List.of("low", "high"));
    final io.swagger.v3.oas.models.media.ObjectSchema defaults =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    defaults.addProperty("modes", modes);
    final BetterNodeCodegen codegen = new BetterNodeCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components()));
    final org.openapitools.codegen.CodegenModel model = codegen.fromModel("Defaults", defaults);
    final org.openapitools.codegen.CodegenProperty property = model.vars.get(0);

    codegen.postProcessModelProperty(model, property);

    org.junit.jupiter.api.Assertions.assertFalse(property.isEnum);
    org.junit.jupiter.api.Assertions.assertEquals("Array<DefaultsModesEnum>", property.dataType);
    org.junit.jupiter.api.Assertions.assertEquals(
        "[DefaultsModesEnum.Low, DefaultsModesEnum.High]", property.defaultValue);
    org.junit.jupiter.api.Assertions.assertEquals(
        true, property.vendorExtensions.get("enumClass"));
  }

  @Test
  void anArrayOfAUnionIsMarkedSoItsElementsDecodeThroughTheUnionRules() {
    final io.swagger.v3.oas.models.media.StringSchema text = new io.swagger.v3.oas.models.media.StringSchema();
    final io.swagger.v3.oas.models.media.Schema<Object> level = new io.swagger.v3.oas.models.media.Schema<>();
    level.setAnyOf(new java.util.ArrayList<>(java.util.List.of(text)));
    final io.swagger.v3.oas.models.media.ArraySchema levels = new io.swagger.v3.oas.models.media.ArraySchema();
    levels.setItems(new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Level"));
    final io.swagger.v3.oas.models.OpenAPI api = new io.swagger.v3.oas.models.OpenAPI()
        .components(new io.swagger.v3.oas.models.Components());
    api.getComponents().addSchemas("Level", level);
    final BetterNodeCodegen codegen = new BetterNodeCodegen();
    codegen.setOpenAPI(api);

    final org.openapitools.codegen.CodegenProperty property =
        codegen.fromProperty("readings", levels, false, false);

    org.junit.jupiter.api.Assertions.assertEquals(true, property.vendorExtensions.get("unionItems"));
    org.junit.jupiter.api.Assertions.assertEquals(true, property.items.vendorExtensions.get("isUnionItem"));
  }

    private static final String HEALTH_PING_SPEC =
            """
                                                   openapi: 3.0.3
                                                   info:
                                                     title: Probe
                                                     version: 1.0.0
                                                   paths:
                                                     /ping:
                                                       get:
                                                         operationId: ping
                                                         tags: [Health]
                                                         responses:
                                                           '200':
                                                             description: ok
                                                             content:
                                                               text/plain:
                                                                 schema:
                                                                   type: string
                                                   """;

    private static final String HEALTH_MODEL_SPEC =
            """
                                                    openapi: 3.0.3
                                                    info:
                                                      title: Probe
                                                      version: 1.0.0
                                                    paths:
                                                      /pet:
                                                        get:
                                                          operationId: getPet
                                                          tags: [Health]
                                                          responses:
                                                            '200':
                                                              description: ok
                                                              content:
                                                                application/json:
                                                                  schema:
                                                                    $ref: '#/components/schemas/Pet'
                                                    components:
                                                      schemas:
                                                        Pet:
                                                          type: object
                                                          properties:
                                                            name:
                                                              type: string
                                                    """;

    @Test
    void anApiImportsObjectSerializerOnlyWhenAnOperationUsesIt() throws IOException {
        assertFalse(healthApi("ping-only", HEALTH_PING_SPEC).contains("import { ObjectSerializer }"));
        assertTrue(healthApi("with-model", HEALTH_MODEL_SPEC).contains("import { ObjectSerializer }"));
    }

    private static String healthApi(String name, String spec) throws IOException {
        final Path out = Path.of("target", "node-object-serializer-import", name).toAbsolutePath();
        final Path file = Files.createTempFile("node-import", ".yaml");
        Files.writeString(file, spec, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, file.toString());
        return generatedFile(out, "src/api/health-api.ts");
    }

    private static final String HYPHENATED_MAPPING_SPEC =
            """
                                                          openapi: 3.0.3
                                                          info: {title: t, version: '1'}
                                                          paths: {}
                                                          components:
                                                            schemas:
                                                              Sink:
                                                                oneOf:
                                                                  - $ref: '#/components/schemas/AppPortalSink'
                                                                  - $ref: '#/components/schemas/EventCatalogSink'
                                                                discriminator:
                                                                  propertyName: type
                                                                  mapping:
                                                                    app-portal: AppPortalSink
                                                                    event-catalog: EventCatalogSink
                                                              AppPortalSink:
                                                                type: object
                                                                required: [type]
                                                                properties:
                                                                  type:
                                                                    type: string
                                                              EventCatalogSink:
                                                                type: object
                                                                required: [type]
                                                                properties:
                                                                  type:
                                                                    type: string
                                                          """;

    /** A mapping key with a hyphen is quoted, so the emitted object literal stays valid TypeScript. */
    @Test
    void aDiscriminatorMappingKeyWithAHyphenIsQuoted() throws IOException {
        final Path out = Path.of("target", "node-mapping-key-quoted").toAbsolutePath();
        final Path file = Files.createTempFile("node-mapping", ".yaml");
        Files.writeString(file, HYPHENATED_MAPPING_SPEC, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, file.toString());
        assertTrue(generatedFile(out, "src/models/sink.ts").contains("'app-portal': 'AppPortalSink'"));
    }

    /** A discriminator value that maps to a variant with no properties is listed, so it decodes. */
    @Test
    void aMappedValueOfAnEmptyVariantIsListedInTheMapping() throws IOException {
        final String spec =
                HYPHENATED_MAPPING_SPEC
                        .replace("AppPortalSink", "Keyed")
                        .replace("EventCatalogSink", "Bare")
                        .replace("app-portal", "keyed")
                        .replace("event-catalog", "bare")
                        .replace(
                                """
                             Bare:
                               type: object
                               required: [type]
                               properties:
                                 type:
                                   type: string
                         """,
                                "    Bare:\n      type: object\n      additionalProperties: false\n");
        final Path out = Files.createTempDirectory("node-empty-variant").toAbsolutePath();
        final Path file = Files.createTempFile("node-empty-variant", ".yaml");
        Files.writeString(file, spec, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, file.toString());
        final String model = generatedFile(out, "src/models/sink.ts");
        assertTrue(model.contains("'bare': 'object'"), model);
        assertTrue(model.contains("'keyed': 'Keyed'"), model);
    }

    /** A null default on a nullable uri property is the null literal, not the string "null". */
    @Test
    void aNullDefaultOnANullableUriIsTheNullLiteral() throws IOException {
        final String spec =
                """
                            openapi: 3.1.0
                            info: {title: t, version: '1'}
                            paths: {}
                            components:
                              schemas:
                                Settings:
                                  type: object
                                  properties:
                                    logo:
                                      type: [string, "null"]
                                      format: uri
                                      default: null
                            """;
        final Path out = Files.createTempDirectory("node-null-uri-default").toAbsolutePath();
        final Path file = Files.createTempFile("node-null-uri-default", ".yaml");
        Files.writeString(file, spec, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, file.toString());
        final String model = generatedFile(out, "src/models/settings.ts");
        assertTrue(model.contains("URI | null = null;"));
        assertFalse(model.contains("= \"null\";"));
    }

    /** A decimal, a single-precision float and a union default are each written once, from the descriptor. */
    @Test
    void numericAndUnionDefaultsAreWrittenOnceFromTheDescriptor() throws IOException {
        final String spec =
                """
                            openapi: 3.1.0
                            info: {title: t, version: '1'}
                            paths: {}
                            components:
                              schemas:
                                Settings:
                                  type: object
                                  properties:
                                    ratio: {type: number, default: 1.5}
                                    scale: {type: number, format: float, default: 0.25}
                                    measure:
                                      anyOf: [{type: string}, {type: integer}]
                                      default: 7
                                    object:
                                      type: string
                                      const: response.deleted
                                      default: response.deleted
                            """;
        final Path out = Files.createTempDirectory("node-numeric-defaults").toAbsolutePath();
        final Path file = Files.createTempFile("node-numeric-defaults", ".yaml");
        Files.writeString(file, spec, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, file.toString());
        final String model = generatedFile(out, "src/models/settings.ts");
        assertTrue(model.contains("Decimal = new Decimal('1.5');"));
        assertFalse(model.contains("new Decimal(new Decimal"));
        assertTrue(model.contains("scale?: number = 0.25;"));
        assertTrue(model.contains("= new SettingsMeasure(7);"));
        assertTrue(model.contains("SettingsObjectEnum.ResponseDeleted;"));
    }

    /** Reaches the protected multi-flow scheme specs and rendering of the generator. */
    private static final class MultiFlowRenderer extends BetterNodeCodegen {
        java.util.List<String> renderEachFlow(String schemeId, io.swagger.v3.oas.models.security.SecurityScheme scheme) {
            return buildSchemeAuthSpecs(schemeId, scheme).stream()
                    .map(this::renderSchemeAuthenticator)
                    .collect(java.util.stream.Collectors.toList());
        }
    }

    /* D190 - a flow after the first gets its own class, which renders the metadata URL too. */
    @Test
    void everyFlowAuthenticatorOfAMetadataSchemeRendersTheMetadataUrl(
            @TempDir final java.nio.file.Path dir) throws java.io.IOException {
        final String metadataUrl = "https://id.example.com/.well-known/oauth-authorization-server";
        final java.nio.file.Path spec = dir.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                "openapi: 3.2.0\n"
                        + "components:\n"
                        + "  securitySchemes:\n"
                        + "    machine:\n"
                        + "      type: oauth2\n"
                        + "      oauth2MetadataUrl: " + metadataUrl + "\n"
                        + "      flows:\n"
                        + "        clientCredentials:\n"
                        + "          tokenUrl: https://id.example.com/token\n"
                        + "          scopes:\n"
                        + "            read: Read\n"
                        + "        password:\n"
                        + "          tokenUrl: https://id.example.com/token\n"
                        + "          scopes:\n"
                        + "            read: Read\n");
        final MultiFlowRenderer codegen = new MultiFlowRenderer();
        codegen.setInputSpec(spec.toString());
        codegen.setOutputDir(dir.resolve("out").toString());
        codegen.additionalProperties().put("envVarPrefix", "acme");
        codegen.processOpts();
        final io.swagger.v3.oas.models.security.SecurityScheme machine =
                new io.swagger.v3.oas.models.security.SecurityScheme()
                        .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2)
                        .flows(
                                new io.swagger.v3.oas.models.security.OAuthFlows()
                                        .clientCredentials(metadataFlow())
                                        .password(metadataFlow()));
        codegen.processOpenAPI(
                new io.swagger.v3.oas.models.OpenAPI()
                        .info(new io.swagger.v3.oas.models.info.Info().title("Acme").version("1"))
                        .components(
                                new io.swagger.v3.oas.models.Components()
                                        .addSecuritySchemes("machine", machine)));
        final java.util.List<String> sources = codegen.renderEachFlow("machine", machine);
        assertEquals(2, sources.size());
        for (final String source : sources) {
            assertTrue(source.contains(metadataUrl), source);
        }
    }

    private static io.swagger.v3.oas.models.security.OAuthFlow metadataFlow() {
        return new io.swagger.v3.oas.models.security.OAuthFlow()
                .tokenUrl("https://id.example.com/token")
                .scopes(new io.swagger.v3.oas.models.security.Scopes().addString("read", "Read"));
    }

  @Test
  void aReferenceToAPrimitiveNamedSchemaNamesTheModelNotTheBrand() {
    final BetterNodeCodegen codegen = new BetterNodeCodegen();
    final io.swagger.v3.oas.models.media.Schema<?> reference =
        new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Email");

    assertEquals("ModelEmail", codegen.getSchemaType(reference));
  }

  @Test
  void anInlineEnumIsDeclaredByOnlyOneApiFileWhenAnOperationSitsUnderTwoTags() {
    final BetterNodeCodegen codegen = new BetterNodeCodegen();
    codegen.setOpenAPI(new io.swagger.v3.oas.models.OpenAPI());
    final CodegenOperation users = enumOperation();
    final CodegenOperation library = enumOperation();

    codegen.postProcessOperationsWithModels(apiFile("UsersApi", users), new ArrayList<>());
    codegen.postProcessOperationsWithModels(apiFile("LibraryApi", library), new ArrayList<>());

    assertEquals(true, declaresEnums(users));
    assertEquals(false, declaresEnums(library));
  }

    private static @Nullable Object declaresEnums(final CodegenOperation op) {
        final Map<?, ?> decorator = (Map<?, ?>) Objects.requireNonNull(op.vendorExtensions).get("op");
        return Objects.requireNonNull(decorator).get("declaresEnums");
    }

  /** An operation with one inline enum parameter, as the same operation carries it under each of its tags. */
  private static CodegenOperation enumOperation() {
    final CodegenParameter type = new CodegenParameter();
    type.isEnum = true;
    type.enumName = "TypeEnum";
    type.allowableValues = new HashMap<>(Map.of("values", new ArrayList<>(List.of("artist", "user"))));
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "check-current-user-follows";
    op.allParams = new ArrayList<>(List.of(type));
    op.vendorExtensions = new HashMap<>();
    return op;
  }

  private static org.openapitools.codegen.model.OperationsMap apiFile(
      String classname, CodegenOperation op) {
    final org.openapitools.codegen.model.OperationMap group =
        new org.openapitools.codegen.model.OperationMap();
    group.setClassname(classname);
    group.setOperation(new ArrayList<>(List.of(op)));
    final org.openapitools.codegen.model.OperationsMap objs =
        new org.openapitools.codegen.model.OperationsMap();
    objs.put("operations", group);
    return objs;
  }

  @Test
  void aWrappedBrandInAParameterTypeIsImported() {
    final CodegenParameter list = new CodegenParameter();
    list.dataType = "Array<UUID>";
    final CodegenParameter plain = new CodegenParameter();
    plain.dataType = "string";

    assertEquals(Set.of("UUID"), BetterNodeCodegen.brandsNamedBy(list));
    assertTrue(BetterNodeCodegen.brandsNamedBy(plain).isEmpty());
  }

  @Test
  @DisplayName("a property named constructor takes a suffix, because a class cannot declare it")
  void aPropertyNamedConstructorGetsASuffix() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("constructor", new io.swagger.v3.oas.models.media.StringSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterNodeCodegen().fromModel("CaseFields", schema);
    assertEquals("constructor2", model.vars.get(0).name);
    assertEquals("constructor", model.vars.get(0).baseName);
  }

  @Test
  @DisplayName("a property named like an Object.prototype method takes a suffix, so the class stays an Object")
  void aPropertyNamedLikeAnObjectPrototypeMethodGetsASuffix() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("toString", new io.swagger.v3.oas.models.media.BooleanSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterNodeCodegen().fromModel("CaseFields", schema);
    assertEquals("toString2", model.vars.get(0).name);
    assertEquals("toString", model.vars.get(0).baseName);
  }

  @Test
  @DisplayName("a property named like a method every model declares takes a suffix")
  void aPropertyNamedLikeAGeneratedModelMethodGetsASuffix() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("with", new io.swagger.v3.oas.models.media.IntegerSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterNodeCodegen().fromModel("CaseFields", schema);
    assertEquals("with2", model.vars.get(0).name);
    assertEquals("with", model.vars.get(0).baseName);
  }

  @Test
  @DisplayName("a model named Date or Map takes the model prefix, so the global Date and Map keep their meaning")
  void aModelNamedLikeAGlobalDateOrMapGetsThePrefix() {
    final BetterNodeCodegen codegen = new BetterNodeCodegen();
    assertEquals("ModelDate", codegen.toModelName("Date"));
    assertEquals("ModelMap", codegen.toModelName("Map"));
  }

  @Test
  @DisplayName("a reference to a model named Date names the prefixed class")
  void aReferenceToAModelNamedDateNamesThePrefixedClass() {
    final BetterNodeCodegen codegen = new BetterNodeCodegen();
    assertEquals(
        "ModelDate",
        codegen.getSchemaType(
            new io.swagger.v3.oas.models.media.Schema<Object>().$ref("#/components/schemas/Date")));
  }

  @Test
  @DisplayName("a date-time property stays the global Date when a model is named Date")
  void aDateTimePropertyStaysTheGlobalDate() {
    final io.swagger.v3.oas.models.media.ObjectSchema schema =
        new io.swagger.v3.oas.models.media.ObjectSchema();
    schema.addProperty("stamp", new io.swagger.v3.oas.models.media.DateTimeSchema());
    final org.openapitools.codegen.CodegenModel model =
        new BetterNodeCodegen().fromModel("Booking", schema);
    assertEquals("Date", model.vars.get(0).dataType);
  }

  @Test
  @DisplayName("a model named Object takes the model prefix, so the global Object stays usable")
  void aModelNamedLikeTheGlobalObjectGetsThePrefix() {
    final BetterNodeCodegen codegen = new BetterNodeCodegen();
    assertEquals("ModelObject", codegen.toModelName("Object"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

    /** An alias of a union has no constructor, so its default is the value itself. */
    @Test
    void aDefaultOfAnAliasUnionIsTheBareValue() throws IOException {
        final String spec =
                """
                            openapi: 3.1.0
                            info: {title: t, version: '1'}
                            paths: {}
                            components:
                              schemas:
                                Mixed:
                                  oneOf:
                                    - type: string
                                    - type: integer
                                Settings:
                                  type: object
                                  properties:
                                    value:
                                      allOf: [{$ref: '#/components/schemas/Mixed'}]
                                      default: plain
                            """;
        final Path out = Path.of("target", "node-alias-union-default").toAbsolutePath();
        final Path file = Files.createTempFile("node-alias-default", ".yaml");
        Files.writeString(file, spec, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, file.toString());
        assertFalse(generatedFile(out, "src/models/settings.ts").contains("new Mixed("));
    }

    private static final String PARCEL_SPEC =
            """
                                              openapi: 3.0.3
                                              info: {title: t, version: '1'}
                                              paths:
                                                /parcel:
                                                  get:
                                                    operationId: getParcel
                                                    responses:
                                                      '200':
                                                        description: ok
                                                        content: {application/json: {schema: {$ref: '#/components/schemas/Letter'}}}
                                                      '201':
                                                        description: made
                                                        content: {application/json: {schema: {$ref: '#/components/schemas/Packet'}}}
                                              components:
                                                schemas:
                                                  Parcel:
                                                    oneOf:
                                                      - $ref: '#/components/schemas/Letter'
                                                      - $ref: '#/components/schemas/Packet'
                                                  Letter:
                                                    type: object
                                                    required: [route]
                                                    properties:
                                                      route: {$ref: '#/components/schemas/Route'}
                                                  Packet:
                                                    type: object
                                                    required: [weight]
                                                    properties:
                                                      weight: {type: integer}
                                                  Route:
                                                    type: object
                                                    properties:
                                                      stop: {type: string}
                                              """;

    private static Path generateParcel(final String name) throws IOException {
        final Path out = Path.of("target", name).toAbsolutePath();
        final Path file = Files.createTempFile("node-parcel", ".yaml");
        Files.writeString(file, PARCEL_SPEC, StandardCharsets.UTF_8);
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, file.toString());
        return out;
    }

    @Test
    void theRuntimePropertyNamesAreTheDeclaredOnes(@TempDir final Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.1.0
                                info:
                                  title: Probe
                                  version: '1'
                                paths: {}
                                components:
                                  schemas:
                                    Holder:
                                      type: object
                                      properties:
                                        With:
                                          type: string
                                """,
                StandardCharsets.UTF_8);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, spec.toString());
        final String model = generatedFile(out, "src/models/holder.ts");

        assertFalse(model.contains("'with2'") || model.contains("'With2'"), model);
    }

    @Test
    void theWireNameMapKeysAnInheritedObjectByItsDeclaredName(@TempDir final Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
                                openapi: 3.1.0
                                info:
                                  title: Probe
                                  version: '1'
                                paths: {}
                                components:
                                  schemas:
                                    Base:
                                      type: object
                                      properties:
                                        object:
                                          type: string
                                    Stamped:
                                      allOf:
                                        - $ref: '#/components/schemas/Base'
                                        - type: object
                                          properties:
                                            id:
                                              type: string
                                """,
                StandardCharsets.UTF_8);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("node-plus", Map.of("skipFormatter", "true"), out, spec.toString());
        final String model = generatedFile(out, "src/models/stamped.ts");

        final java.util.regex.Matcher declared = java.util.regex.Pattern
                .compile("@Expose\\(\\{ name: 'object' \\}\\)\\s+readonly (\\w+)").matcher(model);
        assertTrue(declared.find(), model);
        // Whatever the property is called, the wire name map keys it by that name.
        assertTrue(model.contains("'" + declared.group(1) + "': 'object'"), model);
    }

    @Test
    void aOneOfUnionImportsItsVariantsAndNotTheirPropertyTypes() throws IOException {
        final String union = generatedFile(generateParcel("node-union-imports"), "src/models/parcel.ts");

        assertTrue(union.contains("import { Letter }") && union.contains("import { Packet }"));
        assertFalse(union.contains("import { Route }"));
    }

    @Test
    void aSuccessResponseOfAUnionClassIsBuiltThroughTheClass() throws IOException {
        final Path out = generateParcel("node-union-response");
        final String api = Files.readString(out.resolve("src/api/default-api.ts"), StandardCharsets.UTF_8);

        assertTrue(api.contains("new GetParcelResponse(ObjectSerializer.deserialize(json, Letter)!)"));
    }

  @Test
  void anApiFileImportsTemporalOnlyForTheTypesItsSignaturesPrint() {
    final org.openapitools.codegen.CodegenOperation returns = new org.openapitools.codegen.CodegenOperation();
    returns.returnType = "Temporal.Duration";
    final org.openapitools.codegen.CodegenOperation positional = new org.openapitools.codegen.CodegenOperation();
    final org.openapitools.codegen.CodegenParameter body = new org.openapitools.codegen.CodegenParameter();
    body.dataType = "Temporal.PlainTime";
    body.isBodyParam = true;
    positional.allParams.add(body);
    final org.openapitools.codegen.CodegenOperation inOptions = new org.openapitools.codegen.CodegenOperation();
    final org.openapitools.codegen.CodegenParameter query = new org.openapitools.codegen.CodegenParameter();
    query.dataType = "Temporal.PlainDate";
    query.isQueryParam = true;
    inOptions.allParams.add(query);

    assertTrue(BetterNodeCodegen.namesTemporal(java.util.List.of(returns)));
    assertTrue(BetterNodeCodegen.namesTemporal(java.util.List.of(positional)));
    assertFalse(BetterNodeCodegen.namesTemporal(java.util.List.of(inOptions)));
  }

    /** The default of an array of an inline enum names the enum as the model declares it. */
    @Test
    void anInlineEnumArrayDefaultNamesTheDeclaredEnum(@TempDir Path tmp) throws IOException {
        final String text = ProbeGenerator.generateInlineEnumDefault("node-plus", tmp);

        org.junit.jupiter.api.Assertions.assertTrue(text.contains("SubmitTicketReplyChannelsEnum.Audio"), text);
        org.junit.jupiter.api.Assertions.assertFalse(text.contains("Reply_channelsEnum"), text);
    }

    @Test
    void anOrderedBodyIsBuiltFromItsPositionalTable() {
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "parts";
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL, true);
        body.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.POSITIONAL_ITEM,
                Map.of("contentType", "image/png", "headers", List.of(Map.of("name", "X-A", "value", "b"))));

        assertEquals("ValueSerializer.orderedParts(parts, [], { contentType: 'image/png', headers: [['X-A', 'b']] })",
                BetterNodeCodegen.orderedBodyArgument(body));
    }

    @Test
    void aPlainBodyIsPassedByItsName() {
        final CodegenParameter body = new CodegenParameter();
        body.paramName = "pet";

        assertEquals("pet", BetterNodeCodegen.orderedBodyArgument(body));
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a nested encoding is built from its named properties (#69)")
    void aNestedEncodingIsBuiltAsItsCall() {
        java.util.Map<String, Object> named = java.util.Map.of("b",
                java.util.Map.of("contentType", "text/plain", "headers", java.util.List.of()));
        assertEquals("ValueSerializer.nestedEncoding({ 'b': { contentType: 'text/plain', headers: [] } }, [], null)",
                BetterNodeCodegen.nestedExpression(java.util.Map.of("named", named)));
    }

    @Test
    @DisplayName("a per-schema error passes its status to the parent only when the parent is a family")
    void anErrorSchemaPassesItsStatusOnlyToAFamilyParent() {
        final Map<String, Object> family = new HashMap<>();
        family.put("familyParents", List.of(true));
        new BetterNodeCodegen().decorateErrorSchemaContext(family);
        assertEquals("statusCode, ", family.get("superStatusArgument"));
        final Map<String, Object> plain = new HashMap<>();
        plain.put("familyParents", List.of());
        new BetterNodeCodegen().decorateErrorSchemaContext(plain);
        assertEquals("", plain.get("superStatusArgument"));
        final Map<String, Object> bare = new HashMap<>();
        new BetterNodeCodegen().decorateErrorSchemaContext(bare);
        assertEquals("", bare.get("superStatusArgument"));
    }

  @Test
  void theManifestDescriptionIsEscapedOnceForItsFormat() {
    assertEquals(
        "a \\\"b\\\" c's */ d ]]> $e #{f} \\\\g",
        new BetterNodeCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
  }
}

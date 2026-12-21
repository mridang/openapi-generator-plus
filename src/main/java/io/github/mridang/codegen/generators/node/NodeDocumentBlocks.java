package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

/**
 * The values and lists the logicless templates of the readme, the skill file and the round-trip
 * test read.
 */
final class NodeDocumentBlocks {

    private final DocText doc;

    /**
     * @param doc the doc comment rules of the language
     */
    NodeDocumentBlocks(DocText doc) {
        this.doc = doc;
    }

    /**
     * The scopes cell of an operation row in the README: the scope summary, or none when the operation
     * needs no scope.
     *
     * @param scoped whether the operation has a scope summary
     * @param summary the scope summary, or empty
     * @return the cell text
     */
    static String scopeCell(boolean scoped, String summary) {
        return scoped ? summary : "none";
    }

    private static boolean on(@Nullable Object value) {
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return OptionalBlock.isSet(value);
    }

    private static List<Boolean> when(@Nullable Object value) {
        return OptionalBlock.when(on(value));
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static String text(@Nullable Object value) {
        return NodeTemplateBlocks.string(value);
    }

    private static List<String> line(@Nullable Object value) {
        return NodeTemplateBlocks.text(value, UnaryOperator.identity());
    }

    private static Map<?, ?> decorators(CodegenOperation op) {
        final Object found = op.vendorExtensions.get("op");
        return found instanceof Map ? (Map<?, ?>) found : Map.of();
    }

    /**
     * Puts the lists of the readme, the skill file and the round-trip test on the shared data.
     *
     * @param data the template data, after the shared decisions were made
     */
    void apply(Map<String, Object> data) {
        information(data);
        security(data);
        examples(data);
        operations(data);
        roundTrip(data);
    }

    /** Puts the lists of the API information and of the package section. */
    void information(Map<String, Object> data) {
        final Map<String, Object> info = new HashMap<>();
        info.put("summaryLines", line(data.get("appSummary")));
        info.put("contactNameLines", line(data.get("infoContactName")));
        info.put("contactEmailLines", line(data.get("infoContactEmail")));
        info.put("contactUrlLines", line(data.get("infoContactUrl")));
        info.put("licenses", on(data.get("licenseName")) ? List.of(Map.of(
                "name", text(data.get("licenseName")), "urls", line(data.get("licenseUrl")))) : List.of());
        info.put("termsLines", line(data.get("infoTermsOfService")));
        data.put("infoBlocks", on(data.get("hasInfoBlock")) ? List.of(info) : List.of());
        for (final String key : List.of("authors", "homepageUrl", "repositoryUrl", "documentationUrl",
                "issueTrackerUrl")) {
            data.put(key + "Lines", line(data.get(key)));
        }
    }

    /** Puts the lists of the authentication sections. */
    void security(Map<String, Object> data) {
        data.put("schemeDescriptionBlocks", when(data.get("hasSecuritySchemeDescriptions")));
        final List<Map<String, Object>> descriptions = new ArrayList<>();
        for (final Object entry : list(data.get("securitySchemeDescriptions"))) {
            final Map<?, ?> scheme = (Map<?, ?>) entry;
            descriptions.add(Map.of("schemeId", text(scheme.get("schemeId")),
                    "descriptionLine", doc.singleLine(text(scheme.get("description")))));
        }
        data.put("schemeDescriptionLines", descriptions);
        final List<Map<String, Object>> environment = new ArrayList<>();
        for (final Object entry : list(data.get("perSchemeAuthEntries"))) {
            final Map<?, ?> scheme = (Map<?, ?>) entry;
            if (on(scheme.get("envVarsText"))) {
                environment.add(Map.of("className", text(scheme.get("className")),
                        "envVarsText", text(scheme.get("envVarsText"))));
            }
        }
        data.put("schemeEnvironmentLines", environment);
        data.put("clientSchemeBlocks", when(data.get("hasClientSchemes")));
        final List<Object> names = new ArrayList<>();
        for (final Object scheme : list(data.get("clientSchemes"))) {
            names.add(text(((Map<?, ?>) scheme).get("paramName")));
        }
        data.put("clientSchemeItems", NodeOperationBlocks.separated(names, ","));
        data.put("bearerDocBlocks", when(data.get("hasBearerAuth")));
        data.put("anyOAuth2Blocks", when(data.get("hasAnyOAuth2")));
        data.put("serverDocBlocks", when(data.get("hasServers")));
    }

    /** Puts the operations the examples of the readme and of the skill file call. */
    void examples(Map<String, Object> data) {
        data.put("requestExamples", example(data, "hasExampleOperation", "exampleOperation",
                "exampleOperationGroup", null));
        data.put("binaryStreamExamples", example(data, "hasBinaryStreamOperation", "binaryStreamOperation",
                "binaryStreamGroup", null));
        data.put("jsonLinesExamples", example(data, "hasJsonLinesStreamOperation", "jsonLinesStreamOperation",
                "jsonLinesStreamGroup", "streamMethodName"));
        data.put("sseExamples", example(data, "hasSseStreamOperation", "sseStreamOperation",
                "sseStreamGroup", "streamMethodName"));
        data.put("pagedSectionBlocks", when(data.get("hasPagedOperation")));
        data.put("pagedExamples", example(data, "hasPagedOperation", "pagedOperation", "pagedGroup",
                "pagesMethodName"));
        final List<?> models = list(data.get("models"));
        final List<Map<String, Object>> first = new ArrayList<>();
        if (!models.isEmpty()) {
            final Object model = ((Map<?, ?>) models.get(0)).get("model");
            if (model instanceof CodegenModel) {
                first.add(Map.of("classname", text(((CodegenModel) model).classname)));
            }
        }
        data.put("firstModels", first);
    }

    private List<Map<String, Object>> example(Map<String, Object> data, String flag, String operationKey,
            String groupKey, @Nullable String methodKey) {
        final Object found = data.get(operationKey);
        if (!on(data.get(flag)) || !(found instanceof CodegenOperation)) {
            return List.of();
        }
        final CodegenOperation op = (CodegenOperation) found;
        final Object group = data.get(groupKey);
        final Map<?, ?> decided = decorators(op);
        final int fields = list(decided.get("requestWrapperFields")).size();
        return List.of(Map.of(
                "clientPropertyName", group instanceof Map ? text(((Map<?, ?>) group).get("clientPropertyName")) : "",
                "nickname", text(op.nickname),
                "methodName", methodKey == null ? text(op.nickname) : text(decided.get(methodKey)),
                "leadingArguments", Collections.nCopies(Math.max(fields - 1, 0), "undefined")));
    }

    /** Puts the scope cell of every operation and the first operation of the first API group. */
    void operations(Map<String, Object> data) {
        final Object info = data.get("apiInfo");
        final List<?> apis = info instanceof Map ? list(((Map<?, ?>) info).get("apis")) : List.of();
        final List<Map<String, Object>> first = new ArrayList<>();
        for (final Object entry : apis) {
            final Object operations = ((Map<?, ?>) entry).get("operations");
            if (!(operations instanceof Map)) {
                continue;
            }
            final Map<?, ?> group = (Map<?, ?>) operations;
            final List<?> declared = list(group.get("operation"));
            for (final Object operation : declared) {
                final CodegenOperation op = (CodegenOperation) operation;
                final Map<?, ?> decided = decorators(op);
                final boolean scoped = on(decided.get("hasScopeSummary"));
                op.vendorExtensions.put("nodeScopeCell", scopeCell(scoped, text(decided.get("scopeSummary"))));
            }
            if (entry == apis.get(0) && !declared.isEmpty()) {
                first.add(firstCall((CodegenOperation) declared.get(0), text(group.get("clientPropertyName"))));
            }
        }
        data.put("firstCalls", first);
    }

    private static Map<String, Object> firstCall(CodegenOperation op, String clientPropertyName) {
        final Map<String, Object> call = new HashMap<>();
        call.put("nickname", text(op.nickname));
        call.put("clientPropertyName", clientPropertyName);
        final List<Map<String, Object>> parameters = new ArrayList<>();
        final List<Object> arguments = new ArrayList<>();
        for (final CodegenParameter parameter : op.pathParams) {
            parameters.add(Map.of("paramName", text(parameter.paramName), "dataType", text(parameter.dataType)));
            arguments.add(text(parameter.paramName));
        }
        final CodegenParameter body = op.bodyParam;
        if (body != null) {
            parameters.add(Map.of("paramName", text(body.paramName), "dataType", text(body.dataType)));
            arguments.add(text(body.paramName));
        }
        call.put("parameters", parameters);
        call.put("arguments", NodeOperationBlocks.separated(arguments, ", "));
        call.put("modelImports", OptionalBlock.of(body != null && body.isModel ? text(body.dataType) : null));
        return call;
    }

    /** Puts the decoder of every model the round-trip test draws values for. */
    void roundTrip(Map<String, Object> data) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object entry : list(data.get("roundTripModels"))) {
            final Map<?, ?> row = (Map<?, ?>) entry;
            final CodegenModel model = row.get("model") instanceof CodegenModel ? (CodegenModel) row.get("model") : null;
            final DecidedModel decided = model != null && model.vendorExtensions.get("decided") instanceof DecidedModel
                    ? (DecidedModel) model.vendorExtensions.get("decided") : null;
            final boolean object = on(row.get("isObject"))
                    && !(model != null && on(model.vendorExtensions.get("isTuple")));
            final boolean alias = object && decided != null && decided.aliasUnion();
            final boolean union = on(row.get("isUnion"));
            final boolean oneOf = union && !on(row.get("hasDiscriminator")) && on(row.get("isOneOf"));
            final List<Map<String, Object>> variants = new ArrayList<>();
            if (alias && decided != null) {
                for (final DecidedModel.Variant variant : decided.variants()) {
                    variants.add(variant(variant.hasClass() ? variant.typeText() : null));
                }
            }
            if (oneOf && model != null && model.getComposedSchemas() != null) {
                for (final CodegenProperty member : model.getComposedSchemas().getOneOf()) {
                    variants.add(variant(member.isModel ? member.complexType : null));
                }
            }
            rows.add(Map.of("classname", text(row.get("classname")),
                    "enumBlocks", when(row.get("isEnum")),
                    "classBlocks", OptionalBlock.when((object && !alias) || (union && !oneOf)),
                    "firstOfBlocks", alias || oneOf ? List.of(Map.of("variants", variants)) : List.of()));
        }
        data.put("roundTripRows", rows);
    }

    private static Map<String, Object> variant(@Nullable String type) {
        return Map.of("classTypes", OptionalBlock.of(type), "plainBlocks", OptionalBlock.when(type == null));
    }
}

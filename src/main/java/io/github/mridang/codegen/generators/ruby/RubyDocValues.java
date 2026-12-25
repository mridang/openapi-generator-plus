package io.github.mridang.codegen.generators.ruby;

import static io.github.mridang.codegen.generators.ruby.RubyClientValues.list;
import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * The values the logicless Ruby README, skills document and the tests that check them read. Every
 * decision of those templates is made here.
 */
final class RubyDocValues {

    private final DocText doc;
    private final Map<String, Object> data;
    private final Function<String, Object> read;

    RubyDocValues(final DocText doc, final Map<String, Object> data, final Function<String, Object> read) {
        this.doc = doc;
        this.data = data;
        this.read = read;
    }

    /** Adds the values of all the templates this class serves to the data. */
    void put() {
        putInfo();
        putFlags();
        putSchemes();
        putOperations();
        putExamples();
        putModelExample();
    }

    private static List<Boolean> when(final boolean printed) {
        return OptionalBlock.when(printed);
    }

    private static String text(@Nullable final Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private void flag(final String key, final String property) {
        data.put(key, when(isSet(read.apply(property))));
    }

    private void value(final String key, final String property) {
        final Object value = read.apply(property);
        data.put(key, OptionalBlock.of(isSet(value) ? value : null));
    }

    private void putInfo() {
        flag("rubyInfoBlocks", "hasInfoBlock");
        value("rubySummaries", "appSummary");
        value("rubyContactNames", "infoContactName");
        value("rubyContactEmails", "infoContactEmail");
        value("rubyContactUrls", "infoContactUrl");
        value("rubyTerms", "infoTermsOfService");
        final Object license = read.apply("licenseName");
        final Object address = read.apply("licenseUrl");
        data.put("rubyLicenseLines", OptionalBlock.of(isSet(license)
                ? Map.of("name", license, "urls", OptionalBlock.of(isSet(address) ? address : null))
                : null));
        value("rubyRepositoryLinks", "repositoryUrl");
        value("rubyHomepageLinks", "homepageUrl");
        value("rubyDocumentationLinks", "documentationUrl");
        value("rubyIssueLinks", "issueTrackerUrl");
    }

    private void putFlags() {
        flag("rubySchemeDescriptionBlocks", "hasSecuritySchemeDescriptions");
        flag("rubyEnvVarBlocks", "hasSecuritySchemeEnvVars");
        flag("rubyServerBlocks", "hasServers");
        flag("rubyByteExampleBlocks", "hasByteExample");
        flag("rubyExampleFileBlocks", "generateExamples");
    }

    private void putSchemes() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object entry : list(read.apply("securitySchemeDescriptions"))) {
            final Map<?, ?> scheme = (Map<?, ?>) entry;
            rows.add(Map.of("schemeId", text(scheme.get("schemeId")),
                    "line", doc.singleLine(text(scheme.get("description")))));
        }
        data.put("rubySchemeDescriptions", rows);
        final List<?> schemes = list(read.apply("clientSchemes"));
        data.put("rubyFirstSchemes", schemes.isEmpty() ? List.of() : List.of(schemes.getFirst()));
    }

    private static Object member(@Nullable final Object holder, final String key) {
        final Object found = holder instanceof Map ? ((Map<?, ?>) holder).get(key) : null;
        return found == null ? "" : found;
    }

    private void putOperations() {
        final List<Map<String, Object>> scopes = new ArrayList<>();
        final List<Map<String, Object>> groups = new ArrayList<>();
        final List<Map<String, Object>> serverTypes = new ArrayList<>();
        List<Map<String, Object>> firstOperations = List.of();
        final List<?> apis = list(member(read.apply("apiInfo"), "apis"));
        for (int i = 0; i < apis.size(); i++) {
            final Map<?, ?> api = (Map<?, ?>) apis.get(i);
            final Object operations = api.get("operations");
            if (!(operations instanceof Map)) {
                continue;
            }
            final Map<?, ?> group = (Map<?, ?>) operations;
            final List<Map<String, Object>> members = new ArrayList<>();
            for (final Object entry : list(group.get("operation"))) {
                final CodegenOperation operation = (CodegenOperation) entry;
                scopes.add(scopeRow(operation));
                members.add(memberRow(operation));
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("classname", text(group.get("classname")));
            row.put("apiInterfaceName", text(group.get("apiInterfaceName")));
            row.put("classFilename", text(api.get("classFilename")));
            row.put("clientPropertyName", text(group.get("clientPropertyName")));
            row.put("members", members);
            groups.add(row);
            final Object definitions = group.get("serverTypeDefs") == null
                    ? api.get("serverTypeDefs")
                    : group.get("serverTypeDefs");
            serverTypes.addAll(serverTypeNames(list(definitions)));
            final List<?> first = list(group.get("operation"));
            if (i == 0 && !first.isEmpty()) {
                firstOperations = List.of(firstOperation((CodegenOperation) first.getFirst(),
                        text(group.get("clientPropertyName"))));
            }
        }
        data.put("rubyScopeRows", scopes);
        data.put("rubyGroups", groups);
        data.put("rubyFirstGroups", !groups.isEmpty() && !apis.isEmpty() ? List.of(groups.getFirst()) : List.of());
        data.put("rubyInlineServerTypes", serverTypes);
        data.put("rubyFirstOperations", firstOperations);
    }

    static Map<String, Object> scopeRow(final CodegenOperation operation) {
        final Object call = operation.vendorExtensions.get("decided");
        final boolean scoped = call instanceof DecidedOperationView decidedOperationView && OptionalBlock.isSet(decidedOperationView.callScopeSummary());
        return Map.of("operationId", text(operation.operationId), "httpMethod", text(operation.httpMethod),
                "path", text(operation.path),
                "scopeText", scoped ? text(member(operation.vendorExtensions.get("op"), "scopeSummary")) : "none");
    }

    static Map<String, Object> memberRow(final CodegenOperation operation) {
        final Object call = operation.vendorExtensions.get("decided");
        final boolean stream = call instanceof DecidedOperationView decidedOperationView && decidedOperationView.callStreamOnly();
        final Object name = stream
                ? member(operation.vendorExtensions.get("op"), "streamMethodName")
                : text(operation.operationId);
        return Map.of("streams", OptionalBlock.of(stream ? name : null),
                "calls", OptionalBlock.of(stream ? null : name),
                "httpInfoCalls", OptionalBlock.of(stream ? null : member(operation.vendorExtensions.get("op"), "httpInfoName")));
    }

    static Map<String, Object> firstOperation(final CodegenOperation operation, final String property) {
        final List<String> names = new ArrayList<>();
        for (final CodegenParameter parameter : operation.pathParams) {
            names.add(parameter.paramName);
        }
        if (operation.bodyParam != null) {
            names.add(operation.bodyParam.paramName);
        }
        return Map.of("operationId", text(operation.operationId), "clientPropertyName", property,
                "params", named(names));
    }

    private static List<Map<String, Object>> named(final List<?> names) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            rows.add(Map.of("paramName", text(names.get(i)), "lead", i == 0 ? "" : ", "));
        }
        return rows;
    }

    static List<Map<String, Object>> serverTypeNames(final List<?> definitions) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object entry : definitions) {
            final Map<?, ?> definition = (Map<?, ?>) entry;
            final String name = text(definition.get("serverTypeName"));
            rows.add(Map.of("name", name, "suffix", ""));
            final List<?> variants = list(definition.get("variants"));
            for (final Object variant : variants) {
                for (final Object variable : list(((Map<?, ?>) variant).get("serverVariables"))) {
                    final Map<?, ?> values = (Map<?, ?>) variable;
                    if (isSet(values.get("hasEnumValues"))) {
                        rows.add(Map.of("name", name, "suffix", text(values.get("enumTypeName"))));
                    }
                }
            }
            for (final Object variant : variants) {
                rows.add(Map.of("name", name, "suffix", text(((Map<?, ?>) variant).get("variantName"))));
            }
        }
        return rows;
    }

    private void putExamples() {
        data.put("rubyBinaryExamples", example("hasBinaryStreamOperation", "binaryStream"));
        data.put("rubyJsonLinesExamples", example("hasJsonLinesStreamOperation", "jsonLinesStream"));
        data.put("rubySseExamples", example("hasSseStreamOperation", "sseStream"));
        data.put("rubyPagedExamples", example("hasPagedOperation", "paged"));
        data.put("rubyCallExamples", example("hasExampleOperation", "example"));
    }

    /**
     * The code example that shows one kind of operation: no rows when the API has none, else one
     * row whose {@code operations} hold the operation to show.
     */
    private List<Map<String, Object>> example(final String present, final String kind) {
        if (!isSet(read.apply(present))) {
            return List.of();
        }
        final boolean main = "example".equals(kind);
        final Object operation = read.apply(main ? "exampleOperation" : kind + "Operation");
        final Object group = read.apply(main ? "exampleOperationGroup" : kind + "Group");
        if (!isSet(operation)) {
            return List.of(Map.of("operations", List.of()));
        }
        return List.of(Map.of("operations", List.of(exampleRow(operation, group))));
    }

    static Map<String, Object> exampleRow(final Object operation, @Nullable final Object group) {
        final Map<?, ?> extensions;
        final String operationId;
        if (operation instanceof CodegenOperation codegenOperation) {
            extensions = codegenOperation.vendorExtensions;
            operationId = text(codegenOperation.operationId);
        } else {
            extensions = (Map<?, ?>) member(operation, "vendorExtensions");
            operationId = text(member(operation, "operationId"));
        }
        final List<Object> names = new ArrayList<>();
        final Object call = extensions.get("decided");
        if (call instanceof DecidedOperationView decidedOperationView) {
            for (final DecidedOperationView.Argument argument : decidedOperationView.callSignatureNoServer()) {
                names.add(argument.get("paramName"));
            }
        }
        final Object decorators = extensions.get("op");
        return Map.of("operationId", operationId,
                "clientPropertyName", text(member(group, "clientPropertyName")),
                "params", named(names),
                "streamMethodName", text(member(decorators, "streamMethodName")),
                "pagesMethodName", text(member(decorators, "pagesMethodName")),
                "optionsClassName", text(member(decorators, "optionsClassName")));
    }

    private void putModelExample() {
        List<String> names = List.of();
        final List<?> models = list(read.apply("models"));
        if (!models.isEmpty()) {
            final Object model = member(models.getFirst(), "model");
            if (model instanceof CodegenModel first) {
                if (!first.isEnum && !first.vars.isEmpty()) {
                    names = List.of(text(first.vars.getFirst().name));
                }
            }
        }
        data.put("rubyModelExampleFields", names);
    }
}

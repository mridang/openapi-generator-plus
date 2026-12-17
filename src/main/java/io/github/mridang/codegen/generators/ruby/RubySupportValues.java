package io.github.mridang.codegen.generators.ruby;

import static io.github.mridang.codegen.generators.ruby.RubyClientValues.list;
import static io.github.mridang.codegen.generators.ruby.RubyClientValues.truthy;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * The values the logicless Ruby templates of the gem, its client class, its servers, its
 * constraint validator and its signature file read. Every decision of those templates is made
 * here.
 */
final class RubySupportValues {

    private static final List<String> CHECK_KINDS = List.of("MinLength", "MaxLength", "Pattern", "Minimum", "Maximum",
            "ExclusiveMinimum", "ExclusiveMaximum", "MultipleOf", "MinItems", "MaxItems", "MinProperties",
            "MaxProperties");

    private final DocText doc;
    private final Map<String, Object> data;
    private final Function<String, Object> read;

    RubySupportValues(final DocText doc, final Map<String, Object> data, final Function<String, Object> read) {
        this.doc = doc;
        this.data = data;
        this.read = read;
    }

    /** Adds the values of all the templates this class serves to the data. */
    void put() {
        putGemspec();
        putGem();
        putServers();
        putClient();
        putConstraints();
    }

    private static List<Boolean> when(final boolean printed) {
        return OptionalBlock.when(printed);
    }

    private static String text(@Nullable final Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String quoted(@Nullable final Object value) {
        return BetterRubyCodegen.escapeSingleQuoted(text(value));
    }

    private static String separator(final int index, final int size, final String between) {
        return index == size - 1 ? "" : between;
    }

    private void flag(final String key, final String property) {
        data.put(key, when(truthy(read.apply(property))));
    }

    private void value(final String key, final String property) {
        final Object value = read.apply(property);
        data.put(key, OptionalBlock.of(truthy(value) ? value : null));
    }

    private void putGemspec() {
        final List<?> authors = list(read.apply("authorList"));
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < authors.size(); i++) {
            final Object author = authors.get(i);
            final Object name = author instanceof Map ? ((Map<?, ?>) author).get("name") : author;
            rows.add(Map.of("name", text(name), "separator", separator(i, authors.size(), ", ")));
        }
        final boolean listed = truthy(read.apply("hasAuthorList"));
        data.put("rubyAuthorBlocks", when(listed));
        data.put("rubyAuthors", rows);
        final Object contact = read.apply("infoContactName");
        data.put("rubyFallbackAuthors",
                OptionalBlock.of(listed ? null : text(truthy(contact) ? contact : read.apply("appNameBase"))));
        value("rubyEmails", "infoContactEmail");
        final Object description = read.apply("appDescription");
        data.put("rubyQuotedDescriptions", OptionalBlock.of(truthy(description) ? quoted(description) : null));
        data.put("rubyStockDescriptions", when(!truthy(description)));
        final boolean spdx = truthy(read.apply("licenseIsSpdx"));
        data.put("rubyLicenses", OptionalBlock.of(spdx ? text(read.apply("licenseId")) : null));
        data.put("rubyNonstandardLicenses", when(!spdx));
        url("rubyHomepages", "homepageUrl");
        url("rubyRepositories", "repositoryUrl");
        url("rubyDocumentations", "documentationUrl");
        url("rubyIssueTrackers", "issueTrackerUrl");
    }

    private void url(final String key, final String property) {
        data.put(key, OptionalBlock.of(truthy(read.apply(property)) ? text(read.apply(property + "Literal")) : null));
    }

    private void putGem() {
        flag("rubyBasicBlocks", "hasBasicAuth");
        flag("rubyApiKeyBlocks", "hasApiKeyAuth");
        flag("rubyAnyOAuthBlocks", "hasAnyOAuth2");
        flag("rubyClientCredentialBlocks", "hasOAuth2ClientCredentials");
        flag("rubyPasswordBlocks", "hasOAuth2Password");
        data.put("rubyPasswordOnlyBlocks", when(truthy(read.apply("hasOAuth2Password"))
                && !truthy(read.apply("hasOAuth2ClientCredentials"))));
        flag("rubyAuthorizationCodeBlocks", "hasOAuth2AuthorizationCode");
        flag("rubyImplicitBlocks", "hasOAuth2Implicit");
        flag("rubyDeviceAuthBlocks", "hasOAuth2DeviceAuthorization");
        flag("rubyOpenIdBlocks", "hasOpenIdConnect");
        flag("rubyOptionRequireBlocks", "hasAnyOptionsClasses");
        flag("rubyBrandedRootBlocks", "brandedErrorRoot");
        final List<String> tuples = new ArrayList<>();
        final List<String> plain = new ArrayList<>();
        for (final Object entry : list(read.apply("models"))) {
            final Object model = entry instanceof Map ? ((Map<?, ?>) entry).get("model") : null;
            if (model instanceof CodegenModel) {
                final CodegenModel codegen = (CodegenModel) model;
                final Object decided = codegen.vendorExtensions.get("decided");
                final boolean tuple = decided instanceof DecidedModel && ((DecidedModel) decided).positional();
                (tuple ? tuples : plain).add(text(codegen.classFilename));
            }
        }
        data.put("rubyTupleModelFiles", tuples);
        data.put("rubyModelFiles", plain);
        final List<Map<String, Object>> apis = new ArrayList<>();
        final List<String> files = new ArrayList<>();
        final Object info = read.apply("apiInfo");
        for (final Object entry : info instanceof Map ? list(((Map<?, ?>) info).get("apis")) : List.of()) {
            final Map<?, ?> api = (Map<?, ?>) entry;
            files.add(text(api.get("classFilename")));
            final Object operations = api.get("operations");
            if (operations instanceof Map) {
                final Map<?, ?> group = (Map<?, ?>) operations;
                apis.add(Map.of("classname", text(group.get("classname")),
                        "clientPropertyName", text(group.get("clientPropertyName"))));
            }
        }
        data.put("rubyApiFiles", files);
        data.put("rubyApis", apis);
    }

    private void putServers() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<?> servers = list(read.apply("serverConfigs"));
        for (int i = 0; i < servers.size(); i++) {
            final Map<?, ?> server = (Map<?, ?>) servers.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("index", text(server.get("serverIndex")));
            row.put("url", text(server.get("serverUrl")));
            row.put("quotedUrl", quoted(server.get("serverUrl")));
            putDescription(row, server.get("serverDescription"));
            final Object description = server.get("serverDescription");
            row.put("docLines", OptionalBlock.of(truthy(description) ? doc.line(text(description)) : null));
            final Object name = server.get("serverName");
            row.put("names", OptionalBlock.of(truthy(name) ? quoted(name) : null));
            row.put("unnamed", when(!truthy(name)));
            final boolean variable = truthy(server.get("hasVariables"));
            row.put("noVariables", when(!variable));
            row.put("variableBlocks", OptionalBlock.of(variable ? variables(list(server.get("serverVariables"))) : null));
            row.put("separator", separator(i, servers.size(), ","));
            rows.add(row);
        }
        data.put("rubyServers", rows);
    }

    private static void putDescription(final Map<String, Object> row, @Nullable final Object description) {
        row.put("descriptions", OptionalBlock.of(truthy(description) ? quoted(description) : null));
        row.put("undescribed", when(!truthy(description)));
    }

    private static Map<String, Object> variables(final List<?> variables) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < variables.size(); i++) {
            final Map<?, ?> variable = (Map<?, ?>) variables.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("name", quoted(variable.get("varName")));
            row.put("defaultValue", quoted(variable.get("varDefault")));
            putDescription(row, variable.get("varDescription"));
            final boolean enumerated = truthy(variable.get("hasEnumValues"));
            final List<?> declared = list(variable.get("varEnumValues"));
            final List<Map<String, Object>> words = new ArrayList<>();
            for (int j = 0; j < declared.size(); j++) {
                words.add(Map.of("word", text(declared.get(j)), "gap", separator(j, declared.size(), " ")));
            }
            row.put("enumBlocks", OptionalBlock.of(enumerated ? Map.of("words", words) : null));
            row.put("noEnums", when(!enumerated));
            row.put("separator", separator(i, variables.size(), ","));
            rows.add(row);
        }
        return Map.of("variables", rows);
    }

    private void putClient() {
        final boolean schemes = truthy(read.apply("hasClientSchemes"));
        data.put("rubySchemeClientBlocks", when(schemes));
        data.put("rubyPlainClientBlocks", when(!schemes));
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<?> entries = list(read.apply("clientSchemes"));
        for (int i = 0; i < entries.size(); i++) {
            final Map<?, ?> scheme = (Map<?, ?>) entries.get(i);
            rows.add(Map.of("argName", text(scheme.get("argName")),
                    "idLine", doc.line(text(scheme.get("schemeId"))),
                    "quotedId", quoted(scheme.get("schemeId")),
                    "separator", separator(i, entries.size(), ", ")));
        }
        data.put("rubyClientSchemes", rows);
    }

    @SuppressWarnings("unchecked")
    private void putConstraints() {
        final boolean constrained = truthy(read.apply("hasConstraintModels"));
        data.put("rubyConstraintBlocks", when(constrained));
        data.put("rubyNoConstraintBlocks", when(!constrained));
        for (final Object model : list(read.apply("constraintModels"))) {
            for (final Object entry : list(((CodegenModel) model).vendorExtensions.get("constraintProps"))) {
                final Map<String, Object> property = (Map<String, Object>) entry;
                property.put("rubyNestedBlocks", when(truthy(property.get("hasNestedModel"))));
                property.put("rubyNestedItemsBlocks", when(truthy(property.get("hasNestedItemsModel"))));
                for (final Object check : list(property.get("checks"))) {
                    putCheck((Map<String, Object>) check);
                }
            }
        }
    }

    static void putCheck(final Map<String, Object> check) {
        check.put("rubyMessage", quoted(check.get("message")));
        check.put("rubyPattern", quoted(check.get("pattern")));
        for (final String kind : CHECK_KINDS) {
            check.put("ruby" + kind + "Blocks", when(truthy(check.get("is" + kind))));
        }
    }
}

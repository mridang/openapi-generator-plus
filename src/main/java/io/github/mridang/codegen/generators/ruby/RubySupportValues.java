package io.github.mridang.codegen.generators.ruby;

import static io.github.mridang.codegen.generators.ruby.RubyClientValues.list;
import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * The values the logicless Ruby templates of the gem, its client class, its servers, its
 * constraint validator and its signature file read. Every decision of those templates is made
 * here.
 */
final class RubySupportValues {

    private static final Pattern PLAIN_WORD = Pattern.compile("[^\\s\\[\\]\\\\]+");

    /** An escape, a character class or an anchor of a schema pattern. */
    private static final Pattern PATTERN_TOKEN =
            Pattern.compile("\\\\.|\\[(?:\\\\.|[^\\]\\\\])*+\\]|[\\^$]", Pattern.DOTALL);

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
        return RubyModelDescriptor.DESCRIPTOR.stringBody(text(value));
    }

    private static String separator(final int index, final int size, final String between) {
        return index == size - 1 ? "" : between;
    }

    private void flag(final String key, final String property) {
        data.put(key, when(isSet(read.apply(property))));
    }

    private void putGemspec() {
        final List<?> authors = list(read.apply("authorList"));
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < authors.size(); i++) {
            final Object author = authors.get(i);
            final Object name = author instanceof Map ? ((Map<?, ?>) author).get("name") : author;
            rows.add(Map.of("name", text(name), "separator", separator(i, authors.size(), ", ")));
        }
        final boolean listed = isSet(read.apply("hasAuthorList"));
        data.put("rubyAuthorBlocks", when(listed));
        data.put("rubyAuthors", rows);
        final Object contact = read.apply("infoContactName");
        data.put("rubyFallbackAuthors",
                OptionalBlock.of(listed ? null : quoted(isSet(contact) ? contact : read.apply("appNameBase"))));
        final Object email = read.apply("infoContactEmail");
        data.put("rubyEmails", OptionalBlock.of(isSet(email) ? quoted(email) : null));
        data.put("rubySummary", quoted(text(read.apply("appNameBase")) + " Ruby Gem"));
        final boolean spdx = isSet(read.apply("licenseIsSpdx"));
        data.put("rubyLicense", spdx ? text(read.apply("licenseId")) : "Nonstandard");
        url("rubyHomepages", "homepageUrl");
        url("rubyRepositories", "repositoryUrl");
        url("rubyDocumentations", "documentationUrl");
        url("rubyIssueTrackers", "issueTrackerUrl");
    }

    private void url(final String key, final String property) {
        data.put(key, OptionalBlock.of(isSet(read.apply(property)) ? text(read.apply(property + "Literal")) : null));
    }

    private void putGem() {
        flag("rubyBasicBlocks", "hasBasicAuth");
        flag("rubyApiKeyBlocks", "hasApiKeyAuth");
        flag("rubyAnyOAuthBlocks", "hasAnyOAuth2");
        flag("rubyClientCredentialBlocks", "hasOAuth2ClientCredentials");
        flag("rubyPasswordBlocks", "hasOAuth2Password");
        data.put("rubyPasswordOnlyBlocks", when(isSet(read.apply("hasOAuth2Password"))
                && !isSet(read.apply("hasOAuth2ClientCredentials"))));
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
            if (model instanceof CodegenModel codegen) {
                final Object decided = codegen.vendorExtensions.get("decided");
                final boolean tuple = decided instanceof DecidedModel decidedModel && decidedModel.positional();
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
                        "apiInterfaceName", text(group.get("apiInterfaceName")),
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
            row.put("descriptionLiteral", rubyLiteral(server.get("serverDescription")));
            final Object description = server.get("serverDescription");
            row.put("docLines", OptionalBlock.of(isSet(description) ? doc.line(text(description)) : null));
            final Object name = server.get("serverName");
            row.put("nameLiteral", rubyLiteral(name));
            final boolean variable = isSet(server.get("hasVariables"));
            row.put("emptyVariables", variable ? "" : "{}");
            row.put("variableBlocks", OptionalBlock.of(variable ? variables(list(server.get("serverVariables"))) : null));
            row.put("separator", separator(i, servers.size(), ","));
            rows.add(row);
        }
        data.put("rubyServers", rows);
    }

    /**
     * The Ruby literal of an optional text: a single-quoted string, or {@code nil} when it is not set.
     *
     * @param value the text, or null
     * @return the literal, ready to print
     */
    static String rubyLiteral(@Nullable final Object value) {
        return isSet(value) ? "'" + quoted(value) + "'" : "nil";
    }

    /**
     * The Ruby array of the words: the `%w[]` form when every word is plain, and quoted strings
     * otherwise, because `%w[]` splits at white space, reads a backslash and ends at a closing bracket.
     *
     * @param words the words as the document writes them
     * @return the array literal
     */
    static String wordArray(final List<String> words) {
        if (words.stream().allMatch(word -> PLAIN_WORD.matcher(word).matches())) {
            return "%w[" + String.join(" ", words) + "]";
        }
        return words.stream().map(word -> "'" + quoted(word) + "'").collect(Collectors.joining(", ", "[", "]"));
    }

    private static Map<String, Object> variables(final List<?> variables) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < variables.size(); i++) {
            final Map<?, ?> variable = (Map<?, ?>) variables.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("name", quoted(variable.get("varName")));
            row.put("defaultValue", quoted(variable.get("varDefault")));
            row.put("descriptionLiteral", rubyLiteral(variable.get("varDescription")));
            final boolean enumerated = isSet(variable.get("hasEnumValues"));
            final List<String> declared = new ArrayList<>();
            for (final Object word : list(variable.get("varEnumValues"))) {
                declared.add(text(word));
            }
            row.put("enumLiteral", enumerated ? wordArray(declared) : "[]");
            row.put("separator", separator(i, variables.size(), ","));
            rows.add(row);
        }
        return Map.of("variables", rows);
    }

    private void putClient() {
        final boolean schemes = isSet(read.apply("hasClientSchemes"));
        data.put("rubySchemeClientBlocks", when(schemes));
        data.put("rubyPlainClientBlocks", when(!schemes));
        final List<Map<String, Object>> rows = new ArrayList<>();
        final StringBuilder schemeParams = new StringBuilder();
        final List<?> entries = list(read.apply("clientSchemes"));
        for (int i = 0; i < entries.size(); i++) {
            final Map<?, ?> scheme = (Map<?, ?>) entries.get(i);
            rows.add(Map.of("argName", text(scheme.get("argName")),
                    "idLine", doc.line(text(scheme.get("schemeId"))),
                    "quotedId", quoted(scheme.get("schemeId")),
                    "separator", separator(i, entries.size(), ", ")));
            schemeParams.append(", ?").append(text(scheme.get("argName"))).append(": Auth::Authenticator?");
        }
        data.put("rubyClientSchemes", rows);
        data.put("rubyInitializeParams", (schemes ? "?Auth::Authenticator?" : "Auth::Authenticator")
                + ", ?TransportOptions?" + schemeParams + ", ?call_hook: _CallHook?, ?default_query_params: Hash[String, untyped], ?clock: untyped");
    }

    @SuppressWarnings("unchecked")
    private void putConstraints() {
        final boolean constrained = isSet(read.apply("hasConstraintModels"));
        data.put("rubyConstraintBlocks", when(constrained));
        data.put("rubyNoConstraintBlocks", when(!constrained));
        for (final Object model : list(read.apply("constraintModels"))) {
            for (final Object entry : list(((CodegenModel) model).vendorExtensions.get("constraintProps"))) {
                final Map<String, Object> property = (Map<String, Object>) entry;
                property.put("rubyNestedBlocks", when(isSet(property.get("hasNestedModel"))));
                property.put("rubyNestedItemsBlocks", when(isSet(property.get("hasNestedItemsModel"))));
                for (final Object check : list(property.get("checks"))) {
                    putCheck((Map<String, Object>) check);
                }
            }
        }
    }

    /**
     * A schema pattern with its anchors written for Ruby, whose {@code ^} and {@code $} match at
     * every line: the start of the value is {@code \A} and its end is {@code \z}. An escaped anchor
     * and one inside a character class are literal and stay as they are.
     */
    static String wholeValueAnchors(final String pattern) {
        return PATTERN_TOKEN.matcher(pattern).replaceAll(token -> Matcher.quoteReplacement(
                switch (token.group()) {
                    case "^" -> "\\A";
                    case "$" -> "\\z";
                    default -> token.group();
                }));
    }

    static void putCheck(final Map<String, Object> check) {
        check.put("rubyMessage", quoted(check.get("message")));
        check.put("rubyPattern", quoted(wholeValueAnchors(text(check.get("pattern")))));
        for (final String kind : CHECK_KINDS) {
            check.put("ruby" + kind + "Blocks", when(isSet(check.get("is" + kind))));
        }
    }
}

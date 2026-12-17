package io.github.mridang.codegen.generators.files;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * The decided views of the entries the shared generator hands to templates as maps: servers and their
 * variables, security scheme wrappers and the group of operations of one API class. An entry carries its
 * view under a key of its own ({@code decidedServer}, {@code decidedVariable}, ...), so that a loop over
 * the entries does not hide the client view {@code decided}. Every accessor has a prefix, because the
 * thin-templates check allows a section by accessor name.
 *
 * <p>A view reads its entry when the template asks, so what a language rewrites after the shared
 * decisions were made is what the template sees.
 */
public final class DecidedViews {

    private DecidedViews() {}

    /**
     * Attaches the view of a server, or of a server variant of an operation, to its entry.
     *
     * @param entry the entry
     */
    public static void server(Map<String, Object> entry) {
        entry.put("decidedServer", new Server(entry));
    }

    /**
     * Attaches the view of a server variable to its entry.
     *
     * @param entry the entry
     */
    public static void variable(Map<String, Object> entry) {
        entry.put("decidedVariable", new Variable(entry));
    }

    /**
     * Attaches the view of the operations of one API class to their data.
     *
     * @param operations the data of the API class
     */
    public static void operations(Map<String, Object> operations) {
        operations.put("decidedOperations", new Operations(operations));
    }

    /**
     * Attaches the view of a security scheme wrapper or of an error class to every entry in the template
     * data that describes one.
     *
     * @param data the template data, or a value inside it
     */
    public static void schemes(@Nullable Object data) {
        schemes(data, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    @SuppressWarnings("unchecked")
    private static void schemes(@Nullable Object data, Set<Object> seen) {
        if (data instanceof Map && seen.add(data)) {
            final Map<String, Object> entry = (Map<String, Object>) data;
            for (final Object value : new ArrayList<>(entry.values())) {
                if (value instanceof Map || value instanceof List) {
                    schemes(value, seen);
                }
            }
            if (!Collections.disjoint(entry.keySet(), Scheme.KEYS) && !entry.containsKey("decidedScheme")) {
                entry.put("decidedScheme", new Scheme(entry));
            }
        } else if (data instanceof List && seen.add(data)) {
            for (final Object value : (List<Object>) data) {
                schemes(value, seen);
            }
        }
    }

    /** A security scheme wrapper, a parameter of one, or an error class of a declared schema. */
    public static final class Scheme {
        static final Set<String> KEYS = Set.of("envVars", "hasEnvVars", "constructorParams", "isCredential", "superArgs", "envParams", "restEnvParams", "schemeDeprecated", "hasOAuth2MetadataUrl", "fallible", "throwing", "needsOverride", "needsApiKeyLocation", "isBearer", "isBasic", "isApiKey", "isBearerScheme", "isBasicScheme", "isFirstBearerScheme", "isFirstApiKeyScheme", "credentials", "metadataUrlTest", "deviceTest", "bearerIdOnce", "commonBhvOnce", "explicitWinsOnce", "explicitNotOverriddenOnce", "mixedOnce", "emptyVariableBhv", "hasEmptyVariableBhv", "hasSchemeTests", "parentIsFamily", "parentIsApi", "parentIsClient", "parentIsServer", "parentUnderClient", "parentUnderServer", "ancestorClassNames", "statuses");

        private final Map<String, Object> entry;

        Scheme(Map<String, Object> entry) {
            this.entry = entry;
        }

        /** The environment variables the wrapper reads its credentials from. */
        @Nullable
        public Object schemeEnvironment() {
            return entry.get("envVars");
        }

        /** Whether the wrapper reads a credential from the environment. */
        @Nullable
        public Object schemeReadsEnvironment() {
            return entry.get("hasEnvVars");
        }

        /** The parameters of the constructor of the wrapper. */
        @Nullable
        public Object schemeParameters() {
            return entry.get("constructorParams");
        }

        /** Whether the parameter is a credential, which the environment can supply. */
        @Nullable
        public Object schemeCredential() {
            return entry.get("isCredential");
        }

        /** The arguments the wrapper passes to the authenticator it extends. */
        @Nullable
        public Object schemeBaseArguments() {
            return entry.get("superArgs");
        }

        /** The credential parameters that have an environment variable. */
        @Nullable
        public Object schemeEnvironmentParameters() {
            return entry.get("envParams");
        }

        /** The environment-backed parameters after the first. */
        @Nullable
        public Object schemeOtherEnvironmentParameters() {
            return entry.get("restEnvParams");
        }

        /** Whether the document marks the scheme deprecated. */
        @Nullable
        public Object schemeMarkedDeprecated() {
            return entry.get("schemeDeprecated");
        }

        /** Whether the scheme declares an OAuth 2 metadata URL. */
        @Nullable
        public Object schemeMetadataUrl() {
            return entry.get("hasOAuth2MetadataUrl");
        }

        /** Whether the authenticator the wrapper extends can refuse its arguments. */
        @Nullable
        public Object schemeFallible() {
            return entry.get("fallible");
        }

        /** Whether the constructor of the wrapper throws. */
        @Nullable
        public Object schemeThrowing() {
            return entry.get("throwing");
        }

        /** Whether the constructor of the wrapper overrides one of its base. */
        @Nullable
        public Object schemeOverrides() {
            return entry.get("needsOverride");
        }

        /** Whether the wrapper names where its API key is sent. */
        @Nullable
        public Object schemeLocated() {
            return entry.get("needsApiKeyLocation");
        }

        /** Whether the scheme is HTTP bearer. */
        @Nullable
        public Object schemeBearer() {
            return entry.get("isBearer");
        }

        /** Whether the scheme is HTTP basic. */
        @Nullable
        public Object schemeBasic() {
            return entry.get("isBasic");
        }

        /** Whether the scheme is an API key. */
        @Nullable
        public Object schemeApiKey() {
            return entry.get("isApiKey");
        }

        /** Whether the listed scheme is HTTP bearer. */
        @Nullable
        public Object schemeBearerEntry() {
            return entry.get("isBearerScheme");
        }

        /** Whether the listed scheme is HTTP basic. */
        @Nullable
        public Object schemeBasicEntry() {
            return entry.get("isBasicScheme");
        }

        /** Whether the listed scheme is the first bearer scheme. */
        @Nullable
        public Object schemeFirstBearer() {
            return entry.get("isFirstBearerScheme");
        }

        /** Whether the listed scheme is the first API key scheme. */
        @Nullable
        public Object schemeFirstApiKey() {
            return entry.get("isFirstApiKeyScheme");
        }

        /** The credentials of the listed scheme with their environment variables. */
        @Nullable
        public Object schemeListedSecrets() {
            return entry.get("credentials");
        }

        /** Whether the metadata URL test is written for this scheme. */
        @Nullable
        public Object schemeTestsMetadataUrl() {
            return entry.get("metadataUrlTest");
        }

        /** Whether the device flow test is written for this scheme. */
        @Nullable
        public Object schemeTestsDevice() {
            return entry.get("deviceTest");
        }

        /** Whether the shared bearer tests are written for this scheme. */
        @Nullable
        public Object schemeTestsBearer() {
            return entry.get("bearerIdOnce");
        }

        /** Whether the tests common to all wrappers are written for this scheme. */
        @Nullable
        public Object schemeTestsCommon() {
            return entry.get("commonBhvOnce");
        }

        /** Whether the explicit-credential test is written for this scheme. */
        @Nullable
        public Object schemeTestsExplicit() {
            return entry.get("explicitWinsOnce");
        }

        /** Whether the not-overridden test is written for this scheme. */
        @Nullable
        public Object schemeTestsNotOverridden() {
            return entry.get("explicitNotOverriddenOnce");
        }

        /** Whether the mixed-credentials test is written for this scheme. */
        @Nullable
        public Object schemeTestsMixed() {
            return entry.get("mixedOnce");
        }

        /** Whether the empty-variable test is written for this scheme. */
        @Nullable
        public Object schemeTestsEmptyVariable() {
            return entry.get("emptyVariableBhv");
        }

        /** Whether any scheme has an empty-variable test. */
        @Nullable
        public Object schemeHasEmptyVariableTest() {
            return entry.get("hasEmptyVariableBhv");
        }

        /** Whether the scheme has tests of its own. */
        @Nullable
        public Object schemeTested() {
            return entry.get("hasSchemeTests");
        }

        /** Whether the error extends a class that takes the status. */
        @Nullable
        public Object errorParentIsFamily() {
            return entry.get("parentIsFamily");
        }

        /** Whether the error extends the API error itself. */
        @Nullable
        public Object errorParentIsApi() {
            return entry.get("parentIsApi");
        }

        /** Whether the error extends the client error. */
        @Nullable
        public Object errorParentIsClient() {
            return entry.get("parentIsClient");
        }

        /** Whether the error extends the server error. */
        @Nullable
        public Object errorParentIsServer() {
            return entry.get("parentIsServer");
        }

        /** Whether the error extends a status class under the client error. */
        @Nullable
        public Object errorParentUnderClient() {
            return entry.get("parentUnderClient");
        }

        /** Whether the error extends a status class under the server error. */
        @Nullable
        public Object errorParentUnderServer() {
            return entry.get("parentUnderServer");
        }

        /** The classes the error descends from. */
        @Nullable
        public Object errorAncestors() {
            return entry.get("ancestorClassNames");
        }

        /** The statuses the error is raised for. */
        @Nullable
        public Object errorStatuses() {
            return entry.get("statuses");
        }
    }

    /**
     * Attaches the view of one validation check of a property to its entry.
     *
     * @param entry the entry
     */
    public static void check(Map<String, Object> entry) {
        entry.put("decidedCheck", new Check(entry));
    }

    /**
     * Attaches the view of the checks of one property to its entry.
     *
     * @param entry the entry
     */
    public static void checkedProperty(Map<String, Object> entry) {
        entry.put("decidedCheck", new CheckedProperty(entry));
    }

    /**
     * Attaches the view of the checked properties of a model to its vendor extensions.
     *
     * @param extensions the vendor extensions of the model
     */
    public static void checkedModel(Map<String, Object> extensions) {
        extensions.put("decidedChecks", new CheckedModel(extensions));
    }

    /** The properties of a model that the request body validator looks at. */
    public static final class CheckedModel {
        private final Map<String, Object> extensions;

        CheckedModel(Map<String, Object> extensions) {
            this.extensions = extensions;
        }

        /** The properties with a check, or with a nested model that has one. */
        @Nullable
        public Object checkProperties() {
            return extensions.get("constraintProps");
        }
    }

    /** One property the request body validator looks at. */
    public static final class CheckedProperty {
        private final Map<String, Object> entry;

        CheckedProperty(Map<String, Object> entry) {
            this.entry = entry;
        }

        /** The checks of the value of the property. */
        @Nullable
        public Object checkList() {
            return entry.get("checks");
        }

        /** Whether the value of the property has checks of its own. */
        @Nullable
        public Object checkOwn() {
            return entry.get("hasChecks");
        }

        /** Whether the property holds a model that is validated. */
        @Nullable
        public Object checkNested() {
            return entry.get("hasNestedModel");
        }

        /** Whether the property holds a list of models that are validated. */
        @Nullable
        public Object checkNestedItems() {
            return entry.get("hasNestedItemsModel");
        }
    }

    /** One validation keyword of a property, with its limit. */
    public static final class Check {
        private final Map<String, Object> entry;

        Check(Map<String, Object> entry) {
            this.entry = entry;
        }

        /** Whether the check is the {@code minLength} keyword. */
        public boolean checkMinLength() {
            return "minLength".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code maxLength} keyword. */
        public boolean checkMaxLength() {
            return "maxLength".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code pattern} keyword. */
        public boolean checkPattern() {
            return "pattern".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code minimum} keyword. */
        public boolean checkMinimum() {
            return "minimum".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code maximum} keyword. */
        public boolean checkMaximum() {
            return "maximum".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code exclusiveMinimum} keyword. */
        public boolean checkExclusiveMinimum() {
            return "exclusiveMinimum".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code exclusiveMaximum} keyword. */
        public boolean checkExclusiveMaximum() {
            return "exclusiveMaximum".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code multipleOf} keyword. */
        public boolean checkMultipleOf() {
            return "multipleOf".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code minItems} keyword. */
        public boolean checkMinItems() {
            return "minItems".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code maxItems} keyword. */
        public boolean checkMaxItems() {
            return "maxItems".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code minProperties} keyword. */
        public boolean checkMinProperties() {
            return "minProperties".equals(entry.get("keyword"));
        }

        /** Whether the check is the {@code maxProperties} keyword. */
        public boolean checkMaxProperties() {
            return "maxProperties".equals(entry.get("keyword"));
        }

        /** Whether the check compares with a limit rather than a pattern. */
        public boolean checkLimited() {
            return !checkPattern();
        }

        /** The limit as an integer literal, when it is an integer too large for a double to hold. */
        @Nullable
        public Object checkIntegerLimit() {
            return entry.get("integerLimit");
        }

        /** Whether the check compares with a limit that a double holds. */
        public boolean checkDoubleLimited() {
            return checkLimited() && entry.get("integerLimit") == null;
        }

        /** The limit as a numeric literal: the double form of a numeric bound, else the count. */
        public String checkLimitText() {
            final Object value = entry.get("limitDouble");
            return String.valueOf(value == null ? entry.get("limit") : value);
        }

        /** The limit as a floating point literal, zero for a pattern. */
        public String checkFloatLimit() {
            if (checkPattern()) {
                return "0.0";
            }
            final Object value = entry.get("limitDouble");
            return value == null ? entry.get("limit") + ".0" : value.toString();
        }
    }

    /**
     * Attaches the view of the data one file is rendered from.
     *
     * @param data the data of the file
     */
    public static void file(Map<String, Object> data) {
        data.put("decidedFile", new File(data));
    }

    /**
     * Attaches the view of a row of a decided table (a response, an option, a security alternative) to
     * the row.
     *
     * @param row the row
     */
    public static void row(Map<String, Object> row) {
        row.put("decidedRow", new Row(row));
    }

    /** What is decided for one generated file as a whole: what it uses and which tables it holds. */
    public static final class File {
        private final Map<String, Object> data;

        File(Map<String, Object> data) {
            this.data = data;
        }

        /** The decided {@code hasPagedOps}. */
        @Nullable
        public Object fileHasPagedOps() {
            return data.get("hasPagedOps");
        }

        /** The decided {@code hasCursorPagedOps}. */
        @Nullable
        public Object fileHasCursorPagedOps() {
            return data.get("hasCursorPagedOps");
        }

        /** The decided {@code hasMorePagedOps}. */
        @Nullable
        public Object fileHasMorePagedOps() {
            return data.get("hasMorePagedOps");
        }

        /** The decided {@code hasBodyPagedOps}. */
        @Nullable
        public Object fileHasBodyPagedOps() {
            return data.get("hasBodyPagedOps");
        }

        /** The decided {@code hasAnySecurityNoneOp}. */
        @Nullable
        public Object fileHasAnySecurityNoneOp() {
            return data.get("hasAnySecurityNoneOp");
        }

        /** The decided {@code hasSseStream}. */
        @Nullable
        public Object fileHasSseStream() {
            return data.get("hasSseStream");
        }

        /** The decided {@code hasJsonLinesStream}. */
        @Nullable
        public Object fileHasJsonLinesStream() {
            return data.get("hasJsonLinesStream");
        }

        /** The decided {@code hasEventStream}. */
        @Nullable
        public Object fileHasEventStream() {
            return data.get("hasEventStream");
        }

        /** The decided {@code hasBodySource}. */
        @Nullable
        public Object fileHasBodySource() {
            return data.get("hasBodySource");
        }

        /** The decided {@code hasBinaryStream}. */
        @Nullable
        public Object fileHasBinaryStream() {
            return data.get("hasBinaryStream");
        }

        /** The decided {@code usesModels}. */
        @Nullable
        public Object fileUsesModels() {
            return data.get("usesModels");
        }

        /** The decided {@code usesObjectSerializer}. */
        @Nullable
        public Object fileUsesObjectSerializer() {
            return data.get("usesObjectSerializer");
        }

        /** The decided {@code usesValueSerializer}. */
        @Nullable
        public Object fileUsesValueSerializer() {
            return data.get("usesValueSerializer");
        }

        /** The decided {@code usesSerializedValue}. */
        @Nullable
        public Object fileUsesSerializedValue() {
            return data.get("usesSerializedValue");
        }

        /** The decided {@code optionsImports}. */
        @Nullable
        public Object fileOptionsImports() {
            return data.get("optionsImports");
        }

        /** The decided {@code hasRequiredParams}. */
        @Nullable
        public Object fileHasRequiredParams() {
            return data.get("hasRequiredParams");
        }

        /** The decided {@code hasOptionalParams}. */
        @Nullable
        public Object fileHasOptionalParams() {
            return data.get("hasOptionalParams");
        }

        /** The decided {@code hasModelParams}. */
        @Nullable
        public Object fileHasModelParams() {
            return data.get("hasModelParams");
        }

        /** The decided {@code hasBodySourceParams}. */
        @Nullable
        public Object fileHasBodySourceParams() {
            return data.get("hasBodySourceParams");
        }

        /** The decided {@code requiredParams}. */
        @Nullable
        public Object fileRequiredParams() {
            return data.get("requiredParams");
        }

        /** The decided {@code optionalParams}. */
        @Nullable
        public Object fileOptionalParams() {
            return data.get("optionalParams");
        }

        /** The decided {@code extraImports}. */
        @Nullable
        public Object fileExtraImports() {
            return data.get("extraImports");
        }

        /** The decided {@code hasExtraImports}. */
        @Nullable
        public Object fileHasExtraImports() {
            return data.get("hasExtraImports");
        }

        /** The decided {@code modelImports}. */
        @Nullable
        public Object fileModelImports() {
            return data.get("modelImports");
        }

        /** The decided {@code hasModelImports}. */
        @Nullable
        public Object fileHasModelImports() {
            return data.get("hasModelImports");
        }

        /** The decided {@code hasCopy}. */
        @Nullable
        public Object fileHasCopy() {
            return data.get("hasCopy");
        }

        /** The decided {@code hasCursorCopy}. */
        @Nullable
        public Object fileHasCursorCopy() {
            return data.get("hasCursorCopy");
        }

        /** The decided {@code usesUuid}. */
        @Nullable
        public Object fileUsesUuid() {
            return data.get("usesUuid");
        }

        /** The decided {@code callSettingsOnly}. */
        @Nullable
        public Object fileCallSettingsOnly() {
            return data.get("callSettingsOnly");
        }

        /** The decided {@code examples}. */
        @Nullable
        public Object fileExamples() {
            return data.get("examples");
        }

        /** The decided {@code modules}. */
        @Nullable
        public Object fileModules() {
            return data.get("modules");
        }

        /** The decided {@code hasOptions}. */
        @Nullable
        public Object fileHasOptions() {
            return data.get("hasOptions");
        }

        /** The decided {@code exports}. */
        @Nullable
        public Object fileExports() {
            return data.get("exports");
        }
    }

    /** One row of a decided table: a response, an option of an operation, a security alternative. */
    public static final class Row {
        private final Map<String, Object> row;

        Row(Map<String, Object> row) {
            this.row = row;
        }

        /** The decided {@code hasSchema}. */
        @Nullable
        public Object rowHasSchema() {
            return row.get("hasSchema");
        }

        /** The decided {@code isRange}. */
        @Nullable
        public Object rowIsRange() {
            return row.get("isRange");
        }

        /** The decided {@code examples}. */
        @Nullable
        public Object rowExamples() {
            return row.get("examples");
        }

        /** The decided {@code isLast}. */
        @Nullable
        public Object rowIsLast() {
            return row.get("isLast");
        }

        /** The decided {@code requiredNullable}. */
        @Nullable
        public Object rowRequiredNullable() {
            return row.get("requiredNullable");
        }

        /** The decided {@code schemeIds}. */
        @Nullable
        public Object rowSchemeIds() {
            return row.get("schemeIds");
        }

        /** The decided {@code schemes}. */
        @Nullable
        public Object rowSchemes() {
            return row.get("schemes");
        }

        /** The decided {@code isCursor}. */
        @Nullable
        public Object rowIsCursor() {
            return row.get("isCursor");
        }

        /** The decided {@code defaultValue}. */
        @Nullable
        public Object rowDefaultValue() {
            return row.get("defaultValue");
        }

        /** The decided {@code isBodyParam}. */
        @Nullable
        public Object rowIsBodyParam() {
            return row.get("isBodyParam");
        }

        /** The decided {@code pluralExamples}. */
        @Nullable
        public Object rowPluralExamples() {
            return row.get("pluralExamples");
        }

        /** The decided {@code hasPluralExamples}. */
        @Nullable
        public Object rowHasPluralExamples() {
            return row.get("hasPluralExamples");
        }

        /** The decided {@code reexport}. */
        @Nullable
        public Object rowReexport() {
            return row.get("reexport");
        }
    }

    /**
     * Attaches the view of the named examples of a property to its vendor extensions.
     *
     * @param extensions the vendor extensions of the property
     */
    public static void examples(Map<String, Object> extensions) {
        extensions.put("decidedExamples", new Examples(extensions));
    }

    /** The named examples of a property. */
    public static final class Examples {
        private final Map<String, Object> extensions;

        Examples(Map<String, Object> extensions) {
            this.extensions = extensions;
        }

        /** The examples, absent when there are none. */
        @Nullable
        public Object examplesNamed() {
            return extensions.get("pluralExamples");
        }
    }

    /**
     * Attaches the view of the imports of a model to its vendor extensions.
     *
     * @param extensions the vendor extensions of the model
     */
    public static void imports(Map<String, Object> extensions) {
        extensions.put("decidedImports", new Imports(extensions));
    }

    /** The imports of a model. */
    public static final class Imports {
        private final Map<String, Object> extensions;

        Imports(Map<String, Object> extensions) {
            this.extensions = extensions;
        }

        /** The lines that import other models. */
        @Nullable
        public Object importsModelLines() {
            return extensions.get("modelImportLines");
        }

        /** Whether the model imports other models. */
        @Nullable
        public Object importsModels() {
            return extensions.get("hasModelImportLines");
        }
    }

    /**
     * Attaches to every entry of the template data that carries documentation text (an example, an
     * extension, a summary) the view that writes that text as the language's documentation.
     *
     * @param data the template data, or a value inside it
     * @param prose how the language writes a line of prose in documentation
     * @param block how the language writes a value that may run over several lines
     */
    public static void docs(@Nullable Object data, UnaryOperator<String> prose, UnaryOperator<String> block) {
        docs(data, prose, block, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    @SuppressWarnings("unchecked")
    private static void docs(@Nullable Object data, UnaryOperator<String> prose, UnaryOperator<String> block,
            Set<Object> seen) {
        if (data instanceof Map && seen.add(data)) {
            final Map<String, Object> entry = (Map<String, Object>) data;
            for (final Object value : new ArrayList<>(entry.values())) {
                if (value instanceof Map || value instanceof List) {
                    docs(value, prose, block, seen);
                }
            }
            if ((entry.containsKey("value") || entry.containsKey("summary")) && !entry.containsKey("decidedDoc")) {
                try {
                    entry.put("decidedDoc", new Doc(entry, prose, block));
                } catch (UnsupportedOperationException immutable) {
                    /* An entry that cannot be extended is not one a template prints as documentation. */
                }
            }
        } else if (data instanceof List && seen.add(data)) {
            for (final Object value : (List<Object>) data) {
                docs(value, prose, block, seen);
            }
        }
    }

    /** The documentation text of one example or extension, as the language writes it. */
    public static final class Doc {
        private final Map<String, Object> entry;
        private final UnaryOperator<String> prose;
        private final UnaryOperator<String> block;

        Doc(Map<String, Object> entry, UnaryOperator<String> prose, UnaryOperator<String> block) {
            this.entry = entry;
            this.prose = prose;
            this.block = block;
        }

        private String text(String key) {
            final Object value = entry.get(key);
            return value == null ? "" : value.toString();
        }

        /** The heading, as prose. */
        public String docHeading() {
            return prose.apply(text("heading"));
        }

        /** The summary, as prose. */
        public String docSummary() {
            return prose.apply(text("summary"));
        }

        /** The description, as prose. */
        public String docDescription() {
            return prose.apply(text("description"));
        }

        /** The name, as prose. */
        public String docName() {
            return prose.apply(text("name"));
        }

        /** The value, as a block. */
        public String docValue() {
            return block.apply(text("value"));
        }
    }

    /** A server of the document or a server variant of an operation. */
    public static final class Server {
        private final Map<String, Object> entry;

        Server(Map<String, Object> entry) {
            this.entry = entry;
        }

        /** The description of the server, absent when it has none. */
        @Nullable
        public Object serverText() {
            return entry.get("serverDescription");
        }

        /** The name the document gives the server, absent when it has none. */
        @Nullable
        public Object serverGivenName() {
            return entry.get("serverName");
        }

        /** Whether the URL of the server has variables. */
        @Nullable
        public Object serverTemplated() {
            return entry.get("hasVariables");
        }
    }

    /** A variable of a server URL. */
    public static final class Variable {
        private final Map<String, Object> entry;

        Variable(Map<String, Object> entry) {
            this.entry = entry;
        }

        /** The description of the variable, absent when it has none. */
        @Nullable
        public Object variableText() {
            return entry.get("varDescription");
        }

        /** Whether the document restricts the variable to a list of values. */
        @Nullable
        public Object variableRestricted() {
            return entry.get("hasEnumValues");
        }

        /** The values the variable is restricted to, as the document writes them. */
        @Nullable
        public Object variableChoices() {
            return entry.get("varEnumValues");
        }

        /** The members of the type that holds the values of the variable. */
        @Nullable
        public Object variableMembers() {
            return entry.get("enumValues");
        }
    }

    /** The operations of one API class. */
    public static final class Operations {
        private final Map<String, Object> data;

        Operations(Map<String, Object> data) {
            this.data = data;
        }


        /** The decided {@code tagSummary}. */
        @Nullable
        public Object operationsTagSummary() {
            return data.get("tagSummary");
        }

        /** The decided {@code tagParent}. */
        @Nullable
        public Object operationsTagParent() {
            return data.get("tagParent");
        }

        /** The decided {@code tagExternalDocs}. */
        @Nullable
        public Object operationsTagExternalDocs() {
            return data.get("tagExternalDocs");
        }

        /** The decided {@code tagDescription}. */
        @Nullable
        public Object operationsTagDescription() {
            return data.get("tagDescription");
        }

        /** The server selector types of the operations that declare servers of their own. */
        @Nullable
        public Object operationsServerTypes() {
            return data.get("serverTypeDefs");
        }
    }
}

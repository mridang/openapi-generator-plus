package io.github.mridang.codegen.generators.model;

import java.util.function.Predicate;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * The names of what a generator run declares outside the models: operations, their parameters and
 * types, and API classes. {@link NamePipeline} names what the models declare; both read their rules
 * from the {@link ModelDescriptor}.
 */
public final class CodeNames {

    /** Anything but a lower-case letter or a digit. */
    private static final Pattern NOT_LOWER_ALPHANUMERIC = Pattern.compile("[^a-z0-9]");

    /** A run of characters that are neither letters nor digits. */
    private static final Pattern SYMBOLS = Pattern.compile("[^A-Za-z0-9]+");

    /** The underscores at the start and at the end of a name. */
    private static final Pattern OUTER_UNDERSCORES = Pattern.compile("^_+|_+$");

    private final ModelDescriptor descriptor;
    private final UnaryOperator<String> sanitizer;
    private final Supplier<PipelineInput> input;

    /**
     * @param descriptor the language's name rules
     * @param sanitizer how this run sanitises a raw word
     * @param input what the run knows about the document, asked for only by a name that depends on
     *     it: a file name is asked for before the document is read
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "ModelDescriptor is immutable data, so sharing the reference is safe")
    public CodeNames(ModelDescriptor descriptor, UnaryOperator<String> sanitizer, Supplier<PipelineInput> input) {
        this.descriptor = descriptor;
        this.sanitizer = sanitizer;
        this.input = input;
    }

    /**
     * Prefixes a digit-leading sanitised identifier with the letter {@code n}, so it is a legal
     * public identifier in every language once cased ({@code 2fa} becomes {@code n2fa}).
     */
    public static String digitLeadingFallback(String sanitized) {
        return !sanitized.isEmpty() && Character.isDigit(sanitized.charAt(0)) ? "n" + sanitized : sanitized;
    }

    /** Whether a name is a reserved word of the language, compared as its lower-case spelling. */
    public boolean reserved(@Nullable String name) {
        return name != null && descriptor.reserved().contains(name.toLowerCase(Locale.ROOT));
    }

    /** A constructor parameter named after its property, escaped when that is a reserved word. */
    public String constructorParameterName(String name) {
        return reserved(name) ? NamePipeline.escapeReserved(name, descriptor) : name;
    }

    /** The API class of a tag: the tag in Pascal case and {@code Api}, or {@code DefaultApi}. */
    public static String apiName(String tag) {
        return tag.isEmpty() ? "DefaultApi" : NamingConvention.PASCAL_CASE.apply(tag) + "Api";
    }

    /**
     * The variable name of a wire name, before any clash within its model is settled. A name made only
     * of symbols that sanitise to nothing is escaped as the raw word, so it is never empty.
     */
    public String variableName(String name) {
        String result = NamePipeline.caseField(digitLeadingFallback(sanitizer.apply(name)), descriptor);
        if (result.isEmpty() && reserved(name)) {
            return NamePipeline.escapeReserved(name, descriptor);
        }
        return escapesVariable(result) ? NamePipeline.escapeReserved(result, descriptor) : result;
    }

    /**
     * Whether a cased variable name takes the reserved-word escape: a reserved word, or a member the
     * language's base type already has.
     */
    public boolean escapesVariable(String name) {
        if (descriptor.keepsVariableNames() || !descriptor.escapes(ModelDescriptor.CasingKind.FIELD)
                || descriptor.unreservedFields().contains(name)) {
            return false;
        }
        if (descriptor.declaresReserved(ModelDescriptor.CasingKind.FIELD)) {
            return descriptor.reserved(ModelDescriptor.CasingKind.FIELD).contains(name);
        }
        return reserved(name) || descriptor.inheritedMembers().contains(name);
    }

    /**
     * The words that an argument or a local of a generated operation is named in one language or
     * more, in lower case with nothing but letters and digits (D347, #857). It is the union of the
     * {@code injectedArguments} of the twelve descriptors, so a positional parameter of such a name
     * takes the suffix in every SDK and has one public name in all twelve.
     */
    private static final Set<String> INJECTED_WORDS = Set.of(
            "a", "ctx", "options", "server", "calloptions", "path", "queryparams", "headerparams", "formbody",
            "requestbody", "response", "data", "dataptr", "result", "err", "auth", "cookieparts", "settings",
            "opts", "fmt", "strings", "io", "context", "uuid", "declaredconsumes", "requestcontenttypevalue",
            "api", "declaredcontenttypes", "servermodule", "serverurl", "call", "timeout", "headers",
            "maxretries", "self", "requestcontenttype", "rawquery", "operationcookievaluere", "header",
            "statuscode", "rawbody", "params", "items", "multipart", "objectpairs", "formpairs", "calltimeout",
            "callmaxretries", "callheaders", "callrawquery", "url", "effectiverequestcontenttype",
            "cancellationtoken", "requestoptions", "deepobj", "chosen", "chosenconcrete", "resolved",
            "candidates", "indeclaredrange", "decode", "lasterror", "schemeauthenticators", "cookiename",
            "cookievalue", "cookiepairs", "entry", "task", "stream", "streamoptions", "chosenessence",
            "chosenslash", "config", "info", "resolvedcontenttype");

    /**
     * The name of an operation parameter. A name equal to an argument the generated operation adds
     * itself takes the descriptor's suffix, so a signature never declares one name twice.
     *
     * @param variableName how the run names a variable, for a language whose parameters are named so
     */
    public String parameterName(String name, UnaryOperator<String> variableName) {
        String result = casedParameterName(name, variableName);
        if (descriptor.injectedArguments().contains(result)) {
            result = result + descriptor.injectedArgumentSuffix();
        }
        return escapedParameterName(result);
    }

    private String casedParameterName(String name, UnaryOperator<String> variableName) {
        NamingConvention casing = descriptor.parameterCasing();
        if (casing == null) {
            return variableName.apply(name);
        }
        String cased = casing.apply(digitLeadingFallback(sanitizer.apply(name)));
        return reserved(cased) ? NamePipeline.escapeReserved(cased, descriptor) : cased;
    }

    private String escapedParameterName(String name) {
        return descriptor.escapesReservedParameters() && reserved(name)
                ? NamePipeline.escapeReserved(name, descriptor) : name;
    }

    /**
     * The name of a parameter that is an argument of the generated method (a path parameter or the
     * request body). A name that is an argument or a local of the operation in any of the twelve
     * languages takes the suffix here, so the public name is the same in all twelve (D347).
     *
     * @param parameterName the name {@link #parameterName} gave, which already has the suffix when
     *     the language's own list holds it
     */
    public String positionalName(String parameterName) {
        return INJECTED_WORDS.contains(word(parameterName))
                ? parameterName + descriptor.injectedArgumentSuffix() : parameterName;
    }

    /**
     * The members every Options object has of its own in one language or more, in the spelling of
     * {@link #INJECTED_WORDS}. A parameter of such a name takes the suffix in all twelve (D347).
     */
    private static final Set<String> OPTIONS_MEMBER_WORDS =
            Set.of("timeout", "headers", "maxretries", "rawquery", "cancellationtoken");

    private static String word(String name) {
        return Regexes.replaceAll(name.toLowerCase(Locale.ROOT), "[^a-z0-9]", "");
    }

    /**
     * The name of a parameter that is a member of the Options object (a query, header, cookie or
     * form parameter). A member is no variable of the operation, so the suffix
     * {@link #parameterName} added for an injected argument is taken off again (D347). Only a name
     * the Options object has of its own keeps the suffix, and takes it in every language.
     *
     * @param wireName the name the document gives the parameter
     * @param parameterName the name {@link #parameterName} gave
     * @param variableName how the run names a variable, for a language whose parameters are named so
     */
    public String optionsMemberName(String wireName, String parameterName, UnaryOperator<String> variableName) {
        String cased = casedParameterName(wireName, variableName);
        String plain = escapedParameterName(cased);
        String suffixed = escapedParameterName(cased + descriptor.injectedArgumentSuffix());
        if (OPTIONS_MEMBER_WORDS.contains(word(cased))) {
            return parameterName.equals(plain) ? suffixed : parameterName;
        }
        return parameterName.equals(suffixed) && descriptor.injectedArguments().contains(cased)
                ? plain : parameterName;
    }

    /**
     * The name of a parameter that is an argument of the generated method, and so a variable its body
     * reads (a path parameter or the request body). A language in which a leading underscore marks a
     * variable as unused declares an argument suffix, and a name that would start with one (a
     * reserved word escaped with a prefix) takes the suffix in its place: {@code quote_} (#366). A
     * property or an options key of the same name is no variable and keeps its spelling.
     */
    public String argumentName(String parameterName) {
        String suffix = descriptor.argumentSuffix();
        if (suffix == null || parameterName == null || !parameterName.startsWith("_")) {
            return parameterName;
        }
        String bare = Regexes.replaceFirst(parameterName, "^_+", "");
        return bare.isEmpty() ? parameterName : bare + suffix;
    }

    /**
     * An identifier whose first letter was lower-cased in front of an acronym: the parent generator
     * camel-cases an operation id with a lower-case first letter before it asks for its name, which
     * turns {@code STATUSR153} into {@code sTATUSR153}.
     */
    private static final Pattern LOWERED_ACRONYM = Pattern.compile("^[a-z][A-Z]{2,}.*");

    /**
     * Gives an acronym back the capital the parent generator lowered, so {@code sTATUSR153} is read
     * as the word {@code STATUSR153} and not as the word {@code s} followed by {@code TATUSR153}.
     * Every other casing already reads the acronym whole, so only snake case differs: it split the
     * word after its first letter ({@code s_tatusr153}).
     */
    static String restoreLoweredAcronym(String id) {
        return LOWERED_ACRONYM.matcher(id).matches()
                ? Character.toUpperCase(id.charAt(0)) + id.substring(1) : id;
    }

    /**
     * The method name of a sanitised operation id. A reserved or digit-leading id takes the
     * descriptor's prefix when it has one; otherwise a leading digit takes {@code n} and a reserved
     * word is escaped once cased.
     */
    public String methodName(String sanitizedId) {
        NamingConvention casing = descriptor.operationCasing();
        String prefix = descriptor.operationPrefix();
        String id = restoreLoweredAcronym(sanitizedId);
        if (prefix != null && (reserved(id) || Regexes.matches(id, "^\\d.*"))) {
            return casing.apply(prefix + id);
        }
        String cased = casing.apply(digitLeadingFallback(id));
        if (!reserved(cased) && !descriptor.reservedOperationNames().contains(cased)) {
            return cased;
        }
        String suffix = descriptor.operationEscapeSuffix();
        return suffix != null ? cased + suffix : NamePipeline.escapeReserved(cased, descriptor);
    }

    /** A method name with a raw-identifier marker taken off, for the type names built from it. */
    public static String operationTypeStem(String methodName) {
        return methodName.startsWith("r#") ? methodName.substring(2) : methodName;
    }

    /**
     * The stem of an operation's type names (its Options and Server classes), the same in every SDK:
     * the operation id in Pascal case. A keyword is never escaped here, because only the method name
     * collides with it.
     *
     * @param methodName the operation's method name, with any numeric suffix of a duplicate id
     * @param original the operation id as the document writes it, or null
     */
    public String operationTypeName(String methodName, @Nullable String original) {
        boolean unchanged = original != null && !original.isEmpty()
                && methodName(sanitizer.apply(original)).equals(methodName);
        return NamingConvention.PASCAL_CASE.apply(
                unchanged ? digitLeadingFallback(sanitizer.apply(original)) : operationTypeStem(methodName));
    }

    /**
     * The member name of one enum value outside the models: {@link NamePipeline#enumMember}, with the
     * descriptor's suffix for a name the enum type inherits.
     */
    public String enumMemberName(String value, boolean numeric) {
        PipelineInput run = input.get();
        String name = NamePipeline.enumMember(value, numeric, descriptor, run);
        // Outside the models a language without member-specific reserved words escapes a member
        // that is a reserved word in any letter case (Go's Max, C#'s Abstract).
        ModelDescriptor.CasingKind kind = ModelDescriptor.CasingKind.ENUM_MEMBER;
        if (!numeric && !value.isEmpty() && run.symbolName(value) == null && !descriptor.declaresReserved(kind)
                && descriptor.escapes(kind) && reserved(name)) {
            name = NamePipeline.escapeReserved(name, descriptor);
        }
        return descriptor.enumMemberClashes().contains(name) ? name + descriptor.enumMemberClashSuffix() : name;
    }

    /**
     * The SDK's own authenticator types, lower-cased with separators dropped. A security scheme
     * whose authenticator would take one of these names (a scheme called {@code api_key},
     * {@code basic} or {@code oauth2}) would redefine the SDK's own type or overwrite its file.
     */
    private static final Set<String> BUILT_IN_AUTHENTICATORS = Set.of(
            "authenticator", "baseauthenticator", "basicauthenticator", "bearerauthenticator",
            "digestauthenticator", "apikeyauthenticator", "challengeauthenticator",
            "httpawareauthenticator", "allofauthenticator", "allofhttpawareauthenticator",
            "alloftokenauthenticator", "compositeauthenticator", "noauthauthenticator",
            "oauth2authcodeauthenticator", "oauth2authorizationcodeauthenticator",
            "oauth2clientcredentialsauthenticator", "oauth2passwordauthenticator",
            "oauth2implicitauthenticator", "oauth2deviceauthorizationauthenticator",
            "openidconnectauthenticator");

    /**
     * The class stem of a security scheme's authenticator: the scheme name in Pascal case, followed
     * by {@code Scheme} when the authenticator would otherwise take the name of one of the SDK's own,
     * compared without case or separators so the file names cannot collide either.
     *
     * @param schemeName the name of the scheme under {@code components.securitySchemes}
     * @param flowSuffix the OAuth2 flow suffix ({@code ClientCredentials}), or empty
     */
    public static String schemeClassName(String schemeName, String flowSuffix) {
        String base = NamingConvention.PASCAL_CASE.apply(schemeName);
        String full = NOT_LOWER_ALPHANUMERIC
                .matcher((base + flowSuffix + "Authenticator").toLowerCase(Locale.ROOT))
                .replaceAll("");
        return BUILT_IN_AUTHENTICATORS.contains(full) ? base + "Scheme" : base;
    }

    /** The authenticator class of a security scheme and flow: {@code <stem><flow>Authenticator}. */
    public static String authenticatorClassName(String schemeName, String flowSuffix) {
        return schemeClassName(schemeName, flowSuffix) + flowSuffix + "Authenticator";
    }

    /**
     * The suffix an OAuth2 flow adds to the name of its authenticator class. A basic, bearer or API key
     * scheme has no flow and no suffix, and neither has a flow that is not one of the four.
     *
     * @param plain whether the scheme is basic, bearer or an API key
     * @param code whether the flow is the authorization code flow
     * @param password whether the flow is the password flow
     * @param flow the flow's name ({@code application}, {@code implicit}), or null
     */
    public static String flowSuffix(boolean plain, boolean code, boolean password, @Nullable String flow) {
        if (plain) {
            return "";
        }
        if (code) {
            return "AuthorizationCode";
        }
        if (password) {
            return "Password";
        }
        if ("application".equals(flow)) {
            return "ClientCredentials";
        }
        return "implicit".equals(flow) ? "Implicit" : "";
    }

    /**
     * The configured root-error prefix in the Pascal-case form every language names a type with:
     * surrounding whitespace dropped and the first letter capitalised, the rest kept as written so an
     * acronym survives. A blank value is the fallback.
     */
    public static String errorPrefix(String configured, String fallback) {
        String trimmed = configured.strip();
        if (trimmed.isEmpty()) {
            return fallback;
        }
        return Character.toUpperCase(trimmed.charAt(0)) + trimmed.substring(1);
    }

    /**
     * The name of the method that pages through an operation: its method name and the Pages suffix, in
     * snake case when the method name has an underscore. Empty for an operation with no name.
     */
    public static String pagesMethodName(@Nullable String method) {
        if (method == null || method.isEmpty()) {
            return "";
        }
        return method.contains("_") ? method + "_pages" : method + "Pages";
    }

    /**
     * The name of the method that returns the whole result of an operation: its method name and the language's
     * HTTP-info suffix. Empty for an operation with no name.
     */
    public static String httpInfoName(@Nullable String method, String suffix) {
        if (method == null || method.isEmpty()) {
            return "";
        }
        return method + suffix;
    }

    /**
     * The name of the method that streams an operation: its method name and the Stream suffix, in snake
     * case when the method name has an underscore. A trailing underscore escapes a reserved word and is
     * not part of the derived name. Empty for an operation with no name.
     */
    public static String streamMethodName(@Nullable String method) {
        if (method == null || method.isEmpty()) {
            return "";
        }
        String stem = Regexes.replaceAll(method, "_+$", "");
        return stem.contains("_") ? stem + "_stream" : stem + "Stream";
    }

    /**
     * The name of one variant of an operation's servers: the server's description in Pascal case, or
     * {@code Server<index>} when the description gives no legal name of its own.
     *
     * @param description the server description, may be {@code null}
     * @param index the server's position in the operation's list
     * @param earlier the names of the earlier variants
     * @param typeNames the plain enum type names of the operation
     */
    public static String serverVariantName(
            @Nullable String description, int index, Set<String> earlier, Set<String> typeNames) {
        String fromDescription = description == null || description.isBlank()
                ? ""
                : NamingConvention.PASCAL_CASE.apply(SYMBOLS.matcher(description).replaceAll("_").trim());
        if (!fromDescription.isEmpty()
                && Character.isLetter(fromDescription.charAt(0))
                && !earlier.contains(fromDescription)
                && !typeNames.contains(fromDescription)) {
            return fromDescription;
        }
        StringBuilder name = new StringBuilder("Server").append(index);
        while (earlier.contains(name.toString()) || typeNames.contains(name.toString())) {
            name.append(index);
        }
        return name.toString();
    }

    /**
     * The upper-snake constant name of a server variable's enum value: every run of characters outside
     * {@code [A-Za-z0-9]} becomes one underscore ({@code a&b} is {@code A_B}), a value with no letter or
     * digit takes {@link NamePipeline#emptyFallback}, and a name that starts with a number gets the
     * letter {@code N}. The name is not yet unique within its enum.
     */
    public static String serverEnumConstantName(String value) {
        String cleaned = OUTER_UNDERSCORES.matcher(SYMBOLS.matcher(value).replaceAll("_")).replaceAll("");
        if (cleaned.isEmpty()) {
            return value.isEmpty() ? "EMPTY" : NamePipeline.emptyFallback(value);
        }
        String name = NamingConvention.UPPER_SNAKE_CASE.apply(cleaned);
        return Character.isDigit(name.charAt(0)) ? "N" + name : name;
    }

    /**
     * The client's property for an API class: the class name without its {@code Api} suffix, in the
     * language's casing for such a property. A reserved word takes the language's escaped spelling, and a
     * word the descriptor lists takes the {@code Api} suffix.
     *
     * @param apiClassName the API class, such as {@code PetApi}
     * @param variableCasing the casing of a variable, used when the descriptor names none
     * @param isReserved whether the language reserves a word
     * @param escape the language's escaped spelling of a reserved word
     */
    public String clientPropertyName(String apiClassName, UnaryOperator<String> variableCasing,
            Predicate<String> isReserved, UnaryOperator<String> escape) {
        String name = clientGroupName(apiClassName, variableCasing);
        if (isReserved.test(name)) {
            return escape.apply(name);
        }
        return descriptor.clientPropertySuffixedWords().contains(name.toLowerCase(Locale.ROOT)) ? name + "Api" : name;
    }

    /** The unescaped name of an API class's group on the client, see {@link #clientPropertyName}. */
    private String clientGroupName(String apiClassName, UnaryOperator<String> variableCasing) {
        NamingConvention declared = descriptor.clientPropertyCasing();
        String stem = Regexes.replaceAll(apiClassName, "Api$", "");
        String raw = stem.isEmpty() ? "api" : stem;
        return declared != null ? declared.apply(raw) : variableCasing.apply(raw);
    }

    /**
     * The suffix of the client interface's accessor for an API class ({@code getPet}): the unescaped
     * group name with its first letter upper-cased.
     */
    public String clientAccessorSuffix(String apiClassName, UnaryOperator<String> variableCasing) {
        String name = clientGroupName(apiClassName, variableCasing);
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** The SDK's root error type: the configured prefix and the language's error suffix. */
    public static String rootErrorName(String prefix, String suffix) {
        return prefix + suffix;
    }

    /** The suffix of every SDK error class in all twelve languages. */
    public static final String ERROR_SUFFIX = "Exception";

    /** The class of a status error: the stem and the error suffix, so {@code InternalServerErrorException}. */
    public static String defaultStatusClassName(String stem, String suffix) {
        return stem + suffix;
    }

    /** {@link #defaultStatusClassName}, unless the language spells this status differently. */
    public String statusClassName(String stem, String suffix) {
        String renamed = descriptor.statusClassNames().get(stem);
        return renamed != null ? renamed : defaultStatusClassName(stem, suffix);
    }

    /**
     * The error class that carries a schema: the model name and the language's error suffix. When that
     * is the name of an error type the SDK declares itself (a schema {@code not_implemented} beside
     * {@code NotImplementedException}), the class takes {@code Model} before the suffix (D285).
     *
     * @param modelName the model's class name
     * @param suffix the language's error suffix
     * @param sdkErrorNames the error type names the SDK declares itself
     */
    public static String schemaErrorClassName(String modelName, String suffix, Set<String> sdkErrorNames) {
        String name = modelName + suffix;
        String stem = modelName;
        while (sdkErrorNames.contains(name)) {
            stem = stem + "Model";
            name = stem + suffix;
        }
        return name;
    }

    /** The file of a model or API class, without its extension: the class name in the file casing. */
    public String fileName(String className) {
        NamingConvention casing = descriptor.casing(ModelDescriptor.CasingKind.FILE);
        // A file named like its class keeps the class name as it is, suffixes and underscores included.
        String name = casing == NamingConvention.PASCAL_CASE ? className : casing.apply(className);
        if (descriptor.reservedFileNames().contains(name)) {
            return name + descriptor.reservedFileNameEscape();
        }
        int separator = name.lastIndexOf('_');
        if (separator >= 0 && descriptor.reservedFileSuffixes().contains(name.substring(separator + 1))) {
            return name + descriptor.reservedFileSuffixEscape();
        }
        return name;
    }

    /**
     * The folder of the models: the descriptor's layout when every placeholder of it is filled, else
     * the source folder and the model package. A layout that keeps a placeholder ({@code {package}})
     * describes the shared renderer's path only.
     *
     * @param expandedLayout the descriptor's layout with the run's placeholders filled
     */
    public static String modelFolder(String expandedLayout, String sourceFolder, String modelPackage) {
        if (!expandedLayout.isEmpty() && !expandedLayout.contains("{")) {
            return expandedLayout;
        }
        return sourceFolder + "/" + modelPackage.replace('.', '/');
    }

    /** A package below the SDK's root package as a path: {@code Acme\\Client\\Models} under its root is {@code Models}. */
    public static String subPath(String packageName, String rootPackage) {
        String path = Regexes.replaceAll(packageName.replace(rootPackage, ""), "[\\\\/.]", "/");
        return path.startsWith("/") ? path.substring(1) : path;
    }

    /**
     * The name of an inline enum, after its property and without the reserved-word escape of the
     * field: the {@code object} property's enum is {@code ObjectEnum}, not {@code _objectEnum}. The
     * wire name decides whether the property is reserved, so a property named {@code defaultValue}
     * on the wire keeps {@code DefaultValueEnum} under an escape that writes {@code default} as
     * {@code defaultValue}.
     *
     * @param wire the property's wire name
     * @param name the property's own name
     * @param pascalName the property's name in Pascal case
     */
    public String enumTypeName(String wire, String name, String pascalName) {
        String cased = NamePipeline.caseField(sanitizer.apply(wire), descriptor);
        boolean escaped = descriptor.declaresReserved(ModelDescriptor.CasingKind.FIELD)
                ? descriptor.reserved(ModelDescriptor.CasingKind.FIELD).contains(cased) : reserved(cased);
        String stem = escaped ? cased : name;
        String start = descriptor.invalidTypeStart();
        if (!start.isEmpty() && stem.startsWith(start)) {
            // A type name cannot start as this field does (a Ruby constant cannot start with an
            // underscore), so the enum class is the field name in the type casing.
            return descriptor.casing(ModelDescriptor.CasingKind.TYPE).apply(stem) + "Enum";
        }
        if (stem.startsWith("_") && descriptor.letterTypeNames()) {
            // A property with a leading underscore (__refvalue) would name the type __refvalueEnum;
            // a type name starts with a letter, so the property's Pascal-case form is used.
            return pascalName + "Enum";
        }
        if (escaped) {
            return descriptor.casing(ModelDescriptor.CasingKind.TYPE).apply(stem) + "Enum";
        }
        if (stem.indexOf('_') > 0) {
            // A snake-case field (action_type) names its enum as the declaration does, ActionTypeEnum.
            return pascalName + "Enum";
        }
        return Character.toUpperCase(stem.charAt(0)) + stem.substring(1) + "Enum";
    }

    /**
     * The type of an inline enum declared by a property of a model: nested in its owner, named after
     * it, or its own name, as the language declares inline enums.
     *
     * @param owner the owning model's class name
     * @param enumName the enum's own name
     */
    public String inlineEnumType(String owner, String enumName) {
        if (descriptor.nestsInlineEnums() && !descriptor.nestedEnumsBareInOwner()) {
            return owner + descriptor.nestingSeparator() + enumName;
        }
        if (descriptor.inlineEnumsInModel() || descriptor.typesInlineEnumArrays() || descriptor.inlineEnumsNamedByOwner()) {
            return owner + enumName;
        }
        return enumName;
    }

    /**
     * The inline enum type a default names, from the type the model declares for the field. An enum
     * nested in its owner is named through the owner outside the model's own body, unless the
     * declared type already carries the owner ({@code qualifiesOwnNestedTypes}) or the language
     * names it bare in its owner.
     *
     * @param owner the owning model's class name
     * @param declared the enum type as the model's field prints it
     */
    public String declaredInlineEnumType(String owner, String declared) {
        if (descriptor.nestsInlineEnums() && !descriptor.nestedEnumsBareInOwner()
                && !descriptor.qualifiesOwnNestedTypes()) {
            return owner + descriptor.nestingSeparator() + declared;
        }
        return declared;
    }

    /**
     * The import of a model class by the descriptor's import pattern. A name with a space is not a
     * class and is returned as it is.
     *
     * @param name the class name
     * @param modelPackage the model package
     * @param file the file the class is written to, asked for only when the pattern names it
     */
    public String modelImport(String name, String modelPackage, Supplier<String> file) {
        if (name.indexOf(' ') >= 0) {
            return name;
        }
        return descriptor.modelImport()
                .replace("{package}", modelPackage)
                .replace("{file}", file.get())
                .replace("{Name}", name);
    }
}

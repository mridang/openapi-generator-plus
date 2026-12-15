package io.github.mridang.codegen.generators;

import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import javax.annotation.Nullable;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ScalarDefaults;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.servers.ServerVariable;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.tags.Tag;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Comparator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.net.URI;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.EnumSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.text.StringEscapeUtils;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.config.GlobalSettings;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;
import org.openapitools.codegen.CodegenSecurity;
import org.openapitools.codegen.CodegenServer;
import org.openapitools.codegen.CodegenServerVariable;
import org.openapitools.codegen.CodegenType;
import org.openapitools.codegen.DefaultCodegen;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.meta.features.ClientModificationFeature;
import org.openapitools.codegen.meta.features.DataTypeFeature;
import org.openapitools.codegen.meta.features.DocumentationFeature;
import org.openapitools.codegen.meta.features.GlobalFeature;
import org.openapitools.codegen.meta.features.ParameterFeature;
import org.openapitools.codegen.meta.features.SchemaSupportFeature;
import org.openapitools.codegen.meta.features.SecurityFeature;
import org.openapitools.codegen.meta.features.WireFormatFeature;
import org.openapitools.codegen.utils.ModelUtils;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.github.mridang.codegen.SpecWarnings;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ImportPlanner;
import io.github.mridang.codegen.generators.model.DecidedTuple;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.Shape;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.PipelineInput;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeRef;
import io.github.mridang.codegen.generators.model.TypeNode;
import io.github.mridang.codegen.rules.ApplyReferenceOverridesRule;
import io.github.mridang.codegen.rules.ContentEncodingRule;
import io.github.mridang.codegen.rules.DropInternalOperationsRule;
import io.github.mridang.codegen.rules.MultipleSuccessResponsesRule;
import io.github.mridang.codegen.rules.InlinePathItemReferencesRule;
import io.github.mridang.codegen.rules.IgnoreReservedHeadersRule;
import io.github.mridang.codegen.rules.NormalizeConstRule;
import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import io.github.mridang.codegen.rules.NormalizeNullTypeRule;
import io.github.mridang.codegen.rules.NormalizePrefixItemsRule;
import io.github.mridang.codegen.rules.NormalizeTypeArrayRule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Abstract base for all twelve language code generators (Ruby,
 * Python, PHP, Java, Node/TypeScript, C#, Swift, Go, Kotlin,
 * Dart, Elixir, and Rust). Centralizes shared concerns that
 * every generated client needs: security scheme detection
 * across all OpenAPI auth types, global and per-operation
 * server configuration extraction, reserved-word loading from
 * classpath resources, and post-processing hooks for
 * operations, models, and enum values.
 *
 * <p>Subclasses declare their conventions by implementing the
 * abstract accessor methods ({@link #getVarCasing},
 * {@link #getOperationIdCasing}, {@link #getEnumCasing},
 * {@link #getFormatterDockerImage}, {@link #getFormatterCommands})
 * and optionally overriding hook methods with defaults
 * ({@link #getFilenameCasing}, {@link #getParamCasing},
 * {@link #getUniqueItemsSetType}, {@link #getArrayContainerPattern},
 * {@link #getEmptyEnumVarName}). Subclasses may also override
 * {@link #formatArrayType}, {@link #formatMapType},
 * {@link #getMapKeyType}, {@link #getMapDefaultValueType},
 * {@link #isNumericEnumDatatype}, and {@link #quoteEnumValue}.
 */
public abstract class AbstractBetterCodegen extends DefaultCodegen {

    private static final Logger LOGGER = LoggerFactory.getLogger(AbstractBetterCodegen.class);

    /** The descriptor's literal pattern of {@code kind} with {@code value} filled in, or null. */
    @Nullable
    private String descriptorLiteral(final Literal.Kind kind, final String value) {
        final ModelDescriptor descriptor = modelDescriptor();
        final String pattern = descriptor == null ? null : descriptor.literal(kind);
        return pattern == null ? null : pattern.replace("{0}", value);
    }

    /** The literal kind of an enum kind: the raw type a descriptor declares is keyed by it. */
    private static Literal.Kind literalKind(final EnumValueKind kind, final boolean isLong) {
        switch (kind) {
            case INTEGER:
                return isLong ? Literal.Kind.INT64 : Literal.Kind.INT32;
            case NUMBER:
                return Literal.Kind.FLOAT64;
            case BOOLEAN:
                return Literal.Kind.BOOL;
            case STRING:
            default:
                return Literal.Kind.STRING;
        }
    }

    /**
     * The base clause of an inline enum's class, from the descriptor: the kind recorded on the
     * property, or on its items for an array of an inline enum, and without a recorded kind an
     * integer or a string by the property's type.
     */
    private static String inlineEnumClause(final ModelDescriptor descriptor, final CodegenProperty property) {
        final CodegenProperty source =
                property.isContainer && property.items != null ? property.items : property;
        final Object recorded = source.vendorExtensions.get("enumValueKind");
        final Literal.Kind kind = recorded instanceof String
                ? literalKind(EnumValueKind.valueOf((String) recorded), source.isLong)
                : source.isInteger || source.isLong ? Literal.Kind.INT64 : Literal.Kind.STRING;
        return descriptor.enumClause(kind);
    }

    /** The swagger-parser system property that caps the code points of one YAML document. */
    static final String MAX_YAML_CODE_POINTS = "maxYamlCodePoints";

    /**
     * The cap the generator raises the limit to when the user has not set one: SnakeYAML's
     * default of 3 MB rejects large real specs such as the OpenAI API description (about 4 MB).
     */
    static final String MAX_YAML_CODE_POINTS_VALUE = "50000000";

    static {
        raiseYamlCodePointLimit();
    }

    /**
     * Raises the YAML code-point limit swagger-parser reads, unless the user set one already.
     * swagger-parser copies the property into a static options object once, when its
     * DeserializationUtils class loads, so a spec parsed before this class loads would freeze the
     * 3 MB default. The live options object is therefore raised too, not only the property.
     */
    static void raiseYamlCodePointLimit() {
        if (System.getProperty(MAX_YAML_CODE_POINTS) == null) {
            System.setProperty(MAX_YAML_CODE_POINTS, MAX_YAML_CODE_POINTS_VALUE);
            io.swagger.v3.parser.util.DeserializationUtils.getOptions()
                    .setMaxYamlCodePoints(Integer.valueOf(MAX_YAML_CODE_POINTS_VALUE));
        }
    }

    /** Default {@code errorPrefix}: the root error is OpenAPIException / OpenAPIError. */
    static final String DEFAULT_ERROR_PREFIX = "OpenAPI";

    private final Set<String> globalAuthOperationIds = new HashSet<>();

    /**
     * The method variants of an operation with several request media types (D261), keyed by the
     * plain variant that {@code fromOperation} returned, until {@code addOperationToGroup} adds them.
     */
    private final java.util.IdentityHashMap<CodegenOperation, List<MediaVariant>>
            pendingMediaVariants = new java.util.IdentityHashMap<>();

    /** Each method variant (D261) mapped to the plain variant it belongs to, until its fields are copied. */
    private final java.util.IdentityHashMap<CodegenOperation, CodegenOperation>
            mediaVariantPlains = new java.util.IdentityHashMap<>();

    /** Accumulates Options file metadata across per-tag postProcessOperationsWithModels calls. */
    private final List<Map<String, String>> accumulatedOptionsFiles = new ArrayList<>();

    /**
     * Output-relative POSIX paths of generator-produced files that the upstream
     * {@code DefaultGenerator} file manifest ({@code .openapi-generator/FILES}) does not
     * record correctly, populated during generation and reconciled into the manifest by
     * {@link #postProcess()}. Two cases land here:
     *
     * <ul>
     *   <li><b>Relocated type-signature files</b> (e.g. {@code .rbs}). Upstream records each
     *       generated file at the path it was first written to (under the source root, e.g.
     *       {@code lib/}); the relocation in {@link #moveToSignatureDir} runs afterwards and
     *       never updates the in-memory list, so the manifest names the pre-move {@code lib/}
     *       path while the file actually lives under {@code sig/}. The stale source-root entry
     *       is tracked in {@link #staleManifestSourcePaths} so it can be dropped.</li>
     *   <li><b>Side-channel writes</b> that bypass the manifest entirely — the per-scheme
     *       authenticator source files and their signature companions are written through the
     *       codegen's own {@code writeFile} rather than upstream's template-to-file path, so
     *       they never reach the {@code files} list at all.</li>
     * </ul>
     *
     * <p>A consumer's prune step that diffs tracked files against the manifest treats any such
     * file as an orphan and deletes it. {@link #postProcess()} adds these paths to the manifest
     * (and removes the stale source-root entries) so the files are correctly recognised as
     * generated.
     */
    private final Set<String> extraManifestFiles = new LinkedHashSet<>();

    /**
     * Output-relative POSIX source-root paths (e.g. {@code lib/.../foo.rbs}) that the upstream
     * manifest still lists for files {@link #moveToSignatureDir} has since relocated under the
     * signature directory. {@link #postProcess()} removes these stale entries from the manifest.
     */
    private final Set<String> staleManifestSourcePaths = new LinkedHashSet<>();

    /**
     * Set of schema names declared with {@code unevaluatedProperties: false} (OAS 3.1 /
     * JSON Schema 2020-12). Populated by {@link #fromModel(String, Schema)} and consumed
     * by {@link #postProcessModels(ModelsMap)} to set the
     * {@code isUnevaluatedPropertiesFalse} flag on each {@link ModelMap} so per-language
     * templates can emit strict-mode deserializers that reject unknown JSON keys. Gap AX.1.
     */
    private final Set<String> unevaluatedPropertiesFalseSchemas = new HashSet<>();

    /**
     * Names of models that are themselves enums. Populated by
     * {@link #fromModel(String, Schema)} (which runs for every model before any
     * post-processing) and consumed by {@link #needsTypeDecorator(CodegenProperty)}
     * and the property decorator pass to distinguish a property whose
     * {@code complexType} references a named enum from one that references a
     * class. A referenced enum has {@code prop.isEnum == false} but its
     * {@code complexType} names an enum model, so the plain {@code !prop.isEnum}
     * check is insufficient to suppress class-only decorators (e.g. the
     * class-transformer {@code @Type(() => X)} decorator, which requires a class
     * constructor and breaks on enums).
     */
    private final Set<String> enumModelNames = new HashSet<>();

    protected boolean hasBasicAuth;
    protected boolean hasBearerAuth;
    /** A scheme is {@code type: http, scheme: digest} (RFC 7616, D192). */
    protected boolean hasDigestAuth;
    protected boolean hasApiKeyAuth;

    /**
     * Names of API-key headers harvested from {@code securitySchemes} with
     * {@code type=apiKey, in=header}. Per-language redirect loops merge these
     * into their static sensitive-header allowlist (Authorization, Cookie,
     * Proxy-Authorization) so cross-origin redirects strip caller-provided
     * API-key headers even when the key is not named "Authorization".
     */
    protected final java.util.LinkedHashSet<String> apiKeyHeaderNames = new java.util.LinkedHashSet<>();

    /**
     * snake_case module stems of the per-scheme authenticators generated by
     * {@link #generatePerSchemeAuthenticators} (e.g. {@code
     * admin_basic_authenticator}). Exposed to templates as {@code
     * perSchemeAuthModules} (a list of {@code {module: stem}}) so a language
     * that needs an explicit module manifest — Rust's {@code auth/mod.rs} —
     * can declare each generated file. Populated during preprocessing, before
     * supporting files render, so the (mutable) list the template holds is
     * fully populated by render time. Split by directory: non-OAuth schemes
     * land in the auth dir, OAuth schemes in the auth/oauth subdir.
     */
    protected final List<Map<String, String>> perSchemeAuthModules = new ArrayList<>();

    /** OAuth per-scheme authenticator module stems (auth/oauth subdir). See {@link #perSchemeAuthModules}. */
    protected final List<Map<String, String>> perSchemeOAuthModules = new ArrayList<>();

    protected boolean hasOAuth2ClientCredentials;
    protected boolean hasOAuth2Password;
    protected boolean hasOAuth2AuthorizationCode;
    protected boolean hasOAuth2Implicit;
    /** A scheme declares the OpenAPI 3.2 device authorization flow (RFC 8628, D191). */
    protected boolean hasOAuth2DeviceAuthorization;
    protected boolean hasOpenIdConnect;
    protected boolean hasAnyOAuth2;
    protected boolean generateTests;
    protected boolean generateUnitTests;
    protected boolean generateExamples;

    /**
     * Initializes shared codegen defaults by clearing the
     * inherited type and import mappings so that each language
     * subclass starts from a clean slate, and hides the
     * generation timestamp to keep output deterministic. A language that declares a
     * {@link #modelDescriptor()} gets its reserved words from it, so it declares them as data only.
     */
    @SuppressFBWarnings(
            value = {"CT_CONSTRUCTOR_THROW", "MC_OVERRIDABLE_METHOD_CALL_IN_CONSTRUCTOR"},
            justification = "The descriptor hook returns constant data and the constructor cannot be finalised early")
    protected AbstractBetterCodegen() {
        super();
        typeMapping.clear();
        importMapping.clear();
        hideGenerationTimestamp = true;
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            reservedWords = new HashSet<>(descriptor.reserved());
            applyTypeVocabulary(descriptor);
        }

        cliOptions.add(CliOption.newString("clientClassName",
                "Name of the generated API client class (default: Client).")
                .defaultValue("Client"));
        cliOptions.add(CliOption.newString("errorPrefix",
                "Prefix of the root error type every SDK error descends from. The "
                        + "language's own suffix is appended, so the default yields "
                        + "OpenAPIException or OpenAPIError (default: OpenAPI).")
                .defaultValue(DEFAULT_ERROR_PREFIX));
        cliOptions.add(CliOption.newString("envVarPrefix",
                "Prefix of the environment variables each security scheme credential may "
                        + "default from; a variable is {PREFIX}_{FIELD} in upper snake case "
                        + "(default: the API title without a trailing SDK, else API).")
                .defaultValue(""));
        cliOptions.add(CliOption.newBoolean("generateTests",
                "Whether to generate the full test suite — spec-independent unit "
                        + "tests plus the petstore-coupled API/model tests used to "
                        + "validate the generator against the golden fixtures. Off by default, "
                        + "so a client generated from any other spec ships no petstore-coupled "
                        + "test (default: false).")
                .defaultValue("false"));
        cliOptions.add(CliOption.newBoolean("generateUnitTests",
                "Whether to generate only the spec-independent unit tests "
                        + "(serializer, transport, header-selector, configuration, "
                        + "client) that compile against any generated SDK. Real "
                        + "clients enable this to ship a harmonized unit-test suite "
                        + "without the petstore-coupled tests (default: false).")
                .defaultValue("false"));
        cliOptions.add(new CliOption("exposedExtensions",
                "Comma-separated vendor extension names (each starting with x-) of an operation "
                        + "that the SDK documents on the operation (default: none)."));
        cliOptions.add(CliOption.newBoolean("generateExamples",
                "Whether to generate examples/quickstart, one complete program that "
                        + "builds a client, calls one operation and closes the client, "
                        + "built by the SDK's own Makefile target. A real client opts in "
                        + "when it is ready to keep the directory (default: false).")
                .defaultValue("false"));

        cliOptions.add(CliOption.newString("sseTerminator",
                "The data value that ends a server-sent event stream when it arrives and "
                        + "is not delivered, such as [DONE]. Printable ASCII without quotes, "
                        + "backslashes or braces (default: none).")
                .defaultValue(""));

        cliOptions.add(CliOption.newString("pagination",
                "Whether to detect paged list operations and generate a <operation>Pages method for each: "
                        + "auto or off (default: auto).")
                .defaultValue("auto"));
        cliOptions.add(CliOption.newString("paginationOverrides",
                "A JSON object that maps an operation id to none, or to {style, requestParam, "
                        + "responseProperty, itemsProperty} with the style token or link. It beats a vendor "
                        + "hint and inference for that operation (default: none).")
                .defaultValue(""));

        modifyFeatureSet(features -> features

                // --- SecurityFeature ---
                .securityFeatures(EnumSet.of(
                        SecurityFeature.BasicAuth,
                        SecurityFeature.BearerToken,
                        SecurityFeature.ApiKey,
                        SecurityFeature.OAuth2_Implicit,
                        SecurityFeature.OAuth2_Password,
                        SecurityFeature.OAuth2_ClientCredentials,
                        SecurityFeature.OAuth2_AuthorizationCode,
                        SecurityFeature.OpenIDConnect
                        // SecurityFeature.SignatureAuth,        // not implemented
                        // SecurityFeature.AWSV4Signature        // not implemented
                        ))

                // --- GlobalFeature ---
                .globalFeatures(EnumSet.of(
                        GlobalFeature.Host,
                        GlobalFeature.BasePath,
                        GlobalFeature.Info,
                        GlobalFeature.ExternalDocumentation,
                        GlobalFeature.MultiServer,
                        GlobalFeature.ParameterizedServer,
                        GlobalFeature.ParameterStyling
                        // GlobalFeature.Schemes,               // OAS 2.0 only
                        // GlobalFeature.PartialSchemes,         // OAS 2.0 only
                        // GlobalFeature.Consumes,               // OAS 2.0 only
                        // GlobalFeature.Produces,               // OAS 2.0 only
                        // GlobalFeature.Examples,               // not implemented
                        // GlobalFeature.XMLStructureDefinitions, // not implemented
                        // GlobalFeature.Callbacks,              // not implemented
                        // GlobalFeature.LinkObjects             // not implemented
                        ))

                // --- ParameterFeature (all supported) ---
                .parameterFeatures(EnumSet.of(
                        ParameterFeature.Path,
                        ParameterFeature.Query,
                        ParameterFeature.Header,
                        ParameterFeature.Body,
                        ParameterFeature.FormUnencoded,
                        ParameterFeature.FormMultipart,
                        ParameterFeature.Cookie))

                // --- WireFormatFeature ---
                .wireFormatFeatures(EnumSet.of(
                        WireFormatFeature.JSON
                        // WireFormatFeature.XML,               // not implemented
                        // WireFormatFeature.PROTOBUF,           // not implemented
                        // WireFormatFeature.Custom              // not implemented
                        ))

                // --- DocumentationFeature ---
                // .documentationFeatures(EnumSet.of(
                //     DocumentationFeature.Readme,             // not generated
                //     DocumentationFeature.Model,              // not generated
                //     DocumentationFeature.Api                 // not generated
                // ))

                // --- DataTypeFeature ---
                .dataTypeFeatures(EnumSet.of(
                        DataTypeFeature.Int32,
                        DataTypeFeature.Int64,
                        DataTypeFeature.Float,
                        DataTypeFeature.Double,
                        DataTypeFeature.Decimal,
                        DataTypeFeature.String,
                        DataTypeFeature.Byte,
                        DataTypeFeature.Binary,
                        DataTypeFeature.Boolean,
                        DataTypeFeature.Date,
                        DataTypeFeature.DateTime,
                        DataTypeFeature.Password,
                        DataTypeFeature.File,
                        DataTypeFeature.Uuid,
                        DataTypeFeature.Array,
                        DataTypeFeature.Object,
                        DataTypeFeature.Maps,
                        DataTypeFeature.Enum,
                        DataTypeFeature.ArrayOfEnum,
                        DataTypeFeature.ArrayOfModel,
                        DataTypeFeature.ArrayOfCollectionOfPrimitives,
                        DataTypeFeature.ArrayOfCollectionOfModel,
                        DataTypeFeature.ArrayOfCollectionOfEnum,
                        DataTypeFeature.MapOfEnum,
                        DataTypeFeature.MapOfModel,
                        DataTypeFeature.MapOfCollectionOfPrimitives,
                        DataTypeFeature.MapOfCollectionOfModel,
                        DataTypeFeature.MapOfCollectionOfEnum,
                        DataTypeFeature.Null,
                        DataTypeFeature.AnyType
                        // DataTypeFeature.Custom,              // not implemented
                        // DataTypeFeature.CollectionFormat,     // not implemented
                        // DataTypeFeature.CollectionFormatMulti // not implemented
                        ))

                // --- SchemaSupportFeature ---
                .schemaSupportFeatures(EnumSet.of(
                        SchemaSupportFeature.Simple,
                        SchemaSupportFeature.Composite,
                        SchemaSupportFeature.Polymorphism,
                        SchemaSupportFeature.Union,
                        SchemaSupportFeature.oneOf,
                        SchemaSupportFeature.anyOf,
                        SchemaSupportFeature.allOf
                        // SchemaSupportFeature.not             // not implemented
                        ))

                // --- ClientModificationFeature ---
                .clientModificationFeatures(EnumSet.of(
                        ClientModificationFeature.BasePath,
                        ClientModificationFeature.UserAgent,
                        ClientModificationFeature.Authorizations
                        // ClientModificationFeature.MockServer // not implemented
                        )));
    }

    /**
     * Strategy for handling all-uppercase identifiers (e.g.
     * {@code HTTP_METHOD}, {@code MAX_RETRIES}) when applying
     * variable name casing. Different languages treat these
     * differently: Java preserves them as constants, Ruby
     * lowercases first to avoid constant treatment, and most
     * other languages simply apply casing directly.
     */
    protected enum UppercaseIdentifierStrategy {
        /** Always apply {@link #getVarCasing()} directly (default for most languages). */
        APPLY_CASING {
            @Override
            String apply(String name, NamingConvention casing) {
                return casing.apply(name);
            }
        },
        /**
         * If the input matches {@code ^[A-Z0-9_]*$}, return
         * it as-is to preserve intentional constant naming
         * (used by Java).
         */
        PRESERVE {
            @Override
            String apply(String name, NamingConvention casing) {
                if (name.matches("^[A-Z0-9_]*$")) {
                    return name;
                }
                return casing.apply(name);
            }
        },
        /**
         * If the input matches {@code ^[A-Z_]*$}, lowercase it
         * first to avoid Ruby's underscore helper treating it
         * as a constant (used by Ruby).
         */
        LOWERCASE_FIRST {
            @Override
            String apply(String name, NamingConvention casing) {
                if (name.matches("^[A-Z_]*$")) {
                    return casing.apply(name.toLowerCase(Locale.ROOT));
                }
                return casing.apply(name);
            }
        };

        abstract String apply(String name, NamingConvention casing);
    }

    /**
     * The declaration of how this language's models look, read by the shared model generator, or
     * {@code null} for a language whose model decisions are not on the shared generator yet. A
     * language that returns one takes its name casing, reserved words, reserved-word escape and
     * shadowed built-ins from it, and declares none of them in its own class. It is called from
     * the constructor, so it returns a constant and reads no instance state.
     *
     * @return the language's descriptor, or {@code null}
     */
    @Nullable
    protected ModelDescriptor modelDescriptor() {
        return null;
    }

    /**
     * The openapi-generator type keys ({@link DefaultCodegen#getSchemaType} returns one for every
     * primitive schema) and the scalar kind each one is. A language with a model descriptor gets
     * its type mapping from this table and its scalar texts, so it registers no type itself.
     */
    private static final Map<String, TypeNode.ScalarKind> SCALAR_TYPE_KEYS = Map.ofEntries(
            Map.entry("string", TypeNode.ScalarKind.STRING),
            Map.entry("char", TypeNode.ScalarKind.STRING),
            Map.entry("boolean", TypeNode.ScalarKind.BOOL),
            Map.entry("int", TypeNode.ScalarKind.INT32),
            Map.entry("integer", TypeNode.ScalarKind.INT32),
            Map.entry("long", TypeNode.ScalarKind.INT64),
            Map.entry("short", TypeNode.ScalarKind.INT16),
            Map.entry("float", TypeNode.ScalarKind.FLOAT32),
            Map.entry("double", TypeNode.ScalarKind.FLOAT64),
            Map.entry("number", TypeNode.ScalarKind.NUMBER),
            Map.entry("decimal", TypeNode.ScalarKind.DECIMAL),
            Map.entry("BigDecimal", TypeNode.ScalarKind.DECIMAL),
            Map.entry("date", TypeNode.ScalarKind.DATE),
            Map.entry("DateTime", TypeNode.ScalarKind.DATE_TIME),
            Map.entry("date-time", TypeNode.ScalarKind.DATE_TIME),
            Map.entry("time", TypeNode.ScalarKind.TIME),
            Map.entry("duration", TypeNode.ScalarKind.DURATION),
            Map.entry("ipv4", TypeNode.ScalarKind.IPV4),
            Map.entry("ipv6", TypeNode.ScalarKind.IPV6),
            Map.entry("UUID", TypeNode.ScalarKind.UUID),
            Map.entry("URI", TypeNode.ScalarKind.URI),
            Map.entry("ByteArray", TypeNode.ScalarKind.BYTES),
            Map.entry("byte", TypeNode.ScalarKind.BYTES),
            Map.entry("binary", TypeNode.ScalarKind.BINARY),
            Map.entry("file", TypeNode.ScalarKind.BINARY),
            Map.entry("object", TypeNode.ScalarKind.OBJECT),
            Map.entry("AnyType", TypeNode.ScalarKind.ANY));

    /** The openapi-generator type key of each string format a descriptor may name in {@code formats}. */
    private static final Map<String, String> FORMAT_TYPE_KEYS = Map.of("email", "Email");

    /** The openapi-generator key of each container. */
    private static final Map<ModelDescriptor.Container, String> CONTAINER_TYPE_KEYS = Map.of(
            ModelDescriptor.Container.LIST, "array",
            ModelDescriptor.Container.SET, "set",
            ModelDescriptor.Container.MAP, "map");

    /**
     * Fills the type mapping, the import mapping, the container instantiations and the language
     * primitives from a descriptor: every scalar key takes the descriptor's text for its kind, and
     * every container key the descriptor's container name.
     */
    private void applyTypeVocabulary(final ModelDescriptor descriptor) {
        for (final Map.Entry<String, TypeNode.ScalarKind> key : SCALAR_TYPE_KEYS.entrySet()) {
            if (!key.getValue().optional() || descriptor.declaresScalar(key.getValue())) {
                typeMapping.put(key.getKey(), descriptor.scalarText(key.getValue()));
            }
        }
        for (final Map.Entry<ModelDescriptor.Container, String> key : CONTAINER_TYPE_KEYS.entrySet()) {
            final String name = descriptor.containerName(key.getKey());
            if (name != null) {
                typeMapping.put(key.getValue(), name);
            }
            final String instantiation = descriptor.instantiation(key.getKey());
            if (instantiation != null) {
                instantiationTypes.put(key.getValue(), instantiation);
            }
        }
        for (final Map.Entry<String, String> format : descriptor.formats().entrySet()) {
            final String key = FORMAT_TYPE_KEYS.get(format.getKey());
            if (key == null) {
                throw new IllegalStateException(descriptor.language() + ": no type key for format " + format.getKey());
            }
            typeMapping.put(key, format.getValue());
        }
        if (descriptor.declaredFreeFormObject() != null) {
            typeMapping.put("object", descriptor.declaredFreeFormObject());
        }
        typeMapping.putAll(descriptor.extraTypes());
        if (descriptor.declaresTypes()) {
            // A language that declares its types also maps the collection names and the date
            // spellings the shared registrations know, and treats every printed text as a primitive.
            typeMapping.putAll(DescriptorTypes.typeMapping(descriptor));
            instantiationTypes.putAll(DescriptorTypes.instantiationTypes(descriptor));
            languageSpecificPrimitives = DescriptorTypes.primitives(descriptor);
        }
        if (descriptor.modelImport().isEmpty()) {
            // A language with a model import pattern resolves the imports of its types through
            // importsFor, so an import mapping would make the generator skip a model that has the
            // name of a mapped type (a model named DateTime for AwareDatetime).
            importMapping.putAll(descriptor.importFor());
        }
        if (!descriptor.primitives().isEmpty()) {
            languageSpecificPrimitives = new HashSet<>(descriptor.primitives());
        }
    }

    /**
     * Adds the descriptor's imports for a model's own kind: a discriminator, and a union, which
     * also imports each container its variants print (a {@code List<byte[]>} variant appears only
     * in the union's type tokens, so no property brings its import).
     */
    private void addModelRoleImports(final CodegenModel model) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            return;
        }
        if (model.discriminator != null) {
            model.imports.addAll(descriptor.imports(ModelDescriptor.ImportRole.DISCRIMINATED_MODEL));
        }
        if (!model.oneOf.isEmpty() || !model.anyOf.isEmpty()) {
            model.imports.addAll(descriptor.imports(ModelDescriptor.ImportRole.UNION_MODEL));
            final Set<String> containers = new HashSet<>();
            for (final ModelDescriptor.Container container : ModelDescriptor.Container.values()) {
                final String name = descriptor.containerName(container);
                if (name != null) {
                    containers.add(name);
                }
            }
            final Set<String> variants = new HashSet<>(model.oneOf);
            variants.addAll(model.anyOf);
            for (final String variant : variants) {
                final java.util.regex.Matcher token = IDENTIFIER_TOKEN.matcher(variant);
                while (token.find()) {
                    if (containers.contains(token.group())) {
                        model.imports.add(token.group());
                    }
                }
            }
        }
    }

    /** One identifier inside a printed type. */
    private static final Pattern IDENTIFIER_TOKEN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** Adds the descriptor's enum imports to an enum model and to a model with an inline enum property. */
    private void addEnumRoleImports(final ModelsMap objs) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            return;
        }
        final List<String> imports = descriptor.imports(ModelDescriptor.ImportRole.ENUM_MODEL);
        for (final ModelMap modelMap : objs.getModels()) {
            final CodegenModel model = modelMap.getModel();
            if (model.isEnum) {
                model.imports.addAll(imports);
            }
            for (final CodegenProperty property : model.vars) {
                if (property.isEnum) {
                    model.imports.addAll(imports);
                }
            }
        }
    }

    /** A descriptor pattern as a {@link String#format} template, its hole the given argument. */
    private static String formatTemplate(final String pattern, final String argument) {
        return pattern.replace("%", "%%").replace("{0}", argument);
    }

    /** The language's descriptor, for a decision that only a migrated language takes from it. */
    private ModelDescriptor requireModelDescriptor(final String what) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            throw new IllegalStateException(getName() + " declares no " + what + " and no model descriptor");
        }
        return descriptor;
    }

    /**
     * Fills the layout placeholders of a descriptor pattern: {@code {package}} and
     * {@code {packageName}} (the configured package, or the descriptor's default package when none
     * is configured), {@code {packagePath}} (that package with slashes), {@code {modelPackage}} and
     * {@code {sourceFolder}}. Any other text, {@code {0}} included, is kept.
     *
     * @param pattern the descriptor pattern
     * @return the pattern with its layout placeholders filled
     */
    protected final String expandModelLayout(final String pattern) {
        return expandModelFolder(pattern).replace("{package}", configuredPackage());
    }

    /**
     * Fills the placeholders of a model folder: {@link #expandModelLayout} without {@code {package}},
     * which in a descriptor's layout names the models package of the shared renderer.
     */
    private String expandModelFolder(final String pattern) {
        final String pkg = configuredPackage();
        return pattern.replace("{packagePath}", pkg.replace('.', '/'))
                .replace("{packageName}", pkg)
                .replace("{modelPackage}", modelPackage)
                .replace("{sourceFolder}", getSourceFolder());
    }

    /** The configured {@code packageName}, or the descriptor's default package when none is set. */
    private String configuredPackage() {
        final Object configured = additionalProperties.get("packageName");
        final ModelDescriptor descriptor = modelDescriptor();
        return configured != null ? String.valueOf(configured)
                : descriptor == null ? "" : descriptor.packageDefault();
    }

    /**
     * Returns the naming convention for variable and property
     * names in this language (e.g. CAMEL_CASE for Java,
     * SNAKE_CASE for Python). A language with a model descriptor
     * takes its field casing.
     */
    protected NamingConvention getVarCasing() {
        return requireModelDescriptor("variable casing").casing(ModelDescriptor.CasingKind.FIELD);
    }

    /**
     * Returns the naming convention for operation ID method
     * names in this language (e.g. CAMEL_CASE for Java,
     * SNAKE_CASE for Python).
     */
    protected abstract NamingConvention getOperationIdCasing();

    /**
     * Returns the naming convention for enum constant names
     * in this language (e.g. UPPER_SNAKE_CASE for Java,
     * PASCAL_CASE for C#). A language with a model descriptor
     * takes its enum member casing.
     */
    protected NamingConvention getEnumCasing() {
        return requireModelDescriptor("enum casing").casing(ModelDescriptor.CasingKind.ENUM_MEMBER);
    }

    /**
     * Returns the Docker image used to run the code formatter
     * for this language (e.g. "eclipse-temurin:17-jdk" for
     * Java, "python:3-slim" for Python).
     */
    protected abstract String getFormatterDockerImage();

    /**
     * Returns the shell commands to run inside the formatter
     * Docker container. Commands are joined with {@code &&}
     * and executed via {@code sh -c}.
     */
    protected abstract String[] getFormatterCommands();

    /**
     * Returns the naming convention for source file names, or
     * null if filenames match class names. Override in languages
     * like Python (SNAKE_CASE) or TypeScript (KEBAB_CASE). A
     * language with a model descriptor takes its file casing.
     */
    @Nullable protected NamingConvention getFilenameCasing() {
        final ModelDescriptor descriptor = modelDescriptor();
        // A file named like its class (PascalCase) needs no casing step.
        return descriptor == null || descriptor.casing(ModelDescriptor.CasingKind.FILE) == NamingConvention.PASCAL_CASE
                ? null : descriptor.casing(ModelDescriptor.CasingKind.FILE);
    }

    /**
     * Returns the naming convention for method parameter names,
     * or null if parameters use the same convention as variables.
     * Override in languages like TypeScript or C# where param
     * casing differs from property casing.
     */
    @Nullable protected NamingConvention getParamCasing() {
        return null;
    }

    /**
     * Returns the set container type prefix for unique-item
     * arrays (e.g. {@code "LinkedHashSet<"} for Java, "set[" for
     * Python), or null if the language does not support set
     * types.
     */
    @Nullable protected String getUniqueItemsSetType() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.uniqueItemsField() != null) {
            return descriptor.uniqueItemsField().replace("{0}", "$1");
        }
        if (descriptor == null || descriptor.setPattern() == null) {
            return null;
        }
        final String pattern = descriptor.setPattern();
        if (!closesLikeTheList(descriptor)) {
            // The set closes with other text than the list ([..] and MapSet.t(..)), so the whole
            // list type is rewritten, with the item captured by getArrayContainerPattern.
            return pattern.replace("$", "\\$").replace("{0}", "$1");
        }
        return pattern.substring(0, pattern.indexOf("{0}"));
    }

    /** True when the set pattern's closing text after the item is the list pattern's. */
    private static boolean closesLikeTheList(final ModelDescriptor descriptor) {
        final String list = descriptor.listPattern();
        final String set = String.valueOf(descriptor.setPattern());
        return list.substring(list.indexOf("{0}") + 3).equals(set.substring(set.indexOf("{0}") + 3));
    }

    /**
     * Returns the regex pattern matching the array container
     * prefix in type declarations. Used to replace array types
     * with set types for unique-item properties.
     */
    protected String getArrayContainerPattern() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            return "^List<";
        }
        if (descriptor.uniqueItemsField() == null
                && (descriptor.setPattern() == null || closesLikeTheList(descriptor))) {
            return "^List<";
        }
        final String list = descriptor.listPattern();
        final int hole = list.indexOf("{0}");
        return "^" + Pattern.quote(list.substring(0, hole)) + "(.+)"
                + Pattern.quote(list.substring(hole + "{0}".length())) + "$";
    }

    /**
     * Returns the enum constant name used for empty string
     * values. Most languages use "EMPTY"; override for
     * PascalCase languages like TypeScript ("Empty").
     */
    protected String getEmptyEnumVarName() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor == null ? "EMPTY" : descriptor.emptyEnumMember();
    }

    /**
     * Returns the quote character used in generated string
     * literals for this language (either single or double
     * quote). Defaults to double-quote; languages that use
     * single-quote (Python, Dart, PHP, Node, Ruby) override.
     */
    protected char getQuoteChar() {
        final ModelDescriptor descriptor = modelDescriptor();
        final String literal = descriptor == null ? null : descriptor.literal(Literal.Kind.STRING);
        // The quote is the character that opens the descriptor's string literal pattern.
        if (literal == null) {
            return '"';
        }
        final int hole = literal.indexOf("{0}");
        return hole < 1 ? '"' : literal.charAt(hole - 1);
    }

    /**
     * Returns whether the quote character should be escaped
     * with a backslash or stripped from input. Defaults to
     * {@code true} (escape). Override to return {@code false}
     * for languages that strip quotation marks.
     */
    protected boolean shouldEscapeQuotationMark() {
        return true;
    }

    /**
     * Whether this language ships the optional OpenTelemetry adapter built on the call hook.
     * The templates read it as {@code hasOpenTelemetryAdapter} so one README section can show
     * the adapter or, where the language has no stable OpenTelemetry API, the recipe.
     *
     * @return true for the languages with an adapter, false (the default) for the recipe languages
     */
    protected boolean hasOpenTelemetryAdapter() {
        return false;
    }

    private static final Pattern MAVEN_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]*");

    /** Whether a version is a semantic version (semver.org), as npm, pub, Cargo, SwiftPM, Hex and NuGet read it. */
    public static boolean isSemver(final String version) {
        final int plus = version.indexOf('+');
        final String withoutBuild = plus < 0 ? version : version.substring(0, plus);
        if (plus >= 0 && !dotSeparatedIdentifiers(version.substring(plus + 1), "-")) {
            return false;
        }
        final int dash = withoutBuild.indexOf('-');
        final String core = dash < 0 ? withoutBuild : withoutBuild.substring(0, dash);
        if (dash >= 0 && !dotSeparatedIdentifiers(withoutBuild.substring(dash + 1), "-")) {
            return false;
        }
        final String[] parts = core.split("\\.", -1);
        if (parts.length != 3) {
            return false;
        }
        for (final String part : parts) {
            if (part.isEmpty() || !part.chars().allMatch(Character::isDigit)
                    || (part.length() > 1 && part.charAt(0) == '0')) {
                return false;
            }
        }
        return true;
    }

    /** Whether a version is a PEP 440 public version, as PyPI reads it. */
    public static boolean isPep440(final String version) {
        int pos = digitsEnd(version, 0);
        if (pos == 0) {
            return false;
        }
        while (pos + 1 < version.length() && version.charAt(pos) == '.' && isAsciiDigit(version.charAt(pos + 1))) {
            pos = digitsEnd(version, pos + 1);
        }
        if (version.startsWith("rc", pos) || version.startsWith("a", pos) || version.startsWith("b", pos)) {
            final int letters = version.startsWith("rc", pos) ? 2 : 1;
            final int end = digitsEnd(version, pos + letters);
            if (end == pos + letters) {
                return false;
            }
            pos = end;
        }
        for (final String segment : new String[] {".post", ".dev"}) {
            if (version.startsWith(segment, pos)) {
                final int end = digitsEnd(version, pos + segment.length());
                if (end == pos + segment.length()) {
                    return false;
                }
                pos = end;
            }
        }
        return pos == version.length();
    }

    /**
     * The index just past the run of ASCII digits that starts at {@code from}; {@code from} itself when
     * there is none. A linear scan, so PEP 440 checks a long version without recursing per segment.
     */
    private static int digitsEnd(final String text, final int from) {
        int i = from;
        while (i < text.length() && isAsciiDigit(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isAsciiDigit(final char c) {
        return c >= '0' && c <= '9';
    }

    /** Whether a version is a Maven version string, as a Maven or Gradle artifact takes it. */
    public static boolean isMavenVersion(final String version) {
        return MAVEN_PATTERN.matcher(version).matches();
    }

    /** Whether a version is a RubyGems version, as a gem takes it. */
    public static boolean isGemVersion(final String version) {
        final int dash = version.indexOf('-');
        final String release = dash < 0 ? version : version.substring(0, dash);
        if (dash >= 0) {
            final String suffix = version.substring(dash + 1);
            if (suffix.isEmpty() || !allMatch(suffix, ".-")) {
                return false;
            }
        }
        final String[] parts = release.split("\\.", -1);
        if (parts[0].isEmpty() || !parts[0].chars().allMatch(Character::isDigit)) {
            return false;
        }
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].isEmpty() || !allMatch(parts[i], "")) {
                return false;
            }
        }
        return true;
    }

    /** Whether text is one or more dot-separated, non-empty identifiers of ASCII letters, digits and {@code extra}. */
    private static boolean dotSeparatedIdentifiers(final String text, final String extra) {
        for (final String identifier : text.split("\\.", -1)) {
            if (identifier.isEmpty() || !allMatch(identifier, extra)) {
                return false;
            }
        }
        return true;
    }

    /** Whether every character of text is an ASCII letter, an ASCII digit or one of {@code extra}. */
    private static boolean allMatch(final String text, final String extra) {
        return text.chars().allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z') || extra.indexOf(c) >= 0);
    }

    /**
     * The version a package or artifact is published under. An option the caller set wins. When
     * the option is absent the document's {@code info.version} is used if the ecosystem accepts it
     * ({@code accepts}); otherwise the fallback is used and a warning names the option to set.
     *
     * @param optionKey the option that carries the version, for example {@code packageVersion}
     * @param fallback the version used when neither the option nor the document gives one
     * @param accepts whether the ecosystem accepts a version string
     * @return the resolved version, also stored under {@code optionKey}
     */
    protected final String versionFromOptionOrSpec(
            final String optionKey, final String fallback, final Predicate<String> accepts) {
        final Object explicit = additionalProperties.get(optionKey);
        if (explicit != null) {
            return explicit.toString();
        }
        String resolved = fallback;
        final String fromSpec = RawSpecReader.infoVersion(getInputSpec());
        if (fromSpec != null) {
            if (accepts.test(fromSpec)) {
                resolved = fromSpec;
            } else {
                LOGGER.warn(
                        "Spec warning at #/info/version: '{}' is not a version this SDK accepts;"
                                + " the default {} is used. Set {} to choose one.",
                        fromSpec, fallback, optionKey);
            }
        }
        additionalProperties.put(optionKey, resolved);
        return resolved;
    }

    /**
     * Processes user-supplied additional properties after the
     * codegen options are resolved. Enables post-process file
     * hooks, clears default supporting files so subclasses
     * control which files are emitted, and reads the
     * {@code generateTests} and {@code clientClassName} options.
     */
    @Override
    public void processOpts() {
        sdkOwnNameCache = null;
        // A schema used only by a multipart or form request body is a model the shared graph declares and
        // other models extend (a oneOf parent of a variant). The generator's default drops it from the
        // model list, leaving the subtypes with no parent to compile against, so every model is kept.
        if (GlobalSettings.getProperty(CodegenConstants.SKIP_FORM_MODEL) == null) {
            GlobalSettings.setProperty(CodegenConstants.SKIP_FORM_MODEL, "false");
        }
        final List<String> mappings = unsupportedMappings();
        if (!mappings.isEmpty()) {
            LOGGER.warn(UNSUPPORTED_MAPPINGS_WARNING, String.join(", ", mappings));
        }
        super.processOpts();
        // The keyword warnings and the $defs hoist must see the document before the stock
        // 3.1 normaliser rebuilds array schemas (D184).
        openapiNormalizer().putIfAbsent("NORMALIZER_CLASS", io.github.mridang.codegen.PreNormalizer.class.getName());
        setEnablePostProcessFile(true);
        supportingFiles.clear();

        if (additionalProperties.containsKey("generateTests")) {
            generateTests =
                    Boolean.parseBoolean(additionalProperties.get("generateTests").toString());
        }
        additionalProperties.put("generateTests", generateTests);
        additionalProperties.put("builtin", builtinSpellings(Set.of()));

        if (additionalProperties.containsKey("generateUnitTests")) {
            generateUnitTests =
                    Boolean.parseBoolean(additionalProperties.get("generateUnitTests").toString());
        }
        additionalProperties.put("generateUnitTests", generateUnitTests);
        additionalProperties.put("emitUnitTests", emitUnitTests());
        additionalProperties.put("hasOpenTelemetryAdapter", hasOpenTelemetryAdapter());

        if (additionalProperties.containsKey("generateExamples")) {
            generateExamples =
                    Boolean.parseBoolean(additionalProperties.get("generateExamples").toString());
        }
        additionalProperties.put("generateExamples", generateExamples);

        final Object terminator = additionalProperties.get("sseTerminator");
        final String sseTerminator = terminator == null ? "" : terminator.toString();
        if (!sseTerminator.matches("[ -~&&[^\"'\\\\{}$#]]*")) {
            throw new IllegalArgumentException("sseTerminator must be printable ASCII without"
                    + " quotes, backslashes, braces, $ or #: " + sseTerminator);
        }
        additionalProperties.put("sseTerminator", sseTerminator);
        additionalProperties.put("hasSseTerminator", !sseTerminator.isEmpty());
        processPaginationOptions();

        getPropertyOrDefault("clientClassName", "Client");

        /* The root error type is named from this prefix plus each language's
           own suffix (OpenAPIException, OpenAPIError), so no one client's name
           is baked into every SDK. File names and snake/kebab identifiers need
           the other casings; derive them once here so all twelve agree. The
           snake form splits an acronym off the word before it: OpenAPI ->
           open_api, Zitadel -> zitadel. */
        final String errorPrefix = errorPrefix(getPropertyOrDefault("errorPrefix", DEFAULT_ERROR_PREFIX));
        additionalProperties.put("safeHttpMethods", List.copyOf(new TreeSet<>(SAFE_HTTP_METHODS)));
        additionalProperties.put(
                "idempotentHttpMethods", List.copyOf(new TreeSet<>(IDEMPOTENT_HTTP_METHODS)));
        additionalProperties.put("errorPrefix", errorPrefix);
        additionalProperties.put("errorPrefixSnake", NamingConvention.SNAKE_CASE.apply(errorPrefix));
        additionalProperties.put("errorPrefixKebab", NamingConvention.KEBAB_CASE.apply(errorPrefix));

        /* Every package manifest used to declare MIT as a literal, whatever the
           package was actually licensed under — Zitadel's Ruby SDK shipped a
           gemspec saying MIT alongside an Apache-2.0 LICENSE file. The value is
           an SPDX identifier, and licenseUrl is derived from it for the manifests
           that want a link rather than an identifier. */
        licenseIdExplicit = additionalProperties.get("licenseId") != null;
        licenseUrlExplicit = additionalProperties.get("licenseUrl") != null;
        final String licenseId = getPropertyOrDefault("licenseId", "MIT");
        if (licenseIdExplicit) {
            getPropertyOrDefault("licenseUrl", "https://opensource.org/licenses/" + licenseId);
        }

        for (SupportingFileSpec spec : getSupportingFileSpecs()) {
            supportingFiles.add(
                    new SupportingFile(spec.template(), spec.folder(), spec.outputName()));
        }
    }

    /**
     * Declarative list of supporting files to register during
     * {@link #processOpts()}. Subclasses override this hook to
     * eliminate boilerplate {@code supportingFiles.add(new
     * SupportingFile(...))} calls. The default is an empty list.
     *
     * <p>This hook is invoked at the end of the base
     * {@code processOpts()} after subclass-specific property
     * resolution has completed in {@code super.processOpts()};
     * however, because the subclass override of
     * {@code processOpts} calls {@code super.processOpts()}
     * first, any fields the subclass computes in its own
     * {@code processOpts} body must be resolved <em>before</em>
     * the {@code super} call if they are referenced from this
     * method. Conditional or imperative supporting files (e.g.
     * those gated by {@code generateTests} or computed from
     * resolved options) should remain in the subclass
     * {@code processOpts} body.
     *
     * @return list of supporting file specifications to
     *     register; empty by default
     */
    protected List<SupportingFileSpec> getSupportingFileSpecs() {
        return List.of();
    }

    /**
     * The one line logged when typeMappings or importMappings is set (D221). Neither option is
     * supported: a type the caller substitutes cannot be tested by the generated suites or kept
     * the same in all twelve SDKs.
     */
    static final String UNSUPPORTED_MAPPINGS_WARNING =
            "typeMappings and importMappings are not supported and the generated SDK may not build"
                    + " or round-trip with them (D221): {}";

    /**
     * Names the typeMappings and importMappings entries the caller set, as {@code typeMappings
     * key=value} in key order: every entry of this generator's maps that a freshly constructed
     * generator of the same class does not have. A generator that cannot be constructed again
     * (no public no-argument constructor) reports nothing.
     *
     * @return the entries the caller set, empty when neither option is used
     */
    List<String> unsupportedMappings() {
        final AbstractBetterCodegen defaults;
        try {
            defaults = getClass().getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return List.of();
        }
        final List<String> found = new ArrayList<>();
        addChangedMappings("typeMappings", defaults.typeMapping(), typeMapping(), found);
        addChangedMappings("importMappings", defaults.importMapping(), importMapping(), found);
        return found;
    }

    private static void addChangedMappings(
            final String option,
            final Map<String, String> defaults,
            final Map<String, String> actual,
            final List<String> found) {
        for (final Map.Entry<String, String> entry : new java.util.TreeMap<>(actual).entrySet()) {
            if (!Objects.equals(defaults.get(entry.getKey()), entry.getValue())) {
                found.add(option + " " + entry.getKey() + "=" + entry.getValue());
            }
        }
    }

    /**
     * Hands the templates the example operation: the first operation, in the order the
     * documents are generated, that needs no path, query, header, cookie or body parameter and
     * no security, is not a stream operation and is not deprecated (an example must not teach a deprecated call, and the
     * deprecation linters of several languages reject one). It is exposed as {@code exampleOperation} (the operation itself, so a
     * template reads {@code operationId} and {@code vendorExtensions.op.signatureArgs} from it),
     * {@code exampleOperationApi} (the name of its API group), {@code exampleOperationGroup} (the
     * operations map of that group, for a template that needs a per-language field of it) and {@code hasExampleOperation}.
     * When no operation qualifies, {@code hasExampleOperation} is false and the quickstart
     * builds the client and closes it.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        CodegenOperation example = null;
        String exampleApi = null;
        Object exampleGroup = null;
        final Object apiInfo = objs.get("apiInfo");
        if (apiInfo instanceof Map) {
            final Object apis = ((Map<String, Object>) apiInfo).get("apis");
            if (apis instanceof List) {
                for (final Object api : (List<Object>) apis) {
                    final Object operations = ((Map<String, Object>) api).get("operations");
                    if (!(operations instanceof Map)) {
                        continue;
                    }
                    final Object list = ((Map<String, Object>) operations).get("operation");
                    if (!(list instanceof List)) {
                        continue;
                    }
                    for (final Object candidate : (List<Object>) list) {
                        final CodegenOperation op = (CodegenOperation) candidate;
                        if (example == null && needsNoInput(op)) {
                            example = op;
                            exampleGroup = operations;
                            exampleApi = String.valueOf(((Map<String, Object>) operations).get("baseName"));
                            if ("null".equals(exampleApi)) {
                                exampleApi = String.valueOf(((Map<String, Object>) api).get("baseName"));
                            }
                        }
                    }
                }
            }
        }
        final Object models = objs.get("models");
        if (models instanceof List) {
            objs.putAll(RoundTripSchemas.describe(openAPI, (List<ModelMap>) models));
        }
        objs.put("hasExampleOperation", example != null);
        if (example != null) {
            objs.put("exampleOperation", example);
            objs.put("exampleOperationApi", exampleApi);
            objs.put("exampleOperationGroup", exampleGroup);
        }
        return super.postProcessSupportingFileData(objs);
    }

    private static boolean needsNoInput(final CodegenOperation op) {
        final boolean security = op.authMethods != null && !op.authMethods.isEmpty();
        final boolean required = op.requiredParams != null && !op.requiredParams.isEmpty();
        return !security && !required && op.bodyParam == null && !op.isDeprecated && !hasStreamMethod(op);
    }

    /** Whether the operation has a stream method, so the buffered call a quickstart makes does not apply to it. */
    @SuppressWarnings("unchecked")
    private static boolean hasStreamMethod(final CodegenOperation op) {
        final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get(OP_DECORATOR_NS);
        return decorators instanceof Map
                && Boolean.TRUE.equals(((Map<String, Object>) decorators).get("hasStreamMethod"));
    }

    /**
     * Whether to emit the spec-independent unit tests (serializer,
     * transport, header-selector, configuration, client). These
     * compile against any generated SDK because they reference only
     * runtime plumbing, never spec-derived models or APIs. They are
     * emitted both for the full golden suite ({@code generateTests})
     * and for real clients that opt in via {@code generateUnitTests}.
     *
     * @return {@code true} when the spec-independent unit tests should be emitted
     */
    protected boolean emitUnitTests() {
        return generateTests || generateUnitTests;
    }

    /**
     * Specification for a supporting file to register. Used by
     * {@link #getSupportingFileSpecs()} as a lightweight
     * data-carrier alternative to constructing
     * {@link SupportingFile} instances directly. Implemented as
     * a plain final class (rather than a record) because the
     * project targets Java 11.
     */
    protected static final class SupportingFileSpec {
        private final String template;
        private final String folder;
        private final String outputName;

        /**
         * Creates a new specification for a supporting file.
         *
         * @param template   the Mustache template name
         * @param folder     the destination sub-folder relative to the output dir
         * @param outputName the generated file name
         */
        public SupportingFileSpec(String template, String folder, String outputName) {
            this.template = template;
            this.folder = folder;
            this.outputName = outputName;
        }

        /** Returns the Mustache template name. */
        public String template() {
            return template;
        }

        /** Returns the destination sub-folder relative to the output dir. */
        public String folder() {
            return folder;
        }

        /** Returns the generated file name. */
        public String outputName() {
            return outputName;
        }
    }

    /**
     * The stock generator writes no file for a schema whose name is a type key (a schema named
     * {@code DateTime}) when the mapped type (the language's date-time text) has an import mapping,
     * for it takes the schema as a type to replace by an external one. A schema the document
     * declares is a model of its own, so such an import mapping is dropped; the language still
     * resolves the import of the type text through its own import table.
     */
    private void generateModelsNamedLikeTypeKeys(final OpenAPI openAPI) {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        for (final String name : openAPI.getComponents().getSchemas().keySet()) {
            final String mapped = typeMapping.get(name);
            if (mapped != null && importMapping.containsKey(mapped)) {
                importMapping.remove(mapped);
            }
        }
    }

    /**
     * Processes the parsed OpenAPI document after it is loaded.
     * Detects all security scheme types, registers supporting
     * files for auth, generates per-scheme authenticator
     * classes, extracts server configuration, and optionally
     * writes test fixtures when test generation is enabled.
     */
    @Override
    public void processOpenAPI(OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        generating = true;
        generateModelsNamedLikeTypeKeys(openAPI);
        resolveServerUrls(openAPI);
        // Before any normalisation rule synthesises a oneOf: the warning is about
        // the spec as written, not about the unions the generator adds itself.
        warnAmbiguousOneOfs(openAPI);
        additionalProperties.put(
                "appNameBase",
                appNameBase(openAPI.getInfo() == null ? null : openAPI.getInfo().getTitle()));
        putInfoMetadata(openAPI.getInfo());
        responseSummaries = RawSpecReader.responseSummaries(getInputSpec());
        discriminatorDefaults = RawSpecReader.discriminatorDefaults(getInputSpec());
        computeSchemeEnvVars(openAPI);
        // Webhooks are out of scope (S11); the stock generator would write each one into an API
        // class as an ordinary operation and overwrite the untagged operations of the document.
        if (openAPI.getWebhooks() != null && !openAPI.getWebhooks().isEmpty()) {
            LOGGER.warn(
                    "Spec warning: webhooks ({}) are not supported and are ignored, pointer"
                            + " #/webhooks.",
                    String.join(", ", openAPI.getWebhooks().keySet()));
            openAPI.setWebhooks(null);
        }
        applyDeclaredLicense(openAPI.getInfo() == null ? null : openAPI.getInfo().getLicense());
        // $id references: the reader inlined a copy of each referenced component, so the named
        // component is restored at each location the document as written references it.
        RawSpecReader.restoreSchemaIdReferences(openAPI, getInputSpec());
        io.github.mridang.codegen.SpecPreChecks.run(openAPI, LOGGER);
        io.github.mridang.codegen.SpecPreChecks.clear(openAPI);
        new InlinePathItemReferencesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // D156: the summary and description written beside a $ref override the target's text.
        new ApplyReferenceOverridesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // A described reference to an enum, list, map or free-form component is that schema, not an empty class.
        new io.github.mridang.codegen.rules.CopyAnnotatedReferencesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new NormalizeNullTypeRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // A union member that is a reference with sibling keywords is the bare reference (RC-3).
        new io.github.mridang.codegen.rules.NormalizeUnionMemberRefRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // An anyOf of untyped branches (anyOf: [{}, null]) is the untyped nullable schema.
        new io.github.mridang.codegen.rules.CollapseUntypedAnyOfRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new NormalizeTypeArrayRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // The parser reads `additionalProperties: false` as a boolean schema; the rules below and
        // every generator test for a closed model need it as Boolean.FALSE.
        new io.github.mridang.codegen.rules.NormalizeBooleanAdditionalPropertiesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new io.github.mridang.codegen.rules.NormalizePatternPropertiesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new NormalizeConstRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new IgnoreReservedHeadersRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new NormalizeIntegerWidthRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // Gap AZ — degrade OAS 3.1 `prefixItems` tuple arrays to plain
        // array-of-Object before the rest of the pipeline inspects schemas.
        // See NormalizePrefixItemsRule for the chosen cross-language strategy.
        // The normaliser drops prefixItems before this point, so the tuple components are taken
        // back from the document as written (RawSpecReader.tupleComponents), then the rule runs.
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            openAPI.getComponents().getSchemas().putAll(
                    RawSpecReader.tupleComponents(getInputSpec()));
            // D188: a tuple declared inline in a component's property becomes a named component
            // <Owner><Property> that the property refers to, as the components above do.
            RawSpecReader.hoistInlineTuples(openAPI.getComponents().getSchemas(), getInputSpec());
        }
        // #305: an inline composed property the inliner named after its owner and property must not
        // overwrite a component the document wrote whose model name it shares (after camel-casing).
        new io.github.mridang.codegen.rules.DisambiguateCollidingModelNamesRule(
                RawSpecReader.componentNames(getInputSpec()), this::toModelName)
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new NormalizePrefixItemsRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // Normalize OAS 3.1 `contentEncoding`/`contentMediaType` onto the OAS
        // 3.0 `format: byte` / `format: binary` machinery the rest of the
        // generator understands. Applied unconditionally (mirroring the prefix-
        // items and internal-operation rules) rather than gated on a custom
        // normalizer key, so e.g. `contentEncoding: base64` decodes to bytes.
        new ContentEncodingRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // Drop {{x-internal: true}} operations from the SDK generator's
        // view. Chasm still sees the full spec (it loads the file directly);
        // only the codegen-side document is pruned so transport-test
        // endpoints baked into the petstore spec don't generate junk SDK
        // methods. No-op when the spec contains no x-internal operations.
        new DropInternalOperationsRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // F1062 — an operation with several distinct 2xx schemas gets a synthesised
        // oneOf result union plus a status-to-variant mapping (see
        // MultipleSuccessResponsesRule); single-schema operations are untouched.
        new MultipleSuccessResponsesRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        detectSecuritySchemes(openAPI);
        final List<Map<String, Object>> sharedClientSchemes = schemeCredentials(openAPI);
        additionalProperties.put("clientSchemes", sharedClientSchemes);
        additionalProperties.put("hasClientSchemes", !sharedClientSchemes.isEmpty());
        final List<Map<String, Object>> sharedSchemeDescriptions = schemeDescriptions(openAPI);
        additionalProperties.put("securitySchemeDescriptions", sharedSchemeDescriptions);
        additionalProperties.put("hasSecuritySchemeDescriptions", !sharedSchemeDescriptions.isEmpty());
        additionalProperties.put("hasBasicAuth", hasBasicAuth);
        additionalProperties.put("hasBearerAuth", hasBearerAuth);
        additionalProperties.put("hasDigestAuth", hasDigestAuth);
        additionalProperties.put("hasApiKeyAuth", hasApiKeyAuth);
        final List<Map<String, Object>> apiKeyHeaderNamesList = new ArrayList<>();
        for (final String name : apiKeyHeaderNames) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("name", name);
            final String lowered = name.toLowerCase(java.util.Locale.ROOT);
            // Both keys are populated because templates across the 12 langs
            // settled on different spellings — Kotlin/Java use {{lowerName}},
            // Python/Dart/Ruby/PHP/Rust/Elixir use {{nameLower}}. Keep both
            // in sync so any template renders the right header literal.
            entry.put("lowerName", lowered);
            entry.put("nameLower", lowered);
            apiKeyHeaderNamesList.add(entry);
        }
        additionalProperties.put("apiKeyHeaderNames", apiKeyHeaderNamesList);
        additionalProperties.put("hasApiKeyHeaderNames", !apiKeyHeaderNamesList.isEmpty());
        additionalProperties.put("hasOAuth2ClientCredentials", hasOAuth2ClientCredentials);
        additionalProperties.put("hasOAuth2Password", hasOAuth2Password);
        additionalProperties.put("hasOAuth2AuthorizationCode", hasOAuth2AuthorizationCode);
        additionalProperties.put("hasOAuth2Implicit", hasOAuth2Implicit);
        additionalProperties.put("hasOAuth2DeviceAuthorization", hasOAuth2DeviceAuthorization);
        additionalProperties.put("hasOpenIdConnect", hasOpenIdConnect);
        additionalProperties.put("hasAnyOAuth2", hasAnyOAuth2);
        // Expose the (still-empty) mutable list before supporting files are
        // registered/rendered; generatePerSchemeAuthenticators populates it
        // below and the template sees the filled list at render time.
        additionalProperties.put("perSchemeAuthModules", perSchemeAuthModules);
        additionalProperties.put("perSchemeOAuthModules", perSchemeOAuthModules);
        registerAuthSupportingFiles();
        generatePerSchemeAuthenticators(openAPI);
        processServers(openAPI);
        putShadowableBuiltinTypes(openAPI);
        if (generateTests) {
            writeTestFixtures();
        }
    }

    /**
     * Extracts global server definitions from the OpenAPI spec
     * and populates template properties for server selection
     * code generation. Sets {@code hasServers} and
     * {@code serverConfigs} in additional properties so
     * templates can render server URL constants and variable
     * substitution logic.
     */
    private void processServers(OpenAPI openAPI) {
        final List<Server> servers = openAPI.getServers();
        if (servers == null || servers.isEmpty()) {
            additionalProperties.put("hasServers", false);
            return;
        }
        additionalProperties.put("hasServers", true);

        final List<Map<String, Object>> serverList = new ArrayList<>();
        for (int i = 0; i < servers.size(); i++) {
            final Server server = servers.get(i);
            final Map<String, Object> serverMap = new HashMap<>();
            serverMap.put("serverIndex", String.valueOf(i));
            serverMap.put("serverUrl", Optional.ofNullable(server.getUrl()).orElse(""));
            serverMap.put("serverDescription", server.getDescription());
            // OpenAPI 3.2 Server `name` (D153), carried by the 3.2 loader because the model has
            // no field for it; null for a server without one and for every 3.0 or 3.1 document.
            final Object name = server.getExtensions() == null
                    ? null
                    : server.getExtensions().get(OpenApi32ParserExtension.SERVER_NAME);
            serverMap.put("serverName",
                    name instanceof String && !((String) name).isBlank() ? name : null);

            final boolean hasVariables =
                    Optional.ofNullable(server.getVariables())
                            .filter(v -> !v.isEmpty())
                            .isPresent();
            serverMap.put("hasVariables", hasVariables);
            if (hasVariables) {
                final List<Map<String, Object>> varList = new ArrayList<>();
                for (Map.Entry<String, ServerVariable> varEntry :
                        server.getVariables().entrySet()) {
                    final ServerVariable sv = varEntry.getValue();
                    final Map<String, Object> varMap = new HashMap<>();
                    varMap.put("varName", varEntry.getKey());
                    varMap.put("varDefault", sv.getDefault());
                    varMap.put("varDescription", sv.getDescription());
                    Optional.ofNullable(sv.getEnum())
                            .filter(e -> !e.isEmpty())
                            .ifPresentOrElse(
                                    enumValues -> {
                                        varMap.put("hasEnumValues", true);
                                        varMap.put("varEnumValues", enumValues);
                                    },
                                    () -> varMap.put("hasEnumValues", false));
                    varList.add(varMap);
                }
                serverMap.put("serverVariables", varList);
            }
            serverList.add(serverMap);
        }
        final boolean anyServerHasVariables =
                serverList.stream().anyMatch(s -> Boolean.TRUE.equals(s.get("hasVariables")));
        additionalProperties.put("hasAnyServerVariables", anyServerHasVariables);
        additionalProperties.put("serverConfigs", serverList);
    }

    /**
     * Scans the OpenAPI components for security scheme
     * definitions and sets the corresponding boolean flags
     * (basic, bearer, API key, each OAuth2 flow, OpenID
     * Connect). These flags drive conditional template
     * rendering and supporting-file registration downstream.
     */
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only constants")
    private void detectSecuritySchemes(OpenAPI openAPI) {
        if (openAPI.getComponents() == null
                || openAPI.getComponents().getSecuritySchemes() == null) {
            return;
        }
        for (Map.Entry<String, SecurityScheme> entry :
                openAPI.getComponents().getSecuritySchemes().entrySet()) {
            final SecurityScheme scheme = entry.getValue();
            if (scheme.getType() == SecurityScheme.Type.HTTP) {
                if ("basic".equalsIgnoreCase(scheme.getScheme())) {
                    hasBasicAuth = true;
                } else if ("bearer".equalsIgnoreCase(scheme.getScheme())) {
                    hasBearerAuth = true;
                } else if ("digest".equalsIgnoreCase(scheme.getScheme())) {
                    hasDigestAuth = true;
                }
            } else if (scheme.getType() == SecurityScheme.Type.APIKEY) {
                hasApiKeyAuth = true;
                if (scheme.getIn() == SecurityScheme.In.HEADER
                        && scheme.getName() != null
                        && !scheme.getName().isEmpty()) {
                    // Case-insensitive dedupe: HTTP header names are
                    // case-insensitive per RFC 7230, so X-Token and x-token
                    // collapse into a single entry. First seen wins.
                    final String candidate = scheme.getName();
                    boolean dup = false;
                    for (final String existing : apiKeyHeaderNames) {
                        if (existing.equalsIgnoreCase(candidate)) {
                            dup = true;
                            break;
                        }
                    }
                    if (!dup) {
                        apiKeyHeaderNames.add(candidate);
                    }
                }
            } else if (scheme.getType() == SecurityScheme.Type.OAUTH2
                    && hasDeviceFlow(entry.getKey())) {
                hasOAuth2DeviceAuthorization = true;
            }
            if (scheme.getType() == SecurityScheme.Type.OAUTH2
                    && scheme.getFlows() != null) {
                if (scheme.getFlows().getClientCredentials() != null) {
                    hasOAuth2ClientCredentials = true;
                }
                if (scheme.getFlows().getPassword() != null) {
                    hasOAuth2Password = true;
                }
                if (scheme.getFlows().getAuthorizationCode() != null) {
                    hasOAuth2AuthorizationCode = true;
                }
                if (scheme.getFlows().getImplicit() != null) {
                    hasOAuth2Implicit = true;
                }
            } else if (scheme.getType() == SecurityScheme.Type.OPENIDCONNECT) {
                hasOpenIdConnect = true;
            }
        }
        hasAnyOAuth2 =
                hasOAuth2ClientCredentials
                        || hasOAuth2Password
                        || hasOAuth2AuthorizationCode
                        || hasOAuth2Implicit
                        || hasOAuth2DeviceAuthorization;
    }

    /** Whether the named scheme declares a device authorization flow in the raw document (D191). */
    private boolean hasDeviceFlow(String schemeName) {
        final RawSpecReader.RawSecurityScheme raw = rawSecuritySchemes().get(schemeName);
        return raw != null && raw.hasDeviceFlow();
    }

    /** Environment variable of every credential field of every scheme (F862). */
    private List<Map<String, Object>> schemeEnvVars = new ArrayList<>();

    /**
     * Computes once, for all twelve languages, the environment variable each credential field of
     * each security scheme may default from, and exposes it as the {@code securitySchemeEnvVars}
     * additional property (scheme id, field, upper snake field and variable name) with
     * {@code envVarPrefix} and {@code hasSecuritySchemeEnvVars}. The prefix is the
     * {@code envVarPrefix} option, else the API title without a trailing SDK (the same in every
     * language, unlike a package name), else {@code API}. {@code envBaseUrlVariable} and
     * {@code envTokenVariable} name the host and token variables every quickstart and README reads.
     * {@link #baseSchemeContext} hands each scheme's own entries to its template as {@code envVars}.
     */
    private void computeSchemeEnvVars(OpenAPI openAPI) {
        final Map<String, List<String>> fieldsByScheme = new LinkedHashMap<>();
        if (openAPI.getComponents() != null
                && openAPI.getComponents().getSecuritySchemes() != null) {
            for (final Map.Entry<String, SecurityScheme> entry :
                    openAPI.getComponents().getSecuritySchemes().entrySet()) {
                final List<SchemeAuthSpec> specs = buildSchemeAuthSpecs(entry.getKey(), entry.getValue());
                if (specs.isEmpty()) {
                    continue;
                }
                final Set<String> fields = new LinkedHashSet<>();
                for (final SchemeAuthSpec spec : specs) {
                    for (final String name : spec.paramNames()) {
                        if (!"host".equals(name)) {
                            fields.add(name);
                        }
                    }
                }
                fieldsByScheme.put(entry.getKey(), new ArrayList<>(fields));
            }
        }
        final Object configured = additionalProperties.get("envVarPrefix");
        final String candidate =
                configured != null && !configured.toString().isBlank()
                        ? configured.toString()
                        : String.valueOf(additionalProperties.getOrDefault("appNameBase", ""));
        final String prefix = EnvVarNames.prefix(candidate);
        schemeEnvVars = EnvVarNames.compute(prefix, fieldsByScheme);
        additionalProperties.put("envVarPrefix", prefix);
        additionalProperties.put("envBaseUrlVariable", EnvVarNames.baseUrlVariable(prefix));
        additionalProperties.put("envTokenVariable", EnvVarNames.tokenVariable(prefix));
        additionalProperties.put("securitySchemeEnvVars", schemeEnvVars);
        additionalProperties.put("hasSecuritySchemeEnvVars", !schemeEnvVars.isEmpty());
    }

    // =========================================================================
    // Auth directory / filename contracts — implemented by each language
    // =========================================================================

    /**
     * Returns the relative path (from the output root) of the auth source
     * directory for this language; e.g. {@code "src/main/java/com/example/auth"}.
     */
    protected abstract String getAuthDir();

    /**
     * Returns the relative path (from the output root) of the OAuth2/OIDC
     * sub-directory. The default implementation appends {@code "oauth"} to
     * {@link #getAuthDir()}; languages with a different OAuth directory
     * (e.g. Swift's {@code "OAuth"}) override this method.
     */
    protected String getOAuthDir() {
        return Path.of(getAuthDir(), "oauth").toString();
    }

    /**
     * Converts a well-known snake_case file stem (e.g. {@code "basic_authenticator"})
     * to the full language-specific filename including extension
     * (e.g. {@code "BasicAuthenticator.java"}, {@code "basic_authenticator.py"}).
     *
     * <p>PascalCase languages should use {@link #pascalAuthFilename} to
     * handle the OAuth2 / OpenId naming quirks correctly.
     */
    protected abstract String toAuthFilename(String stem);

    private static final Map<String, String> PASCAL_STEM_LOOKUP = buildPascalStemLookup();

    @SuppressFBWarnings(value = "HARD_CODE_PASSWORD",
            justification = "Not a credential: map values are generated source-class names that"
                    + " happen to contain 'Password'; they are not hardcoded secrets")
    private static Map<String, String> buildPascalStemLookup() {
        final Map<String, String> m = new HashMap<>();
        m.put("oauth2_token_manager", "OAuth2TokenManager");
        m.put("oauth2_client_credentials_authenticator", "OAuth2ClientCredentialsAuthenticator");
        m.put("oauth2_password_authenticator", "OAuth2PasswordAuthenticator");
        m.put("oauth2_authorization_code_authenticator", "OAuth2AuthorizationCodeAuthenticator");
        m.put("oauth2_implicit_authenticator", "OAuth2ImplicitAuthenticator");
        m.put("oauth2_device_authorization_authenticator", "OAuth2DeviceAuthorizationAuthenticator");
        m.put("openid_connect_authenticator", "OpenIdConnectAuthenticator");
        m.put("client_auth_method", "ClientAuthMethod");
        return Collections.unmodifiableMap(m);
    }

    /**
     * Converts a snake_case stem to a PascalCase filename with the given
     * extension, using a lookup table for names that
     * {@link NamingConvention#PASCAL_CASE} does not capitalise correctly
     * (specifically OAuth2* and OpenIdConnect*).
     * Call this from {@link #toAuthFilename} in PascalCase languages.
     */
    protected final String pascalAuthFilename(String stem, String extension) {
        final String recorded = schemePascalStems.get(stem);
        if (recorded != null) {
            return recorded + extension;
        }
        return PASCAL_STEM_LOOKUP.getOrDefault(stem, NamingConvention.PASCAL_CASE.apply(stem))
                + extension;
    }

    /**
     * The class name of each per-scheme authenticator, keyed by its snake_case stem. The stem
     * loses the capitals of an acronym ({@code HTTPBearer} becomes {@code http_bearer}), so
     * the file is named from the recorded class instead, which the class must match.
     */
    private final Map<String, String> schemePascalStems = new HashMap<>();

    /**
     * Returns {@code true} if this language should emit a
     * {@code base_authenticator} supporting file. Python registers it in
     * {@code processOpts} instead; Rust uses a {@code mod.rs} approach.
     * The default is {@code true}.
     */
    protected boolean emitsBaseAuthenticator() {
        return true;
    }

    /**
     * Returns the snake_case stem used to derive the
     * HttpAwareAuthenticator filename. Override in C# to return
     * {@code "i_http_aware_authenticator"} (which becomes
     * {@code "IHttpAwareAuthenticator.cs"} after {@link #toAuthFilename}).
     */
    protected String httpAwareAuthenticatorStem() {
        return "http_aware_authenticator";
    }

    // =========================================================================
    // registerAuthSupportingFiles — base implementation (non-abstract)
    // =========================================================================

    /*
     * Registers the language-specific auth supporting files (base class,
     * HTTP-aware interface, and the concrete authenticator classes enabled by
     * the security-scheme flags set in #detectSecuritySchemes).
     *
     * Subclasses that need additional files (e.g. test OAuth helpers, Rust
     * mod.rs) should call super.registerAuthSupportingFiles() and then
     * add their extras. Subclasses that have no additional files (Ruby, Go,
     * Kotlin, Swift, Dart, Elixir) can skip the override entirely.
     */
    /**
     * Condition controlling when an OAuth test file is added.
     * Used by {@link #getOAuthTestFileSpecs()} + the base-class loop
     * in {@link #registerAuthSupportingFiles()}.
     */
    protected enum OAuthTestCondition {
        /** Token manager + any authenticator test (hasAnyOAuth2 || hasOpenIdConnect). */
        ANY_OAUTH2_OR_OIDC,
        /** Auth-code authenticator test. */
        AUTH_CODE,
        /** Implicit authenticator test. */
        IMPLICIT,
        /** Client-credentials authenticator test. */
        CLIENT_CREDENTIALS,
        /** Password authenticator test. */
        PASSWORD,
        /** OpenID Connect authenticator test. */
        OIDC,
        /** HTTP Basic authenticator test. */
        BASIC
    }

    /** Descriptor for a single OAuth test supporting file. */
    public static final class OAuthTestFileSpec {
        private final String templatePath;
        private final String outputDir;
        private final String outputFile;
        private final OAuthTestCondition condition;

        public OAuthTestFileSpec(
                String templatePath,
                String outputDir,
                String outputFile,
                OAuthTestCondition condition) {
            this.templatePath = templatePath;
            this.outputDir = outputDir;
            this.outputFile = outputFile;
            this.condition = condition;
        }

        /** Returns the template path relative to the language template root. */
        public String templatePath() { return templatePath; }

        /** Returns the output directory for the generated file. */
        public String outputDir() { return outputDir; }

        /** Returns the output filename for the generated file. */
        public String outputFile() { return outputFile; }

        /** Returns the condition controlling when this file is emitted. */
        public OAuthTestCondition condition() { return condition; }
    }

    /**
     * Returns the list of OAuth test files to register. Override in each
     * language subclass; the base class loops over these and applies the
     * {@link OAuthTestCondition} filter inside
     * {@link #registerAuthSupportingFiles()}. Default: empty (no test files).
     */
    protected List<OAuthTestFileSpec> getOAuthTestFileSpecs() {
        return List.of();
    }

    protected void registerAuthSupportingFiles() {
        if (emitsBaseAuthenticator()) {
            supportingFiles.add(new SupportingFile(
                    "auth/base_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("base_authenticator")));
        }
        supportingFiles.add(new SupportingFile(
                "auth/http_aware_authenticator.mustache",
                getAuthDir(),
                toAuthFilename(httpAwareAuthenticatorStem())));
        if (hasBasicAuth) {
            supportingFiles.add(new SupportingFile(
                    "auth/basic_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("basic_authenticator")));
        }
        // The client facade's withToken factory builds a BearerAuthenticator whatever
        // schemes the spec declares, so the class is always generated.
        supportingFiles.add(new SupportingFile(
                "auth/bearer_authenticator.mustache",
                getAuthDir(),
                toAuthFilename("bearer_authenticator")));
        if (hasDigestAuth) {
            supportingFiles.add(new SupportingFile(
                    "auth/digest_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("digest_authenticator")));
        }
        if (hasApiKeyAuth) {
            supportingFiles.add(new SupportingFile(
                    "auth/api_key_location.mustache",
                    getAuthDir(),
                    toAuthFilename("api_key_location")));
            supportingFiles.add(new SupportingFile(
                    "auth/api_key_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("api_key_authenticator")));
        }
        if (hasAnyOAuth2 || hasOpenIdConnect) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/oauth2_token_manager.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_token_manager")));
        }
        if (hasOAuth2ClientCredentials || hasOAuth2Password) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/client_auth_method.mustache",
                    getOAuthDir(),
                    toAuthFilename("client_auth_method")));
        }
        if (hasOAuth2ClientCredentials) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/oauth2_client_credentials_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_client_credentials_authenticator")));
        }
        if (hasOAuth2Password) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/oauth2_password_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_password_authenticator")));
        }
        if (hasOAuth2AuthorizationCode) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/oauth2_auth_code_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_authorization_code_authenticator")));
        }
        if (hasOAuth2Implicit) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/oauth2_implicit_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_implicit_authenticator")));
        }
        if (hasOAuth2DeviceAuthorization) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/oauth2_device_authorization_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_device_authorization_authenticator")));
        }
        if (hasOpenIdConnect) {
            supportingFiles.add(new SupportingFile(
                    "auth/oauth/openid_connect_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("openid_connect_authenticator")));
        }

        // B3: Process per-language OAuth test file declarations
        if (generateTests) {
            for (final OAuthTestFileSpec spec : getOAuthTestFileSpecs()) {
                final boolean shouldAdd;
                if (spec.condition() == OAuthTestCondition.ANY_OAUTH2_OR_OIDC) {
                    shouldAdd = hasAnyOAuth2 || hasOpenIdConnect;
                } else if (spec.condition() == OAuthTestCondition.AUTH_CODE) {
                    shouldAdd = hasOAuth2AuthorizationCode;
                } else if (spec.condition() == OAuthTestCondition.IMPLICIT) {
                    shouldAdd = hasOAuth2Implicit;
                } else if (spec.condition() == OAuthTestCondition.CLIENT_CREDENTIALS) {
                    shouldAdd = hasOAuth2ClientCredentials;
                } else if (spec.condition() == OAuthTestCondition.PASSWORD) {
                    shouldAdd = hasOAuth2Password;
                } else if (spec.condition() == OAuthTestCondition.OIDC) {
                    shouldAdd = hasOpenIdConnect;
                } else if (spec.condition() == OAuthTestCondition.BASIC) {
                    shouldAdd = hasBasicAuth;
                } else {
                    shouldAdd = false;
                }
                if (shouldAdd) {
                    supportingFiles.add(
                            new SupportingFile(spec.templatePath(), spec.outputDir(), spec.outputFile()));
                }
            }
        }
    }

    // =========================================================================
    // SchemeAuthSpec — language-agnostic descriptor for a single security scheme
    // =========================================================================

    /**
     * Language-agnostic descriptor for a single OpenAPI security scheme.
     * Built once by {@link #buildSchemeAuthSpec} and passed to the
     * language-specific {@link #renderSchemeAuthenticator} to produce source.
     */
    public static final class SchemeAuthSpec {
        private final String schemeName;
        private final String schemeClass;
        private final String oauthSuffix;
        private final String baseClass;
        private final boolean isOAuth;
        private final List<String> paramNames;
        @Nullable private final String keyParamName;
        @Nullable private final String keyIn;
        @Nullable private final String tokenUrl;
        @Nullable private final String authorizationUrl;
        @Nullable private final String refreshUrl;
        @Nullable private final String openIdConnectUrl;
        @Nullable private final Map<String, String> scopes;
        private final boolean primary;

        public SchemeAuthSpec(String schemeName, String schemeClass, String oauthSuffix,
                String baseClass, boolean isOAuth, List<String> paramNames,
                @Nullable String keyParamName, @Nullable String keyIn,
                @Nullable String tokenUrl, @Nullable String authorizationUrl,
                @Nullable String refreshUrl, @Nullable String openIdConnectUrl,
                @Nullable Map<String, String> scopes) {
            this(schemeName, schemeClass, oauthSuffix, baseClass, isOAuth, paramNames,
                    keyParamName, keyIn, tokenUrl, authorizationUrl, refreshUrl, openIdConnectUrl,
                    scopes, true);
        }

        private SchemeAuthSpec(String schemeName, String schemeClass, String oauthSuffix,
                String baseClass, boolean isOAuth, List<String> paramNames,
                @Nullable String keyParamName, @Nullable String keyIn,
                @Nullable String tokenUrl, @Nullable String authorizationUrl,
                @Nullable String refreshUrl, @Nullable String openIdConnectUrl,
                @Nullable Map<String, String> scopes, boolean primary) {
            this.primary = primary;
            this.schemeName = schemeName;
            this.schemeClass = schemeClass;
            this.oauthSuffix = oauthSuffix;
            this.baseClass = baseClass;
            this.isOAuth = isOAuth;
            this.paramNames = List.copyOf(paramNames);
            this.keyParamName = keyParamName;
            this.keyIn = keyIn;
            this.tokenUrl = tokenUrl;
            this.authorizationUrl = authorizationUrl;
            this.refreshUrl = refreshUrl;
            this.openIdConnectUrl = openIdConnectUrl;
            this.scopes = scopes != null ? Collections.unmodifiableMap(new LinkedHashMap<>(scopes)) : null;
        }

        /**
         * Whether this is the scheme's primary authenticator. A scheme with several OAuth2 flows
         * has one primary authenticator (its first flow, the one the client takes as the credential
         * for the scheme) and one more for each further flow (#91). Registrations that describe the
         * scheme as a whole (the client credentials, the per-scheme tests, the metadata) use only
         * the primary one; the additional classes are written alone.
         */
        public boolean isPrimary() {
            return primary;
        }

        /** This spec as an additional flow's authenticator: the same class, not the scheme's primary. */
        SchemeAuthSpec asAdditional() {
            return new SchemeAuthSpec(schemeName, schemeClass, oauthSuffix, baseClass, isOAuth,
                    paramNames, keyParamName, keyIn, tokenUrl, authorizationUrl, refreshUrl,
                    openIdConnectUrl, scopes, false);
        }

        public String schemeName() { return schemeName; }
        public String schemeClass() { return schemeClass; }
        public String oauthSuffix() { return oauthSuffix; }
        public String baseClass() { return baseClass; }
        public boolean isOAuth() { return isOAuth; }
        public List<String> paramNames() { return paramNames; }
        @Nullable public String keyParamName() { return keyParamName; }
        @Nullable public String keyIn() { return keyIn; }
        @Nullable public String tokenUrl() { return tokenUrl; }
        @Nullable public String authorizationUrl() { return authorizationUrl; }
        @Nullable public String refreshUrl() { return refreshUrl; }
        @Nullable public String openIdConnectUrl() { return openIdConnectUrl; }
        @Nullable public Map<String, String> scopes() { return scopes; }
    }

    /**
     * Builds a {@link SchemeAuthSpec} from a raw OpenAPI security scheme entry.
     * Returns {@code null} for unsupported / unrecognised scheme types.
     */
    @Nullable
    protected SchemeAuthSpec buildSchemeAuthSpec(String schemeName, SecurityScheme scheme) {
        return buildSchemeAuthSpec(schemeName, scheme, true);
    }

    @Nullable
    private SchemeAuthSpec buildSchemeAuthSpec(
            String schemeName, SecurityScheme scheme, boolean warn) {
        final SchemeAuthSpec spec = buildSchemeAuthSpecAs(
                schemeName, NamingConvention.PASCAL_CASE.apply(schemeName), scheme, warn);
        if (spec == null) {
            return null;
        }
        final String cls = schemeClassName(schemeName, spec.oauthSuffix());
        return cls.equals(spec.schemeClass())
                ? spec : buildSchemeAuthSpecAs(schemeName, cls, scheme, false);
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
     * The PascalCase class stem of a security scheme's authenticator ({@code <stem><flow>Authenticator}).
     * It is the scheme name in PascalCase, followed by {@code Scheme} when the authenticator would
     * otherwise take the name of one of the SDK's own authenticators, compared without case or
     * separators so the file names cannot collide either.
     *
     * @param schemeName the name of the scheme under {@code components.securitySchemes}
     * @param flowSuffix the OAuth2 flow suffix ({@code ClientCredentials}), or empty
     * @return the class stem
     */
    public static String schemeClassName(String schemeName, String flowSuffix) {
        final String base = NamingConvention.PASCAL_CASE.apply(schemeName);
        final String full = (base + flowSuffix + "Authenticator")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return BUILT_IN_AUTHENTICATORS.contains(full) ? base + "Scheme" : base;
    }

    @Nullable
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only HTTP scheme constants (basic/bearer)")
    private SchemeAuthSpec buildSchemeAuthSpecAs(
            String schemeName, String cls, SecurityScheme scheme, boolean warn) {
        if (scheme.getType() == SecurityScheme.Type.HTTP) {
            if ("basic".equalsIgnoreCase(scheme.getScheme())) {
                return new SchemeAuthSpec(schemeName, cls, "", "BasicAuthenticator", false,
                        List.of("host", "username", "password"),
                        null, null, null, null, null, null, null);
            }
            if ("bearer".equalsIgnoreCase(scheme.getScheme())) {
                return new SchemeAuthSpec(schemeName, cls, "", "BearerAuthenticator", false,
                        List.of("host", "token"),
                        null, null, null, null, null, null, null);
            }
            if ("digest".equalsIgnoreCase(scheme.getScheme())) {
                return new SchemeAuthSpec(schemeName, cls, "", "DigestAuthenticator", false,
                        List.of("host", "username", "password"),
                        null, null, null, null, null, null, null);
            }
        } else if (scheme.getType() == SecurityScheme.Type.APIKEY) {
            final String location =
                    NamingConvention.UPPER_SNAKE_CASE.apply(scheme.getIn().toString());
            return new SchemeAuthSpec(schemeName, cls, "", "ApiKeyAuthenticator", false,
                    List.of("host", "apiKey"),
                    scheme.getName(), location, null, null, null, null, null);
        } else if (scheme.getType() == SecurityScheme.Type.OAUTH2
                && (scheme.getFlows() != null || hasDeviceFlow(schemeName))) {
            return buildOAuthSpec(schemeName, scheme);
        } else if (scheme.getType() == SecurityScheme.Type.OPENIDCONNECT) {
            return new SchemeAuthSpec(schemeName, cls, "", "OpenIdConnectAuthenticator", true,
                    List.of("host", "clientId", "clientSecret", "redirectUri"),
                    null, null, null, null, null, scheme.getOpenIdConnectUrl(), null);
        }
        if (warn) {
            LOGGER.warn("{}", unsupportedSchemeMessage(schemeName, scheme));
        }
        return null;
    }

    /** The flows an OAuth2 scheme declares, in the order {@link #buildOAuthSpec} prefers them. */
    static List<String> declaredOAuthFlows(SecurityScheme scheme) {
        final List<String> flows = new ArrayList<>();
        if (scheme.getFlows() == null) {
            return flows;
        }
        if (scheme.getFlows().getClientCredentials() != null) {
            flows.add("clientCredentials");
        }
        if (scheme.getFlows().getPassword() != null) {
            flows.add("password");
        }
        if (scheme.getFlows().getAuthorizationCode() != null) {
            flows.add("authorizationCode");
        }
        if (scheme.getFlows().getImplicit() != null) {
            flows.add("implicit");
        }
        return flows;
    }

    /** F1061: the message for a security scheme no authenticator is generated for. */
    static String unsupportedSchemeMessage(String schemeName, SecurityScheme scheme) {
        if (scheme.getType() == SecurityScheme.Type.HTTP) {
            return "Unsupported http security scheme '" + scheme.getScheme() + "' for '"
                    + schemeName + "': only basic, bearer and digest get an authenticator";
        }
        return "Unsupported security scheme type " + scheme.getType() + " for '" + schemeName
                + "': no authenticator is generated";
    }

    /**
     * Logs one warning per ambiguous oneOf of the spec as loaded. Runs once per
     * generation, before the normalisation rules, and never changes the order of
     * the variants (declaration order is the decode order, D64).
     */
    private void warnAmbiguousOneOfs(final OpenAPI openAPI) {
        for (final String message : ambiguousOneOfMessages(openAPI)) {
            LOGGER.warn("{}", message);
        }
    }

    /**
     * The warnings for each component schema, and each of its direct property
     * schemas, that is a oneOf without a discriminator whose variants share a
     * JSON type: a payload of that type matches more than one variant.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static List<String> ambiguousOneOfMessages(final OpenAPI openAPI) {
        final List<String> messages = new ArrayList<>();
        if (openAPI == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return messages;
        }
        openAPI.getComponents().getSchemas().forEach((name, schema) -> {
            addAmbiguousOneOfMessage(openAPI, name, schema, messages);
            if (schema != null && schema.getProperties() != null) {
                schema.getProperties().forEach((property, propertySchema) ->
                        addAmbiguousOneOfMessage(openAPI, name + "." + property,
                                (Schema<?>) propertySchema, messages));
            }
        });
        return messages;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void addAmbiguousOneOfMessage(
            final OpenAPI openAPI, final String name, final Schema<?> schema,
            final List<String> messages) {
        if (schema == null || schema.get$ref() != null || schema.getDiscriminator() != null
                || schema.getOneOf() == null || schema.getOneOf().isEmpty()) {
            return;
        }
        final Map<String, List<String>> variantsByType = new LinkedHashMap<>();
        final List<Schema> variants = schema.getOneOf();
        for (int index = 0; index < variants.size(); index++) {
            final Schema<?> variant = variants.get(index);
            final String type = jsonTypeOf(openAPI, variant);
            if (type != null) {
                variantsByType.computeIfAbsent(type, key -> new ArrayList<>())
                        .add(variantLabel(variant, index));
            }
        }
        final List<String> clashes = new ArrayList<>();
        for (final Map.Entry<String, List<String>> entry : variantsByType.entrySet()) {
            if (entry.getValue().size() > 1) {
                clashes.add(joinNames(entry.getValue()) + " both accept a JSON "
                        + entry.getKey());
            }
        }
        if (!clashes.isEmpty()) {
            messages.add("Ambiguous oneOf '" + name + "' has no discriminator: "
                    + String.join("; ", clashes)
                    + ". A payload that matches several variants decodes as the first"
                    + " declared one");
        }
    }

    /** The JSON type a variant accepts, or null when it cannot be told from the spec. */
    @Nullable
    private static String jsonTypeOf(final OpenAPI openAPI, final Schema<?> schema) {
        Schema<?> resolved = schema;
        if (schema.get$ref() != null) {
            resolved = ModelUtils.getSchema(openAPI, ModelUtils.getSimpleRef(schema.get$ref()));
            if (resolved == null) {
                return null;
            }
        }
        if (resolved.getType() != null) {
            return "integer".equals(resolved.getType()) ? "number" : resolved.getType();
        }
        if (resolved.getProperties() != null || resolved.getAdditionalProperties() != null) {
            return "object";
        }
        return resolved.getItems() != null ? "array" : null;
    }

    private static String variantLabel(final Schema<?> variant, final int index) {
        return variant.get$ref() != null
                ? ModelUtils.getSimpleRef(variant.get$ref())
                : "inline variant " + (index + 1);
    }

    private static String joinNames(final List<String> names) {
        if (names.size() == 1) {
            return names.get(0);
        }
        return String.join(", ", names.subList(0, names.size() - 1))
                + " and " + names.get(names.size() - 1);
    }

    /** The name of each OAuth2 flow's authenticator class, after the scheme's name. */
    private static final Map<String, String> OAUTH_FLOW_SUFFIXES = Map.of(
            "clientCredentials", "ClientCredentials",
            "password", "Password",
            "authorizationCode", "AuthorizationCode",
            "implicit", "Implicit",
            "deviceAuthorization", "DeviceAuthorization");

    /**
     * The flows an OAuth2 scheme declares, in the order the generator builds their authenticators:
     * the flows of the document in {@link #declaredOAuthFlows} order, then the device
     * authorization flow, which the raw document declares (D191).
     */
    private List<String> declaredFlowNames(final String schemeName, final SecurityScheme scheme) {
        final List<String> flows = declaredOAuthFlows(scheme);
        if (hasDeviceFlow(schemeName)) {
            flows.add("deviceAuthorization");
        }
        return flows;
    }

    /**
     * One authenticator per flow the OAuth2 scheme declares (#91). The first flow in
     * {@link #declaredFlowNames} order is the scheme's primary authenticator, which the client
     * constructors and the scheme credentials use; each further flow gets its own authenticator
     * class, named after the scheme and that flow.
     */
    @Nullable
    private SchemeAuthSpec buildOAuthSpec(String schemeName, SecurityScheme scheme) {
        final List<SchemeAuthSpec> all = buildOAuthSpecs(schemeName, scheme);
        return all.isEmpty() ? null : all.get(0);
    }

    private List<SchemeAuthSpec> buildOAuthSpecs(final String schemeName, final SecurityScheme scheme) {
        final List<SchemeAuthSpec> specs = new ArrayList<>();
        for (final String flow : declaredFlowNames(schemeName, scheme)) {
            final String suffix = OAUTH_FLOW_SUFFIXES.getOrDefault(flow, flow);
            final SchemeAuthSpec spec = buildOAuthFlowSpec(
                    schemeName, schemeClassName(schemeName, suffix), scheme, flow);
            if (spec != null) {
                specs.add(specs.isEmpty() ? spec : spec.asAdditional());
            }
        }
        return specs;
    }

    /**
     * The authenticator of one named OAuth2 flow, or null when the flow is not one the generator
     * builds an authenticator for.
     */
    @Nullable
    private SchemeAuthSpec buildOAuthFlowSpec(
            String schemeName, String cls, SecurityScheme scheme, String flow) {
        final var flows = scheme.getFlows() != null ? scheme.getFlows() : new io.swagger.v3.oas.models.security.OAuthFlows();
        switch (flow) {
            case "clientCredentials": {
                final var flowSpec = flows.getClientCredentials();
                return new SchemeAuthSpec(schemeName, cls, "ClientCredentials",
                        "OAuth2ClientCredentialsAuthenticator", true,
                        List.of("host", "clientId", "clientSecret"),
                        null, null, flowSpec.getTokenUrl(), null, null, null, flowSpec.getScopes());
            }
            case "password": {
                final var flowSpec = flows.getPassword();
                return new SchemeAuthSpec(schemeName, cls, "Password",
                        "OAuth2PasswordAuthenticator", true,
                        List.of("host", "clientId", "clientSecret", "username", "password"),
                        null, null, flowSpec.getTokenUrl(), null, flowSpec.getRefreshUrl(), null,
                        flowSpec.getScopes());
            }
            case "authorizationCode": {
                final var flowSpec = flows.getAuthorizationCode();
                return new SchemeAuthSpec(schemeName, cls, "AuthorizationCode",
                        "OAuth2AuthorizationCodeAuthenticator", true,
                        List.of("host", "clientId", "clientSecret", "redirectUri"),
                        null, null, flowSpec.getTokenUrl(), flowSpec.getAuthorizationUrl(),
                        flowSpec.getRefreshUrl(), null, flowSpec.getScopes());
            }
            case "implicit": {
                final var flowSpec = flows.getImplicit();
                return new SchemeAuthSpec(schemeName, cls, "Implicit",
                        "OAuth2ImplicitAuthenticator", true,
                        List.of("host", "clientId"),
                        null, null, null, flowSpec.getAuthorizationUrl(), null, null,
                        flowSpec.getScopes());
            }
            case "deviceAuthorization": {
                final RawSpecReader.RawSecurityScheme device = rawSecuritySchemes().get(schemeName);
                if (device != null && device.hasDeviceFlow()) {
                    // D191: a public client; the device code is shown to the user, who approves it elsewhere.
                    return new SchemeAuthSpec(schemeName, cls, "DeviceAuthorization",
                            "OAuth2DeviceAuthorizationAuthenticator", true,
                            List.of("host", "clientId"),
                            null, null, device.deviceTokenUrl(), device.deviceAuthorizationUrl(),
                            device.deviceRefreshUrl(), null, device.deviceScopes());
                }
                break;
            }
            default:
                break;
        }
        LOGGER.warn("Unsupported OAuth2 flow for scheme: {}", schemeName);
        return null;
    }

    /**
     * Every authenticator a security scheme gets: one per declared OAuth2 flow (#91), or the single
     * authenticator of any other scheme. The first is the primary one {@link #buildSchemeAuthSpec}
     * returns.
     */
    protected List<SchemeAuthSpec> buildSchemeAuthSpecs(String schemeName, SecurityScheme scheme) {
        if (scheme.getType() == SecurityScheme.Type.OAUTH2
                && (scheme.getFlows() != null || hasDeviceFlow(schemeName))) {
            return buildOAuthSpecs(schemeName, scheme);
        }
        final SchemeAuthSpec spec = buildSchemeAuthSpec(schemeName, scheme);
        return spec == null ? List.of() : List.of(spec);
    }

    // =========================================================================
    // generatePerSchemeAuthenticators — lifted to base
    // =========================================================================

    /**
     * Generates a concrete per-scheme authenticator source file for every
     * security scheme defined in the OpenAPI spec. Subclasses provide the
     * language-specific rendering via {@link #renderSchemeAuthenticator}.
     */
    protected void generatePerSchemeAuthenticators(OpenAPI openAPI) {
        if (openAPI.getComponents() == null
                || openAPI.getComponents().getSecuritySchemes() == null) {
            return;
        }
        for (final Map.Entry<String, SecurityScheme> entry :
                openAPI.getComponents().getSecuritySchemes().entrySet()) {
            for (final SchemeAuthSpec spec : buildSchemeAuthSpecs(entry.getKey(), entry.getValue())) {
            final String code = renderSchemeAuthenticator(spec);
            if (code == null || code.isBlank()) continue;
            final String dir = spec.isOAuth() ? getOAuthDir() : getAuthDir();
            final String stem = NamingConvention.SNAKE_CASE.apply(
                    spec.schemeClass() + spec.oauthSuffix() + "Authenticator");
            // Record the module stem so a language with an explicit module
            // manifest (rust's auth/mod.rs) can declare this generated file.
            // Split by directory so each mod.rs declares only its own files.
            (spec.isOAuth() ? perSchemeOAuthModules : perSchemeAuthModules)
                    .add(Map.of("module", stem));
            schemePascalStems.put(stem, spec.schemeClass() + spec.oauthSuffix() + "Authenticator");
            final String filename = toAuthFilename(stem);
            final String filePath = Path.of(outputFolder, dir, filename).toString();
            writeFile(filePath, code);
            postProcessFile(Path.of(filePath).toFile(), "source");
            // This per-scheme authenticator is written through the codegen's own writeFile
            // and so never enters upstream's manifest list. Record it for postProcess() to add
            // to FILES, otherwise a manifest-driven prune deletes it as an orphan.
            final Path schemeRel = Path.of(getOutputDir()).relativize(Path.of(filePath));
            extraManifestFiles.add(schemeRel.toString().replace('\\', '/'));
            postWriteSchemeAuthenticator(spec, filePath);
            }
        }
    }

    /**
     * Renders language-specific source for a single security scheme.
     * The default no-op means no per-scheme file is generated; each
     * language subclass overrides to produce its own content.
     */
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        return "";
    }

    /**
     * Called after the main per-scheme authenticator file has been written.
     * When this generator implements {@link WithTypeSignatureSupport}, renders
     * a companion type-signature file (e.g. {@code .rbs}) using the template
     * declared by {@link WithTypeSignatureSupport#getAuthenticatorSignatureTemplate()}.
     * The companion context is built from {@link #baseSchemeContext(SchemeAuthSpec)}
     * plus a {@code constructorParams} list whose {@code name} entries are
     * normalised via {@link #toVarName(String)}.
     * Languages that do not implement {@link WithTypeSignatureSupport} receive
     * the inherited no-op.
     */
    protected void postWriteSchemeAuthenticator(SchemeAuthSpec spec, String writtenPath) {
        if (!(this instanceof WithTypeSignatureSupport)) {
            return;
        }
        final WithTypeSignatureSupport ts = (WithTypeSignatureSupport) this;
        final String template = ts.getAuthenticatorSignatureTemplate();
        if (template.isEmpty()) {
            return;
        }
        final Map<String, Object> ctx = baseSchemeContext(spec);
        final List<Map<String, String>> constructorParams = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, String> param = new HashMap<>();
            param.put("name", toVarName(name));
            param.put("type", "String");
            constructorParams.add(param);
        }
        ctx.put("constructorParams", constructorParams);
        final int lastDot = writtenPath.lastIndexOf('.');
        final String companionPath = lastDot >= 0
                ? writtenPath.substring(0, lastDot) + ts.getSignatureFileExtension()
                : writtenPath + ts.getSignatureFileExtension();
        writeFile(companionPath, renderOptionsTemplate(template, ctx));
        postProcessFile(Path.of(companionPath).toFile(), "source");
    }

    /**
     * Returns a base context map seeded with all additional properties and
     * the common scheme-descriptor fields. Language overrides of
     * {@link #renderSchemeAuthenticator} typically start from this and add
     * language-specific entries.
     */
    protected Map<String, Object> baseSchemeContext(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = new HashMap<>(additionalProperties);
        ctx.put("schemeName", spec.schemeName());
        ctx.put("className", spec.schemeClass() + spec.oauthSuffix() + "Authenticator");
        ctx.put("baseClass", spec.baseClass());
        ctx.put("isOAuth", spec.isOAuth());
        // A scheme's entries cover every flow, but each flow's authenticator takes only its own
        // parameters, so an entry for another flow's field would read a credential nothing uses.
        final List<Map<String, Object>> own = new ArrayList<>();
        for (final Map<String, Object> e : schemeEnvVars) {
            if (spec.schemeName().equals(e.get("schemeId"))
                    && spec.paramNames().contains(String.valueOf(e.get("field")))) {
                own.add(e);
            }
        }
        ctx.put("envVars", own);
        ctx.put("hasEnvVars", !own.isEmpty());
        // D190: the OpenAPI 3.2 scheme fields swagger-models drops, read from the raw document.
        final RawSpecReader.RawSecurityScheme raw = rawSecuritySchemes().get(spec.schemeName());
        ctx.put("schemeDeprecated", raw != null && raw.deprecated());
        final String metadataUrl = raw == null ? null : raw.oauth2MetadataUrl();
        ctx.put("hasOAuth2MetadataUrl", metadataUrl != null);
        if (metadataUrl != null) {
            ctx.put("oauth2MetadataUrl", metadataUrl);
        }
        return ctx;
    }

    /** The raw OpenAPI 3.2 security scheme fields, read once per generation (D190, D191). */
    @Nullable private Map<String, RawSpecReader.RawSecurityScheme> rawSecuritySchemes;

    /**
     * Returns the OpenAPI 3.2 fields of every security scheme (deprecated, oauth2MetadataUrl,
     * the device authorization flow), read from the document as written because swagger-models
     * 2.2 has no field for them.
     */
    protected final Map<String, RawSpecReader.RawSecurityScheme> rawSecuritySchemes() {
        Map<String, RawSpecReader.RawSecurityScheme> raw = rawSecuritySchemes;
        if (raw == null) {
            raw = RawSpecReader.securitySchemes(getInputSpec());
            rawSecuritySchemes = raw;
        }
        return raw;
    }

    /**
     * Computes the authenticator class name for a given
     * security scheme. Appends a flow-specific suffix for
     * OAuth2 schemes (e.g. "ClientCredentials", "Password")
     * and a generic "Authenticator" suffix for all other
     * scheme types.
     */
    protected String toAuthClassName(CodegenSecurity auth) {
        final String flow;
        if (Boolean.TRUE.equals(auth.isBasicBasic)
                || Boolean.TRUE.equals(auth.isBasicBearer)
                || Boolean.TRUE.equals(auth.isApiKey)) {
            flow = "";
        } else if (auth.isCode != null && auth.isCode) {
            flow = "AuthorizationCode";
        } else if (auth.isPassword != null && auth.isPassword) {
            flow = "Password";
        } else if (auth.flow != null && "application".equals(auth.flow)) {
            flow = "ClientCredentials";
        } else if (auth.flow != null && "implicit".equals(auth.flow)) {
            flow = "Implicit";
        } else {
            flow = "";
        }
        return schemeClassName(auth.name, flow) + flow + "Authenticator";
    }

    /**
     * The configured root-error prefix in the PascalCase form every language
     * names a type with: surrounding whitespace dropped and the first letter
     * capitalised, the rest kept as written so an acronym survives.
     *
     * @param configured the {@code errorPrefix} option as supplied
     * @return the prefix, ready to have a language's error suffix appended
     */
    static String errorPrefix(String configured) {
        final String trimmed = configured.strip();
        if (trimmed.isEmpty()) {
            return DEFAULT_ERROR_PREFIX;
        }
        return Character.toUpperCase(trimmed.charAt(0)) + trimmed.substring(1);
    }

    /**
     * Returns the SDK's root error type name: the {@code errorPrefix} option
     * followed by {@code suffix}. Only valid once {@link #processOpts()} has
     * resolved the option.
     *
     * @param suffix the language's error suffix, {@code Error} or {@code Exception}
     * @return the root error type name, e.g. {@code OpenAPIException}
     */
    protected String rootErrorName(String suffix) {
        return additionalProperties.get("errorPrefix") + suffix;
    }

    /**
     * Returns the snake_case form of the {@code errorPrefix} option, for file
     * names and identifiers. Only valid once {@link #processOpts()} has
     * resolved the option.
     *
     * @return the snake_case prefix, e.g. {@code open_api}
     */
    protected String errorPrefixSnake() {
        return (String) Objects.requireNonNull(additionalProperties.get("errorPrefixSnake"));
    }

    /**
     * Returns the kebab-case form of the {@code errorPrefix} option, for file
     * names. Only valid once {@link #processOpts()} has resolved the option.
     *
     * @return the kebab-case prefix, e.g. {@code open-api}
     */
    protected String errorPrefixKebab() {
        return (String) Objects.requireNonNull(additionalProperties.get("errorPrefixKebab"));
    }

    /**
     * Returns the value of an additional property if it exists,
     * otherwise sets it to the given default and returns that.
     * Ensures template properties always have a defined value
     * without requiring null checks in templates.
     */
    protected String getPropertyOrDefault(String key, String defaultValue) {
        return Optional.ofNullable((String) additionalProperties.get(key))
                .orElseGet(
                        () -> {
                            additionalProperties.put(key, defaultValue);
                            return defaultValue;
                        });
    }

    /**
     * Loads a set of reserved words from a classpath text
     * resource. Each non-blank, non-comment line becomes a
     * reserved word. This keeps reserved-word lists in plain
     * text files alongside the templates rather than
     * hard-coding them in Java.
     *
     * <p>Entries are lowercased (and thereby deduped) because
     * {@link DefaultCodegen#isReservedWord} looks up the candidate name with
     * {@code reservedWords.contains(name.toLowerCase(Locale.ROOT))}. A
     * verbatim uppercase-only entry (e.g. Ruby {@code __FILE__}, Swift
     * {@code didSet}/{@code willSet}/{@code Type}, Dart {@code Function}) could
     * never match the lowercased candidate and was silently dead; lowercasing
     * here makes those genuine keywords actually get escaped while collapsing
     * redundant case-variant duplicates.
     */
    public static Set<String> loadReservedWords(String resourcePath) {
        try (InputStream is = AbstractBetterCodegen.class.getResourceAsStream(resourcePath);
                BufferedReader reader =
                        new BufferedReader(
                                new InputStreamReader(
                                        Objects.requireNonNull(
                                                is,
                                                "Reserved words resource not found: "
                                                        + resourcePath),
                                        StandardCharsets.UTF_8))) {
            return reader.lines()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .map(line -> line.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toCollection(HashSet::new));
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to load reserved words from " + resourcePath, e);
        }
    }

    /**
     * Returns {@link CodegenType#CLIENT} because all subclasses
     * produce client SDK libraries, not server stubs or
     * documentation.
     */
    @Override
    public CodegenType getTag() {
        return CodegenType.CLIENT;
    }

    /**
     * Escapes a reserved word by prepending an underscore.
     * This avoids collisions with language keywords while
     * keeping the generated name recognizable. A language with
     * a model descriptor spells the escape by the descriptor's rule.
     */
    @Override
    public String escapeReservedWord(String name) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            return NamePipeline.escapeReserved(name, descriptor);
        }
        return "_" + name;
    }

    /**
     * Names a constructor parameter after its property, escaping it when the property name is a
     * reserved word: a required {@code type} or {@code event} property is a parameter the Go and
     * C# constructors cannot declare under its own name.
     *
     * @param name the property's camel-case name
     * @return the parameter name, escaped when it is reserved
     */
    public String constructorParameterName(String name) {
        return isReservedWord(name) ? escapeReservedWord(name) : name;
    }

    /**
     * Names an inline enum after its property, without the escape that {@link #escapeReservedWord}
     * puts on a reserved-word property: the {@code _} prefix (the {@code object} property becomes
     * {@code _object}, and its enum is {@code ObjectEnum}, not {@code _objectEnum}), the {@code r#}
     * raw prefix, or the {@code _} suffix that Dart uses ({@code class_} gives {@code ClassEnum}).
     */
    @Override
    public String toEnumName(CodegenProperty property) {
        if (modelDescriptor() != null) {
            return wireNamedEnum(property) + "Enum";
        }
        return unescapedReservedWord(property.name) + "Enum";
    }

    /**
     * The stem of an inline enum's name for a language with a model descriptor: the property's
     * wire name as a field name before its reserved-word escape when that name is reserved, and
     * the property's own name otherwise. The wire name decides, so a property named
     * {@code defaultValue} on the wire keeps {@code DefaultValueEnum} under an escape that writes
     * {@code default} as {@code defaultValue}.
     */
    private String wireNamedEnum(final CodegenProperty property) {
        final String wire = property.baseName == null ? property.name : property.baseName;
        final String cased = applyVarNameCasing(sanitizeName(wire));
        final ModelDescriptor descriptor = modelDescriptor();
        final boolean reserved = (descriptor != null && descriptor.declaresReserved(ModelDescriptor.CasingKind.FIELD))
                ? descriptor.reserved(ModelDescriptor.CasingKind.FIELD).contains(cased) : isReservedWord(cased);
        final String name = reserved ? cased : property.name;
        if (descriptor != null) {
            final String start = descriptor.invalidTypeStart();
            if (!start.isEmpty() && name.startsWith(start)) {
                // A type name cannot start as this field does (a Ruby constant cannot start with an
                // underscore), so the enum class is the field name in the type casing.
                return descriptor.casing(ModelDescriptor.CasingKind.TYPE).apply(name);
            }
        }
        if (name.startsWith("_") && descriptor != null && descriptor.letterTypeNames()) {
            // A property with a leading underscore (__refvalue) would name the type __refvalueEnum;
            // a type name starts with a letter, so the property's PascalCase form is used.
            return property.nameInPascalCase;
        }
        if (reserved && descriptor != null) {
            return descriptor.casing(ModelDescriptor.CasingKind.TYPE).apply(name);
        }
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** The property name with the reserved-word escape taken off; other names are returned as they are. */
    String unescapedReservedWord(final String name) {
        final String unescaped;
        if (name.startsWith("_") || name.startsWith("r#")) {
            final String bare = name.replaceFirst("^(_|r#)", "");
            unescaped = isReservedWord(bare) ? bare : name;
        } else if (name.endsWith("_")) {
            final String bare = name.substring(0, name.length() - 1);
            unescaped = isReservedWord(bare) ? bare : name;
        } else {
            unescaped = name;
        }
        return unescaped.isEmpty() ? unescaped : Character.toUpperCase(unescaped.charAt(0)) + unescaped.substring(1);
    }

    /**
     * Resolves an OpenAPI schema to its language-specific type
     * name by first checking the type mapping table, then
     * falling back to the raw schema type. This ensures that
     * mapped types like "integer" to "int" are applied
     * consistently.
     */
    @SuppressWarnings("rawtypes")
    @Override
    public String getSchemaType(Schema schema) {
        final String type = mappedSchemaType(schema);
        final ModelDescriptor descriptor = modelDescriptor();
        // An unformatted integer was given int64 by NormalizeIntegerWidthRule; a language that
        // splits the two (#270) prints the descriptor's unformatted-integer text for it.
        if (descriptor != null
                && descriptor.unformattedInteger() != null
                && descriptor.scalarText(TypeNode.ScalarKind.INT64).equals(type)
                && NormalizeIntegerWidthRule.isUnformattedInteger(schema)) {
            return descriptor.unformattedInteger();
        }
        return descriptor != null && descriptor.declaresTypes()
                ? DescriptorTypes.schemaType(schema, type, descriptor, languageSpecificPrimitives, this::toModelName)
                : type;
    }

    /**
     * True for a {@code type: number} schema with {@code format: decimal}, which the shared model
     * resolver reads as the {@code DECIMAL} scalar (D135). openapi-generator resolves that format to
     * a decimal for a string only, so a language with a model descriptor maps the number here.
     */
    @SuppressWarnings("rawtypes")
    private static boolean isDecimalNumber(@Nullable final Schema schema) {
        return schema != null && ModelUtils.isNumberSchema(schema) && "decimal".equals(schema.getFormat());
    }

    /** The type of a schema before the descriptor rules of {@link #getSchemaType}. */
    @SuppressWarnings("rawtypes")
    private String mappedSchemaType(Schema schema) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && isDecimalNumber(schema)) {
            final TypeNode.ScalarKind declared = descriptor.formatScalar("number", "decimal");
            return descriptor.scalarText(declared != null ? declared : TypeNode.ScalarKind.DECIMAL);
        }
        if (descriptor != null && descriptor.referencesNameTheModel() && schema != null && schema.get$ref() != null) {
            return toModelName(ModelUtils.getSimpleRef(schema.get$ref()));
        }
        final String type = super.getSchemaType(schema);
        if (descriptor != null && schema != null && type != null) {
            final TypeNode.ScalarKind formatted = descriptor.formatScalar(type, schema.getFormat());
            if (formatted != null) {
                return descriptor.scalarText(formatted);
            }
        }
        if (descriptor != null && schema != null && schema.get$ref() == null
                && "decimal".equals(schema.getFormat())
                && (descriptor.scalarText(TypeNode.ScalarKind.FLOAT64).equals(typeMapping.get(type))
                        || "number".equals(type)) && descriptor.declaresScalar(TypeNode.ScalarKind.DECIMAL)) {
            // A number written as a decimal is the exact decimal, the same as the string form (#157):
            // the base class types a number by its type key, not its format.
            return descriptor.scalarText(TypeNode.ScalarKind.DECIMAL);
        }
        if (descriptor != null && schema != null && schema.get$ref() != null && type != null) {
            final String mapped = typeMapping.get(type);
            // A built-in the language prints under its own name (Email, the brand type) is a primitive
            // text too, yet a reference by that name still names the model.
            if (mapped != null && descriptor.shadowedBuiltins().containsKey(mapped)
                    && (!descriptor.primitives().contains(mapped) || mapped.equals(type))) {
                // A reference to a model named like a built-in the mapping spells (a schema Map is
                // the model ModelMap) names the model, not the built-in.
                return toModelName(mapped);
            }
            if (typeMapping.containsKey(type) && descriptor.shadowedBuiltins().containsKey(type)
                    && type.equals(ModelUtils.getSimpleRef(schema.get$ref()))) {
                // A reference to a component named like a core type that maps to that type itself
                // (a component DateTime, say): the model is declared under the shadow name, so is this.
                return toModelName(type);
            }
        }
        if (typeMapping.containsKey(type)) {
            return typeMapping.get(type);
        }
        if (schema != null && schema.get$ref() != null && type != null) {
            // A reference names a model by its component name; the model is declared under
            // toModelName of that name, so the reference must go through it too (a component
            // such as my_widget or an inline name such as Holder_loc otherwise matches no class).
            return toModelName(type);
        }
        return type;
    }

    /**
     * The file that holds the model class {@code className}. A language that imports a class by name calls this rather than
     * {@link #toModelFilename}, which takes a schema key.
     */
    protected String modelFileOfClass(final String className) {
        return modelFileByClass.getOrDefault(className, toModelFilename(className));
    }

    /**
     * Writes the import of a model with the descriptor's {@code modelImport} pattern when the
     * language declares one. A name with a space is already an import statement (a model name is
     * an identifier), so it is kept as it is.
     */
    @Override
    public String toModelImport(String name) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || descriptor.modelImport().isEmpty()) {
            return super.toModelImport(name);
        }
        if (name.indexOf(' ') >= 0) {
            return name;
        }
        final String file = modelFileOfClass(name);
        return descriptor.modelImport()
                .replace("{package}", modelPackage())
                .replace("{file}", file)
                .replace("{Name}", name);
    }

    /**
     * A type name that is not a primitive names a model, so a language that declares types from
     * its descriptor writes it through the descriptor's model reference pattern.
     */
    @Override
    public String getTypeDeclaration(String name) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.declaresTypes() && !languageSpecificPrimitives.contains(name)) {
            return DescriptorTypes.modelReference(name, descriptor, modelPackage);
        }
        return super.getTypeDeclaration(name);
    }

    /**
     * Returns the output directory for model source files,
     * constructed from the output root, {@link #getSourceFolder()},
     * and the model package (dots replaced by path separators).
     * Languages with a significantly different directory structure
     * (Go, Dart, Elixir, Rust, Swift, PHP, C#) override this
     * method directly and still declare {@link #getSourceFolder()}
     * for completeness.
     */
    @Override
    public String modelFileFolder() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && !descriptor.dir().isEmpty()) {
            // A layout whose every placeholder is a known folder value is the model folder; one that
            // keeps a renderer placeholder ({package}) describes the shared renderer's path only.
            final String folder = expandModelFolder(descriptor.dir());
            if (!folder.contains("{")) {
                return Path.of(outputFolder, folder).toString();
            }
        }
        return Path.of(outputFolder, getSourceFolder(),
                modelPackage.replace('.', '/')).toString();
    }

    /**
     * Returns the output directory for API source files,
     * constructed from the output root, {@link #getSourceFolder()},
     * and the API package (dots replaced by path separators).
     * Languages that need a different structure override this method.
     */
    @Override
    public String apiFileFolder() {
        return Path.of(outputFolder, getSourceFolder(),
                apiPackage.replace('.', '/')).toString();
    }

    /** Whether the user supplied {@code licenseId}; if not, {@code info.license.identifier} wins. */
    private boolean licenseIdExplicit;

    /** Whether the user supplied {@code licenseUrl}. */
    private boolean licenseUrlExplicit;

    /**
     * Response Object summaries read from the raw document, keyed by {@code "METHOD path"}; see
     * {@link RawSpecReader}. Empty until {@link #processOpenAPI} runs.
     */
    private Map<String, Map<String, String>> responseSummaries = Map.of();

    /** The Discriminator Object {@code defaultMapping} per component schema, read raw (#87). */
    private Map<String, String> discriminatorDefaults = Map.of();

    /** HTTP methods that never change server state (RFC 9110 and the QUERY draft). */
    private static final Set<String> SAFE_HTTP_METHODS =
            Set.of("GET", "HEAD", "OPTIONS", "TRACE", "QUERY");

    /** HTTP methods whose repetition has the same effect as one call. */
    private static final Set<String> IDEMPOTENT_HTTP_METHODS =
            Set.of("GET", "HEAD", "OPTIONS", "TRACE", "QUERY", "PUT", "DELETE");

    /**
     * Whether an HTTP method is safe (read-only): GET, HEAD, OPTIONS, TRACE
     * and QUERY. The single classification every transport shares (F838).
     */
    public static boolean isSafeHttpMethod(@Nullable String method) {
        return method != null && SAFE_HTTP_METHODS.contains(method.toUpperCase(Locale.ROOT));
    }

    /**
     * Whether an HTTP method is idempotent: the safe methods plus PUT and
     * DELETE. A transport may replay these after a stale connection.
     */
    public static boolean isIdempotentHttpMethod(@Nullable String method) {
        return method != null && IDEMPOTENT_HTTP_METHODS.contains(method.toUpperCase(Locale.ROOT));
    }

    /**
     * Returns the default value expression for a schema, handling
     * the boolean case using {@link #getTrueLiteral()} and
     * {@link #getFalseLiteral()}. Language subclasses override
     * this method to add handling for strings, arrays, maps, and
     * enums, calling {@code super} for the boolean/null cases.
     *
     * @param schema the OpenAPI schema
     * @return the default value expression, or {@code null} if
     *         there is no default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    @Override
    public String toDefaultValue(Schema schema) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            return descriptorDefault(descriptor, schema);
        }
        if (schema == null) {
            return null;
        }
        final Schema resolved = ModelUtils.getReferencedSchema(this.openAPI, schema);
        if (ModelUtils.isBooleanSchema(resolved) && resolved.getDefault() != null) {
            return Boolean.parseBoolean(resolved.getDefault().toString())
                    ? getTrueLiteral() : getFalseLiteral();
        }
        return null;
    }

    /**
     * The default of a schema for a language with a model descriptor, written in the descriptor's
     * forms. A JSON null default is the null literal; a date is the date form; an array or map
     * default is the container form, and an array or map with no default is the empty container
     * of its instantiation class; a string enum keeps the raw default, which the enum post-processing
     * turns into its member; any other scalar default is the literal of its kind. Anything else
     * has no default.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private String descriptorDefault(final ModelDescriptor descriptor, final Schema schema) {
        // A language that follows references reads the default of the referenced schema (an enum's or
        // a nullable model's own default); the others read only through aliases.
        final Schema unaliased = descriptor.followsReferencedDefaults()
                ? ModelUtils.getReferencedSchema(this.openAPI, schema)
                : ModelUtils.unaliasSchema(this.openAPI, schema);
        if (hasJsonNullDefault(unaliased)) {
            return descriptor.defaultForm(ModelDescriptor.DefaultForm.NULL);
        }
        final String dateDefault = toDateDefaultValue(unaliased);
        if (dateDefault != null) {
            return dateDefault;
        }
        if (ModelUtils.isArraySchema(unaliased) || ModelUtils.isMapSchema(unaliased)) {
            final String containerDefault = toContainerDefaultValue(unaliased);
            if (containerDefault != null) {
                return containerDefault;
            }
            final ModelDescriptor.Container container = !ModelUtils.isArraySchema(unaliased)
                    ? ModelDescriptor.Container.MAP
                    : Boolean.TRUE.equals(unaliased.getUniqueItems())
                            ? ModelDescriptor.Container.SET : ModelDescriptor.Container.LIST;
            final String empty = descriptor.defaultForm(ModelDescriptor.DefaultForm.EMPTY_CONTAINER);
            final String instantiation = descriptor.instantiation(container);
            return empty == null || instantiation == null ? null : empty.replace("{0}", instantiation);
        }
        final Object value = unaliased.getDefault();
        if (value == null) {
            return null;
        }
        if (ModelUtils.isStringSchema(unaliased)) {
            if (unaliased.getEnum() != null && !unaliased.getEnum().isEmpty()) {
                if (!descriptor.rawEnumDefaults()) {
                    return value.toString();
                }
                // A language that builds an enum from its raw value writes the literal, and a
                // referenced enum's default is that literal given to the enum's initialiser.
                final String literal = literalOf(descriptor, Literal.Kind.STRING, escapeStringDefault(String.valueOf(value)));
                final String raw = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_RAW_VALUE);
                if (schema.get$ref() != null && raw != null && literal != null) {
                    return ModelDescriptor.fill(raw, toModelName(ModelUtils.getSimpleRef(schema.get$ref())), literal);
                }
                return literal;
            }
            final String escaped = escapeStringDefault(String.valueOf(value));
            final io.github.mridang.codegen.generators.model.TypeNode.ScalarKind kind =
                    ScalarDefaults.kindOfStringFormat(unaliased.getFormat());
            final String typed = kind == null ? null
                    : ScalarDefaults.render(descriptor, kind, String.valueOf(unaliased.getDefault()));
            if (typed != null) {
                return expandModelLayout(typed);
            }
            final String formatted = descriptor.stringFormatDefault(unaliased.getFormat());
            if (formatted != null) {
                return formatted.replace("{0}", escaped);
            }
            // A format the language types apart from its string (a UUID, a duration, a byte array) cannot
            // hold a string literal, so the default is left out rather than written as code that does not compile.
            final String text = descriptor.scalarText(TypeNode.ScalarKind.STRING);
            if (unaliased.getFormat() != null && (!text.equals(getSchemaType(unaliased))
                    || !text.equals(descriptor.scalarText(
                            io.github.mridang.codegen.generators.model.ModelResolver.stringKind(unaliased.getFormat()))))) {
                return null;
            }
            final String quoted = descriptor.literal(Literal.Kind.STRING);
            // A language with no control pattern escapes the controls through its own string escape.
            final String literal = quoted != null && !descriptor.hasControlStringPattern()
                    ? quoted.replace("{0}", escaped)
                    : descriptor.stringLiteral(String.valueOf(value));
            final String wrapped = defaultForm(ModelDescriptor.DefaultForm.STRING, literal);
            return wrapped != null ? wrapped : literal;
        }
        if (ModelUtils.isLongSchema(unaliased)) {
            // An unformatted integer takes its own literal when the language types it apart (#270).
            final boolean apart = descriptor.unformattedInteger() != null
                    && NormalizeIntegerWidthRule.isUnformattedInteger(unaliased);
            return literalOf(descriptor, apart ? Literal.Kind.UNFORMATTED_INTEGER : Literal.Kind.INT64,
                    descriptor.groupDigits(String.valueOf(value)));
        }
        if (ModelUtils.isFloatSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.FLOAT32, String.valueOf(value));
        }
        if (ModelUtils.isDoubleSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.FLOAT64, String.valueOf(value));
        }
        if (ModelUtils.isNumberSchema(unaliased) || ModelUtils.isDecimalSchema(unaliased)) {
            // A format: decimal value is exact, so it takes the language's decimal form.
            if ("decimal".equals(unaliased.getFormat())) {
                final String decimal = ScalarDefaults.render(descriptor,
                        io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.DECIMAL, String.valueOf(value));
                if (decimal != null) {
                    return expandModelLayout(decimal);
                }
            }
            return literalOf(descriptor, Literal.Kind.DECIMAL, escapeText(String.valueOf(value)));
        }
        if (ModelUtils.isIntegerSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.INT32, descriptor.groupDigits(value.toString()));
        }
        if (ModelUtils.isBooleanSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.BOOL,
                    Boolean.parseBoolean(value.toString()) ? getTrueLiteral() : getFalseLiteral());
        }
        return null;
    }

    /** The literal of a kind in the descriptor's pattern, or null when it declares none. */
    @Nullable
    private static String literalOf(final ModelDescriptor descriptor, final Literal.Kind kind, final String text) {
        final String pattern = descriptor.literal(kind);
        return pattern == null ? null : pattern.replace("{0}", text);
    }

    /**
     * A default form of the descriptor filled with its values in order ({@code {0}}, {@code {1}}),
     * or null for a language without a descriptor or without the form.
     */
    @Nullable
    private String defaultForm(final ModelDescriptor.DefaultForm form, final String... values) {
        final ModelDescriptor descriptor = modelDescriptor();
        final String pattern = descriptor == null ? null : descriptor.defaultForm(form);
        return pattern == null ? null : ModelDescriptor.fill(expandModelLayout(pattern), values);
    }

    /**
     * Escapes the text of a string default for the body of the language's string literal, by the
     * descriptor's string escape. A language with more escapes overrides it.
     *
     * @param text the default's text
     * @return the escaped body
     */
    protected String escapeStringDefault(final String text) {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null ? descriptor.escapeString(text)
                : text.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** The separator of the elements of a container default. */
    private String defaultSeparator() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor == null ? ", " : descriptor.defaultSeparator();
    }

    /**
     * Renders the schema default of an array or map ({@code type: object} with typed
     * {@code additionalProperties}) property as a literal of the language, so an optional
     * property that is absent from a payload decodes to its default like a scalar one (D225).
     * Each element is rendered by the language's own {@link #toDefaultValue} on the item
     * schema, so a leaf is written exactly as a scalar default of that type is; nested arrays
     * and maps recurse. A member of a referenced string enum, a {@code date} or
     * {@code date-time} and a referenced model render through {@link #formatEnumDefault},
     * {@link #formatDateDefault}, {@link #formatDateTimeDefault} and
     * {@link #formatModelDefault}. Anything else yields {@code null}, and the property keeps no
     * default: a union, and an inline enum where the language does not type the array as a list
     * of that enum (see {@link #rendersInlineEnumDefaults}).
     *
     * @param schema the property schema
     * @return the literal, or {@code null} when the schema is no container with a default
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected final String toContainerDefaultValue(@Nullable final Schema schema) {
        if (schema == null) {
            return null;
        }
        final Schema resolved = ModelUtils.unaliasSchema(this.openAPI, schema);
        if (resolved == null || resolved.getDefault() == null) {
            return null;
        }
        return containerLiteral(resolved, plainDefault(resolved.getDefault()), null);
    }

    /**
     * The literal of an array or map default for a property whose codegen property is known,
     * so an element that is an inline string enum can name its generated member (D225).
     *
     * @param property the codegen property the schema produced
     * @return the literal, or {@code null} when the property carries no container default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    protected final String toContainerDefaultValue(
            @Nullable final Schema schema, @Nullable final CodegenProperty property) {
        if (schema == null || property == null) {
            return null;
        }
        final Schema resolved = ModelUtils.unaliasSchema(this.openAPI, schema);
        if (resolved == null || resolved.getDefault() == null) {
            return null;
        }
        return containerLiteral(resolved, plainDefault(resolved.getDefault()), property);
    }

    /** Converts a parsed JSON default (a Jackson node or plain Java value) to plain Java values. */
    @Nullable
    private static Object plainDefault(@Nullable final Object value) {
        if (value instanceof com.fasterxml.jackson.databind.JsonNode) {
            return plainJson((com.fasterxml.jackson.databind.JsonNode) value);
        }
        return value;
    }

    /**
     * Reads a JSON tree as plain values. A floating-point number is read as a
     * {@link java.math.BigDecimal}, so a decimal element keeps the digits the document holds
     * (a double would round them); an integral number is an {@code Integer}, a {@code Long} or
     * a {@code BigInteger}.
     */
    @Nullable
    private static Object plainJson(final com.fasterxml.jackson.databind.JsonNode node) {
        if (node.isObject()) {
            final Map<String, Object> object = new java.util.LinkedHashMap<>();
            node.properties().forEach(e -> object.put(e.getKey(), plainJson(e.getValue())));
            return object;
        }
        if (node.isArray()) {
            final List<Object> array = new ArrayList<>();
            node.forEach(element -> array.add(plainJson(element)));
            return array;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isFloatingPointNumber()) {
            return node.decimalValue();
        }
        if (node.isIntegralNumber()) {
            return node.bigIntegerValue().bitLength() < 32 ? (Object) node.intValue()
                    : node.bigIntegerValue().bitLength() < 64 ? (Object) node.longValue()
                    : node.bigIntegerValue();
        }
        return null;
    }

    /** Renders {@code value} as a literal of {@code schema}, or {@code null} if unsupported. */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private String containerLiteral(
            final Schema schema, @Nullable final Object value, @Nullable final CodegenProperty prop) {
        if (value == null) {
            return null;
        }
        final Schema resolved = ModelUtils.unaliasSchema(this.openAPI, schema);
        if (ModelUtils.isArraySchema(resolved)) {
            if (!(value instanceof List)) {
                return null;
            }
            final Schema items = ModelUtils.getSchemaItems(resolved);
            final CodegenProperty itemsProp = prop == null ? null : prop.items;
            final List<String> elements = new ArrayList<>();
            for (final Object element : (List<Object>) value) {
                final String literal = containerLiteral(items, element, itemsProp);
                if (literal == null) {
                    return null;
                }
                elements.add(literal);
            }
            final String itemType = itemsProp != null && itemsProp.isEnum
                    && itemsProp.allowableValues != null
                    ? inlineEnumType(itemsProp) : getTypeDeclaration(items);
            return formatArrayDefault(resolved, itemType, elements);
        }
        if (ModelUtils.isMapSchema(resolved)) {
            final Object additional = resolved.getAdditionalProperties();
            if (!(value instanceof Map) || !(additional instanceof Schema)) {
                return null;
            }
            final Schema values = (Schema) additional;
            final List<Map.Entry<String, String>> entries = new ArrayList<>();
            final CodegenProperty valuesProp = prop == null ? null : prop.additionalProperties;
            for (final Map.Entry<Object, Object> entry : ((Map<Object, Object>) value).entrySet()) {
                final String key = toDefaultValue(
                        new io.swagger.v3.oas.models.media.StringSchema()
                                ._default(String.valueOf(entry.getKey())));
                final String literal = containerLiteral(values, entry.getValue(), valuesProp);
                if (key == null || literal == null) {
                    return null;
                }
                entries.add(Map.entry(key, literal));
            }
            return formatMapDefault(resolved, getTypeDeclaration(values), entries);
        }
        if (!unionVariants(resolved).isEmpty()) {
            return unionLiteral(resolved, value, prop == null ? null : prop.dataType);
        }
        final String referenced = referencedName(resolved);
        if (referenced != null) {
            return referencedLiteral(referenced, value);
        }
        if (ModelUtils.isDateSchema(resolved) || ModelUtils.isDateTimeSchema(resolved)) {
            return dateDefault(resolved, value);
        }
        if (ModelUtils.isStringSchema(resolved) && resolved.getEnum() != null
                && !resolved.getEnum().isEmpty()) {
            return inlineEnumLiteral(resolved, value, prop);
        }
        if ("decimal".equals(resolved.getFormat()) && value instanceof Number) {
            /* The parser may hand a number over as a double; its text is the spec's digits. */
            return formatDecimalDefault(new java.math.BigDecimal(String.valueOf(value)));
        }
        final boolean plainString = ModelUtils.isStringSchema(resolved)
                && (resolved.getEnum() == null || resolved.getEnum().isEmpty())
                && getTypeDeclaration(resolved).equals(
                        getTypeDeclaration(new io.swagger.v3.oas.models.media.StringSchema()));
        final boolean scalar = (ModelUtils.isIntegerSchema(resolved)
                        || ModelUtils.isNumberSchema(resolved)
                        || ModelUtils.isBooleanSchema(resolved))
                && (resolved.getEnum() == null || resolved.getEnum().isEmpty());
        if (!plainString && !scalar) {
            return null;
        }
        if (plainString != (value instanceof String)) {
            return null;
        }
        final String own = formatScalarDefault(resolved, value);
        if (own != null) {
            return own;
        }
        final Schema leaf = new Schema<>();
        leaf.setType(ModelUtils.getType(resolved));
        final ModelDescriptor leafDescriptor = modelDescriptor();
        // The copy is not the schema the integer rule rewrote, so an unformatted integer is told
        // apart again here: it keeps its 32-bit literal in a language that types it apart (#270).
        final boolean unformattedInteger = leafDescriptor != null
                && leafDescriptor.unformattedInteger() != null
                && NormalizeIntegerWidthRule.isUnformattedInteger(resolved);
        leaf.setFormat(unformattedInteger ? null : resolved.getFormat());
        leaf.setDefault(value);
        return toDefaultValue(leaf);
    }

    /**
     * The language's own literal for a scalar default, or null to use the shared literal. A
     * language whose number types cannot hold every value of a format (Node's {@code bigint} for
     * {@code int64}) overrides this; the shared literal is the default for all others.
     *
     * @param resolved the schema the default belongs to
     * @param value the default the spec gives
     * @return the literal, or null for the shared one
     */
    @Nullable
    protected String formatScalarDefault(final Schema<?> resolved, final Object value) {
        return null;
    }

    /**
     * Marks an enum property for emission as its own enum class ({@code enumClass}) and, when the
     * property is an array whose elements are an inline enum, takes the array off the enum path:
     * the property stops being an enum (its field and codec are the container ones) and the
     * model's enum class is named by the returned type. The language then sets the container
     * type and the item flags it needs.
     *
     * @return the enum class the array's elements name, or {@code null} when no array was typed
     */
    @Nullable
    protected final String markInlineEnumArray(
            final CodegenModel model, final CodegenProperty property) {
        if (!property.isEnum) {
            return null;
        }
        property.vendorExtensions.put("enumClass", true);
        model.hasEnums = true;
        final CodegenProperty items = property.items;
        final CodegenProperty element = innermostArrayItem(property);
        if (!property.isContainer || items == null || element == null || element.allowableValues == null
                || property.enumName == null) {
            return null;
        }
        if (property.allowableValues == null) {
            property.allowableValues = element.allowableValues;
        }
        property.isEnum = false;
        return model.classname + property.enumName;
    }

    /**
     * The element an array's items chain ends in: the inline enum of an array of arrays of it, or
     * the items of a plain array. Null when the property has no items.
     */
    @Nullable
    protected static CodegenProperty innermostArrayItem(final CodegenProperty property) {
        CodegenProperty element = property.items;
        while (element != null && element.isArray && element.items != null) {
            element = element.items;
        }
        return element;
    }

    /**
     * The number of array levels of a property: 1 for an array, 2 for an array of arrays, and so on
     * down to the first item that is not an array.
     *
     * @param property an array property
     * @return the number of array levels, at least 1
     */
    protected static int arrayLevels(final CodegenProperty property) {
        int levels = 1;
        CodegenProperty item = property.items;
        while (item != null && item.isArray && item.items != null) {
            levels++;
            item = item.items;
        }
        return levels;
    }

    /**
     * The type of an array of an inline enum, with one container for each array level. The
     * enum class {@code enumType} is wrapped by {@code inner} once for every level below the
     * outermost, and by {@code outer} for the outermost, so an array of arrays of the enum keeps
     * both levels and no language flattens it into one. Each nested array item takes the type of
     * its own level, so a codec that reads the items reads the same nesting. Call it with the enum
     * class {@link #markInlineEnumArray} returned.
     *
     * @param property the array property, whose items chain holds the enum
     * @param enumType the enum class the model declares
     * @param outer wraps the outermost level, which may be a set or a list
     * @param inner wraps every nested level
     * @return the nested container type
     */
    protected final String inlineEnumArrayType(
            final CodegenProperty property,
            final String enumType,
            final UnaryOperator<String> outer,
            final UnaryOperator<String> inner) {
        final List<CodegenProperty> nested = new ArrayList<>();
        CodegenProperty item = property.items;
        while (item != null && item.isArray && item.items != null) {
            nested.add(item);
            item = item.items;
        }
        String type = enumType;
        for (int i = nested.size() - 1; i >= 0; i--) {
            type = inner.apply(type);
            nested.get(i).dataType = type;
        }
        return outer.apply(type);
    }

    /**
     * Applies {@code action} to the property and to its copies in the model's var lists. The
     * model keeps the same property in {@code vars}, {@code allVars}, {@code requiredVars} and
     * {@code optionalVars}, and a template may read any of them, so a change must reach each.
     *
     * @param model the model the property belongs to
     * @param property the property a post-processing step has just visited
     * @param action the change to apply to each copy with the property's name
     */
    @SuppressWarnings("ReferenceEquality")
    protected final void forEachPropertyCopy(
            final CodegenModel model,
            final CodegenProperty property,
            final java.util.function.Consumer<CodegenProperty> action) {
        final List<List<CodegenProperty>> lists =
                Arrays.asList(model.vars, model.allVars, model.requiredVars, model.optionalVars);
        for (final List<CodegenProperty> list : lists) {
            if (list == null) {
                continue;
            }
            for (final CodegenProperty copy : list) {
                /* The same object, or the copy of it the model keeps in another list. */
                if (copy == property
                        || (copy.baseName != null && copy.baseName.equals(property.baseName))) {
                    action.accept(copy);
                }
            }
        }
    }

    /**
     * Whether the language types an array of an inline enum as a list of that enum, so an element
     * default can name its member. A language whose array is typed as one enum keeps the default
     * dropped until that typing is fixed (D225).
     *
     * @return {@code false} unless the language overrides it
     */
    protected boolean rendersInlineEnumDefaults() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.inlineEnumDefaults();
    }

    /** A model named in a default: its reference when the descriptor declares types, else its name. */
    private String defaultTypeReference(final String type) {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.declaresTypes()
                ? DescriptorTypes.modelReference(type, descriptor, modelPackage) : type;
    }

    /**
     * The type a language names an inline enum with, as an element default writes it.
     *
     * @param items the codegen property of the enum elements
     * @return the type name, {@code datatypeWithEnum} unless a language names it otherwise
     */
    protected String inlineEnumType(final CodegenProperty items) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.nestsInlineEnums() && !descriptor.nestedEnumsBareInOwner()) {
            return currentModelClassname() + descriptor.nestingSeparator() + items.datatypeWithEnum;
        }
        if (descriptor != null && descriptor.inlineEnumsInModel()) {
            return currentModelClassname() + items.datatypeWithEnum;
        }
        if (descriptor != null && (descriptor.typesInlineEnumArrays() || descriptor.inlineEnumsNamedByOwner())) {
            return currentModelClassname() + items.datatypeWithEnum;
        }
        return items.datatypeWithEnum;
    }

    /**
     * Lets a language adjust a container default before it is stored on the property, for
     * example to make it a constant. The default is the rendered literal otherwise.
     *
     * @param literal the rendered literal
     * @return the literal the property holds
     */
    protected String containerDefaultLiteral(final String literal) {
        return literal;
    }

    /**
     * The member of an inline string enum that an element default names: the generated enum's
     * type and the member the wire value maps to (D225). Null when the value is not one of the
     * enum's values or the codegen property carries no enum for it.
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private String inlineEnumLiteral(
            final Schema resolved, @Nullable final Object value, @Nullable final CodegenProperty prop) {
        if (!rendersInlineEnumDefaults() || prop == null || !(value instanceof String)
                || !resolved.getEnum().contains(value) || prop.allowableValues == null
                || !(prop.allowableValues.get("enumVars") instanceof List)) {
            return null;
        }
        final String wire = (String) value;
        for (final Object entry : (List<Object>) prop.allowableValues.get("enumVars")) {
            if (entry instanceof Map && wire.equals(((Map<String, Object>) entry).get("wire"))) {
                Object name = ((Map<String, Object>) entry).get("name");
                if (name == null || String.valueOf(name).isEmpty()) {
                    /* Dart names its variants in lower case. */
                    name = ((Map<String, Object>) entry).get("nameLowercase");
                }
                if (name == null || String.valueOf(name).isEmpty() || prop.datatypeWithEnum == null) {
                    /* The language names no member for this enum (dart types an array of inline
                     * enum as one enum), so the element has no literal and the default is dropped. */
                    return null;
                }
                return formatEnumDefault(inlineEnumType(prop), String.valueOf(name));
            }
        }
        return null;
    }

    /**
     * The branches of a union: its {@code oneOf}, else its {@code anyOf}. Empty when the schema is
     * no union.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<Schema> unionVariants(@Nullable final Schema schema) {
        if (schema == null) {
            return List.of();
        }
        if (schema.getOneOf() != null && !schema.getOneOf().isEmpty()) {
            return schema.getOneOf();
        }
        if (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty()) {
            return schema.getAnyOf();
        }
        return List.of();
    }

    /**
     * Renders a union default (D235). The value must match exactly one branch: a discriminator
     * picks the branch its tag names, otherwise the branch is the only one whose JSON type or enum
     * accepts the value. A value that matches no branch or several is dropped with a warning, as
     * is a branch the value cannot be rendered as. The branch's literal is wrapped by
     * {@link #formatUnionDefault}.
     *
     * @param union     the union schema (oneOf or anyOf)
     * @param value     the default as plain values
     * @param unionType the language's type name of the union
     * @return the literal, or {@code null} when the default is dropped
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private String unionLiteral(
            final Schema union, @Nullable final Object value, @Nullable final String unionType) {
        if (value == null || unionType == null) {
            return null;
        }
        final List<Schema> variants = unionVariants(union);
        final Integer branch = matchedUnionBranch(union, value);
        if (branch == null) {
            LOGGER.warn("The default {} of union {} matches no single branch, so it is dropped",
                    value, unionType);
            return null;
        }
        final Schema variant = variants.get(branch);
        final String literal = containerLiteral(variant, value, null);
        /* A reference to a scalar alias names no model: the branch is the scalar the alias stands for. */
        final Schema aliased = variant.get$ref() == null ? null
                : ModelUtils.getSchema(this.openAPI, ModelUtils.getSimpleRef(variant.get$ref()));
        final String branchType = variant.get$ref() != null
                && !(aliased != null && isScalarAlias(aliased))
                ? toModelName(ModelUtils.getSimpleRef(variant.get$ref()))
                : getTypeDeclaration(aliased != null ? aliased : variant);
        final String wrapped = literal == null ? null
                : formatUnionDefault(unionType, branch, branchType, literal,
                        union.getOneOf() == null || union.getOneOf().isEmpty());
        if (wrapped == null) {
            LOGGER.warn("The default {} of union {} cannot be written as branch {}, so it is dropped",
                    value, unionType, branchType);
        }
        return wrapped;
    }

    /** True when a component is a plain scalar (no enum, no members): a reference to it names no model. */
    @SuppressWarnings("rawtypes")
    private static boolean isScalarAlias(final Schema schema) {
        return schema.getEnum() == null
                && (schema.getProperties() == null || schema.getProperties().isEmpty())
                && !ModelUtils.isComposedSchema(schema)
                && (ModelUtils.isStringSchema(schema) || ModelUtils.isIntegerSchema(schema)
                        || ModelUtils.isNumberSchema(schema) || ModelUtils.isBooleanSchema(schema));
    }

    /**
     * The index of the one branch a union default matches, or {@code null} when none or several
     * do.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private Integer matchedUnionBranch(final Schema union, final Object value) {
        final List<Schema> variants = unionVariants(union);
        final io.swagger.v3.oas.models.media.Discriminator discriminator = union.getDiscriminator();
        if (discriminator != null && discriminator.getPropertyName() != null) {
            if (!(value instanceof Map)) {
                return null;
            }
            final Object tag = ((Map<?, ?>) value).get(discriminator.getPropertyName());
            if (!(tag instanceof String)) {
                return null;
            }
            final String mapped = discriminator.getMapping() == null
                    ? null : discriminator.getMapping().get(tag);
            final String target = mapped == null
                    ? (String) tag : ModelUtils.getSimpleRef(mapped);
            for (int index = 0; index < variants.size(); index++) {
                final Schema variant = variants.get(index);
                if (variant.get$ref() != null
                        && target.equals(ModelUtils.getSimpleRef(variant.get$ref()))) {
                    return index;
                }
            }
            return null;
        }
        Integer found = null;
        for (int index = 0; index < variants.size(); index++) {
            if (acceptsDefault(variants.get(index), value)) {
                if (found != null) {
                    return null;
                }
                found = index;
            }
        }
        return found;
    }

    /** Whether a union branch accepts a default value by its JSON type or its enum. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private boolean acceptsDefault(final Schema variant, final Object value) {
        final Schema resolved = variant.get$ref() == null ? variant
                : ModelUtils.getSchema(this.openAPI, ModelUtils.getSimpleRef(variant.get$ref()));
        if (resolved == null) {
            return false;
        }
        if (resolved.getEnum() != null && !resolved.getEnum().isEmpty()) {
            return resolved.getEnum().stream().anyMatch(member -> member.equals(value));
        }
        if (ModelUtils.isComposedSchema(resolved)) {
            return false;
        }
        if (ModelUtils.isStringSchema(resolved)) {
            return value instanceof String;
        }
        if (ModelUtils.isIntegerSchema(resolved)) {
            return value instanceof Integer || value instanceof Long
                    || value instanceof java.math.BigInteger;
        }
        if (ModelUtils.isNumberSchema(resolved)) {
            return value instanceof Number;
        }
        if (ModelUtils.isBooleanSchema(resolved)) {
            return value instanceof Boolean;
        }
        if (ModelUtils.isArraySchema(resolved)) {
            return value instanceof List;
        }
        return value instanceof Map && (ModelUtils.isMapSchema(resolved)
                || ModelUtils.isObjectSchema(resolved) || resolved.getProperties() != null);
    }

    /**
     * Wraps the literal of the matched branch as the language's union type (D235). The default
     * writes nothing, so a language opts in by overriding this; a union whose branch cannot be
     * built as a literal of the union stays dropped.
     *
     * @param unionType  the language's type name of the union
     * @param branch     the index of the matched branch in the union's {@code oneOf} or
     *                   {@code anyOf}
     * @param branchType the language's type name of the matched branch
     * @param literal    the branch's default rendered as a literal of its type
     * @param anyOf      true when the union is an {@code anyOf}; a language whose {@code oneOf} and
     *                   {@code anyOf} are different shapes (Rust: an enum and a struct of options)
     *                   overrides this form, and the default delegates to the four-argument hook
     * @return the literal of the union, or {@code null} when the language writes no such default
     */
    @Nullable
    protected String formatUnionDefault(
            final String unionType,
            final int branch,
            final String branchType,
            final String literal,
            final boolean anyOf) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (anyOf && descriptor != null && descriptor.defaultForm(ModelDescriptor.DefaultForm.INCLUSIVE_UNION) != null) {
            return unionForm(ModelDescriptor.DefaultForm.INCLUSIVE_UNION, unionType, branchType, literal);
        }
        return formatUnionDefault(unionType, branch, branchType, literal);
    }

    /**
     * A union default in the descriptor's form: {@code {0}} the union's type, {@code {1}} the branch
     * literal, {@code {2}} the branch's type, {@code {3}} that type with a lower-case first letter,
     * {@code {4}} the name of the branch's variant and {@code {5}} that name in snake case.
     */
    @Nullable
    private String unionForm(final ModelDescriptor.DefaultForm form, final String unionType,
            final String branchType, final String literal) {
        final ModelDescriptor descriptor = requireModelDescriptor("union default");
        final String pattern = defaultForm(form);
        if (pattern == null || !DescriptorTypes.wrapsUnionDefault(descriptor, branchType)) {
            return null;
        }
        /* {2} is the raw type of the branch (Swift's fromString); {3} is the same name in field casing,
         * which Dart's named constructor takes (string, int). */
        final String fieldCased = branchType.isEmpty()
                ? branchType : Character.toLowerCase(branchType.charAt(0)) + branchType.substring(1);
        final String variant = descriptor.variantBaseName(branchType);
        return ModelDescriptor.fill(pattern, unionType, literal, branchType, fieldCased, variant,
                NamingConvention.SNAKE_CASE.apply(variant));
    }

    /** The union default of a language whose {@code oneOf} and {@code anyOf} share one shape. */
    @Nullable
    protected String formatUnionDefault(
            final String unionType, final int branch, final String branchType, final String literal) {
        return modelDescriptor() == null ? null
                : unionForm(ModelDescriptor.DefaultForm.UNION, unionType, branchType, literal);
    }

    /**
     * The component name a schema references, directly or through a one-element {@code allOf}
     * (the normaliser's spelling of a {@code $ref} with siblings), or {@code null}.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private static String referencedName(final Schema schema) {
        String ref = schema.get$ref();
        if (ref == null && schema.getAllOf() != null && schema.getAllOf().size() == 1
                && schema.getAllOf().get(0) instanceof Schema) {
            ref = ((Schema) schema.getAllOf().get(0)).get$ref();
        }
        return ref == null ? null : ModelUtils.getSimpleRef(ref);
    }

    /**
     * Renders an element of a container default that is a referenced component: a member of
     * a string enum through {@link #formatEnumDefault}, or a model built from the JSON object
     * through {@link #formatModelDefault}. A primitive alias renders as its target type.
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private String referencedLiteral(final String name, final Object value) {
        final Schema target = this.openAPI == null ? null : ModelUtils.getSchema(this.openAPI, name);
        if (target == null) {
            return null;
        }
        if (!unionVariants(target).isEmpty()) {
            return unionLiteral(target, value, toModelName(name));
        }
        if (target.getEnum() != null && !target.getEnum().isEmpty()) {
            if (!ModelUtils.isStringSchema(target) || !(value instanceof String)
                    || !target.getEnum().contains(value)) {
                return null;
            }
            return formatEnumDefault(
                    toModelName(name), enumMemberName(target, (String) value, "String"));
        }
        if (ModelUtils.isComposedSchema(target) || ModelUtils.isMapSchema(target)
                || target.getProperties() == null || target.getProperties().isEmpty()) {
            /* A union or a free-form object has no constructor to write; an alias of a
             * primitive or container is written as its target. */
            if (ModelUtils.isComposedSchema(target) || ModelUtils.isObjectSchema(target)
                    || ModelUtils.isMapSchema(target)) {
                return null;
            }
            return containerLiteral(target, value, null);
        }
        if (!(value instanceof Map)) {
            return null;
        }
        final Map<String, Object> object = (Map<String, Object>) value;
        final Map<String, Schema> properties = target.getProperties();
        if (!properties.keySet().containsAll(object.keySet())) {
            return null;
        }
        final List<String> required =
                target.getRequired() == null ? List.of() : target.getRequired();
        final List<ModelDefaultField> fields = new ArrayList<>();
        for (final Map.Entry<String, Schema> property : properties.entrySet()) {
            final String key = property.getKey();
            final boolean isRequired = required.contains(key);
            if (!object.containsKey(key)) {
                if (isRequired) {
                    return null;
                }
                continue;
            }
            final String literal = containerLiteral(property.getValue(), object.get(key), null);
            if (literal == null) {
                return null;
            }
            fields.add(new ModelDefaultField(toVarName(key), isRequired, literal));
        }
        final ModelDescriptor descriptor = modelDescriptor();
        if (!required.isEmpty() && descriptor != null
                && descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_ZERO) != null) {
            /* The constructor takes the required values in the form the field holds, so the default
             * starts from the zero value and sets every field through its setter. */
            final StringBuilder literal = new StringBuilder(defaultForm(
                    ModelDescriptor.DefaultForm.MODEL_ZERO, defaultTypeReference(toModelName(name))));
            for (final ModelDefaultField field : fields) {
                literal.append(defaultForm(
                        ModelDescriptor.DefaultForm.MODEL_CHAINED_FIELD, field.varName, field.literal));
            }
            return literal.toString();
        }
        return formatModelDefault(toModelName(name), fields);
    }

    /**
     * Renders a {@code decimal} element of a container default as the language's exact decimal
     * value. The default writes the scalar literal of the element, which is the language's
     * {@link #toDefaultValue} of a decimal leaf.
     *
     * @param value the exact value the spec wrote
     * @return the literal, or {@code null} when the language writes no decimal default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    protected String formatDecimalDefault(final java.math.BigDecimal value) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && !descriptor.decimalElementDefaults()) {
            // A language whose decimal takes no element literal writes no decimal element default (D225).
            return null;
        }
        final String decimal = defaultForm(ModelDescriptor.DefaultForm.DECIMAL, value.toPlainString());
        if (decimal != null) {
            return decimal;
        }
        /* A literal that only prints the digits holds a float, not an exact decimal, so only a
         * wrapping literal (Decimal("1.5")) is the element's value. */
        final String declared = descriptorLiteral(Literal.Kind.DECIMAL, value.toPlainString());
        if (declared != null && !declared.equals(value.toPlainString())) {
            return declared;
        }
        final Schema leaf = new Schema<>();
        leaf.setType("number");
        leaf.setFormat("decimal");
        leaf.setDefault(value);
        return toDefaultValue(leaf);
    }

    /** Renders a {@code date} or {@code date-time} default through the language's hook. */
    @Nullable
    @SuppressWarnings("rawtypes")
    private String dateDefault(final Schema schema, final Object value) {
        final boolean dateTime = ModelUtils.isDateTimeSchema(schema);
        final String wire;
        if (value instanceof java.util.Date) {
            final java.time.Instant instant = ((java.util.Date) value).toInstant();
            wire = dateTime
                    ? instant.atOffset(java.time.ZoneOffset.UTC).toString()
                    : instant.atOffset(java.time.ZoneOffset.UTC).toLocalDate().toString();
        } else if (value instanceof java.time.OffsetDateTime) {
            wire = value.toString();
        } else if (value instanceof String) {
            wire = (String) value;
        } else {
            return null;
        }
        try {
            if (dateTime) {
                return formatDateTimeDefault(java.time.OffsetDateTime.parse(wire));
            }
            return formatDateDefault(java.time.LocalDate.parse(wire));
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    /**
     * Renders the default of a {@code date} or {@code date-time} scalar schema as the
     * language's native value (D225), or {@code null} when the schema is neither or has no
     * valid default. Each language's {@code toDefaultValue} calls this first.
     *
     * @param schema the resolved property schema
     * @return the literal, or {@code null}
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    protected final String toDateDefaultValue(@Nullable final Schema schema) {
        if (schema == null || schema.getDefault() == null
                || !(ModelUtils.isDateSchema(schema) || ModelUtils.isDateTimeSchema(schema))) {
            return null;
        }
        return dateDefault(schema, schema.getDefault());
    }

    /**
     * Renders a member of a referenced string enum inside a container default, written as the
     * language writes the scalar default of a property of that enum type.
     *
     * @param enumType the enum's type name
     * @param member   the generated member name
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    protected String formatEnumDefault(final String enumType, final String member) {
        final ModelDescriptor descriptor = modelDescriptor();
        final String spelled = descriptor != null
                && descriptor.enumMemberSpelling() == ModelDescriptor.EnumMemberSpelling.LOWER_CASE
                ? member.toLowerCase(Locale.ROOT) : member;
        return defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER, defaultTypeReference(enumType), spelled);
    }

    /**
     * Renders a {@code date} default as the language's native date value.
     *
     * @param date the parsed date
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    protected String formatDateDefault(final java.time.LocalDate date) {
        final String literal = descriptorLiteral(Literal.Kind.DATE, date.toString());
        return literal != null ? literal : defaultForm(ModelDescriptor.DefaultForm.DATE, date.toString(),
                Integer.toString(date.getYear()), Integer.toString(date.getMonthValue()),
                Integer.toString(date.getDayOfMonth()));
    }

    /**
     * Renders a {@code date-time} default as the language's native date-time value.
     *
     * @param dateTime the parsed instant with its offset
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    protected String formatDateTimeDefault(final java.time.OffsetDateTime dateTime) {
        final String literal = descriptorLiteral(Literal.Kind.DATE_TIME,
                dateTime.format(java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSxxx")));
        if (literal != null) {
            return literal;
        }
        // {1} is the instant as seconds since the Unix epoch, with no trailing zeros.
        final java.math.BigDecimal seconds = java.math.BigDecimal.valueOf(dateTime.toEpochSecond())
                .add(java.math.BigDecimal.valueOf(dateTime.getNano(), 9))
                .stripTrailingZeros();
        final Object[] parts = {dateTime.toString(), seconds.toPlainString(), dateTime.getYear(),
            dateTime.getMonthValue(), dateTime.getDayOfMonth(), dateTime.getHour(), dateTime.getMinute(),
            dateTime.getSecond(), dateTime.getNano(), dateTime.getOffset().getTotalSeconds()};
        final String[] args = Arrays.stream(parts).map(String::valueOf).toArray(String[]::new);
        final String offset = dateTime.getOffset().getTotalSeconds() == 0
                ? null : defaultForm(ModelDescriptor.DefaultForm.DATE_TIME_OFFSET, args);
        return offset != null ? offset : defaultForm(ModelDescriptor.DefaultForm.DATE_TIME, args);
    }

    /**
     * Renders a model inside a container default from the properties the JSON object sets, in
     * the order the schema declares them; a property the object leaves out keeps the model's
     * own default.
     *
     * @param modelType the model's type name
     * @param fields    each property the object sets, rendered as a literal
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    protected String formatModelDefault(
            final String modelType, final List<ModelDefaultField> fields) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (fields.isEmpty() && descriptor != null
                && descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_EMPTY) != null) {
            return defaultForm(ModelDescriptor.DefaultForm.MODEL_EMPTY, modelType);
        }
        final List<String> setters = new ArrayList<>();
        final StringBuilder chained = new StringBuilder();
        final List<ModelDefaultField> ordered = new ArrayList<>(fields);
        if (descriptor != null && descriptor.requiredArgumentsFirst()) {
            // A stable sort: the required fields in declared order, then the optional ones.
            ordered.sort((a, b) -> Boolean.compare(!a.required, !b.required));
        }
        final boolean chains = descriptor != null
                && descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_CHAINED_FIELD) != null;
        for (final ModelDefaultField field : ordered) {
            if (chains && descriptor != null && !field.required) {
                final String bare = field.varName.startsWith(descriptor.escapeText())
                        ? field.varName.substring(descriptor.escapeText().length()) : field.varName;
                chained.append(defaultForm(ModelDescriptor.DefaultForm.MODEL_CHAINED_FIELD, bare, field.literal));
                continue;
            }
            final String setter = defaultForm(ModelDescriptor.DefaultForm.MODEL_FIELD, field.varName, field.literal);
            if (setter == null) {
                return null;
            }
            setters.add(setter);
        }
        final String model = defaultForm(ModelDescriptor.DefaultForm.MODEL, defaultTypeReference(modelType),
                String.join(descriptor == null ? "" : descriptor.modelFieldSeparator(), setters));
        return model == null ? null : model + chained;
    }

    /** One property of a model written inside a container default (D225). */
    protected static final class ModelDefaultField {
        /** The property's name in the language. */
        public final String varName;
        /** Whether the schema requires the property. */
        public final boolean required;
        /** The property's value rendered as a literal of its type. */
        public final String literal;

        ModelDefaultField(final String varName, final boolean required, final String literal) {
            this.varName = varName;
            this.required = required;
            this.literal = literal;
        }
    }

    /**
     * Renders an array default from its rendered elements. The default writes nothing, so a
     * language opts in to container defaults (D225) by overriding this and
     * {@link #formatMapDefault}.
     *
     * @param schema   the array schema
     * @param itemType the declared type of an element
     * @param elements each element rendered as a literal
     * @return the literal, or {@code null} when the language writes no container default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    protected String formatArrayDefault(
            final Schema schema, final String itemType, final List<String> elements) {
        final String joined = String.join(defaultSeparator(), elements);
        if (elements.size() > 1 && elements.stream().anyMatch(each -> each.contains("("))) {
            final String wrapped = defaultForm(Boolean.TRUE.equals(schema.getUniqueItems())
                    ? ModelDescriptor.DefaultForm.SET_OF_CALLS : ModelDescriptor.DefaultForm.LIST_OF_CALLS,
                    String.join(",\n        ", elements), itemType);
            if (wrapped != null) {
                return wrapped;
            }
        }
        if (Boolean.TRUE.equals(schema.getUniqueItems())) {
            final String emptySet = defaultForm(ModelDescriptor.DefaultForm.EMPTY_SET);
            if (elements.isEmpty() && emptySet != null) {
                return emptySet;
            }
            final String set = defaultForm(ModelDescriptor.DefaultForm.SET, joined, itemType);
            if (set != null) {
                return set;
            }
        }
        return defaultForm(ModelDescriptor.DefaultForm.LIST, joined, itemType);
    }

    /**
     * Renders a map default from its rendered entries, keys first, in the order the
     * specification writes them.
     *
     * @param schema    the map schema
     * @param valueType the declared type of a value
     * @param entries   each key and value rendered as literals
     * @return the literal, or {@code null} when the language writes no container default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    protected String formatMapDefault(
            final Schema schema,
            final String valueType,
            final List<Map.Entry<String, String>> entries) {
        final String empty = defaultForm(ModelDescriptor.DefaultForm.EMPTY_MAP);
        if (entries.isEmpty() && empty != null) {
            return empty;
        }
        final List<String> pairs = new ArrayList<>();
        for (final Map.Entry<String, String> entry : entries) {
            final String pair = defaultForm(ModelDescriptor.DefaultForm.MAP_ENTRY, entry.getKey(), entry.getValue());
            if (pair == null) {
                return null;
            }
            pairs.add(pair);
        }
        final String emptyMap = pairs.isEmpty() ? defaultForm(ModelDescriptor.DefaultForm.EMPTY_MAP) : null;
        return emptyMap != null ? emptyMap
                : defaultForm(ModelDescriptor.DefaultForm.MAP, String.join(defaultSeparator(), pairs), valueType);
    }

    /**
     * Produces the full type declaration for a schema,
     * including generic type parameters for arrays and maps.
     * Delegates to {@link #formatArrayType} and
     * {@link #formatMapType} so subclasses can customize the
     * generic syntax per language.
     */
    @SuppressWarnings("rawtypes")
    @Override
    public String getTypeDeclaration(Schema schema) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || !descriptor.declaresTypes()) {
            return sharedTypeDeclaration(schema);
        }
        if (descriptor.erasesContainerItems() && ModelUtils.isArraySchema(schema)) {
            return Boolean.TRUE.equals(schema.getUniqueItems()) ? descriptor.setName() : descriptor.listName();
        }
        if (descriptor.erasesContainerItems() && ModelUtils.isMapSchema(schema)) {
            return descriptor.mapName();
        }
        final String type = sharedTypeDeclaration(schema);
        // A reference to a free-form object names no model, so its map type is already the declaration.
        if (schema.get$ref() != null && !schema.get$ref().isBlank() && !languageSpecificPrimitives.contains(type)
                && unaliasedContainerElement(schema) == null) {
            return DescriptorTypes.modelReference(toModelName(type), descriptor, modelPackage);
        }
        return type;
    }

    @SuppressWarnings("rawtypes")
    private String sharedTypeDeclaration(Schema schema) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (ModelUtils.isArraySchema(schema)) {
            final Schema inner = ModelUtils.getSchemaItems(schema);
            if (descriptor != null && descriptor.setPattern() != null
                    && !(descriptor.setsOnlyInModels() && ModelUtils.isSet(schema))) {
                // A descriptor that declares its set pattern spells every container from its patterns.
                final String pattern = ModelUtils.isSet(schema) ? descriptor.setPattern() : descriptor.listPattern();
                return pattern.replace("{0}", getTypeDeclaration(inner));
            }
            return formatArrayType(getSchemaType(schema), getTypeDeclaration(inner));
        } else if (ModelUtils.isMapSchema(schema)) {
            final String valueType =
                    Optional.ofNullable(ModelUtils.getAdditionalProperties(schema))
                            .map(this::getTypeDeclaration)
                            .orElseGet(this::getMapDefaultValueType);
            if (descriptor != null && descriptor.setPattern() != null) {
                return descriptor.mapPattern().replace("{0}", valueType);
            }
            return formatMapType(getSchemaType(schema), getMapKeyType(), valueType);
        }
        if (schema.get$ref() != null) {
            final Schema aliased = unaliasedContainerElement(schema);
            if (aliased != null) {
                return sharedTypeDeclaration(aliased);
            }
            final String model = toModelName(ModelUtils.getSimpleRef(schema.get$ref()));
            if (shadowableBuiltinTypes().containsKey(model)) {
                return qualifiedModelReference(model);
            }
        }
        return super.getTypeDeclaration(schema);
    }

    private static final int MAX_ALIAS_HOPS = 32;

    /**
     * True for a schema that only wraps one reference, an {@code allOf} of a single {@code $ref}
     * with no properties of its own (a reference that carries its own title or description is
     * rewritten into this shape), so it stands for what the reference names.
     */
    @SuppressWarnings("rawtypes")
    private static boolean isSingleReferenceWrapper(final Schema schema) {
        return schema.getAllOf() != null && schema.getAllOf().size() == 1
                && ((Schema) schema.getAllOf().get(0)).get$ref() != null
                && schema.getProperties() == null && schema.getOneOf() == null && schema.getAnyOf() == null
                && schema.getEnum() == null && schema.getDiscriminator() == null;
    }

    /**
     * What a {@code $ref} stands for when it names no class: a scalar alias (a named string or
     * integer with a format or pattern, RC-14) is the scalar it aliases, and a free-form object (RC-1)
     * is an untyped map. Neither has a model, so a container that names the reference writes a
     * class that does not exist, and the language's own scalar or map type is the right element.
     *
     * @param ref the {@code $ref} schema
     * @return the schema to declare in its place, or null when the reference names a model
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Schema unaliasedContainerElement(final Schema ref) {
        if (openAPI == null) {
            return null;
        }
        Schema target = ModelUtils.getReferencedSchema(openAPI, ref);
        for (int hop = 0; hop < MAX_ALIAS_HOPS && target != null; hop++) {
            if (target.get$ref() != null) {
                target = ModelUtils.getReferencedSchema(openAPI, target);
            } else if (isSingleReferenceWrapper(target)) {
                target = ModelUtils.getReferencedSchema(openAPI, (Schema) target.getAllOf().get(0));
            } else {
                break;
            }
        }
        if (target == null || target.get$ref() != null || isSingleReferenceWrapper(target)) {
            return null;
        }
        if (ModelUtils.isFreeFormObject(target, openAPI) && target.getEnum() == null) {
            final Schema map = new io.swagger.v3.oas.models.media.MapSchema();
            map.setAdditionalProperties(true);
            return map;
        }
        final boolean scalar = target.getProperties() == null
                && target.getAllOf() == null && target.getOneOf() == null && target.getAnyOf() == null
                && target.getEnum() == null && target.getItems() == null
                && !ModelUtils.isMapSchema(target) && !ModelUtils.isArraySchema(target)
                && ModelUtils.getType(target) != null && !"object".equals(ModelUtils.getType(target))
                && !"array".equals(ModelUtils.getType(target));
        if (scalar) {
            final Schema copy = new Schema();
            copy.setType(ModelUtils.getType(target));
            copy.setFormat(target.getFormat());
            return copy;
        }
        return null;
    }

    /**
     * The spelling a model reference takes when the model's name is a built-in the SDK's own
     * templates also use (see {@link #shadowableBuiltinTypes()}): a file that imports the built-in's
     * namespace sees the bare name as ambiguous (C# CS0104 for a model {@code Task}). A language
     * whose namespaces can clash overrides this to name the model through its package, for example
     * {@code global::<package>.Models.Task}; the declaration keeps the plain name. The default is the
     * plain model name.
     *
     * @param modelName the model's name, which equals a shadowable built-in
     * @return the spelling a reference to the model takes in the SDK's code
     */
    protected String qualifiedModelReference(final String modelName) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || descriptor.qualifiedReference() == null) {
            return modelName;
        }
        return expandModelLayout(descriptor.qualifiedReference()).replace("{0}", modelName);
    }

    /**
     * Formats an array type declaration with the given container
     * and inner type using the template returned by
     * {@link #getArrayTypeTemplate()}. The template uses
     * {@code %1$s} for the container and {@code %2$s} for the
     * inner type. This method is {@code final}; override
     * {@link #getArrayTypeTemplate()} instead.
     */
    @SuppressFBWarnings(
            value = "FORMAT_STRING_MANIPULATION",
            justification = "Format string is a hardcoded subclass declaration, not user input")
    protected final String formatArrayType(String containerType, String innerType) {
        return String.format(getArrayTypeTemplate(), containerType, innerType);
    }

    /**
     * Formats a map type declaration with the given container,
     * key, and value types using the template returned by
     * {@link #getMapTypeTemplate()}. The template uses
     * {@code %1$s} for the container, {@code %2$s} for the key
     * type, and {@code %3$s} for the value type. This method is
     * {@code final}; override {@link #getMapTypeTemplate()} instead.
     */
    @SuppressFBWarnings(
            value = "FORMAT_STRING_MANIPULATION",
            justification = "Format string is a hardcoded subclass declaration, not user input")
    protected final String formatMapType(String containerType, String keyType, String valueType) {
        return String.format(getMapTypeTemplate(), containerType, keyType, valueType);
    }

    /**
     * Returns the default key type for map schemas. Most
     * languages use {@code String} but subclasses can override
     * for language-specific types like {@code string}.
     */
    protected String getMapKeyType() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor == null || descriptor.mapKey() == null ? "String" : descriptor.mapKey();
    }

    /**
     * Returns the default value type for map schemas when no
     * {@code additionalProperties} schema is specified. Most
     * languages use {@code Object} but subclasses can override.
     */
    protected String getMapDefaultValueType() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor == null || descriptor.mapDefaultValue() == null
                ? "Object" : descriptor.mapDefaultValue();
    }

    /**
     * Returns the declared type of the values of a schema's
     * {@code additionalProperties}, or {@code null} when it is absent,
     * boolean, or an untyped schema (so the bucket stays an any-map).
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    final String additionalPropertiesValueType(@Nullable Schema schema) {
        if (schema == null || !(schema.getAdditionalProperties() instanceof Schema)) {
            return null;
        }
        final Schema values = (Schema) schema.getAdditionalProperties();
        final boolean typed = values.get$ref() != null
                || values.getType() != null
                || (values.getTypes() != null && !values.getTypes().isEmpty());
        return typed ? getTypeDeclaration(values) : null;
    }

    /**
     * Fills {@code additionalPropertiesType} and hands the templates the
     * value node of a typed {@code additionalProperties} (issue 103). The
     * node is a property built from the value schema, so a template renders
     * the extras with the same partials it uses for the elements of a map
     * property. It lives in {@code vendorExtensions} under
     * {@code additionalPropertiesValue}, next to the boolean
     * {@code hasTypedAdditionalProperties}. A free-form value schema
     * ({@code true}, an empty schema or one with no type) sets neither, so
     * the bucket keeps the any-type.
     */
    @SuppressWarnings("rawtypes")
    private void populateTypedAdditionalProperties(CodegenModel built, @Nullable Schema schema) {
        final String valueType = additionalPropertiesValueType(schema);
        built.additionalPropertiesType = valueType;
        if (valueType == null || schema == null) {
            return;
        }
        final Schema values = (Schema) schema.getAdditionalProperties();
        // The upstream map handling names the value type as the model's parent; the
        // extras are a bucket, not inheritance, unless the schema really composes one.
        if (built.parent != null && (schema.getAllOf() == null || schema.getAllOf().isEmpty())) {
            built.parent = null;
        }
        final CodegenProperty node = fromProperty("additionalPropertiesValue", values, false);
        // The node gets the language's per-property fix-ups (a byte or date-time type
        // alias, an import flag) exactly like a declared property.
        // An OAS 3.1 `type: [T, "null"]` value schema can reach this point before the
        // nullable normalisation has folded it into `nullable: true`.
        if (values.getTypes() != null && values.getTypes().contains("null")) {
            node.isNullable = true;
        }
        postProcessModelProperty(built, node);
        built.vendorExtensions.put("additionalPropertiesValue", node);
        // A model, enum or container of them as the value type is imported like the type of
        // a declared property, so the languages with explicit imports can name it.
        addImports(built.imports, node);
        built.vendorExtensions.put("hasTypedAdditionalProperties", true);
    }

    /**
     * D188 (#85): a schema rewritten by {@link NormalizePrefixItemsRule} is a tuple model.
     * Sets {@code isTuple} and {@code tupleArity} on the model and {@code tupleIndex} on each
     * slot, so that templates can emit a positional type and its array codec without reading
     * the spec extension themselves. The properties keep the order of the prefixItems.
     */
    private static void markTuple(CodegenModel model, Schema<?> schema) {
        final Map<String, Object> extensions = schema.getExtensions();
        if (extensions == null || !Boolean.TRUE.equals(extensions.get(NormalizePrefixItemsRule.X_TUPLE))) {
            return;
        }
        model.vendorExtensions.put("isTuple", true);
        model.vendorExtensions.put("tupleArity", model.vars.size());
        for (int i = 0; i < model.vars.size(); i++) {
            model.vars.get(i).vendorExtensions.put("tupleIndex", i);
        }
    }

    /**
     * Records whether the source schema for this model declares
     * {@code unevaluatedProperties: false} (OAS 3.1 / JSON Schema
     * 2020-12 strict-mode). The flag is consumed by
     * {@link #postProcessModels(ModelsMap)} which copies it onto the
     * per-model {@link ModelMap} so templates can emit deserializers
     * that reject unknown JSON keys instead of silently capturing them.
     *
     * <p>Subclasses that override this method <strong>must</strong>
     * call {@code super.fromModel(name, schema)} to preserve the
     * detection. Gap AX.1.
     */
    @Override
    @SuppressWarnings("rawtypes")
    public CodegenModel fromModel(String name, Schema schema) {
        final String enclosing = currentModel;
        currentModel = toModelName(name);
        try {
            final CodegenModel model = buildModel(name, schema);
            addModelRoleImports(model);
            final ModelDescriptor descriptor = modelDescriptor();
            if (descriptor != null && descriptor.summaryEndsWithPeriod()) {
                model.description = endWithPeriod(model.description);
            }
            return model;
        } finally {
            currentModel = enclosing;
        }
    }

    /**
     * Appends a period to a doc summary that does not already end with sentence punctuation, for a
     * language whose documentation linter asks for one (google_checks {@code SummaryJavadoc}).
     *
     * @param text the summary
     * @return the summary ending in punctuation; {@code null} and blank text unchanged
     */
    @Nullable
    protected static String endWithPeriod(@Nullable String text) {
        if (text == null) {
            return null;
        }
        final String trimmed = text.stripTrailing();
        if (trimmed.isEmpty()) {
            return text;
        }
        final char last = trimmed.charAt(trimmed.length() - 1);
        if (last == '.' || last == '!' || last == '?') {
            return text;
        }
        return trimmed + ".";
    }

    /**
     * The name of the model whose properties are being built, so an inline enum element names the
     * enum the model declares (D225). Empty outside a model.
     */
    private String currentModel = "";

    /** The class name of the model whose properties are being built. */
    protected final String currentModelClassname() {
        return currentModel;
    }

    @SuppressWarnings("rawtypes")
    private CodegenModel buildModel(String name, Schema schema) {
        if (schema != null && schema.getUnevaluatedProperties() != null) {
            final Schema unevaluated = schema.getUnevaluatedProperties();
            if (Boolean.FALSE.equals(unevaluated.getBooleanSchemaValue())) {
                unevaluatedPropertiesFalseSchemas.add(name);
            }
        }
        final PropertyVarNames enclosingVarNames = propertyVarNames;
        propertyVarNames = new PropertyVarNames(reservedMemberNames());
        final CodegenModel built;
        try {
            built = super.fromModel(name, schema);
        } finally {
            propertyVarNames = enclosingVarNames;
        }
        if (built != null) {
            populateTypedAdditionalProperties(built, schema);
            markDiscriminatorDefault(name, built);
            markTuple(built, schema);
            resolveEnumOfModel(built, schema);
        }
        // Record enum models so referenced-enum properties (which carry
        // isEnum == false but a complexType naming the enum) can be told apart
        // from class-referencing properties during decorator emission.
        if (built != null && built.isEnum) {
            if (built.classname != null) {
                enumModelNames.add(built.classname);
            }
            if (built.name != null) {
                enumModelNames.add(built.name);
            }
        }
        return built;
    }

    /**
     * Returns {@code true} when {@code typeName} names a model that is itself an
     * enum (as recorded by {@link #fromModel(String, Schema)}). Used to suppress
     * class-only decorators on properties that reference a named enum.
     */
    protected final boolean isEnumModel(@Nullable String typeName) {
        return typeName != null && enumModelNames.contains(typeName);
    }

    /**
     * Whether a complexType is a type expression rather than the name of one class: an inline literal such
     * as a map of maps ({@code { [key: string]: unknown }}), or a generic. A template that needs a class to
     * decorate a property with or construct a value from (class-transformer's {@code @Type(() => X)}, or
     * {@code new X(...)}) must skip such a type, because the expression names no value at run time.
     *
     * @param complexType the codegen property's complexType, or null when it has none
     * @return true when the complexType is set and is not a single identifier
     */
    protected static boolean isInlineTypeExpression(@Nullable final String complexType) {
        return complexType != null && !complexType.matches("[A-Za-z_$][\\w$]*");
    }

    /**
     * Hands a discriminated model the variant its {@code defaultMapping} names (#87, D187):
     * {@code vendorExtensions.discriminatorDefault} is the variant's model name and
     * {@code discriminatorDefaultMappingName} the mapping key that names the same schema, or the
     * schema's own name when the mapping does not list it. A template decodes a payload whose
     * discriminator is missing or not in the mapping as that variant instead of failing.
     */
    private void markDiscriminatorDefault(String name, CodegenModel model) {
        final String target = discriminatorDefaults.get(name);
        if (target == null || model.discriminator == null) {
            return;
        }
        final String modelName = toModelName(target);
        String mappingName = target;
        if (model.discriminator.getMappedModels() != null) {
            for (final org.openapitools.codegen.CodegenDiscriminator.MappedModel mapped
                    : model.discriminator.getMappedModels()) {
                if (modelName.equals(mapped.getModelName())) {
                    mappingName = mapped.getMappingName();
                    break;
                }
            }
        }
        model.vendorExtensions.put("discriminatorDefault", modelName);
        model.vendorExtensions.put("discriminatorDefaultMappingName", mappingName);
        // Inside a {{#discriminator}} section the name vendorExtensions resolves to the
        // discriminator's own map, so the values are put there as well.
        model.discriminator.getVendorExtensions().put("discriminatorDefault", modelName);
        model.discriminator.getVendorExtensions().put("discriminatorDefaultMappingName", mappingName);
    }

    /**
     * Returns {@code true} when {@code typeName} names a generated model that is a
     * {@code oneOf} or {@code anyOf} wrapper, so a property of that type holds the
     * union's wire value (a scalar, an array or an object) rather than an object.
     */
    protected static boolean isUnionModel(@Nullable String typeName, List<Object> allModels) {
        if (typeName == null) {
            return false;
        }
        for (final Object candidate : allModels) {
            if (candidate instanceof CodegenModel
                    && typeName.equals(((CodegenModel) candidate).classname)) {
                return isUnionComposite((CodegenModel) candidate);
            }
        }
        return false;
    }

    /**
     * The same answer as {@link #isUnionModel(String, List)} from a map keyed by class name. A
     * property decorator pass asks this once per property, so a linear scan of every model per
     * property made a large spec quadratic.
     */
    protected static boolean isUnionModel(
            @Nullable String typeName, Map<String, CodegenModel> modelsByName) {
        if (typeName == null) {
            return false;
        }
        final CodegenModel model = modelsByName.get(typeName);
        return model != null && isUnionComposite(model);
    }

    /**
     * The variant type names of a oneOf that is emitted as a type alias, or an empty list when
     * {@code typeName} is not such a union. A oneOf with a discriminator, or whose every variant
     * is a generated model, is a wrapper class and returns an empty list. Templates pass the
     * returned names to the serializer's union decoder, so each name is a type the decoder knows.
     */
    protected static List<String> unionAliasVariants(
            @Nullable String typeName, Map<String, CodegenModel> modelsByName) {
        if (typeName == null) {
            return List.of();
        }
        final CodegenModel model = modelsByName.get(typeName);
        if (model == null || model.oneOf == null || model.oneOf.isEmpty()) {
            return List.of();
        }
        if (model.discriminator != null || modelsByName.keySet().containsAll(model.oneOf)) {
            return List.of();
        }
        return List.copyOf(model.oneOf);
    }

    private static boolean isUnionComposite(final CodegenModel model) {
        final org.openapitools.codegen.CodegenComposedSchemas composed = model.getComposedSchemas();
        return (model.oneOf != null && !model.oneOf.isEmpty())
                || (model.anyOf != null && !model.anyOf.isEmpty())
                || (composed != null
                        && ((composed.getOneOf() != null && !composed.getOneOf().isEmpty())
                                || (composed.getAnyOf() != null && !composed.getAnyOf().isEmpty())));
    }

    /**
     * Post-processes generated models to strip primitive parents,
     * apply enum naming conventions, sanitize byte-array example
     * values, and run all declarative post-processing hooks
     * (sorting, enum-on-primitive clearing, oneOf/anyOf filtering,
     * import-context building, type-decorator detection, and
     * type-substring context flag setting).
     */
    @Override
    public ModelsMap postProcessModels(ModelsMap objs) {
        final ModelsMap result = postProcessModelsOfAllLanguages(objs);
        if (modelDescriptor() != null) {
            for (final ModelMap modelMap : result.getModels()) {
                orderVariantsAsDeclared(modelMap.getModel());
            }
        }
        return result;
    }

    /**
     * Puts a union's variants in the order its {@code oneOf} or {@code anyOf} declares them (a
     * variant the composed schemas do not list keeps its place after them), so the order a template
     * prints is the declared one and not the order openapi-generator's set happens to have.
     */
    private static void orderVariantsAsDeclared(@Nullable final CodegenModel model) {
        if (model == null || model.getComposedSchemas() == null) {
            return;
        }
        if (model.oneOf != null) {
            model.oneOf = inDeclaredOrder(model.oneOf, model.getComposedSchemas().getOneOf());
        }
        if (model.anyOf != null) {
            model.anyOf = inDeclaredOrder(model.anyOf, model.getComposedSchemas().getAnyOf());
        }
    }

    private static Set<String> inDeclaredOrder(
            final Set<String> names, @Nullable final List<CodegenProperty> declared) {
        if (declared == null || names.isEmpty()) {
            return names;
        }
        final Set<String> ordered = new java.util.LinkedHashSet<>();
        for (final CodegenProperty variant : declared) {
            if (names.contains(variant.dataType)) {
                ordered.add(variant.dataType);
            }
        }
        ordered.addAll(names);
        return ordered;
    }

    /** The model post-processing every language shares, before the descriptor's variant order. */
    private ModelsMap postProcessModelsOfAllLanguages(ModelsMap objs) {
        final ModelsMap result = postProcessModelsEnum(super.postProcessModels(objs));
        addEnumRoleImports(result);
        for (final ModelMap modelMap : result.getModels()) {
            final CodegenModel model = modelMap.getModel();
            applyResolvedEnumLiterals(model);
            recordReferencedEnumKinds(model);
            // Gap AX.1: propagate unevaluatedProperties:false flag onto the
            // modelMap so {{#isUnevaluatedPropertiesFalse}} in templates resolves
            // via Mustache context-chain lookup. Detection happens in fromModel
            // because CodegenModel does not preserve the source schema's
            // unevaluatedProperties field.
            if (unevaluatedPropertiesFalseSchemas.contains(model.name)
                    || unevaluatedPropertiesFalseSchemas.contains(model.schemaName)) {
                modelMap.put("isUnevaluatedPropertiesFalse", true);
            }
            stripPrimitiveParent(model);
            // requiredVars and optionalVars are copies that postProcessModelProperty does not
            // visit, so a required or optional container gets its collection imports here.
            if (!model.isEnum) {
                for (final CodegenProperty prop : model.requiredVars) {
                    addContainerPropertyImports(model, prop);
                }
                for (final CodegenProperty prop : model.optionalVars) {
                    addContainerPropertyImports(model, prop);
                }
            }
            // Filter the OpenAPI Generator sentinel ghost-enum value
            // ("UnknownDefaultOpenApi" = "11184809") that upstream injects
            // into every string enum. It is not part of the spec and
            // pollutes generated client enums in every language.
            stripGhostEnumValues(model);
            resolveNonStringEnumDefaults(model);
            for (final CodegenProperty prop : model.vars) {
                sanitizeByteArrayExample(prop);
                fixEnumDefaultValue(prop, model);
            }
            for (final CodegenProperty prop : model.allVars) {
                sanitizeByteArrayExample(prop);
                fixEnumDefaultValue(prop, model);
            }
            for (final CodegenProperty prop : model.optionalVars) {
                fixEnumDefaultValue(prop, model);
                applyUniqueItemsSetType(prop);
            }
            for (final CodegenProperty prop : model.requiredVars) {
                fixEnumDefaultValue(prop, model);
                applyUniqueItemsSetType(prop);
            }

            // Gap 10: Sort vars by default value (Elixir defstruct ordering)
            if (sortVarsByDefaultValue()) {
                model.vars.sort(Comparator.comparing(p -> p.defaultValue != null ? 1 : 0));
            }

            // Gap 11: Clear enum flags on primitive-typed properties (Dart)
            if (clearsEnumOnPrimitives()) {
                for (final CodegenProperty prop : model.vars) {
                    clearEnumOnPrimitiveProp(prop);
                }
                for (final CodegenProperty prop : model.allVars) {
                    clearEnumOnPrimitiveProp(prop);
                }
                for (final CodegenProperty prop : model.optionalVars) {
                    clearEnumOnPrimitiveProp(prop);
                }
                for (final CodegenProperty prop : model.requiredVars) {
                    clearEnumOnPrimitiveProp(prop);
                }
            }

            // Gap 11: Filter primitive type names from oneOf/anyOf (Dart)
            if (filtersOneOfAnyOfPrimitives()) {
                // DATA-LOSS FIX — when a oneOf/anyOf is composed *entirely* of
                // primitive/array variants (e.g. `oneOf: [string/byte,
                // array of string/byte]`), filterNonPrimitiveTypeNames empties
                // the model.oneOf/anyOf Set, which previously dropped the model
                // into the plain-object template branch and generated a
                // value-less empty stub that silently discarded the payload.
                // Flag this case so the template can emit a value-carrying
                // union instead. The original variants survive untouched on
                // model.composedSchemas (a List<CodegenProperty> the filter
                // never touches), so the template iterates those for typed
                // (de)serialization.
                final boolean hadOneOf = model.oneOf != null && !model.oneOf.isEmpty();
                final boolean hadAnyOf = model.anyOf != null && !model.anyOf.isEmpty();
                if (model.oneOf != null) {
                    model.oneOf = filterNonPrimitiveTypeNames(model.oneOf);
                }
                if (model.anyOf != null) {
                    model.anyOf = filterNonPrimitiveTypeNames(model.anyOf);
                }
                final boolean composedOneOf = model.getComposedSchemas() != null
                        && model.getComposedSchemas().getOneOf() != null
                        && !model.getComposedSchemas().getOneOf().isEmpty();
                final boolean composedAnyOf = model.getComposedSchemas() != null
                        && model.getComposedSchemas().getAnyOf() != null
                        && !model.getComposedSchemas().getAnyOf().isEmpty();
                if (hadOneOf && model.oneOf.isEmpty() && composedOneOf) {
                    modelMap.put("isPrimitiveOneOf", true);
                }
                if (hadAnyOf && model.anyOf.isEmpty() && composedAnyOf) {
                    modelMap.put("isPrimitiveAnyOf", true);
                }
            }

                // Gap 13: Type decorator flag (Node/TypeScript @Type() decorators)
            modelMap.put("hasTypeDecorator",
                    model.vars.stream().anyMatch(this::needsTypeDecorator));

            // Gap 14: Unified model context flags (Go → hasTimeImport, hasFmtImport)
            for (final Map.Entry<String, String> entry : getModelContextFlags().entrySet()) {
                final String key = entry.getKey();
                final String flagName = entry.getValue();
                if (key.startsWith("type:")) {
                    final String typeSubstring = key.substring(5);
                    boolean found = false;
                    for (final CodegenProperty prop : model.vars) {
                        if (prop.dataType != null
                                && prop.dataType.contains(typeSubstring)) {
                            found = true;
                            break;
                        }
                    }
                    final Object bucket = model.vendorExtensions.get("additionalPropertiesValue");
                    if (!found
                            && bucket instanceof CodegenProperty
                            && ((CodegenProperty) bucket).dataType != null
                            && ((CodegenProperty) bucket).dataType.contains(typeSubstring)) {
                        found = true;
                    }
                    if (found) {
                        modelMap.put(flagName, true);
                        result.put(flagName, true);
                    }
                } else if ("hasTypedAdditionalProperties".equals(key)) {
                    // A typed additionalProperties bucket decodes each extra with its own
                    // codec, which can fail with a formatted error (Go).
                    if (model.vendorExtensions.get("hasTypedAdditionalProperties") != null) {
                        modelMap.put(flagName, true);
                        result.put(flagName, true);
                    }
                } else if ("oneOfAnyOf".equals(key)) {
                    if (!model.oneOf.isEmpty() || !model.anyOf.isEmpty()) {
                        result.put(flagName, true);
                    }
                } else if ("isEnum".equals(key)) {
                    if (model.isEnum) {
                        modelMap.put(flagName, true);
                        result.put(flagName, true);
                    }
                } else if ("hasInlineEnum".equals(key)) {
                    final boolean hasInlineEnum =
                            model.vars.stream().anyMatch(p -> p.isEnum);
                    if (hasInlineEnum) {
                        modelMap.put(flagName, true);
                        result.put(flagName, true);
                    }
                } else if ("hasRequired".equals(key)) {
                    if (model.hasRequired) {
                        modelMap.put(flagName, true);
                        result.put(flagName, true);
                    }
                } else if ("hasPasswordProperty".equals(key)) {
                    // True when a property carries format: password. Used by the Go
                    // model template to emit a String() that masks the secret.
                    final boolean hasPassword = model.vars.stream().anyMatch(p -> p.isPassword);
                    if (hasPassword) {
                        modelMap.put(flagName, true);
                        result.put(flagName, true);
                    }
                } else if ("hasOptionalDefault".equals(key)) {
                    // True when at least one optional (non-required) property
                    // declares a schema default. Used to guard the
                    // "pre-seed optional defaults" comment in the Go
                    // UnmarshalJSON template so it is only emitted when there
                    // is actually a default to pre-seed.
                    final boolean hasOptionalDefault =
                            model.vars.stream()
                                    .anyMatch(
                                            p ->
                                                    !p.required
                                                            && p.defaultValue != null
                                                            && !p.defaultValue.isEmpty());
                    if (hasOptionalDefault) {
                        modelMap.put(flagName, true);
                        result.put(flagName, true);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Removes the OpenAPI Generator sentinel ghost-enum value
     * ("UnknownDefaultOpenApi" = "11184809") from all enum-typed
     * properties on a model and from the model itself when it is an
     * enum. Upstream injects this sentinel into every string enum to
     * represent "unknown future values," but it leaks into client SDKs
     * as a meaningless extra variant.
     */
    private static void stripGhostEnumValues(CodegenModel model) {
        if (model.isEnum) {
            stripGhostEnumFromAllowableValues(model.allowableValues);
        }
        for (final CodegenProperty prop : model.vars) {
            if (prop.isEnum) {
                stripGhostEnumFromAllowableValues(prop.allowableValues);
            }
        }
        for (final CodegenProperty prop : model.allVars) {
            if (prop.isEnum) {
                stripGhostEnumFromAllowableValues(prop.allowableValues);
            }
        }
        for (final CodegenProperty prop : model.optionalVars) {
            if (prop.isEnum) {
                stripGhostEnumFromAllowableValues(prop.allowableValues);
            }
        }
        for (final CodegenProperty prop : model.requiredVars) {
            if (prop.isEnum) {
                stripGhostEnumFromAllowableValues(prop.allowableValues);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void stripGhostEnumFromAllowableValues(
            @Nullable Map<String, Object> allowableValues) {
        if (allowableValues == null) {
            return;
        }
        final Object values = allowableValues.get("values");
        if (values instanceof List) {
            ((List<Object>) values).removeIf(v -> "11184809".equals(String.valueOf(v)));
        }
        final Object enumVars = allowableValues.get("enumVars");
        if (enumVars instanceof List) {
            final List<Map<String, Object>> entries = (List<Map<String, Object>>) enumVars;
            entries.removeIf(entry -> {
                final Object value = entry.get("value");
                final Object name = entry.get("name");
                return ("'11184809'".equals(String.valueOf(value))
                        || "\"11184809\"".equals(String.valueOf(value))
                        || "11184809".equals(String.valueOf(value))
                        || "UnknownDefaultOpenApi".equals(String.valueOf(name)));
            });
            // Precomputed lowercase form so templates can use
            // {{nameLowercase}} instead of inline
            // {{#lambda.lowercase}}{{name}}{{/lambda.lowercase}}.
            for (final Map<String, Object> entry : entries) {
                final Object name = entry.get("name");
                if (name != null) {
                    entry.put(
                            "nameLowercase",
                            String.valueOf(name).toLowerCase(java.util.Locale.ROOT));
                }
            }
        }
    }

    /**
     * Registers the {@code unescapeDocComment} Mustache lambda. A description is
     * pre-escaped for string-literal use (a quote becomes {@code \"}); wrapping a
     * doc comment's description in this lambda reverses that escaping so the
     * comment prose reads naturally.
     *
     * <p>Also registers {@code quotedLiteral}, which renders raw spec text as
     * this language's complete quoted string literal with the same escaping
     * as a string enum constant ({@link #toServerEnumLiteral}), for templates
     * that have no language-specific string lambda, and {@code singleLine},
     * which folds a multi-line text onto one line for a line comment, and
     * {@code doubleQuoted}, a JSON/TOML basic string (see
     * {@link #toDoubleQuotedLiteral}) for manifests.
     */
    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "unescapeDocComment",
                        (fragment, writer) ->
                                writer.write(unescapeDocComment(fragment.execute())))
                .put(
                        "quotedLiteral",
                        (fragment, writer) ->
                                writer.write(toServerEnumLiteral(fragment.execute())))
                .put(
                        "doubleQuoted",
                        (fragment, writer) ->
                                writer.write(toDoubleQuotedLiteral(fragment.execute())))
                .put(
                        "ctorParam",
                        (fragment, writer) ->
                                writer.write(constructorParameterName(fragment.execute().trim())))
                .put(
                        "singleLine",
                        (fragment, writer) -> writer.write(singleLineText(fragment.execute())))
                .put("docComment", (fragment, writer) -> writer.write(docComment(fragment.execute())))
                .put("slashComment", (fragment, writer) -> writer.write(docComment(fragment.execute(), "// ")))
                .put(
                        "docCommentLine",
                        (fragment, writer) ->
                                writer.write(escapeDocCommentLine(singleLineText(fragment.execute()))))
                .put(
                        "docTagValue",
                        (fragment, writer) -> writer.write(docTagValue(fragment.execute())))
                .put(
                        "doubleQuotedBody",
                        (fragment, writer) -> {
                            final String literal = toDoubleQuotedLiteral(fragment.execute());
                            writer.write(literal.substring(1, literal.length() - 1));
                        });
    }

    /**
     * Folds a text onto one line for a one-line context (a parameter line, a
     * list item, a link). Overridden where the one-line context is itself a
     * literal that a language must escape.
     *
     * @param text the raw text
     * @return the text on one line
     */
    protected String singleLineText(String text) {
        return text.replaceAll("\\s*[\\r\\n]+\\s*", " ").trim();
    }

    /**
     * The marker written before every continuation line of a doc comment. The
     * template writes the marker of the first line; {@link #docComment} adds it
     * to each following line, so a multi-line description stays inside its
     * comment. Overridden per language.
     *
     * @return the comment marker, including its trailing space
     */
    protected String docCommentPrefix() {
        return "// ";
    }

    /**
     * Makes one line of doc-comment prose safe for this language's comment
     * syntax (a terminator, markup). Overridden where the language needs it.
     *
     * @param line one line, already unescaped and stripped of trailing space
     * @return the line as it is written in the comment
     */
    protected String escapeDocCommentLine(String line) {
        return line;
    }

    /**
     * Reverses the string-literal escaping of description prose before it is
     * commented. Overridden where a language's comment prose is not escaped the
     * same way (Ruby reads only single quotes and backslashes).
     *
     * @param text the normalised description
     * @return the prose as it reads in a comment
     */
    protected String unescapeDocCommentProse(String text) {
        final String unescaped = unescapeDocComment(text);
        return unescaped == null ? "" : unescaped;
    }

    /**
     * Renders free prose as a doc comment body. The text is normalised to LF,
     * unescaped, stripped of surrounding blank lines and trailing space per
     * line, and every line after the first is prefixed with
     * {@link #docCommentPrefix()}, so the comment cannot end early and a
     * description with a line break stays inside the comment. A single line
     * comes out unchanged, apart from the escaping of {@link #escapeDocCommentLine}.
     *
     * @param text the raw description, or {@code null}
     * @return the comment body, without the marker of the first line
     */
    protected String docComment(@Nullable String text) {
        return docComment(text, docCommentPrefix());
    }

    /**
     * Renders free prose as a doc comment body with an explicit continuation
     * prefix, for a comment style whose continuation lines differ from its
     * marker (Python docstrings have no marker at all).
     *
     * @param text   the raw description, or {@code null}
     * @param prefix the marker written before every line after the first
     * @return the comment body, without the marker of the first line
     */
    protected String docComment(@Nullable String text, String prefix) {
        if (text == null) {
            return "";
        }
        final String prose =
                unescapeDocCommentProse(text.replace("\r\n", "\n").replace("\r", "\n")).strip();
        final String[] lines = prose.split("\n", -1);
        final StringBuilder out = new StringBuilder(prose.length() + lines.length * prefix.length());
        for (int i = 0; i < lines.length; i++) {
            final String line = escapeDocCommentLine(lines[i].stripTrailing());
            if (i > 0) {
                out.append('\n');
                out.append(line.isEmpty() ? prefix.stripTrailing() : prefix + line);
            } else {
                out.append(line);
            }
        }
        return out.toString();
    }

    /**
     * Renders the text of a doc tag value such as {@code @example}. The text is folded onto one
     * line and passed through {@link #docComment}, so a comment terminator cannot end the comment.
     * A language whose tag parser reads a token of its own (a path, a type) overrides this to
     * quote a value that is not one plain token.
     *
     * @param text the raw value, or {@code null}
     * @return the value as it is written after the tag
     */
    protected String docTagValue(@Nullable String text) {
        return docComment(text == null ? null : singleLineText(text));
    }

    /**
     * The spelling of an array in a documentation type. The language writes its own generic or
     * suffix here; a template never builds one.
     *
     * @param item the documentation type of the items
     * @param container the native data type of the array, which names a set where the language
     *     keeps one apart from a list
     * @param parameter whether the type documents an Options-class field, whose native type is a plain
     *     array; a property, or a path or body parameter, is documented with its collection class
     * @return the documentation type of an array of {@code item}
     */
    protected String docArrayType(String item, @Nullable String container, boolean parameter) {
        return "Array<" + item + ">";
    }

    /**
     * The spelling of a map in a documentation type.
     *
     * @param value the documentation type of the values
     * @param parameter whether the type documents an Options-class field (see
     *     {@link #docArrayType(String, String, boolean)})
     * @return the documentation type of a map of {@code value}
     */
    protected String docMapType(String value, boolean parameter) {
        return "Map<string, " + value + ">";
    }

    /**
     * The documentation type of a map value that no schema types, a free-form map's value. The
     * default is {@code mixed}; a language whose documentation type language has another spelling
     * for "any value" (Ruby's RBS writes {@code untyped}) overrides it.
     *
     * @return the documentation type of an untyped value
     */
    protected String docUntypedValueType() {
        return "mixed";
    }

    /**
     * The spelling of a scalar, model or enum leaf in a documentation type.
     *
     * @param dataType the leaf's data type, as the shared pass resolved it
     * @param vendorExtensions the leaf's extensions; a language may read a spelling it recorded
     * @return the documentation type of the leaf
     */
    protected String docLeafType(@Nullable String dataType, Map<String, Object> vendorExtensions) {
        return dataType == null ? "mixed" : dataType;
    }

    /**
     * Computes and records the documentation type of a property, recursing through its items. The
     * result is stored once as {@code vendorExtensions.docType}; templates print that value and
     * never build a container spelling of their own.
     *
     * @param property a property, or an item of one
     * @param parameter whether the property documents an Options-class field (see
     *     {@link #docArrayType(String, String, boolean)}); a model property passes {@code false}
     * @return the documentation type
     */
    protected final String computeDocType(final CodegenProperty property, final boolean parameter) {
        if (property.vendorExtensions == null) {
            property.vendorExtensions = new HashMap<>();
        }
        final String doc;
        if (property.isArray && property.items != null) {
            doc = docArrayType(computeDocType(property.items, parameter), property.dataType, parameter);
        } else if (property.isMap && property.items != null) {
            final CodegenProperty value = mapValueOf(property);
            doc = docMapType(value == null ? docUntypedValueType() : computeDocType(value, parameter), parameter);
        } else {
            doc = docLeafType(property.dataType, property.vendorExtensions);
        }
        property.vendorExtensions.put("docType", doc);
        return doc;
    }

    /**
     * Computes and records the documentation type of a parameter, recursing through its items.
     *
     * @param parameter the parameter
     * @param parameterFieldType whether the parameter is an Options field (see {@link #computeDocType(CodegenProperty, boolean)})
     */
    protected final void computeDocType(final CodegenParameter parameter, final boolean parameterFieldType) {
        if (parameter.vendorExtensions == null) {
            parameter.vendorExtensions = new HashMap<>();
        }
        final String doc;
        if (parameter.isArray && parameter.items != null) {
            doc = docArrayType(
                    computeDocType(parameter.items, parameterFieldType), parameter.dataType, parameterFieldType);
        } else if (parameter.isMap) {
            final CodegenProperty value = mapValueOf(parameter);
            doc = docMapType(
                    value == null ? docUntypedValueType() : computeDocType(value, parameterFieldType), parameterFieldType);
        } else {
            doc = docLeafType(parameter.dataType, parameter.vendorExtensions);
        }
        parameter.vendorExtensions.put("docType", doc);
    }

    /**
     * The value schema of a map property. openapi-generator puts it on {@code items}, or, for a
     * deepObject parameter, one level deeper on {@code items.additionalProperties}.
     */
    @Nullable
    private static CodegenProperty mapValueOf(final CodegenProperty map) {
        if (map.additionalProperties != null) {
            return map.additionalProperties;
        }
        if (map.items != null && map.items.additionalProperties != null) {
            return map.items.additionalProperties;
        }
        return map.items;
    }

    /**
     * Computes the documentation type of every parameter of an operation. A path, body or all-
     * parameters entry is documented as a property is; a parameter of the Options class (query,
     * header, form and cookie) is documented with the plain array its native type is. The lists
     * hold distinct copies, so the two spellings never meet on one object.
     */
    private void computeDocTypesOfParameters(final CodegenOperation op) {
        for (final List<CodegenParameter> params : Arrays.asList(op.allParams, op.pathParams)) {
            if (params != null) {
                for (final CodegenParameter p : params) {
                    computeDocType(p, false);
                }
            }
        }
        if (op.bodyParam != null) {
            computeDocType(op.bodyParam, false);
        }
        for (final List<CodegenParameter> params :
                Arrays.asList(op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            if (params != null) {
                for (final CodegenParameter p : params) {
                    computeDocType(p, true);
                }
            }
        }
    }

    /** The value schema of a map parameter, located as {@link #mapValueOf(CodegenProperty)} does. */
    @Nullable
    private static CodegenProperty mapValueOf(final CodegenParameter map) {
        if (map.additionalProperties != null) {
            return map.additionalProperties;
        }
        if (map.items != null && map.items.additionalProperties != null) {
            return map.items.additionalProperties;
        }
        return map.items;
    }

    /**
     * Renders text as a double-quoted JSON or TOML basic string: backslash,
     * quote and CR/LF/TAB escaped, whatever the SDK language.
     *
     * @param text the raw text
     * @return the quoted literal
     */
    static String toDoubleQuotedLiteral(String text) {
        return "\""
                + text.replace("\\", "\\\\")
                        .replace("\"", "\\\"")
                        .replace("\r", "\\r")
                        .replace("\n", "\\n")
                        .replace("\t", "\\t")
                + "\"";
    }

    /** Reverses string-literal escaping for doc-comment prose. */
    @Nullable
    private static String unescapeDocComment(@Nullable String text) {
        if (text == null) {
            return null;
        }
        final StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                final char next = text.charAt(i + 1);
                if (next == '"' || next == '\\') {
                    sb.append(next);
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * A language whose string type is not the generator's plain {@code String} (pydantic's
     * {@code StrictStr}) is not recognised as a string by the upstream matcher, which then compares
     * the raw default with the quoted enum values and finds no member. The default is quoted as an
     * enum value is, so the member it names is found.
     */
    @Override
    protected String getEnumDefaultValue(String defaultValue, String dataType) {
        final String matched = super.getEnumDefaultValue(defaultValue, dataType);
        final ModelDescriptor descriptor = modelDescriptor();
        if (matched.equals(defaultValue) && !isQuotedLiteral(defaultValue) && descriptor != null && dataType != null
                && dataType.equals(descriptor.scalarText(TypeNode.ScalarKind.STRING))) {
            return toEnumValue(defaultValue, "String");
        }
        return matched;
    }

    /**
     * Fixes a property's default value when the base class has set it to a
     * Java-style enum reference (e.g. {@code "StatusEnum.Placed"}). The default
     * implementation strips the prefix, lowercases the remaining value, and
     * wraps it with the language's quote character via
     * {@link #formatEnumStringLiteral(String)}. Subclasses that need a more
     * exotic literal (e.g. Rust's {@code String::from("...")}) override
     * {@link #formatEnumStringLiteral(String)}; subclasses with entirely
     * different semantics (e.g. Python's class-prefixed form) override this
     * method directly. The {@code model} parameter gives access to
     * {@code model.classname}.
     *
     * @param prop  the property whose {@code defaultValue} may need rewriting
     * @param model the enclosing model (provides {@code classname})
     */
    protected void fixEnumDefaultValue(CodegenProperty prop, CodegenModel model) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.refSiblingEnumDefaultIsMember() && prop.defaultValue == null
                && Boolean.TRUE.equals(prop.vendorExtensions.get("siblingDefaultIsEnum"))
                && prop.vendorExtensions.get("siblingDefaultEnumType") != null) {
            prop.defaultValue = defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                    String.valueOf(prop.vendorExtensions.get("siblingDefaultEnumType")),
                    String.valueOf(prop.vendorExtensions.get("siblingDefaultEnumVar")));
        }
        if (descriptor != null && descriptor.rawEnumDefaults()
                && !descriptor.enumDefaultIsMember()
                && prop.isEnum
                && prop.vendorExtensions.get("enumDefaultMember") instanceof String) {
            final EnumValueKind kind =
                    EnumValueKind.valueOf(String.valueOf(prop.vendorExtensions.get("enumValueKind")));
            if (enumRawType(kind, false).isEmpty()) {
                // An enum with no raw type cannot be built from a raw value: its default is the case.
                prop.defaultValue = defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                        model.classname + prop.enumName,
                        String.valueOf(prop.vendorExtensions.get("enumDefaultMember")));
            } else {
                // A number or integer enum takes the raw value of the member, which the template wraps.
                prop.defaultValue = formatEnumLiteral(kind, String.valueOf(prop.vendorExtensions.get("enumDefaultWire")));
            }
            return;
        }
        if (descriptor != null && descriptor.inlineEnumsNamedByOwner()) {
            // The base sets an enum REFERENCE ("StatusEnum.PLACED"); an inline enum is named after
            // its owner, so the member is written as the descriptor's member of OrderStatusEnum.
            if (prop.defaultValue != null && prop.isEnum && !prop.isContainer && prop.defaultValue.contains(".")
                    && !isQuotedLiteral(prop.defaultValue)) {
                final String[] parts = prop.defaultValue.split("\\s*\\.\\s*", 2);
                if (parts.length == 2) {
                    prop.defaultValue = defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                            model.classname + parts[0], parts[1]);
                }
            }
            return;
        }
        if (descriptor != null && descriptor.enumDefaultIsMember()) {
            return;
        }
        if (descriptor != null && descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER) != null) {
            fixEnumDefaultMember(prop, model);
            return;
        }
        if (prop.defaultValue != null && prop.isEnum && prop.defaultValue.contains(".")
                && !isQuotedLiteral(prop.defaultValue) && !isNonStringEnum(prop)) {
            final String varName = prop.defaultValue.substring(
                    prop.defaultValue.lastIndexOf('.') + 1);
            // The base class sets the default to an enum REFERENCE
            // ({@code StatusEnum.Placed}); the segment after the dot is the
            // generated variant identifier, whose casing is the variant-name
            // casing (e.g. {@code Placed}, {@code MEDIUM}), NOT the wire value
            // ({@code placed}, {@code medium}). Neither force-lowercasing nor
            // keeping the identifier verbatim is correct in general -- sanitized
            // variants such as {@code OnHold} (wire {@code on-hold}) match
            // neither. Map the identifier back to its declared wire value via
            // the enumVars table so the emitted literal is always the exact wire
            // string, whatever its casing.
            final String wireValue = enumWireValueForVariant(prop, varName);
            prop.defaultValue =
                    formatEnumStringLiteral(wireValue != null ? wireValue : varName);
        }
    }

    /**
     * Types an array of an inline enum as a list of the enum its model exports (D273), in the
     * descriptor's set or list pattern, for a language that declares it.
     */
    private void typeInlineEnumArray(final CodegenModel model, final CodegenProperty property) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || !descriptor.typesInlineEnumArrays()) {
            return;
        }
        final String enumType = markInlineEnumArray(model, property);
        if (enumType != null) {
            final String set = descriptor.setPattern();
            final String outer = property.getUniqueItems() && set != null ? set : descriptor.listPattern();
            property.dataType = inlineEnumArrayType(
                    property,
                    enumType,
                    t -> outer.replace("{0}", t),
                    t -> descriptor.listPattern().replace("{0}", t));
        }
    }

    /** Whether a property's default is written with the descriptor's date or date-time form. */
    private static boolean buildsDateDefault(final ModelDescriptor descriptor, final CodegenProperty property) {
        if (property.defaultValue == null) {
            return false;
        }
        final List<String> patterns = new ArrayList<>();
        patterns.add(descriptor.defaultForm(ModelDescriptor.DefaultForm.DATE));
        patterns.add(descriptor.defaultForm(ModelDescriptor.DefaultForm.DATE_TIME));
        patterns.add(descriptor.literal(Literal.Kind.DATE));
        patterns.add(descriptor.literal(Literal.Kind.DATE_TIME));
        for (final String pattern : patterns) {
            if (pattern != null && pattern.contains("{0}") && !pattern.startsWith("{0}")
                    && property.defaultValue.startsWith(pattern.substring(0, pattern.indexOf("{0}")))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Names the member of an enum-typed property's default, in the descriptor's enum-member form
     * (TypeScript {@code OrderStatusEnum.Placed}): a string literal is not assignable to a string
     * enum, so the default must name the member. A non-string enum's member is already matched by
     * value ({@code enumDefaultMember}).
     */
    private void fixEnumDefaultMember(CodegenProperty prop, CodegenModel model) {
        final String enumTypeName = model.classname + prop.enumName;
        if (prop.vendorExtensions.get("enumDefaultMember") instanceof String) {
            prop.defaultValue = formatEnumDefault(enumTypeName, (String) prop.vendorExtensions.get("enumDefaultMember"));
            return;
        }
        if (prop.defaultValue != null && prop.isEnum && prop.allowableValues != null) {
            String raw = prop.defaultValue;
            // The default is the quoted wire value, or an earlier member reference.
            if (raw.length() >= 2
                    && raw.charAt(0) == getQuoteChar()
                    && raw.charAt(raw.length() - 1) == getQuoteChar()) {
                raw = raw.substring(1, raw.length() - 1);
            } else if (raw.contains(".") && !isWireValueOf(prop, raw)) {
                raw = raw.substring(raw.lastIndexOf('.') + 1);
            }
            final String memberName = enumNameMapping.containsKey(raw)
                    ? toEnumVarName(raw, prop.dataType)
                    : enumMemberNameForWire(prop, raw, prop.dataType);
            prop.defaultValue = formatEnumDefault(enumTypeName, memberName);
        }
    }

    /** Whether {@code wire} is the wire value of one of the property's enum members. */
    @SuppressWarnings("unchecked")
    private static boolean isWireValueOf(final CodegenProperty prop, final String wire) {
        if (prop.allowableValues == null || !(prop.allowableValues.get("enumVars") instanceof List)) {
            return false;
        }
        for (final Object entry : (List<Object>) prop.allowableValues.get("enumVars")) {
            if (entry instanceof Map && wire.equals(((Map<String, Object>) entry).get("wire"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves the declared wire value of an enum variant given its generated
     * variant identifier (the segment after the dot in a base-class enum
     * default reference). Returns {@code null} when the property carries no
     * matching {@code enumVars} entry, in which case the caller falls back to
     * the identifier itself.
     *
     * @param prop    the enum property whose {@code allowableValues} hold the
     *     variant table
     * @param varName the generated variant identifier (e.g. {@code Placed})
     * @return the variant's wire value (e.g. {@code placed}), or {@code null}
     */
    @SuppressWarnings("unchecked")
    @Nullable
    protected static String enumWireValueForVariant(CodegenProperty prop, String varName) {
        if (prop.allowableValues == null) {
            return null;
        }
        final Object enumVars = prop.allowableValues.get("enumVars");
        if (!(enumVars instanceof List)) {
            return null;
        }
        for (final Object entry : (List<Object>) enumVars) {
            if (!(entry instanceof Map)) {
                continue;
            }
            final Map<String, Object> ev = (Map<String, Object>) entry;
            if (varName.equals(String.valueOf(ev.get("name")))) {
                final Object value = ev.get("value");
                if (value != null) {
                    return stripEnumValueQuotes(String.valueOf(value));
                }
            }
        }
        return null;
    }

    /** Strips a single layer of surrounding single or double quotes. */
    private static String stripEnumValueQuotes(String literal) {
        if (literal.length() >= 2) {
            final char first = literal.charAt(0);
            final char last = literal.charAt(literal.length() - 1);
            if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
                return literal.substring(1, literal.length() - 1);
            }
        }
        return literal;
    }

    /**
     * Wraps the enum value (preserving its wire casing) as a
     * language-appropriate string literal used by
     * {@link #fixEnumDefaultValue(CodegenProperty, CodegenModel)}. The default
     * form is {@code <quote>value<quote>} using {@link #getQuoteChar()};
     * languages with bespoke literal syntax (e.g. Rust's
     * {@code String::from("...")}) override this hook.
     *
     * @param value the enum value (in its declared wire casing)
     * @return the language-appropriate string literal
     */
    protected String formatEnumStringLiteral(String value) {
        final char q = getQuoteChar();
        return q + value + q;
    }

    /*
     * Post-processes a model property to handle unique-item
     * arrays, add declarative import lists (Gap 15), and
     * optionally sanitize example values (Gap 16). Subclasses
     * that need additional processing should call super.
     */
    /**
     * Applies the unique-items set type replacement to a single property.
     * Safe to call multiple times — idempotent because once the container
     * prefix no longer matches the pattern, subsequent calls are no-ops.
     * Called from both {@link #postProcessModelProperty} (for {@code vars}
     * and {@code allVars}) and {@link #postProcessModels} (for
     * {@code requiredVars} and {@code optionalVars}, which are separate
     * object instances in the OpenAPI Generator model).
     */
    private void applyUniqueItemsSetType(CodegenProperty property) {
        final String setType = getUniqueItemsSetType();
        if (setType != null && property.isArray && property.getUniqueItems()) {
            final String pattern = getArrayContainerPattern();
            property.datatypeWithEnum =
                    property.datatypeWithEnum.replaceFirst(pattern, setType);
            property.dataType = property.dataType.replaceFirst(pattern, setType);
        }
    }

    /**
     * Names the accessor a language's option class exposes for a parameter: the name as given,
     * with a {@code Value} suffix when the language's root object type already has a member of that
     * name ({@link #rootObjectMemberNames()}), so a parameter called {@code toString} cannot hide
     * or clash with it.
     *
     * @param name the parameter's name, in the case the accessor is written in
     * @return the accessor name
     */
    protected String accessorName(final String name) {
        return name != null && rootObjectMemberNames().contains(name) ? name + "Value" : name;
    }

    /**
     * The members every object of the language inherits (Java's {@code Object}, C#'s {@code
     * object}) in the case an option accessor is written in. Empty by default.
     *
     * @return the inherited member names
     */
    protected Set<String> rootObjectMemberNames() {
        return Set.of();
    }

    /**
     * Adds the collection imports of an array or map property, decided by its flags. A default
     * such as {@code new HashMap<>()} names the collection too.
     *
     * @param model the model the property belongs to
     * @param property the property
     */
    private void addContainerPropertyImports(
            final CodegenModel model, final CodegenProperty property) {
        if (property.isArray) {
            model.imports.addAll(
                    property.getUniqueItems()
                            ? getUniqueArrayPropertyImports()
                            : getArrayPropertyImports());
        }
        if (property.isMap) {
            model.imports.addAll(getMapPropertyImports());
        }
    }

    /**
     * Gives a property its own items chain before any language post-processes it. A model that
     * an allOf {@code $ref} flattens holds a copy of each property of the model it extends, and
     * the copy shares the {@code items} object with the original. A language that writes the
     * items' type (an inline enum's name, a decimal) would then write it for every model holding
     * the copy, and the last model visited would name the items for all of them (#309).
     */
    private static void ownItems(final CodegenProperty property) {
        if (property.items != null) {
            property.items = property.items.clone();
            ownItems(property.items);
        }
    }

    /**
     * Gives every copy of a property in one model the items chain of the copy a language post-processes:
     * the {@code vars} copy, else the first copy in {@code allVars}, {@code requiredVars} or
     * {@code optionalVars}. A language's {@code postProcessModelProperty} runs on that copy only, so a
     * template that prints the constructor's copy ({@code optionalVars}, {@code requiredVars}) would
     * otherwise read the items it had before the language named them (an inline enum's name, a PHP
     * qualified name). Each copy takes its own clone, so no two lists share an items object (#309, D269).
     *
     * @param model the model whose property copies are aligned
     */
    @SuppressWarnings("ReferenceEquality")
    private static void shareItemsWithinModel(final CodegenModel model) {
        final List<List<CodegenProperty>> lists =
                Arrays.asList(model.vars, model.allVars, model.requiredVars, model.optionalVars);
        final Map<String, CodegenProperty> source = new HashMap<>();
        for (final List<CodegenProperty> list : lists) {
            if (list != null) {
                for (final CodegenProperty prop : list) {
                    if (prop.baseName != null) {
                        source.putIfAbsent(prop.baseName, prop);
                    }
                }
            }
        }
        for (final List<CodegenProperty> list : lists) {
            if (list == null) {
                continue;
            }
            for (final CodegenProperty copy : list) {
                final CodegenProperty origin = copy.baseName == null ? null : source.get(copy.baseName);
                if (origin == null || origin == copy || origin.items == null || copy.items == origin.items) {
                    continue;
                }
                copy.items = origin.items;
                ownItems(copy);
            }
        }
    }

    @Override
    public void postProcessModelProperty(CodegenModel model, CodegenProperty property) {
        super.postProcessModelProperty(model, property);
        ownItems(property);

        // Unique-item array → set type replacement
        applyUniqueItemsSetType(property);

        // Gap 15: Declarative model property import lists (Java Jackson annotations)
        if (!model.isEnum) {
            model.imports.addAll(getUniversalModelPropertyImports());
            if (property.isEnum) {
                model.imports.addAll(getEnumPropertyImports());
            }
            addContainerPropertyImports(model, property);
        }

        // Gap 16: Example value sanitization (Python)
        if (sanitizesExampleValues()) {
            sanitizePropertyExampleValue(property);
        }

        markNativeFormats(property);
        typeInlineEnumArray(model, property);

        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            if (property.isEnum) {
                property.vendorExtensions.put("enumBaseClause", inlineEnumClause(descriptor, property));
            }
            keepStringForUriSubformats(property, descriptor.scalarText(TypeNode.ScalarKind.STRING));
            applyModelFormats(descriptor, property);
            markDescriptorProperty(model, property, descriptor);
        }
        if (descriptor != null) {
            if (descriptor.inlineEnumArrays()) {
                typeInlineEnumArray(descriptor, model, property);
            }
        }
    }

    /**
     * Marks an enum property for its own enum class and, for an array of an inline enum, types the
     * array as a list (or set) of the model's enum class, which is no enum itself, so its field is
     * the container one.
     */
    private void typeInlineEnumArray(
            final ModelDescriptor descriptor, final CodegenModel model, final CodegenProperty property) {
        if (!property.isEnum) {
            return;
        }
        property.vendorExtensions.put("enumClass", true);
        model.hasEnums = true;
        final CodegenProperty items = property.items;
        if (!property.isContainer || items == null || items.allowableValues == null
                || property.enumName == null) {
            return;
        }
        if (property.allowableValues == null) {
            property.allowableValues = items.allowableValues;
        }
        property.isEnum = false;
        items.isEnum = false;
        final String setPattern = descriptor.setPattern();
        final boolean unique = setPattern != null && property.dataType != null
                && property.dataType.startsWith(setPattern.substring(0, setPattern.indexOf("{0}")));
        final String outerPattern = unique && setPattern != null ? setPattern : descriptor.listPattern();
        property.dataType = inlineEnumArrayType(
                property,
                model.classname + property.enumName,
                t -> ModelDescriptor.fill(outerPattern, t),
                t -> ModelDescriptor.fill(descriptor.listPattern(), t));
    }

    /**
     * Spells a model field of a format the descriptor gives a model-only type with that type, by the
     * format's rule, in declared order.
     */
    private static void applyModelFormats(final ModelDescriptor descriptor, final CodegenProperty property) {
        for (final String format : descriptor.modelFormats()) {
            final String source = descriptor.modelFormatSource(format);
            final String target = descriptor.modelFormatType(format);
            switch (descriptor.modelFormatRule(format)) {
                case WHOLE_TYPE:
                    if (source.equals(property.dataType)) {
                        property.dataType = target;
                        property.datatypeWithEnum = target;
                    }
                    break;
                case FORMAT:
                    if (format.equals(property.dataFormat)) {
                        property.dataType = target;
                        property.datatypeWithEnum = target;
                    }
                    break;
                case TOKEN:
                default:
                    replaceFormatToken(property, format, source, target);
                    break;
            }
        }
    }

    /** The {@code TOKEN} rule of {@link #applyModelFormats}: a word replaced in the field and its items. */
    private static void replaceFormatToken(
            final CodegenProperty property, final String format, final String source, final String target) {
        final boolean scalar = format.equals(property.dataFormat);
        final boolean items = property.items != null && format.equals(property.items.dataFormat);
        if (!scalar && !items) {
            return;
        }
        final String word = "\\b" + java.util.regex.Pattern.quote(source) + "\\b";
        final String text = java.util.regex.Matcher.quoteReplacement(target);
        if (property.dataType != null) {
            property.dataType = property.dataType.replaceAll(word, text);
        }
        if (property.datatypeWithEnum != null) {
            property.datatypeWithEnum = property.datatypeWithEnum.replaceAll(word, text);
        }
        if (items && property.items.dataType != null) {
            property.items.dataType = property.items.dataType.replaceAll(word, text);
        }
    }

    /**
     * Marks, for a language with a model descriptor, a model that has a {@code format: password}
     * property ({@code x-has-password-field}), so its template can keep the plaintext out of an
     * inspected or logged value (F867), and an array of an inline enum with the list pattern's
     * opening and closing text once per array level ({@code enumArrayOpen}, {@code enumArrayClose}),
     * which a template cannot repeat itself.
     */
    private void markDescriptorProperty(
            final CodegenModel model, final CodegenProperty property, final ModelDescriptor descriptor) {
        if (property.isPassword) {
            model.vendorExtensions.put("x-has-password-field", true);
        }
        final String list = descriptor.listPattern();
        final int hole = list.indexOf("{0}");
        forEachPropertyCopy(model, property, copy -> {
            if (copy.isEnum && copy.isArray) {
                final int levels = arrayLevels(copy);
                copy.vendorExtensions.put("enumArrayOpen", list.substring(0, hole).repeat(levels));
                copy.vendorExtensions.put("enumArrayClose", list.substring(hole + 3).repeat(levels));
            }
        });
    }

    /**
     * Marks a scalar property whose format a language types natively with the
     * generator-owned flags {@code isIpv4}, {@code isIpv6} and
     * {@code isDecimalString} (a {@code type: string} carrying
     * {@code format: decimal}, which travels as a JSON string). A template reads one
     * flag instead of every language recomputing the format test. An array whose
     * items are {@code ipv4} or {@code ipv6} is marked {@code isIpv4Items} or
     * {@code isIpv6Items}, so a language that keeps addresses as strings can still
     * check every element.
     *
     * @param property the property to mark
     */
    protected static void markNativeFormats(CodegenProperty property) {
        if (property.isArray && property.items != null) {
            final String itemFormat = property.items.dataFormat;
            if (property.vendorExtensions == null) {
                property.vendorExtensions = new java.util.HashMap<>();
            }
            property.vendorExtensions.put("isIpv4Items", "ipv4".equals(itemFormat));
            property.vendorExtensions.put("isIpv6Items", "ipv6".equals(itemFormat));
        }
        final String fmt = property.dataFormat;
        if (fmt == null || property.isContainer) {
            return;
        }
        if (property.vendorExtensions == null) {
            property.vendorExtensions = new java.util.HashMap<>();
        }
        property.vendorExtensions.put("isIpv4", "ipv4".equals(fmt));
        property.vendorExtensions.put("isIpv6", "ipv6".equals(fmt));
        property.vendorExtensions.put(
                "isDecimalString",
                ("decimal".equals(fmt) || "number".equals(fmt))
                        && "string".equals(property.openApiType));
    }

    /**
     * URI-subformat type-surface guard. Only OAS {@code format: uri}
     * maps to the per-language typed URI surface ({@code io.ktor.http.Url},
     * {@code System.Uri}, {@code pydantic.HttpUrl}, branded {@code URI} in
     * TS, etc.). The two related formats stay as plain strings:
     *
     * <ul>
     *   <li>{@code format: uri-reference} — may be relative
     *       ({@code "/path?x=1"}); most typed URI constructors reject
     *       non-absolute input</li>
     *   <li>{@code format: uri-template} — RFC 6570 templates contain
     *       {@code "{var}"} placeholders that no real URI parser
     *       accepts</li>
     * </ul>
     *
     * Each lang's {@code postProcessModelProperty} override calls this
     * after {@code super} to revert the typeMapping-driven typed URI back
     * to the plain string type when the property carries one of these
     * non-absolute subformats.
     *
     * @param property the property being post-processed
     * @param stringType the language's plain string type
     *                   (e.g. {@code "String"}, {@code "string"},
     *                   {@code "str"})
     */
    protected static void keepStringForUriSubformats(
            CodegenProperty property, String stringType) {
        final String fmt = property.dataFormat;
        if (fmt == null) {
            return;
        }
        if ("uri-reference".equals(fmt) || "uri-template".equals(fmt)) {
            property.dataType = stringType;
            property.datatypeWithEnum = stringType;
        }
    }

    /**
     * Strips garbage {@code [B@hex} toString output from byte
     * array examples. OpenAPI Generator converts
     * {@code format: byte} example strings into Java byte
     * arrays whose toString produces meaningless memory
     * addresses that would pollute generated documentation.
     */
    private static void sanitizeByteArrayExample(CodegenProperty prop) {
        // Drop placeholder example values that the generator synthesises when the
        // spec declares no real example: the literal string "null" and the Java
        // byte-array toString artefact ("[B@1a2b3c"). Both are truthy in Mustache,
        // so leaving them in place would stamp a false `Example: null` (or garbage)
        // doc line onto nearly every property in every language. Nulling the
        // example here (universally, for all 12 generators) makes the templates'
        // `{{#example}}` sections fall through cleanly with no per-language guard.
        Optional.ofNullable(prop.example)
                .filter(ex -> "null".equals(ex) || ex.matches("\\[B@[0-9a-fA-F]+"))
                .ifPresent(ignored -> prop.example = null);
    }

    /**
     * Converts a tag name to an API class name by camelizing
     * the tag and appending "Api". Returns "DefaultApi" when
     * the tag name is empty, ensuring every operation group
     * has a valid class name.
     */
    @Override
    public String toApiName(String name) {
        if (name.isEmpty()) {
            return "DefaultApi";
        }
        return NamingConvention.PASCAL_CASE.apply(name) + "Api";
    }

    /**
     * Converts a schema name to a PascalCase model class name.
     * First applies rules from {@link #getModelNameSanitizationRules} to allow
     * language-specific pre-cleaning (e.g. PHP strips illegal
     * characters), then sanitizes, checks for reserved-word
     * collisions and digit-leading names, applies PascalCase,
     * and finally checks {@link #getModelNameCollisionPrefix} (e.g.
     * Node/TypeScript adds "Model" prefix for primitives).
     */
    @Override
    public String toModelName(String name) {
        if (name == null) {
            throw new IllegalArgumentException(
                    "A model name was asked for a schema that has no name; a union member that is not"
                            + " a plain reference to a component is the usual cause.");
        }
        final String unique = uniqueModelNames.get(name);
        final String modelName = unique != null ? unique : baseModelName(name);
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            return NamePipeline.freeForbiddenTypeName(
                    descriptor.shadowedBuiltins().getOrDefault(modelName, modelName), descriptor);
        }
        return modelName;
    }

    /**
     * The class name of each schema key of the document, made unique without regard to case. Two
     * schemas named Status and status are both the class Status, and openapi-generator only numbers
     * the file ({@code Status0.java} holding class Status), so the class name itself is numbered
     * here: Status, Status2. Filled once per document by preprocessOpenAPI.
     */
    private Map<String, String> uniqueModelNames = Map.of();

    /**
     * A component array or map whose items or values are an inline enum has no model of its own,
     * so no enum class was declared where the container is used: Java wrote Map&lt;String, InnerEnum&gt;
     * with no InnerEnum anywhere. Such an enum is moved to a component named after the container
     * ({@code <Component>Item} for an array item, {@code <Component>Value} for a map value, one suffix
     * per level), and the container refers to it, so every language generates one enum with a name.
     *
     * @param schemas the document's component schemas, changed in place
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void liftInlineEnumsOfComponentContainers(final Map<String, Schema> schemas) {
        for (final String key : new ArrayList<>(schemas.keySet())) {
            final Schema container = schemas.get(key);
            if (container != null) {
                liftChildren(schemas, key, container, "");
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void liftChildren(
            final Map<String, Schema> schemas, final String owner, final Schema container, final String suffix) {
        if (container instanceof ArraySchema && ((ArraySchema) container).getItems() != null) {
            final Schema items = ((ArraySchema) container).getItems();
            ((ArraySchema) container).setItems(liftChild(schemas, owner, items, suffix + "Item"));
        } else if (container.getAdditionalProperties() instanceof Schema) {
            final Schema values = (Schema) container.getAdditionalProperties();
            container.setAdditionalProperties(liftChild(schemas, owner, values, suffix + "Value"));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema liftChild(
            final Map<String, Schema> schemas, final String owner, final Schema child, final String suffix) {
        if (child.get$ref() == null && child.getEnum() != null && !child.getEnum().isEmpty()) {
            String name = owner + suffix;
            for (int n = 2; schemas.containsKey(name); n++) {
                name = owner + suffix + n;
            }
            schemas.put(name, child);
            return new Schema().$ref("#/components/schemas/" + name);
        }
        liftChildren(schemas, owner, child, suffix);
        return child;
    }

    /**
     * Assigns each schema key its class name, numbered when an earlier key already has it (case
     * folded). A key that does not collide keeps its name.
     *
     * @param schemaKeys the document's schema keys, in document order
     */
    void assignUniqueModelNames(final Collection<String> schemaKeys) {
        final Map<String, String> assigned = new HashMap<>();
        final Set<String> taken = new HashSet<>();
        for (final String key : schemaKeys) {
            final String base = baseModelName(key);
            String unique = base;
            for (int n = 2; taken.contains(caseFolded(unique)); n++) {
                unique = base + n;
            }
            taken.add(caseFolded(unique));
            assigned.put(key, unique);
        }
        uniqueModelNames = Map.copyOf(assigned);
        final Map<String, String> files = new HashMap<>();
        for (final String key : schemaKeys) {
            files.put(toModelName(key), toModelFilename(key));
        }
        modelFileByClass = files;
    }

    /**
     * Whether a sanitised schema name is reserved for a model, in any letter case. A language with
     * a model descriptor reads the descriptor's reserved words of the type kind, which may leave out
     * a word only its lower-case spelling makes reserved (Go's {@code error}, whose exported
     * {@code Error} shadows nothing).
     */
    private boolean isReservedTypeName(final String name) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.declaresReserved(ModelDescriptor.CasingKind.TYPE)) {
            return descriptor.reserved(ModelDescriptor.CasingKind.TYPE).contains(name.toLowerCase(Locale.ROOT));
        }
        return isReservedWord(name);
    }

    /** The class name of a schema name before any numbering for a clash with another schema. */
    private String baseModelName(String name) {
        for (final String[] rule : getModelNameSanitizationRules()) {
            name = name.replaceAll(rule[0], rule[1]);
        }
        name = sanitizeName(name);
        if (isReservedTypeName(name)) {
            name = "model_" + name;
        }
        if (name.matches("^\\d.*")) {
            name = "model_" + name;
        }
        String cased = NamingConvention.PASCAL_CASE.apply(name);
        /* openapi-generator names an inline schema "_2status_value", and the casing drops the leading
         * underscore, so the digit check on the raw name misses it. The cased name is checked again. */
        if (!cased.isEmpty() && Character.isDigit(cased.charAt(0))) {
            cased = "Model" + cased;
        }
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            final String shadowed = descriptor.shadowedBuiltins().get(cased);
            if (shadowed != null) {
                return shadowed;
            }
        }
        final String collisionPrefix = getModelNameCollisionPrefix();
        if (!collisionPrefix.isEmpty() && languageSpecificPrimitives.contains(cased)) {
            return collisionPrefix + cased;
        }
        if (allSdkOwnTypeNames().contains(cased)) {
            return cased + SDK_TYPE_CLASH_SUFFIX;
        }
        return cased;
    }

    /**
     * Converts a property name to a language-appropriate
     * variable name by sanitizing it, applying subclass
     * casing rules, and escaping if it collides with a
     * reserved word or starts with a digit. Whether a cased
     * name triggers reserved-word escaping is controlled by
     * {@link #shouldEscapeReservedVarName} (default:
     * {@link #isReservedWord}; Go and Node return {@code false}).
     */
    @Override
    public String toVarName(String name) {
        final String cased = casedVarName(name);
        if (propertyVarNames == null || !namingProperty) {
            return cased;
        }
        // One-shot: the first name a property asks for is the property's own name; any later
        // name in the same build (an inline enum, a default) is not a property and is not registered.
        namingProperty = false;
        propertyNamed = true;
        return propertyVarNames.assign(name, cased);
    }

    /**
     * The parent builds a property once per name and schema and hands the same object to every
     * later model that asks, so a cached property never reaches {@code toVarName} and never claims
     * its name in the model being built. A later property of that model could then take the same
     * identifier. The cached property is registered here, and copied when its name has to differ.
     */
    private CodegenProperty resolveCachedPropertyName(final String wireName, final CodegenProperty cached) {
        final PropertyVarNames names = propertyVarNames;
        if (names == null) {
            return cached;
        }
        final String unique = names.assign(wireName, casedVarName(wireName));
        if (unique.equals(cached.name)) {
            return cached;
        }
        final CodegenProperty copy = cached.clone();
        copy.name = unique;
        copy.nameInCamelCase = org.openapitools.codegen.utils.StringUtils.camelize(
                unique, org.openapitools.codegen.utils.CamelizeOption.LOWERCASE_FIRST_LETTER);
        copy.nameInPascalCase = org.openapitools.codegen.utils.StringUtils.camelize(unique);
        return copy;
    }

    /**
     * The parent class keeps one built property per (wire name, schema, required) and hands the same
     * object to every model that declares an equal property. Its identifier was settled inside the
     * first model, so a later model whose other properties collide with it differently would reuse a
     * name that is wrong there, and would not register it. A model's own property is therefore built
     * fresh each time.
     */
    private void forgetCachedProperties() {
        try {
            final java.lang.reflect.Field cache = DefaultCodegen.class.getDeclaredField("schemaCodegenPropertyCache");
            cache.setAccessible(true);
            ((Map<?, ?>) cache.get(this)).clear();
        } catch (ReflectiveOperationException | RuntimeException e) {
            // A parent class without the cache needs no clearing.
        }
    }

    /** The variable name of {@code name} before any collision within its model is resolved. */
    private String casedVarName(String name) {
        String result = digitLeadingFallback(sanitizeName(name));
        result = applyVarNameCasing(result);
        if (result.isEmpty() && isReservedWord(name)) {
            // Sanitising strips a name made only of symbols, so a reserved "_" casts to nothing; it is escaped as
            // the raw word so the identifier is never empty.
            return escapeReservedWord(name);
        }
        if (shouldEscapeReservedVarName(result)) {
            result = escapeReservedWord(result);
        }
        return result;
    }

    /**
     * The variable names of the model whose properties are being built. Two wire names that
     * become the same identifier (C# {@code Name} and {@code name}, PHP {@code End} and
     * {@code end}, Rust {@code name} and {@code Name}) would declare one member twice, so the
     * later one takes the next free suffix. The wire name is kept by the property's baseName, and
     * a name that does not collide is unchanged.
     */
    @Nullable private PropertyVarNames propertyVarNames;

    /** True only while a property's own name is being built (the first name it asks for). */
    private boolean namingProperty;

    /** True once the property being built has had its name resolved against its model. */
    private boolean propertyNamed;

    /** How many {@code fromProperty} calls are open, so the outermost one is the model property. */
    private int propertyDepth;

    /**
     * The member names a model already has from the language's own methods, so a property of the
     * same name takes a suffix. The default is none; Go's model struct has a String method that a
     * field of the same name would collide with.
     */
    protected Set<String> reservedMemberNames() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            return Set.of();
        }
        return new HashSet<>(descriptor.reservedMembers());
    }

    /** Resolves the identifiers of one model's properties, unique without regard to case. */
    static final class PropertyVarNames {
        private final Map<String, String> byWireName = new HashMap<>();
        private final Set<String> taken = new HashSet<>();

        PropertyVarNames(Set<String> reserved) {
            for (final String name : reserved) {
                taken.add(name.toLowerCase(Locale.ROOT));
            }
        }

        String assign(String wireName, String cased) {
            final String known = byWireName.get(wireName);
            if (known != null) {
                return known;
            }
            String unique = cased;
            for (int n = 2; taken.contains(unique.toLowerCase(Locale.ROOT)); n++) {
                unique = cased + n;
            }
            taken.add(unique.toLowerCase(Locale.ROOT));
            byWireName.put(wireName, unique);
            return unique;
        }
    }

    /**
     * Prefixes a digit-leading sanitised identifier with the letter
     * {@code n} so it becomes a legal public identifier in every
     * language once cased ({@code 2fa} becomes {@code n2fa}, PascalCase
     * {@code N2fa}). A punctuation prefix or suffix is not legal or not
     * public everywhere (an underscore is private in Dart, unexported in
     * Go, rejected by pydantic and CA1707), so the digit case never goes
     * through {@link #escapeReservedWord}. The wire name is kept by the
     * property's {@code baseName}.
     *
     * @param sanitized the output of {@link #sanitizeName}
     * @return the name, prefixed with {@code n} when it starts with a digit
     */
    protected static String digitLeadingFallback(String sanitized) {
        return !sanitized.isEmpty() && Character.isDigit(sanitized.charAt(0))
                ? "n" + sanitized
                : sanitized;
    }

    /**
     * Returns the strategy for handling all-uppercase
     * identifiers when applying variable name casing.
     * Defaults to {@link UppercaseIdentifierStrategy#APPLY_CASING}.
     * Override in Java ({@code PRESERVE}) or Ruby
     * ({@code LOWERCASE_FIRST}).
     */
    protected UppercaseIdentifierStrategy getUppercaseIdentifierStrategy() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            return UppercaseIdentifierStrategy.valueOf(descriptor.uppercaseNames().name());
        }
        return UppercaseIdentifierStrategy.APPLY_CASING;
    }

    /**
     * Applies the language-specific casing convention to a
     * sanitized variable name using {@link #getVarCasing()}
     * and {@link #getUppercaseIdentifierStrategy()}.
     */
    protected final String applyVarNameCasing(String sanitizedName) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            return NamePipeline.caseField(sanitizedName, descriptor);
        }
        return getUppercaseIdentifierStrategy().apply(sanitizedName, getVarCasing());
    }

    /**
     * Converts a parameter name to its language-appropriate
     * form. If {@link #getParamCasing()} returns a convention,
     * applies it with reserved-word escaping; otherwise
     * delegates to {@link #toVarName}.
     */
    @Override
    public String toParamName(String name) {
        final NamingConvention paramCasing = getParamCasing();
        if (paramCasing != null) {
            final String sanitized = digitLeadingFallback(sanitizeName(name));
            final String cased = paramCasing.apply(sanitized);
            if (isReservedWord(cased)) {
                return disambiguateInjectedArgument(escapeReservedWord(cased));
            }
            return disambiguateInjectedArgument(cased);
        }
        return disambiguateInjectedArgument(toVarName(name));
    }

    /**
     * The names of the arguments the generated operations add to their own
     * signature in this language (for example {@code options},
     * {@code server}). A path or body parameter that carries one of them is
     * suffixed by {@link #toParamName(String)} so the signature never has two
     * parameters of the same name (F1055). Empty by default; a language lists
     * the names its templates inject.
     */
    protected Set<String> getInjectedArgumentNames() {
        return Set.of();
    }

    /** The suffix added to a parameter named like an injected argument. */
    protected String getInjectedArgumentSuffix() {
        return "Param";
    }

    private String disambiguateInjectedArgument(String paramName) {
        return getInjectedArgumentNames().contains(paramName)
                ? paramName + getInjectedArgumentSuffix()
                : paramName;
    }

    /**
     * Converts a model name to its filename. If
     * {@link #getFilenameCasing()} returns a convention, applies
     * it to the model name; otherwise returns the model class
     * name unchanged. Subclasses with complex filename logic
     * (e.g. Ruby's Zeitwerk) can override this method.
     */
    @Override
    public String toModelFilename(String name) {
        final NamingConvention fc = getFilenameCasing();
        return fc != null ? fc.apply(toModelName(name)) : toModelName(name);
    }

    /**
     * The model file of a schema: the file is named after the class the schema's name maps to. The
     * openapi-generator default numbers the file name by its own case-insensitive count of the
     * schema key, which need not agree with the class, so a file and the class it holds drifted
     * apart (Status0.java holding class Status2). The class names are already unique without regard
     * to case, so the file name needs no counter.
     */
    @Override
    public String modelFilename(String templateName, String modelName) {
        final String suffix = modelTemplateFiles().get(templateName);
        return modelFileFolder() + File.separator + toModelFilename(modelName) + suffix;
    }

    @Override
    public String modelFilename(String templateName, String modelName, String outputDir) {
        final String suffix = modelTemplateFiles().get(templateName);
        return outputDir + File.separator + toModelFilename(modelName) + suffix;
    }

    /**
     * Converts an API tag name to its filename. If
     * {@link #getFilenameCasing()} returns a convention, applies
     * it to the API class name; otherwise returns the API class
     * name unchanged. Subclasses with complex filename logic
     * can override this method.
     */
    @Override
    public String toApiFilename(String name) {
        final NamingConvention fc = getFilenameCasing();
        return fc != null ? fc.apply(toApiName(name)) : toApiName(name);
    }

    /**
     * Converts a raw operation ID to a language-appropriate
     * method name. Rejects null or empty operation IDs early
     * because missing IDs cause cryptic downstream failures
     * in template rendering.
     */
    @Override
    public final String toOperationId(String operationId) {
        if (operationId == null || operationId.isEmpty()) {
            throw new IllegalArgumentException(
                    "Empty method/operation name (operationId) not allowed");
        }
        return formatOperationId(sanitizeName(operationId));
    }

    /**
     * Returns the prefix to prepend to operation IDs that
     * collide with reserved words or start with a digit.
     * Returns {@code null} by default, meaning no prefix is
     * applied. Ruby and PHP override this to return
     * {@code "call_"}.
     */
    @Nullable
    protected String getOperationIdReservedPrefix() {
        return null;
    }

    /**
     * Formats a sanitized operation ID into the language's
     * method naming convention using {@link #getOperationIdCasing()}.
     * When {@link #getOperationIdReservedPrefix()} returns a
     * non-null value, reserved words and digit-leading IDs are
     * prefixed to produce valid method names. Otherwise a digit-leading
     * ID takes the letter {@code n} (as {@link #digitLeadingFallback} does
     * for every other identifier) and a reserved word is escaped with the
     * language's own rule once cased, so {@code else} or {@code Self}
     * never reaches the source as a bare keyword.
     */
    protected final String formatOperationId(String sanitizedOperationId) {
        final String prefix = getOperationIdReservedPrefix();
        if (prefix != null) {
            if (isReservedWord(sanitizedOperationId)
                    || sanitizedOperationId.matches("^\\d.*")) {
                return getOperationIdCasing().apply(prefix + sanitizedOperationId);
            }
        }
        final String cased = getOperationIdCasing().apply(digitLeadingFallback(sanitizedOperationId));
        return isReservedOperationName(cased) ? escapeReservedOperationId(cased) : cased;
    }

    /** Whether a method of this name needs the reserved-word escape; a language may add names to its reserved words. */
    protected boolean isReservedOperationName(final String cased) {
        return isReservedWord(cased);
    }

    /**
     * The method name of an operation whose name is a reserved word. It is the language's reserved-word
     * escape, unless that escape breaks the naming rule the language's linter has for methods.
     */
    protected String escapeReservedOperationId(String cased) {
        return escapeReservedWord(cased);
    }

    /**
     * The stem of the type names of an operation (its Options and Server classes), the same in every SDK:
     * the operation id in Pascal case, with the {@code n} of a digit-leading id. A keyword is never escaped
     * here, because only the method name collides with it, so an operation {@code for} has a
     * {@code ForOptions} class in a language that names the method {@code forValue}.
     */
    protected final String operationTypeName(final CodegenOperation op) {
        final String id = op.operationId == null ? "" : op.operationId;
        final String original = op.operationIdOriginal;
        /* A duplicate id takes a numeric suffix after it is cased, which only the cased id carries. */
        final boolean unchanged = original != null && !original.isEmpty() && toOperationId(original).equals(id);
        return NamingConvention.PASCAL_CASE.apply(
                unchanged ? digitLeadingFallback(sanitizeName(original)) : operationTypeStem(id));
    }

    /**
     * The name an operation's type names (its Options, Server and Api classes and their files) are built
     * from: the operation's method name with a raw-identifier marker taken off. Rust escapes a keyword
     * method as {@code r#else}; a type name cannot carry the marker, so {@code r#else} gives {@code Else}.
     *
     * @param operationId the operation's method name as {@link #toOperationId} returned it
     * @return the name without a leading {@code r#}
     */
    protected static String operationTypeStem(final String operationId) {
        return operationId.startsWith("r#") ? operationId.substring(2) : operationId;
    }

    /**
     * Converts a raw enum value to its language representation.
     * Numeric enums are returned as-is to preserve their type;
     * string enums are first passed through
     * {@link #escapeEnumStringValue} (for control-character
     * escaping, e.g. in C#) and then wrapped via
     * {@link #quoteEnumValue}.
     */
    @Override
    public String toEnumValue(String value, String datatype) {
        if (isNumericEnumDatatype(datatype)) {
            return value;
        }
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.hasControlStringPattern()) {
            return descriptor.stringLiteral(value);
        }
        if (descriptor != null && descriptor.enumValuesQuotedByTemplate()) {
            return descriptor.escapeString(value);
        }
        return quoteEnumValue(escapeEnumStringValue(value));
    }

    /**
     * The shape of an enum's or a const's wire values. {@link #resolveEnumKind} decides it once per
     * schema from the schema's type and the values it holds; the result is recorded on the property or
     * model as {@code vendorExtensions.enumValueKind} and {@code vendorExtensions.enumRawType}, and each
     * member's {@code value} is rendered through {@link #formatEnumLiteral}. A template only prints those
     * results. A language maps the kind to its own syntax in {@link #enumRawType} and
     * {@link #formatEnumLiteral}; it never re-derives the kind from the datatype or the template flags.
     */
    public enum EnumValueKind {
        /** Text values, written as quoted string literals. */
        STRING,
        /** Whole-number values. */
        INTEGER,
        /** Numeric values with a fraction, or an integer schema that holds one. */
        NUMBER,
        /** The values true and false. */
        BOOLEAN
    }

    /**
     * Decides the kind of an enum or a const from the schema's {@code type} and its values. A string
     * schema is always a string enum. An integer, number or boolean schema keeps its kind unless a value
     * contradicts it: a fraction under {@code integer} makes the enum a number enum. Without a type the
     * values decide: all booleans, all whole numbers, all numbers, otherwise strings. A type with no
     * values takes its kind from the type alone, and an enum with neither type nor values is a string.
     *
     * @param openApiType the schema type ({@code string}, {@code integer}, {@code number},
     *     {@code boolean}), or {@code null} when the schema has none
     * @param values the enum or const values in schema order; {@code null} entries are ignored
     * @return the resolved kind
     */
    static EnumValueKind resolveEnumKind(@Nullable String openApiType, @Nullable List<?> values) {
        final List<Object> present = new ArrayList<>();
        if (values != null) {
            for (final Object value : values) {
                if (value != null) {
                    present.add(value);
                }
            }
        }
        final String type = openApiType == null ? "" : openApiType;
        if ("string".equals(type)) {
            return EnumValueKind.STRING;
        }
        final boolean allBoolean = present.stream().allMatch(Boolean.class::isInstance);
        if ("boolean".equals(type)) {
            return allBoolean ? EnumValueKind.BOOLEAN : EnumValueKind.STRING;
        }
        final boolean allNumbers = present.stream().allMatch(Number.class::isInstance);
        final boolean allWhole =
                allNumbers && present.stream().allMatch(v -> isWholeNumber((Number) v));
        if ("integer".equals(type)) {
            if (!allNumbers) {
                return EnumValueKind.STRING;
            }
            return allWhole ? EnumValueKind.INTEGER : EnumValueKind.NUMBER;
        }
        if ("number".equals(type)) {
            return allNumbers ? EnumValueKind.NUMBER : EnumValueKind.STRING;
        }
        if (present.isEmpty()) {
            return EnumValueKind.STRING;
        }
        if (allBoolean) {
            return EnumValueKind.BOOLEAN;
        }
        if (allWhole) {
            return EnumValueKind.INTEGER;
        }
        return allNumbers ? EnumValueKind.NUMBER : EnumValueKind.STRING;
    }

    /** Whether a parsed JSON number has no fraction: {@code 1}, {@code -1}, {@code 2.0}. */
    private static boolean isWholeNumber(final Number number) {
        if (number instanceof Integer || number instanceof Long || number instanceof Short
                || number instanceof Byte || number instanceof BigInteger) {
            return true;
        }
        try {
            return new BigDecimal(number.toString()).stripTrailingZeros().scale() <= 0;
        } catch (final NumberFormatException e) {
            return false;
        }
    }

    /**
     * Renders one enum or const value as this language's literal for the given kind. A string is the
     * quoted, escaped text ({@link #toEnumValue}); an integer is its whole-number text; a number is a
     * decimal with a fraction ({@code 1.0}, never {@code 1}), which every language accepts where it
     * expects a floating-point type; a boolean is {@code true} or {@code false}. A language overrides
     * this only for a literal its syntax spells otherwise.
     *
     * @param kind the kind the schema resolved to
     * @param value the wire value as text
     * @return the literal a template prints
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Lower-casing an ASCII boolean literal with the root locale")
    public String formatEnumLiteral(final EnumValueKind kind, final String value) {
        switch (kind) {
            case INTEGER:
                return wholeNumberLiteral(value);
            case NUMBER:
                final String decimal = decimalLiteral(value);
                final ModelDescriptor descriptor = modelDescriptor();
                return descriptor != null && descriptor.zeroFloat() != null && "0.0".equals(decimal)
                        ? descriptor.zeroFloat() : decimal;
            case BOOLEAN:
                if (modelDescriptor() != null) {
                    return Boolean.parseBoolean(value.trim())
                            ? modelDescriptor().trueLiteral() : modelDescriptor().falseLiteral();
                }
                return value.trim().toLowerCase(Locale.ROOT);
            case STRING:
            default:
                if (modelDescriptor() != null && modelDescriptor().enumValuesQuotedByTemplate()) {
                    return modelDescriptor().stringLiteral(value);
                }
                return toEnumValue(value, "String");
        }
    }

    /**
     * {@link #formatEnumLiteral(EnumValueKind, String)} with the integer width. A language whose literal
     * for a 64-bit integer needs a suffix overrides this overload; the default ignores the width.
     *
     * @param kind the resolved kind
     * @param value the wire value as text
     * @param isLong whether the integer is 64-bit
     * @return the literal a template prints
     */
    public String formatEnumLiteral(
            final EnumValueKind kind, final String value, final boolean isLong) {
        final String literal = formatEnumLiteral(kind, value);
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.typedEnumLiterals() && kind == EnumValueKind.INTEGER && isLong) {
            final String pattern = descriptor.literal(Literal.Kind.INT64);
            return pattern == null ? literal : pattern.replace("{0}", literal);
        }
        return literal;
    }

    /**
     * Whether a declared default names the same enum member as a wire value. Both sides are rendered
     * in the property's recorded kind, so the default {@code 1} names the member {@code 1.0} of a
     * number enum. A string enum, or a property without a recorded kind, compares the text as it is.
     *
     * @param property the enum property the default belongs to
     * @param member the member's wire value, unquoted
     * @param declared the default's value, unquoted
     * @return true when both name the same member
     */
    protected final boolean sameEnumMember(
            final CodegenProperty property, final String member, final String declared) {
        final Object recorded = property.vendorExtensions.get("enumValueKind");
        if (!(recorded instanceof String)) {
            return member.equals(declared);
        }
        final EnumValueKind kind = EnumValueKind.valueOf((String) recorded);
        if (kind == EnumValueKind.STRING) {
            return member.equals(declared);
        }
        return formatEnumLiteral(kind, member).equals(formatEnumLiteral(kind, declared));
    }

    private static String wholeNumberLiteral(final String value) {
        try {
            return new BigDecimal(value).toBigIntegerExact().toString();
        } catch (final NumberFormatException | ArithmeticException e) {
            return value;
        }
    }

    private static String decimalLiteral(final String value) {
        try {
            final String plain = new BigDecimal(value).stripTrailingZeros().toPlainString();
            return plain.contains(".") ? plain : plain + ".0";
        } catch (final NumberFormatException e) {
            return value;
        }
    }

    /**
     * The raw type a language gives an enum of the given kind, in its own spelling: {@code String},
     * {@code int} or {@code long} for an integer (by {@code isLong}), {@code double}, {@code boolean}.
     * Empty when the language's enum takes no raw type for that kind.
     *
     * @param kind the resolved kind
     * @param isLong whether the integer is 64-bit (the schema is int64 or an unformatted integer)
     * @return the raw type
     */
    protected String enumRawType(EnumValueKind kind, boolean isLong) {
        final ModelDescriptor descriptor = requireModelDescriptor("enum raw types");
        final Literal.Kind literal;
        switch (kind) {
            case INTEGER:
                literal = isLong ? Literal.Kind.INT64 : Literal.Kind.INT32;
                break;
            case NUMBER:
                literal = Literal.Kind.FLOAT64;
                break;
            case BOOLEAN:
                literal = Literal.Kind.BOOL;
                break;
            case STRING:
            default:
                literal = Literal.Kind.STRING;
                break;
        }
        final String raw = descriptor.enumRawType(literal);
        // A language that declares no raw type for a kind writes the scalar text of that kind.
        return raw != null ? raw : descriptor.scalarText(TypeNode.ScalarKind.valueOf(literal.name()));
    }

    /**
     * Resolves the kind of an enum property once and records it for the templates: the kind and the raw
     * type under {@code vendorExtensions}, and every member's literal. A property that is not an enum
     * is left alone. The values come from the property's own allowed values, and the type from the
     * referenced or inline schema.
     */
    @SuppressWarnings("rawtypes")
    private void resolveEnumOfProperty(final CodegenProperty property, @Nullable final Schema schema) {
        final Schema direct = schema == null ? null : nullableSingleMember(schema);
        final Schema resolved = direct == null ? null
                : direct.get$ref() == null ? direct
                : this.openAPI == null ? null
                : ModelUtils.getSchema(this.openAPI, ModelUtils.getSimpleRef(direct.get$ref()));
        if (!property.isEnum || property.allowableValues == null) {
            /* A property that names an enum component is not an enum itself, but its decoder
             * reads the wire value with the enum's raw type, so that type is recorded here too. */
            if (resolved != null && resolved.getEnum() != null && !resolved.getEnum().isEmpty()) {
                recordEnumKind(property, resolveEnumKind(openApiTypeOf(resolved), resolved.getEnum()));
            }
            return;
        }
        final Object declared = property.allowableValues.get("values");
        final List<?> values = declared instanceof List ? (List<?>) declared : null;
        final String type = resolved == null ? property.openApiType : openApiTypeOf(resolved);
        final EnumValueKind kind = resolveEnumKind(type, values);
        recordEnumKind(property, kind);
    }

    /**
     * The one member of an {@code anyOf} or {@code oneOf} that is not the null type, so a nullable
     * enum reference ({@code anyOf: [{$ref: Phase}, {type: 'null'}]}) is read as the enum it
     * references (RC-5). Any other schema is returned as it is.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema nullableSingleMember(final Schema schema) {
        final List<Schema> members = schema.getAnyOf() != null && !schema.getAnyOf().isEmpty()
                ? (List<Schema>) schema.getAnyOf() : (List<Schema>) schema.getOneOf();
        if (schema.get$ref() != null || members == null || members.isEmpty() || schema.getType() != null) {
            return schema;
        }
        Schema only = null;
        for (final Schema member : members) {
            final Set<String> types = (Set<String>) member.getTypes();
            final boolean isNull = member.get$ref() == null
                    && ("null".equals(member.getType())
                            || (types != null && types.size() == 1 && types.contains("null")));
            if (isNull) {
                continue;
            }
            if (only != null) {
                return schema;
            }
            only = member;
        }
        return only == null ? schema : only;
    }

    /** Records a property's resolved kind and raw type under {@code vendorExtensions}. */
    private void recordEnumKind(final CodegenProperty property, final EnumValueKind kind) {
        property.vendorExtensions.put("enumValueKind", kind.name());
        property.vendorExtensions.put("enumRawType", enumRawType(kind, property.isLong));
        property.vendorExtensions.put("enumIsString", kind == EnumValueKind.STRING);
        property.vendorExtensions.put("enumIsInteger", kind == EnumValueKind.INTEGER);
        property.vendorExtensions.put("enumIsBoolean", kind == EnumValueKind.BOOLEAN);
        if (modelDescriptor() != null) {
            property.vendorExtensions.put(
                    "enumBaseClause", modelDescriptor().enumClause(literalKind(kind, property.isLong)));
        }
    }

    /** Resolves the kind of an enum model once, from its schema, as {@link #resolveEnumOfProperty} does. */
    @SuppressWarnings("rawtypes")
    private void resolveEnumOfModel(final CodegenModel model, @Nullable final Schema schema) {
        if (!model.isEnum || model.allowableValues == null || schema == null) {
            return;
        }
        final List<?> values = schema.getEnum() != null ? schema.getEnum()
                : model.allowableValues.get("values") instanceof List
                        ? (List<?>) model.allowableValues.get("values") : null;
        final EnumValueKind kind = resolveEnumKind(openApiTypeOf(schema), values);
        model.vendorExtensions.put("enumValueKind", kind.name());
        model.vendorExtensions.put("enumRawType", enumRawType(kind, model.isLong));
        model.vendorExtensions.put("enumIsString", kind == EnumValueKind.STRING);
        model.vendorExtensions.put("enumIsInteger", kind == EnumValueKind.INTEGER);
        model.vendorExtensions.put("enumIsBoolean", kind == EnumValueKind.BOOLEAN);
        if (modelDescriptor() != null) {
            model.vendorExtensions.put(
                    "enumBaseClause", modelDescriptor().enumClause(literalKind(kind, model.isLong)));
        }
    }

    /**
     * Renders the members of a property's enum (or of its array's elements, when the property is an
     * array of an inline enum) for the kind resolved in {@link #fromProperty}. Upstream builds the
     * members in {@link #updateCodegenPropertyEnum}, after the property exists, so this runs there.
     */
    @Override
    public void updateCodegenPropertyEnum(CodegenProperty var) {
        super.updateCodegenPropertyEnum(var);
        final CodegenProperty source = var.mostInnerItems != null ? var.mostInnerItems : var;
        applyRecordedEnumKind(source);
    }

    /**
     * Records the raw type of each property that names an enum component but did not get one at
     * {@link #fromProperty}. Its decoder reads the wire value with that type, so the component's kind
     * is looked up here by the component's name.
     */
    @SuppressWarnings("rawtypes")
    private void recordReferencedEnumKinds(final CodegenModel model) {
        if (this.openAPI == null || this.openAPI.getComponents() == null
                || this.openAPI.getComponents().getSchemas() == null) {
            return;
        }
        for (final CodegenProperty prop : model.vars) {
            if (!prop.isEnumRef || prop.vendorExtensions.containsKey("enumRawType")) {
                continue;
            }
            final String refName = prop.complexType != null ? prop.complexType : prop.dataType;
            final Map<String, Schema> components = this.openAPI.getComponents().getSchemas();
            Schema referenced = components.get(refName);
            if (referenced == null) {
                /* The property names the class, which a collision or a rename made differ from the key. */
                for (final Map.Entry<String, Schema> entry : components.entrySet()) {
                    if (refName.equals(toModelName(entry.getKey()))) {
                        referenced = entry.getValue();
                        break;
                    }
                }
            }
            if (referenced != null && referenced.getEnum() != null && !referenced.getEnum().isEmpty()) {
                recordEnumKind(prop, resolveEnumKind(openApiTypeOf(referenced), referenced.getEnum()));
            }
        }
    }

    /**
     * Renders a model's enum members for the kind recorded on the model, once upstream has built them.
     */
    private void applyResolvedEnumLiterals(final CodegenModel model) {
        if (model.isEnum && model.allowableValues != null) {
            applyRecordedEnumKind(model.vendorExtensions, model.allowableValues, model.isLong);
        }
    }

    /** Renders a property's members for the kind {@link #resolveEnumOfProperty} recorded on it. */
    private void applyRecordedEnumKind(final CodegenProperty property) {
        if (property.allowableValues != null) {
            applyRecordedEnumKind(property.vendorExtensions, property.allowableValues, property.isLong);
        }
    }

    private void applyRecordedEnumKind(
            final Map<String, Object> vendorExtensions,
            final Map<String, Object> allowableValues,
            final boolean isLong) {
        if (vendorExtensions.get("enumValueKind") instanceof String) {
            final EnumValueKind kind =
                    EnumValueKind.valueOf((String) vendorExtensions.get("enumValueKind"));
            applyEnumLiterals(allowableValues, kind, isLong);
        }
    }

    /** Re-renders each member's {@code value} for the resolved kind, from the wire text kept on it. */
    @SuppressWarnings("unchecked")
    private void applyEnumLiterals(
            final Map<String, Object> allowableValues, final EnumValueKind kind, final boolean isLong) {
        if (!(allowableValues.get("enumVars") instanceof List)) {
            return;
        }
        for (final Object entry : (List<Object>) allowableValues.get("enumVars")) {
            if (entry instanceof Map && ((Map<String, Object>) entry).get("wire") != null) {
                final Map<String, Object> member = (Map<String, Object>) entry;
                member.put(
                        "value",
                        formatEnumLiteral(kind, String.valueOf(member.get("wire")), isLong));
            }
        }
    }

    /**
     * The schema type a schema names, read from its class or its {@code type}, so an integer, number,
     * boolean or string schema is recognised however the parser stored it. Null when it names none.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private static String openApiTypeOf(@Nullable final Schema schema) {
        if (schema == null) {
            return null;
        }
        if (ModelUtils.isBooleanSchema(schema)) {
            return "boolean";
        }
        if (ModelUtils.isIntegerSchema(schema)) {
            return "integer";
        }
        if (ModelUtils.isNumberSchema(schema)) {
            return "number";
        }
        if (ModelUtils.isStringSchema(schema)) {
            return "string";
        }
        return schema.getType();
    }

    /**
     * Converts a raw enum value to a language-appropriate
     * constant name using {@link #getEnumCasing()}. Returns
     * {@link #getEmptyEnumVarName()} for blank values, prefixes
     * numeric values with "NUMBER_", checks
     * {@link #getSymbolName} for symbol-to-word mappings (e.g.
     * {@code "+"} → {@code "PLUS"}), and applies reserved-word
     * escaping after casing. Subclasses that need further
     * customization (e.g. Node's {@code enumNameMapping}) should
     * override and call super for the fallback.
     */
    @Override
    public String toEnumVarName(String value, String datatype) {
        final String name = sharedEnumVarName(value, datatype);
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            return name;
        }
        final String numericPrefix = descriptor.numericMemberPrefix();
        if (numericPrefix != null && isNumericEnumDatatype(datatype) && !value.isEmpty()) {
            return numericPrefix + name.substring(NUMERIC_MEMBER_PREFIX.length()).toLowerCase(Locale.ROOT);
        }
        if (descriptor.enumMemberClashes().contains(name)) {
            return name + descriptor.enumMemberClashSuffix();
        }
        return name;
    }

    /** The shared spelling of a numeric enum member before the value ({@code NUMBER_1}). */
    private static final String NUMERIC_MEMBER_PREFIX = "NUMBER_";

    /** The enum member name before the descriptor's numeric prefix and inherited-member suffix. */
    private String sharedEnumVarName(String value, String datatype) {
        if (value.isEmpty()) {
            return getEmptyEnumVarName();
        }
        if (isNumericEnumDatatype(datatype)) {
            final String number = NUMERIC_MEMBER_PREFIX
                    + value.replaceAll("-", "MINUS_")
                            .replaceAll("\\+", "PLUS_")
                            .replaceAll("\\.", "_DOT_");
            final ModelDescriptor descriptor = modelDescriptor();
            return descriptor != null && descriptor.casesNumericMembers()
                    ? getEnumCasing().apply(number.toLowerCase(Locale.ROOT))
                    : number;
        }
        // Symbol lookup: maps "+" → "plus", etc.
        final String symbol = getSymbolName(value);
        if (symbol != null) {
            return getEnumCasing().apply(symbol);
        }
        final String sanitized = sanitizeName(value);
        final String cased = getEnumCasing().apply(sanitized);
        final String cleaned =
                cased.replaceFirst("^_", "").replaceFirst("_$", "");
        if (cleaned.replace("_", "").isEmpty()) {
            return getEnumCasing().apply(emptyIdentifierFallback(value));
        }
        if (Character.isDigit(cleaned.charAt(0))) {
            // A letter, not an underscore: see digitLeadingFallback.
            return getEnumCasing().apply("n") + cleaned;
        }
        // Reserved-word escape after casing, unless the language uses the word as an enum member
        final ModelDescriptor descriptor = modelDescriptor();
        final boolean escapes =
                descriptor == null || descriptor.escapes(ModelDescriptor.CasingKind.ENUM_MEMBER);
        if (descriptor != null && descriptor.declaresReserved(ModelDescriptor.CasingKind.ENUM_MEMBER)) {
            return escapes ? NamePipeline.escapeReserved(cleaned, ModelDescriptor.CasingKind.ENUM_MEMBER, descriptor)
                    : cleaned;
        }
        return escapes && isReservedWord(cleaned) ? escapeReservedWord(cleaned) : cleaned;
    }

    /**
     * Returns the deterministic stand-in for a value whose sanitised
     * identifier is empty: {@code SPACE_<length>} for a whitespace-only
     * value, otherwise {@code VALUE_} followed by the upper-hex code
     * points joined by {@code _} ({@code @@} gives
     * {@code VALUE_0040_0040}). The caller applies its casing.
     *
     * @param value the raw (non-empty) value
     * @return the uncased fallback identifier
     */
    protected static String emptyIdentifierFallback(String value) {
        if (value.isBlank()) {
            return "SPACE_" + value.length();
        }
        final StringBuilder hex = new StringBuilder("VALUE");
        value.codePoints()
                .forEach(cp -> hex.append('_').append(String.format(Locale.ROOT, "%04X", cp)));
        return hex.toString();
    }

    /**
     * Gives every constant of one enum a distinct name: a later constant
     * whose name equals an earlier one gets a {@code _2}, {@code _3}
     * suffix in declaration order ({@code 2}, {@code 3} for a name
     * without underscores), so {@code a-b} and {@code a_b} do not
     * declare the same constant twice. Wire values are untouched. Runs
     * before the upstream pass so that pass finds nothing to rename.
     */
    @Override
    protected void postProcessEnumVars(List<Map<String, Object>> enumVars) {
        dedupeEnumNames(enumVars, "name");
        renameReservedEnumMembers(enumVars);
        super.postProcessEnumVars(enumVars);
    }

    /**
     * Renames, in declaration order, every entry whose {@code key} value
     * repeats an earlier entry's, appending {@code _<n>} (or {@code <n>}
     * when the name has no underscore) with the smallest {@code n >= 2}
     * that is still free. The comparison ignores case: {@code ASC} and
     * {@code Asc} are one name for the purpose of this check, because
     * case-insensitive compilers and analysers (C# CA1708, Windows and
     * macOS file systems) treat them as the same identifier. Wire values
     * are untouched.
     *
     * @param entries the enum entries, mutated in place
     * @param key the map key holding the constant name
     */
    @SuppressWarnings("unchecked")
    protected static void dedupeEnumNames(List<? extends Map<String, ?>> entries, String key) {
        final Set<String> taken = new HashSet<>();
        for (final Map<String, ?> entry : entries) {
            final Object current = entry.get(key);
            if (current != null) {
                taken.add(caseFolded(String.valueOf(current)));
            }
        }
        final Set<String> seen = new HashSet<>();
        for (final Map<String, ?> entry : entries) {
            final Object current = entry.get(key);
            if (current == null) {
                continue;
            }
            final String name = String.valueOf(current);
            if (seen.add(caseFolded(name))) {
                continue;
            }
            final String separator = name.contains("_") ? "_" : "";
            String unique = name;
            for (int n = 2; taken.contains(caseFolded(unique)); n++) {
                unique = name + separator + n;
            }
            taken.add(caseFolded(unique));
            seen.add(caseFolded(unique));
            ((Map<String, Object>) entry).put(key, unique);
        }
    }

    private static String caseFolded(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Names the generated enum type declares itself (a values constant, a
     * raw-value field, a description property, an all-values function). A
     * member given one of them would collide, so it gets the numbered suffix
     * a duplicate gets. Empty unless the language's enum template declares such
     * a name. A language with a model descriptor takes them from it.
     */
    protected Set<String> getReservedEnumMemberNames() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null) {
            return descriptor.reservedEnumMembers();
        }
        return Collections.emptySet();
    }

    private void renameReservedEnumMembers(List<Map<String, Object>> enumVars) {
        final ModelDescriptor descriptor = modelDescriptor();
        final Set<String> reserved = new HashSet<>(getReservedEnumMemberNames());
        if (descriptor != null) {
            reserved.addAll(descriptor.taken(ModelDescriptor.CasingKind.ENUM_MEMBER));
        }
        if (reserved.isEmpty()) {
            return;
        }
        final Set<String> taken = new HashSet<>();
        for (final Map<String, Object> entry : enumVars) {
            taken.add(String.valueOf(entry.get("name")));
        }
        for (final Map<String, Object> entry : enumVars) {
            final String name = String.valueOf(entry.get("name"));
            if (!reserved.contains(name)) {
                continue;
            }
            final String separator = name.contains("_") ? "_" : "";
            String unique = name + separator + 2;
            for (int n = 3; taken.contains(unique); n++) {
                unique = name + separator + n;
            }
            taken.add(unique);
            entry.put("name", unique);
        }
    }

    /** The spellings an author can use for enum member names, first one wins. */
    protected static final List<String> ENUM_NAME_KEYS =
            List.of("x-enum-varnames", "x-enumNames", "x-enumnames");

    /** The spellings an author can use for enum member descriptions, first one wins. */
    protected static final List<String> ENUM_DESCRIPTION_KEYS =
            List.of("x-enum-descriptions", "x-enumDescriptions", "x-enumdescriptions");

    /** Warnings already logged, so a schema seen once per property copy warns once. */
    private final Set<String> loggedEnumWarnings = new HashSet<>();

    /**
     * Adds the raw wire text ({@code wire}) and the position in the schema's
     * own {@code enum} array ({@code specIndex}) to every entry, which an
     * author's names and descriptions are matched against. Upstream drops a
     * {@code null} entry of a nullable enum, so the position is counted in
     * {@code values}, not in the generated list. The templates never read
     * either key.
     */
    @Override
    protected List<Map<String, Object>> buildEnumVars(List<Object> values, String dataType) {
        final List<Map<String, Object>> enumVars = super.buildEnumVars(values, dataType);
        int next = 0;
        for (int i = 0; i < values.size() && next < enumVars.size(); i++) {
            if (values.get(i) == null) {
                continue;
            }
            final Map<String, Object> entry = enumVars.get(next++);
            entry.put("wire", String.valueOf(values.get(i)));
            entry.put("specIndex", i);
        }
        return enumVars;
    }

    /**
     * Applies an author's member names and descriptions (the spellings in
     * {@link #ENUM_NAME_KEYS} and {@link #ENUM_DESCRIPTION_KEYS}, the first
     * present spelling of each family wins). A name goes through the same
     * pipeline as a derived one ({@link #toSuppliedEnumVarName}) and is then
     * de-duplicated; a description is stored under {@code enumDescription}
     * only when it has text. A schema with none of the keys is left alone.
     */
    @Override
    protected void updateEnumVarsWithExtensions(
            List<Map<String, Object>> enumVars,
            Map<String, Object> vendorExtensions,
            String dataType) {
        if (vendorExtensions == null || vendorExtensions.isEmpty()) {
            return;
        }
        final String nameKey = winningEnumKey(vendorExtensions, ENUM_NAME_KEYS, enumVars);
        final String descriptionKey =
                winningEnumKey(vendorExtensions, ENUM_DESCRIPTION_KEYS, enumVars);
        if (nameKey != null) {
            boolean applied = false;
            for (final Map<String, Object> entry : enumVars) {
                final String supplied =
                        suppliedEnumText(vendorExtensions.get(nameKey), entry);
                if (supplied == null) {
                    continue;
                }
                if (!supplied.matches("(?s).*[\\p{L}\\p{N}].*")) {
                    warnOnce(
                            "Enum member name '" + supplied + "' for " + enumLabel(enumVars)
                                    + " has no letter or digit; the derived name is kept");
                    continue;
                }
                entry.put("name", toSuppliedEnumVarName(supplied, dataType));
                entry.put("nameSupplied", true);
                applied = true;
            }
            if (applied) {
                renameReservedEnumMembers(enumVars);
                dedupeEnumNames(enumVars, "name");
            }
        }
        if (descriptionKey != null) {
            for (final Map<String, Object> entry : enumVars) {
                final String text =
                        suppliedEnumText(vendorExtensions.get(descriptionKey), entry);
                if (text != null) {
                    entry.put("enumDescription", StringEscapeUtils.unescapeHtml4(text));
                }
            }
        }
    }

    /**
     * Picks the first spelling of one key family that is present and warns
     * when another spelling is also present, or when the value lists more
     * entries than the enum has values or names a value the enum lacks.
     */
    @Nullable
    private String winningEnumKey(
            Map<String, Object> extensions,
            List<String> spellings,
            List<Map<String, Object>> enumVars) {
        String winner = null;
        for (final String spelling : spellings) {
            if (!extensions.containsKey(spelling)) {
                continue;
            }
            if (winner == null) {
                winner = spelling;
            } else {
                warnOnce(
                        "Enum " + enumLabel(enumVars) + " has both " + winner + " and " + spelling
                                + "; " + spelling + " is ignored");
            }
        }
        if (winner == null) {
            return null;
        }
        final Object value = extensions.get(winner);
        if (value instanceof List) {
            int known = 0;
            for (final Map<String, Object> entry : enumVars) {
                if (entry.get("specIndex") instanceof Integer) {
                    known = Math.max(known, (Integer) entry.get("specIndex") + 1);
                }
            }
            if (((List<?>) value).size() > known) {
                warnOnce(
                        winner + " lists " + ((List<?>) value).size() + " entries but "
                                + enumLabel(enumVars) + " has " + known
                                + " values; the extra entries are ignored");
            }
        } else if (value instanceof Map) {
            for (final Object key : ((Map<?, ?>) value).keySet()) {
                boolean matched = false;
                for (final Map<String, Object> entry : enumVars) {
                    if (String.valueOf(key).equals(entry.get("wire"))) {
                        matched = true;
                        break;
                    }
                }
                if (!matched) {
                    warnOnce(
                            winner + " names '" + key + "', which is not a value of "
                                    + enumLabel(enumVars));
                }
            }
        }
        return winner;
    }

    /**
     * The text an author gave one member under {@code key}: the element at
     * the member's position in the schema's {@code enum} array when the value
     * is an array, the value of the key equal to the member's wire text when
     * it is an object. Returns {@code null} when nothing usable was given
     * (missing, {@code null}, blank or not text).
     */
    @Nullable
    private static String suppliedEnumText(
            @Nullable Object extension, Map<String, Object> entry) {
        Object raw = null;
        if (extension instanceof List) {
            final Object index = entry.get("specIndex");
            final List<?> list = (List<?>) extension;
            if (index instanceof Integer && (Integer) index < list.size()) {
                raw = list.get((Integer) index);
            }
        } else if (extension instanceof Map) {
            final Object wire = entry.get("wire");
            for (final Map.Entry<?, ?> candidate : ((Map<?, ?>) extension).entrySet()) {
                if (wire != null && String.valueOf(candidate.getKey()).equals(wire)) {
                    raw = candidate.getValue();
                    break;
                }
            }
        }
        if (!(raw instanceof String) || ((String) raw).isBlank()) {
            return null;
        }
        return ((String) raw).trim();
    }

    private static String enumLabel(List<Map<String, Object>> enumVars) {
        final List<String> wires = new ArrayList<>();
        for (final Map<String, Object> entry : enumVars) {
            if (entry.get("wire") != null) {
                wires.add(String.valueOf(entry.get("wire")));
            }
        }
        return "the enum [" + String.join(", ", wires) + "]";
    }

    private void warnOnce(String message) {
        if (loggedEnumWarnings.add(message)) {
            LOGGER.warn("{}", message);
        }
    }

    /**
     * Names a member from the text an author supplied. The text is a source
     * word, not final text: it goes through {@link #toEnumVarName} like a
     * derived name, so symbols, sanitising, the language's casing, the
     * digit-leading letter and reserved-word escaping all apply. The datatype
     * is passed as {@code String} so a numeric enum does not prefix the name
     * with {@code NUMBER_}.
     */
    protected String toSuppliedEnumVarName(String supplied, String datatype) {
        return toEnumVarName(supplied, "String");
    }

    /**
     * The one lookup every default uses to name the member for a wire value:
     * it runs the same pipeline that declares the members (build,
     * de-duplicate, apply the author's names) over the schema, so a default
     * can never name a member that was not declared. A schema without author
     * names gives {@link #toEnumVarName}.
     *
     * @param enumSchema the enum schema the default refers to
     * @param wire the wire value the default holds
     * @param datatype the datatype the members are named with
     * @return the member name
     */
    @SuppressWarnings("rawtypes")
    protected String enumMemberName(
            @Nullable Schema enumSchema, String wire, String datatype) {
        if (enumSchema == null
                || enumSchema.getEnum() == null
                || enumSchema.getExtensions() == null
                || ENUM_NAME_KEYS.stream().noneMatch(enumSchema.getExtensions()::containsKey)) {
            return toEnumVarName(wire, datatype);
        }
        @SuppressWarnings("unchecked")
        final List<Object> values = new ArrayList<Object>(enumSchema.getEnum());
        @SuppressWarnings("unchecked")
        final Map<String, Object> extensions = (Map<String, Object>) enumSchema.getExtensions();
        final List<Map<String, Object>> enumVars = buildEnumVars(values, datatype);
        postProcessEnumVars(enumVars);
        updateEnumVarsWithExtensions(enumVars, extensions, datatype);
        for (final Map<String, Object> entry : enumVars) {
            if (wire.equals(entry.get("wire"))) {
                return String.valueOf(entry.get("name"));
            }
        }
        return toEnumVarName(wire, datatype);
    }

    /** The declared {@code enumVars} entry (name, wire, description) for a wire value. */
    @SuppressWarnings("unchecked")
    @Nullable
    protected static Map<String, Object> declaredEnumVar(
            @Nullable Map<String, Object> allowableValues, String wire) {
        if (allowableValues != null && allowableValues.get("enumVars") instanceof List) {
            for (final Object entry : (List<Object>) allowableValues.get("enumVars")) {
                if (entry instanceof Map
                        && wire.equals(((Map<String, Object>) entry).get("wire"))) {
                    return (Map<String, Object>) entry;
                }
            }
        }
        return null;
    }

    /**
     * Names the member for a wire value from a property's final
     * {@code enumVars}, the table its template declares from, or falls back
     * to {@link #toEnumVarName} when the property has none. The reverse of
     * {@link #enumWireValueForVariant}.
     */
    @SuppressWarnings("unchecked")
    protected String enumMemberNameForWire(CodegenProperty prop, String wire, String datatype) {
        final Map<String, Object> allowable =
                prop.mostInnerItems != null && prop.mostInnerItems.allowableValues != null
                        ? prop.mostInnerItems.allowableValues
                        : prop.allowableValues;
        if (allowable != null && allowable.get("enumVars") instanceof List) {
            for (final Object entry : (List<Object>) allowable.get("enumVars")) {
                if (entry instanceof Map
                        && wire.equals(((Map<String, Object>) entry).get("wire"))) {
                    return String.valueOf(((Map<String, Object>) entry).get("name"));
                }
            }
        }
        return toEnumVarName(wire, datatype);
    }

    /**
     * Returns the set of language-specific numeric type names.
     * Used by {@link #isNumericEnumDatatype} to decide whether
     * enum values should be emitted as bare literals or quoted
     * strings.
     */
    protected Set<String> getNumericDataTypes() {
        final ModelDescriptor descriptor = requireModelDescriptor("numeric data types");
        if (!descriptor.numericTypes().isEmpty()) {
            return descriptor.numericTypes();
        }
        final Set<String> numeric = new HashSet<>();
        for (final TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
            if (kind.isNumeric()) {
                numeric.add(descriptor.scalarText(kind));
            }
        }
        return numeric;
    }

    // =========================================================================
    // Gap 2 — Array / map type template declarations
    // =========================================================================

    /**
     * Returns a {@link String#format} template for array types.
     * {@code %1$s} is the container type, {@code %2$s} is the
     * inner element type. Examples:
     * <ul>
     *   <li>Java / C# / Kotlin: {@code "%1$s<%2$s>"}</li>
     *   <li>Go: {@code "[]%2$s"}</li>
     *   <li>Swift / Elixir: {@code "[%2$s]"}</li>
     *   <li>Rust: {@code "Vec<%2$s>"}</li>
     *   <li>Dart: {@code "List<%2$s>"}</li>
     * </ul>
     */
    protected String getArrayTypeTemplate() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.arrayTemplate() != null) {
            return descriptor.arrayTemplate();
        }
        return formatTemplate(requireModelDescriptor("array type template").listPattern(), "%2$s");
    }

    /**
     * Returns a {@link String#format} template for map types.
     * {@code %1$s} is the container, {@code %2$s} the key type,
     * {@code %3$s} the value type. Examples:
     * <ul>
     *   <li>Java / C# / Kotlin: {@code "%1$s<%2$s, %3$s>"}</li>
     *   <li>Go: {@code "map[%2$s]%3$s"}</li>
     *   <li>Swift: {@code "[%2$s: %3$s]"}</li>
     *   <li>Elixir: {@code "%%{%2$s => %3$s}"}</li>
     *   <li>Rust: {@code "std::collections::HashMap<%2$s, %3$s>"}</li>
     * </ul>
     */
    protected String getMapTypeTemplate() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.mapTemplate() != null) {
            return descriptor.mapTemplate();
        }
        return formatTemplate(requireModelDescriptor("map type template").mapPattern(), "%3$s");
    }


    // =========================================================================
    // Gap 7 — Null / boolean literal declarations
    // =========================================================================

    /**
     * Returns the language-specific null literal, used in
     * {@link #toDefaultValue} for schemas with no default.
     * Defaults to {@code "null"}; languages with a different
     * null literal (Go/Elixir/Swift/Ruby → {@code "nil"},
     * Python/Rust → {@code "None"}) override.
     */
    protected String getNullLiteral() {
        final String declared = defaultForm(ModelDescriptor.DefaultForm.NULL);
        if (declared != null) {
            return declared;
        }
        return modelDescriptor() == null ? "null" : modelDescriptor().nullLiteral();
    }

    /**
     * Returns the language-specific true literal.
     * Defaults to {@code "true"}; Python overrides to {@code "True"}.
     */
    protected String getTrueLiteral() {
        return modelDescriptor() == null ? "true" : modelDescriptor().trueLiteral();
    }

    /**
     * Returns the language-specific false literal.
     * Defaults to {@code "false"}; Python overrides to {@code "False"}.
     */
    protected String getFalseLiteral() {
        return modelDescriptor() == null ? "false" : modelDescriptor().falseLiteral();
    }

    // =========================================================================
    // Gap 8 — Source folder declaration
    // =========================================================================

    /**
     * Returns the source folder path component between the output
     * root and the package path. Used by the default
     * {@link #modelFileFolder()} and {@link #apiFileFolder()}
     * implementations. Examples: {@code "src/main/java"} (Java),
     * {@code "src/main/kotlin"} (Kotlin), {@code "src"} (C# configurable).
     * Languages with non-standard folder structures (Go, Dart, Elixir,
     * Rust, Swift, PHP) override {@code modelFileFolder()} and
     * {@code apiFileFolder()} directly and still declare this for
     * completeness.
     */
    protected abstract String getSourceFolder();

    // =========================================================================
    // Gap 3 — toModelName pipeline declarations
    // =========================================================================

    /**
     * Returns a list of regex-replacement pairs applied to the raw schema name
     * at the start of {@link #toModelName}, before {@link #sanitizeName} runs.
     * Each entry is a two-element array: {@code [pattern, replacement]} used
     * with {@link String#replaceAll}. Default is an empty list (no-op).
     *
     * <p>PHP declares three rules to strip characters that are illegal in PHP
     * identifiers ({@code ]}, {@code $}) and replace other non-word,
     * non-backslash characters with underscores.
     *
     * @return ordered list of {@code [pattern, replacement]} pairs
     */
    protected List<String[]> getModelNameSanitizationRules() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            return List.of();
        }
        final List<String[]> rules = new ArrayList<>();
        for (final Map.Entry<String, String> rule : descriptor.typeNameSanitizers().entrySet()) {
            rules.add(new String[] {rule.getKey(), rule.getValue()});
        }
        return rules;
    }

    /**
     * Returns the prefix to prepend when a PascalCase model name collides with
     * a value in {@link #languageSpecificPrimitives}. Default is {@code ""} (no
     * prefix). Node/TypeScript declares {@code "Model"} so that a schema named
     * {@code string} becomes {@code ModelString}.
     *
     * @return collision prefix, or empty string for no collision handling
     */
    protected String getModelNameCollisionPrefix() {
        return "";
    }

    /**
     * The suffix a model takes when its name equals a type the SDK generates itself (issue #301).
     * The rule is the same in all twelve languages, so the wire name and the type name stay apart
     * in every SDK: a schema {@code ClientError} is the model {@code ClientErrorModel}.
     */
    static final String SDK_TYPE_CLASH_SUFFIX = "Model";

    /**
     * The type names a language's SDK generates beyond the shared set, such as a configuration or a
     * base API class that the language fixes. A language overrides this and adds to the result of
     * {@code super}; a model whose PascalCase name is in the set gets {@link #SDK_TYPE_CLASH_SUFFIX}.
     *
     * @return the extra type names the language's SDK declares, empty by default
     */
    protected Set<String> sdkOwnTypeNames() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null) {
            return Set.of();
        }
        final Set<String> names = new java.util.HashSet<>(descriptor.ownTypeNames());
        names.addAll(descriptor.suffixedTypeNames());
        return names;
    }

    /**
     * The built-in type names the SDK's own templates use that a model of the same name would
     * shadow (issue #300), each mapped to the qualified spelling that always names the built-in,
     * for example {@code Task} to {@code global::System.Threading.Tasks.Task}. A language overrides
     * this; the default is empty. Templates print {@code {{builtin.<Name>}}}, which is computed once
     * per run by {@link #putShadowableBuiltinTypes}: the plain name when no generated model has that
     * name, the qualified spelling when one does. A template never decides between the two.
     *
     * @return the built-in simple name to its qualified spelling
     */
    protected Map<String, String> shadowableBuiltinTypes() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor == null ? Map.of() : descriptor.qualifiedBuiltins();
    }

    /**
     * Whether {@code {{builtin.<Name>}}} always prints the qualified spelling, even when no model
     * shadows the built-in. A language whose qualified form is a prefixed import (Dart's
     * {@code import 'dart:io' as io}) cannot switch between the two spellings per file, so it
     * overrides this to return {@code true}.
     *
     * @return {@code true} to print the qualified spelling unconditionally
     */
    protected boolean alwaysQualifyBuiltinTypes() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.alwaysQualifyBuiltins();
    }

    /**
     * Computes the {@code builtin} template map from {@link #shadowableBuiltinTypes()}: each built-in
     * name maps to its plain name, or to its qualified spelling when a component schema's model name
     * equals it (or always, see {@link #alwaysQualifyBuiltinTypes()}). Called once at the end of
     * {@link #processOpenAPI}, when the component names are known.
     */
    private void putShadowableBuiltinTypes(OpenAPI openAPI) {
        final Set<String> modelNames = new HashSet<>();
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            for (final String schemaName : openAPI.getComponents().getSchemas().keySet()) {
                modelNames.add(toModelName(schemaName));
            }
        }
        additionalProperties.put("builtin", builtinSpellings(modelNames));
    }

    /**
     * The spelling each built-in name prints, given the model names of the run: the qualified form
     * when a model has the name (or always, see {@link #alwaysQualifyBuiltinTypes()}), else the
     * plain name. {@link #processOpts()} puts it with no models, so every template finds the key.
     */
    private Map<String, String> builtinSpellings(Set<String> modelNames) {
        final Map<String, String> spelled = new TreeMap<>();
        for (final Map.Entry<String, String> builtin : shadowableBuiltinTypes().entrySet()) {
            final boolean qualified =
                    alwaysQualifyBuiltinTypes() || modelNames.contains(builtin.getKey());
            spelled.put(builtin.getKey(), qualified ? builtin.getValue() : builtin.getKey());
        }
        return spelled;
    }

    /** The shared type names, built on first use after {@link #processOpts()} and then reused. */
    @Nullable private Set<String> sdkOwnNameCache;

    /**
     * Every type name the SDK generates, the shared set plus {@link #sdkOwnTypeNames()}. Built once
     * per generation run, so a schema name is compared against the same set everywhere it is named.
     *
     * @return the reserved type names, in PascalCase
     */
    private Set<String> allSdkOwnTypeNames() {
        if (sdkOwnNameCache == null) {
            final Set<String> names = new HashSet<>(coreSdkOwnTypeNames());
            names.addAll(sdkOwnTypeNames());
            sdkOwnNameCache = Set.copyOf(names);
        }
        return sdkOwnNameCache;
    }

    /**
     * The error suffixes the SDKs use, {@code Error} (most languages) and {@code Exception}. The shared
     * set takes both, so a model's name never depends on the language: the same schema is
     * {@code ClientErrorModel} in every SDK, even where only one spelling is a type name there.
     */
    private static final List<String> ERROR_SUFFIXES = List.of("Error", "Exception");

    /**
     * The shared SDK type names, built the same way in every language so the model names agree. The
     * status class of every stem in {@link ErrorResponses#allStems()} in both spellings, the root error
     * type from {@code errorPrefix}, the client class and the two OAuth error types every SDK carries.
     * The C# status class for 501 is named differently ({@code NotImplementedStatusException}, see
     * {@code BetterCSharpCodegen#statusClassName}); it is listed here so the name is reserved everywhere.
     * Built from the option values in force, so it is only read once {@link #processOpts()} has run.
     *
     * @return the shared type names, in PascalCase
     */
    private Set<String> coreSdkOwnTypeNames() {
        final Set<String> names = new HashSet<>();
        final String prefix =
                (String) additionalProperties.getOrDefault("errorPrefix", errorPrefix(DEFAULT_ERROR_PREFIX));
        for (final String suffix : ERROR_SUFFIXES) {
            for (final String stem : ErrorResponses.allStems()) {
                names.add(ErrorResponses.statusClassName(stem, suffix));
            }
            names.add(prefix + suffix);
            names.add("OAuth2Server" + suffix);
            names.add("OAuth2Token" + suffix);
        }
        names.add("NotImplementedStatusException");
        // The client core classes: dart and swift write a file for each, so a model of the same
        // name would share the file name and the library's exported name.
        names.add("ApiClient");
        names.add("Configuration");
        // The pagination helpers: dart writes a Page and a Paginator file of its own.
        names.add("Page");
        names.add("Paginator");
        names.add(Objects.toString(additionalProperties.get("clientClassName"), "Client"));
        return names;
    }

    // =========================================================================
    // Gap 4 — toVarName reserved-word hook
    // =========================================================================

    /**
     * Returns {@code true} when the given (cased, sanitized)
     * variable name should be escaped with {@link #escapeReservedWord}.
     * The default delegates to {@link #isReservedWord}. Override
     * in Go and Node to return {@code false} so PascalCase fields
     * and identity-cased names are never escaped.
     *
     * @param name the cased, sanitized variable name
     * @return whether to apply reserved-word escaping
     */
    protected boolean shouldEscapeReservedVarName(String name) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && (!descriptor.escapes(ModelDescriptor.CasingKind.FIELD)
                || descriptor.unreservedFields().contains(name))) {
            return false;
        }
        if (descriptor != null && descriptor.declaresReserved(ModelDescriptor.CasingKind.FIELD)) {
            return descriptor.reserved(ModelDescriptor.CasingKind.FIELD).contains(name);
        }
        return isReservedWord(name) || inheritedMemberNames().contains(name);
    }

    /**
     * Returns the members a generated model inherits from its language's base type (pydantic's
     * {@code BaseModel}, Dry::Struct, and the like), plus any name the generated class body uses
     * as a type. A property with one of these names would shadow the member and break the
     * generated code, so {@link #toVarName} escapes it like a reserved word. The wire name is
     * kept by the property's own mapping, so the escape changes no bytes on the wire. Empty by
     * default.
     *
     * @return the member names a property must not take verbatim
     */
    protected Set<String> inheritedMemberNames() {
        return modelDescriptor() == null ? Set.of() : modelDescriptor().inheritedMembers();
    }

    /** The suffix a property takes when its name equals the name of the model that holds it (#308). */
    static final String MEMBER_CLASH_SUFFIX = "Value";

    /**
     * Whether a property may carry the name of the model that holds it. A language that forbids a
     * member named like its enclosing type returns {@code false}: C# (CS0542), Swift (a reference to
     * the type inside its own body resolves to the member) and Dart (the analyzer's
     * MEMBER_WITH_CLASS_NAME). For those, {@link #fromProperty} renames such a property with
     * {@link #MEMBER_CLASH_SUFFIX}, so {@code AccessToken} in the model {@code AccessToken} becomes
     * {@code AccessTokenValue}. The wire name is the property's {@code baseName} and does not change.
     *
     * @return {@code true} when a property may share the name of its model, the default
     */
    protected boolean memberMayShareTypeName() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor == null || descriptor.memberMayShareTypeName();
    }

    /**
     * Renames a property whose language name equals the class name of the model being built, when
     * {@link #memberMayShareTypeName()} is {@code false}. Every copy of the property (the {@code vars},
     * {@code allVars}, {@code requiredVars} and {@code optionalVars} lists) is built from this object,
     * so the rename reaches all of them.
     *
     * @param property the property just built for the model
     */
    private void renameMemberNamedLikeItsType(final CodegenProperty property) {
        if (memberMayShareTypeName() || currentModel.isEmpty() || !currentModel.equals(property.name)) {
            return;
        }
        property.name = property.name + MEMBER_CLASH_SUFFIX;
        property.nameInCamelCase = withClashSuffix(property.nameInCamelCase);
        property.nameInPascalCase = withClashSuffix(property.nameInPascalCase);
    }

    @Nullable
    private static String withClashSuffix(@Nullable final String cased) {
        return cased == null ? null : cased + MEMBER_CLASH_SUFFIX;
    }

    // =========================================================================
    // Gap 6 — toEnumValue escaping declarations
    // =========================================================================

    /**
     * Returns an ordered list of regex-replacement pairs used to escape
     * special characters in string enum values before quoting. Each entry is a
     * two-element array: {@code [pattern, replacement]} used with
     * {@link String#replaceAll}. Default is an empty list (no-op).
     *
     * <p>C# declares four rules: escape {@code \n}, {@code \t}, {@code \r},
     * and unescaped {@code "} so they survive inside a C# string literal.
     *
     * @return ordered list of {@code [pattern, replacement]} pairs
     */
    protected List<String[]> getEnumStringEscapes() {
        return List.of();
    }

    /**
     * Returns whether {@link #escapeEnumStringValue} rewrites CR, LF and TAB
     * as {@code \r}, {@code \n}, {@code \t}. Defaults to {@code true}. Ruby
     * and PHP return {@code false}: their single-quoted literals interpret
     * only {@code \\} and the quote, so {@code \n} would be a literal
     * backslash-n while a raw newline is legal.
     *
     * @return whether control characters are escaped in enum literals
     */
    protected boolean escapesEnumControlCharacters() {
        return true;
    }

    /**
     * Escapes control characters and special sequences in a string enum value
     * before quoting. Applies each pair from {@link #getEnumStringEscapes()} in
     * order via {@link String#replaceAll}. Default is a no-op when no escapes
     * are declared.
     *
     * @param value the raw enum value string
     * @return the escaped value
     */
    protected String escapeEnumStringValue(String value) {
        // (1) the backslash first, so no later escape is doubled; (2) the
        // quote character is escaped by quoteEnumValue; (3) control
        // characters, except where the literal form keeps them raw; (4) the
        // language's own rules (interpolation sigils) from the table.
        value = value.replace("\\", "\\\\");
        if (escapesEnumControlCharacters()) {
            value = value.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t");
        }
        for (final String[] escape : getEnumStringEscapes()) {
            value = value.replaceAll(escape[0], escape[1]);
        }
        return value;
    }

    /**
     * Returns the escapes a language needs in a string literal that uses its
     * <em>other</em> quote character (the one {@link #getQuoteChar()} does not
     * return), as {@code [pattern, replacement]} pairs applied after
     * {@link #escapeEnumStringValue}. Ruby's double-quoted and PHP's
     * double-quoted literals interpolate, so they neutralise their sigils here;
     * the default-quote table is not applied to the other quote. Defaults to none.
     *
     * @return ordered list of {@code [pattern, replacement]} pairs
     */
    protected List<String[]> getAlternateQuoteEscapes() {
        return List.of();
    }

    /**
     * Escapes the text for the inside of a string literal that uses the given quote
     * character, so the literal evaluates to exactly the text. Backslashes, control
     * characters and the language's sigils are escaped by
     * {@link #escapeEnumStringValue}; the quote character is escaped last. The body is
     * returned without the surrounding quotes. The default quote uses the language's
     * own table; the other quote also applies {@link #getAlternateQuoteEscapes()}.
     *
     * @param text the unescaped text
     * @param quote the quote character the literal is written with
     * @return the escaped literal body
     */
    protected final String stringLiteralBody(String text, char quote) {
        String body = escapeEnumStringValue(text);
        if (quote != getQuoteChar()) {
            for (final String[] escape : getAlternateQuoteEscapes()) {
                body = body.replaceAll(escape[0], escape[1]);
            }
        }
        return escapeQuoteChar(body, quote);
    }

    /**
     * Escapes the text for the inside of a string literal written with the language's
     * default quote character. See {@link #stringLiteralBody(String, char)}.
     *
     * @param text the unescaped text
     * @return the escaped literal body, without quotes
     */
    protected final String stringLiteralBody(String text) {
        return stringLiteralBody(text, getQuoteChar());
    }

    /** Backslash-escapes every occurrence of the quote character in an already escaped body. */
    private static String escapeQuoteChar(String body, char quote) {
        return body.replace(String.valueOf(quote), "\\" + quote);
    }

    // =========================================================================
    // Gap 10 — postProcessModels sort flag
    // =========================================================================

    /**
     * Returns {@code true} if model vars should be sorted so that
     * properties without a default come first. Required by
     * Elixir's {@code defstruct} positional-argument ordering.
     * Default is {@code false}.
     */
    protected boolean sortVarsByDefaultValue() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.fieldOrder() != ModelDescriptor.FieldOrder.DECLARED;
    }

    // =========================================================================
    // Gap 11 — postProcessModels primitive-enum / oneOf-anyOf flags
    // =========================================================================

    /**
     * Returns {@code true} if enum flags should be cleared for
     * primitive-typed properties after model processing. Dart cannot
     * represent inline enums on primitives. Default is {@code false}.
     */
    protected boolean clearsEnumOnPrimitives() {
        return false;
    }

    /**
     * Clears the {@code isEnum} flag on a property whose data type
     * is a language primitive or mapped type. Called when
     * {@link #clearsEnumOnPrimitives()} returns {@code true}.
     */
    private void clearEnumOnPrimitiveProp(CodegenProperty prop) {
        if (prop.isEnum
                && (languageSpecificPrimitives.contains(prop.dataType)
                        || typeMapping.containsValue(prop.dataType))) {
            prop.isEnum = false;
        }
    }

    /**
     * Returns {@code true} if primitive type names should be
     * removed from {@code model.oneOf} and {@code model.anyOf}
     * after model processing. Required by Dart because primitive
     * types cannot appear as oneOf/anyOf variants in generated
     * code. Default is {@code false}.
     */
    protected boolean filtersOneOfAnyOfPrimitives() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && !descriptor.primitiveUnionMembers();
    }

    /**
     * Filters a set of type names, keeping only those that are
     * not language primitives, not mapped types, and not
     * collection wrappers ({@code List<}, {@code Map<}, {@code Set<}).
     */
    private Set<String> filterNonPrimitiveTypeNames(Set<String> typeNames) {
        final Set<String> result = new LinkedHashSet<>();
        for (final String typeName : typeNames) {
            // A model the SDK declares keeps its name even when a mapping uses that name (a model File beside a
            // mapped File type): the mapping is for the spec's own types, not for the model.
            if (!languageSpecificPrimitives.contains(typeName)
                    && (!typeMapping.containsValue(typeName) || allSdkOwnTypeNames().contains(typeName))
                    && !typeName.startsWith("List<")
                    && !typeName.startsWith("Map<")
                    && !typeName.startsWith("Set<")) {
                result.add(typeName);
            }
        }
        return result;
    }

    // =========================================================================
    // Gap 12 — Model import context key
    // =========================================================================

    /**
     * Keeps the import context list of one model as the language needs it. The default keeps every
     * import; a language overrides it to drop an import its file never uses.
     *
     * @param model the model whose imports these are
     * @param imports the imports the model names, in order
     * @return the imports the model's file keeps
     */
    protected List<Map<String, String>> filterModelImports(
            final CodegenModel model, final List<Map<String, String>> imports) {
        return imports;
    }

    /**
     * Returns the template context key under which to store the
     * filtered, enriched model import list. Return {@code null}
     * (the default) to skip building the list. Node returns
     * {@code "tsImports"}; Dart returns {@code "dartImports"}.
     * The base class also populates {@code "has<Key>"} (e.g.
     * {@code "hasTsImports"}).
     */
    @Nullable
    protected String getModelImportContextKey() {
        return null;
    }

    // =========================================================================
    // Gap 13 — Type decorator flag
    // =========================================================================

    /**
     * Returns {@code true} if this generator should evaluate type-decorator
     * requirements on model properties. Default is {@code false}. Node/TypeScript
     * returns {@code true} because it emits {@code @Type()} decorators on complex
     * properties to guide the runtime deserializer.
     *
     * @return whether type-decorator analysis is active for this language
     */
    protected boolean shouldApplyTypeDecorators() {
        return false;
    }

    /**
     * Returns {@code true} if the given property requires a runtime type
     * decorator for correct deserialization. Only called when
     * {@link #shouldApplyTypeDecorators()} returns {@code true}. The base
     * implementation covers the TypeScript/Node case: non-primitive, non-array
     * complex object types, or arrays whose item type is such a complex type.
     *
     * @param prop the property to test
     * @return whether the property needs a type decorator
     */
    protected boolean needsTypeDecorator(CodegenProperty prop) {
        if (!shouldApplyTypeDecorators()) {
            return false;
        }
        if (prop.isDate || prop.isDateTime) {
            return true;
        }
        if (!prop.isPrimitiveType
                && !prop.isArray
                && prop.complexType != null
                && !prop.isEnum
                && !isEnumModel(prop.complexType)
                && !prop.isFreeFormObject) {
            return true;
        }
        if (prop.isArray
                && prop.items != null
                && (prop.items.isDate || prop.items.isDateTime)) {
            return true;
        }
        return prop.isArray
                && prop.items != null
                && !prop.items.isPrimitiveType
                && prop.items.complexType != null
                && !prop.items.isEnum
                && !isEnumModel(prop.items.complexType)
                && !prop.items.isFreeFormObject;
    }

    // =========================================================================
    // Gap 14 — Unified model context flags
    // =========================================================================

    /**
     * Returns a map whose keys describe a condition and whose values are the
     * template context flag to set when that condition is true. Two key forms
     * are supported:
     *
     * <ul>
     *   <li>{@code "type:<substr>"} — set the flag if any model property's
     *       {@code dataType} contains {@code <substr>}. Example: Go uses
     *       {@code "type:time.Time"} → {@code "hasTimeImport"}.</li>
     *   <li>{@code "oneOfAnyOf"} — set the flag if the model's {@code oneOf}
     *       or {@code anyOf} list is non-empty. Example: Go uses
     *       {@code "oneOfAnyOf"} → {@code "hasFmtImport"}.</li>
     *   <li>{@code "hasOptionalDefault"} — set the flag if any optional
     *       (non-required) property declares a schema default. Example: Go
     *       uses it to guard the "pre-seed optional defaults" comment.</li>
     * </ul>
     *
     * Default is an empty map (no flags set).
     */
    protected Map<String, String> getModelContextFlags() {
        return Map.of();
    }

    // =========================================================================
    // Gap 15 — Model property import declarations
    // =========================================================================

    /**
     * Returns a list of imports added to every non-enum model for
     * every property. Used by Java for universal Jackson
     * annotations ({@code JsonProperty}, {@code JsonInclude},
     * {@code JsonTypeName}). Default is empty.
     */
    protected List<String> getUniversalModelPropertyImports() {
        return roleImports(ModelDescriptor.ImportRole.PROPERTY);
    }

    /** The descriptor's imports of a role, or none for a language without a descriptor. */
    private List<String> roleImports(final ModelDescriptor.ImportRole role) {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor == null ? List.of() : descriptor.imports(role);
    }

    /**
     * Returns a list of imports added when a property is an enum.
     * Used by Java for {@code JsonValue} and {@code JsonCreator}.
     * Default is empty.
     */
    protected List<String> getEnumPropertyImports() {
        return roleImports(ModelDescriptor.ImportRole.ENUM_PROPERTY);
    }

    /**
     * Returns a list of imports added when a property is a
     * non-unique array. Used by Java for {@code ArrayList} and
     * {@code Arrays}. Default is empty.
     */
    protected List<String> getArrayPropertyImports() {
        return roleImports(ModelDescriptor.ImportRole.LIST_PROPERTY);
    }

    /**
     * Returns a list of imports added when a property is a
     * unique-item array (set). Used by Java for
     * {@code LinkedHashSet}. Default is empty.
     */
    protected List<String> getUniqueArrayPropertyImports() {
        return roleImports(ModelDescriptor.ImportRole.SET_PROPERTY);
    }

    /**
     * Returns a list of imports added when a property is a map.
     * Used by Java for {@code HashMap}. Default is empty.
     */
    protected List<String> getMapPropertyImports() {
        return roleImports(ModelDescriptor.ImportRole.MAP_PROPERTY);
    }

    // =========================================================================
    // Gap 16 — Example value sanitization flag
    // =========================================================================

    /**
     * Returns {@code true} if property example values should be
     * sanitized to valid language syntax. Python needs this to
     * strip Java null literals and byte-array strings, and to
     * quote bare strings. Default is {@code false}.
     */
    protected boolean sanitizesExampleValues() {
        return false;
    }

    /**
     * Sanitizes a property's example value for languages that
     * cannot render Java-style example strings. Strips Java null
     * literals and byte-array toString artefacts; wraps bare
     * strings in single quotes with proper escaping.
     */
    private static void sanitizePropertyExampleValue(CodegenProperty property) {
        if (property.example == null) {
            return;
        }
        if ("null".equals(property.example) || property.example.startsWith("[B@")) {
            property.example = null;
        } else if (property.isString
                && !property.example.startsWith("'")
                && !property.example.startsWith("\"")) {
            property.example = "'" + property.example.replace("'", "\\'") + "'";
        }
    }

    // =========================================================================
    // Gap BD — Plural examples surfaced into property/parameter docstrings
    // =========================================================================

    /**
     * Builds a Mustache-friendly list of {@code {summary, description, value}}
     * maps from an OAS named-examples source. Accepts either a
     * {@code Map<String, io.swagger.v3.oas.models.examples.Example>} (the
     * native form used by parameters and media types) or a raw
     * {@code Map<String, Object>} parsed from an {@code x-examples} extension.
     */
    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> buildPluralExamplesList(Object raw) {
        if (!(raw instanceof Map)) {
            return new ArrayList<>();
        }
        final Map<String, Object> rawMap = (Map<String, Object>) raw;
        if (rawMap.isEmpty()) {
            return new ArrayList<>();
        }
        final List<Map<String, Object>> result = new ArrayList<>();
        for (final Map.Entry<String, Object> entry : rawMap.entrySet()) {
            final Object exObj = entry.getValue();
            String summary = entry.getKey();
            String description = null;
            Object value = null;
            if (exObj instanceof io.swagger.v3.oas.models.examples.Example) {
                final io.swagger.v3.oas.models.examples.Example ex =
                        (io.swagger.v3.oas.models.examples.Example) exObj;
                if (ex.getSummary() != null) {
                    summary = ex.getSummary();
                }
                description = ex.getDescription();
                value = ex.getValue();
                // D169: an example kept in another document is shown by its URL.
                if (value == null && ex.getExternalValue() != null) {
                    value = ex.getExternalValue();
                }
            } else if (exObj instanceof Map) {
                final Map<String, Object> ex = (Map<String, Object>) exObj;
                if (ex.get("summary") != null) {
                    summary = String.valueOf(ex.get("summary"));
                }
                if (ex.get("description") != null) {
                    description = String.valueOf(ex.get("description"));
                }
                value = ex.get("value") != null ? ex.get("value") : ex.get("externalValue");
            } else {
                value = exObj;
            }
            final Map<String, Object> mustacheEntry = new HashMap<>();
            mustacheEntry.put("summary", summary == null ? "" : summary);
            mustacheEntry.put("description", description == null ? "" : description);
            mustacheEntry.put("value", renderExampleValue(value));
            result.add(mustacheEntry);
        }
        return result;
    }

    /**
     * Renders an OAS example value as a single-line string. Primitives are
     * stringified directly; complex values are serialized as compact JSON so
     * they remain readable inside a docstring.
     */
    private static String renderExampleValue(@Nullable Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof CharSequence
                || value instanceof Number
                || value instanceof Boolean) {
            return value.toString();
        }
        try {
            return io.swagger.v3.core.util.Json.mapper().writeValueAsString(value);
        } catch (Exception e) {
            return value.toString();
        }
    }

    /**
     * Captures any OAS plural {@code examples} declared on a property's
     * schema (OAS 3.1 schema-level {@code examples} list, or the
     * {@code x-examples} extension that callers may use on OAS 3.0 schemas)
     * and stores a Mustache-friendly list under
     * {@code property.vendorExtensions["pluralExamples"]}. Templates read
     * the list via {@code {{#vendorExtensions.pluralExamples}}}.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    protected static void capturePropertyPluralExamples(
            CodegenProperty property, Schema schema) {
        if (property == null || schema == null) {
            return;
        }
        List<Map<String, Object>> examples = Collections.emptyList();
        if (schema.getExtensions() != null
                && schema.getExtensions().containsKey("x-examples")) {
            examples = buildPluralExamplesList(schema.getExtensions().get("x-examples"));
        }
        if (examples.isEmpty()
                && schema.getExamples() != null
                && !schema.getExamples().isEmpty()) {
            final List<Map<String, Object>> list = new ArrayList<>();
            int idx = 1;
            for (final Object ex : (List<Object>) schema.getExamples()) {
                final Map<String, Object> entry = new HashMap<>();
                entry.put("summary", "Example " + idx++);
                entry.put("description", "");
                entry.put("value", renderExampleValue(ex));
                list.add(entry);
            }
            examples = list;
        }
        if (!examples.isEmpty()) {
            if (property.vendorExtensions == null) {
                property.vendorExtensions = new HashMap<>();
            }
            property.vendorExtensions.put("pluralExamples", examples);
        }
    }

    /**
     * Converts the OAS named {@code examples} map carried on each
     * {@link CodegenParameter} into a Mustache-friendly list under
     * {@code parameter.vendorExtensions["pluralExamples"]}. Templates read
     * the list via {@code {{#vendorExtensions.pluralExamples}}}.
     */
    protected static void capturePluralExamplesForParameters(
            List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter param : params) {
            if (param == null || param.examples == null || param.examples.isEmpty()) {
                continue;
            }
            final List<Map<String, Object>> list = buildPluralExamplesList(param.examples);
            if (list.isEmpty()) {
                continue;
            }
            if (param.vendorExtensions == null) {
                param.vendorExtensions = new HashMap<>();
            }
            param.vendorExtensions.put("pluralExamples", list);
        }
    }

    // =========================================================================
    // Decorator pass — operation / parameter / property properties
    //
    // Lifts repetitive Mustache conditionals into Java by attaching
    // first-class derived properties to vendorExtensions. Templates read them
    // via {{vendorExtensions.op.foo}}, {{vendorExtensions.param.foo}}, and
    // {{vendorExtensions.prop.foo}} — namespaced sub-maps avoid collisions
    // with spec-supplied x-extensions. Populated unconditionally so the
    // decorator pass alone is a no-op on output (templates choose whether
    // to consume the derived fields).
    // =========================================================================

    /** Namespace key under {@code op.vendorExtensions} for operation-level decorators. */
    private static final String OP_DECORATOR_NS = "op";

    /** Namespace key under {@code param.vendorExtensions} for parameter-level decorators. */
    private static final String PARAM_DECORATOR_NS = "param";

    /** Namespace key under {@code prop.vendorExtensions} for property-level decorators. */
    private static final String PROP_DECORATOR_NS = "prop";

    /**
     * Returns the decorator sub-map under {@code vendorExtensions[ns]},
     * creating both the outer {@code vendorExtensions} map and the inner
     * decorator sub-map on demand. Used by the three populate* methods to
     * keep decorator properties out of the spec-supplied vendor-extension
     * namespace.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> decoratorMap(
            Map<String, Object> vendorExtensions, String ns) {
        Object existing = vendorExtensions.get(ns);
        if (existing instanceof Map) {
            return (Map<String, Object>) existing;
        }
        final Map<String, Object> created = new HashMap<>();
        vendorExtensions.put(ns, created);
        return created;
    }

    /** Response media types that are server-sent events. */
    private static final Set<String> SSE_MEDIA_TYPES = Set.of("text/event-stream");

    /** Response media types that are JSON Lines (one kind, three spellings). */
    private static final Set<String> JSON_LINES_MEDIA_TYPES =
            Set.of("application/x-ndjson", "application/jsonl", "application/jsonlines");

    /**
     * Whether a media type is a JSON text sequence (RFC 7464): {@code application/json-seq} or
     * a structured suffix {@code +json-seq}. It streams like JSON Lines, with records instead of
     * lines.
     */
    private static boolean isJsonSeqMediaType(String mt) {
        return "application/json-seq".equals(mt) || mt.endsWith("+json-seq");
    }

    /**
     * Computes the streaming decorators of an operation from its spec signals: the 2xx
     * response media types and the request body kind. Written under non-{@code x-} names:
     * {@code streamKind} ({@code sse | jsonlines | binary | none}, the response side),
     * {@code streamRecordSeparated} (the jsonlines kind is a JSON text sequence),
     * {@code hasStreamMethod}, {@code streamOnly} (no buffered method is generated),
     * {@code streamItemType} (the item or event schema type, null for binary),
     * {@code streamEventIsText} (the event data is the raw string), {@code hasStreamRequestBody}
     * and {@code streamMethodName}.
     */
    private void populateStreamDecorators(CodegenOperation op, Map<String, Object> d) {
        String kind = "none";
        boolean hasJsonSuccess = false;
        boolean hasBinarySuccess = false;
        boolean recordSeparated = false;
        org.openapitools.codegen.CodegenProperty itemSchema = null;
        if (op.responses != null) {
            for (final org.openapitools.codegen.CodegenResponse r : op.responses) {
                if (r == null || r.code == null || !r.code.startsWith("2")
                        || r.getContent() == null) {
                    continue;
                }
                for (final Map.Entry<String, org.openapitools.codegen.CodegenMediaType> e
                        : r.getContent().entrySet()) {
                    final String mt = baseMediaType(e.getKey());
                    final org.openapitools.codegen.CodegenProperty schema =
                            e.getValue() == null ? null : e.getValue().getSchema();
                    if (SSE_MEDIA_TYPES.contains(mt)) {
                        if ("none".equals(kind) || "binary".equals(kind)) {
                            kind = "sse";
                            itemSchema = schema;
                        }
                    } else if (JSON_LINES_MEDIA_TYPES.contains(mt) || isJsonSeqMediaType(mt)) {
                        if ("none".equals(kind) || "binary".equals(kind)) {
                            kind = "jsonlines";
                            recordSeparated = isJsonSeqMediaType(mt);
                            itemSchema = schema;
                        }
                    } else if ("application/octet-stream".equals(mt)
                            || (schema != null && schema.isBinary)) {
                        hasBinarySuccess = true;
                        if ("none".equals(kind)) {
                            kind = "binary";
                        }
                    } else if (mt.contains("json")) {
                        hasJsonSuccess = true;
                    }
                }
            }
        }
        if (("sse".equals(kind) || "jsonlines".equals(kind)) && (hasJsonSuccess || hasBinarySuccess)) {
            LOGGER.warn(
                    "Operation {} mixes a streaming 2xx media type with another one; no stream"
                            + " method is generated for it.",
                    op.operationId);
            kind = "none";
            itemSchema = null;
        }
        final boolean requestBody = "binary".equals(deriveRequestBodyKind(op));
        final boolean streamOnly = "sse".equals(kind) || "jsonlines".equals(kind);
        final boolean textEvent =
                "sse".equals(kind) && (itemSchema == null || (itemSchema.isString
                        && !itemSchema.isModel && !itemSchema.isEnum));
        d.put("streamKind", kind);
        // true when the jsonlines kind is a JSON text sequence (RFC 7464): records are
        // introduced by the RS byte 0x1E and end with LF, instead of one item per line.
        d.put("streamRecordSeparated", "jsonlines".equals(kind) && recordSeparated);
        d.put("hasStreamMethod", !"none".equals(kind) || requestBody);
        d.put("streamOnly", streamOnly);
        d.put("streamItemType", streamOnly && itemSchema != null ? itemSchema.dataType : null);
        d.put("streamEventIsText", textEvent);
        d.put("hasStreamRequestBody", requestBody);
        d.put("streamMethodName", streamMethodName(op));
    }

    /** Request parameter names of a token cursor, compared without case, {@code _} and {@code -}. */
    private static final Set<String> PAGINATION_TOKEN_REQUEST = Set.of(
            "cursor", "after", "pagetoken", "nexttoken", "continuationtoken", "marker");

    /** Response property names of a next-page token, compared without case, {@code _} and {@code -}. */
    private static final Set<String> PAGINATION_TOKEN_RESPONSE = Set.of(
            "nextcursor", "nextpagetoken", "nexttoken", "nextmarker", "nextcontinuationtoken",
            "continuationtoken", "next");

    /** Tier 2: the id-cursor request parameters, compared like the token names. */
    private static final Set<String> PAGINATION_ID_REQUEST = Set.of("startingafter", "afterid", "after");

    /** Tier 2: the response properties that carry the id of the last item, the next cursor. */
    private static final Set<String> PAGINATION_ID_RESPONSE = Set.of("lastid", "nextcursor");

    /** Tier 4: the offset request parameter. */
    private static final Set<String> PAGINATION_OFFSET_REQUEST = Set.of("offset");

    /** Tier 4: the page request parameter of page-number paging. */
    private static final Set<String> PAGINATION_PAGE_REQUEST = Set.of("page");

    /** Tier 4: the limit parameter of offset paging. */
    private static final Set<String> PAGINATION_LIMIT = Set.of("limit");

    /** Tier 4: the page-size parameters of page-number paging. */
    private static final Set<String> PAGINATION_PAGE_SIZE = Set.of("perpage", "pagesize", "size", "limit");

    /** Tiers 2 and 4: the boolean response property that says whether a further page exists. */
    private static final Set<String> PAGINATION_HAS_MORE = Set.of("hasmore");

    /** Tier 5: the next-URL response property names, besides a string with format uri or uri-reference. */
    private static final Set<String> PAGINATION_NEXT_URL = Set.of("nexturl", "nexturi", "nextlink");

    /** The styles an override may name. */
    private static final Set<String> PAGINATION_STYLES = Set.of("token", "link", "offset", "page", "id", "body");

    /** The global switch of the {@code pagination} option: {@code auto} (the default) or {@code off}. */
    private boolean paginationEnabled = true;

    /** The {@code paginationOverrides} option: operation id to an explicit model, or {@code none}. */
    private Map<String, Object> paginationOverrides = Map.of();

    /** The skip reasons already logged, so the two passes over an operation log each one once. */
    private final Set<String> paginationLogged = new HashSet<>();

    /** The component models by class name, so a response that is a reference can be read. */
    private final Map<String, CodegenModel> paginationModels = new HashMap<>();

    /** Reads the {@code pagination} and {@code paginationOverrides} options. */
    @SuppressWarnings("unchecked")
    private void processPaginationOptions() {
        final Object switchValue = additionalProperties.get("pagination");
        final String mode = switchValue == null ? "auto" : switchValue.toString().trim().toLowerCase(Locale.ROOT);
        if (!mode.equals("auto") && !mode.equals("off")) {
            throw new IllegalArgumentException("pagination must be auto or off: " + switchValue);
        }
        paginationEnabled = mode.equals("auto");
        additionalProperties.put("pagination", mode);
        final Object raw = additionalProperties.get("paginationOverrides");
        if (raw == null || raw.toString().isBlank()) {
            paginationOverrides = Map.of();
            return;
        }
        try {
            final Object parsed = raw instanceof Map
                    ? raw
                    : new com.fasterxml.jackson.databind.ObjectMapper().readValue(raw.toString(), Map.class);
            paginationOverrides = new HashMap<>((Map<String, Object>) parsed);
        } catch (IOException | ClassCastException e) {
            throw new IllegalArgumentException(
                    "paginationOverrides must be a JSON object that maps an operation id to none or to"
                            + " {style, requestParam, responseProperty, itemsProperty}: " + raw, e);
        }
    }

    /** Remembers the component models so the pagination detector can read a response that is a reference. */
    private void capturePaginationModels(List<ModelMap> allModels) {
        if (allModels == null) {
            return;
        }
        for (final ModelMap m : allModels) {
            final CodegenModel model = m == null ? null : m.getModel();
            if (model != null && model.classname != null) {
                paginationModels.put(model.classname, model);
            }
        }
    }

    /** What the detector settled on for one operation: a style and the names it reads. */
    private static final class PaginationPlan {
        private final String style;
        @Nullable private final String requestParam;
        @Nullable private final String responseProperty;
        @Nullable private final String itemsProperty;
        @Nullable private final String hasMoreProperty;
        private final String source;

        PaginationPlan(String style, @Nullable String requestParam, @Nullable String responseProperty,
                @Nullable String itemsProperty, @Nullable String hasMoreProperty, String source) {
            this.style = style;
            this.requestParam = requestParam;
            this.responseProperty = responseProperty;
            this.itemsProperty = itemsProperty;
            this.hasMoreProperty = hasMoreProperty;
            this.source = source;
        }

        String style() { return style; }
        @Nullable String requestParam() { return requestParam; }
        @Nullable String responseProperty() { return responseProperty; }
        @Nullable String itemsProperty() { return itemsProperty; }
        @Nullable String hasMoreProperty() { return hasMoreProperty; }
        String source() { return source; }
    }

    /** Why an operation is not paged, thrown inside the detector and logged once by its caller. */
    private static final class NotPaged extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NotPaged(String reason) {
            super(reason, null, false, false);
        }
    }

    /**
     * Computes the pagination decorators of an operation (design 4.2, D124): {@code hasPagesMethod},
     * {@code pagesMethodName} and, when the operation is paged, {@code pagination} with {@code style}
     * ({@code token | link}), {@code isToken}, {@code isLink}, {@code source}
     * ({@code inference | hint | override}), {@code requestParam} and {@code requestParamName}
     * (the cursor query parameter, wire and language name), {@code cursorType} (its data type, which
     * the next cursor follows), {@code responseProperty}, {@code responsePropertyName} and
     * {@code responsePropertyGetter} (the next-cursor property), {@code itemsProperty},
     * {@code itemsPropertyName} and {@code itemsPropertyGetter} (the array property, absent when the
     * body is the array), {@code itemsFromBody} and {@code itemType}. The precedence is the
     * {@code paginationOverrides} option, then a vendor hint, then inference; an operation that is
     * not eligible gets no paged method and one log line that names it and says why.
     */
    private void populatePaginationDecorators(CodegenOperation op, Map<String, Object> d) {
        d.remove("pagination");
        d.put("hasPagesMethod", false);
        d.put("pagesMethodName", pagesMethodName(op));
        if (!paginationEnabled) {
            return;
        }
        final String id = op.operationId;
        final Object override = paginationOverrides.containsKey(id)
                ? paginationOverrides.get(id)
                : op.operationIdOriginal == null ? null : paginationOverrides.get(op.operationIdOriginal);
        if (override instanceof String && ((String) override).equalsIgnoreCase("none")) {
            return;
        }
        try {
            final PaginationPlan plan = planPagination(op, override);
            if (plan == null) {
                return;
            }
            final Map<String, Object> pagination = resolvePagination(op, plan);
            d.put("pagination", pagination);
            d.put("hasPagesMethod", true);
        } catch (NotPaged skipped) {
            if (paginationLogged.add(id + ": " + skipped.getMessage())) {
                LOGGER.info("Operation {} gets no paged method: {}", id, skipped.getMessage());
            }
        }
    }

    /** The plan for an operation: the override, else a vendor hint, else inference; null when no signal. */
    @SuppressWarnings("unchecked")
    @Nullable
    private PaginationPlan planPagination(CodegenOperation op, @Nullable Object override) {
        if (override != null) {
            if (!(override instanceof Map)) {
                throw new NotPaged("its override is neither none nor an object");
            }
            final Map<String, Object> o = (Map<String, Object>) override;
            final String style = String.valueOf(o.get("style")).toLowerCase(Locale.ROOT);
            if (!PAGINATION_STYLES.contains(style)) {
                throw new NotPaged("its override names the style " + o.get("style")
                        + ", and only token, link, offset, page, id and body are supported");
            }
            return new PaginationPlan(style, text(o.get("requestParam")), text(o.get("responseProperty")),
                    text(o.get("itemsProperty")), text(o.get("hasMoreProperty")), "override");
        }
        final PaginationPlan hint = paginationHint(op);
        if (hint != null) {
            return hint;
        }
        return inferPagination(op);
    }

    @Nullable
    private static String text(@Nullable Object value) {
        return value == null ? null : value.toString();
    }

    /** Strips the path prefix a vendor hint puts before a name; a nested path is not supported. */
    @Nullable
    private static String hintName(@Nullable Object value) {
        if (value == null) {
            return null;
        }
        String s = value.toString().trim();
        for (final String prefix : new String[] {"$request.query.", "$request.", "$response.body.", "$response.", "$."}) {
            if (s.startsWith(prefix)) {
                s = s.substring(prefix.length());
                break;
            }
        }
        return s.isEmpty() || s.contains(".") || s.contains("[") ? null : s;
    }

    /**
     * Reads {@code x-fern-pagination} and {@code x-speakeasy-pagination} (the cursor type only) into a
     * plan. A hint of another style is left for the tier that ships it and has no effect now.
     */
    @SuppressWarnings("unchecked")
    @Nullable
    private PaginationPlan paginationHint(CodegenOperation op) {
        if (op.vendorExtensions == null) {
            return null;
        }
        final Object fern = op.vendorExtensions.get("x-fern-pagination");
        if (fern instanceof Map) {
            final Map<String, Object> f = (Map<String, Object>) fern;
            if (f.containsKey("cursor") && f.containsKey("next_cursor")) {
                final String results = hintName(f.get("results"));
                return new PaginationPlan("token", hintName(f.get("cursor")), hintName(f.get("next_cursor")),
                        results, null, "hint");
            }
            LOGGER.info("Operation {} carries an x-fern-pagination hint of a style that is not supported yet;"
                    + " it is ignored", op.operationId);
        }
        final Object speakeasy = op.vendorExtensions.get("x-speakeasy-pagination");
        if (speakeasy instanceof Map) {
            final Map<String, Object> s = (Map<String, Object>) speakeasy;
            if ("cursor".equals(s.get("type")) && s.get("outputs") instanceof Map) {
                final Map<String, Object> outputs = (Map<String, Object>) s.get("outputs");
                String request = null;
                if (s.get("inputs") instanceof List) {
                    for (final Object input : (List<Object>) s.get("inputs")) {
                        if (input instanceof Map && "cursor".equals(((Map<String, Object>) input).get("type"))) {
                            request = text(((Map<String, Object>) input).get("name"));
                        }
                    }
                }
                return new PaginationPlan("token", request, hintName(outputs.get("nextCursor")),
                        hintName(outputs.get("results")), null, "hint");
            }
            LOGGER.info("Operation {} carries an x-speakeasy-pagination hint of a style that is not supported"
                    + " yet; it is ignored", op.operationId);
        }
        return null;
    }

    private static String pagingKey(@Nullable String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
    }

    /**
     * Infers the style from names alone (design 4.2, D129): tier 1 (a token cursor), tier 2 (an id
     * cursor with a has_more flag), tier 3 (a declared {@code Link} header), tier 4 (offset and limit,
     * or page and a page size) and tier 5 (a next URL in the body). Every style that matches counts;
     * two matches make the operation ambiguous, so it is not paged. Returns null when the operation
     * shows no signal of any style; throws when it shows one that cannot be followed, so the log says why.
     */
    @Nullable
    private PaginationPlan inferPagination(CodegenOperation op) {
        final List<CodegenParameter> tokenRequest = queryNamed(op, PAGINATION_TOKEN_REQUEST);
        final List<CodegenParameter> idRequest = queryNamed(op, PAGINATION_ID_REQUEST);
        final List<CodegenParameter> offsetRequest = queryNamed(op, PAGINATION_OFFSET_REQUEST);
        final List<CodegenParameter> pageRequest = queryNamed(op, PAGINATION_PAGE_REQUEST);
        final boolean limitParam = !queryNamed(op, PAGINATION_LIMIT).isEmpty();
        final boolean pageSizeParam = !queryNamed(op, PAGINATION_PAGE_SIZE).isEmpty();
        final CodegenResponse success = successResponse(op);
        final CodegenProperty schema = jsonSchema(success);
        final List<CodegenProperty> props = schema == null || schema.isArray ? List.of() : propertiesOf(schema);
        final List<CodegenProperty> tokenResponse = namedProperties(props, PAGINATION_TOKEN_RESPONSE);
        final List<CodegenProperty> idResponse = namedProperties(props, PAGINATION_ID_RESPONSE);
        final List<CodegenProperty> hasMore = booleanNamed(props, PAGINATION_HAS_MORE);
        final List<CodegenProperty> nextUrl = nextUrlProperties(props);
        final String hasMoreName = hasMore.isEmpty() ? null : hasMore.get(0).baseName;
        final boolean link = success != null && declaresLink(success);
        final boolean noCursorRequest = tokenRequest.isEmpty() && idRequest.isEmpty()
                && offsetRequest.isEmpty() && pageRequest.isEmpty();
        final List<PaginationPlan> matches = new ArrayList<>();
        if (link) {
            matches.add(new PaginationPlan("link", null, null, null, null, "inference"));
        }
        if (!tokenRequest.isEmpty() && !tokenResponse.isEmpty()) {
            requireOne(tokenRequest, "it has more than one cursor query parameter candidate");
            requireOne(tokenResponse, "its response has more than one next-cursor property candidate");
            matches.add(new PaginationPlan("token", tokenRequest.get(0).baseName,
                    tokenResponse.get(0).baseName, null, null, "inference"));
        }
        if (!idRequest.isEmpty() && !idResponse.isEmpty() && !hasMore.isEmpty()) {
            requireOne(idRequest, "it has more than one id cursor query parameter candidate");
            requireOne(idResponse, "its response has more than one last-id property candidate");
            matches.add(new PaginationPlan("id", idRequest.get(0).baseName, idResponse.get(0).baseName,
                    null, hasMoreName, "inference"));
        }
        if (!offsetRequest.isEmpty() && limitParam) {
            requireOne(offsetRequest, "it has more than one offset query parameter candidate");
            matches.add(new PaginationPlan("offset", offsetRequest.get(0).baseName, null, null, hasMoreName,
                    "inference"));
        }
        if (!pageRequest.isEmpty() && pageSizeParam) {
            requireOne(pageRequest, "it has more than one page query parameter candidate");
            matches.add(new PaginationPlan("page", pageRequest.get(0).baseName, null, null, hasMoreName,
                    "inference"));
        }
        if (noCursorRequest && !nextUrl.isEmpty()) {
            requireOne(nextUrl, "its response has more than one next-URL property candidate");
            matches.add(new PaginationPlan("body", null, nextUrl.get(0).baseName, null, null, "inference"));
        }
        if (matches.isEmpty()) {
            if (!tokenRequest.isEmpty() || !tokenResponse.isEmpty()) {
                throw new NotPaged(tokenRequest.isEmpty()
                        ? "it returns a next-cursor property but takes no cursor query parameter"
                        : "it takes a cursor query parameter but its response has no next-cursor property");
            }
            return null;
        }
        if (matches.size() > 1) {
            final List<String> names = new ArrayList<>();
            for (final PaginationPlan match : matches) {
                names.add(match.style());
            }
            throw new NotPaged("it matches more than one style (" + String.join(", ", names) + ")");
        }
        return matches.get(0);
    }

    /** The query parameters whose names are in the set, compared without case, {@code _} and {@code -}. */
    private static List<CodegenParameter> queryNamed(CodegenOperation op, Set<String> names) {
        final List<CodegenParameter> found = new ArrayList<>();
        if (op.queryParams != null) {
            for (final CodegenParameter p : op.queryParams) {
                if (names.contains(pagingKey(p.baseName))) {
                    found.add(p);
                }
            }
        }
        return found;
    }

    /** The properties whose names are in the set, compared without case, {@code _} and {@code -}. */
    private static List<CodegenProperty> namedProperties(List<CodegenProperty> props, Set<String> names) {
        final List<CodegenProperty> found = new ArrayList<>();
        for (final CodegenProperty p : props) {
            if (names.contains(pagingKey(p.baseName))) {
                found.add(p);
            }
        }
        return found;
    }

    /** The boolean properties whose names are in the set. */
    private static List<CodegenProperty> booleanNamed(List<CodegenProperty> props, Set<String> names) {
        final List<CodegenProperty> found = new ArrayList<>();
        for (final CodegenProperty p : namedProperties(props, names)) {
            if (p.isBoolean) {
                found.add(p);
            }
        }
        return found;
    }

    /**
     * The next-URL candidates of a body (tier 5): a string named next_url, next_uri, nextlink or next_link,
     * optional or nullable only. A format-only uri property is not enough: many response models carry one
     * (a homepage, for instance), so it would page them by accident.
     */
    private static List<CodegenProperty> nextUrlProperties(List<CodegenProperty> props) {
        final List<CodegenProperty> found = new ArrayList<>();
        for (final CodegenProperty p : props) {
            final boolean named = p.isString && PAGINATION_NEXT_URL.contains(pagingKey(p.baseName));
            if (named && (!p.required || p.isNullable)) {
                found.add(p);
            }
        }
        return found;
    }

    private static void requireOne(List<?> candidates, String reason) {
        if (candidates.size() > 1) {
            throw new NotPaged(reason);
        }
    }

    /** The property of an object schema with the given name, or null. */
    @Nullable
    private CodegenProperty propertyNamed(CodegenProperty schema, @Nullable String name) {
        if (name == null) {
            return null;
        }
        for (final CodegenProperty p : propertiesOf(schema)) {
            if (p.baseName.equals(name)) {
                return p;
            }
        }
        return null;
    }

    /**
     * Checks a plan against the operation (design 4.2 rules 1 to 5) and returns the map the templates
     * read; throws {@link NotPaged} with the reason when the operation cannot be paged.
     */
    private Map<String, Object> resolvePagination(CodegenOperation op, PaginationPlan plan) {
        if (!"GET".equalsIgnoreCase(op.httpMethod)) {
            throw new NotPaged("it is not a GET operation");
        }
        if (op.servers != null && !op.servers.isEmpty()) {
            throw new NotPaged("it declares servers of its own");
        }
        if (isStreamed(op)) {
            throw new NotPaged("it is streamed");
        }
        final CodegenResponse success = successResponse(op);
        final CodegenProperty schema = jsonSchema(success);
        if (schema == null) {
            throw new NotPaged("it does not have exactly one 2xx response with a JSON body");
        }
        final String style = plan.style();
        final boolean link = style.equals("link");
        final boolean body = style.equals("body");
        final boolean integerCursor = style.equals("offset") || style.equals("page");
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("style", style);
        m.put("isToken", style.equals("token"));
        m.put("isLink", link);
        m.put("isOffset", style.equals("offset"));
        m.put("isPage", style.equals("page"));
        m.put("isId", style.equals("id"));
        m.put("isBody", body);
        m.put("isUrlPaged", link || body);
        m.put("source", plan.source());
        CodegenProperty items = null;
        if (schema.isArray) {
            if (!link) {
                throw new NotPaged("its response body is an array and a cursor or a next URL needs an object");
            }
            items = schema;
            m.put("itemsFromBody", true);
        } else {
            final List<CodegenProperty> arrays = new ArrayList<>();
            for (final CodegenProperty p : propertiesOf(schema)) {
                if (p.isArray) {
                    arrays.add(p);
                }
            }
            if (plan.itemsProperty() != null) {
                for (final CodegenProperty p : arrays) {
                    if (p.baseName.equals(plan.itemsProperty())) {
                        items = p;
                    }
                }
                if (items == null) {
                    throw new NotPaged("its response has no array property " + plan.itemsProperty());
                }
            } else if (arrays.size() == 1) {
                items = arrays.get(0);
            } else {
                throw new NotPaged(arrays.isEmpty()
                        ? "its response has no array property"
                        : "its response has more than one array property");
            }
            m.put("itemsFromBody", false);
            m.put("itemsProperty", items.baseName);
            m.put("itemsPropertyName", items.name);
            m.put("itemsPropertyGetter", items.getter);
        }
        if (items.items == null) {
            throw new NotPaged("its item list has no item type");
        }
        m.put("itemType", items.items.dataType);
        m.put("itemModel", items.items.isModel || items.items.isEnumRef ? items.items.complexType : null);
        if (link) {
            return m;
        }
        if (body) {
            final CodegenProperty next = propertyNamed(schema, plan.responseProperty());
            if (next == null) {
                throw new NotPaged("its response has no property " + plan.responseProperty());
            }
            m.put("nextUrlProperty", next.baseName);
            m.put("nextUrlPropertyName", next.name);
            m.put("nextUrlPropertyGetter", next.getter);
            m.put("nextUrlIsUri", next.isUri);
            return m;
        }
        CodegenParameter cursor = null;
        if (op.queryParams != null) {
            for (final CodegenParameter p : op.queryParams) {
                if (p.baseName.equals(plan.requestParam())) {
                    cursor = p;
                }
            }
        }
        if (cursor == null) {
            throw new NotPaged("it has no query parameter " + plan.requestParam());
        }
        if (cursor.required) {
            throw new NotPaged("its cursor parameter " + cursor.baseName + " is required");
        }
        m.put("requestParam", cursor.baseName);
        m.put("requestParamName", cursor.paramName);
        m.put("cursorType", cursor.dataType);
        if (integerCursor) {
            if (!cursor.isInteger) {
                throw new NotPaged("its " + style + " parameter " + cursor.baseName + " is not a 32-bit integer");
            }
            m.put("cursorIsString", false);
        } else {
            final CodegenProperty next = propertyNamed(schema, plan.responseProperty());
            if (next == null) {
                throw new NotPaged("its response has no property " + plan.responseProperty());
            }
            final boolean strings = cursor.isString && next.isString;
            final boolean integers = (cursor.isInteger || cursor.isLong) && (next.isInteger || next.isLong);
            if (!strings && !integers) {
                throw new NotPaged("its cursor parameter " + cursor.baseName + " and its response property "
                        + next.baseName + " are not both strings or both integers");
            }
            m.put("cursorIsString", strings);
            m.put("responseProperty", next.baseName);
            m.put("responsePropertyName", next.name);
            m.put("responsePropertyGetter", next.getter);
        }
        final CodegenProperty more = propertyNamed(schema, plan.hasMoreProperty());
        if (plan.hasMoreProperty() != null && (more == null || !more.isBoolean)) {
            throw new NotPaged("its has_more property " + plan.hasMoreProperty() + " is not a boolean");
        }
        if (style.equals("id") && more == null) {
            throw new NotPaged("it has no boolean has_more property, so its end cannot be told");
        }
        m.put("hasHasMore", more != null);
        if (more != null) {
            m.put("hasMoreProperty", more.baseName);
            m.put("hasMorePropertyName", more.name);
            m.put("hasMorePropertyGetter", more.getter);
        }
        return m;
    }

    /** The one 2xx response, or null when the operation has none or several. */
    @Nullable
    private static CodegenResponse successResponse(CodegenOperation op) {
        CodegenResponse found = null;
        if (op.responses != null) {
            for (final CodegenResponse r : op.responses) {
                if (r != null && r.code != null && r.code.startsWith("2")) {
                    if (found != null) {
                        return null;
                    }
                    found = r;
                }
            }
        }
        return found;
    }

    /** The schema of the one JSON body of a response, or null when there is none or several. */
    @Nullable
    private static CodegenProperty jsonSchema(@Nullable CodegenResponse r) {
        if (r == null || r.getContent() == null) {
            return null;
        }
        CodegenProperty found = null;
        for (final Map.Entry<String, org.openapitools.codegen.CodegenMediaType> e : r.getContent().entrySet()) {
            final String mt = baseMediaType(e.getKey());
            if (mt.equals("application/json") || mt.endsWith("+json")) {
                if (found != null || e.getValue() == null) {
                    return null;
                }
                found = e.getValue().getSchema();
            }
        }
        return found;
    }

    private static boolean declaresLink(CodegenResponse r) {
        if (r.headers != null) {
            for (final CodegenProperty h : r.headers) {
                if (h != null && "link".equalsIgnoreCase(h.baseName)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The properties of an object schema, read from the schema itself or from its component model. */
    private List<CodegenProperty> propertiesOf(CodegenProperty schema) {
        if (schema.vars != null && !schema.vars.isEmpty()) {
            return schema.vars;
        }
        final CodegenModel model = paginationModels.get(schema.complexType != null ? schema.complexType : schema.dataType);
        if (model == null) {
            return List.of();
        }
        return model.allVars != null && !model.allVars.isEmpty()
                ? model.allVars
                : model.vars == null ? List.of() : model.vars;
    }

    /** Whether the operation is streamed, so it is never paged (D123). */
    private static boolean isStreamed(CodegenOperation op) {
        if (op.responses != null) {
            for (final CodegenResponse r : op.responses) {
                if (r == null || r.getContent() == null) {
                    continue;
                }
                for (final Map.Entry<String, org.openapitools.codegen.CodegenMediaType> e : r.getContent().entrySet()) {
                    final String mt = baseMediaType(e.getKey());
                    if (SSE_MEDIA_TYPES.contains(mt) || JSON_LINES_MEDIA_TYPES.contains(mt)
                            || mt.equals("application/octet-stream")) {
                        return true;
                    }
                }
            }
        }
        return "binary".equals(deriveRequestBodyKind(op));
    }

    /** The paged method name: the method name of the operation plus the language's Pages suffix. */
    private static String pagesMethodName(CodegenOperation op) {
        final String base = op.nickname == null ? op.operationId : op.nickname;
        if (base == null || base.isEmpty()) {
            return "";
        }
        return base.contains("_") ? base + "_pages" : base + "Pages";
    }

    private static String baseMediaType(String mediaType) {
        if (mediaType == null) {
            return "";
        }
        final int semicolon = mediaType.indexOf(';');
        final String bare = semicolon < 0 ? mediaType : mediaType.substring(0, semicolon);
        return bare.trim().toLowerCase(Locale.ROOT);
    }

    /** The stream method name: the method name of the operation plus the language's Stream suffix. */
    private static String streamMethodName(CodegenOperation op) {
        final String base = op.nickname == null ? op.operationId : op.nickname;
        if (base == null || base.isEmpty()) {
            return "";
        }
        // The underscore that escapes a reserved word is not part of a derived name.
        final String stem = base.replaceAll("_+$", "");
        if (stem.contains("_")) {
            return stem + "_stream";
        }
        return stem + "Stream";
    }

    /**
     * The name a oneOf or anyOf variant carries in the typed members of its union (#299): the
     * variant's type with every non-letter and non-digit dropped and each word capitalised, so
     * {@code Reservation} stays {@code Reservation}, {@code List<string>} becomes
     * {@code ListString} and {@code [Data]} becomes {@code Data}. A language overrides this for
     * its own spelling of a composite type; the walker numbers the names that would clash.
     *
     * @param variant the variant, with its {@code dataType} set
     * @return the base name, before any numeric suffix
     */
    protected String unionVariantBaseName(final CodegenProperty variant) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.variantNaming() == ModelDescriptor.VariantNaming.TYPE_TEXT) {
            return descriptor.variantBaseName(variant.dataType == null
                    ? descriptor.scalarText(TypeNode.ScalarKind.ANY) : variant.dataType);
        }
        final String type = variant.dataType == null ? "" : variant.dataType;
        final StringBuilder name = new StringBuilder();
        boolean startOfWord = true;
        for (int i = 0; i < type.length(); i++) {
            final char c = type.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                name.append(startOfWord ? Character.toUpperCase(c) : c);
                startOfWord = false;
            } else {
                startOfWord = true;
            }
        }
        if (descriptor != null) {
            // A container variant names its kind, read from the declared text of its type, so
            // [Data] is DataList and [String: Int] StringIntMap. A type that holds a map anywhere
            // takes the map suffix, so a list of maps is a ...Map variant, as the SDKs name it.
            if (type.contains(patternPrefix(descriptor.mapPattern()))) {
                name.append(descriptor.variantMapSuffix());
            } else if (type.startsWith(patternPrefix(descriptor.listPattern()))) {
                name.append(descriptor.variantListSuffix());
            }
        }
        return name.toString();
    }

    /** The text of a container pattern before its element hole, such as {@code [} for {@code [{0}]}. */
    private static String patternPrefix(final String pattern) {
        final int hole = pattern.indexOf("{0}");
        return hole < 0 ? pattern : pattern.substring(0, hole);
    }

    /**
     * Turns a classic discriminated base (an object with a discriminator mapping, marked {@code
     * x-allof-base}) into a union of its mapped subtypes, for the languages whose structs cannot
     * be subclassed (Go, Rust, Swift). The subtypes become both the {@code oneOf} set and the
     * typed {@code composedSchemas.oneOf} variants, in mapping order, and the variants are named
     * by the shared walker, so a union template sees the same shape it gets for a real oneOf.
     *
     * @param base the model to realise; any other model is left alone
     */
    protected void realiseClassicBaseAsUnion(final CodegenModel base) {
        if (!Boolean.TRUE.equals(base.vendorExtensions.get("x-allof-base"))
                || base.discriminator == null
                || base.discriminator.getMappedModels() == null) {
            return;
        }
        final Set<String> variants = new LinkedHashSet<>();
        final List<CodegenProperty> typed = new ArrayList<>();
        for (final CodegenDiscriminator.MappedModel mapped : base.discriminator.getMappedModels()) {
            if (variants.add(mapped.getModelName())) {
                final CodegenProperty variant = new CodegenProperty();
                variant.dataType = mapped.getModelName();
                typed.add(variant);
            }
        }
        base.oneOf = variants;
        base.setComposedSchemas(
                new org.openapitools.codegen.CodegenComposedSchemas(List.of(), typed, List.of(), null));
        nameUnionVariants(base);
    }

    /**
     * Names the variants of one composed model (#299). Every oneOf variant and then every anyOf
     * variant gets {@code variantName} in its {@code vendorExtensions}; two variants that would
     * share a name get a numeric suffix from 2, in declaration order ({@code String}, {@code
     * String2}). Each variant also gets {@code isFreeFormVariant} (see {@link #isFreeFormVariant}).
     *
     * @param model the model whose composed variants to name; a model without a union is left alone
     */
    protected void nameUnionVariants(@Nullable final CodegenModel model) {
        nameUnionVariants(model, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
    }

    /**
     * Names the variants of one composed model as {@link #nameUnionVariants(CodegenModel)} does. The
     * generator caches the property of a referenced schema and hands the same instance to every union
     * that names it, so a variant instance that an earlier model of the run already holds is replaced
     * by a copy before it is named; otherwise the union named last renames the variants of all the
     * others (two variants of one union both end up as {@code ofString}).
     *
     * @param model the model whose composed variants to name
     * @param seen the variant instances that the models named so far hold
     */
    private void nameUnionVariants(@Nullable final CodegenModel model, final Set<CodegenProperty> seen) {
        if (model == null || model.getComposedSchemas() == null) {
            return;
        }
        final org.openapitools.codegen.CodegenComposedSchemas composed = model.getComposedSchemas();
        final List<CodegenProperty> oneOf = ownedVariants(composed.getOneOf(), seen);
        final List<CodegenProperty> anyOf = ownedVariants(composed.getAnyOf(), seen);
        if (oneOf != composed.getOneOf() || anyOf != composed.getAnyOf()) {
            model.setComposedSchemas(new org.openapitools.codegen.CodegenComposedSchemas(
                    composed.getAllOf(), oneOf, anyOf, composed.getNot()));
        }
        final List<CodegenProperty> variants = new ArrayList<>();
        if (oneOf != null) {
            variants.addAll(oneOf);
        }
        if (anyOf != null) {
            variants.addAll(anyOf);
        }
        final List<String> names = variantNames(variants);
        for (int i = 0; i < variants.size(); i++) {
            variants.get(i).vendorExtensions.put("variantName", names.get(i));
            variants.get(i).vendorExtensions.put("isFreeFormVariant", isFreeFormUnionVariant(variants.get(i)));
            final ModelDescriptor descriptor = modelDescriptor();
            if (descriptor != null) {
                final String type = variants.get(i).dataType == null
                        ? descriptor.scalarText(TypeNode.ScalarKind.ANY) : variants.get(i).dataType;
                variants.get(i).vendorExtensions.put("isPlainVariant", descriptor.isPlainVariantType(type));
                variants.get(i).vendorExtensions.put("isObjectVariant", descriptor.isAnyVariantType(type));
            }
        }
    }

    /** The list itself when no variant was seen before, else a list in which each seen variant is a copy. */
    @Nullable
    private static List<CodegenProperty> ownedVariants(
            @Nullable final List<CodegenProperty> variants, final Set<CodegenProperty> seen) {
        if (variants == null) {
            return null;
        }
        List<CodegenProperty> owned = null;
        for (int i = 0; i < variants.size(); i++) {
            final CodegenProperty variant = variants.get(i);
            if (seen.add(variant)) {
                continue;
            }
            if (owned == null) {
                owned = new ArrayList<>(variants);
            }
            final CodegenProperty copy = variant.clone();
            copy.vendorExtensions = new java.util.LinkedHashMap<>(variant.vendorExtensions);
            seen.add(copy);
            owned.set(i, copy);
        }
        return owned == null ? variants : owned;
    }

    /**
     * Writes the members of a union's name sets ({@code oneOf}, {@code anyOf}) as the model names
     * they are generated under (RC-2). A member that names a component by its raw key
     * ({@code ImageRefParam-2}) is not an identifier in the target language, and the templates that
     * print the set would write the key. A member that is not a component key (a container or a
     * primitive) is kept as it is.
     *
     * @param model the model whose union name sets are rewritten
     */
    @SuppressWarnings("rawtypes")
    private void mapUnionMemberNames(@Nullable final CodegenModel model) {
        if (model == null || openAPI == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        if (model.oneOf != null) {
            model.oneOf = mapComponentKeys(model.oneOf, schemas);
        }
        if (model.anyOf != null) {
            model.anyOf = mapComponentKeys(model.anyOf, schemas);
        }
    }

    @SuppressWarnings("rawtypes")
    private Set<String> mapComponentKeys(final Set<String> names, final Map<String, Schema> schemas) {
        final Set<String> mapped = new LinkedHashSet<>();
        for (final String name : names) {
            mapped.add(schemas.containsKey(name) ? toModelName(name) : name);
        }
        return mapped;
    }

    /**
     * Whether a union variant is free-form for this language. The shared rule is
     * {@link #isFreeFormVariant}; a language adds the map spelling its own type takes for an untyped map.
     *
     * @param variant the union variant
     * @return true for a free-form variant
     */
    protected boolean isFreeFormUnionVariant(final CodegenProperty variant) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && variant.isMap && descriptor.mapPattern()
                .replace("{0}", descriptor.scalarText(TypeNode.ScalarKind.ANY)).equals(variant.dataType)) {
            // An untyped map variant has no type to decode into, so it takes the raw payload.
            return true;
        }
        return isFreeFormVariant(variant);
    }

    /**
     * Tells whether a oneOf or anyOf variant is free-form: an any-type schema, or an object with no
     * declared properties and no typed {@code additionalProperties} (so it holds whatever JSON object
     * arrives). A typed map or array is not free-form, even where the schema flags it as a free-form
     * object, because its element type is known and it decodes through that type. A free-form variant
     * has no generated type to decode into, so a template reads the raw JSON value for it, and never
     * calls a {@code fromJson}-style constructor on its type name, which the variant's type
     * ({@code Object}, {@code Any}) does not have.
     *
     * @param variant the variant, with its schema flags set
     * @return true for a free-form variant
     */
    protected static boolean isFreeFormVariant(final CodegenProperty variant) {
        return (variant.isFreeFormObject || variant.isAnyType) && !variant.isMap && !variant.isArray;
    }

    /**
     * The variant names of a union in declaration order: each base name from
     * {@link #unionVariantBaseName}, with {@code Value} for an empty one, and a numeric suffix
     * from 2 on every name that an earlier variant already holds.
     *
     * @param variants the variants, in declaration order
     * @return one name per variant
     */
    protected final List<String> variantNames(final List<CodegenProperty> variants) {
        final Set<String> taken = new HashSet<>();
        final List<String> names = new ArrayList<>();
        for (final CodegenProperty variant : variants) {
            final String base = unionVariantBaseName(variant);
            final String stem = base.isEmpty() ? "Value" : base;
            String unique = stem;
            for (int n = 2; !taken.add(unique); n++) {
                unique = stem + n;
            }
            names.add(unique);
        }
        return names;
    }

    /**
     * Exposes the status-to-variant mapping recorded by
     * {@link MultipleSuccessResponsesRule}: {@code hasMultiple2xx},
     * {@code successUnionType}, {@code successResponses} (one row per 2xx
     * status code, ascending, a {@code 2XX} range last: {@code statusCode},
     * {@code returnType}, {@code isRange}, {@code variantIndex},
     * {@code isFirst}, {@code isLast}) and {@code successVariants} (one row
     * per distinct schema: {@code returnType}, {@code statusCodes}).
     * Single-schema operations get {@code hasMultiple2xx=false} and empty lists.
     */
    private void populateSuccessResponses(CodegenOperation op, Map<String, Object> d) {
        final Object raw = op.vendorExtensions.get(MultipleSuccessResponsesRule.X_SUCCESS_RESPONSES);
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<Map<String, Object>> variants = new ArrayList<>();
        if (raw instanceof List<?>) {
            final Map<String, Map<String, Object>> byType = new java.util.LinkedHashMap<>();
            for (final Object item : (List<?>) raw) {
                final Map<?, ?> entry = (Map<?, ?>) item;
                final String status = String.valueOf(entry.get("status"));
                final String type =
                        getTypeDeclaration(new Schema<>().$ref(String.valueOf(entry.get("ref"))));
                final Map<String, Object> variant =
                        byType.computeIfAbsent(
                                type,
                                t -> {
                                    final Map<String, Object> v = new java.util.LinkedHashMap<>();
                                    v.put("returnType", t);
                                    v.put("statusCodes", new ArrayList<String>());
                                    return v;
                                });
                @SuppressWarnings("unchecked")
                final List<String> codes = (List<String>) variant.get("statusCodes");
                if (codes != null) {
                    codes.add(status);
                }
                final Map<String, Object> row = new java.util.LinkedHashMap<>();
                row.put("statusCode", status);
                row.put("returnType", type);
                row.put("isRange", status.endsWith("XX"));
                row.put("variantIndex", new ArrayList<>(byType.keySet()).indexOf(type));
                rows.add(row);
            }
            variants.addAll(byType.values());
            // The success union has one variant per distinct type, named as a union's variants
            // are (#299), so each row carries the name of its type's variant.
            final List<CodegenProperty> typed = new ArrayList<>();
            for (final Map<String, Object> variant : variants) {
                final CodegenProperty property = new CodegenProperty();
                property.dataType = (String) variant.get("returnType");
                typed.add(property);
            }
            final List<String> names = variantNames(typed);
            final Map<String, String> nameByType = new HashMap<>();
            for (int i = 0; i < variants.size(); i++) {
                variants.get(i).put("variantName", names.get(i));
                nameByType.put((String) variants.get(i).get("returnType"), names.get(i));
            }
            for (int i = 0; i < rows.size(); i++) {
                rows.get(i).put("variantName", nameByType.get((String) rows.get(i).get("returnType")));
                rows.get(i).put("isFirst", i == 0);
                rows.get(i).put("isLast", i == rows.size() - 1);
            }
        }
        d.put("hasMultiple2xx", !rows.isEmpty());
        d.put("successResponses", rows);
        d.put("successVariants", variants);
        d.put("successUnionType", rows.isEmpty() ? null : op.returnType);
    }

    /**
     * The suffix this language gives every error type: {@code Exception} by
     * default, {@code Error} where the language's convention says so.
     *
     * @return {@code Exception} or {@code Error}
     */
    protected String errorSuffix() {
        return "Exception";
    }

    /**
     * The class name of a status class in this language. A language overrides it
     * only when a stem collides with a type its standard library already has.
     *
     * @param stem a status class stem such as {@code NotFound}
     * @return the class name, such as {@code NotFoundException}
     */
    protected String statusClassName(String stem) {
        return ErrorResponses.statusClassName(stem, errorSuffix());
    }

    /**
     * The model class name of a declared error schema as it is spelled in the generated error
     * types. The default is the data type as it is; a language whose data types are qualified
     * names (php) returns the bare class name.
     *
     * @param dataType the data type of the response model
     * @return the model class name
     */
    protected String errorSchemaModelName(String dataType) {
        return dataType;
    }

    /**
     * The template of the per-schema error type, or null when the language does
     * not generate one yet. The template renders once per entry of
     * {@code errorSchemas}.
     *
     * @return a template name under the language's template folder, or null
     */
    @Nullable
    protected String errorSchemaTemplate() {
        return null;
    }

    /**
     * Where the per-schema error type of the given class is written.
     *
     * @param className the error class name, such as {@code ProjectNotFoundException}
     * @return the file path, or null when the language writes none
     */
    @Nullable
    protected String errorSchemaFilePath(String className) {
        return null;
    }

    /**
     * Adds language-specific keys, such as a file name, to one entry of {@code errorSchemas}
     * before the templates see it. The default adds nothing.
     *
     * @param schema the entry, with {@code className} among its keys
     */
    protected void decorateErrorSchema(Map<String, Object> schema) {
        // no language-specific keys by default
    }

    /** Names of the error schema classes already written, so each is written once. */
    private final java.util.Set<String> writtenErrorSchemas = new java.util.HashSet<>();

    /** Set once a document is being generated, so a bare codegen never writes files. */
    private boolean generating;

    private void writeErrorSchemaFiles(List<Map<String, Object>> schemas) {
        final String template = errorSchemaTemplate();
        if (!generating || template == null) {
            return;
        }
        for (final Map<String, Object> schema : schemas) {
            final String className = Objects.requireNonNull(Objects.requireNonNull((String) schema.get("className")));
            final String path = errorSchemaFilePath(className);
            if (path == null || !writtenErrorSchemas.add(className)) {
                continue;
            }
            writeFile(path, renderOptionsTemplate(template, new HashMap<>(schema)));
            postProcessFile(Path.of(path).toFile(), "source");
        }
    }

    /** Rows of declared error responses per operation, keyed by operation, in generation order. */
    private final Map<String, List<Map<String, Object>>> declaredErrorsByOperation =
            new java.util.LinkedHashMap<>();

    /**
     * D168: the response headers the operation's 2xx responses declare, merged in status order
     * (the first declaration of a name wins, names compared without case; Content-Type is left
     * out). Each row gives the wire name ({@code wireName}), the language's field name
     * ({@code varName}), the language's type ({@code dataType}, and {@code itemDataType} for an
     * array), the value kind ({@code kind}: string, integer, long, number or boolean, the
     * array's item kind for an array, {@code date-time} for a {@code format: date-time} string,
     * any other schema read as string), {@code isArray} and
     * {@code description}. {@code hasResponseHeaders} and {@code responseHeadersClassName}
     * ({@code <OperationId>ResponseHeaders}) go with it.
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "HTTP header and identifier names are ASCII")
    private void populateResponseHeaders(CodegenOperation op, Map<String, Object> d, String pascal) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        final Object rawDeclared =
                op.vendorExtensions == null ? null : op.vendorExtensions.get("declaredResponseHeaders");
        @SuppressWarnings("unchecked")
        final Map<String, Map<String, String>> declaredHeaders = rawDeclared instanceof Map
                ? (Map<String, Map<String, String>>) rawDeclared
                : Collections.emptyMap();
        if (op.responses != null) {
            for (final CodegenResponse response : op.responses) {
                if (response == null || !response.is2xx || response.headers == null) {
                    continue;
                }
                for (final CodegenProperty header : response.headers) {
                    if (header == null || header.baseName == null) {
                        continue;
                    }
                    final String lower = header.baseName.toLowerCase(Locale.ROOT);
                    if ("content-type".equals(lower) || !seen.add(lower)) {
                        continue;
                    }
                    final CodegenProperty value = header.isArray && header.items != null
                            ? header.items : header;
                    final String kind;
                    if (value.isBoolean) {
                        kind = "boolean";
                    } else if (value.isLong) {
                        kind = "long";
                    } else if (value.isInteger) {
                        kind = "integer";
                    } else if (value.isNumber || value.isFloat || value.isDouble) {
                        kind = "number";
                    } else if (value.isDateTime) {
                        kind = "date-time";
                    } else {
                        kind = "string";
                    }
                    final Map<String, Object> row = new HashMap<>();
                    row.put("wireName", header.baseName);
                    row.put("varName", header.name);
                    row.put("dataType", header.dataType);
                    row.put("itemDataType", header.isArray && header.items != null
                            ? header.items.dataType : header.dataType);
                    row.put("kind", kind);
                    row.put("isString", "string".equals(kind));
                    row.put("isInteger", "integer".equals(kind));
                    row.put("isLong", "long".equals(kind));
                    row.put("isNumber", "number".equals(kind));
                    row.put("isBoolean", "boolean".equals(kind));
                    row.put("isDateTime", "date-time".equals(kind));
                    row.put("isArray", header.isArray);
                    final Map<String, String> declared = declaredHeaders.get(lower);
                    String description = header.description == null ? "" : header.description;
                    if (description.isEmpty() && declared != null) {
                        description = declared.getOrDefault("description", "");
                    }
                    final String example = declared == null ? "" : declared.getOrDefault("example", "");
                    row.put("description", description);
                    row.put("hasDescription", !description.isEmpty());
                    row.put("example", example);
                    row.put("hasExample", !example.isEmpty());
                    rows.add(row);
                }
            }
        }
        d.put("responseHeaders", rows);
        d.put("hasResponseHeaders", !rows.isEmpty());
        d.put("responseHeadersClassName", pascal + "ResponseHeaders");
    }

    /**
     * Exposes the error responses an operation declares on its decorator map:
     * {@code errorResponses} (one row per distinct status, a default response
     * last: {@code status}, {@code statusClass}, {@code statusClassName},
     * {@code schemaName}, {@code schemaClassName}, {@code hasSchema},
     * {@code isDefault}, {@code isRange}, {@code isFirst}, {@code isLast}),
     * {@code hasErrorResponses} and {@code errorSchemaResponses}, the rows that
     * carry a schema. The spec-level {@code errorSchemas} list (one entry per
     * distinct schema with the status class it subclasses, plus {@code classFilename},
     * {@code schemaFilename}, {@code parentFilename} and {@code parentIsApi}) is refreshed in
     * {@code additionalProperties} every time an operation is seen.
     */
    private void populateErrorResponses(CodegenOperation op, Map<String, Object> d) {
        final List<ErrorResponses.Declared> declared = new ArrayList<>();
        if (op.responses != null) {
            for (final org.openapitools.codegen.CodegenResponse response : op.responses) {
                if (response.code == null || !ErrorResponses.isErrorStatus(response.code)) {
                    continue;
                }
                final boolean model = response.isModel && response.dataType != null;
                declared.add(
                        new ErrorResponses.Declared(
                                response.code, model ? errorSchemaModelName(response.dataType) : null));
            }
        }
        final String suffix = errorSuffix();
        final List<Map<String, Object>> rows = ErrorResponses.operationRows(declared, suffix, this::statusClassName);
        final List<Map<String, Object>> withSchema = new ArrayList<>();
        for (final Map<String, Object> row : rows) {
            if (Boolean.TRUE.equals(row.get("hasSchema"))) {
                withSchema.add(new java.util.LinkedHashMap<>(row));
            }
        }
        for (int i = 0; i < withSchema.size(); i++) {
            withSchema.get(i).put("isFirst", i == 0);
            withSchema.get(i).put("isLast", i == withSchema.size() - 1);
        }
        d.put("errorResponses", rows);
        d.put("hasErrorResponses", !rows.isEmpty());
        d.put("errorSchemaResponses", withSchema);
        d.put("hasErrorSchemaResponses", !withSchema.isEmpty());
        declaredErrorsByOperation.put(op.httpMethod + " " + op.path, rows);
        final List<Map<String, Object>> schemas =
                ErrorResponses.distinctSchemas(
                        new ArrayList<>(declaredErrorsByOperation.values()), suffix, this::statusClassName);
        for (final Map<String, Object> schema : schemas) {
            final String className = Objects.requireNonNull((String) schema.get("className"));
            final String schemaName = Objects.requireNonNull((String) schema.get("schemaName"));
            final String parentClassName = Objects.requireNonNull((String) schema.get("parentClassName"));
            schema.put("classFilename", NamingConvention.SNAKE_CASE.apply(className));
            schema.put("schemaFilename", toModelFilename(schemaName));
            schema.put("parentFilename", NamingConvention.SNAKE_CASE.apply(parentClassName));
            schema.put("parentIsApi", ErrorResponses.API.equals(schema.get("parentStem")));
            decorateErrorSchema(schema);
        }
        additionalProperties.put("errorSchemas", schemas);
        additionalProperties.put("hasErrorSchemas", !schemas.isEmpty());
        writeErrorSchemaFiles(schemas);
    }

    /**
     * Adds the import of the item model of every paged operation to the imports of the API class: the
     * item type appears in the paged method only, so no other pass has imported it. A language whose
     * templates do not use the shared {@code imports} list ignores this.
     */
    @SuppressWarnings("unchecked")
    private void putPaginationImports(Map<String, Object> objs, @Nullable List<CodegenOperation> ops) {
        final List<Map<String, String>> imports = (List<Map<String, String>>) objs.get("imports");
        if (ops == null || imports == null) {
            return;
        }
        for (final CodegenOperation op : ops) {
            final Object d = op.vendorExtensions == null ? null : op.vendorExtensions.get(OP_DECORATOR_NS);
            final Object pagination = d instanceof Map ? ((Map<?, ?>) d).get("pagination") : null;
            final Object model = pagination instanceof Map ? ((Map<?, ?>) pagination).get("itemModel") : null;
            if (model == null) {
                continue;
            }
            final String name = model.toString();
            final String path = toModelImport(name);
            if (imports.stream().noneMatch(i -> path.equals(i.get("import")))) {
                final Map<String, String> entry = new HashMap<>();
                entry.put("import", path);
                entry.put("classname", name);
                imports.add(entry);
            }
        }
    }

    /**
     * Exposes {@code errorSchemaImports} on the operations object: the distinct error schema
     * classes the operations of this API group pass to the transport, so a template imports
     * exactly the ones it uses. Runs after the operation decorators are populated.
     */
    private void putErrorSchemaImports(Map<String, Object> objs, @Nullable List<CodegenOperation> ops) {
        final java.util.Set<String> usedErrorSchemas = new java.util.LinkedHashSet<>();
        if (ops != null) {
            for (final CodegenOperation op : ops) {
                if (op.vendorExtensions == null) {
                    continue;
                }
                final Object rows =
                        decoratorMap(op.vendorExtensions, OP_DECORATOR_NS).get("errorSchemaResponses");
                if (rows instanceof List) {
                    for (final Object row : (List<?>) rows) {
                        final Object className = ((Map<?, ?>) row).get("schemaClassName");
                        if (className != null) {
                            usedErrorSchemas.add((String) className);
                        }
                    }
                }
            }
        }
        final List<Map<String, Object>> errorSchemaImports = new ArrayList<>();
        for (final String className : usedErrorSchemas) {
            errorSchemaImports.add(new HashMap<>(Map.of("className", className)));
        }
        objs.put("errorSchemaImports", errorSchemaImports);
    }

    /**
     * Populates operation-level decorator properties on
     * {@code op.vendorExtensions["op"]}. Idempotent — safe to invoke
     * multiple times per operation. Templates consume via
     * {@code {{vendorExtensions.op.<name>}}}.
     *
     * <p>Properties populated:
     * <ul>
     *   <li>{@code effectiveConsumes} — request Content-Type (first of
     *       {@code consumes} or {@code "application/json"} as a default)</li>
     *   <li>{@code effectiveProduces} — response Accept (first of
     *       {@code produces} or {@code "application/json"} as a default)</li>
     *   <li>{@code optionsClassName} — {@code Pascalcase(operationId) + "Options"}</li>
     *   <li>{@code serverClassName} — {@code Pascalcase(operationId) + "Server"}</li>
     *   <li>{@code apiClassName} — {@code Pascalcase(operationId) + "Api"}</li>
     *   <li>{@code optionsParamRequired} — true iff any options-eligible
     *       parameter is {@code required} (replaces legacy
     *       {@code vendorExtensions.hasRequiredOptions})</li>
     *   <li>{@code hasOptionsParam} — true iff the operation has any
     *       options-eligible parameter (query/header/form/cookie)</li>
     *   <li>{@code hasPerOperationServer} — true iff {@code op.servers} is
     *       non-empty</li>
     *   <li>{@code requestBodyKind} — one of {@code "none" | "json" |
     *       "form" | "multipart" | "binary" | "text" | "other"}</li>
     *   <li>{@code returnKind} — one of {@code "void" | "primitive" |
     *       "model" | "container"}</li>
     *   <li>{@code hasReturnType} — true iff {@code returnType != null}</li>
     *   <li>{@code hasQueryParams|hasHeaderParams|hasFormParams|
     *        hasCookieParams|hasPathParams|hasBodyParam} — convenience
     *        booleans equivalent to the {@code op.<list>.isEmpty()}
     *        complement</li>
     * </ul>
     */
    @SuppressWarnings("unchecked")
    protected void populateOperationDecorators(CodegenOperation op) {
        if (op == null) {
            return;
        }
        if (op.vendorExtensions == null) {
            op.vendorExtensions = new HashMap<>();
        }
        final Map<String, Object> d = decoratorMap(op.vendorExtensions, OP_DECORATOR_NS);

        // O1 / O2 — Effective Content-Type and Accept
        // D216: a media range (image/*, */*) is never sent as a Content-Type, so a
        // range declared first defaults the request to application/octet-stream.
        final String effectiveConsumes = effectiveRequestMediaType(op.consumes);
        final String effectiveProduces = effectiveMediaType(op.produces);
        d.put("effectiveConsumes", effectiveConsumes);
        d.put("effectiveProduces", effectiveProduces);
        // H3 — true when the operation declares more than one request Content-Type
        // (e.g. setPetAvatar: image/jpeg, image/png, application/json) or a media
        // range (D216). Templates use it to emit an optional request-content-type
        // selector that defaults to effectiveConsumes so existing calls are unchanged.
        d.put("hasMultipleConsumes", offersRequestContentTypeSelector(op));
        // D216: the declared ranges as lower-case prefixes ("image/" for image/*,
        // the empty string for */*); a chosen concrete type that starts with one
        // of them is accepted by the selector.
        final List<Map<String, String>> rangePrefixes = mediaRangePrefixes(op.consumes);
        d.put("hasMediaRangeConsumes", !rangePrefixes.isEmpty());
        d.put("mediaRangePrefixes", rangePrefixes);
        // A declared */* would close a block comment that lists the declared
        // types, so each type also carries a form safe inside one.
        if (op.consumes != null) {
            final List<Map<String, String>> consumes = new ArrayList<>();
            for (final Map<String, String> consume : op.consumes) {
                final Map<String, String> copy = new LinkedHashMap<>();
                if (consume != null) {
                    copy.putAll(consume);
                    final String mediaType = consume.get("mediaType");
                    if (mediaType != null) {
                        copy.put("mediaTypeDoc", blockCommentSafe(mediaType));
                    }
                }
                consumes.add(copy);
            }
            op.consumes = consumes;
        }

        // O3 / O4 / O5 — Derived class names from operationId
        final String pascal = operationTypeName(op);
        final String optionsClassName = pascal + "Options";
        final String serverClassName = pascal + "Server";
        d.put("optionsClassName", optionsClassName);
        d.put("serverClassName", serverClassName);
        d.put("apiClassName", pascal + "Api");

        // O6 — Options-param required flag (promoted from vendorExtensions.hasRequiredOptions)
        final List<CodegenParameter> optionsParams = collectOptionsParams(op);
        boolean anyRequired = false;
        for (final CodegenParameter p : optionsParams) {
            if (p.required) {
                anyRequired = true;
                break;
            }
        }
        d.put("optionsParamRequired", anyRequired);
        d.put("hasOptionsParam", !optionsParams.isEmpty());
        // F827 - an operation with no query/header/form/cookie parameter and no security has
        // no Options fields of its own. optionsCallSettingsOnly says so, and optionsMinted
        // says the generator emits an Options object for it anyway (the language opted in
        // through mintsOptionsForEveryOperation) so it has a slot for per-call settings.
        final boolean callSettingsOnly = optionsParams.isEmpty() && !op.hasAuthMethods;
        d.put("optionsCallSettingsOnly", callSettingsOnly);
        d.put("optionsMinted", callSettingsOnly && mintsOptionsForEveryOperation());
        d.put("optionsForEveryOperation", mintsOptionsForEveryOperation());

        // O7 — Per-operation server presence
        d.put("hasPerOperationServer", op.servers != null && !op.servers.isEmpty());

        // O8 — Request-body kind (none/json/form/multipart/binary/text/other)
        d.put("requestBodyKind", deriveRequestBodyKind(op));

        // Phase 1.14 — Required-but-empty body indicator. Promoted from the
        // upstream spec-level "x-is-empty-body" extension that
        // CleanEmptyRequestBodiesRule attaches to the RequestBody in Tag
        // mode. Surfacing it on the operation decorator removes the last
        // vendorExtensions.x-* reference from any template.
        d.put("requestBodyIsRequiredButEmpty", isRequestBodyRequiredButEmpty(op));

        // F1062 — per-status success variants for multi-2xx operations.
        populateSuccessResponses(op, d);

        // Streaming (#114): which stream method, if any, the operation gets.
        populateStreamDecorators(op, d);

        // Pagination (#163): which paged method, if any, the operation gets. The Options pass computes it
        // too, before its file is written; it is a pure function of the operation, so both agree.
        populatePaginationDecorators(op, d);

        // Declared error responses: the status class and schema of each non-2xx response.
        populateErrorResponses(op, d);

        // D168: the headers the success responses declare, read through a typed headers type.
        populateResponseHeaders(op, d, pascal);

        // O10 — Return kind classification
        d.put("returnKind", deriveReturnKind(op));
        d.put("hasReturnType", op.returnType != null);

        // Convenience booleans (mirrors the {{#list}}{{#-first}}…{{/-first}}{{/list}} pattern)
        d.put("hasQueryParams", op.queryParams != null && !op.queryParams.isEmpty());
        d.put("hasHeaderParams", op.headerParams != null && !op.headerParams.isEmpty());
        d.put("hasFormParams", op.formParams != null && !op.formParams.isEmpty());
        d.put("hasCookieParams", op.cookieParams != null && !op.cookieParams.isEmpty());
        d.put("hasPathParams", op.pathParams != null && !op.pathParams.isEmpty());
        d.put("hasBodyParam", op.bodyParam != null);
        // Shared HTTP method classification (F838).
        d.put("isSafeMethod", isSafeHttpMethod(op.httpMethod));
        d.put("isIdempotentMethod", isIdempotentHttpMethod(op.httpMethod));

        // Phase 1.7 — signatureArgs: ordered list of method-signature parameters
        // (path / body / options / server) so templates can iterate declaratively
        // instead of the nested {{#queryParams}}{{#-first}}…{{^queryParams}}
        // {{#headerParams}}… separator chain that previously appeared in every
        // language's api template. The auth slot intentionally stays per-template
        // since its type varies per auth method (resolved from the outer
        // {{#authMethods}} scope at render time).
        final List<Map<String, Object>> sigArgs =
                computeSignatureArgs(
                        op, true, optionsClassName, serverClassName, mintsOptionsForEveryOperation());
        final List<Map<String, Object>> sigArgsNoServer =
                computeSignatureArgs(
                        op, false, optionsClassName, serverClassName, mintsOptionsForEveryOperation());
        d.put("signatureArgs", sigArgs);
        d.put("signatureArgsNoServer", sigArgsNoServer);

        // Phase: per-operation auth folded into Options. When the options arg
        // is OPTIONAL (nullable — i.e. the Options object has no required
        // field), generate a convenience overload that omits it entirely so
        // callers can write {@code addPet(pet)} instead of
        // {@code addPet(pet, null)}. These argument lists strip the synthetic
        // options entry; the overload body delegates with {@code null} for it.
        final boolean optionsArgOptional = hasOptionsArg(sigArgs) && !anyRequired;
        d.put("optionsArgOptional", optionsArgOptional);
        d.put("signatureArgsNoOptions", stripOptions(sigArgs));
        d.put("signatureArgsNoServerNoOptions", stripOptions(sigArgsNoServer));
        // The arguments a caller must always pass: the optional ones (nullable body, optional
        // options, server) are left out. A template for a language whose interface cannot carry
        // default values uses this list to write the short form beside the full one.
        final List<Map<String, Object>> requiredArgs = new ArrayList<>();
        for (final Map<String, Object> a : sigArgs) {
            if (!Boolean.TRUE.equals(a.get("nullable"))) {
                requiredArgs.add(a);
            }
        }
        d.put("signatureArgsRequired", requiredArgs);

        // Phase 1.7+ — Stamp the resolved authenticator class name on each
        // auth method so templates can reference {{vendorExtensions.
        // authenticatorClassName}} inside {{#authMethods}} instead of
        // composing it inline from {{#lambda.pascalcase}}{{name}}…{{#isCode}}
        // AuthorizationCode{{/isCode}}…Authenticator.
        if (op.authMethods != null) {
            for (final CodegenSecurity am : op.authMethods) {
                if (am == null) {
                    continue;
                }
                if (am.vendorExtensions == null) {
                    am.vendorExtensions = new HashMap<>();
                }
                am.vendorExtensions.put("authenticatorClassName", toAuthClassName(am));
                if (am.name != null) {
                    am.vendorExtensions.put(
                            "namePascal", NamingConvention.PASCAL_CASE.apply(am.name));
                }
            }
        }

        // Propagate the op decorator reference onto every parameter so templates
        // can read {{vendorExtensions.op.optionsClassName}} from inside a
        // parameter sub-scope (e.g. {{#queryParams}}{{#-first}}…{{/-first}}
        // {{/queryParams}}). JMustache resolves vendorExtensions against the
        // innermost scope only, so without this mirror the op-level decorator
        // is invisible to parameter-scoped template blocks.
        propagateOpDecoratorToParams(op, d);
    }

    /**
     * Copies the operation-level decorator sub-map reference onto every
     * parameter's {@code vendorExtensions["op"]} key so templates inside
     * parameter scopes can read it.
     */
    private void propagateOpDecoratorToParams(
            CodegenOperation op, Map<String, Object> opDeco) {
        propagateOpDecoratorToList(op.allParams, opDeco);
        propagateOpDecoratorToList(op.queryParams, opDeco);
        propagateOpDecoratorToList(op.headerParams, opDeco);
        propagateOpDecoratorToList(op.formParams, opDeco);
        propagateOpDecoratorToList(op.cookieParams, opDeco);
        propagateOpDecoratorToList(op.pathParams, opDeco);
        propagateOpDecoratorToList(op.bodyParams, opDeco);
        if (op.bodyParam != null) {
            if (op.bodyParam.vendorExtensions == null) {
                op.bodyParam.vendorExtensions = new HashMap<>();
            }
            op.bodyParam.vendorExtensions.put(OP_DECORATOR_NS, opDeco);
        }
        // CodegenServer ships with a non-null empty vendorExtensions map by
        // default, which means jmustache stops walking the context chain at
        // the server scope when resolving {{vendorExtensions.op.foo}}. Mirror
        // the op decorator onto each server so templates inside
        // {{#servers}}…{{/servers}} can still reach it.
        if (op.servers != null) {
            for (final CodegenServer s : op.servers) {
                if (s == null) {
                    continue;
                }
                if (s.vendorExtensions == null) {
                    s.vendorExtensions = new HashMap<>();
                }
                s.vendorExtensions.put(OP_DECORATOR_NS, opDeco);
            }
        }
        // CodegenSecurity (authMethods) likewise has a non-null
        // vendorExtensions; mirror so templates inside {{#authMethods}}…
        // {{/authMethods}} can read the op decorator.
        if (op.authMethods != null) {
            for (final CodegenSecurity am : op.authMethods) {
                if (am == null) {
                    continue;
                }
                if (am.vendorExtensions == null) {
                    am.vendorExtensions = new HashMap<>();
                }
                am.vendorExtensions.put(OP_DECORATOR_NS, opDeco);
            }
        }
    }

    /** Helper for {@link #propagateOpDecoratorToParams}. */
    private void propagateOpDecoratorToList(
            List<CodegenParameter> params, Map<String, Object> opDeco) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter p : params) {
            if (p == null) {
                continue;
            }
            if (p.vendorExtensions == null) {
                p.vendorExtensions = new HashMap<>();
            }
            p.vendorExtensions.put(OP_DECORATOR_NS, opDeco);
            // Precompute the PascalCase form of paramName so templates can
            // reference {{vendorExtensions.pascalName}} instead of invoking
            // {{#lambda.pascalcase}}{{paramName}}{{/lambda.pascalcase}}
            // inline at render time. Universal — any language template that
            // needs PascalCase access (e.g. C# options.PascalProperty) can
            // consume it; cheap to compute even if unused.
            if (p.paramName != null) {
                p.vendorExtensions.put(
                        "pascalName", accessorName(NamingConvention.PASCAL_CASE.apply(p.paramName)));
            }
            // Universal precomputed strings for the most repeated inline
            // ternaries across api templates. Eliminates per-param
            // {{#required}} (required){{/required}}{{^required}} (optional)
            // {{/required}} and {{#isExplode}}true{{/isExplode}}…false… repeats.
            p.vendorExtensions.put(
                    "requiredLabel", p.required ? " (required)" : " (optional)");
            final String requiredLabelWithDefault;
            if (p.required) {
                requiredLabelWithDefault = " (required)";
            } else if (!p.isContainer && p.defaultValue != null && !p.defaultValue.isEmpty()) {
                requiredLabelWithDefault =
                        " (optional, default to " + p.defaultValue + ")";
            } else {
                requiredLabelWithDefault = " (optional)";
            }
            p.vendorExtensions.put("requiredLabelWithDefault", requiredLabelWithDefault);
            p.vendorExtensions.put("isExplodeStr", p.isExplode ? "true" : "false");
            p.vendorExtensions.put("isExplodeStrCap", p.isExplode ? "True" : "False");
        }
    }

    /**
     * Captures the OAS {@code allowReserved} flag off the raw parameter.
     *
     * <p>{@link CodegenParameter} has no native field for {@code allowReserved},
     * so the value is stashed on the flat {@code vendorExtensions} map here (the
     * only per-object channel) and surfaced onto the {@code param} decorator by
     * {@link #populateParameterDecorators}. This is a generator-computed
     * extension, not a spec-sourced {@code x-*}; see "Template and generated-prose rules" in
     * the root AGENTS.md.
     */
    @Override
    public CodegenParameter fromParameter(Parameter parameter, Set<String> imports) {
        final CodegenParameter cp = super.fromParameter(parameter, imports);
        final Parameter resolved = parameter == null
                ? null
                : org.openapitools.codegen.utils.ModelUtils.getReferencedParameter(openAPI, parameter);
        // D169: a parameter's single `example` (with no `examples`) is shown like a named one.
        if (resolved != null && resolved.getExample() != null
                && (resolved.getExamples() == null || resolved.getExamples().isEmpty())) {
            if (cp.vendorExtensions == null) {
                cp.vendorExtensions = new HashMap<>();
            }
            final Map<String, Object> entry = new HashMap<>();
            entry.put("summary", "Example");
            entry.put("description", "");
            entry.put("value", renderExampleValue(resolved.getExample()));
            cp.vendorExtensions.put("pluralExamples", new ArrayList<>(List.of(entry)));
        }
        if (resolved != null && Boolean.TRUE.equals(resolved.getAllowReserved())) {
            if (cp.vendorExtensions == null) {
                cp.vendorExtensions = new HashMap<>();
            }
            cp.vendorExtensions.put("allowReserved", true);
        }
        // D163: OpenAPI 3.2 `style: cookie`, carried by the 3.2 loader because the parser's
        // style enum has no such value.
        if (cp.isCookieParam && resolved != null && resolved.getExtensions() != null
                && OpenApi32ParserExtension.COOKIE_STYLE.equals(
                        resolved.getExtensions().get(OpenApi32ParserExtension.PARAMETER_STYLE))) {
            cp.style = OpenApi32ParserExtension.COOKIE_STYLE;
            if (cp.vendorExtensions == null) {
                cp.vendorExtensions = new HashMap<>();
            }
            cp.vendorExtensions.put("cookieStyle", true);
            cp.vendorExtensions.remove(OpenApi32ParserExtension.PARAMETER_STYLE);
        }
        return cp;
    }

    /**
     * Marks each form field whose Encoding Object declares {@code allowReserved: true} (D164), so
     * the form encoder keeps the reserved characters of that field literal. Only an
     * {@code application/x-www-form-urlencoded} body is affected: the specification gives
     * {@code allowReserved} no effect in a multipart body.
     */
    @Override
    public List<CodegenParameter> fromRequestBodyToFormParameters(
            io.swagger.v3.oas.models.parameters.RequestBody body, Set<String> imports) {
        final List<CodegenParameter> params = super.fromRequestBodyToFormParameters(body, imports);
        final io.swagger.v3.oas.models.parameters.RequestBody resolved =
                org.openapitools.codegen.utils.ModelUtils.getReferencedRequestBody(openAPI, body);
        if (resolved == null || resolved.getContent() == null) {
            return params;
        }
        applyMultipartEncoding(resolved, params);
        final io.swagger.v3.oas.models.media.MediaType form =
                resolved.getContent().get("application/x-www-form-urlencoded");
        if (form == null || form.getEncoding() == null) {
            return params;
        }
        final boolean alsoMultipart = multipartMediaType(resolved) != null;
        for (final CodegenParameter param : params) {
            final io.swagger.v3.oas.models.media.Encoding encoding =
                    form.getEncoding().get(param.baseName);
            if (encoding == null) {
                continue;
            }
            if (param.vendorExtensions == null) {
                param.vendorExtensions = new HashMap<>();
            }
            if (Boolean.TRUE.equals(encoding.getAllowReserved())) {
                param.vendorExtensions.put("allowReserved", true);
            }
            // D165: style and explode of the Encoding Object write the field with the query
            // rules. deepObject is not applied (the field keeps the default form style), and a
            // body that may also be sent as multipart keeps the plain value, which the
            // multipart encoder needs. The parser fills a missing style with form, which with
            // no explode is the default form encoding, so only a different style or an
            // explicit explode changes the field.
            final boolean styled = encoding.getExplode() != null
                    || (encoding.getStyle() != null
                            && encoding.getStyle() != io.swagger.v3.oas.models.media.Encoding.StyleEnum.FORM);
            if (styled && !alsoMultipart) {
                final String style =
                        encoding.getStyle() == null ? "form" : encoding.getStyle().toString();
                if (!"deepObject".equals(style)) {
                    param.style = style;
                    param.isExplode = encoding.getExplode() != null
                            ? encoding.getExplode()
                            : "form".equals(style);
                    param.vendorExtensions.put("formStyled", true);
                }
            }
        }
        return params;
    }

    /** The first {@code multipart/*} media type of a request body, or null. */
    @Nullable
    private static io.swagger.v3.oas.models.media.MediaType multipartMediaType(
            io.swagger.v3.oas.models.parameters.RequestBody body) {
        if (body.getContent() == null) {
            return null;
        }
        for (final Map.Entry<String, io.swagger.v3.oas.models.media.MediaType> entry
                : body.getContent().entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).startsWith("multipart/")) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * D166: the Encoding Object of a multipart part. A single concrete {@code contentType}
     * (no list, no wildcard) becomes the part's Content-Type ({@code partContentType}), and
     * each declared part header with a value the document fixes (its schema's
     * {@code default}, {@code const} or single {@code enum} value) is sent with that value
     * ({@code partHeaders}). Content-Type and Content-Disposition in {@code headers} are
     * ignored (the specification describes them elsewhere), and a header without a fixed
     * value, or with a name or value that cannot be written as a header, is not sent.
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "HTTP header and identifier names are ASCII")
    private void applyMultipartEncoding(
            io.swagger.v3.oas.models.parameters.RequestBody body, List<CodegenParameter> params) {
        final io.swagger.v3.oas.models.media.MediaType multipart = multipartMediaType(body);
        if (multipart == null || multipart.getEncoding() == null) {
            return;
        }
        for (final CodegenParameter param : params) {
            final io.swagger.v3.oas.models.media.Encoding encoding =
                    multipart.getEncoding().get(param.baseName);
            if (encoding == null) {
                continue;
            }
            String contentType = null;
            if (encoding.getContentType() != null) {
                final String declared = encoding.getContentType().trim();
                if (!declared.isEmpty() && !declared.contains(",") && !declared.contains("*")
                        && isHeaderValue(declared)) {
                    contentType = declared;
                }
            }
            final List<Map<String, Object>> headers = new ArrayList<>();
            if (encoding.getHeaders() != null) {
                for (final Map.Entry<String, io.swagger.v3.oas.models.headers.Header> entry
                        : encoding.getHeaders().entrySet()) {
                    final String name = entry.getKey();
                    if ("content-type".equalsIgnoreCase(name)
                            || "content-disposition".equalsIgnoreCase(name)
                            || !name.matches("[!#$%&'*+.^_`|~0-9A-Za-z-]+")) {
                        continue;
                    }
                    final String value = fixedHeaderValue(entry.getValue());
                    if (value == null || !isHeaderValue(value)) {
                        continue;
                    }
                    final Map<String, Object> header = new LinkedHashMap<>();
                    header.put("name", name);
                    header.put("value", value);
                    headers.add(header);
                }
            }
            if (contentType == null && headers.isEmpty()) {
                continue;
            }
            if (param.vendorExtensions == null) {
                param.vendorExtensions = new HashMap<>();
            }
            param.vendorExtensions.put("partEncoded", true);
            if (contentType != null) {
                param.vendorExtensions.put("partContentType", contentType);
            }
            param.vendorExtensions.put("partHeaders", headers);
        }
    }

    /** The value a header's schema fixes: its default, const or single enum value. */
    @Nullable
    @SuppressWarnings("rawtypes")
    private String fixedHeaderValue(io.swagger.v3.oas.models.headers.Header header) {
        io.swagger.v3.oas.models.headers.Header resolved = header;
        if (header.get$ref() != null) {
            resolved = org.openapitools.codegen.utils.ModelUtils.getReferencedHeader(openAPI, header);
        }
        if (resolved == null || resolved.getSchema() == null) {
            return null;
        }
        final Schema schema = org.openapitools.codegen.utils.ModelUtils.getReferencedSchema(
                openAPI, resolved.getSchema());
        if (schema == null) {
            return null;
        }
        Object value = schema.getDefault();
        if (value == null) {
            value = schema.getConst();
        }
        if (value == null && schema.getEnum() != null && schema.getEnum().size() == 1) {
            value = schema.getEnum().get(0);
        }
        if (value == null || value instanceof Map || value instanceof List) {
            return null;
        }
        return String.valueOf(value);
    }

    /**
     * Whether a string can be written as a header value and as a string literal of every SDK:
     * visible ASCII, space and tab, without a quote, backslash, dollar, hash, backtick or brace
     * (which start an escape or an interpolation in one of the twelve languages).
     */
    private static boolean isHeaderValue(String value) {
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            if (c != '\t' && (c < 0x20 || c > 0x7e)) {
                return false;
            }
            if ("\"'\\$#`{}".indexOf(c) >= 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Decides for each required-argument candidate whether it takes an empty-text guard: only one
     * printed as the language's {@code string} can be compared with empty text. The schema's flags
     * cannot say this, since a string with a format is printed as another type.
     */
    protected static void decideEmptyTextGuards(final CodegenOperation op) {
        decideEmptyTextGuards(op, "string");
    }

    /** As {@link #decideEmptyTextGuards(CodegenOperation)}, for a language that spells its string type differently. */
    protected static void decideEmptyTextGuards(final CodegenOperation op, final String stringType) {
        for (final List<CodegenParameter> params : java.util.Arrays.asList(
                op.pathParams, op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            if (params != null) {
                params.forEach(p -> p.vendorExtensions.put("guardsEmpty",
                        p.isString && stringType.equals(p.dataType)));
            }
        }
    }

    /**
     * True for a query parameter that is both required and nullable (its
     * decorator kind is {@code requiredNullable}). Options renderers that
     * build their own parameter maps use it to type the field as nullable.
     */
    protected static boolean isRequiredNullableQuery(CodegenParameter p) {
        final Object decorator =
                p.vendorExtensions == null ? null : p.vendorExtensions.get("param");
        return decorator instanceof Map
                && Boolean.TRUE.equals(((Map<?, ?>) decorator).get("queryRequiredNullable"));
    }

    /** Whether the document under generation declares OpenAPI 3.2. */
    private boolean isOpenApi32Document() {
        return openAPI != null && openAPI.getOpenapi() != null
                && openAPI.getOpenapi().trim().startsWith("3.2.");
    }

    /**
     * Copies whether the operation's Options argument may be null onto each of its
     * query, header, form and cookie parameters as {@code vendorExtensions.param.optionsNullable}.
     * A template iterating those parameters cannot see the operation decorator, and a language
     * with flow-sensitive null analysis (C#) must not test a non-null Options for null: the test
     * makes every later unguarded {@code options.X} a possible null dereference.
     */
    static void stampOptionsNullable(CodegenOperation op) {
        final Object decorator = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        final boolean required = decorator instanceof Map
                && Boolean.TRUE.equals(((Map<?, ?>) decorator).get("optionsParamRequired"));
        for (final List<CodegenParameter> params :
                Arrays.asList(op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            if (params == null) {
                continue;
            }
            for (final CodegenParameter p : params) {
                final Object d = p.vendorExtensions == null ? null : p.vendorExtensions.get("param");
                if (d instanceof Map) {
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> m = (Map<String, Object>) d;
                    m.put("optionsNullable", !required);
                }
            }
        }
    }

    /** Runs {@link #populateParameterDecorators} over every entry of a list. */
    private void populateParameterDecoratorsForList(List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter p : params) {
            populateParameterDecorators(p);
        }
    }

    /**
     * Populates parameter-level decorator properties on
     * {@code param.vendorExtensions["param"]}. Templates consume via
     * {@code {{vendorExtensions.param.<name>}}}.
     *
     * <p>Properties populated:
     * <ul>
     *   <li>{@code pluralExamples} — Mustache-friendly list of named
     *       examples (replaces legacy
     *       {@code vendorExtensions.examples})</li>
     *   <li>{@code hasPluralExamples} — true iff the list is non-empty</li>
     *   <li>{@code serializationMode} — one of {@code "form" | "deepObject" |
     *       "spaceDelimited" | "pipeDelimited" | "default"}</li>
     *   <li>{@code pathSerialisationKind} — one of {@code "scalar" | "array" |
     *       "object"} for path parameters; {@code "none"} otherwise</li>
     *   <li>{@code requiresPathEncoding} — true iff path-param value should
     *       be percent-encoded (always true today; reserved for future
     *       passthrough modes)</li>
     *   <li>{@code isScalar} — true iff parameter is a primitive scalar
     *       (not container, not model)</li>
     * </ul>
     */
    @SuppressWarnings("unchecked")
    protected void populateParameterDecorators(CodegenParameter param) {
        if (param == null) {
            return;
        }
        if (param.vendorExtensions == null) {
            param.vendorExtensions = new HashMap<>();
        }
        final Map<String, Object> d = decoratorMap(param.vendorExtensions, PARAM_DECORATOR_NS);

        // P6 — Plural examples (mirror of vendorExtensions.pluralExamples)
        List<Map<String, Object>> examples = Collections.emptyList();
        if (param.examples != null && !param.examples.isEmpty()) {
            examples = buildPluralExamplesList(param.examples);
        }
        // Mirror the flat-key write done by capturePluralExamplesForParameters
        // so this method is order-independent: if the flat write already ran,
        // pick up its value rather than re-deriving.
        if (examples.isEmpty()) {
            final Object flat = param.vendorExtensions.get("pluralExamples");
            if (flat instanceof List) {
                examples = (List<Map<String, Object>>) flat;
            }
        }
        d.put("pluralExamples", examples);
        d.put("hasPluralExamples", !examples.isEmpty());

        // P1 — Serialization mode (style/explode/deepObject 4-way nest)
        d.put("serializationMode", deriveSerializationMode(param));

        // Phase 1.5 — Query-parameter serialization strategy. Captures the
        // five mutually-exclusive query-param emission branches that every
        // language's api template currently expresses as a nested
        // {{#isDeepObject}}/{{#content}}/{{#isAllowEmptyValue}} cascade:
        //   "deepObject"        — explode an object into bracketed keys
        //   "content"           — serialize via the content media-type codec
        //   "requiredNullable"  — required and nullable: RFC 6570 style
        //                         serialization, emit "" when the value is null
        //   "styledAllowEmpty"  — RFC 6570 style serialization, emit "" when
        //                         the value is absent (allowEmptyValue:true)
        //   "styled"            — RFC 6570 style serialization, omit when absent
        // The single string lets a template select one block instead of
        // nesting; the boolean mirrors below let jmustache (which has no
        // switch) pick a section directly.
        final String querySerializationKind = deriveQuerySerializationKind(param);
        d.put("querySerializationKind", querySerializationKind);
        d.put("queryDeepObject", "deepObject".equals(querySerializationKind));
        d.put("queryContent", "content".equals(querySerializationKind));
        d.put(
                "queryStyledAllowEmpty",
                "styledAllowEmpty".equals(querySerializationKind));
        d.put(
                "queryRequiredNullable",
                "requiredNullable".equals(querySerializationKind));
        d.put("queryStyled", "styled".equals(querySerializationKind));

        // A required blank check (`value == null || value.isEmpty()`, `value == ""`) is valid only on
        // the language's string type. A uri, uuid or date value can be a string schema that the
        // language maps to its own type (java.net.URI, System.Uri), and that type has no such check.
        d.put("getterName", accessorName(param.paramName));
        d.put("stringTyped", param.isString && !param.isUuid
                && Objects.equals(param.dataType, typeMapping.get("string")));

        // G1 — allowReserved (OAS): when true, RFC-3986 reserved characters in
        // a query value are left literal instead of percent-encoded. Carried
        // from the raw Parameter by the fromParameter override (no native
        // CodegenParameter field exists) and surfaced here for the api template.
        d.put(
                "allowReserved",
                Boolean.TRUE.equals(param.vendorExtensions.get("allowReserved")));
        // D163: a cookie parameter written with the OpenAPI 3.2 `style: cookie`.
        d.put("cookieStyle", Boolean.TRUE.equals(param.vendorExtensions.get("cookieStyle")));
        // D164: allowReserved on a path parameter (OpenAPI 3.2 only; 3.0 and 3.1 restrict it to
        // query parameters) and on a form-urlencoded field through its Encoding Object.
        final boolean allowReserved = Boolean.TRUE.equals(param.vendorExtensions.get("allowReserved"));
        d.put("pathAllowReserved", allowReserved && param.isPathParam && isOpenApi32Document());
        d.put("formAllowReserved", allowReserved && param.isFormParam);
        // D165: a form-urlencoded field whose Encoding Object sets style or explode is written
        // with the query rules ({{style}} and {{isExplode}} hold the encoding's values).
        d.put("formStyled", param.isFormParam
                && Boolean.TRUE.equals(param.vendorExtensions.get("formStyled")));
        // D166: a multipart part with a declared Content-Type or fixed part headers.
        final boolean partEncoded = param.isFormParam
                && Boolean.TRUE.equals(param.vendorExtensions.get("partEncoded"));
        d.put("partEncoded", partEncoded);
        d.put("partContentType", partEncoded ? param.vendorExtensions.get("partContentType") : null);
        d.put("partHeaders", partEncoded
                ? param.vendorExtensions.get("partHeaders")
                : Collections.emptyList());

        // P2 / P3 — Path serialisation kind + encoding requirement
        d.put("pathSerialisationKind", derivePathSerialisationKind(param));
        d.put("requiresPathEncoding", param.isPathParam);

        // Scalar/container/model classification (P4 family)
        d.put(
                "isScalar",
                !param.isContainer
                        && !param.isModel
                        && !param.isFile
                        && !param.isBinary);
    }

    /**
     * Populates property-level decorator properties on
     * {@code prop.vendorExtensions["prop"]}. Invoked from
     * {@link #postProcessAllModels} for every property of every model so
     * the decorator pass runs strictly before the operation pass.
     * Templates consume via {@code {{vendorExtensions.prop.<name>}}}.
     *
     * <p>Properties populated:
     * <ul>
     *   <li>{@code pluralExamples} — Mustache-friendly list of named
     *       examples (mirrors {@code param.vendorExtensions.examples}
     *       so model templates can share the same render block)</li>
     *   <li>{@code hasPluralExamples} — true iff the list is non-empty</li>
     *   <li>{@code isScalar} — true iff property is a primitive scalar</li>
     *   <li>{@code isContainerOfModel} — true iff property is a container
     *       whose items reference a model</li>
     * </ul>
     */
    @SuppressWarnings("unchecked")
    protected void populatePropertyDecorators(
            CodegenProperty property, Map<String, CodegenModel> modelsByName) {
        if (property == null) {
            return;
        }
        if (property.vendorExtensions == null) {
            property.vendorExtensions = new HashMap<>();
        }
        final Map<String, Object> d = decoratorMap(property.vendorExtensions, PROP_DECORATOR_NS);

        // M5 — Plural examples (mirror of vendorExtensions.pluralExamples)
        List<Map<String, Object>> examples = Collections.emptyList();
        final Object flat = property.vendorExtensions.get("pluralExamples");
        if (flat instanceof List) {
            examples = (List<Map<String, Object>>) flat;
        }
        d.put("pluralExamples", examples);
        d.put("hasPluralExamples", !examples.isEmpty());

        d.put(
                "isScalar",
                !property.isContainer
                        && !property.isModel
                        && !property.isFile
                        && !property.isBinary);
        final boolean isContainerOfModel =
                property.isContainer
                        && property.items != null
                        && property.items.isModel;
        d.put("isContainerOfModel", isContainerOfModel);

        // A property whose complexType references a named enum carries
        // isEnum == false yet must not receive class-only decorators (e.g.
        // class-transformer's @Type(() => X), which needs a class constructor).
        // Surface enum-ness of the referenced type so templates can suppress it.
        d.put("complexTypeIsEnum", isEnumModel(property.complexType));
        // An inline type expression (a map of maps, say) names no class, so a class-only decorator is skipped.
        d.put("complexTypeIsInline", isInlineTypeExpression(property.complexType));
        // A property whose type is a oneOf or anyOf wrapper (a union component, or
        // the union an OAS 3.1 type array becomes) holds a wire value that need not
        // be an object, so a template decodes it through the union rules (#98).
        d.put("complexTypeIsUnion", isUnionModel(property.complexType, modelsByName));
        // A union that is a type alias rather than a wrapper class has no runtime value to decode
        // into, so the template passes its variants to the serializer's union decoder instead.
        final List<String> complexTypeAliasVariants = unionAliasVariants(property.complexType, modelsByName);
        d.put("complexTypeIsUnionAlias", !complexTypeAliasVariants.isEmpty());
        d.put("unionSchemas", complexTypeAliasVariants);
        final boolean itemsComplexTypeIsEnum =
                property.items != null && isEnumModel(property.items.complexType);
        d.put("itemsComplexTypeIsEnum", itemsComplexTypeIsEnum);
        // Mirror the flag onto the item's OWN decorator namespace. The array
        // @Type block renders inside the {{#items}} scope, and JMustache stops
        // walking the context chain at the (non-null) item.vendorExtensions map
        // — so a flag that lives only on the parent property is invisible there.
        if (property.items != null) {
            if (property.items.vendorExtensions == null) {
                property.items.vendorExtensions = new HashMap<>();
            }
            final Map<String, Object> itemDeco =
                    decoratorMap(property.items.vendorExtensions, PROP_DECORATOR_NS);
            itemDeco.put("itemsComplexTypeIsEnum", itemsComplexTypeIsEnum);
            itemDeco.put("complexTypeIsEnum", isEnumModel(property.items.complexType));
            itemDeco.put("complexTypeIsInline", isInlineTypeExpression(property.items.complexType));
        }

        // For a map-of-model property (Record<string, Model>), surface the
        // value model's complexType at the property level so the deep-deserialise
        // block can reference the OUTER property name ({{name}}) together with the
        // value type without descending into the {{#items}} scope (where {{name}}
        // would resolve to the synthetic item name, not the field name).
        // A map of date-times is not a map of models: a model decode would build
        // each Date value with `new Date(object)`, which does not type-check.
        final boolean isMapOfModel =
                property.isMap
                        && property.items != null
                        && !property.items.isPrimitiveType
                        && property.items.complexType != null
                        && !property.items.isEnum
                        && !property.items.isContainer
                        && !property.items.isDate
                        && !property.items.isDateTime
                        && !isEnumModel(property.items.complexType)
                        && !isInlineTypeExpression(property.items.complexType);
        d.put("isMapOfModel", isMapOfModel);
        if (isMapOfModel) {
            d.put("mapValueComplexType", property.items.complexType);
            final boolean mapValueIsUnion = isUnionModel(property.items.complexType, modelsByName);
            d.put("mapValueIsUnion", mapValueIsUnion);
            final List<String> mapValueAliasVariants =
                    unionAliasVariants(property.items.complexType, modelsByName);
            d.put("mapValueIsUnionAlias", !mapValueAliasVariants.isEmpty());
            d.put("mapValueUnionSchemas", mapValueAliasVariants);
        }
    }

    /**
     * Returns {@code text} with every star-slash pair split by a space, so the
     * text can sit inside a block comment of any C-family language.
     *
     * @param text the text to place in a block comment
     * @return the text, safe inside a block comment
     */
    protected static String blockCommentSafe(final String text) {
        return text.replace("*/", "* /");
    }

    /**
     * Returns whether {@code mediaType} is a media range such as {@code image/*}
     * or {@code *}{@code /*} rather than a concrete type (D216).
     *
     * @param mediaType the declared media type
     * @return true for a range
     */
    protected static boolean isMediaRange(final @Nullable String mediaType) {
        return mediaType != null && mediaType.indexOf('*') >= 0;
    }

    /**
     * Returns whether the operation gets the request content-type selector: it
     * declares more than one request media type, or a media range the caller
     * narrows to a concrete type (D216).
     *
     * @param op the operation
     * @return true when the selector is offered
     */
    protected static boolean offersRequestContentTypeSelector(final CodegenOperation op) {
        if (op.consumes == null || op.consumes.isEmpty()) {
            return false;
        }
        return op.consumes.size() > 1 || !mediaRangePrefixes(op.consumes).isEmpty();
    }

    /**
     * The declared request media ranges as lower-case prefixes a concrete type
     * must start with: {@code image/} for {@code image/*} and the empty string
     * for {@code *}{@code /*}, each in a map under {@code prefix}.
     *
     * @param list the declared request media types
     * @return the prefixes, in declaration order, without duplicates
     */
    protected static List<Map<String, String>> mediaRangePrefixes(
            final List<Map<String, String>> list) {
        final List<Map<String, String>> prefixes = new ArrayList<>();
        if (list == null) {
            return prefixes;
        }
        final Set<String> seen = new HashSet<>();
        for (final Map<String, String> entry : list) {
            final String mediaType = entry == null ? null : entry.get("mediaType");
            if (mediaType == null || !isMediaRange(mediaType)) {
                continue;
            }
            final String trimmed = mediaType.trim();
            final String prefix = trimmed.startsWith("*/")
                    ? ""
                    : trimmed.substring(0, trimmed.indexOf('/') + 1).toLowerCase(Locale.ROOT);
            if (seen.add(prefix)) {
                prefixes.add(Map.of("prefix", prefix));
            }
        }
        return prefixes;
    }

    /**
     * The request Content-Type sent when the caller chooses none: the first
     * declared type, {@code application/octet-stream} when that is a media range
     * (a range is never a Content-Type, D216), or {@code application/json} when
     * nothing is declared.
     *
     * @param list the declared request media types
     * @return the default request Content-Type
     */
    protected static String effectiveRequestMediaType(final List<Map<String, String>> list) {
        final String first = effectiveMediaType(list);
        return isMediaRange(first) ? "application/octet-stream" : first;
    }

    /**
     * Returns the first media-type from {@code consumesOrProduces} or
     * {@code "application/json"} if the list is null/empty. Mirrors the
     * Mustache idiom
     * {@code {{#list.0}}{{mediaType}}{{/list.0}}{{^list}}application/json{{/list}}}.
     */
    private static String effectiveMediaType(List<Map<String, String>> list) {
        if (list != null && !list.isEmpty()) {
            final Map<String, String> first = list.get(0);
            final String mt = first == null ? null : first.get("mediaType");
            if (mt != null && !mt.isEmpty()) {
                return mt;
            }
        }
        return "application/json";
    }

    /**
     * Builds the language-agnostic structural list of method-signature
     * parameters for an operation: path params (in order), then bodyParam (if
     * present), then a single synthetic {@code options} entry (present iff
     * any of query/header/form/cookieParams exist), then optionally a
     * {@code server} entry. The auth slot is intentionally NOT included
     * because its type is per-auth-method and must be emitted by the
     * template from its outer {@code {{#authMethods}}} scope.
     *
     * <p>Each entry is a Mustache-friendly map with: {@code kind},
     * {@code isPath} / {@code isBody} / {@code isOptions} / {@code isServer},
     * {@code paramName}, {@code dataType} (null for options/server — the
     * template substitutes {@code vendorExtensions.op.optionsClassName} /
     * {@code serverClassName}), {@code nullable} (true when the parameter
     * should carry the per-language nullable annotation).
     */
    private static List<Map<String, Object>> computeSignatureArgs(
            CodegenOperation op,
            boolean includeServer,
            String optionsClassName,
            String serverClassName,
            boolean optionsForEveryOperation) {
        final List<Map<String, Object>> args = new ArrayList<>();
        if (op.pathParams != null) {
            for (final CodegenParameter p : op.pathParams) {
                args.add(signatureArg("path", p.paramName, p.dataType, false, p.isNullable));
            }
        }
        if (op.bodyParam != null) {
            args.add(
                    signatureArg(
                            "body",
                            op.bodyParam.paramName,
                            op.bodyParam.dataType,
                            !op.bodyParam.required,
                            op.bodyParam.isNullable));
        }
        // The server selector sits ahead of the options object, as every language already declares it, so
        // an optional server keeps its position when the options object is optional too.
        if (includeServer && op.servers != null && !op.servers.isEmpty()) {
            args.add(signatureArg("server", "server", serverClassName, true, false));
        }
        final boolean hasQuery = op.queryParams != null && !op.queryParams.isEmpty();
        final boolean hasHeader = op.headerParams != null && !op.headerParams.isEmpty();
        final boolean hasForm = op.formParams != null && !op.formParams.isEmpty();
        final boolean hasCookie = op.cookieParams != null && !op.cookieParams.isEmpty();
        // The Options object now also carries the optional per-operation auth
        // field (the generic Authenticator), so authed operations that have no
        // query/header/form/cookie params still need a (minted) Options arg.
        if (hasQuery
                || hasHeader
                || hasForm
                || hasCookie
                || op.hasAuthMethods
                || optionsForEveryOperation) {
            // The Options arg is REQUIRED (non-nullable) iff the Options object
            // has at least one required field; otherwise it is optional. The
            // optional `auth` field never forces the arg to be required.
            final boolean anyRequired = hasAnyRequiredOptionsField(op);
            final boolean nullable = !anyRequired;
            args.add(signatureArg("options", "options", optionsClassName, nullable, false));
        }
        return requiredFirst(args, arg -> Boolean.TRUE.equals(arg.get("nullable")));
    }

    /**
     * Orders parameters required first, then optional, keeping the spec order inside each group. A required
     * parameter after an optional one is a syntax error in TypeScript (TS1016) and Python ("Parameter without
     * a default cannot follow a parameter with a default"). Every signature and request wrapper reads this one
     * order, so no language re-sorts its own parameters.
     */
    protected static <T> List<T> requiredFirst(final List<T> items, final Predicate<T> optional) {
        final List<T> ordered = new ArrayList<>(items.size());
        for (final T item : items) {
            if (!optional.test(item)) {
                ordered.add(item);
            }
        }
        for (final T item : items) {
            if (optional.test(item)) {
                ordered.add(item);
            }
        }
        return ordered;
    }

    /**
     * Returns {@code true} when the given signature-arg list contains the
     * synthetic {@code options} entry.
     */
    private static boolean hasOptionsArg(List<Map<String, Object>> args) {
        for (final Map<String, Object> a : args) {
            if (Boolean.TRUE.equals(a.get("isOptions"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns a copy of the signature-arg list with the synthetic
     * {@code options} entry removed. Used to emit the convenience overload
     * that omits an optional Options arg.
     */
    private static List<Map<String, Object>> stripOptions(List<Map<String, Object>> args) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<String, Object> a : args) {
            if (!Boolean.TRUE.equals(a.get("isOptions"))) {
                out.add(a);
            }
        }
        return out;
    }

    /**
     * Returns {@code true} when the operation's Options object has at least
     * one required field (i.e. a required query/header/form/cookie param).
     * The optional {@code auth} field is intentionally excluded — it never
     * forces the Options arg to be required. This is the single source of
     * truth mirrored by the operation decorator's {@code optionsParamRequired}.
     */
    private static boolean hasAnyRequiredOptionsField(CodegenOperation op) {
        for (final CodegenParameter p : collectOptionsParams(op)) {
            if (p.required) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Object> signatureArg(
            String kind, String paramName, String dataType, boolean nullable, boolean isNullable) {
        final Map<String, Object> m = new HashMap<>();
        m.put("kind", kind);
        m.put("isPath", "path".equals(kind));
        m.put("isBody", "body".equals(kind));
        m.put("isOptions", "options".equals(kind));
        m.put("isServer", "server".equals(kind));
        m.put("paramName", paramName);
        m.put("dataType", dataType);
        m.put("nullable", nullable);
        m.put("isNullable", isNullable);
        return m;
    }

    /**
     * Classifies an operation's request body into one of
     * {@code "none" | "json" | "form" | "multipart" | "binary" |
     * "text" | "other"} based on declared {@code consumes} media-types
     * and the presence of {@code formParams}.
     */
    private static String deriveRequestBodyKind(CodegenOperation op) {
        if (op.bodyParam == null && (op.formParams == null || op.formParams.isEmpty())) {
            return "none";
        }
        if (op.isMultipart) {
            return "multipart";
        }
        if (op.formParams != null && !op.formParams.isEmpty()) {
            return "form";
        }
        if (op.bodyParam != null && op.bodyParam.isBinary) {
            return "binary";
        }
        final String mt = effectiveMediaType(op.consumes).toLowerCase(Locale.ROOT);
        if (mt.contains("json")) {
            return "json";
        }
        if (mt.startsWith("text/")) {
            return "text";
        }
        if (mt.contains("form-urlencoded")) {
            return "form";
        }
        if (mt.contains("multipart")) {
            return "multipart";
        }
        return "other";
    }

    /**
     * Returns {@code true} when {@link CleanEmptyRequestBodiesRule} has
     * tagged the operation's request body as required-but-empty. The rule
     * sets {@code x-is-empty-body} on the spec-level
     * {@code RequestBody.extensions}; openapi-generator propagates that
     * onto the CodegenParameter's vendorExtensions during processing.
     */
    private static boolean isRequestBodyRequiredButEmpty(CodegenOperation op) {
        if (op.bodyParam == null || op.bodyParam.vendorExtensions == null) {
            return false;
        }
        final Object v = op.bodyParam.vendorExtensions.get("x-is-empty-body");
        return Boolean.TRUE.equals(v);
    }

    /**
     * Classifies an operation's return type into one of
     * {@code "void" | "primitive" | "model" | "container"}.
     */
    private static String deriveReturnKind(CodegenOperation op) {
        if (op.returnType == null) {
            return "void";
        }
        if (op.isArray || op.isMap || op.returnContainer != null) {
            return "container";
        }
        if (op.returnBaseType != null && !op.returnBaseType.isEmpty()
                && Character.isUpperCase(op.returnBaseType.charAt(0))) {
            return "model";
        }
        return "primitive";
    }

    /**
     * Classifies a parameter's serialization style + explode combo into
     * one of {@code "form" | "deepObject" | "spaceDelimited" |
     * "pipeDelimited" | "default"}. Used by query-param templates that
     * currently nest 3-4 levels of style/explode conditionals.
     */
    private static String deriveSerializationMode(CodegenParameter param) {
        if (param.isDeepObject) {
            return "deepObject";
        }
        final String style = param.style;
        if (style == null) {
            return "default";
        }
        switch (style) {
            case "form":
                return "form";
            case "spaceDelimited":
                return "spaceDelimited";
            case "pipeDelimited":
                return "pipeDelimited";
            default:
                return "default";
        }
    }

    /**
     * Classifies a query parameter's emission strategy into one of
     * {@code "deepObject" | "content" | "requiredNullable" | "styledAllowEmpty"
     * | "styled"}.
     * Mirrors the precedence of the nested template cascade exactly:
     * deepObject wins over content, content wins over the styled branches,
     * a required nullable parameter (its null is sent as an empty value) wins
     * over {@code allowEmptyValue}, and {@code allowEmptyValue} only
     * distinguishes the two remaining styled cases.
     */
    private static String deriveQuerySerializationKind(CodegenParameter param) {
        if (param.isDeepObject) {
            return "deepObject";
        }
        if (param.getContent() != null && !param.getContent().isEmpty()) {
            return "content";
        }
        if (param.isQueryParam && param.required && param.isNullable) {
            return "requiredNullable";
        }
        if (param.isAllowEmptyValue) {
            return "styledAllowEmpty";
        }
        return "styled";
    }

    /**
     * Classifies a path parameter's value shape into one of
     * {@code "scalar" | "array" | "object" | "none"}.
     */
    private static String derivePathSerialisationKind(CodegenParameter param) {
        if (!param.isPathParam) {
            return "none";
        }
        if (param.isArray) {
            return "array";
        }
        if (param.isMap || param.isModel) {
            return "object";
        }
        return "scalar";
    }

    // =========================================================================
    // Gap 17 — File content fixup declarations
    // =========================================================================

    /**
     * Describes a regex-based post-processing fixup applied to
     * generated files that match a given extension.
     */
    public static final class FileContentFixup {
        private final String extension;
        private final Pattern pattern;
        private final String replacement;

        /**
         * @param extension   the file extension to match (e.g. {@code ".go"}, {@code ".py"})
         * @param pattern     the compiled regex {@link Pattern} to find
         * @param replacement the replacement string (supports backreferences)
         */
        public FileContentFixup(String extension, Pattern pattern, String replacement) {
            this.extension = extension;
            this.pattern = pattern;
            this.replacement = replacement;
        }

        /** Returns the file extension this fixup applies to. */
        public String extension() { return extension; }

        /** Returns the regex pattern to search for. */
        public Pattern pattern() { return pattern; }

        /** Returns the replacement string. */
        public String replacement() { return replacement; }
    }

    /**
     * Returns the list of {@link FileContentFixup}s to apply
     * during {@link #postProcessFile}. Default is empty. Go
     * declares a fixup to remove trailing commas from
     * {@code .go} files; Python declares one to fix f-string
     * brace whitespace in {@code .py} files.
     */
    protected List<FileContentFixup> getFileContentFixups() {
        return List.of();
    }

    // =========================================================================
    // Gap 18 — Operation import filter flag
    // =========================================================================

    /**
     * Returns {@code true} if primitive and mapped-type imports
     * should be removed from the operation import list during
     * {@link #postProcessOperationsWithModels}. Used by Dart.
     * Default is {@code false}.
     */
    protected boolean filtersOperationImports() {
        return false;
    }

    // =========================================================================
    // Gap 19 — Unified operation context flags
    // =========================================================================

    // =========================================================================
    // Gap 26 — Options-only model import filter (Node / TypeScript)
    // =========================================================================

    /**
     * Returns {@code true} if model imports that are <em>only</em> referenced
     * by options-style parameters (query, header, cookie) — and never by
     * path/body parameters or return types — should be removed from the
     * operation import list during
     * {@link #postProcessOperationsWithModels}.
     *
     * <p>TypeScript generates an Options class for every operation that has
     * optional parameters. Models that appear exclusively in that Options class
     * would produce an unused-import warning in the main API file. This flag
     * lets the base class remove those imports automatically.
     *
     * <p>Only Node currently returns {@code true}. Default is {@code false}.
     */
    protected boolean filtersOptionsOnlyModelImports() {
        return false;
    }

    /**
     * Adds the base type of a parameter (and its item base type if it is a
     * collection) to {@code types} when the type is not a language primitive
     * and looks like a model name (starts with an uppercase letter).
     *
     * <p>Used by {@link #postProcessOperationsWithModels} when
     * {@link #filtersOptionsOnlyModelImports()} is {@code true}.
     */
    private void addModelBaseTypeToSet(Set<String> types, CodegenParameter p) {
        if (p.baseType != null
                && !languageSpecificPrimitives.contains(p.baseType)
                && p.baseType.matches("^[A-Z]\\w*$")) {
            types.add(p.baseType);
        }
        if (p.items != null
                && p.items.baseType != null
                && !languageSpecificPrimitives.contains(p.items.baseType)
                && p.items.baseType.matches("^[A-Z]\\w*$")) {
            types.add(p.items.baseType);
        }
    }

    /**
     * Returns a map whose keys describe a condition and whose values are the
     * template context flag to set when that condition is true for any
     * operation in the tag. Four key forms are supported:
     *
     * <ul>
     *   <li>{@code "type:<substr>"} — set the flag if any operation's
     *       {@code returnType} or any parameter's {@code dataType} contains
     *       {@code <substr>}. Example: Go uses {@code "type:os.File"} →
     *       {@code "hasOsImport"}.</li>
     *   <li>{@code "servers"} — set the flag if any operation has a non-empty
     *       per-operation servers list. Example: Go uses {@code "servers"} →
     *       {@code "hasStringsImport"}.</li>
     *   <li>{@code "cookieParams"} — set the flag if any operation has a cookie
     *       parameter. Example: Go uses {@code "cookieParams"} →
     *       {@code "hasStringsImport"}.</li>
     *   <li>{@code "queryContent"} — set the flag if any non-deep-object query
     *       parameter uses content-type negotiation (non-empty {@code content}
     *       map). Example: Go uses {@code "queryContent"} →
     *       {@code "hasJsonImport"}.</li>
     * </ul>
     *
     * Default is an empty map (no flags set).
     */
    protected Map<String, String> getOperationContextFlags() {
        return Map.of();
    }

    /**
     * Returns whether the given datatype is numeric based on
     * the set from {@link #getNumericDataTypes()}.
     */
    protected final boolean isNumericEnumDatatype(String datatype) {
        return getNumericDataTypes().contains(datatype);
    }

    /**
     * Wraps an enum string value in the language's quote
     * character with proper escaping or stripping based on
     * {@link #getQuoteChar()} and
     * {@link #shouldEscapeQuotationMark()}.
     */
    protected final String quoteEnumValue(String value) {
        // Always escaped, never stripped: stripping changes the wire value
        // (o'clock would be sent as oclock). shouldEscapeQuotationMark only
        // governs escapeQuotationMark for other text.
        final char q = getQuoteChar();
        return q + escapeQuoteChar(value, q) + q;
    }

    /**
     * Escapes or strips the language's quote character from
     * generated string literals based on
     * {@link #getQuoteChar()} and
     * {@link #shouldEscapeQuotationMark()}.
     */
    @Override
    public final String escapeQuotationMark(String input) {
        final char q = getQuoteChar();
        final String qs = String.valueOf(q);
        if (shouldEscapeQuotationMark()) {
            return input.replace(qs, "\\" + q);
        }
        return input.replace(qs, "");
    }

    /**
     * Escapes comment-closing sequences that could prematurely
     * terminate block comments in generated code. Inserts an
     * underscore to break the sequence while keeping the text
     * readable.
     */
    @Override
    public String escapeUnsafeCharacters(String input) {
        return input.replace("*/", "*_/").replace("/*", "/_*");
    }

    /**
     * A security scheme in {@code components} that is a {@code $ref} to another one is replaced
     * by a copy of the scheme it names (following a chain, stopping at a cycle), keeping a
     * {@code description} written beside the reference. The parser keeps such an entry with no
     * type, which every generator would otherwise fail on (#67, {@code sec.ref}).
     */
    static void inlineSecuritySchemeReferences(OpenAPI openAPI) {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSecuritySchemes() == null) {
            return;
        }
        final Map<String, SecurityScheme> schemes = openAPI.getComponents().getSecuritySchemes();
        final String prefix = "#/components/securitySchemes/";
        for (final Map.Entry<String, SecurityScheme> entry : schemes.entrySet()) {
            final SecurityScheme reference = entry.getValue();
            if (reference == null || reference.get$ref() == null) {
                continue;
            }
            SecurityScheme target = reference;
            final Set<String> visited = new HashSet<>();
            while (target != null && target.get$ref() != null && target.get$ref().startsWith(prefix)
                    && visited.add(target.get$ref())) {
                target = schemes.get(target.get$ref().substring(prefix.length()));
            }
            if (target == null || target.get$ref() != null) {
                continue;
            }
            final SecurityScheme copy = new SecurityScheme()
                    .type(target.getType())
                    .description(reference.getDescription() != null
                            ? reference.getDescription() : target.getDescription())
                    .name(target.getName())
                    .in(target.getIn())
                    .scheme(target.getScheme())
                    .bearerFormat(target.getBearerFormat())
                    .flows(target.getFlows())
                    .openIdConnectUrl(target.getOpenIdConnectUrl());
            copy.setExtensions(target.getExtensions());
            entry.setValue(copy);
        }
    }

    /**
     * Points a component that wraps a reference straight at the end of a chain of wrappers. A component
     * that only refers to another that only refers further (a wrapper of an alias of a union or a scalar)
     * is the same type as the last of them, and would otherwise be an empty object. A discriminator
     * family is left alone, where a single-member {@code allOf} is inheritance.
     */
    @SuppressWarnings("rawtypes")
    static void flattenWrapperChains(final Map<String, Schema> components) {
        for (final Schema<?> outer : components.values()) {
            if (outer == null || outer.getAllOf() == null || outer.getAllOf().size() != 1
                    || outer.getProperties() != null || outer.getDiscriminator() != null) {
                continue;
            }
            final String first = ((Schema<?>) outer.getAllOf().get(0)).get$ref();
            String ref = first;
            final Set<String> seen = new HashSet<>();
            while (ref != null && seen.add(ref)) {
                final Schema<?> target = components.get(ModelUtils.getSimpleRef(ref));
                final String next = target == null ? null : wrappedReference(target);
                if (next == null) {
                    break;
                }
                ref = next;
            }
            if (ref == null || ref.equals(first)) {
                continue;
            }
            final Schema<?> end = components.get(ModelUtils.getSimpleRef(ref));
            if (end != null && end.getDiscriminator() == null) {
                outer.setAllOf(new ArrayList<>(List.of(new Schema<>().$ref(ref))));
            }
        }
    }

    /** The one reference of a schema that declares nothing of its own beside it but documentation, or null. */
    @Nullable
    private static String wrappedReference(final Schema<?> s) {
        if (s.getType() != null || (s.getTypes() != null && !s.getTypes().isEmpty()) || s.getProperties() != null
                || s.getAdditionalProperties() != null || s.getRequired() != null || s.getEnum() != null
                || s.getDefault() != null || s.getNullable() != null || s.getDiscriminator() != null
                || s.getOneOf() != null || s.getAnyOf() != null) {
            return null;
        }
        if (s.get$ref() != null) {
            return s.getAllOf() == null ? s.get$ref() : null;
        }
        return s.getAllOf() != null && s.getAllOf().size() == 1 ? ((Schema<?>) s.getAllOf().get(0)).get$ref() : null;
    }

    /**
     * Decodes HTML entities in human-facing doc text across the whole spec,
     * after any normalizer has run and before models/operations are built.
     *
     * <p>Specs produced by buf / protoc-gen-openapi (the Zitadel pipeline)
     * HTML-escape proto comment text: a quoted permission such as
     * "user.grant.write" arrives in an OpenAPI description with its quotes
     * encoded as the &amp;quot; entity, and an angle-bracketed token arrives
     * with &amp;lt; / &amp;gt;. Decoding here — at the {@link Schema} /
     * {@link Operation} level — is the only funnel that reaches every
     * language, because the per-language templates variously read the escaped
     * {@code description} <em>or</em> the raw {@code unescapedNotes}; patching
     * one path (e.g. overriding {@code escapeText}) fixes some templates and
     * misses others. It is also deliberately narrow: only {@code description},
     * {@code summary}, and {@code title} are touched, never default values,
     * enum literals, or examples, whose entities may be semantically
     * significant.
     *
     * <p>{@link StringEscapeUtils#unescapeHtml4} is null-safe and a no-op on
     * text without entities, so this is inert for hand-written specs.
     */
    @Override
    public void preprocessOpenAPI(OpenAPI openAPI) {
        if (openAPI != null && openAPI.getComponents() != null
                && openAPI.getComponents().getSchemas() != null) {
            liftInlineEnumsOfComponentContainers(openAPI.getComponents().getSchemas());
            assignUniqueModelNames(openAPI.getComponents().getSchemas().keySet());
            flattenWrapperChains(openAPI.getComponents().getSchemas());
        }
        if (openAPI != null) {
            inlineSecuritySchemeReferences(openAPI);
        }
        super.preprocessOpenAPI(openAPI);
        if (openAPI == null) {
            return;
        }
        if (openAPI.getInfo() != null) {
            openAPI.getInfo().setTitle(htmlUnescape(openAPI.getInfo().getTitle()));
            openAPI.getInfo().setDescription(htmlUnescape(openAPI.getInfo().getDescription()));
            openAPI.getInfo().setSummary(htmlUnescape(openAPI.getInfo().getSummary()));
        }
        if (openAPI.getTags() != null) {
            for (Tag tag : openAPI.getTags()) {
                tag.setDescription(htmlUnescape(tag.getDescription()));
            }
        }
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            final Set<Schema<?>> seen =
                    Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (Schema<?> schema : openAPI.getComponents().getSchemas().values()) {
                unescapeSchemaDocText(schema, seen);
            }
        }
        if (openAPI.getPaths() != null) {
            final Set<Schema<?>> seen =
                    Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (PathItem item : openAPI.getPaths().values()) {
                if (item == null) {
                    continue;
                }
                item.setSummary(htmlUnescape(item.getSummary()));
                item.setDescription(htmlUnescape(item.getDescription()));
                for (Operation operation : item.readOperations()) {
                    if (operation.getSummary() == null && item.getSummary() != null) {
                        operation.setSummary(item.getSummary());
                    }
                    if (operation.getDescription() == null && item.getDescription() != null) {
                        operation.setDescription(item.getDescription());
                    }
                }
                for (Operation op : item.readOperations()) {
                    unescapeOperationDocText(op, seen);
                }
            }
        }
    }

    /**
     * Puts the Info Object values that templates print under plain names: the summary, the
     * contact (name, email, URL), the license name and the terms of service. A summary stands in
     * for the description when the document has none, and {@code hasInfoBlock} says whether any
     * of them is present, so a template prints the section only when there is something in it.
     */
    private void putInfoMetadata(final Info info) {
        final String summary = info == null ? null : nonBlank(info.getSummary());
        final Contact contact = info == null ? null : info.getContact();
        final License license = info == null ? null : info.getLicense();
        final String contactName = contact == null ? null : nonBlank(contact.getName());
        final String contactEmail = contact == null ? null : nonBlank(contact.getEmail());
        final String contactUrl = contact == null ? null : nonBlank(contact.getUrl());
        final String licenseName = license == null ? null : nonBlank(license.getName());
        final String termsOfService = info == null ? null : nonBlank(info.getTermsOfService());
        putOrRemove("appSummary", summary == null ? null : htmlUnescape(summary));
        if (summary != null
                && nonBlank(info.getDescription()) == null
                && additionalProperties.get("appDescription") == null) {
            additionalProperties.put("appDescription", htmlUnescape(summary));
        }
        final String description = info == null ? null : nonBlank(info.getDescription());
        final String prose = description != null ? description : summary;
        putOrRemove("appDescriptionProse", prose == null ? null : htmlUnescape(prose));
        putOrRemove("infoContactName", contactName == null ? null : htmlUnescape(contactName));
        putOrRemove("infoContactEmail", contactEmail);
        putOrRemove("infoContactUrl", contactUrl);
        putOrRemove("licenseName", licenseName == null ? null : htmlUnescape(licenseName));
        putOrRemove(
                "infoTermsOfService", termsOfService == null ? null : htmlUnescape(termsOfService));
        additionalProperties.put(
                "hasInfoBlock",
                summary != null
                        || contactName != null
                        || contactEmail != null
                        || contactUrl != null
                        || licenseName != null
                        || termsOfService != null);
    }

    /**
     * Resolves relative server URLs (#17, #21). A top-level server given as a relative reference is
     * resolved against the URL the document was loaded from, when it was loaded from an http(s)
     * URL; loaded from a file it is kept as written and the generation warns. A path-level or
     * operation-level relative server is resolved against the top-level server, so the template
     * sends it as a full URL; when the top-level server is not absolute it cannot be, and the
     * generation warns that it is not applied. Each warning is logged as a spec warning.
     */
    private void resolveServerUrls(final OpenAPI openAPI) {
        final URI loadedFrom = documentLocation(getInputSpec());
        if (loadedFrom != null && openAPI.getServers() != null) {
            for (final io.swagger.v3.oas.models.servers.Server server : openAPI.getServers()) {
                if (server != null && SpecWarnings.isRelativeServerUrl(server.getUrl())) {
                    server.setUrl(resolveServerUrl(loadedFrom.toString(), server.getUrl()));
                }
            }
        }
        final String base = openAPI.getServers() == null ? null
                : openAPI.getServers().stream()
                        .filter(server -> server != null && server.getUrl() != null)
                        .map(io.swagger.v3.oas.models.servers.Server::getUrl)
                        .findFirst()
                        .orElse(null);
        if (base != null && !SpecWarnings.isRelativeServerUrl(base)) {
            if (openAPI.getPaths() != null) {
                for (final PathItem item : openAPI.getPaths().values()) {
                    if (item == null) {
                        continue;
                    }
                    resolveAgainst(base, item.getServers());
                    for (final Operation operation : item.readOperations()) {
                        resolveAgainst(base, operation.getServers());
                    }
                }
            }
        }
        for (final SpecWarnings.Warning warning
                : SpecWarnings.relativeServerWarnings(openAPI, loadedFrom != null)) {
            LOGGER.warn("Spec warning at {}: {}", warning.getPointer(), warning.getMessage());
        }
    }

    private static void resolveAgainst(
            final String base, @Nullable final List<io.swagger.v3.oas.models.servers.Server> servers) {
        if (servers == null) {
            return;
        }
        for (final io.swagger.v3.oas.models.servers.Server server : servers) {
            if (server != null && SpecWarnings.isRelativeServerUrl(server.getUrl())) {
                server.setUrl(resolveServerUrl(base, server.getUrl()));
            }
        }
    }

    /** The URI of a document loaded from an http(s) URL, or null for a file or an unparsable URL. */
    @Nullable private static URI documentLocation(@Nullable final String location) {
        if (location == null || !location.matches("(?i)^https?://.*")) {
            return null;
        }
        try {
            return new URI(location);
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    /** Resolves a relative reference against a base URL, keeping the reference when it cannot be. */
    private static String resolveServerUrl(final String base, final String reference) {
        try {
            return URI.create(base).resolve(URI.create(reference)).toString();
        } catch (IllegalArgumentException e) {
            return reference;
        }
    }

    /**
     * Derives {@code licenseId}, {@code licenseUrl} and {@code licenseIsSpdx} from the license the
     * document declares, unless the caller set {@code licenseId} (which wins). An SPDX identifier
     * is used as it is, with its declared URL. A license with a name or URL but no identifier is
     * not an SPDX identifier: the manifests get its declared name as {@code licenseId} and its
     * declared URL (empty when it declares none), and each manifest template writes the form its registry accepts for a
     * non-SPDX license, so no SPDX id is invented. Only a document that declares no license at
     * all falls back to MIT.
     */
    private void applyDeclaredLicense(@Nullable final License declared) {
        if (licenseIdExplicit) {
            additionalProperties.put("licenseIsSpdx", true);
            return;
        }
        final String identifier = declaredLicenseIdentifier(declared);
        final String declaredName = declared == null ? null : nonBlank(declared.getName());
        final String declaredUrl = declared == null ? null : nonBlank(declared.getUrl());
        if (identifier != null) {
            additionalProperties.put("licenseId", identifier);
            additionalProperties.put("licenseIsSpdx", true);
            if (!licenseUrlExplicit) {
                additionalProperties.put(
                        "licenseUrl",
                        declaredUrl != null ? declaredUrl : "https://spdx.org/licenses/" + identifier + ".html");
            }
        } else if (declaredName != null || declaredUrl != null) {
            additionalProperties.put("licenseId", declaredName != null ? declaredName : declaredUrl);
            additionalProperties.put("licenseIsSpdx", false);
            if (!licenseUrlExplicit) {
                additionalProperties.put("licenseUrl", declaredUrl != null ? declaredUrl : "");
            }
        } else {
            additionalProperties.put("licenseIsSpdx", true);
            if (!licenseUrlExplicit) {
                additionalProperties.put(
                        "licenseUrl",
                        "https://opensource.org/licenses/"
                                + additionalProperties.get("licenseId"));
            }
        }
    }

    /**
     * The SPDX identifier the document declares for its license. The parsed model drops the 3.1
     * {@code identifier}, so when the model has none the value is read from the document as
     * written.
     */
    @Nullable private String declaredLicenseIdentifier(@Nullable final License license) {
        if (license == null) {
            return null;
        }
        final String fromModel = nonBlank(license.getIdentifier());
        return fromModel != null ? fromModel : RawSpecReader.licenseIdentifier(getInputSpec());
    }

    private void putOrRemove(final String key, @Nullable final String value) {
        if (value == null) {
            additionalProperties.remove(key);
        } else {
            additionalProperties.put(key, value);
        }
    }

    @Nullable private static String nonBlank(@Nullable final String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String htmlUnescape(String input) {
        return StringEscapeUtils.unescapeHtml4(input);
    }

    private static void unescapeOperationDocText(Operation op, Set<Schema<?>> seen) {
        if (op == null) {
            return;
        }
        op.setSummary(htmlUnescape(op.getSummary()));
        op.setDescription(htmlUnescape(op.getDescription()));
        if (op.getParameters() != null) {
            op.getParameters()
                    .forEach(
                            p -> {
                                if (p != null) {
                                    p.setDescription(htmlUnescape(p.getDescription()));
                                    unescapeSchemaDocText(p.getSchema(), seen);
                                }
                            });
        }
        if (op.getRequestBody() != null) {
            op.getRequestBody().setDescription(htmlUnescape(op.getRequestBody().getDescription()));
            unescapeContentDocText(op.getRequestBody().getContent(), seen);
        }
        if (op.getResponses() != null) {
            op.getResponses()
                    .values()
                    .forEach(
                            r -> {
                                if (r != null) {
                                    r.setDescription(htmlUnescape(r.getDescription()));
                                    unescapeContentDocText(r.getContent(), seen);
                                }
                            });
        }
    }

    private static void unescapeContentDocText(
            io.swagger.v3.oas.models.media.Content content, Set<Schema<?>> seen) {
        if (content == null) {
            return;
        }
        content.values()
                .forEach(
                        mt -> {
                            if (mt != null) {
                                unescapeSchemaDocText(mt.getSchema(), seen);
                            }
                        });
    }

    private static void unescapeSchemaDocText(Schema<?> schema, Set<Schema<?>> seen) {
        if (schema == null || !seen.add(schema)) {
            return;
        }
        schema.setTitle(htmlUnescape(schema.getTitle()));
        schema.setDescription(htmlUnescape(schema.getDescription()));
        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(p -> unescapeSchemaDocText(p, seen));
        }
        unescapeSchemaDocText(schema.getItems(), seen);
        if (schema.getAdditionalProperties() instanceof Schema) {
            unescapeSchemaDocText((Schema<?>) schema.getAdditionalProperties(), seen);
        }
        if (schema.getAllOf() != null) {
            schema.getAllOf().forEach(s -> unescapeSchemaDocText(s, seen));
        }
        if (schema.getAnyOf() != null) {
            schema.getAnyOf().forEach(s -> unescapeSchemaDocText(s, seen));
        }
        if (schema.getOneOf() != null) {
            schema.getOneOf().forEach(s -> unescapeSchemaDocText(s, seen));
        }
        unescapeSchemaDocText(schema.getNot(), seen);
    }

    /**
     * Decodes HTML entities on a resolved {@link CodegenOperation}: its summary
     * and notes (both the escaped {@code notes} and the raw
     * {@code unescapedNotes} that some templates render), every parameter
     * description across the location-specific lists, and each response
     * message. Counterpart to {@link #unescapeSchemaDocText} for operations,
     * applied from {@link #postProcessOperationsWithModels}.
     */
    private static void unescapeOperationDoc(CodegenOperation op) {
        if (op == null) {
            return;
        }
        op.summary = htmlUnescape(op.summary);
        op.notes = htmlUnescape(op.notes);
        op.unescapedNotes = htmlUnescape(op.unescapedNotes);
        unescapeParamDocs(op.allParams);
        unescapeParamDocs(op.pathParams);
        unescapeParamDocs(op.queryParams);
        unescapeParamDocs(op.headerParams);
        unescapeParamDocs(op.cookieParams);
        unescapeParamDocs(op.formParams);
        if (op.bodyParam != null) {
            op.bodyParam.description = htmlUnescape(op.bodyParam.description);
            op.bodyParam.unescapedDescription = htmlUnescape(op.bodyParam.unescapedDescription);
        }
        if (op.responses != null) {
            op.responses.forEach(
                    r -> {
                        if (r != null) {
                            r.message = htmlUnescape(r.message);
                        }
                    });
        }
    }

    private static void unescapeParamDocs(List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        params.forEach(
                p -> {
                    if (p != null) {
                        p.description = htmlUnescape(p.description);
                        p.unescapedDescription = htmlUnescape(p.unescapedDescription);
                    }
                });
    }

    /**
     * Whether a schema admits null: by {@code nullable: true}, or by a {@code null} member of its
     * type list, which the OAS 3.1 normaliser has not yet folded into the flag.
     *
     * @param schema the schema
     * @return whether the schema is nullable
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static boolean declaresNull(final Schema schema) {
        final Set<String> types = schema.getTypes();
        return Boolean.TRUE.equals(schema.getNullable())
                || (types != null && types.contains("null"));
    }

    /**
     * Whether a schema is an array or map that admits null: it has items or additional properties
     * and a {@code null} in its type list (or {@code nullable: true}).
     *
     * @param p the schema
     * @return whether the schema is a nullable container
     */
    @SuppressWarnings("rawtypes")
    static boolean isNullableContainer(final Schema p) {
        return declaresNull(p)
                && (p.getItems() != null || p.getAdditionalProperties() instanceof Schema);
    }

    /**
     * Gives an OAS 3.1 nullable container ({@code type: [object, "null"]} or
     * {@code [array, "null"]}) its real kind. The base codegen flags such a property as the
     * untyped any-type with no collection kind and no element type, so its declaration lost its
     * collection and its null. The kind and the element type follow the schema.
     *
     * @param property the container property
     * @param p the property's schema
     */
    @SuppressWarnings("rawtypes")
    private void markNullableContainer(final CodegenProperty property, final Schema p) {
        property.isContainer = true;
        property.isNullable = true;
        property.isAnyType = false;
        if (!property.isArray && !property.isMap) {
            if (p.getAdditionalProperties() instanceof Schema) {
                property.isMap = true;
            } else if (p.getItems() != null) {
                property.isArray = true;
            }
        }
        if (property.items == null) {
            if (property.isMap) {
                property.items =
                        fromProperty(
                                "additionalPropertiesValue",
                                (Schema) p.getAdditionalProperties(),
                                false,
                                true);
            } else if (property.isArray) {
                property.items = fromProperty("items", p.getItems(), false, false);
            }
        }
    }

    /**
     * Overrides {@link DefaultCodegen#fromProperty} so that named plural
     * examples declared on a schema (OAS 3.1 {@code examples} list or the
     * {@code x-examples} extension on OAS 3.0 schemas) are carried through
     * into a Mustache-iterable list stored at
     * {@code property.vendorExtensions["examples"]}. Templates iterate that
     * list to render per-example docstring blocks (Gap BD).
     */
    @Override
    @SuppressWarnings("rawtypes")
    public CodegenProperty fromProperty(
            String name, Schema p, boolean required, boolean schemaIsFromAdditionalProperties) {
        // Only the outermost call names the model's property; an array's item or a nested
        // inline schema is built inside it and names something else.
        final boolean outermost = propertyDepth == 0;
        if (outermost) {
            forgetCachedProperties();
        }
        propertyDepth++;
        namingProperty = outermost;
        if (outermost) {
            propertyNamed = false;
        }
        CodegenProperty property;
        try {
            property = super.fromProperty(name, p, required, schemaIsFromAdditionalProperties);
        } finally {
            propertyDepth--;
            namingProperty = false;
        }
        if (outermost && !propertyNamed) {
            property = resolveCachedPropertyName(name, property);
        }
        renameMemberNamedLikeItsType(property);
        capturePropertyPluralExamples(property, p);
        applyConstAsSingleValueEnum(property, p);
        resolveEnumOfProperty(property, p);
        captureRefSiblingDefault(property, p);
        recordEnumDefaultWire(property, p);
        if (p != null && isNullableContainer(p)) {
            markNullableContainer(property, p);
        }
        if (property.isContainer) {
            /* D225: an array or map default is a real default, unlike the empty collection
             * some languages hand back for every container. An element that is an inline enum
             * needs the codegen property to name its member, so it is rendered here. */
            final String literal = toContainerDefaultValue(p, property);
            if (literal != null) {
                property.defaultValue = containerDefaultLiteral(literal);
                property.vendorExtensions.put("containerDefault", true);
            }
        }
        if (p != null && property.isContainer && itemsAreUnion(p)) {
            /* A validator of an array of unions must not expect each element to be a model. */
            property.vendorExtensions.put("unionItems", true);
            if (property.items != null) {
                property.items.vendorExtensions.put("isUnionItem", true);
            }
        }
        if (property.isContainer) {
            return property;
        }
        if (p != null) {
            /* D235: a union default is the one branch the value matches, wrapped as the union.
             * The normaliser moves an inline union into a component, so the property is then a
             * $ref whose default is the component's own, unless the property sets its own. */
            final Schema union = p.get$ref() == null ? p
                    : this.openAPI == null ? null
                    : ModelUtils.getSchema(this.openAPI, ModelUtils.getSimpleRef(p.get$ref()));
            final Object value = p.getDefault() != null ? p.getDefault()
                    : union == null ? null : union.getDefault();
            if (union != null && value != null && !unionVariants(union).isEmpty()) {
                final String literal = unionLiteral(union, plainDefault(value), property.dataType);
                if (literal != null) {
                    property.defaultValue = literal;
                    property.vendorExtensions.put("unionDefault", true);
                }
            }
        }
        return property;
    }


    /** Whether the items of an array schema are a union, inline or referenced (D235). */
    @SuppressWarnings("rawtypes")
    private boolean itemsAreUnion(final Schema container) {
        final Schema items;
        if (ModelUtils.isArraySchema(container)) {
            items = ModelUtils.getSchemaItems(container);
        } else if (ModelUtils.isMapSchema(container)
                && container.getAdditionalProperties() instanceof Schema) {
            items = (Schema) container.getAdditionalProperties();
        } else {
            return false;
        }
        if (items == null) {
            return false;
        }
        final Schema resolved = items.get$ref() == null ? items
                : this.openAPI == null ? null
                : ModelUtils.getSchema(this.openAPI, ModelUtils.getSimpleRef(items.get$ref()));
        return resolved != null && !unionVariants(resolved).isEmpty();
    }

    /**
     * Carries the default of a {@code $ref}'d property onto it, which the base
     * class loses because it resolves the reference first (D60). The default
     * is the one written next to the {@code $ref} (an OAS 3.1 sibling keyword)
     * or, when there is none and the target is an enum, the default the enum
     * component declares itself; the property's own default wins. Surfaces
     * {@code vendorExtensions["siblingDefault"]} (the wire value as text),
     * {@code ["siblingDefaultIsEnum"]} and, for a referenced string enum,
     * {@code ["siblingDefaultEnumType"]} (the model name) and
     * {@code ["siblingDefaultEnumVar"]} (the generated member name). The
     * property's own {@code defaultValue} is left alone, so a template uses
     * these only where the base class left no default.
     */
    @SuppressWarnings("rawtypes")
    private void captureRefSiblingDefault(CodegenProperty property, Schema p) {
        if (property == null || p == null) {
            return;
        }
        // By the time a property reaches here the parser and normaliser have usually moved the
        // $ref into a one-element allOf and left the sibling default on the wrapper, so both
        // spellings are the same schema.
        String ref = p.get$ref();
        if (ref == null && p.getAllOf() != null && p.getAllOf().size() == 1) {
            final Object only = p.getAllOf().get(0);
            if (only instanceof Schema) {
                ref = ((Schema) only).get$ref();
            }
        }
        if (ref == null) {
            return;
        }
        final String refName = ModelUtils.getSimpleRef(ref);
        final Schema target = this.openAPI == null ? null : ModelUtils.getSchema(this.openAPI, refName);
        final boolean isEnum = target != null && target.getEnum() != null && !target.getEnum().isEmpty();
        Object declared = p.getDefault();
        if (declared == null && isEnum && target != null) {
            declared = target.getDefault();
        }
        if (declared == null) {
            return;
        }
        final String wire = String.valueOf(declared);
        property.vendorExtensions.put("siblingDefault", wire);
        property.vendorExtensions.put("siblingDefaultIsEnum", isEnum);
        if (isEnum) {
            property.vendorExtensions.put("siblingDefaultEnumType", toModelName(refName));
            property.vendorExtensions.put("siblingDefaultEnumFile", toModelFilename(refName));
            property.vendorExtensions.put(
                    "siblingDefaultEnumVar", enumMemberName(target, wire, "String"));
        }
    }

    /**
     * Translates OpenAPI 3.1 {@code const} schemas into the existing
     * single-value enum codepath. Upstream {@link DefaultCodegen}
     * acknowledges {@code const} is unsupported (see its own warning:
     * "Maybe it's a const (not yet supported) in openapi v3.1 spec.");
     * this hook fills the gap by treating a property with a non-null
     * {@code const} value as a one-element enum. The default value is
     * set to the const so language templates render an immutable field
     * initialized to the only allowed value (Gap AY).
     */
    @SuppressWarnings("rawtypes")
    private static void applyConstAsSingleValueEnum(CodegenProperty property, Schema p) {
        if (property == null || p == null) {
            return;
        }
        final Object constValue = p.getConst();
        if (constValue == null) {
            return;
        }
        if (property.isEnum || (property._enum != null && !property._enum.isEmpty())) {
            return;
        }
        final String stringValue = String.valueOf(constValue);
        final List<String> enumValues = new ArrayList<>();
        enumValues.add(stringValue);
        property._enum = enumValues;
        property.isEnum = true;
        property.isInnerEnum = true;
        final Map<String, Object> allowableValues = new HashMap<>();
        final List<Object> values = new ArrayList<>();
        values.add(constValue);
        allowableValues.put("values", values);
        property.allowableValues = allowableValues;
        if (property.defaultValue == null) {
            property.defaultValue = stringValue;
        }
        property.vendorExtensions.put("enumDefaultWire", stringValue);
    }

    /**
     * Keeps the wire text of an enum property's declared default in {@code enumDefaultWire}, so the
     * default is matched to its member by value and not by the text a language happened to render.
     * A default written next to a {@code $ref} is the one {@link #captureRefSiblingDefault} found;
     * otherwise the property's own default is used.
     */
    @SuppressWarnings("rawtypes")
    private static void recordEnumDefaultWire(final CodegenProperty property, @Nullable final Schema p) {
        if (property == null) {
            return;
        }
        Object wire = property.vendorExtensions.get("siblingDefault");
        if (wire == null && p != null) {
            wire = p.getDefault();
        }
        if (wire == null && p != null && p.getConst() != null) {
            wire = p.getConst();
        }
        if (wire == null && p != null && p.getEnum() != null && p.getEnum().size() == 1) {
            // The parser turns a const into a one-value enum, so that value is the const's default.
            wire = p.getEnum().get(0);
        }
        if (wire != null) {
            property.vendorExtensions.put("enumDefaultWire", String.valueOf(wire));
        }
    }

    /**
     * Gives each non-string enum property with a declared default the enum member that default names,
     * written as {@code datatypeWithEnum.Member} the way the string enum default already is. The member
     * is matched by value (a default {@code 1} names the member {@code 1.0} of a number enum). A default
     * that names no member is dropped, since no member could represent it. A string enum keeps the
     * default upstream gave it.
     */
    private void resolveNonStringEnumDefaults(final CodegenModel model) {
        resolveNonStringEnumDefaults(model.vars);
        resolveNonStringEnumDefaults(model.allVars);
        resolveNonStringEnumDefaults(model.requiredVars);
        resolveNonStringEnumDefaults(model.optionalVars);
    }

    private void resolveNonStringEnumDefaults(final List<CodegenProperty> props) {
        for (final CodegenProperty prop : props) {
            if (!prop.isEnum || !isNonStringEnum(prop)
                    || !(prop.vendorExtensions.get("enumDefaultWire") instanceof String)) {
                continue;
            }
            final String wire = (String) prop.vendorExtensions.get("enumDefaultWire");
            final String member = enumMemberForWireValue(prop, wire);
            prop.defaultValue = member == null ? null : prop.datatypeWithEnum + "." + member;
            if (member != null) {
                prop.vendorExtensions.put("enumDefaultMember", member);
            }
        }
    }

    /** Whether an enum property's values resolved to a kind other than string (number, integer, boolean). */
    private static boolean isNonStringEnum(final CodegenProperty prop) {
        return prop.vendorExtensions.get("enumValueKind") instanceof String
                && EnumValueKind.valueOf((String) prop.vendorExtensions.get("enumValueKind"))
                        != EnumValueKind.STRING;
    }

    /**
     * The enumVars key a language's enum declaration prints as the member's identifier. Most languages
     * declare {@code name}; a language that declares another spelling overrides this, or declares
     * it in its model descriptor.
     */
    protected String enumMemberIdentifierKey() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.enumMemberSpelling() == ModelDescriptor.EnumMemberSpelling.LOWER_CASE
                ? "nameLowercase" : "name";
    }

    /** The identifier of the member whose wire value equals {@code wire} under the property's kind, or null. */
    @SuppressWarnings("unchecked")
    @Nullable
    private String enumMemberForWireValue(final CodegenProperty prop, final String wire) {
        if (prop.allowableValues == null) {
            return null;
        }
        final List<Map<String, Object>> members;
        if (prop.allowableValues.get("enumVars") instanceof List) {
            members = (List<Map<String, Object>>) prop.allowableValues.get("enumVars");
        } else if (prop.allowableValues.get("values") instanceof List) {
            /* A const is built with its values only: name its one member as enumMemberName would. */
            members = buildEnumVars((List<Object>) prop.allowableValues.get("values"), prop.dataType);
            postProcessEnumVars(members);
        } else {
            return null;
        }
        for (final Object entry : members) {
            if (entry instanceof Map && ((Map<String, Object>) entry).get("wire") != null
                    && sameEnumMember(prop, String.valueOf(((Map<String, Object>) entry).get("wire")), wire)) {
                return String.valueOf(((Map<String, Object>) entry).get(enumMemberIdentifierKey()));
            }
        }
        return null;
    }

    /**
     * Post-processes operations after all models are resolved.
     * Strips global-level auth from individual operations to
     * avoid redundant auth injection, injects tag metadata for
     * API-level documentation, and builds structured server
     * type definitions for per-operation server overrides.
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        objs = super.postProcessOperationsWithModels(objs, allModels);
        applyWireLiteralsToOperations(objs);
        copyMediaVariantFields();
        capturePaginationModels(allModels);
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations != null) {
            final String classname = (String) operations.get("classname");
            if (classname != null) {
                final String groupName = deriveClientPropertyName(classname);
                operations.put("clientPropertyName", clientPropertyName(groupName));
                // The accessor suffix of the client interface (getPet): the property name with
                // its first letter upper-cased, computed here because a template cannot do it.
                operations.put(
                        "clientAccessorSuffix",
                        groupName.isEmpty()
                                ? groupName
                                : Character.toUpperCase(groupName.charAt(0))
                                        + groupName.substring(1));
            }
            injectTagMetadata(operations);
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            // An inline enum on a parameter carries the upstream sentinel too (D200: no
            // enum has a catch-all member), so strip it like the model enums.
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    for (final List<CodegenParameter> params :
                            Arrays.asList(
                                    op.allParams, op.queryParams, op.pathParams,
                                    op.headerParams, op.cookieParams, op.formParams,
                                    op.requiredParams, op.optionalParams)) {
                        if (params == null) {
                            continue;
                        }
                        for (final CodegenParameter param : params) {
                            stripGhostEnumFromAllowableValues(param.allowableValues);
                            if (param.items != null) {
                                stripGhostEnumFromAllowableValues(param.items.allowableValues);
                            }
                        }
                    }
                }
            }
            // Decode HTML entities in operation doc text here, not in
            // preprocessOpenAPI: the Zitadel index.json $refs its path items, so
            // operations are not inline on the OpenAPI object at preprocess time
            // (only component schemas are, which is why models come out clean).
            // By this stage openapi-generator has resolved the refs and built the
            // CodegenOperation objects, so this is the funnel that actually
            // reaches every API doc comment. See preprocessOpenAPI for the why.
            if (ops != null) {
                ops.forEach(AbstractBetterCodegen::unescapeOperationDoc);
            }
            boolean anyOpHasAuth = false;
            // Whether any operation in this API class emits the no-auth sentinel
            // (an explicit `security: []` op — hasAuthMethods false AND
            // securityNone true). Templates gate the sentinel import on this so a
            // class whose operations are all secured or inherited-global never
            // imports an unused sentinel (an error under strict linters such as
            // eslint no-unused-vars). Mirrors the per-op gate in the api template.
            boolean anySecurityNoneOp = false;
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    if (globalAuthOperationIds.contains(op.operationId)) {
                        op.authMethods = null;
                        op.hasAuthMethods = false;
                    }
                    if (op.hasAuthMethods) {
                        anyOpHasAuth = true;
                    }
                    if (!op.hasAuthMethods
                            && op.vendorExtensions != null
                            && Boolean.TRUE.equals(
                                    decoratorMap(op.vendorExtensions, OP_DECORATOR_NS)
                                            .get("securityNone"))) {
                        anySecurityNoneOp = true;
                    }
                }
            }
            objs.put("hasAnyAuthMethods", anyOpHasAuth);
            objs.put("hasAnySecurityNoneOp", anySecurityNoneOp);
            if (ops != null) {
                enrichOperationServers(ops, operations);
                generateOptionsFilesForOps(ops, objs);
                // Gap BD: surface plural examples on parameters for docstrings
                for (final CodegenOperation op : ops) {
                    capturePluralExamplesForParameters(op.allParams);
                    capturePluralExamplesForParameters(op.pathParams);
                    capturePluralExamplesForParameters(op.queryParams);
                    capturePluralExamplesForParameters(op.headerParams);
                    capturePluralExamplesForParameters(op.cookieParams);
                    capturePluralExamplesForParameters(op.formParams);
                    if (op.bodyParam != null) {
                        capturePluralExamplesForParameters(
                                Collections.singletonList(op.bodyParam));
                    }
                }
                // Decorator pass — attaches derived properties to vendorExtensions.
                // Runs AFTER generateOptionsFilesForOps so optionsParamRequired
                // observes the same options-eligible parameter set.
                for (final CodegenOperation op : ops) {
                    populateOperationDecorators(op);
                    // Populate parameter decorators on every parameter list.
                    // OpenAPI-generator stores distinct CodegenParameter copies
                    // in allParams vs queryParams/headerParams/etc.; templates
                    // iterate the location-specific lists, so the decorator must
                    // run on those copies too — not just allParams.
                    populateParameterDecoratorsForList(op.allParams);
                    populateParameterDecoratorsForList(op.queryParams);
                    populateParameterDecoratorsForList(op.headerParams);
                    populateParameterDecoratorsForList(op.pathParams);
                    populateParameterDecoratorsForList(op.formParams);
                    populateParameterDecoratorsForList(op.cookieParams);
                    populateParameterDecoratorsForList(op.bodyParams);
                    if (op.bodyParam != null) {
                        populateParameterDecorators(op.bodyParam);
                    }
                    stampOptionsNullable(op);
                }
            }
            if (ops != null) {
                applyCentralOperationImports(objs, allModels, ops);
            }
            putErrorSchemaImports(objs, ops);
            putPaginationImports(objs, ops);
        }
        cleanupBadImports(objs);

        // Gap 18: Filter primitive/mapped-type imports (Dart)
        if (filtersOperationImports()) {
            @SuppressWarnings("unchecked")
            final List<Map<String, String>> filteredImports =
                    (List<Map<String, String>>) objs.get("imports");
            if (filteredImports != null) {
                filteredImports.removeIf(imp -> {
                    final String importName = imp.getOrDefault("import", "");
                    final String className =
                            importName.contains(".")
                                    ? importName.substring(importName.lastIndexOf('.') + 1)
                                    : importName;
                    return languageSpecificPrimitives.contains(className)
                            || (typeMapping.containsValue(className)
                                    && !allSdkOwnTypeNames().contains(className))
                            || className.startsWith("List<")
                            || className.equals("List")
                            || className.startsWith("Map<")
                            || className.equals("Map")
                            || className.startsWith("Set<")
                            || className.equals("Set");
                });
            }
        }

        // Gap 26: Remove model imports that appear only in options params (Node)
        if (filtersOptionsOnlyModelImports()) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> opsMapForFilter =
                    (Map<String, Object>) objs.get("operations");
            if (opsMapForFilter != null) {
                @SuppressWarnings("unchecked")
                final List<CodegenOperation> opsForFilter =
                        (List<CodegenOperation>) opsMapForFilter.get("operation");
                if (opsForFilter != null) {
                    final Set<String> optionsOnlyModels = new HashSet<>();
                    final Set<String> nonOptionsModels = new HashSet<>();
                    for (final CodegenOperation op : opsForFilter) {
                        final List<CodegenParameter> optParams = collectOptionsParams(op);
                        final Set<String> optParamNames = new HashSet<>();
                        for (final CodegenParameter p : optParams) {
                            optParamNames.add(p.paramName);
                            addModelBaseTypeToSet(optionsOnlyModels, p);
                        }
                        if (op.allParams != null) {
                            for (final CodegenParameter p : op.allParams) {
                                if (!optParamNames.contains(p.paramName)) {
                                    addModelBaseTypeToSet(nonOptionsModels, p);
                                }
                            }
                        }
                        if (op.returnBaseType != null
                                && !languageSpecificPrimitives.contains(op.returnBaseType)) {
                            nonOptionsModels.add(op.returnBaseType);
                        }
                    }
                    optionsOnlyModels.removeAll(nonOptionsModels);
                    if (!optionsOnlyModels.isEmpty()) {
                        @SuppressWarnings("unchecked")
                        final List<Map<String, String>> optImports =
                                (List<Map<String, String>>) objs.get("imports");
                        if (optImports != null) {
                            optImports.removeIf(imp -> {
                                final String cn = imp.getOrDefault(
                                        "className", imp.getOrDefault("classname", ""));
                                return optionsOnlyModels.contains(cn);
                            });
                        }
                    }
                }
            }
        }

        // Gap 19: Operation type-substring / server / cookie / query-content flags (Go)
        applyOperationContextFlags(objs);

        return objs;
    }

    /**
     * Brings the model imports of one operations file in line with the walker: an entry for a
     * model no operation of the file uses is dropped, and a model an operation uses is added.
     * Runs before the error and pagination imports, which add their own entries afterwards.
     */
    @SuppressWarnings("unchecked")
    protected void applyCentralOperationImports(
            final OperationsMap objs, final List<ModelMap> allModels, final List<CodegenOperation> ops) {
        final Set<String> known = new TreeSet<>();
        for (final ModelMap modelMap : allModels) {
            known.add(modelMap.getModel().classname);
        }
        final Set<String> names = new TreeSet<>();
        for (final CodegenOperation op : ops) {
            names.addAll(referencedModelNames(op, known));
        }
        final List<Map<String, String>> imports = new ArrayList<>();
        final Set<String> present = new HashSet<>();
        final List<Map<String, String>> existing = (List<Map<String, String>>) objs.get("imports");
        for (final Map<String, String> entry
                : Objects.requireNonNullElse(existing, List.<Map<String, String>>of())) {
            final String classname = entry.get("classname");
            if (classname != null && known.contains(classname) && !names.contains(classname)) {
                continue;
            }
            // The upstream generator takes a library type the language did not map for a model.
            if (classname != null && !known.contains(classname)
                    && toModelImport(classname).equals(entry.get("import"))) {
                continue;
            }
            imports.add(entry);
            if (classname != null) {
                present.add(classname);
            }
        }
        for (final String name : names) {
            if (!present.contains(name)) {
                final String mapping = importMapping().get(name);
                final Map<String, String> entry = new LinkedHashMap<>();
                entry.put("import", mapping != null ? mapping : toModelImport(name));
                entry.put("classname", name);
                imports.add(entry);
            }
        }
        imports.sort(Comparator.comparing(entry -> entry.getOrDefault("classname", "")));
        objs.put("imports", imports);
    }

    /**
     * Applies the declarative operation context flags declared by
     * {@link #getOperationContextFlags()} to the operations map.
     * Supports four key forms: {@code "type:<substr>"}, {@code "servers"},
     * {@code "cookieParams"}, and {@code "queryContent"}.
     */
    @SuppressWarnings("unchecked")
    private void applyOperationContextFlags(OperationsMap objs) {
        final Map<String, String> flags = getOperationContextFlags();
        if (flags.isEmpty()) {
            return;
        }

        final Map<String, Object> opsMap = (Map<String, Object>) objs.get("operations");
        if (opsMap == null) {
            return;
        }
        final List<CodegenOperation> ops =
                (List<CodegenOperation>) opsMap.get("operation");
        if (ops == null) {
            return;
        }

        // Track which flags have already been set (avoid redundant writes)
        final Map<String, Boolean> flagState = new HashMap<>();
        for (final String flagName : flags.values()) {
            flagState.put(flagName, false);
        }

        for (final CodegenOperation op : ops) {
            for (final Map.Entry<String, String> entry : flags.entrySet()) {
                final String key = entry.getKey();
                final String flagName = entry.getValue();
                if (flagState.getOrDefault(flagName, false)) {
                    continue; // already set
                }
                if (key.startsWith("type:")) {
                    final String substr = key.substring(5);
                    if (op.returnType != null && op.returnType.contains(substr)) {
                        flagState.put(flagName, true);
                        continue;
                    }
                } else if ("servers".equals(key)) {
                    if (op.servers != null && !op.servers.isEmpty()) {
                        flagState.put(flagName, true);
                        continue;
                    }
                }
                // Per-parameter checks
                if (op.allParams != null) {
                    for (final CodegenParameter p : op.allParams) {
                        if (flagState.getOrDefault(flagName, false)) {
                            break;
                        }
                        if (key.startsWith("type:")) {
                            final String substr = key.substring(5);
                            if (p.dataType != null && p.dataType.contains(substr)) {
                                flagState.put(flagName, true);
                            }
                        } else if ("cookieParams".equals(key)) {
                            if (p.isCookieParam) {
                                flagState.put(flagName, true);
                            }
                        } else if ("queryContent".equals(key)) {
                            if (p.isQueryParam && !p.isDeepObject
                                    && p.getContent() != null
                                    && !p.getContent().isEmpty()) {
                                flagState.put(flagName, true);
                            }
                        }
                    }
                }
            }
        }

        // Write set flags to objs
        for (final Map.Entry<String, Boolean> entry : flagState.entrySet()) {
            if (entry.getValue()) {
                objs.put(entry.getKey(), true);
            }
        }
    }

    /**
     * Puts the operations map of the API group with the given class name under {@code key}, so a
     * supporting test written against one group renders that group's fake and nothing else. Nothing
     * is put when the spec has no such group.
     */
    @SuppressWarnings("unchecked")
    protected static void putGroupOperations(
            final Map<String, Object> objs, final String classname, final String key) {
        final Object apiInfo = objs.get("apiInfo");
        if (!(apiInfo instanceof Map)) {
            return;
        }
        final Object apis = ((Map<String, Object>) apiInfo).get("apis");
        if (!(apis instanceof List)) {
            return;
        }
        for (final Object api : (List<Object>) apis) {
            final Object operations = ((Map<String, Object>) api).get("operations");
            if (operations instanceof Map
                    && classname.equals(((Map<String, Object>) operations).get("classname"))) {
                objs.put(key, operations);
                return;
            }
        }
    }

    /**
     * Lists a require path once. An operation tagged with two groups is generated
     * into both, so its Options file is visited twice and must not be required twice.
     */
    static void addRequirePath(final List<String> reqPaths, @Nullable final String requirePath) {
        if (requirePath != null && !reqPaths.contains(requirePath)) {
            reqPaths.add(requirePath);
        }
    }

    /**
     * Iterates operations in a tag, generates per-operation Options
     * files for those with query/header/form/cookie params, and
     * injects import metadata into the operations context so the
     * API template can emit the correct import statements.
     */
    @SuppressWarnings("unchecked")
    private void generateOptionsFilesForOps(
            List<CodegenOperation> ops, Map<String, Object> objs) {
        final List<Map<String, String>> optionsImports = new ArrayList<>();
        for (final CodegenOperation op : ops) {
            // A paged operation's Options object can copy itself, so the detector runs before the file is
            // written (it needs the stream decorators, so those are computed here too).
            if (op.vendorExtensions == null) {
                op.vendorExtensions = new HashMap<>();
            }
            final Map<String, Object> early = decoratorMap(op.vendorExtensions, OP_DECORATOR_NS);
            populateStreamDecorators(op, early);
            populatePaginationDecorators(op, early);
            // The documentation type of every parameter is computed before the Options file is
            // rendered, so the Options template prints vendorExtensions.docType (#303, #304).
            computeDocTypesOfParameters(op);
            // The Options template of a language reads the parameter decorators
            // (a required nullable parameter is typed as nullable), so they are
            // attached to the location lists before the file is rendered.
            populateParameterDecoratorsForList(op.queryParams);
            populateParameterDecoratorsForList(op.headerParams);
            populateParameterDecoratorsForList(op.formParams);
            populateParameterDecoratorsForList(op.cookieParams);
            final List<CodegenParameter> optionsParams = collectOptionsParams(op);
            // Authed operations always get an Options class minted (even with
            // no query/header/form/cookie params) because the class carries
            // the optional per-operation `auth` field.
            if (optionsParams.isEmpty()
                    && !op.hasAuthMethods
                    && !mintsOptionsForEveryOperation()) {
                continue;
            }
            // Whether any Options-class field is required is exposed to
            // templates via the operation decorator's
            // {@code vendorExtensions.op.optionsParamRequired} flag (populated
            // by {@link #populateOperationDecorators}). Templates use it to
            // drop the trailing {@code ?} / {@code = nil} sigil and force the
            // caller to pass an Options instance (compile-time check).
            final String className =
                    operationTypeName(op) + "Options";
            final String content = generateOptionsFileContent(op, optionsParams, className);
            if (content == null) {
                continue;
            }
            final String filePath = getOptionsFilePath(op.operationId, className);
            writeFile(filePath, content);
            postProcessFile(Path.of(filePath).toFile(), "source");

            final Map<String, String> meta = new HashMap<>();
            meta.put("optionsClassName", className);
            meta.put("optionsFilePath", filePath);
            accumulatedOptionsFiles.add(meta);

            final Map<String, String> importMeta = new HashMap<>();
            importMeta.put("optionsClassName", className);
            final NamingConvention fc = getFilenameCasing();
            importMeta.put("optionsFileName", fc != null ? fc.apply(className) : className);
            optionsImports.add(importMeta);

            enrichOptionsMetadata(meta, op.operationId, className);

            // Expose to supporting-file templates (rendered after all API tags).
            additionalProperties.put("hasAnyOptionsClasses", true);
            @SuppressWarnings("unchecked")
            List<String> reqPaths = (List<String>) additionalProperties
                    .computeIfAbsent("optionsRequires", k -> new ArrayList<String>());
            addRequirePath(reqPaths, meta.get("requirePath"));
        }
        if (!optionsImports.isEmpty()) {
            objs.put("optionsImports", optionsImports);
        }
    }

    /**
     * Removes imports that reference invalid class names such
     * as camelCase inline schema names generated for oneOf
     * variants. Identifies the class name by extracting the
     * segment after the last space (Python-style) or last dot
     * (Java-style), then removes entries whose class name
     * starts with a lowercase letter.
     */
    @SuppressWarnings("unchecked")
    private static void cleanupBadImports(OperationsMap objs) {
        final List<Map<String, String>> imports =
                (List<Map<String, String>>) objs.get("imports");
        if (imports == null) {
            return;
        }
        imports.removeIf(
                imp -> {
                    final String importLine = imp.get("import");
                    if (importLine == null) {
                        return false;
                    }
                    final int lastSpace = importLine.lastIndexOf(' ');
                    final String className;
                    if (lastSpace >= 0) {
                        className = importLine.substring(lastSpace + 1);
                    } else {
                        final int lastDot = importLine.lastIndexOf('.');
                        className =
                                lastDot >= 0
                                        ? importLine.substring(lastDot + 1)
                                        : importLine;
                    }
                    return !className.isEmpty() && Character.isLowerCase(className.charAt(0));
                });
    }

    /**
     * Builds structured server type definitions for operations
     * that declare per-operation servers. Populates
     * {@code serverTypeDefs} and {@code hasServerTypeDefs}
     * in the operations map so templates can generate typesafe
     * server selection types with variant names and variables.
     *
     * <p>Naming is computed once here so every language gets legal, unique
     * names. A variant is named after its description in PascalCase, or
     * {@code Server<index>} when that is empty, does not start with a
     * letter, or repeats an earlier variant's name or a variable's type
     * name. A variable enum keeps the plain {@code enumTypeName}
     * ({@code Region}) when its variable name occurs in one variant of the
     * operation; when it occurs in two or more, each variant's enum is
     * {@code <VariantName><Var>} ({@code MirrorRegion}), because the value
     * sets may differ and are never merged. Each enum is also listed once
     * in {@code serverEnums}. Enum constant names are legal upper-snake
     * identifiers ({@code a&b} is {@code A_B}, {@code it's} is
     * {@code IT_S}), unique within the enum; {@code literal} is the
     * value as this language's quoted string literal.
     */
    @SuppressWarnings("unchecked")
    void enrichOperationServers(
            List<CodegenOperation> ops, Map<String, Object> operations) {
        final List<Map<String, Object>> serverTypeDefs = new ArrayList<>();
        for (final CodegenOperation op : ops) {
            if (op.servers == null || op.servers.isEmpty()) {
                continue;
            }
            final Map<String, Object> typeDef = new HashMap<>();
            typeDef.put("operationId", op.operationId);
            typeDef.put("serverTypeName", operationTypeName(op) + "Server");

            final Map<String, Integer> enumVarUses = new HashMap<>();
            final Set<String> plainTypeNames = new HashSet<>();
            for (final CodegenServer server : op.servers) {
                for (final CodegenServerVariable v :
                        Optional.ofNullable(server.variables).orElse(List.of())) {
                    if (v.enumValues != null && !v.enumValues.isEmpty()) {
                        enumVarUses.merge(v.name, 1, Integer::sum);
                        plainTypeNames.add(NamingConvention.PASCAL_CASE.apply(v.name));
                    }
                }
            }

            final List<Map<String, Object>> variants = new ArrayList<>();
            final List<Map<String, Object>> serverEnums = new ArrayList<>();
            final Set<String> variantNames = new HashSet<>();
            for (int i = 0; i < op.servers.size(); i++) {
                final CodegenServer server = op.servers.get(i);
                final Map<String, Object> variant = new HashMap<>();

                final String variantName =
                        serverVariantName(server.description, i, variantNames, plainTypeNames);
                variantNames.add(variantName);
                variant.put("variantName", variantName);
                variant.put("variantNameLower", NamingConvention.CAMEL_CASE.apply(variantName));
                variant.put("url", server.url);
                variant.put("description", server.description);
                variant.put(
                        "hasDescription",
                        Optional.ofNullable(server.description)
                                .filter(d -> !d.isBlank())
                                .isPresent());
                final boolean hasVars =
                        Optional.ofNullable(server.variables)
                                .filter(v -> !v.isEmpty())
                                .isPresent();
                variant.put("hasVariables", hasVars);

                if (hasVars) {
                    final List<Map<String, Object>> vars = new ArrayList<>();
                    for (final CodegenServerVariable v : server.variables) {
                        final Map<String, Object> varMap = new HashMap<>();
                        final String pascalName = NamingConvention.PASCAL_CASE.apply(v.name);
                        varMap.put("name", v.name);
                        varMap.put("camelName", NamingConvention.CAMEL_CASE.apply(v.name));
                        varMap.put("pascalName", pascalName);
                        varMap.put("snakeName", NamingConvention.SNAKE_CASE.apply(v.name));
                        varMap.put("defaultValue", v.defaultValue);
                        final boolean hasEnum =
                                Optional.ofNullable(v.enumValues)
                                        .filter(e -> !e.isEmpty())
                                        .isPresent();
                        varMap.put("hasEnumValues", hasEnum);
                        if (hasEnum) {
                            final String enumTypeName =
                                    enumVarUses.getOrDefault(v.name, 0) > 1
                                            ? variantName + pascalName
                                            : pascalName;
                            varMap.put("enumTypeName", enumTypeName);
                            final List<Map<String, String>> enumVals = new ArrayList<>();
                            for (final String e : v.enumValues) {
                                final Map<String, String> ev = new HashMap<>();
                                ev.put("name", serverEnumConstantName(e));
                                ev.put("value", e);
                                ev.put("literal", toServerEnumLiteral(e));
                                enumVals.add(ev);
                            }
                            dedupeEnumNames(enumVals, "name");
                            // Precomputed lowercase form so templates can use
                            // {{nameLowercase}} instead of invoking
                            // {{#lambda.lowercase}}{{name}}{{/lambda.lowercase}}.
                            for (final Map<String, String> ev : enumVals) {
                                ev.put("nameLowercase", String.valueOf(ev.get("name")).toLowerCase(Locale.ROOT));
                            }
                            varMap.put("enumValues", enumVals);
                            final Map<String, Object> serverEnum = new HashMap<>(varMap);
                            serverEnum.put("typeName", enumTypeName);
                            serverEnum.put("variantName", variantName);
                            serverEnums.add(serverEnum);
                        }
                        vars.add(varMap);
                    }
                    variant.put("serverVariables", vars);
                }
                variants.add(variant);
            }
            typeDef.put("variants", variants);
            typeDef.put("serverEnums", serverEnums);
            typeDef.put("hasServerEnums", !serverEnums.isEmpty());
            typeDef.put("multipleVariants", variants.size() > 1);
            serverTypeDefs.add(typeDef);
        }

        operations.put("serverTypeDefs", serverTypeDefs);
        operations.put("hasServerTypeDefs", !serverTypeDefs.isEmpty());
    }

    /**
     * Names a server variant: the PascalCase of its description, falling
     * back to {@code Server<index>} when that is empty, does not start with
     * a letter, or equals an earlier variant's name or an enum type name of
     * the operation; the index is appended again while the fallback still
     * collides.
     *
     * @param description the server description, may be {@code null}
     * @param index the server's position in the operation's list
     * @param earlier the names of the earlier variants
     * @param typeNames the plain enum type names of the operation
     * @return a legal, unique variant name
     */
    static String serverVariantName(
            @Nullable String description, int index, Set<String> earlier, Set<String> typeNames) {
        final String fromDescription =
                description == null || description.isBlank()
                        ? ""
                        : NamingConvention.PASCAL_CASE.apply(
                                description.replaceAll("[^a-zA-Z0-9]+", "_").trim());
        if (!fromDescription.isEmpty()
                && Character.isLetter(fromDescription.charAt(0))
                && !earlier.contains(fromDescription)
                && !typeNames.contains(fromDescription)) {
            return fromDescription;
        }
        final StringBuilder name = new StringBuilder("Server").append(index);
        while (earlier.contains(name.toString()) || typeNames.contains(name.toString())) {
            name.append(index);
        }
        return name.toString();
    }

    /**
     * Turns a server variable enum value into a legal upper-snake constant
     * name: every run of characters outside {@code [A-Za-z0-9]} becomes one
     * underscore ({@code a&b} is {@code A_B}, {@code it's} {@code IT_S}), a
     * value with no letter or digit takes {@link #emptyIdentifierFallback},
     * and a name that starts with a number gets the letter {@code N}.
     *
     * @param value the raw enum value
     * @return the constant name (not yet unique within its enum)
     */
    static String serverEnumConstantName(String value) {
        final String cleaned =
                value.replaceAll("[^A-Za-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (cleaned.isEmpty()) {
            return value.isEmpty() ? "EMPTY" : emptyIdentifierFallback(value);
        }
        final String name = NamingConvention.UPPER_SNAKE_CASE.apply(cleaned);
        return Character.isDigit(name.charAt(0)) ? "N" + name : name;
    }

    /**
     * Returns a server variable enum value as this language's quoted string
     * literal, with the same escaping as a string enum constant (see
     * {@link #escapeEnumStringValue} and {@link #quoteEnumValue}), so a
     * template can emit {@code {{{literal}}}} without any further escaping.
     *
     * @param value the raw enum value
     * @return the quoted literal
     */
    protected String toServerEnumLiteral(String value) {
        if (modelDescriptor() != null && modelDescriptor().enumValuesQuotedByTemplate()) {
            return modelDescriptor().stringLiteral(value);
        }
        return quoteEnumValue(escapeEnumStringValue(value));
    }

    /**
     * Names the client's field for one API group. A group named by a reserved word (the "default"
     * tag) cannot be a field name, so the field takes the language's escaped spelling; the accessor
     * keeps the plain name.
     *
     * @param groupName the group's name in the language's variable casing
     * @return the field name
     */
    protected String clientPropertyName(final String groupName) {
        return isReservedWord(groupName) ? escapeReservedWord(groupName) : groupName;
    }

    /**
     * Derives a property name for the API client instance from
     * the API class name by stripping the "Api" suffix and
     * applying {@link #getVarCasing()}. Used in client facades
     * that expose each API group as a named property.
     */
    protected String deriveClientPropertyName(String apiClassName) {
        final String name = apiClassName.replaceAll("Api$", "");
        return name.isEmpty() ? getVarCasing().apply("api") : getVarCasing().apply(name);
    }

    /** Puts a non-blank tag carrier value under {@code key}, HTML entities decoded. */
    private static void putTagCarrier(
            final Tag tag, final String carrier, final String key, final Map<String, Object> operations) {
        final Object value = tag.getExtensions() == null ? null : tag.getExtensions().get(carrier);
        if (value instanceof String && !((String) value).isBlank()) {
            operations.put(key, htmlUnescape(((String) value).trim()));
        }
    }

    /**
     * Injects tag description and external documentation into
     * the operations template context so API class-level
     * Javadoc or docstrings can render the tag metadata from
     * the OpenAPI spec. All operations in a group share the
     * same tag, so the first operation's tag is used to look
     * up the description and external docs, and the OpenAPI 3.2
     * tag summary, parent and kind (D157).
     */
    @SuppressWarnings("unchecked")
    private void injectTagMetadata(Map<String, Object> operations) {
        if (openAPI == null || openAPI.getTags() == null) {
            return;
        }
        final List<CodegenOperation> ops =
                (List<CodegenOperation>) operations.get("operation");
        if (ops == null || ops.isEmpty()) {
            return;
        }
        final String tagName =
                Optional.ofNullable(ops.get(0).tags)
                        .filter(t -> !t.isEmpty())
                        .map(t -> t.get(0).getName())
                        .orElse(null);
        if (tagName == null) {
            return;
        }
        for (final Tag tag : openAPI.getTags()) {
            if (tagName.equals(tag.getName())) {
                Optional.ofNullable(tag.getDescription())
                        .ifPresent(desc -> operations.put("tagDescription", desc));
                // OpenAPI 3.2 nested tags (D157), carried by the 3.2 loader: the summary and
                // the parent are documentation; the kind is handed on for templates as is.
                putTagCarrier(tag, OpenApi32ParserExtension.TAG_SUMMARY, "tagSummary", operations);
                putTagCarrier(tag, OpenApi32ParserExtension.TAG_PARENT, "tagParent", operations);
                putTagCarrier(tag, OpenApi32ParserExtension.TAG_KIND, "tagKind", operations);
                Optional.ofNullable(tag.getExternalDocs())
                        .ifPresent(
                                extDocs -> {
                                    final Map<String, Object> externalDocsMap = new HashMap<>();
                                    externalDocsMap.put("url", extDocs.getUrl());
                                    externalDocsMap.put("description", extDocs.getDescription());
                                    operations.put("tagExternalDocs", externalDocsMap);
                                });
                break;
            }
        }
    }

    /**
     * Builds a response, typing it from its primary media type (D261). Upstream takes the schema of
     * the first declared media type; here the exact {@code application/json}, else the first
     * {@code +json} type, else the first declared type supplies the schema. The copy only reorders the
     * content for this lookup, so the declared media types and the Accept header keep their order.
     */
    @Override
    public CodegenResponse fromResponse(String responseCode, ApiResponse response) {
        final ApiResponse resolved =
                org.openapitools.codegen.utils.ModelUtils.getReferencedApiResponse(openAPI, response);
        if (resolved == null || resolved.getContent() == null || resolved.getContent().size() <= 1) {
            return super.fromResponse(responseCode, response);
        }
        final List<String> types = new ArrayList<>(resolved.getContent().keySet());
        final int primary = MediaTypeVariants.primaryIndex(types);
        if (primary == 0) {
            return super.fromResponse(responseCode, response);
        }
        final io.swagger.v3.oas.models.media.Content content =
                new io.swagger.v3.oas.models.media.Content();
        content.addMediaType(types.get(primary), resolved.getContent().get(types.get(primary)));
        for (final String type : types) {
            if (!type.equals(types.get(primary))) {
                content.addMediaType(type, resolved.getContent().get(type));
            }
        }
        final ApiResponse copy = new ApiResponse();
        copy.setDescription(resolved.getDescription());
        copy.setHeaders(resolved.getHeaders());
        copy.setLinks(resolved.getLinks());
        copy.setExtensions(resolved.getExtensions());
        copy.setContent(content);
        return super.fromResponse(responseCode, copy);
    }

    /**
     * Creates the plain {@link CodegenOperation} of an OpenAPI operation (D261 for the rest). An
     * operation whose request body declares several media types returns the variant that keeps the
     * plain name, and builds one variant for each other type through this method again, so every
     * subclass override applies to each of them; {@link #addOperationToGroup} then adds them next to
     * the plain variant.
     */
    @Override
    public CodegenOperation fromOperation(
            String path, String httpMethod, Operation operation, List<Server> servers) {
        final List<String> types = requestMediaTypes(operation);
        if (types.size() <= 1) {
            return fromSingleOperation(path, httpMethod, operation, servers);
        }
        final List<String> suffixes = MediaTypeVariants.suffixes(types);
        final int plainIndex = MediaTypeVariants.primaryIndex(types);
        final CodegenOperation plain =
                fromSingleOperation(
                        path,
                        httpMethod,
                        restrictToMediaType(operation, types.get(plainIndex), ""),
                        servers);
        final List<MediaVariant> variants = new ArrayList<>();
        for (int i = 0; i < types.size(); i++) {
            if (i == plainIndex) {
                continue;
            }
            final Operation restricted =
                    restrictToMediaType(
                            operation,
                            types.get(i),
                            MediaTypeVariants.rawSuffix(suffixes.get(i)));
            variants.add(new MediaVariant(restricted, this.fromOperation(path, httpMethod, restricted, servers)));
        }
        pendingMediaVariants.put(plain, variants);
        return plain;
    }

    /**
     * Adds the plain variant of an operation to its group, then each of its other media-type variants
     * (D261), which {@link #fromOperation} recorded.
     */
    @Override
    public void addOperationToGroup(
            String tag,
            String resourcePath,
            Operation operation,
            CodegenOperation co,
            Map<String, List<CodegenOperation>> operations) {
        super.addOperationToGroup(tag, resourcePath, operation, co, operations);
        final List<MediaVariant> variants = pendingMediaVariants.remove(co);
        if (variants == null) {
            return;
        }
        for (final MediaVariant variant : variants) {
            super.addOperationToGroup(
                    tag, resourcePath, variant.operation, variant.codegen, operations);
            mediaVariantPlains.put(variant.codegen, co);
        }
    }

    /**
     * Gives each method variant the authentication and tags of its plain variant. The caller sets
     * those on the plain variant after {@link #addOperationToGroup}, so they are copied here.
     */
    private void copyMediaVariantFields() {
        for (final Map.Entry<CodegenOperation, CodegenOperation> entry
                : mediaVariantPlains.entrySet()) {
            final CodegenOperation variant = entry.getKey();
            final CodegenOperation plain = entry.getValue();
            variant.authMethods = plain.authMethods;
            variant.hasAuthMethods = plain.hasAuthMethods;
            variant.tags = plain.tags;
        }
        mediaVariantPlains.clear();
    }

    /** The declared request media types of an operation in declaration order, none when it has no body. */
    private List<String> requestMediaTypes(Operation operation) {
        final List<String> types = new ArrayList<>();
        final io.swagger.v3.oas.models.parameters.RequestBody body = resolvedRequestBody(operation);
        if (body != null && body.getContent() != null) {
            types.addAll(body.getContent().keySet());
        }
        return types;
    }

    @Nullable
    private io.swagger.v3.oas.models.parameters.RequestBody resolvedRequestBody(Operation operation) {
        if (operation.getRequestBody() == null) {
            return null;
        }
        return org.openapitools.codegen.utils.ModelUtils.getReferencedRequestBody(
                openAPI, operation.getRequestBody());
    }

    /**
     * A copy of the operation whose request body declares only {@code mediaType}, with the operation
     * identifier extended by {@code rawSuffix} (empty for the plain variant).
     */
    private Operation restrictToMediaType(Operation operation, String mediaType, String rawSuffix) {
        final io.swagger.v3.oas.models.parameters.RequestBody body =
                Objects.requireNonNull(resolvedRequestBody(operation));
        final io.swagger.v3.oas.models.parameters.RequestBody single =
                new io.swagger.v3.oas.models.parameters.RequestBody();
        single.setDescription(body.getDescription());
        single.setRequired(body.getRequired());
        single.setExtensions(body.getExtensions());
        final io.swagger.v3.oas.models.media.Content content =
                new io.swagger.v3.oas.models.media.Content();
        content.addMediaType(mediaType, body.getContent().get(mediaType));
        single.setContent(content);
        final Operation copy = new Operation();
        copy.setTags(operation.getTags());
        copy.setSummary(operation.getSummary());
        copy.setDescription(operation.getDescription());
        copy.setExternalDocs(operation.getExternalDocs());
        copy.setOperationId(operation.getOperationId() + rawSuffix);
        copy.setParameters(operation.getParameters());
        copy.setRequestBody(single);
        copy.setCallbacks(operation.getCallbacks());
        copy.setResponses(operation.getResponses());
        copy.setDeprecated(operation.getDeprecated());
        copy.setSecurity(operation.getSecurity());
        copy.setServers(operation.getServers());
        copy.setExtensions(operation.getExtensions());
        return copy;
    }

    /** One method variant of an operation with several request media types (D261). */
    private static final class MediaVariant {
        final Operation operation;
        final CodegenOperation codegen;

        MediaVariant(Operation operation, CodegenOperation codegen) {
            this.operation = operation;
            this.codegen = codegen;
        }
    }

    /**
     * Creates a {@link CodegenOperation} from an OpenAPI path
     * operation and tracks whether the operation inherits
     * global security. Operations without explicit security
     * blocks inherit global auth and are recorded so their
     * auth methods can be stripped during post-processing.
     */
    private CodegenOperation fromSingleOperation(
            String path, String httpMethod, Operation operation, List<Server> servers) {
        // D159, D160: a QUERY operation or one of additionalOperations sits in a path item of its
        // own, keyed "<path> <METHOD>", with its method carried on the operation.
        final String declaredMethod = OpenApi32ParserExtension.declaredMethod(operation);
        final String resourcePath =
                declaredMethod == null ? path : OpenApi32ParserExtension.resourcePath(path);
        final String method = declaredMethod == null ? httpMethod : declaredMethod;
        final CodegenOperation op = super.fromOperation(resourcePath, method, operation, servers);
        if (declaredMethod != null) {
            op.httpMethod = declaredMethod;
            if (op.vendorExtensions != null) {
                op.vendorExtensions.remove(OpenApi32ParserExtension.OPERATION_METHOD);
            }
        }
        if (operation.getSecurity() == null) {
            globalAuthOperationIds.add(op.operationId);
        }
        final Map<String, String> summaries =
                responseSummaries.get(method.toUpperCase(Locale.ROOT) + " " + resourcePath);
        if (summaries != null) {
            if (op.vendorExtensions == null) {
                op.vendorExtensions = new HashMap<>();
            }
            final List<String> lines = new ArrayList<>();
            summaries.forEach((code, summary) -> lines.add("Response " + code + ": " + summary));
            decoratorMap(op.vendorExtensions, OP_DECORATOR_NS).put("responseSummaries", lines);
        }
        // No-auth sentinel gate. The sentinel that suppresses the client
        // authenticator must fire ONLY for an EXPLICIT empty security list: an
        // op-level `security: []`, or an explicit-empty global requirement
        // inherited by an op that declares none. An op whose security is merely
        // ABSENT inherits the global requirement and keeps the client-level
        // fallback, so it must never be treated as unauthenticated. Gating on
        // hasAuthMethods conflated the two cases (inherited-global ops have their
        // auth methods stripped in post-processing, see globalAuthOperationIds),
        // which suppressed the client credential on every inherited-auth call.
        if (op.vendorExtensions == null) {
            op.vendorExtensions = new HashMap<>();
        }
        decoratorMap(op.vendorExtensions, OP_DECORATOR_NS)
                .put("securityNone", isSecurityNone(operation, openAPI));
        final List<Map<String, Object>> schemeOrder = securitySchemeOrder(operation, openAPI);
        final Map<String, Object> opDecorator = decoratorMap(op.vendorExtensions, OP_DECORATOR_NS);
        opDecorator.put("securitySchemeOrder", schemeOrder);
        opDecorator.put("hasSecuritySchemes", !schemeOrder.isEmpty());
        final List<Map<String, Object>> alternatives = securityAlternatives(operation, openAPI);
        opDecorator.put("securityAlternatives", alternatives);
        opDecorator.put("hasSecurityAlternatives", !alternatives.isEmpty());
        // #271: the OAuth scopes each accepted scheme requires, for the doc comments and the README.
        final String scopeSummary = scopeSummary(alternatives);
        opDecorator.put("scopeSummary", scopeSummary);
        opDecorator.put("hasScopeSummary", !scopeSummary.isEmpty());
        opDecorator.put("scopesNote", scopeSummary.isEmpty()
                ? "" : "Requires the OAuth scopes " + scopeSummary + ".");
        final List<Map<String, Object>> groups = securityGroups(operation, openAPI);
        opDecorator.put("securityGroups", groups);
        boolean allOf = false;
        for (final Map<String, Object> group : groups) {
            final Object schemes = group.get("schemes");
            if (schemes instanceof List && ((List<?>) schemes).size() > 1) {
                allOf = true;
            }
        }
        opDecorator.put("hasAllOfGroup", allOf);
        // D169: the request body and success response examples.
        final List<Map<String, Object>> examples = operationExamples(operation);
        opDecorator.put("operationExamples", examples);
        opDecorator.put("hasOperationExamples", !examples.isEmpty());
        // D168, D169: description and example of each declared success response header, read
        // from the document so a header reached through $ref keeps them.
        op.vendorExtensions.put("declaredResponseHeaders", declaredResponseHeaders(operation));
        // D170: the vendor extensions the exposedExtensions option names.
        final List<Map<String, Object>> exposed = exposedExtensionsOf(operation);
        opDecorator.put("exposedExtensions", exposed);
        opDecorator.put("hasExposedExtensions", !exposed.isEmpty());
        return op;
    }

    /**
     * D169: the examples of an operation, as rows of {@code heading} ("Request body" or
     * "Response <status>"), {@code summary}, {@code description} and {@code value} (compact
     * JSON or the plain value; an external example's URL). Read from the first media type of
     * the request body and of each 2xx response, from its {@code examples} or else its
     * {@code example}.
     */
    private List<Map<String, Object>> operationExamples(Operation operation) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (operation.getRequestBody() != null) {
            final io.swagger.v3.oas.models.parameters.RequestBody body =
                    org.openapitools.codegen.utils.ModelUtils.getReferencedRequestBody(
                            openAPI, operation.getRequestBody());
            if (body != null) {
                addMediaTypeExamples(rows, "Request body", body.getContent());
            }
        }
        if (operation.getResponses() != null) {
            for (final Map.Entry<String, io.swagger.v3.oas.models.responses.ApiResponse> entry
                    : operation.getResponses().entrySet()) {
                if (!entry.getKey().startsWith("2")) {
                    continue;
                }
                final io.swagger.v3.oas.models.responses.ApiResponse response =
                        org.openapitools.codegen.utils.ModelUtils.getReferencedApiResponse(
                                openAPI, entry.getValue());
                if (response != null) {
                    addMediaTypeExamples(rows, "Response " + entry.getKey(), response.getContent());
                }
            }
        }
        return rows;
    }

    private void addMediaTypeExamples(
            List<Map<String, Object>> rows,
            String heading,
            @Nullable io.swagger.v3.oas.models.media.Content content) {
        if (content == null || content.isEmpty()) {
            return;
        }
        final io.swagger.v3.oas.models.media.MediaType media = content.values().iterator().next();
        if (media == null) {
            return;
        }
        List<Map<String, Object>> found = new ArrayList<>();
        if (media.getExamples() != null && !media.getExamples().isEmpty()) {
            final Map<String, Object> resolved = new LinkedHashMap<>();
            for (final Map.Entry<String, io.swagger.v3.oas.models.examples.Example> e
                    : media.getExamples().entrySet()) {
                io.swagger.v3.oas.models.examples.Example ex = e.getValue();
                if (ex != null && ex.get$ref() != null && openAPI != null
                        && openAPI.getComponents() != null
                        && openAPI.getComponents().getExamples() != null) {
                    final String ref = ex.get$ref();
                    final io.swagger.v3.oas.models.examples.Example target = openAPI.getComponents()
                            .getExamples().get(ref.substring(ref.lastIndexOf('/') + 1));
                    if (target != null) {
                        ex = target;
                    }
                }
                resolved.put(e.getKey(), ex);
            }
            found = buildPluralExamplesList(resolved);
        } else if (media.getExample() != null) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("summary", "Example");
            entry.put("description", "");
            entry.put("value", renderExampleValue(media.getExample()));
            found.add(entry);
        }
        for (final Map<String, Object> entry : found) {
            if (String.valueOf(entry.get("value")).isEmpty()) {
                continue;
            }
            entry.put("heading", heading);
            entry.put("hasDescription", !String.valueOf(entry.get("description")).isEmpty());
            rows.add(entry);
        }
    }

    /**
     * The description and example of every header the 2xx responses declare, keyed by the
     * lower-cased name (first declaration wins), with header references resolved.
     */
    private Map<String, Map<String, String>> declaredResponseHeaders(Operation operation) {
        final Map<String, Map<String, String>> out = new HashMap<>();
        if (operation.getResponses() == null) {
            return out;
        }
        for (final Map.Entry<String, io.swagger.v3.oas.models.responses.ApiResponse> entry
                : operation.getResponses().entrySet()) {
            if (!entry.getKey().startsWith("2")) {
                continue;
            }
            final io.swagger.v3.oas.models.responses.ApiResponse response =
                    org.openapitools.codegen.utils.ModelUtils.getReferencedApiResponse(
                            openAPI, entry.getValue());
            if (response == null || response.getHeaders() == null) {
                continue;
            }
            for (final Map.Entry<String, io.swagger.v3.oas.models.headers.Header> h
                    : response.getHeaders().entrySet()) {
                io.swagger.v3.oas.models.headers.Header header = h.getValue();
                if (header != null && header.get$ref() != null) {
                    header = org.openapitools.codegen.utils.ModelUtils.getReferencedHeader(openAPI, header);
                }
                if (header == null) {
                    continue;
                }
                final Map<String, String> info = new HashMap<>();
                info.put("description", header.getDescription() == null ? "" : header.getDescription());
                Object example = header.getExample();
                if (example == null && header.getSchema() != null) {
                    example = header.getSchema().getExample();
                }
                info.put("example", example == null ? "" : renderExampleValue(example));
                out.putIfAbsent(h.getKey().toLowerCase(Locale.ROOT), info);
            }
        }
        return out;
    }

    /**
     * D170: the operation's vendor extensions named by the {@code exposedExtensions} option,
     * in the option's order, as rows of {@code name} and {@code value} (the plain value or
     * compact JSON).
     */
    private List<Map<String, Object>> exposedExtensionsOf(Operation operation) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (operation.getExtensions() == null) {
            return rows;
        }
        for (final String name : exposedExtensionNames()) {
            if (!operation.getExtensions().containsKey(name)) {
                continue;
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("name", name);
            row.put("value", renderExampleValue(operation.getExtensions().get(name)));
            rows.add(row);
        }
        return rows;
    }

    /** The names listed in the {@code exposedExtensions} option, each starting with {@code x-}. */
    private List<String> exposedExtensionNames() {
        final Object raw = additionalProperties.get("exposedExtensions");
        final List<String> names = new ArrayList<>();
        if (raw == null) {
            return names;
        }
        for (final String part : java.util.regex.Pattern.compile(",").split(String.valueOf(raw), -1)) {
            final String name = part.trim();
            if (name.startsWith("x-") && !names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }

    /**
     * The security alternatives an operation accepts: one entry per requirement object, in
     * order, each listing {@code schemes} (the {@code schemeId}s the requirement names that the
     * client holds a credential for, in the order it names them). A requirement that names two
     * schemes is one alternative that needs both credentials at once. Requirements that name no
     * scheme the client holds are left out.
     *
     * @param operation the operation being converted
     * @param spec the parsed document
     * @return the alternatives, each as a map with a {@code schemes} list of {@code schemeId}
     *     entries
     */
    final List<Map<String, Object>> securityAlternatives(
            final Operation operation, final OpenAPI spec) {
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation != null && operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (spec != null ? spec.getSecurity() : null);
        final List<Map<String, Object>> alternatives = new ArrayList<>();
        if (requirements == null) {
            return alternatives;
        }
        final Set<String> held = new HashSet<>();
        for (final Map<String, Object> scheme : schemeCredentials(spec)) {
            held.add((String) scheme.get("schemeId"));
        }
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement :
                requirements) {
            if (requirement == null) {
                continue;
            }
            final List<Map<String, Object>> schemes = new ArrayList<>();
            for (final String schemeId : requirement.keySet()) {
                if (held.contains(schemeId)) {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("schemeId", schemeId);
                    entry.put("scopes", requirementScopes(requirement, schemeId));
                    schemes.add(entry);
                }
            }
            if (!schemes.isEmpty()) {
                final Map<String, Object> alternative = new LinkedHashMap<>();
                alternative.put("schemes", schemes);
                alternative.put("schemeIds", schemes);
                alternative.put("isAnd", schemes.size() > 1);
                alternatives.add(alternative);
            }
        }
        return alternatives;
    }

    /**
     * The OAuth scopes of the accepted schemes as text, each scheme's scopes in declaration order
     * ({@code `pets:read`, `pets:write` of `machineAuth`}), schemes joined by a semicolon. Empty
     * when no accepted scheme names a scope (#271).
     *
     * @param alternatives the security alternatives of one operation
     * @return the scopes as text, or an empty string
     */
    static String scopeSummary(List<Map<String, Object>> alternatives) {
        final Map<String, List<String>> byScheme = new LinkedHashMap<>();
        for (final Map<String, Object> alternative : alternatives) {
            final Object schemes = alternative.get("schemes");
            for (final Object item : schemes instanceof List ? (List<?>) schemes : List.of()) {
                final Map<?, ?> scheme = (Map<?, ?>) item;
                final List<String> scopes =
                        byScheme.computeIfAbsent((String) scheme.get("schemeId"), k -> new ArrayList<>());
                final Object declared = scheme.get("scopes");
                for (final Object scope : declared instanceof List ? (List<?>) declared : List.of()) {
                    if (!scopes.contains((String) scope)) {
                        scopes.add((String) scope);
                    }
                }
            }
        }
        final List<String> parts = new ArrayList<>();
        for (final Map.Entry<String, List<String>> entry : byScheme.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                parts.add(String.join(", ", entry.getValue().stream().map(v -> "`" + v + "`").collect(java.util.stream.Collectors.toList()))
                        + " of `" + entry.getKey() + "`");
            }
        }
        return String.join("; ", parts);
    }

    /**
     * The OAuth scopes a Security Requirement Object declares for one of its schemes, in the
     * order the document lists them (#271). A scheme that declares none (an API key, an
     * HTTP scheme, or an OAuth scheme named with an empty list) yields an empty list, which the
     * authenticator answers with its configured scopes.
     *
     * @param requirement the requirement object that names the scheme
     * @param schemeId the scheme the requirement names
     * @return a new list of scope names; empty when the requirement declares none
     */
    static List<String> requirementScopes(
            final io.swagger.v3.oas.models.security.SecurityRequirement requirement,
            final String schemeId) {
        final List<String> scopes = new ArrayList<>();
        final List<String> declared = requirement.get(schemeId);
        if (declared != null) {
            scopes.addAll(declared);
        }
        return scopes;
    }

    /**
     * The security schemes an operation accepts, in the order its own security block lists
     * them (F857). Core reassigns {@code authMethods} after {@code fromOperation} and lists them
     * in the order the components declare them, so the order the spec asks for is lost there; a
     * client that holds a credential per scheme needs it to pick the first accepted scheme it
     * holds a credential for.
     *
     * <p>The operation's own {@code security} wins; an operation that declares none inherits the
     * global one; {@code security: []} (on the operation, or inherited as an empty global
     * requirement) yields an empty list, meaning no credential is sent. Each requirement object
     * contributes its schemes in the order it names them, requirements are read in order, and a
     * scheme named twice (across alternatives, or in an AND group) is listed once, at its first
     * position. A scheme the client holds no credential for (not in the components, or of a type
     * the generator builds no authenticator for) is left out.
     *
     * @param operation the operation being converted
     * @param spec the parsed document
     * @return one {@code schemeId} and {@code paramName} entry per accepted scheme, in order
     */
    final List<Map<String, Object>> securitySchemeOrder(
            final Operation operation, final OpenAPI spec) {
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation != null && operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (spec != null ? spec.getSecurity() : null);
        final List<Map<String, Object>> order = new ArrayList<>();
        if (requirements == null) {
            return order;
        }
        final Set<String> held = new HashSet<>();
        for (final Map<String, Object> scheme : schemeCredentials(spec)) {
            held.add((String) scheme.get("schemeId"));
        }
        final Set<String> seen = new HashSet<>();
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement :
                requirements) {
            if (requirement == null) {
                continue;
            }
            for (final String schemeId : requirement.keySet()) {
                if (held.contains(schemeId) && seen.add(schemeId)) {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("schemeId", schemeId);
                    entry.put("paramName", NamingConvention.CAMEL_CASE.apply(schemeId));
                    entry.put("scopes", requirementScopes(requirement, schemeId));
                    order.add(entry);
                }
            }
        }
        return order;
    }

    /**
     * The alternatives of an operation's security block, each as the schemes it names together
     * (an AND group): every entry of the list is one requirement object, in order, holding
     * {@code schemes}, a list of {@code name} entries for the schemes the client holds a
     * credential for. A requirement that names two schemes yields one group of two, so a client
     * sends the credentials of both; a scheme the client holds no credential for is left out of its
     * group, and a group left empty is dropped. The same inheritance rules as {@link #securitySchemeOrder} apply.
     *
     * @param operation the operation being converted
     * @param spec the parsed document
     * @return the groups in the order the spec lists them; empty when there is none
     */
    final List<Map<String, Object>> securityGroups(final Operation operation, final OpenAPI spec) {
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation != null && operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (spec != null ? spec.getSecurity() : null);
        final List<Map<String, Object>> groups = new ArrayList<>();
        if (requirements == null) {
            return groups;
        }
        final Set<String> held = new HashSet<>();
        for (final Map<String, Object> scheme : schemeCredentials(spec)) {
            held.add((String) scheme.get("schemeId"));
        }
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement :
                requirements) {
            if (requirement == null || requirement.isEmpty()) {
                continue;
            }
            final List<Map<String, Object>> names = new ArrayList<>();
            for (final String schemeId : requirement.keySet()) {
                if (held.contains(schemeId)) {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("name", schemeId);
                    entry.put("scopes", requirementScopes(requirement, schemeId));
                    names.add(entry);
                }
            }
            if (!names.isEmpty()) {
                final Map<String, Object> group = new LinkedHashMap<>();
                group.put("schemes", names);
                groups.add(group);
            }
        }
        return groups;
    }

    /**
     * One entry per distinct security scheme the client takes a credential for (F857), in the
     * order the components declare them: {@code schemeId}, the camel-case {@code paramName} the
     * client names the credential by, and the {@code className} of the authenticator that
     * serves it. Schemes the generator builds no authenticator for are left out.
     *
     * @param spec the parsed document
     * @return the client-level schemes; empty when the document declares none
     */
    final List<Map<String, Object>> schemeCredentials(final OpenAPI spec) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (spec == null
                || spec.getComponents() == null
                || spec.getComponents().getSecuritySchemes() == null) {
            return out;
        }
        for (final Map.Entry<String, SecurityScheme> entry :
                spec.getComponents().getSecuritySchemes().entrySet()) {
            final SchemeAuthSpec authSpec =
                    buildSchemeAuthSpec(entry.getKey(), entry.getValue(), false);
            if (authSpec == null) {
                continue;
            }
            final Map<String, Object> scheme = new LinkedHashMap<>();
            scheme.put("schemeId", entry.getKey());
            scheme.put("paramName", NamingConvention.CAMEL_CASE.apply(entry.getKey()));
            scheme.put(
                    "className",
                    authSpec.schemeClass() + authSpec.oauthSuffix() + "Authenticator");
            out.add(scheme);
        }
        return out;
    }

    /**
     * Lists every security scheme that declares a {@code description}, in component order, for the
     * README and SKILLS sections that describe the credentials. The text is plain: HTML entities
     * are decoded, as for the other documentation text of the document.
     *
     * @param spec the parsed document
     * @return one {@code schemeId} and {@code description} entry per described scheme; empty when
     *     no scheme declares a description
     */
    final List<Map<String, Object>> schemeDescriptions(final OpenAPI spec) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (spec == null
                || spec.getComponents() == null
                || spec.getComponents().getSecuritySchemes() == null) {
            return out;
        }
        for (final Map.Entry<String, SecurityScheme> entry :
                spec.getComponents().getSecuritySchemes().entrySet()) {
            final SecurityScheme scheme = entry.getValue();
            if (scheme == null || scheme.getDescription() == null) {
                continue;
            }
            final String text = htmlUnescape(scheme.getDescription()).strip();
            if (text.isEmpty()) {
                continue;
            }
            final Map<String, Object> described = new LinkedHashMap<>();
            described.put("schemeId", entry.getKey());
            described.put("description", text);
            out.add(described);
        }
        return out;
    }

    /**
     * Records a real {@code format: byte} property for documentation that
     * needs to show one.
     *
     * <p>The README section on binary properties used to name the first model
     * in the spec and a made-up property on it. That is wrong twice over: the
     * first model is rarely the one carrying bytes, and the property did not
     * exist at all — the Zitadel SDK shipped a snippet reading
     * {@code some_byte_property} off a model whose only fields are two
     * strings.
     *
     * <p>Templates should render the section only under
     * {@code hasByteExample}, since a spec with no byte property has nothing
     * to illustrate and the section is then better omitted than faked.
     *
     * @param models every model in the spec, keyed as the codegen supplies them
     */
    private void recordByteArrayExample(Map<String, ModelsMap> models) {
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model == null || model.vars == null) {
                    continue;
                }
                for (final CodegenProperty prop : model.vars) {
                    if (prop.isByteArray) {
                        additionalProperties.put("byteExampleClassname", model.classname);
                        additionalProperties.put("byteExamplePropertyName", prop.name);
                        additionalProperties.put("hasByteExample", true);
                        return;
                    }
                }
            }
        }
        additionalProperties.put("hasByteExample", false);
    }

    /**
     * The document title with a trailing "SDK" removed, for the templates
     * that append a suffix of their own.
     *
     * <p>Those templates write {@code {{appName}} SDK}, which reads correctly
     * only while the title does not already end that way. Zitadel's title is
     * "Zitadel SDK", so every generated document opened with "Zitadel SDK
     * SDK". The fixture spec's title is "Swagger Petstore", which is why the
     * suite never showed it.
     *
     * <p>Only a trailing "SDK" preceded by whitespace is removed, so a title
     * that merely ends in those letters, such as "MySDK", is left alone. If
     * the title is nothing but "SDK" the original is kept, there being no
     * better answer than the caller's own suffix.
     *
     * @param title the document title, which may be null or absent
     * @return the title without its trailing "SDK", or "" when there is none
     */
    static String appNameBase(@Nullable String title) {
        if (title == null) {
            return "";
        }
        final String trimmed = title.trim();
        final String stripped = trimmed.replaceFirst("(?i)\\s+sdk$", "").trim();
        return stripped.isEmpty() ? trimmed : stripped;
    }

    /**
     * Whether an operation is explicitly unauthenticated ({@code security: []})
     * and must therefore suppress the client-level authenticator via the no-auth
     * sentinel.
     *
     * <p>The distinction that matters — and the one the original A2 fix got wrong
     * by gating on {@code hasAuthMethods} — is between an EXPLICIT empty security
     * list and merely ABSENT security:
     *
     * <ul>
     *   <li>Operation declares {@code security: []} → unauthenticated → suppress.
     *   <li>Operation declares no security, but the global {@code security} is an
     *       explicit empty list → the inherited requirement is "no auth" →
     *       suppress.
     *   <li>Operation declares no security and the global requirement is non-empty
     *       (or absent) → the operation inherits real auth → do NOT suppress; the
     *       client-level authenticator must still be applied by the base API's
     *       fallback. This is the Zitadel shape: one global requirement, every
     *       operation inheriting it.
     * </ul>
     */
    static boolean isSecurityNone(Operation operation, OpenAPI openAPI) {
        if (operation != null && operation.getSecurity() != null) {
            return operation.getSecurity().isEmpty();
        }
        return openAPI != null
                && openAPI.getSecurity() != null
                && openAPI.getSecurity().isEmpty();
    }

    /**
     * Returns the language-specific base directory (relative
     * to the output root) where test fixtures such as TLS
     * certificates and the Squid proxy config should be placed.
     */
    protected abstract String getTestFixturesDir();

    /**
     * Returns the language-specific directory (relative to the
     * output root) where user-written spec tests should be
     * placed. An empty directory with a .gitkeep file is
     * created here so the directory is tracked by version
     * control.
     */
    protected abstract String getSpecDir();

    /**
     * Copies bundled test fixtures and the input OpenAPI spec
     * into the output directory so the generated SDK's test
     * suite is fully self-contained and can run without
     * external file dependencies.
     */
    private void writeTestFixtures() {
        final Path outputDir = Path.of(getOutputDir());

        final String inputSpec = getInputSpec();
        if (inputSpec != null) {
            final Path specTarget = outputDir.resolve(getTestFixturesDir() + "/openapi.yaml");
            try {
                final Path parent = specTarget.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(Path.of(inputSpec), specTarget, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                LOGGER.warn("Failed to copy {} to {}: {}", inputSpec, specTarget, e.getMessage());
            }
        }

        final String[] fixtures = {
            "proxy/squid.conf"
        };
        final Path fixturesBase = outputDir.resolve(getTestFixturesDir());
        for (final String fixture : fixtures) {
            final Path target = fixturesBase.resolve(fixture);
            try (InputStream is =
                    getClass().getClassLoader().getResourceAsStream("fixtures/" + fixture)) {
                if (is == null) {
                    LOGGER.warn("Test fixture not found on classpath: fixtures/{}", fixture);
                    continue;
                }
                final Path parent = target.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(is, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                LOGGER.warn("Failed to copy test fixture fixtures/{}: {}", fixture, e.getMessage());
            }
        }

        try {
            final Path specDir = outputDir.resolve(getSpecDir());
            Files.createDirectories(specDir);
            final Path gitkeep = specDir.resolve(".gitkeep");
            if (!Files.exists(gitkeep)) {
                Files.writeString(gitkeep, "");
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to create spec directory: {}", e.getMessage());
        }
    }

    /**
     * Collects all options-eligible parameters (query, header, form, cookie)
     * from the operation into a single ordered list with required params first.
     */
    protected static List<CodegenParameter> collectOptionsParams(CodegenOperation op) {
        final List<CodegenParameter> required = new ArrayList<>();
        final List<CodegenParameter> optional = new ArrayList<>();
        final List<List<CodegenParameter>> groups = new ArrayList<>();
        if (op.queryParams != null) groups.add(op.queryParams);
        if (op.headerParams != null) groups.add(op.headerParams);
        if (op.formParams != null) groups.add(op.formParams);
        if (op.cookieParams != null) groups.add(op.cookieParams);
        for (final List<CodegenParameter> group : groups) {
            for (final CodegenParameter p : group) {
                if (p.required) {
                    required.add(p);
                } else {
                    optional.add(p);
                }
            }
        }
        required.addAll(optional);
        return required;
    }

    /**
     * Writes generated source content to a file, creating any
     * missing parent directories. Logs a warning on failure
     * instead of throwing so code generation can continue.
     */
    @SuppressFBWarnings(
            value = "NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE",
            justification = "filePath always contains a parent directory")
    protected void writeFile(String filePath, String content) {
        try {
            final Path path = Path.of(filePath);
            Files.createDirectories(path.getParent());
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Failed to write file: {}", filePath, e);
        }
    }

    /**
     * Renders a Mustache template from the embedded template directory
     * with the given context map. Used for programmatic per-operation
     * file generation (e.g. Options classes) where the standard
     * apiTemplateFiles mechanism cannot produce per-operation files.
     */
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        for (Map.Entry<String, Object> entry : additionalProperties.entrySet()) {
            context.putIfAbsent(entry.getKey(), entry.getValue());
        }
        final String templatePath = embeddedTemplateDir + "/" + templateName;
        try (InputStream is =
                        getClass().getClassLoader().getResourceAsStream(templatePath);
                InputStreamReader reader =
                        new InputStreamReader(
                                Objects.requireNonNull(
                                        is, "Template not found: " + templatePath),
                                StandardCharsets.UTF_8)) {
            return Mustache.compiler()
                    .escapeHTML(false)
                    .withLoader(
                            name -> {
                                String partialPath =
                                        embeddedTemplateDir + "/" + name + ".mustache";
                                InputStream partialIs =
                                        getClass()
                                                .getClassLoader()
                                                .getResourceAsStream(partialPath);
                                if (partialIs == null) {
                                    throw new FileNotFoundException(
                                            "Partial not found: " + partialPath);
                                }
                                return new InputStreamReader(
                                        partialIs, StandardCharsets.UTF_8);
                            })
                    .compile(reader)
                    .execute(context);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to render template: " + templatePath, e);
        }
    }

    /**
     * Generates an Options file for the given operation.
     * Subclasses override to produce language-idiomatic content.
     * Returns null if no Options file should be generated.
     */
    @Nullable
    protected String generateOptionsFileContent(
            CodegenOperation op, List<CodegenParameter> optionsParams, String className) {
        return null;
    }

    /**
     * Opt-in flag (F827): when {@code true}, every operation gets an Options object
     * and an {@code options} signature entry, even one with no query, header, form
     * or cookie parameter and no security, so each call has a slot for the per-call
     * timeout, headers and retry budget. The operation decorator exposes
     * {@code optionsMinted} (this operation got the object only because of this
     * flag), {@code optionsCallSettingsOnly} (it has no fields of its own) and
     * {@code optionsForEveryOperation}. Default {@code false}, so a language keeps
     * its output until its templates can render the minted object.
     */
    protected boolean mintsOptionsForEveryOperation() {
        return false;
    }

    /**
     * Returns the language-specific type name of the generic authenticator
     * interface used for the optional per-operation {@code auth} field on an
     * Options object. Subclasses override to supply their idiomatic name and
     * the import it requires. Defaults to {@code "Authenticator"}.
     */
    protected String getAuthenticatorTypeName() {
        return "Authenticator";
    }

    /**
     * Injects the optional per-operation {@code auth} field metadata into an
     * Options-class render context. Authed operations (those with
     * {@code op.hasAuthMethods}) get {@code hasAuthField = true} and
     * {@code authFieldType} set to {@link #getAuthenticatorTypeName()};
     * unsecured operations get {@code hasAuthField = false} and no field.
     * Lives in the base class so all languages inherit the same behaviour.
     */
    protected void injectAuthFieldContext(CodegenOperation op, Map<String, Object> context) {
        final boolean hasAuthField = op.hasAuthMethods;
        context.put("hasAuthField", hasAuthField);
        context.put("authFieldType", getAuthenticatorTypeName());
    }

    /**
     * Returns the full file path for an Options file for the
     * given operation. Subclasses must override when
     * {@link #generateOptionsFileContent} returns non-null.
     */
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        throw new UnsupportedOperationException(
                "Override getOptionsFilePath when generating Options files");
    }

    /**
     * Hook for subclasses to add language-specific metadata to
     * the accumulated Options file map. Called once per generated
     * Options file. Default is a no-op.
     */
    protected void enrichOptionsMetadata(
            Map<String, String> meta, String operationId, String optionsClassName) {
        // no-op by default
    }

    /**
     * Writes barrel/index files for the accumulated Options classes.
     * Delegates to {@link BarrelFileEmitter#emitBarrelFiles} when this
     * codegen implements that interface; otherwise a no-op.
     */
    protected void writeOptionsBarrelFiles(List<Map<String, String>> optionsFiles) {
        if (this instanceof BarrelFileEmitter) {
            ((BarrelFileEmitter) this).emitBarrelFiles(optionsFiles);
        }
    }

    /**
     * Returns the accumulated Options file metadata, for use
     * by subclass barrel generation.
     */
    protected List<Map<String, String>> getAccumulatedOptionsFiles() {
        return Collections.unmodifiableList(accumulatedOptionsFiles);
    }

    /**
     * Runs the language-specific code formatter inside Docker
     * using the image from {@link #getFormatterDockerImage()}
     * and commands from {@link #getFormatterCommands()}.
     */
    @Override
    public void postProcess() {
        if (!accumulatedOptionsFiles.isEmpty()) {
            writeOptionsBarrelFiles(accumulatedOptionsFiles);
        }
        reconcileSignatureFilesManifest();
        deriveFileImports();
        runFormatterInDocker(getFormatterDockerImage(), getFormatterCommands());
        enforceMaxLineLength();
    }

    /**
     * The longest line, in characters, that the language's linter accepts. {@link #enforceMaxLineLength()}
     * does nothing where this is zero, the default, so a language that does not enforce a limit (or has not
     * declared one) is never touched.
     *
     * @return the line limit, or 0 when no limit is enforced
     */
    protected int maxLineLength() {
        return 0;
    }

    /**
     * Marks one line that is longer than {@link #maxLineLength()} so that the language's linter accepts
     * that line and no other. Called with the whole file, so a mark can sit on the declaration that
     * contains the line. The result may only insert lines (a long line then sits lower by the number
     * inserted), and it must return the lines unchanged when the line already carries its mark.
     *
     * @param relativePath the file's path under the output directory, with forward slashes
     * @param lines the file's lines, without their line terminators
     * @param index the zero-based index of the long line in {@code lines}
     * @return the lines with the mark applied, or {@code null} when the file is not one the language
     *     lints, in which case the guard leaves it as it is
     */
    @Nullable
    protected List<String> markLongLine(String relativePath, List<String> lines, int index) {
        final LineLengthDirectives directives = lineLengthDirectives(relativePath);
        if (directives == null) {
            return null;
        }
        final List<String> marked = new ArrayList<>(lines);
        final int[] string = enclosingMultiLineString(lines, index, directives.multiLineStringOpen());
        if (string.length == 2) {
            final String start = lines.get(string[0]);
            final String indent = start.substring(0, start.length() - start.stripLeading().length());
            final String disable = indent + directives.comment(directives.disable());
            if (string[0] > 0 && lines.get(string[0] - 1).equals(disable)) {
                return marked;
            }
            marked.add(string[1] + 1, indent + directives.comment(directives.enable()));
            marked.add(string[0], disable);
            return marked;
        }
        final String line = lines.get(index);
        final String indent = line.substring(0, line.length() - line.stripLeading().length());
        final String mark =
                insideBlockComment(lines, index)
                        ? indent + "* " + directives.ignoreNextLine()
                        : indent + directives.comment(directives.ignoreNextLine());
        if (index > 0 && lines.get(index - 1).equals(mark)) {
            return marked;
        }
        marked.add(index, mark);
        return marked;
    }

    /**
     * How a language's linter is told to skip its line-length check, in the linter's own words. The
     * default {@link #markLongLine} needs nothing else: it puts {@code ignoreNextLine} in a comment on
     * the line above a long line (as {@code * ignoreNextLine} inside a block comment), and puts
     * {@code disable} and {@code enable} around a multi-line string, where a comment would become part
     * of the text.
     *
     * <p>{@code commentOpen} and {@code commentClose} wrap a comment, such as {@code //} and nothing,
     * {@code #} and nothing, or {@code /*} and {@code *}{@code /}
     * {@code ignoreNextLine} is the directive that skips the check on the next line
     * {@code disable} is the directive that turns the check off until {@code enable}
     * {@code enable} is the directive that turns the check back on
     * {@code multiLineStringOpen} matches a line that opens a multi-line string; its first group is the
     *     word that closes it, or {@code null} when the language has none the linter measures
     */
    public static final class LineLengthDirectives {
        private final String commentOpen;
        private final String commentClose;
        private final String ignoreNextLine;
        private final String disable;
        private final String enable;
        @Nullable private final Pattern multiLineStringOpen;

        public LineLengthDirectives(
                String commentOpen,
                String commentClose,
                String ignoreNextLine,
                String disable,
                String enable,
                @Nullable Pattern multiLineStringOpen) {
            this.commentOpen = commentOpen;
            this.commentClose = commentClose;
            this.ignoreNextLine = ignoreNextLine;
            this.disable = disable;
            this.enable = enable;
            this.multiLineStringOpen = multiLineStringOpen;
        }

        /** The directive as a comment of its own, such as {@code // directive} or {@code /* directive *}{@code /}. */
        public String comment(String directive) {
            return commentOpen + " " + directive + (commentClose.isEmpty() ? "" : " " + commentClose);
        }

        public String ignoreNextLine() {
            return ignoreNextLine;
        }

        public String disable() {
            return disable;
        }

        public String enable() {
            return enable;
        }

        @Nullable
        public Pattern multiLineStringOpen() {
            return multiLineStringOpen;
        }
    }

    /**
     * The directives for one generated file, or {@code null} (the default) when the language does not
     * lint that file's line length, in which case the file is left as it is.
     *
     * @param relativePath the file's path under the output directory, with forward slashes
     * @return the directives, or {@code null}
     */
    @Nullable
    protected LineLengthDirectives lineLengthDirectives(String relativePath) {
        return null;
    }

    // =========================================================================
    // Import derivation (issue #297, theme 1). The feature is off until a language's
    // importDelimiters returns delimiters for a file; every other hook here is its default.
    // See ImportDeriver for the scan and the report-only switch.
    // =========================================================================

    /**
     * The library types a language's files may use: simple name to the import path that brings it in.
     * Default empty.
     */
    protected Map<String, String> libraryTypeImports() {
        return Collections.emptyMap();
    }

    /**
     * The library names a file may use after a dot, because the language calls them on a receiver (an
     * extension function). Any other identifier after a dot is a member, not a use. Default empty.
     */
    protected Set<String> dottedLibraryUses() {
        return Collections.emptySet();
    }

    /** Imports that stay in a derived import list even when no identifier of the file names them. Default empty. */
    protected Set<String> neverDropImports() {
        return Collections.emptySet();
    }

    /**
     * The line that imports one path, in the language's syntax. Default is the path itself; the
     * language's {@link #rewriteImportBlock} calls it.
     */
    protected String formatImportLine(String importPath) {
        return importPath;
    }

    /**
     * The import paths a rendered file has now, read from its import block. Report-only mode compares
     * them with the derived list. Default empty.
     */
    protected Set<String> presentImports(String relativePath, String fileText) {
        return Collections.emptySet();
    }

    /**
     * Rewrites a rendered file so that its import block holds exactly the given paths, formatted with
     * {@link #formatImportLine}. Called only for a file that {@link #importDelimiters} claims and only
     * when report-only mode is off. Default returns the text unchanged.
     *
     * @param relativePath the file's path under the output directory, with forward slashes
     * @param fileText the rendered file
     * @param imports the derived import paths, sorted
     * @return the file text to write
     */
    protected String rewriteImportBlock(String relativePath, String fileText, SortedSet<String> imports) {
        return fileText;
    }

    /**
     * The comment and string delimiters of one generated file, or {@code null} (the default) when the
     * language does not derive that file's imports.
     *
     * @param relativePath the file's path under the output directory, with forward slashes
     * @return the delimiters, or {@code null}
     */
    @Nullable
    protected ImportDeriver.Delimiters importDelimiters(String relativePath) {
        return null;
    }

    /**
     * The library imports the printed types of one file need, by the import table of the language's descriptor.
     * Every identifier of every printed type must be a generated model, a library type or a built-in name, so
     * a type whose import nobody declared stops the generation and names it.
     *
     * @param printedTypes the types as the file prints them; a null entry prints nothing
     * @throws IllegalStateException when a type names an identifier the language does not declare
     */
    protected final SortedSet<String> libraryImportsOf(final Collection<String> printedTypes) {
        final ModelDescriptor descriptor = requireModelDescriptor("library imports");
        final List<TypeRef> refs = printedTypes.stream()
                .filter(Objects::nonNull)
                .map(text -> TypeRef.of(text, List.of(), generatedModelNames()))
                .collect(Collectors.toList());
        return new ImportPlanner(descriptor, runtimePackage(), NO_MODEL_TARGETS).plan(refs).libraries().stream()
                .map(path -> path.replace("{base}", runtimePackage()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * The imports of a model's file, planned from the types its template prints: the library lines and the
     * lines of the other models.
     */
    protected final ImportPlanner.Plan planModelImports(final DecidedModel view) {
        final Map<ModelId, DecidedModel> decided =
                Objects.requireNonNull(sharedModels(), "shared models").models();
        return new ImportPlanner(requireModelDescriptor("model imports"), runtimePackage(), targets(decided))
                .plan(view.typeRefs());
    }

    /**
     * The imports of one file that prints the given types outside a model: the library lines and the lines
     * of the generated models the types name.
     *
     * @param printedTypes the types as the file prints them; a null entry prints nothing
     * @throws IllegalStateException when a type names an identifier that is neither generated nor declared
     */
    protected final ImportPlanner.Plan planImportsOf(final Collection<String> printedTypes) {
        final SharedModelGenerator.Result generated = sharedModels();
        final Map<String, DecidedModel> byName = new HashMap<>();
        if (generated != null) {
            generated.models().values().forEach(model -> byName.put(model.typeName(), model));
        }
        final Set<String> names = new HashSet<>(generatedModelNames());
        names.addAll(byName.keySet());
        final Map<ModelId, DecidedModel> byId = new HashMap<>();
        final List<TypeRef> refs = new ArrayList<>();
        for (final String text : printedTypes) {
            if (text == null) {
                continue;
            }
            final List<ModelId> models = new ArrayList<>();
            final java.util.regex.Matcher token = IDENTIFIER_TOKEN.matcher(text);
            while (token.find()) {
                if (names.contains(token.group())) {
                    final DecidedModel model = Objects.requireNonNull(byName.get(token.group()),
                            () -> "No decided model for '" + token.group() + "' in the type '" + text + "'");
                    byId.put(model.id(), model);
                    models.add(model.id());
                }
            }
            refs.add(TypeRef.of(text, models, names));
        }
        return new ImportPlanner(requireModelDescriptor("imports"), runtimePackage(), targets(byId)).plan(refs);
    }

    private ImportPlanner.Targets targets(final Map<ModelId, DecidedModel> models) {
        return new ImportPlanner.Targets() {
            @Override
            public String name(final ModelId id) {
                return Objects.requireNonNull(models.get(id), () -> "No model: " + id).typeName();
            }

            @Override
            public String file(final ModelId id) {
                /* The file the class is written to, which is not the decided file when two schemas share a name. */
                return modelFileOfClass(name(id));
            }
        };
    }

    /** The package of the SDK's own runtime types, which a {@code {base}} in the import table stands for. */
    protected String runtimePackage() {
        return configuredPackage();
    }

    /** The types {@link #libraryImportsOf} plans name no model, so no model is ever asked for. */
    private static final ImportPlanner.Targets NO_MODEL_TARGETS = new ImportPlanner.Targets() {
        @Override
        public String name(final ModelId id) {
            throw new IllegalStateException("No model was planned: " + id);
        }

        @Override
        public String file(final ModelId id) {
            throw new IllegalStateException("No model was planned: " + id);
        }
    };

    /** The types an operation's signature prints: the return type and every parameter type. */
    protected static List<String> signatureTypes(final CodegenOperation op) {
        final List<String> types = new ArrayList<>();
        types.add(op.returnType);
        op.allParams.forEach(p -> types.add(p.dataType));
        return types;
    }

    /**
     * Adds to an operations file the import of every library type its signatures print, such as a
     * {@code BigDecimal} parameter or a {@code List} nested inside a map.
     *
     * @param needed whether the file needs a line for an import path, which it does not for a type the
     *     language imports by default or one the template always imports
     */
    @SuppressWarnings("unchecked")
    protected final void putSignatureImports(
            final OperationsMap objs, final List<CodegenOperation> ops, final Predicate<String> needed) {
        final List<String> types = new ArrayList<>();
        ops.forEach(op -> types.addAll(signatureTypes(op)));
        final List<Map<String, String>> imports =
                (List<Map<String, String>>) objs.getOrDefault("imports", new ArrayList<>());
        for (final String path : libraryImportsOf(types)) {
            if (needed.test(path) && imports.stream().noneMatch(entry -> path.equals(entry.get("import")))) {
                final Map<String, String> entry = new HashMap<>();
                entry.put("import", path);
                entry.put("classname", path.substring(path.lastIndexOf('.') + 1));
                imports.add(entry);
            }
        }
        objs.put("imports", imports);
    }

    /** The class names of the generated models and enums, known once the models are processed. */
    private final Set<String> generatedModelNames = new HashSet<>();

    /**
     * The class names of the generated models and enums, which an import derivation must not take
     * for library types.
     *
     * @return the names, empty before the models are processed
     */
    protected final Set<String> generatedModelNames() {
        return Collections.unmodifiableSet(generatedModelNames);
    }

    /** Model simple name to import path, recorded by {@link #applyCentralModelImports} for the import deriver. */
    private Map<String, String> modelImportPaths = Collections.emptyMap();

    /**
     * The file of each model class, recorded by {@link #assignUniqueModelNames}. A class name is not a schema key: an inline
     * schema titled Link is the key Link and the class Link2, while the component link is the class Link. An import names a
     * class, so its file is read from the class here and never through the key lookup of {@link #toModelName}.
     */
    private Map<String, String> modelFileByClass = Collections.emptyMap();

    /**
     * Whether a language declares an inline enum inside the model file that owns the property, rather than in a
     * file of its own. Such an enum is named {@code <Owner><Property>Enum}, and another model that reuses it (the
     * generator shares an identical enum between models) must import it from the owner's file. Default
     * {@code false}; a language that does this returns {@code true}.
     */
    protected boolean enumsLiveInOwningModel() {
        return false;
    }

    private Map<String, String> modelImportPathTable(final Set<String> known, final Map<String, ModelsMap> result) {
        final Map<String, String> table = new TreeMap<>();
        for (final String name : known) {
            final String mapping = importMapping().get(name);
            table.put(name, mapping != null ? mapping : toModelImport(name));
        }
        if (enumsLiveInOwningModel()) {
            for (final ModelsMap modelsMap : result.values()) {
                for (final ModelMap modelMap : modelsMap.getModels()) {
                    final CodegenModel model = modelMap.getModel();
                    for (final CodegenProperty property : model.vars) {
                        for (final CodegenProperty candidate :
                                property.items != null ? List.of(property, property.items) : List.of(property)) {
                            // An array of enum carries the enum name on the array property, not on its items.
                            if (candidate.enumName != null) {
                                table.putIfAbsent(
                                        model.classname + candidate.enumName, toModelImport(model.classname));
                            }
                        }
                    }
                }
            }
        }
        return table;
    }

    /**
     * Derives the import block of every file that {@link #importDelimiters} claims, from the identifiers
     * the file uses. In report-only mode it logs the changes and writes nothing. Runs once the files are
     * rendered and before the formatter, so the formatter sees the final imports.
     */
    void deriveFileImports() {
        final Path root = Path.of(getOutputDir());
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list the generated files in " + root, e);
        }
        final boolean report = ImportDeriver.reportOnlyRequested();
        final Map<ImportDeriver.Delimiters, ImportDeriver> derivers = new HashMap<>();
        for (Path file : files) {
            final String relativePath = root.relativize(file).toString().replace('\\', '/');
            final ImportDeriver.Delimiters delimiters = importDelimiters(relativePath);
            if (delimiters == null) {
                continue;
            }
            final String text;
            try {
                text = Files.readString(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + file, e);
            }
            final ImportDeriver deriver =
                    Objects.requireNonNull(
                            derivers.computeIfAbsent(
                                    delimiters,
                                    d ->
                                            new ImportDeriver(
                                                    modelImportPaths,
                                                    libraryTypeImports(),
                                                    neverDropImports(),
                                                    d,
                                                    dottedLibraryUses())));
            final String name = Objects.requireNonNull(file.getFileName()).toString();
            final String stem = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
            final ImportDeriver.Plan plan =
                    deriver.plan(text, Collections.singleton(stem), presentImports(relativePath, text));
            if (report) {
                ImportDeriver.report(relativePath, plan);
                continue;
            }
            final String rewritten = rewriteImportBlock(relativePath, text, plan.derived());
            if (!rewritten.equals(text)) {
                try {
                    Files.writeString(file, rewritten, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    throw new UncheckedIOException("Cannot write " + file, e);
                }
            }
        }
    }

    /** The first and last line of the multi-line string that holds line {@code index}, or an empty array when it is in none. */
    private static int[] enclosingMultiLineString(List<String> lines, int index, @Nullable Pattern open) {
        if (open == null) {
            return new int[0];
        }
        int start = -1;
        Pattern close = null;
        for (int line = 0; line < lines.size(); line++) {
            if (close == null) {
                final java.util.regex.Matcher opening = open.matcher(lines.get(line));
                if (line < index && opening.find()) {
                    start = line;
                    close = Pattern.compile("^\\s*" + Pattern.quote(opening.group(1)) + "\\b");
                }
            } else if (close.matcher(lines.get(line)).find()) {
                if (line >= index) {
                    return line == index ? new int[0] : new int[] {start, line};
                }
                close = null;
            }
        }
        return new int[0];
    }

    /**
     * Whether line {@code index} is a {@code *} line of a {@code /* … *}{@code /} block comment: it starts
     * with {@code *}, and the lines above it that also start with {@code *} lead up to one that opens the
     * comment.
     */
    private static boolean insideBlockComment(List<String> lines, int index) {
        for (int line = index; line >= 0; line--) {
            final String text = lines.get(line).trim();
            if (line < index && text.startsWith("/*")) {
                return !text.contains("*/");
            }
            if (!text.startsWith("*") || text.startsWith("*/")) {
                return false;
            }
        }
        return false;
    }

    /**
     * Runs after the formatter, so no later pass can undo a mark. Every file under the output
     * directory is read as text, and each line still longer than {@link #maxLineLength()} is handed to
     * {@link #markLongLine}. A file that is not text, or that the language does not claim, is not
     * rewritten; a file that is rewritten differs only by the marks.
     */
    void enforceMaxLineLength() {
        final int limit = maxLineLength();
        if (limit <= 0) {
            return;
        }
        final Path root = Path.of(getOutputDir());
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list the generated files in " + root, e);
        }
        for (Path file : files) {
            final String relativePath = root.relativize(file).toString().replace('\\', '/');
            markLongLinesOf(relativePath, file, limit);
        }
    }

    private void markLongLinesOf(String relativePath, Path file, int limit) {
        final List<String> original;
        try {
            original = List.of(Files.readString(file, StandardCharsets.UTF_8).split("\n", -1));
        } catch (MalformedInputException e) {
            LOGGER.debug("Not marking long lines in {}: it is not UTF-8 text.", file);
            return;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        List<String> current = original;
        int i = 0;
        while (i < current.size()) {
            if (current.get(i).length() <= limit) {
                i++;
                continue;
            }
            final int before = current.size();
            final List<String> marked = markLongLine(relativePath, current, i);
            if (marked == null) {
                return;
            }
            current = List.copyOf(marked);
            i += current.size() - before + 1;
        }
        if (!current.equals(original)) {
            try {
                Files.writeString(file, String.join("\n", current), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot write " + file, e);
            }
        }
    }

    /**
     * Records a file written through the codegen's own {@code writeFile} side
     * channel (outside upstream's template-to-file pipeline) so that
     * {@link #reconcileSignatureFilesManifest()} adds it to
     * {@code .openapi-generator/FILES}. Without this a manifest-driven prune in
     * a client's regeneration deletes the file as an orphan.
     *
     * @param filePath the absolute path the file was written to
     */
    protected final void registerExtraManifestFile(String filePath) {
        final Path rel = Path.of(getOutputDir()).relativize(Path.of(filePath));
        extraManifestFiles.add(rel.toString().replace('\\', '/'));
    }

    /**
     * Corrects the {@code .openapi-generator/FILES} manifest for generator-produced files that
     * upstream recorded at the wrong path or never recorded at all. Upstream's
     * {@code DefaultGenerator} runs {@code generateFilesMetadata} before {@link #postProcess()}
     * and lists each file at the path it was first written to, so files relocated by
     * {@link #moveToSignatureDir} (e.g. {@code .rbs} moved from {@code lib/} to {@code sig/}) are
     * named under the stale source-root path, and files written through the codegen's own side
     * channels (per-scheme authenticators and their signature companions) never reach the manifest
     * at all. Both cases make a manifest-driven prune delete the real files as orphans.
     *
     * <p>This rewrites the manifest in place: every tracked extra path
     * ({@link #extraManifestFiles}) is ensured present, and every stale source-root entry
     * ({@link #staleManifestSourcePaths}) is dropped. The manifest is left sorted in natural
     * (case-sensitive, code-unit) order, matching upstream's {@code IOCase.SENSITIVE} ordering
     * for the ASCII paths it contains. No-op when nothing was tracked.
     */
    private void reconcileSignatureFilesManifest() {
        if (extraManifestFiles.isEmpty() && staleManifestSourcePaths.isEmpty()) {
            return;
        }
        final Path manifest =
                Path.of(getOutputDir(), ".openapi-generator", "FILES");
        if (!Files.exists(manifest)) {
            return;
        }

        try {
            final List<String> existing = Files.readAllLines(manifest, StandardCharsets.UTF_8);
            final Set<String> entries = new TreeSet<>();
            for (final String line : existing) {
                final String trimmed = line.strip();
                if (trimmed.isEmpty() || staleManifestSourcePaths.contains(trimmed)) {
                    continue;
                }
                entries.add(trimmed);
            }
            entries.addAll(extraManifestFiles);

            final StringBuilder sb = new StringBuilder();
            for (final String entry : entries) {
                sb.append(entry).append(System.lineSeparator());
            }
            Files.writeString(manifest, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Failed to reconcile generated files in manifest {}: {}",
                    manifest, e.getMessage());
        }
    }

    /**
     * Post-processes a single generated file. First collapses runs of
     * two or more consecutive blank lines into one (a cosmetic artefact
     * of cascading Mustache section guards). Then applies any
     * {@link FileContentFixup}s declared by {@link #getFileContentFixups()}
     * to matching file extensions (Gap 17).
     *
     * <p>Subclasses that override this method <em>must</em> call
     * {@code super.postProcessFile(file, fileType)} first so that the
     * blank-line normalisation and fixups run before any additional
     * language-specific formatting.
     */
    @Override
    public void postProcessFile(File file, String fileType) {
        super.postProcessFile(file, fileType);
        if (file == null || !file.exists()) {
            return;
        }

        // Pass 1: Blank-line collapse + trailing-blank trim (always applied)
        try {
            final List<String> lines =
                    Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            final List<String> result = new ArrayList<>(lines.size());
            boolean prevBlank = false;
            boolean changed = false;
            for (final String line : lines) {
                final boolean blank = line.isBlank();
                if (blank && prevBlank) {
                    changed = true;
                    continue;
                }
                result.add(line);
                prevBlank = blank;
            }
            while (!result.isEmpty() && result.get(result.size() - 1).isBlank()) {
                result.remove(result.size() - 1);
                changed = true;
            }
            if (changed) {
                Files.write(file.toPath(), result, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to collapse blank lines in {}", file, e);
        }

        // Pass 2: FileContentFixup regex replacements (Gap 17)
        final String name = file.getName();
        for (final FileContentFixup fixup : getFileContentFixups()) {
            if (!name.endsWith(fixup.extension())) {
                continue;
            }
            try {
                final String content =
                        Files.readString(file.toPath(), StandardCharsets.UTF_8);
                final String fixed =
                        fixup.pattern().matcher(content).replaceAll(fixup.replacement());
                if (!fixed.equals(content)) {
                    Files.write(file.toPath(), fixed.getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to apply content fixup to {}: {}", file, e.getMessage());
            }
        }

        // Gap 27: Move type-signature files to their target directory
        if (this instanceof WithTypeSignatureSupport) {
            final WithTypeSignatureSupport ts = (WithTypeSignatureSupport) this;
            if (file.getName().endsWith(ts.getSignatureFileExtension())) {
                moveToSignatureDir(file, ts);
            }
        }
    }

    /**
     * Moves a generated type-signature file from the source directory to the
     * signature collection directory declared by
     * {@link WithTypeSignatureSupport#getSignatureDir()}.
     */
    private void moveToSignatureDir(File file, WithTypeSignatureSupport ts) {
        final Path filePath = file.toPath();
        final Path outputDir = Path.of(getOutputDir());
        final Path relative = outputDir.relativize(filePath);
        final String relStr = relative.toString();
        final String sourcePrefix = ts.getSignatureSourceDir() + File.separator;
        if (!relStr.startsWith(sourcePrefix)) {
            return;
        }
        final Path sigPath = outputDir.resolve(ts.getSignatureDir())
                .resolve(relStr.substring(sourcePrefix.length()));
        final Path sigParent = sigPath.getParent();
        if (sigParent == null) {
            return;
        }
        try {
            Files.createDirectories(sigParent);
            Files.move(filePath, sigPath, StandardCopyOption.REPLACE_EXISTING);
            // Remember the relocation so postProcess() can correct the FILES manifest,
            // which still records this file under the (now non-existent) source-root path.
            final String sigRel = outputDir.relativize(sigPath).toString().replace('\\', '/');
            extraManifestFiles.add(sigRel);
            staleManifestSourcePaths.add(relStr.replace('\\', '/'));
        } catch (IOException e) {
            LOGGER.warn("Failed to move signature file {} to {}: {}",
                    filePath, sigPath, e.getMessage());
        }
    }

    // =========================================================================
    // Gap 20 + 24 + 25 — postProcessAllModels declarative flags
    // =========================================================================

    /**
     * Opt-in flag for the discriminator-parent wiring logic in
     * {@link #postProcessAllModels}. Languages that rely on
     * discriminator-based inheritance (Java, C#) override this to
     * return {@code true}. Languages whose templates are not
     * designed for discriminator inheritance (Python, Ruby, etc.)
     * leave this at the default {@code false} to avoid generating
     * invalid subclass declarations without corresponding imports.
     */
    protected boolean setsDiscriminatorParent() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.parentForm() == ModelDescriptor.ParentForm.EXTENDS;
    }


    /**
     * Opt-in flag to remove the discriminator property from each
     * child model's field lists in {@link #postProcessAllModels}.
     * When a polymorphic parent uses a discriminator field, the
     * generated enum wrapper already manages that tag; the child
     * struct must not declare it as a plain field. Rust overrides
     * this to {@code true}. Default is {@code false}.
     */
    protected boolean removesDiscriminatorPropertyFromChildren() {
        return false;
    }

    /**
     * Opt-in flag (Gap K) to set {@code defaultValue} on each child
     * model's discriminator property to the mapping name declared on
     * the parent, and demote the property out of {@code requiredVars}
     * so generated constructors do not require it as a parameter.
     * This lets generated subtype models auto-emit the discriminator
     * field on serialization without the caller having to set it.
     * Languages whose model templates honour {@code defaultValue} on
     * properties (Node, Go) override this to {@code true}. Default
     * is {@code false}.
     */
    protected boolean setsDiscriminatorDefaultOnChildren() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.discriminatorOnVariant();
    }

    /**
     * Returns the target-language literal expression for a
     * discriminator default string value. Called by
     * {@link #postProcessAllModels} when
     * {@link #setsDiscriminatorDefaultOnChildren()} is {@code true}.
     * Override per language to switch quoting style. Default wraps
     * the value in double quotes, which works for Go, Java, C# and
     * similar languages.
     */
    protected String formatDiscriminatorDefaultValue(String mappingName) {
        final String pattern = defaultForm(ModelDescriptor.DefaultForm.DISCRIMINATOR);
        return pattern != null ? ModelDescriptor.fill(pattern, mappingName) : "\"" + mappingName + "\"";
    }

    /**
     * Returns the default a discriminator property takes on one child model, given the literal
     * {@link #formatDiscriminatorDefaultValue} rendered for the child's mapping name. A language
     * whose discriminator property can be an enum overrides this to return the enum member with
     * that wire value, or null when no member carries it. The literal is kept by default.
     *
     * @param prop the discriminator property on the child model
     * @param literal the rendered default for the mapping name
     * @return the default to set, or null for none
     */
    @Nullable
    protected String discriminatorDefaultFor(CodegenProperty prop, String literal) {
        final ModelDescriptor descriptor = modelDescriptor();
        final boolean discriminatorForm =
                descriptor != null && descriptor.defaultForm(ModelDescriptor.DefaultForm.DISCRIMINATOR_MEMBER) != null;
        if (descriptor != null && descriptor.rawEnumDefaults()) {
            return literal;
        }
        if (descriptor != null && descriptor.discriminatorDefaultIsLiteral()) {
            // The enum post-processing turns the literal into the member of the property's own enum.
            return literal;
        }
        if (descriptor == null
                || (!discriminatorForm && descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER) == null)
                || (!prop.isEnum && !prop.isEnumRef)) {
            return literal;
        }
        // An enum-typed discriminator defaults to the member with the mapping's wire value, because
        // a string does not satisfy the enum type.
        final String member = enumMemberForQuotedLiteral(prop, literal);
        if (member == null) {
            return null;
        }
        // A referenced enum is named through its namespace by the template, so the default names the bare type.
        final String enumType = prop.datatypeWithEnum != null ? prop.datatypeWithEnum : prop.dataType;
        return discriminatorForm && !prop.isEnumRef
                ? defaultForm(ModelDescriptor.DefaultForm.DISCRIMINATOR_MEMBER, enumType, member)
                : formatEnumDefault(enumType, member);
    }

    /**
     * Whether a schema's default is the JSON null. A language renders that as its null literal; quoting
     * its text would store the string {@code "null"} in a property of a non-string type.
     *
     * @param schema the schema, or null
     * @return true when the default is a JSON null
     */
    protected static boolean hasJsonNullDefault(@Nullable final Schema<?> schema) {
        return schema != null
                && schema.getDefault() instanceof JsonNode
                && ((JsonNode) schema.getDefault()).isNull();
    }

    /**
     * The discriminator default for a property of one child model. Defaults to
     * {@link #discriminatorDefaultFor(CodegenProperty, String)}; a language that names an enum
     * type through its owning model overrides this form.
     *
     * @param child the child model that owns the property
     * @param prop the discriminator property on the child model
     * @param literal the rendered default for the mapping name
     * @return the default to set, or null for none
     */
    @Nullable
    protected String discriminatorDefaultFor(CodegenModel child, CodegenProperty prop, String literal) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || !descriptor.inlineEnumsNamedByOwner()) {
            return discriminatorDefaultFor(prop, literal);
        }
        // An enum-typed discriminator defaults to the member with the mapping's wire value, because
        // a string does not satisfy the enum parameter type.
        if (!prop.isEnum && !prop.isEnumRef) {
            return literal;
        }
        final String member = enumMemberForQuotedLiteral(prop, literal);
        if (member == null) {
            return null;
        }
        // An inline enum is named after its owning model, as the property type is.
        final String enumType = prop.isEnumRef ? prop.dataType : child.classname + prop.enumName;
        return ModelDescriptor.fill(Objects.requireNonNull(descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER)), enumType, member);
    }

    /** Whether a rendered literal is a string in double or single quotes. */
    private static boolean isQuotedLiteral(final String value) {
        return value.length() >= 2
                && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")));
    }

    /**
     * The name of the enum member of {@code prop} whose wire value is the quoted {@code literal},
     * or null when the literal is not a quoted string or no member carries that value. A language
     * whose enum-typed discriminator default must name a member calls this from
     * {@link #discriminatorDefaultFor}.
     *
     * @param prop the enum-typed discriminator property
     * @param literal the rendered default, a double-quoted string
     * @return the member name, or null
     */
    @Nullable
    protected final String enumMemberForQuotedLiteral(CodegenProperty prop, String literal) {
        if (!isQuotedLiteral(literal)) {
            return null;
        }
        final String wire = literal.substring(1, literal.length() - 1);
        final Object vars = prop.allowableValues == null ? null : prop.allowableValues.get("enumVars");
        if (!(vars instanceof List)) {
            return null;
        }
        for (final Object entry : (List<?>) vars) {
            if (!(entry instanceof Map)) {
                continue;
            }
            final Map<?, ?> member = (Map<?, ?>) entry;
            final String value = String.valueOf(member.get("value"));
            final String unquoted = isQuotedLiteral(value) ? value.substring(1, value.length() - 1) : value;
            if (wire.equals(unquoted)) {
                return String.valueOf(member.get("name"));
            }
        }
        return null;
    }

    /**
     * Opt-in flag that also demotes the discriminator property
     * from {@code requiredVars} into {@code optionalVars} after
     * the default value is set. Useful for languages whose
     * constructor templates split required and optional parameter
     * lists (Java, C#). Languages whose templates iterate
     * {@code vars} directly and branch on {@code defaultValue}
     * (Swift, Dart, Elixir) leave this at {@code false} so the
     * property's type stays non-nullable in the constructor
     * signature.
     */
    protected boolean demotesDiscriminatorFromRequiredVars() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.discriminatorDefaultOptional();
    }

    /**
     * Marks the properties whose null is written as an explicit JSON null (D222): a nullable
     * property that is required (S5) or has a schema default. An unset optional property of the
     * second kind holds its default, so a null there was set by the caller, and omitting it would
     * read back as the default instead of null. A nullable property with no default stays omitted
     * when null, since null and unset are the same value (D112). The templates read the flag as
     * {@code vendorExtensions.writesNull}.
     *
     * @param models every model of the document
     */
    static void markWritesNull(final Map<String, ModelsMap> models) {
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                for (final List<CodegenProperty> vars : Arrays.asList(
                        model.vars, model.allVars, model.requiredVars, model.optionalVars)) {
                    if (vars == null) {
                        continue;
                    }
                    for (final CodegenProperty prop : vars) {
                        prop.vendorExtensions.put("writesNull", writesNull(prop));
                    }
                }
            }
        }
    }

    /** The default literals that mean "no default" in one of the twelve languages. */
    private static final Set<String> NO_DEFAULT_LITERALS =
            Set.of("", "null", "None", "nil", "undefined", "NULL");

    /**
     * Whether a null of this property is written as an explicit JSON null (D222).
     *
     * @param prop the property
     * @return true for a nullable property that is required or has a schema default
     */
    public static boolean writesNull(final CodegenProperty prop) {
        return prop.isNullable
                && (prop.required
                        || Boolean.TRUE.equals(prop.vendorExtensions.get("siblingDefaultIsEnum"))
                        || (prop.defaultValue != null
                                && !NO_DEFAULT_LITERALS.contains(prop.defaultValue.trim())));
    }

    /**
     * What the shared model pipeline gets from this run: the sanitiser and symbol words this
     * generator names with, and the type names its runtime declares under the run's options.
     * Built once, on first use after the options are read.
     */
    protected final PipelineInput pipelineInput() {
        if (pipelineInput == null) {
            final Map<String, String> tokens = new HashMap<>();
            final Object invoker = additionalProperties.get("invokerPackage");
            if (invoker != null) {
                tokens.put("invokerPackage", String.valueOf(invoker));
            }
            if (modelPackage != null) {
                tokens.put("modelPackage", modelPackage);
            }
            final Object module = additionalProperties.get("moduleName");
            if (module != null) {
                tokens.put("moduleName", String.valueOf(module));
            }
            pipelineInput = new PipelineInput(this::sanitizeName, specialCharReplacements,
                    allSdkOwnTypeNames(), tokens, this::expandModelLayout, discriminatorDefaults);
        }
        return pipelineInput;
    }

    @Nullable
    private PipelineInput pipelineInput;

    @Nullable
    private SharedModelGenerator.Result sharedResult;

    private boolean sharedBuilding;

    /**
     * The components the shared result was built from, entry by entry. The cache check compares each entry by identity, so a key that
     * is swapped for another while the map keeps its identity and size is still seen as a change.
     */
    private Map<String, Schema<?>> sharedComponents = java.util.Collections.emptyMap();

    /**
     * The shared pipeline's result for the document, built on first use and again when the components change: the decided models and
     * the tuple components. Null without a descriptor or a document, and while it is being built (a
     * name asked for during the build is the generator's own).
     */
    @SuppressWarnings("rawtypes")
    @Nullable
    protected final SharedModelGenerator.Result sharedModels() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (sharedBuilding || descriptor == null || openAPI == null
                || openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return sharedResult;
        }
        // Asked once per enum property and tuple reference. A rule may add a component after the first ask, so the result is kept only
        // while every entry is the same object as when it was built.
        final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        if (sharedResult != null && sameComponents(schemas)) {
            return sharedResult;
        }
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        for (final Map.Entry<String, Schema> e : schemas.entrySet()) {
            components.put(e.getKey(), e.getValue());
        }
        sharedBuilding = true;
        try {
            sharedResult = SharedModelGenerator.generate(components, descriptor, pipelineInput());
            sharedComponents = components;
        } finally {
            sharedBuilding = false;
        }
        for (final String diagnostic : sharedResult.diagnostics()) {
            LOGGER.warn("shared model generator: {}", diagnostic);
        }
        return sharedResult;
    }

    /** True when {@code schemas} holds the same keys, each bound to the same schema object, as the components the result was built from. */
    @SuppressWarnings({"rawtypes", "ReferenceEquality"})
    private boolean sameComponents(final Map<String, Schema> schemas) {
        if (schemas.size() != sharedComponents.size()) {
            return false;
        }
        for (final Map.Entry<String, Schema> e : schemas.entrySet()) {
            if (!sharedComponents.containsKey(e.getKey()) || sharedComponents.get(e.getKey()) != e.getValue()) {
                return false;
            }
        }
        return true;
    }

    /** The tuple component {@code name} as the shared pipeline decided it, or null when it is not one. */
    @Nullable
    protected final DecidedTuple sharedTuple(@Nullable final String name) {
        final SharedModelGenerator.Result generated = sharedModels();
        return generated == null || name == null ? null : generated.tuples().get(name);
    }

    /**
     * Hands each decided view the deprecation and read or write restriction its documentation states,
     * once the models are final, so that a template reads them from the view like every other flag.
     */
    private static void noteDocumentationFlags(final Map<String, ModelsMap> models) {
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model == null) {
                    continue;
                }
                final Object view = model.vendorExtensions.get("decided");
                if (view instanceof DecidedModel) {
                    final List<DecidedModel.Field> required = new ArrayList<>();
                    for (final CodegenProperty prop : model.requiredVars) {
                        final Object field = prop.vendorExtensions.get("decided");
                        if (field instanceof DecidedModel.Field) {
                            required.add((DecidedModel.Field) field);
                        }
                    }
                    ((DecidedModel) view).note(model.isDeprecated, required);
                }
                for (final List<CodegenProperty> properties : Arrays.asList(model.allVars, model.vars)) {
                    for (final CodegenProperty prop : properties) {
                        final Object field = prop.vendorExtensions.get("decided");
                        if (field instanceof DecidedModel.Field) {
                            ((DecidedModel.Field) field)
                                    .note(prop.deprecated, prop.isReadOnly, prop.isWriteOnly);
                        }
                    }
                }
            }
        }
    }

    /**
     * Runs the shared model pipeline ({@link SharedModelGenerator}) over the document's component
     * schemas when the language declares a {@link #modelDescriptor()}, and attaches each decided view
     * to the template context: {@code vendorExtensions.decided} on the model (a {@link DecidedModel})
     * and {@code vendorExtensions.decided} on each property (its {@link DecidedModel.Field}, matched by
     * wire name). Without a descriptor nothing runs. An invariant violation fails the generation.
     *
     * @param models every model, by schema name
     */
    @SuppressWarnings("rawtypes")
    protected void attachDecidedModels(final Map<String, ModelsMap> models) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || openAPI == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        for (final Map.Entry<String, Schema> e : openAPI.getComponents().getSchemas().entrySet()) {
            components.put(e.getKey(), e.getValue());
        }
        sharedResult = null;
        final SharedModelGenerator.Result generated = sharedModels();
        if (generated == null) {
            return;
        }
        additionalProperties.put("tupleTypes", new ArrayList<>(generated.tuples().values()));
        final Map<ModelId, DecidedModel> decided = generated.models();
        // A schema whose key the language escapes (a schema named default is ModelDefault) carries a name
        // that is not its key, so the decided model is found by its type name too.
        final Map<String, ModelId> idByTypeName = new HashMap<>();
        for (final Map.Entry<ModelId, DecidedModel> entry : decided.entrySet()) {
            idByTypeName.putIfAbsent(entry.getValue().typeName(), entry.getKey());
        }
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.name == null || model.name.trim().isEmpty()) {
                    continue;
                }
                final ModelId owner = decided.containsKey(ModelId.of(model.name)) ? ModelId.of(model.name)
                        : idByTypeName.getOrDefault(model.classname, ModelId.of(model.name));
                final DecidedModel view = decided.get(owner);
                if (view == null) {
                    continue;
                }
                model.vendorExtensions.put("decided", view);
                final Map<String, DecidedModel.Field> byWire = new HashMap<>();
                for (final DecidedModel.Field field : view.fields()) {
                    byWire.putIfAbsent(field.wireName(), field);
                }
                // A model that merges the properties of its composed variants (an allOf that wraps an
                // anyOf) declares none of its own: each property takes the decided field of the variant
                // that declares it.
                final Schema<?> source = components.get(owner.key());
                if (source != null) {
                    final Set<String> variants = new LinkedHashSet<>();
                    composedVariantNames(components, source, variants, 0);
                    for (final String variantName : variants) {
                        final DecidedModel variant = decided.get(ModelId.of(variantName));
                        if (variant == null) {
                            continue;
                        }
                        for (final DecidedModel.Field field : variant.fields()) {
                            if (byWire.putIfAbsent(field.wireName(), field) == null) {
                                view.adoptNested(variant.nestedEnums().stream()
                                        .filter(e -> field.name().equals(e.declaringField()))
                                        .collect(java.util.stream.Collectors.toList()));
                            }
                        }
                    }
                }
                if (view.fields().isEmpty() && model.vars != null) {
                    // The model merges its composed variants and declares no field of its own: it takes the
                    // decided field of each property it lists, in the order it lists them.
                    final List<DecidedModel.Field> adopted = new ArrayList<>();
                    for (final CodegenProperty prop : model.vars) {
                        final DecidedModel.Field field = byWire.get(prop.baseName);
                        if (field != null) {
                            adopted.add(field);
                        }
                    }
                    if (!adopted.isEmpty()) {
                        view.adoptFields(adopted);
                        byWire.clear();
                        for (final DecidedModel.Field field : view.fields()) {
                            byWire.putIfAbsent(field.wireName(), field);
                        }
                    }
                }
                for (final List<CodegenProperty> props :
                        Arrays.asList(model.vars, model.allVars, model.requiredVars, model.optionalVars)) {
                    if (props == null) {
                        continue;
                    }
                    for (final CodegenProperty prop : props) {
                        final DecidedModel.Field field = byWire.get(prop.baseName);
                        if (field != null) {
                            prop.vendorExtensions.put("decided", field);
                            prop.name = propertyName(prop.name, field.name(), model.allOf.isEmpty());
                            if (descriptor.decidedDefaults() && field.defaultText() != null) {
                                prop.defaultValue = field.defaultText();
                            }
                            final DecidedModel inlineEnum = inlineEnumOf(decided, owner, prop.baseName);
                            if (inlineEnum != null) {
                                prop.vendorExtensions.put("decidedEnum", inlineEnum);
                                if (prop.isContainer && prop.defaultValue != null) {
                                    CodegenProperty element = prop;
                                    while (element.items != null) {
                                        element = element.items;
                                    }
                                    prop.defaultValue = decidedElementDefault(prop.defaultValue, model.classname,
                                            element.datatypeWithEnum, inlineEnum.typeName());
                                }
                                if (descriptor.decidedDefaults() && field.defaultText() == null
                                        && prop.defaultValue != null && prop.isEnum && !prop.isContainer
                                        && !isQuotedLiteral(prop.defaultValue)
                                        && prop.defaultValue.contains(".")) {
                                    // A default the base derived (a const) names the enum as the shared model does.
                                    prop.defaultValue = inlineEnum.typeName()
                                            + prop.defaultValue.substring(prop.defaultValue.indexOf('.'));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * A container default whose elements name their inline enum as the shared model declares it. The
     * default is written before the models are decided, from the property's own spelling
     * ({@code Reply_channelsEnum}), alone or behind the owner's class name.
     *
     * @param literal the default as written
     * @param owner the class name of the model that owns the property
     * @param written the enum name the literal was written with
     * @param decided the declared type name of the enum
     */
    static String decidedElementDefault(
            final String literal, final String owner, final String written, final String decided) {
        if (decided.endsWith(written)) {
            return literal;
        }
        final String prefixed = decided.startsWith(owner) ? owner + written : written;
        return literal.replace(prefixed, decided).replace(written, decided);
    }

    /**
     * The name a property of a model keeps. The base numbers a property named {@code object} of an allOf model
     * against the word it gives the inline member, which is no member of the generated class, so the field was
     * declared as {@code object2} while the constructor and equality used the shared name.
     *
     * @param written the name the base gave the property
     * @param decided the name the shared model generator decided
     * @param plain true when the model composes nothing with allOf
     */
    static String propertyName(final String written, final String decided, final boolean plain) {
        return !plain && "object".equals(decided) ? decided : written;
    }

    /** Collects the components a schema composes through {@code oneOf} and {@code anyOf}, looking through {@code allOf} and its references. */
    @SuppressWarnings("rawtypes")
    private static void composedVariantNames(final Map<String, Schema<?>> components, final Schema<?> schema,
            final Set<String> names, final int depth) {
        if (depth > 4) {
            return;
        }
        final List<Schema> composed = new ArrayList<>();
        if (schema.getOneOf() != null) {
            composed.addAll(schema.getOneOf());
        }
        if (schema.getAnyOf() != null) {
            composed.addAll(schema.getAnyOf());
        }
        for (final Schema member : composed) {
            if (member.get$ref() != null) {
                names.add(ModelUtils.getSimpleRef(member.get$ref()));
            }
        }
        if (schema.getAllOf() != null) {
            for (final Schema member : schema.getAllOf()) {
                if (member.get$ref() == null) {
                    composedVariantNames(components, member, names, depth + 1);
                } else {
                    final Schema<?> target = components.get(ModelUtils.getSimpleRef(member.get$ref()));
                    if (target != null) {
                        composedVariantNames(components, target, names, depth + 1);
                    }
                }
            }
        }
    }

    /**
     * The decided enum an inline enum property of {@code owner} is: the enum at the property's
     * location, or, for an array of an inline enum, at the location of its item (one {@code Item}
     * per nesting level). Null when the property is no inline enum.
     */
    @Nullable
    private static DecidedModel inlineEnumOf(
            final Map<ModelId, DecidedModel> decided, final ModelId owner, final String wireName) {
        String location = wireName;
        for (int depth = 0; depth < 8; depth++) {
            final DecidedModel candidate = decided.get(ModelId.inline(owner, location));
            if (candidate != null && candidate.kind() == DecidedModel.Kind.ENUM) {
                return candidate;
            }
            location = location + "Item";
        }
        return null;
    }

    /**
     * Imports the module a date or date-time default is parsed through (the descriptor's
     * {@code DATE_DEFAULT} imports) into a model that has such a default, after the pass that turns
     * every import into a model import.
     */
    private void importDateDefaultModules(final Map<String, ModelsMap> models) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || descriptor.imports(ModelDescriptor.ImportRole.DATE_DEFAULT).isEmpty()) {
            return;
        }
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model == null || model.vars == null) {
                    continue;
                }
                for (final CodegenProperty prop : model.vars) {
                    if (buildsDateDefault(descriptor, prop)) {
                        model.imports.addAll(descriptor.imports(ModelDescriptor.ImportRole.DATE_DEFAULT));
                        break;
                    }
                }
            }
        }
    }

    /**
     * Removes the models of tuple components for a language whose tuple has no model file: every
     * reference to one already carries the positional type.
     */
    private void dropTupleModels(final Map<String, ModelsMap> result) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor == null || !descriptor.tuplesHaveNoModelFile()) {
            return;
        }
        for (final ModelsMap modelsMap : result.values()) {
            modelsMap.getModels().removeIf(
                    modelMap -> Boolean.TRUE.equals(modelMap.getModel().vendorExtensions.get("isTuple")));
        }
        result.values().removeIf(modelsMap -> modelsMap.getModels().isEmpty());
    }

    /**
     * Wires discriminator-to-subtype parent links (Gap 20), builds
     * fully-qualified model imports (Gap 24), removes the
     * discriminator property from child struct field lists (Gap 25),
     * and auto-injects the discriminator default on subtype models
     * (Gap K). Each step is gated by its own opt-in flag.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        attachDecidedModels(result);
        dropTupleModels(result);
        // Names every union variant before any template renders (#299), so the templates read
        // vendorExtensions.variantName and no language names a variant on its own.
        final Set<CodegenProperty> namedVariants = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                mapUnionMemberNames(modelMap.getModel());
                nameUnionVariants(modelMap.getModel(), namedVariants);
            }
        }
        markWritesNull(result);
        recordByteArrayExample(result);
        // Every copy of a property in one model takes the items the language set on the vars copy (#309).
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                shareItemsWithinModel(modelMap.getModel());
            }
        }
        // Every property's documentation type is computed here, after each language has finished its
        // own property post-processing, so a template only prints vendorExtensions.docType (#303, #304).
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                for (final List<CodegenProperty> props :
                        Arrays.asList(model.vars, model.allVars, model.requiredVars, model.optionalVars)) {
                    if (props != null) {
                        for (final CodegenProperty prop : props) {
                            computeDocType(prop, false);
                        }
                    }
                }
            }
        }
        // Decorator pass over model properties — runs BEFORE the
        // operation-level decorator pass (postProcessAllModels precedes
        // postProcessOperationsWithModels in the codegen pipeline).
        final Map<String, CodegenModel> modelsByName = new java.util.HashMap<>();
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                modelsByName.putIfAbsent(modelMap.getModel().classname, modelMap.getModel());
            }
        }
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.vars != null) {
                    for (final CodegenProperty prop : model.vars) {
                        populatePropertyDecorators(prop, modelsByName);
                    }
                }
                if (model.allVars != null) {
                    for (final CodegenProperty prop : model.allVars) {
                        populatePropertyDecorators(prop, modelsByName);
                    }
                }
            }
        }
        // Gap 20: Wire discriminator-based parent links. Unions claim their
        // variants in the order the spec declares them, so a variant reused by
        // a later union keeps the first union's supertype (F802).
        if (setsDiscriminatorParent()) {
            wireDiscriminatorParents(result);
        }
        markClassicDiscriminatorInheritance(result);
        // Every model import list is rebuilt from the walker before the per-model passes below.
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                if (modelMap.getModel() != null) {
                    generatedModelNames.add(modelMap.getModel().classname);
                }
            }
        }
        applyCentralModelImports(result);
        applyWireLiteralsToModels(result);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();

                // Gap 25: Remove discriminator property from child struct fields (Rust)
                if (removesDiscriminatorPropertyFromChildren()
                        && model.discriminator != null && !model.oneOf.isEmpty()) {
                    final String discPropName = model.discriminator.getPropertyBaseName();
                    for (final CodegenDiscriminator.MappedModel mapped :
                            model.discriminator.getMappedModels()) {
                        removeDiscriminatorFromChild(
                                result, mapped.getModelName(), discPropName);
                    }
                }
            }
        }
        applyDiscriminatorDefaults(result);

        // Heap-indirect properties that participate in a model reference cycle
        // (direct self-reference or mutual recursion) so value-type languages
        // (Rust, Swift) compile instead of producing an infinite-size type.
        if (indirectsRecursiveProperties()) {
            indirectRecursiveProperties(result);
        }
        // D189: the models the opt-in constraint validator checks, for its supporting file.
        final List<CodegenModel> constraintModels = ConstraintChecks.mark(result, openAPI);
        additionalProperties.put("constraintModels", constraintModels);
        additionalProperties.put(
                "constraintModelsBySubtype", ConstraintChecks.bySubtypeFirst(constraintModels));
        additionalProperties.put("hasConstraintModels", !constraintModels.isEmpty());
        overlaySpelledDefaults(result);
        importDateDefaultModules(result);
        final ModelDescriptor unionDescriptor = modelDescriptor();
        if (unionDescriptor != null && unionDescriptor.parentForm() == ModelDescriptor.ParentForm.UNION) {
            for (final ModelsMap modelsMap : result.values()) {
                for (final ModelMap modelMap : modelsMap.getModels()) {
                    final CodegenModel model = modelMap.getModel();
                    if (Boolean.TRUE.equals(model.vendorExtensions.get("x-allof-base"))) {
                        realiseClassicBaseAsUnion(model);
                    }
                }
            }
        }
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.fieldOrder() == ModelDescriptor.FieldOrder.STRUCT_DEFAULT_LAST) {
            for (final ModelsMap modelsMap : result.values()) {
                for (final ModelMap modelMap : modelsMap.getModels()) {
                    modelMap.getModel().vars.sort(Comparator.comparing(p -> hasStructDefault(p) ? 1 : 0));
                }
            }
        }
        noteDocumentationFlags(result);
        return result;
    }

    /**
     * The shared model tree carries scalar and enum defaults only. A default this codegen spelled for a
     * property outside the tree (a container, a model, a union or a discriminator default) is laid over
     * the decided field, so its presence flags (absentable, guarded, obsolete) agree with the property
     * the template prints.
     *
     * @param models every model, by schema name
     */
    private void overlaySpelledDefaults(final Map<String, ModelsMap> models) {
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final Object view = model.vendorExtensions.get("decided");
                if (!(view instanceof DecidedModel)) {
                    continue;
                }
                final Map<String, String> spelled = new HashMap<>();
                final Set<String> discriminators = new HashSet<>();
                final Set<String> containers = new HashSet<>();
                for (final List<CodegenProperty> props : Arrays.asList(model.vars, model.allVars)) {
                    if (props == null) {
                        continue;
                    }
                    for (final CodegenProperty prop : props) {
                        if (prop.isDiscriminator) {
                            discriminators.add(prop.baseName);
                        }
                        if (prop.defaultValue != null && !prop.defaultValue.isEmpty()
                                && !isImplicitContainerDefault(prop)) {
                            spelled.putIfAbsent(prop.baseName, prop.defaultValue);
                            if (prop.isContainer) {
                                containers.add(prop.baseName);
                            }
                        }
                    }
                }
                final List<DecidedModel.Field> replaced = new ArrayList<>();
                final Map<String, DecidedModel.Field> byWire = new HashMap<>();
                for (final DecidedModel.Field field : ((DecidedModel) view).fields()) {
                    DecidedModel.Field next = field;
                    if (field.defaultText() == null && spelled.containsKey(field.wireName())) {
                        next = field.withSpelledDefault(spelled.get(field.wireName()),
                                containers.contains(field.wireName()), modelDescriptor());
                    }
                    final String bare = unwrappedAliasDefault(next);
                    if (bare != null) {
                        next = next.withDefault(bare);
                    }
                    next.emptyDefault(isEmptyCollectionDefault(next.defaultText()));
                    if (discriminators.contains(next.wireName())) {
                        next = next.asDiscriminator();
                    }
                    replaced.add(next);
                    byWire.putIfAbsent(next.wireName(), next);
                }
                model.vendorExtensions.put("decided", ((DecidedModel) view).withFields(replaced));
                for (final List<CodegenProperty> props :
                        Arrays.asList(model.vars, model.allVars, model.requiredVars, model.optionalVars)) {
                    if (props == null) {
                        continue;
                    }
                    for (final CodegenProperty prop : props) {
                        final DecidedModel.Field field = byWire.get(prop.baseName);
                        if (field != null) {
                            prop.vendorExtensions.put("decided", field);
                        }
                    }
                }
            }
        }
    }

    /** Whether a spelled default is the descriptor's literal for an empty list or map. */
    private boolean isEmptyCollectionDefault(@Nullable final String text) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (text == null || descriptor == null) {
            return false;
        }
        for (final ModelDescriptor.DefaultForm form : Arrays.asList(
                ModelDescriptor.DefaultForm.LIST, ModelDescriptor.DefaultForm.EMPTY_MAP)) {
            if (descriptor.defaultForm(form) != null && text.equals(defaultForm(form, "", ""))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the default of a property is the empty container the base class hands back for a
     * container with no default of its own, on an optional property of a language that leaves such a
     * container null.
     */
    private boolean isImplicitContainerDefault(final CodegenProperty prop) {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.skipsImplicitContainerDefaults() && prop.isContainer
                && !prop.required && !Boolean.TRUE.equals(prop.vendorExtensions.get("containerDefault"));
    }

    /**
     * A union that is a type alias has no constructor, so the default of a field of that type is the
     * branch literal itself and not {@code new Union(literal)}; null when nothing is to unwrap.
     */
    @Nullable
    private static String unwrappedAliasDefault(final DecidedModel.Field field) {
        final String text = field.defaultText();
        final Shape shape = field.shape();
        if (text == null || shape == null || !shape.unionAlias()) {
            return null;
        }
        final String prefix = "new " + shape.refName() + "(";
        return text.startsWith(prefix) && text.endsWith(")")
                ? text.substring(prefix.length(), text.length() - 1) : null;
    }

    /**
     * Whether a property counts as defaulted for {@link ModelDescriptor.FieldOrder#STRUCT_DEFAULT_LAST}:
     * it has a default, or its {@code $ref} carries a sibling enum default (F866), which is written
     * as a default although the property's own {@code defaultValue} is empty.
     *
     * @param property the property
     * @return whether the property is ordered with the defaulted fields
     */
    public static boolean hasStructDefault(final CodegenProperty property) {
        return property.defaultValue != null
                || Boolean.TRUE.equals(property.vendorExtensions.get("siblingDefaultIsEnum"));
    }

    // =========================================================================
    // Central model imports: one walker names every model a file prints
    // =========================================================================

    /**
     * The names of the models a model file prints: the properties (vars, allVars, requiredVars,
     * optionalVars, their items and map values), the composed members (oneOf, anyOf, allOf), the
     * parent, the interfaces, the discriminator mapping targets and the additionalProperties value.
     * Resolved from the final model and property types (complexType, baseType), never from a
     * dataType string. The model's own class and every name that is not a model are left out.
     *
     * @param model the model whose file is being written
     * @param knownModels the classnames of every model in the document
     * @return the model names the file imports, sorted
     */
    protected Set<String> referencedModelNames(
            final CodegenModel model, final Set<String> knownModels) {
        final Set<String> names = new TreeSet<>();
        final Set<CodegenProperty> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final List<CodegenProperty> props :
                Arrays.asList(model.vars, model.allVars, model.requiredVars, model.optionalVars)) {
            if (props != null) {
                for (final CodegenProperty prop : props) {
                    collectPropertyModelNames(prop, names, seen);
                }
            }
        }
        final Object additional = model.vendorExtensions.get("additionalPropertiesValue");
        if (additional instanceof CodegenProperty) {
            collectPropertyModelNames((CodegenProperty) additional, names, seen);
        }
        addNonNull(names, model.parent);
        /* A schema that only refers to a union is that union, although the base model lists no member of it. */
        final Object view = model.vendorExtensions.get("decided");
        if (view instanceof DecidedModel) {
            for (final DecidedModel.Variant variant : ((DecidedModel) view).variants()) {
                if (((DecidedModel) view).kind() == DecidedModel.Kind.UNION && variant.reference()) {
                    names.add(variant.typeText());
                }
            }
        }
        final ModelDescriptor descriptor = modelDescriptor();
        /* A language that flattens a composition into its properties prints member names only in a
         * union file, so no other file imports them. */
        final boolean flattened = descriptor != null && descriptor.flattensComposition()
                && model.oneOf.isEmpty() && model.anyOf.isEmpty();
        if (!flattened) {
            addComposedMemberNames(names, model.oneOf);
            addComposedMemberNames(names, model.anyOf);
            addComposedMemberNames(names, model.allOf);
            addNonNull(names, model.interfaces);
            if (model.discriminator != null && model.discriminator.getMappedModels() != null) {
                for (final CodegenDiscriminator.MappedModel mapped
                        : model.discriminator.getMappedModels()) {
                    names.add(mapped.getModelName());
                }
            }
        }
        names.retainAll(knownModels);
        names.remove(model.classname);
        names.removeAll(importedOutsideTheFileBody(model));
        return names;
    }

    /**
     * Whether a model file imports the other models it refers to. The default is {@code true}. A
     * language whose models share one package or namespace returns {@code false}: a sibling
     * import there is unused, and the linter reports it.
     *
     * @return whether a model file gets imports for the models it references
     */
    protected boolean modelFilesImportModels() {
        return true;
    }

    /**
     * Model names a file names in its header instead of its import list. A language whose class
     * statement needs a base at the top of the module returns that base here, so the generic
     * list does not repeat it. Default: none.
     *
     * @param model the model whose file is being written
     * @return the names to leave out of the import list
     */
    protected Set<String> importedOutsideTheFileBody(final CodegenModel model) {
        return Set.of();
    }

    /**
     * The names of the models an operations file prints: every parameter's type, the body, the
     * return type and each response's type (a streamed operation's item type is its 2xx response
     * type). Resolved the same way as {@link #referencedModelNames(CodegenModel, Set)}.
     *
     * @param op the operation
     * @param knownModels the classnames of every model in the document
     * @return the model names the operation uses, sorted
     */
    protected Set<String> referencedModelNames(
            final CodegenOperation op, final Set<String> knownModels) {
        final Set<String> names = new TreeSet<>();
        final Set<CodegenProperty> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (op.allParams != null) {
            for (final CodegenParameter param : op.allParams) {
                collectParameterModelNames(param, names, seen);
            }
        }
        collectParameterModelNames(op.bodyParam, names, seen);
        addNonNull(names, op.returnBaseType);
        collectPropertyModelNames(op.returnProperty, names, seen);
        if (op.responses != null) {
            for (final CodegenResponse response : op.responses) {
                if (response != null) {
                    addNonNull(names, response.baseType);
                    collectPropertyModelNames(response.items, names, seen);
                }
            }
        }
        names.retainAll(knownModels);
        return names;
    }

    /** Adds the model names one property refers to, through its items and map values. */
    private static void collectPropertyModelNames(
            @Nullable final CodegenProperty prop,
            final Set<String> names,
            final Set<CodegenProperty> seen) {
        if (prop == null || !seen.add(prop)) {
            return;
        }
        addNonNull(names, prop.complexType);
        if (prop.complexType == null && prop.isModel) {
            addNonNull(names, prop.baseType);
        }
        collectPropertyModelNames(prop.items, names, seen);
        collectPropertyModelNames(prop.additionalProperties, names, seen);
    }

    /**
     * Adds the model names one parameter refers to: its base type, the identifiers of its declared
     * type and its items. A parameter whose schema is an inline composition has no base type, only
     * the declared type ({@code Row1278PATHPARAMETERItemParameter}), so the identifiers of that
     * type are candidates too; the caller keeps only the known models.
     */
    protected static void collectParameterModelNames(
            @Nullable final CodegenParameter param,
            final Set<String> names,
            final Set<CodegenProperty> seen) {
        if (param == null) {
            return;
        }
        addNonNull(names, param.baseType);
        addComposedMemberNames(names, param.dataType == null ? null : List.of(param.dataType));
        collectPropertyModelNames(param.items, names, seen);
    }

    /**
     * Adds the model names a composed member spells out. A member that wraps a model in a type, such as
     * {@code List[Item]} for an array variant of an anyOf, is one string, so every identifier in it is
     * a candidate; the caller keeps only the known models.
     */
    private static void addComposedMemberNames(final Set<String> names, @Nullable final Collection<String> members) {
        if (members == null) {
            return;
        }
        for (final String member : members) {
            final java.util.regex.Matcher identifiers = COMPOSED_MEMBER_IDENTIFIER.matcher(member);
            while (identifiers.find()) {
                names.add(identifiers.group());
            }
        }
    }

    private static final Pattern COMPOSED_MEMBER_IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private static void addNonNull(final Set<String> names, @Nullable final String name) {
        if (name != null) {
            names.add(name);
        }
    }

    private static void addNonNull(final Set<String> names, @Nullable final Collection<String> more) {
        if (more != null) {
            names.addAll(more);
        }
    }

    /**
     * The import entry a language's model templates consume for one model name: a map with the
     * {@code classname} and the {@code filename} of the model, the shape the import context list
     * of {@link #getModelImportContextKey()} holds. Languages that do not import models one by
     * one return {@code null} and get no import list at all.
     *
     * @param modelName the classname of a model
     * @return the import entry, or {@code null} when the language imports no model individually
     */
    @Nullable
    protected Map<String, String> modelImportEntry(final String modelName) {
        if (getModelImportContextKey() == null) {
            return null;
        }
        final Map<String, String> entry = new LinkedHashMap<>();
        entry.put("classname", modelName);
        entry.put("filename", toModelFilename(modelName));
        return entry;
    }

    /** Key of the wire name escaped for the default quote character of the language. */
    static final String WIRE_LITERAL = "wireLiteral";
    /** Key of the wire name escaped for a double-quoted literal. */
    static final String WIRE_LITERAL_DOUBLE = "wireLiteralDouble";
    /** Key of the wire name escaped for a single-quoted literal. */
    static final String WIRE_LITERAL_SINGLE = "wireLiteralSingle";

    /**
     * Computes the escaped wire name of one property or parameter, once, for every template that
     * prints it inside a string literal. {@code wireLiteral} is the body for the language's default
     * quote; {@code wireLiteralDouble} and {@code wireLiteralSingle} are the bodies for a literal
     * written with the other quote. Templates print these triple-stashed, never the raw baseName.
     */
    protected void applyWireLiteral(final @Nullable Object carrier, final String baseName) {
        final Map<String, Object> ext;
        if (carrier instanceof CodegenProperty) {
            final CodegenProperty property = (CodegenProperty) carrier;
            if (property.vendorExtensions == null) {
                property.vendorExtensions = new HashMap<>();
            }
            ext = property.vendorExtensions;
        } else if (carrier instanceof CodegenParameter) {
            final CodegenParameter parameter = (CodegenParameter) carrier;
            if (parameter.vendorExtensions == null) {
                parameter.vendorExtensions = new HashMap<>();
            }
            ext = parameter.vendorExtensions;
        } else {
            return;
        }
        final String text = Objects.toString(baseName, "");
        ext.put(WIRE_LITERAL, stringLiteralBody(text));
        ext.put(WIRE_LITERAL_DOUBLE, stringLiteralBody(text, '"'));
        ext.put(WIRE_LITERAL_SINGLE, stringLiteralBody(text, '\''));
    }

    /** Computes the escaped wire names of every property of every model (see applyWireLiteral). */
    protected void applyWireLiteralsToModels(final Map<String, ModelsMap> result) {
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                for (final List<CodegenProperty> props : List.of(
                        nullToEmpty(model.vars), nullToEmpty(model.allVars),
                        nullToEmpty(model.requiredVars), nullToEmpty(model.optionalVars),
                        nullToEmpty(model.parentVars))) {
                    for (final CodegenProperty prop : props) {
                        applyWireLiteralTree(prop, "");
                    }
                }
            }
        }
    }

    /**
     * Computes the wire names of a property and of the items a template opens with {@code {{#items}}}
     * (the element of an array or the value of a map). An item has no baseName of its own, so, as a raw {@code {{baseName}}}
     * resolved up the context stack, it takes the name of the property it belongs to.
     */
    private void applyWireLiteralTree(final CodegenProperty property, final String inherited) {
        final String text = property.baseName != null ? property.baseName : inherited;
        applyWireLiteral(property, text);
        if (property.items != null) {
            applyWireLiteralTree(property.items, text);
        }
    }

    /** Computes the escaped wire names of every parameter of every operation (see applyWireLiteral). */
    protected void applyWireLiteralsToOperations(final OperationsMap objs) {
        for (final CodegenOperation op : objs.getOperations().getOperation()) {
            for (final List<CodegenParameter> params : List.of(
                    nullToEmpty(op.allParams), nullToEmpty(op.pathParams), nullToEmpty(op.queryParams),
                    nullToEmpty(op.headerParams), nullToEmpty(op.cookieParams), nullToEmpty(op.formParams),
                    nullToEmpty(op.bodyParams), nullToEmpty(op.requiredParams), nullToEmpty(op.optionalParams))) {
                for (final CodegenParameter param : params) {
                    applyWireLiteralToParameter(param);
                }
            }
            if (op.bodyParam != null) {
                applyWireLiteralToParameter(op.bodyParam);
            }
        }
    }

    /** Computes a parameter's wire names, and those of the items a template opens from it. */
    private void applyWireLiteralToParameter(final CodegenParameter param) {
        applyWireLiteral(param, param.baseName);
        if (param.items != null) {
            applyWireLiteralTree(param.items, Objects.toString(param.baseName, ""));
        }
    }

    private static <T> List<T> nullToEmpty(@Nullable final List<T> list) {
        return list == null ? List.of() : list;
    }

    /**
     * Rewrites the model imports of every model file from the walker: a known model the file does
     * not reference is dropped, a referenced one is added, and everything that is not a model
     * import is left alone. Runs last in {@link #postProcessAllModels}, so no earlier pass can
     * leave an import behind or drop one.
     */
    protected void applyCentralModelImports(final Map<String, ModelsMap> result) {
        final Set<String> known = new TreeSet<>();
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                /* A scalar alias is written to no file, so no file can import it; a property that
                 * only shares its name (Item, Status) must not be taken for a use of it. */
                if (!modelMap.getModel().isAlias) {
                    known.add(modelMap.getModel().classname);
                }
            }
        }
        modelImportPaths = modelImportPathTable(known, result);
        final String contextKey = getModelImportContextKey();
        for (final ModelsMap modelsMap : result.values()) {
            final Set<String> fileNames = new TreeSet<>();
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final Set<String> names = modelFilesImportModels()
                        ? referencedModelNames(model, known)
                        : new TreeSet<>();
                fileNames.addAll(names);
                model.imports.removeIf(imp -> known.contains(imp) && !names.contains(imp));
                model.imports.addAll(names);
                if (contextKey != null) {
                    final List<Map<String, String>> importList = new ArrayList<>();
                    for (final String name : names) {
                        final Map<String, String> entry = modelImportEntry(name);
                        if (entry != null) {
                            importList.add(entry);
                        }
                    }
                    final List<Map<String, String>> kept = filterModelImports(model, importList);
                    modelMap.put(contextKey, kept);
                    modelMap.put("has" + Character.toUpperCase(contextKey.charAt(0))
                            + contextKey.substring(1), !kept.isEmpty());
                }
            }
            rewriteFileModelImports(modelsMap, known, fileNames);
        }
    }

    /**
     * Brings the file-level import list of a model file in line with the walker: entries that name
     * a known model the file does not use are dropped, the names it uses are added, and the list
     * stays sorted as the shared generator sorts it.
     */
    private void rewriteFileModelImports(
            final ModelsMap modelsMap, final Set<String> known, final Set<String> fileNames) {
        final Set<String> knownPaths = new HashSet<>();
        for (final String name : known) {
            knownPaths.add(toModelImport(name));
        }
        final Set<String> wantedPaths = new HashSet<>();
        for (final String name : fileNames) {
            final String mapping = importMapping().get(name);
            wantedPaths.add(mapping != null ? mapping : toModelImport(name));
        }
        final List<Map<String, String>> imports = new ArrayList<>();
        final Set<String> present = new HashSet<>();
        for (final Map<String, String> entry : Objects.requireNonNullElse(
                modelsMap.getImports(), List.<Map<String, String>>of())) {
            final String path = entry.get("import");
            if (path != null && knownPaths.contains(path) && !wantedPaths.contains(path)) {
                continue;
            }
            imports.add(entry);
            if (path != null) {
                present.add(path);
            }
        }
        for (final String path : wantedPaths) {
            if (path != null && !present.contains(path)
                    && !defaultIncludes().contains(path)) {
                final Map<String, String> entry = new HashMap<>();
                entry.put("import", path);
                imports.add(entry);
            }
        }
        imports.sort(Comparator.comparing(entry -> entry.getOrDefault("import", "")));
        modelsMap.setImports(imports);
    }

    /**
     * Opt-in flag: value-type languages (Rust, Swift) must heap-indirect a
     * property that participates in a model reference cycle, or the generated
     * type has infinite size and fails to compile. Default {@code false}.
     */
    protected boolean indirectsRecursiveProperties() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.boxing() == ModelDescriptor.Boxing.INDIRECTION;
    }

    /**
     * Marks a single scalar model property that participates in a reference
     * cycle so the model template emits the language's heap indirection (Rust
     * {@code Box<T>}, Swift {@code @Indirect}). Called for the property's copy
     * in every var list, so it must be idempotent. Only invoked when
     * {@link #indirectsRecursiveProperties()} is {@code true}. Default no-op.
     */
    protected void markRecursiveProperty(CodegenProperty prop) {
        // A language with a descriptor that boxes recursive edges stores the property behind its
        // indirection, which the template reads as isSelfRecursive; others override.
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor != null && descriptor.boxing() == ModelDescriptor.Boxing.INDIRECTION) {
            prop.vendorExtensions.put("isSelfRecursive", true);
        }
    }

    /**
     * Heap-indirects every scalar (non-container) model-typed property that
     * participates in a reference cycle — a direct self-reference (a TreeNode
     * whose {@code child} is a TreeNode) or mutual recursion (Department.lead
     * -> Employee.department -> Department). Builds a directed graph over scalar
     * model references keyed by class name and, for each such property
     * {@code M.f} of type {@code T}, marks it when {@code T} can reach {@code M}
     * (so {@code M -> T -> ... -> M} closes a cycle). The mark is applied to the
     * property's copy in EVERY var list (vars/allVars/requiredVars/optionalVars)
     * because the field declaration and the constructor read different lists; a
     * boxed field with an unboxed constructor parameter would not compile (Rust
     * E0308).
     */
    private void indirectRecursiveProperties(Map<String, ModelsMap> models) {
        final Set<String> modelNames = new HashSet<>();
        for (final ModelsMap mm : models.values()) {
            for (final ModelMap m : mm.getModels()) {
                modelNames.add(m.getModel().classname);
            }
        }
        final Map<String, Set<String>> graph = new HashMap<>();
        for (final ModelsMap mm : models.values()) {
            for (final ModelMap m : mm.getModels()) {
                final CodegenModel model = m.getModel();
                final Set<String> targets =
                        graph.computeIfAbsent(model.classname, k -> new HashSet<>());
                if (model.vars != null) {
                    for (final CodegenProperty p : model.vars) {
                        if (!p.isContainer
                                && p.complexType != null
                                && modelNames.contains(p.complexType)) {
                            targets.add(p.complexType);
                        }
                    }
                }
                if (recursesThroughUnionVariants()) {
                    for (final Set<String> variants :
                            List.of(unionVariantsOf(model.oneOf), unionVariantsOf(model.anyOf))) {
                        for (final String variant : variants) {
                            if (modelNames.contains(variant)) {
                                targets.add(variant);
                            }
                        }
                    }
                }
            }
        }
        for (final ModelsMap mm : models.values()) {
            for (final ModelMap m : mm.getModels()) {
                final CodegenModel model = m.getModel();
                for (final List<CodegenProperty> list : List.of(
                        model.vars == null ? List.<CodegenProperty>of() : model.vars,
                        model.allVars == null ? List.<CodegenProperty>of() : model.allVars,
                        model.requiredVars == null
                                ? List.<CodegenProperty>of() : model.requiredVars,
                        model.optionalVars == null
                                ? List.<CodegenProperty>of() : model.optionalVars)) {
                    for (final CodegenProperty p : list) {
                        if (!p.isContainer
                                && p.complexType != null
                                && modelNames.contains(p.complexType)
                                && reachesModel(graph, p.complexType, model.classname,
                                        new HashSet<>())) {
                            markRecursiveProperty(p);
                        }
                    }
                }
                if (recursesThroughUnionVariants() && model.getComposedSchemas() != null) {
                    /* A cycle that closes through a union variant, with no property in between (a union
                     * whose variant is the union itself, RC-11), is boxed on the variant. */
                    for (final List<CodegenProperty> variants : Arrays.asList(
                            model.getComposedSchemas().getOneOf(), model.getComposedSchemas().getAnyOf())) {
                        if (variants == null) {
                            continue;
                        }
                        for (final CodegenProperty variant : variants) {
                            final String target = variant.complexType != null
                                    ? variant.complexType : variant.dataType;
                            if (!variant.isContainer && target != null && modelNames.contains(target)
                                    && reachesModel(graph, target, model.classname, new HashSet<>())) {
                                markRecursiveProperty(variant);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Opt-in for {@link #indirectRecursiveProperties}: whether a {@code oneOf} or {@code anyOf} union is an
     * edge of a reference cycle. A value-type language that stores a union as an enum holding its variants
     * by value (Rust, Swift) cannot size a struct whose property reaches the union back to itself, so the
     * cycle's property needs the indirection. A language whose union is an interface (Go) does not. Default
     * {@code false}.
     */
    protected boolean recursesThroughUnionVariants() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor != null && descriptor.boxesUnionVariants();
    }

    private static Set<String> unionVariantsOf(final @Nullable Set<String> variants) {
        return variants == null ? Set.of() : variants;
    }

    /**
     * Depth-first reachability over the scalar model-reference graph: returns
     * true when {@code target} is reachable from {@code start} (inclusive — a
     * direct self-reference where {@code start == target} returns true).
     */
    private static boolean reachesModel(
            Map<String, Set<String>> graph, String start, String target, Set<String> seen) {
        if (start.equals(target)) {
            return true;
        }
        if (!seen.add(start)) {
            return false;
        }
        final Set<String> next = graph.get(start);
        if (next != null) {
            for (final String n : next) {
                if (reachesModel(graph, n, target, seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether the model is the base of a classic allOf inheritance: it carries
     * a discriminator but is not a oneOf or anyOf union, and at least one
     * schema maps to it through the discriminator (explicit mapping or the
     * implicit schema name of a child that composes it with allOf).
     */
    static boolean isClassicDiscriminatorBase(final CodegenModel model) {
        return model.discriminator != null
                && model.oneOf.isEmpty()
                && model.anyOf.isEmpty()
                && model.discriminator.getMappedModels() != null
                && !model.discriminator.getMappedModels().isEmpty();
    }

    /**
     * Marks classic allOf inheritance for the templates (issue #104). The
     * base gets {@code x-allof-base}; each mapped child that composes the
     * base (its {@code parent} is the base) gets {@code x-allof-child}, and
     * every property of the child that the base already declares gets
     * {@code x-inherited} in each of the child's property lists, so a
     * template can leave it to the base while the flattened lists stay
     * complete for languages that repeat the fields.
     */
    void markClassicDiscriminatorInheritance(final Map<String, ModelsMap> allModels) {
        final Map<String, CodegenModel> byClass = new HashMap<>();
        for (final ModelsMap modelsMap : allModels.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                byClass.put(modelMap.getModel().classname, modelMap.getModel());
            }
        }
        for (final CodegenModel base : byClass.values()) {
            if (!isClassicDiscriminatorBase(base)) {
                continue;
            }
            final Set<String> baseProps = new HashSet<>();
            for (final CodegenProperty p : base.vars) {
                baseProps.add(p.baseName);
            }
            boolean any = false;
            for (final CodegenDiscriminator.MappedModel mapped :
                    base.discriminator.getMappedModels()) {
                final CodegenModel child = byClass.get(mapped.getModelName());
                if (child == null || !base.classname.equals(child.parent)) {
                    continue;
                }
                any = true;
                for (final List<CodegenProperty> list : List.of(
                        child.vars, child.allVars, child.requiredVars,
                        child.optionalVars, child.readWriteVars)) {
                    if (list == null) {
                        continue;
                    }
                    for (final CodegenProperty p : list) {
                        if (baseProps.contains(p.baseName)) {
                            p.vendorExtensions.put("x-inherited", true);
                        }
                    }
                }
            }
            if (any) {
                base.vendorExtensions.put("x-allof-base", true);
            }
        }
    }

    /**
     * Claims every mapped variant of each discriminated union for that union,
     * visiting the unions in the order the spec declares them (alphabetical
     * when the declaration order is unknown). The first union to claim a
     * variant keeps it.
     */
    void wireDiscriminatorParents(Map<String, ModelsMap> allModels) {
        final List<String> declared = new ArrayList<>();
        if (openAPI != null && openAPI.getComponents() != null
                && openAPI.getComponents().getSchemas() != null) {
            declared.addAll(openAPI.getComponents().getSchemas().keySet());
        }
        final List<CodegenModel> unions = new ArrayList<>();
        for (final ModelsMap modelsMap : allModels.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.discriminator != null && !model.oneOf.isEmpty()) {
                    unions.add(model);
                }
            }
        }
        unions.sort(
                Comparator.comparingInt(
                                (CodegenModel m) -> {
                                    final int at = declared.indexOf(m.name);
                                    return at < 0 ? Integer.MAX_VALUE : at;
                                })
                        .thenComparing(m -> m.classname));
        for (final CodegenModel union : unions) {
            for (final CodegenDiscriminator.MappedModel mapped :
                    union.discriminator.getMappedModels()) {
                setParentOnChild(allModels, mapped.getModelName(), union.classname);
            }
        }
    }

    /**
     * Sets {@code parent} and {@code parentSchema} on a child
     * model (identified by {@code childName}) to {@code parentName},
     * but only if the child does not already have a parent. The first
     * union that claims a variant keeps it: a later union that reuses
     * the same variant never re-parents it (F802), so a variant's
     * supertype does not depend on which union happens to be visited
     * last.
     *
     * @return {@code true} when this call claimed the child
     */
    static boolean setParentOnChild(
            Map<String, ModelsMap> allModels, String childName, String parentName) {
        final ModelsMap childModels = allModels.get(childName);
        if (childModels == null) {
            return false;
        }
        boolean claimed = false;
        for (final ModelMap modelMap : childModels.getModels()) {
            final CodegenModel child = modelMap.getModel();
            if (child.parent == null) {
                child.parent = parentName;
                child.parentSchema = parentName;
                claimed = true;
            }
        }
        return claimed;
    }

    /**
     * Removes the named discriminator property from all field lists
     * ({@code vars}, {@code requiredVars}, {@code optionalVars},
     * {@code allVars}, {@code readWriteVars}) of the child model
     * identified by {@code childName}.
     */
    private static void removeDiscriminatorFromChild(
            Map<String, ModelsMap> allModels, String childName, String discPropName) {
        final ModelsMap childModels = allModels.get(childName);
        if (childModels == null) {
            return;
        }
        for (final ModelMap modelMap : childModels.getModels()) {
            final CodegenModel child = modelMap.getModel();
            child.vars.removeIf(p -> discPropName.equals(p.baseName));
            child.requiredVars.removeIf(p -> discPropName.equals(p.baseName));
            child.optionalVars.removeIf(p -> discPropName.equals(p.baseName));
            child.allVars.removeIf(p -> discPropName.equals(p.baseName));
            child.readWriteVars.removeIf(p -> discPropName.equals(p.baseName));
        }
    }

    /**
     * Gap K: defaults each variant's discriminator property to its mapping value, so serialization
     * writes it. A value the document maps wins over the schema name another union implies for the
     * same variant, so the unions with a mapping are applied last.
     */
    void applyDiscriminatorDefaults(final Map<String, ModelsMap> result) {
        if (!setsDiscriminatorDefaultOnChildren()) {
            return;
        }
        final List<CodegenModel> unions = new ArrayList<>();
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.discriminator != null && (!model.oneOf.isEmpty() || isClassicDiscriminatorBase(model))) {
                    unions.add(model);
                }
            }
        }
        unions.sort(Comparator.comparing(model -> model.discriminator.getMapping() != null
                && !model.discriminator.getMapping().isEmpty()));
        for (final CodegenModel model : unions) {
            final String discPropName = model.discriminator.getPropertyBaseName();
            final boolean demote = demotesDiscriminatorFromRequiredVars();
            final boolean resort = sortVarsByDefaultValue();
            for (final CodegenDiscriminator.MappedModel mapped : model.discriminator.getMappedModels()) {
                /* A schema that composes a discriminated oneOf through allOf is a descendant in
                 * the generator's mapping, but it is not one of the union's variants, so the
                 * union's discriminator values are not its own. */
                if (!model.oneOf.isEmpty() && !model.oneOf.contains(mapped.getModelName())) {
                    continue;
                }
                setDiscriminatorDefaultOnChild(result, mapped.getModelName(), discPropName,
                        formatDiscriminatorDefaultValue(mapped.getMappingName()), demote, resort);
            }
        }
    }

    /**
     * Sets {@code defaultValue} on the discriminator property of the
     * child model identified by {@code childName} (Gap K). The
     * property keeps its required JSON shape in {@code vars} /
     * {@code allVars} (so generated field declarations remain
     * non-nullable). When {@code demote} is {@code true} it is also
     * moved from {@code requiredVars} to {@code optionalVars} for
     * languages whose constructor templates split required and
     * optional parameter lists. When {@code resort} is {@code true},
     * {@code vars} and {@code allVars} are re-sorted by presence of
     * {@code defaultValue} (Elixir defstruct ordering).
     */
    private void setDiscriminatorDefaultOnChild(
            Map<String, ModelsMap> allModels,
            String childName,
            String discPropName,
            String defaultLiteral,
            boolean demote,
            boolean resort) {
        final ModelsMap childModels = allModels.get(childName);
        if (childModels == null) {
            return;
        }
        for (final ModelMap modelMap : childModels.getModels()) {
            final CodegenModel child = modelMap.getModel();
            CodegenProperty target = applyDiscriminatorDefault(
                    child, child.vars, discPropName, defaultLiteral);
            final CodegenProperty fromAllVars = applyDiscriminatorDefault(
                    child, child.allVars, discPropName, defaultLiteral);
            if (target == null) {
                target = fromAllVars;
            }
            applyDiscriminatorDefault(child, child.readWriteVars, discPropName, defaultLiteral);
            applyDiscriminatorDefault(child, child.requiredVars, discPropName, defaultLiteral);
            applyDiscriminatorDefault(child, child.optionalVars, discPropName, defaultLiteral);

            if (demote) {
                child.requiredVars.removeIf(p -> discPropName.equals(p.baseName));
                if (target != null) {
                    final boolean alreadyOptional = child.optionalVars.stream()
                            .anyMatch(p -> discPropName.equals(p.baseName));
                    if (!alreadyOptional) {
                        child.optionalVars.add(target);
                    }
                }
                child.hasRequired = !child.requiredVars.isEmpty();
            }

            if (resort) {
                child.vars.sort(
                        Comparator.comparing(p -> p.defaultValue != null ? 1 : 0));
                child.allVars.sort(
                        Comparator.comparing(p -> p.defaultValue != null ? 1 : 0));
            }
        }
    }

    @Nullable
    private CodegenProperty applyDiscriminatorDefault(
            CodegenModel child,
            @Nullable List<CodegenProperty> props,
            String discPropName,
            String defaultLiteral) {
        if (props == null) {
            return null;
        }
        CodegenProperty found = null;
        for (final CodegenProperty prop : props) {
            if (discPropName.equals(prop.baseName)) {
                prop.defaultValue = discriminatorDefaultFor(child, prop, defaultLiteral);
                prop.isDiscriminator = true;
                if (found == null) {
                    found = prop;
                }
            }
        }
        return found;
    }

    /**
     * Strips the parent type from a model when the parent is
     * a language primitive, a mapped type, or an instantiation
     * type. These pseudo-parents arise from allOf with
     * primitive base types and would generate invalid
     * inheritance in the output language.
     */
    protected void stripPrimitiveParent(CodegenModel model) {
        Optional.ofNullable(model.parent)
                .map(
                        parent -> {
                            final int idx = parent.indexOf('<');
                            return idx >= 0 ? parent.substring(0, idx) : parent;
                        })
                .filter(
                        base ->
                                languageSpecificPrimitives.contains(base)
                                        || typeMapping.containsValue(base)
                                        || instantiationTypes.containsValue(base))
                .ifPresent(
                        ignored -> {
                            model.parent = null;
                            model.parentModel = null;
                        });
    }

    /** Named Docker volume that caches downloads across formatter runs. */
    private static final String FORMATTER_CACHE_VOLUME = "openapi-generator-plus-formatter-cache";

    /**
     * Builds the {@code docker run} invocation for the language formatter
     * (output directory bind-mounted at {@code /app}, commands joined with
     * {@code &&} and run via {@code sh -c}) and delegates execution to
     * {@link DockerFormatter#run}.
     *
     * <p>{@link DockerFormatter} serializes formatter containers across the
     * whole JVM and fails loudly on any error, so a formatter failure can
     * never be silently swallowed into unformatted, non-deterministic output.
     */
    protected void runFormatterInDocker(String dockerImage, String... commands) {
        // Opt-out for callers that only inspect the generated text and do not
        // care how it is laid out — the fixture-vocabulary leak check generates
        // all twelve SDKs purely to grep them, and paying for a formatter
        // container each time would dominate its runtime for no benefit.
        if (Boolean.parseBoolean(String.valueOf(additionalProperties.get("skipFormatter")))) {
            return;
        }
        final String workDir = getOutputDir();
        final String script = String.join(" && ", commands);
        final List<String> dockerCmd =
                List.of(
                        "docker",
                        "run",
                        "--rm",
                        // One named volume holds every formatter's package cache (and
                        // the Ruby gems and the ktlint binary), so a run downloads
                        // nothing it already has. It lives on the container engine's
                        // own disk, which is far faster than the bind mount below.
                        "-v",
                        FORMATTER_CACHE_VOLUME + ":/cache",
                        "-e",
                        "COMPOSER_CACHE_DIR=/cache/composer",
                        "-e",
                        "npm_config_cache=/cache/npm",
                        "-e",
                        "PUB_CACHE=/cache/pub",
                        "-e",
                        "GOMODCACHE=/cache/go-mod",
                        "-e",
                        "NUGET_PACKAGES=/cache/nuget",
                        "-e",
                        "DOTNET_CLI_HOME=/cache/dotnet",
                        "-v",
                        workDir + ":/app",
                        "-w",
                        "/app",
                        dockerImage,
                        "sh",
                        "-c",
                        script);
        DockerFormatter.run(dockerImage, workDir, dockerCmd);
    }
}

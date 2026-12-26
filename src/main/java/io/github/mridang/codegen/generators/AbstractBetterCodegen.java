package io.github.mridang.codegen.generators;

import io.github.mridang.codegen.generators.files.GenerationPool;
import io.github.mridang.codegen.generators.model.DecidedProperty;
import io.github.mridang.codegen.generators.operation.ArgumentSyntax;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.operation.CodeSamples;
import io.github.mridang.codegen.generators.operation.LifecycleNotes;
import io.github.mridang.codegen.generators.operation.ReferencePage;
import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import io.github.mridang.codegen.generators.operation.QueryStringEncoding;
import io.github.mridang.codegen.generators.auth.SecurityRequirements;
import io.github.mridang.codegen.generators.auth.SecuritySchemeSpecs;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import java.util.EnumMap;
import io.github.mridang.codegen.generators.files.FileCondition;
import io.github.mridang.codegen.generators.files.FilePlan;
import com.google.common.base.Splitter;
import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedErrors;
import io.github.mridang.codegen.generators.operation.ErrorMessages;
import io.github.mridang.codegen.generators.operation.ErrorResponses;
import io.github.mridang.codegen.generators.files.LineLengthDirectives;
import io.github.mridang.codegen.generators.files.GenerationThreads;
import io.github.mridang.codegen.generators.files.LineLengthGuard;
import io.github.mridang.codegen.generators.files.LinguistPatterns;
import io.github.mridang.codegen.generators.files.PackageOptions;
import io.github.mridang.codegen.generators.files.ProjectMetadata;
import io.github.mridang.codegen.generators.files.RequestControls;
import io.github.mridang.codegen.generators.model.EnumKinds;
import io.github.mridang.codegen.generators.model.EnumMembers;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.operation.ExposedExtensions;
import io.github.mridang.codegen.generators.operation.OperationMetadata;
import io.github.mridang.codegen.generators.model.SpecProse;
import io.github.mridang.codegen.generators.model.SchemaDefaults;
import io.github.mridang.codegen.generators.model.EnumPropertyDefaults;
import io.github.mridang.codegen.generators.model.SpelledDefaults;
import io.github.mridang.codegen.generators.model.CodeNames;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.DiscriminatorWiring;
import io.github.mridang.codegen.generators.model.RecursionIndirection;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.servers.ServerVariable;
import io.swagger.v3.oas.models.tags.Tag;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.net.URI;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.EnumSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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
import org.openapitools.codegen.PropertyCache;
import org.openapitools.codegen.model.EnumVarMap;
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
import org.openapitools.codegen.utils.URLPathUtils;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.github.mridang.codegen.SpecDocuments;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ImportPlanner;
import io.github.mridang.codegen.generators.model.DecidedTuple;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.files.DecidedViews;
import io.github.mridang.codegen.generators.files.BlankLines;
import io.github.mridang.codegen.generators.files.PendingFiles;
import io.github.mridang.codegen.generators.files.SharedData;
import io.github.mridang.codegen.generators.files.DecodePathSyntax;
import io.github.mridang.codegen.generators.files.CallLogFields;
import io.github.mridang.codegen.generators.files.IdempotencyRules;
import io.github.mridang.codegen.generators.files.TransportDefaults;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedOperation;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import io.github.mridang.codegen.generators.operation.ExampleOperations;
import io.github.mridang.codegen.generators.operation.FormFieldEncoding;
import io.github.mridang.codegen.generators.operation.PaginationDetector;
import io.github.mridang.codegen.generators.operation.OperationTypes;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.OperationExamples;
import io.github.mridang.codegen.generators.operation.ServerPlacement;
import io.github.mridang.codegen.generators.operation.SuccessResponses;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseMediaVariants;
import io.github.mridang.codegen.generators.operation.MixedStreamResponses;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.operation.SharedOperationGenerator;
import io.github.mridang.codegen.generators.model.PipelineInput;
import io.github.mridang.codegen.generators.model.Regexes;
import io.github.mridang.codegen.generators.model.PropertyNames;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeRef;
import io.github.mridang.codegen.generators.model.TypeNode;
import io.github.mridang.codegen.rules.KeepTitledSchemasApartRule;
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
 * {@link #getFormatterDockerImage}, {@link #getFormatterCommands})
 * and optionally overriding hook methods with defaults
 * (the descriptor's file and parameter casing,
 * {@link #getUniqueItemsSetType}, {@link #getArrayContainerPattern},
 * and others). Subclasses may also override
 * {@link #formatArrayType}, {@link #formatMapType},
 * {@link #getMapKeyType}, {@link #getMapDefaultValueType},
 * and {@link #isNumericEnumDatatype}.
 */
public abstract class AbstractBetterCodegen extends DefaultCodegen {

    /** Printable ASCII that needs no escaping in any language. */
    private static final Pattern SSE_TERMINATOR = Pattern.compile("[ -~&&[^\"'\\\\{}$#]]*");

    /** What a byte array prints when it is written as a text. */
    private static final Pattern BYTE_ARRAY_TEXT = Pattern.compile("\\[B@[0-9a-fA-F]+");

    private static final Logger LOGGER = LoggerFactory.getLogger(AbstractBetterCodegen.class);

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
        final Literal.Kind kind = recorded instanceof String string
                ? literalKind(EnumValueKind.valueOf(string), source.isLong)
                : source.isInteger || source.isLong ? Literal.Kind.INT64 : Literal.Kind.STRING;
        return descriptor.enumClause(kind);
    }

    static {
        // The parser refuses a document over 3 MB otherwise, before the generator reads it itself.
        SpecDocuments.raiseYamlCodePointLimit();
    }

    /** Default {@code errorPrefix}: the root error is OpenAPIException. */
    static final String DEFAULT_ERROR_PREFIX = "OpenAPI";

    private final Set<String> globalAuthOperationIds = BuildPosition.collected();

    /**
     * The method variants of an operation with several request media types (D261), keyed by the
     * plain variant that {@code fromOperation} returned, until {@code addOperationToGroup} adds them.
     */
    private final Map<CodegenOperation, List<MediaVariant>>
            pendingMediaVariants = BuildPosition.notedByIdentity();

    /** Each method variant (D261) mapped to the plain variant it belongs to, until its fields are copied. */
    private final java.util.IdentityHashMap<CodegenOperation, CodegenOperation>
            mediaVariantPlains = new java.util.IdentityHashMap<>();

    /** Each stream method of a mixed operation (D120) mapped to its buffered method. */
    private final java.util.IdentityHashMap<CodegenOperation, CodegenOperation>
            streamTwinPlains = new java.util.IdentityHashMap<>();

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
    private final Set<String> unevaluatedPropertiesFalseSchemas = BuildPosition.collected();

    /**
     * Names of models that are themselves enums. Populated by
     * {@link #fromModel(String, Schema)} (which runs for every model before any
     * post-processing) and consumed by {@link #isEnumModel(String)} to tell a property
     * whose {@code complexType} references a named enum from one that references a class.
     * A referenced enum has {@code prop.isEnum == false} but its {@code complexType} names
     * an enum model, so the plain {@code !prop.isEnum} check is insufficient.
     */
    private final Set<String> enumModelNames = BuildPosition.collected();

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
        additionalProperties = new SharedData(additionalProperties);
        PropertyCache.keepPerThread(this);
        typeMapping.clear();
        importMapping.clear();
        hideGenerationTimestamp = true;
        final ModelDescriptor descriptor = modelDescriptor();
        reservedWords = new HashSet<>(descriptor.reserved());
        applyTypeVocabulary(descriptor);

        PackageOptions.register(cliOptions);
        cliOptions.add(CliOption.newString("clientClassName",
                "Name of the generated API client class (default: Client).")
                .defaultValue("Client"));
        cliOptions.add(CliOption.newString("errorPrefix",
                "Prefix of the root error type every SDK error descends from. The "
                        + "suffix Exception is appended, so the default yields "
                        + "OpenAPIException (default: OpenAPI).")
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
        cliOptions.add(CliOption.newBoolean(CODE_SAMPLES,
                "Whether to write code-samples.overlay.yaml, an OpenAPI Overlay that adds the calls of "
                        + "REFERENCE.md to the document as x-codeSamples, for the tools that show them "
                        + "beside an operation (default: false).")
                .defaultValue("false"));
        cliOptions.add(CliOption.newBoolean("generateExamples",
                "Whether to generate examples/quickstart, one complete program that "
                        + "builds a client, calls one operation and closes the client, "
                        + "built by the SDK's own Makefile target. A real client opts in "
                        + "when it is ready to keep the directory (default: false).")
                .defaultValue("false"));

        cliOptions.add(CliOption.newBoolean("threeStateOptional",
                "Whether an optional nullable property of a JSON PATCH request body keeps an absent key, "
                        + "an explicit null and a value apart, so a partial update can clear a field, and "
                        + "whether the optional properties of such a body are sent only when the caller sets "
                        + "them, without their schema default (default: false).")
                .defaultValue("false"));

        cliOptions.add(CliOption.newString("sseTerminator",
                "The data value that ends a server-sent event stream when it arrives and "
                        + "is not delivered, such as [DONE]. Printable ASCII without quotes, "
                        + "backslashes, braces, $ or # (default: none).")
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
     * The declaration of how this language's models look, read by the shared model generator. The
     * language takes its name casing, reserved words, reserved-word escape and shadowed built-ins from
     * it, and declares none of them in its own class. It is called from the constructor, so it
     * returns a constant and reads no instance state.
     *
     * @return the language's descriptor
     */
    protected abstract ModelDescriptor modelDescriptor();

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
        for (final Map.Entry<String, TypeNode.ScalarKind> key : ModelDescriptor.SCALAR_TYPE_KEYS.entrySet()) {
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

    /** A descriptor pattern as a {@link String#format} template, its hole the given argument. */
    private static String formatTemplate(final String pattern, final String argument) {
        return pattern.replace("%", "%%").replace("{0}", argument);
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
        return expandLayout(pattern).replace("{package}", configuredPackage());
    }

    /**
     * Fills the placeholders of a model folder: {@link #expandModelLayout} without {@code {package}},
     * which in a descriptor's layout names the models package of the shared renderer.
     */
    private String expandLayout(final String pattern) {
        final String pkg = configuredPackage();
        return pattern.replace("{packagePath}", pkg.replace('.', '/'))
                .replace("{packageName}", pkg)
                .replace("{modulePath}", Objects.toString(additionalProperties.get("modulePath"), ""))
                .replace("{modelPackage}", modelPackage)
                .replace("{apiPackagePath}", apiPackage.replace('.', '/'))
                .replace("{apiPackage}", apiPackage)
                .replace("{sourceFolder}", getSourceFolder())
                .replace("{modelSubPath}", CodeNames.subPath(modelPackage, rootPackage()))
                .replace("{apiSubPath}", CodeNames.subPath(apiPackage, rootPackage()));
    }

    /** The package the model and API packages sit under, empty when the language has none. */
    protected String rootPackage() {
        return Objects.toString(additionalProperties.get("invokerPackage"), "");
    }

    /** The configured {@code packageName}, or the descriptor's default package when none is set. */
    private String configuredPackage() {
        final Object configured = additionalProperties.get("packageName");
        final ModelDescriptor descriptor = modelDescriptor();
        return configured != null ? String.valueOf(configured)
                : descriptor.packageDefault();
    }

    /**
     * Returns the naming convention for variable and property
     * names in this language (e.g. CAMEL_CASE for Java,
     * SNAKE_CASE for Python). A language with a model descriptor
     * takes its field casing.
     */
    protected NamingConvention getVarCasing() {
        return modelDescriptor().casing(ModelDescriptor.CasingKind.FIELD);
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
     * Returns the set container type prefix for unique-item
     * arrays (e.g. {@code "LinkedHashSet<"} for Java, "set[" for
     * Python), or null if the language does not support set
     * types.
     */
    @Nullable protected String getUniqueItemsSetType() {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor.uniqueItemsField() != null) {
            return descriptor.uniqueItemsField().replace("{0}", "$1");
        }
        if (descriptor.setPattern() == null) {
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
     * Returns the quote character used in generated string
     * literals for this language (either single or double
     * quote). Defaults to double-quote; languages that use
     * single-quote (Python, Dart, PHP, Node, Ruby) override.
     */
    protected char getQuoteChar() {
        final ModelDescriptor descriptor = modelDescriptor();
        final String literal = descriptor.literal(Literal.Kind.STRING);
        // The quote is the character that opens the descriptor's string literal pattern.
        if (literal == null) {
            return '"';
        }
        final int hole = literal.indexOf("{0}");
        return hole < 1 ? '"' : literal.charAt(hole - 1);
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

    /** @deprecated Use {@link PackageOptions#REPOSITORY_URL}. */
    @Deprecated
    protected static final String OPTION_REPOSITORY_URL = PackageOptions.REPOSITORY_URL;

    /** @deprecated Use {@link PackageOptions#HOMEPAGE_URL}. */
    @Deprecated
    protected static final String OPTION_HOMEPAGE_URL = PackageOptions.HOMEPAGE_URL;

    /** @deprecated Use {@link PackageOptions#AUTHORS}. */
    @Deprecated
    protected static final String OPTION_AUTHORS = PackageOptions.AUTHORS;

    /** @deprecated Use {@link PackageOptions#DOCUMENTATION_URL}. */
    @Deprecated
    protected static final String OPTION_DOCUMENTATION_URL = PackageOptions.DOCUMENTATION_URL;

    /** @deprecated Use {@link PackageOptions#ISSUE_TRACKER_URL}. */
    @Deprecated
    protected static final String OPTION_ISSUE_TRACKER_URL = PackageOptions.ISSUE_TRACKER_URL;

    /**
     * Reads the package metadata options into the context the manifest and the README print: the
     * authors as {@code authorsList} and {@code hasAuthors}, and {@code hasProjectUrls}.
     *
     * @param escapeAuthors whether an author name is written inside a double-quoted manifest string,
     *     so a backslash and a double quote are escaped
     */
    protected final void putPackageMetadata(final boolean escapeAuthors) {
        final List<Map<String, String>> authorsList = new ArrayList<>();
        for (final String name : PackageOptions.authorNames(additionalProperties)) {
            authorsList.add(Map.of("name", escapeAuthors ? jsonStringBody(name) : name));
        }
        additionalProperties.put("authorsList", authorsList);
        additionalProperties.put("hasAuthors", !authorsList.isEmpty());
        additionalProperties.put("hasProjectUrls",
                PackageOptions.URLS.stream().anyMatch(additionalProperties::containsKey));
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

    /** The project-level values read from the document, written into this generator's properties. */
    private ProjectMetadata projectMetadata() {
        return new ProjectMetadata(additionalProperties, getInputSpec(), LOGGER);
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
        additionalProperties.put("secretTypeName", SensitiveValues.TYPE_NAME);
        additionalProperties.put("secretAccessor", SensitiveValues.accessorFor(modelDescriptor().language()));
        additionalProperties.put("secretPlaceholder", SensitiveValues.PLACEHOLDER);
        additionalProperties.put("sensitiveHeaderNames", SensitiveValues.headerNameRows());
        additionalProperties.put("sensitiveHeaderWords", SensitiveValues.headerWordRows());
        additionalProperties.putAll(ErrorMessages.templateValues());
        additionalProperties.put("fileMediaTypes", FileMediaTypes.rows());
        additionalProperties.put(UndocumentedRequests.KEY, UndocumentedRequests.templateValues());
        dropNameCaches();
        operationTypeNames = Set.of();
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
        filePlan.clear();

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
        additionalProperties.put(TransportDefaults.KEY, new TransportDefaults());
        additionalProperties.put(IdempotencyRules.KEY, new IdempotencyRules());
        additionalProperties.put(RequestControls.KEY, new RequestControls());
        additionalProperties.put(CallLogFields.KEY, new CallLogFields());
        additionalProperties.put(DecodePathSyntax.KEY, new DecodePathSyntax());
        additionalProperties.put("hasUnitTests", emitUnitTests());
        additionalProperties.put("emitUnitTests", emitUnitTests());
        additionalProperties.put("hasOpenTelemetryAdapter", hasOpenTelemetryAdapter());

        if (additionalProperties.containsKey("generateExamples")) {
            generateExamples =
                    Boolean.parseBoolean(additionalProperties.get("generateExamples").toString());
        }
        additionalProperties.put("generateExamples", generateExamples);

        threeStateOptional = additionalProperties.containsKey("threeStateOptional")
                && Boolean.parseBoolean(additionalProperties.get("threeStateOptional").toString());
        additionalProperties.put("threeStateOptional", threeStateOptional);
        additionalProperties.put("threeStateSections", OptionalBlock.when(threeStateOptional));
        additionalProperties.put("twoStateSections", OptionalBlock.when(!threeStateOptional));
        additionalProperties.put("threeStateType", ModelDescriptor.THREE_STATE_TYPE);

        final Object terminator = additionalProperties.get("sseTerminator");
        final String sseTerminator = terminator == null ? "" : terminator.toString();
        if (!SSE_TERMINATOR.matcher(sseTerminator).matches()) {
            throw new IllegalArgumentException("sseTerminator must be printable ASCII without"
                    + " quotes, backslashes, braces, $ or #: " + sseTerminator);
        }
        additionalProperties.put("sseTerminator", sseTerminator);
        additionalProperties.put("hasSseTerminator", !sseTerminator.isEmpty());
        paginationDetector = PaginationDetector.fromOptions(
                additionalProperties.get("pagination"), additionalProperties.get("paginationOverrides"));
        additionalProperties.put("pagination", paginationDetector.mode());

        getPropertyOrDefault("clientClassName", "Client");

        /* The root error type is named from this prefix plus the suffix
           Exception (OpenAPIException), so no one client's name
           is baked into every SDK. File names and snake/kebab identifiers need
           the other casings; derive them once here so all twelve agree. The
           snake form splits an acronym off the word before it: OpenAPI ->
           open_api, Zitadel -> zitadel. */
        final String errorPrefix = CodeNames.errorPrefix(
                getPropertyOrDefault("errorPrefix", DEFAULT_ERROR_PREFIX), DEFAULT_ERROR_PREFIX);
        additionalProperties.put("errorPrefix", errorPrefix);
        additionalProperties.put("errorPrefixSnake", NamingConvention.SNAKE_CASE.apply(errorPrefix));
        additionalProperties.put("errorPrefixKebab", NamingConvention.KEBAB_CASE.apply(errorPrefix));
        // The whole class name of the root error, so no template glues the prefix and the suffix itself.
        additionalProperties.put("rootErrorClassName", rootErrorName(errorSuffix()));
        additionalProperties.put(
                "clientInterfaceName", interfaceName(String.valueOf(additionalProperties.get("clientClassName"))));

        /* Every package manifest used to declare MIT as a literal, whatever the
           package was actually licensed under — Zitadel's Ruby SDK shipped a
           gemspec saying MIT alongside an Apache-2.0 LICENSE file. The value is
           an SPDX identifier, and licenseUrl is derived from it for the manifests
           that want a link rather than an identifier. */
        PackageOptions.read(additionalProperties);
        licenseIdExplicit = additionalProperties.get("licenseId") != null;
        licenseUrlExplicit = additionalProperties.get("licenseUrl") != null;
        final String licenseId = getPropertyOrDefault("licenseId", "MIT");
        if (licenseIdExplicit) {
            getPropertyOrDefault("licenseUrl", "https://opensource.org/licenses/" + licenseId);
        }

        planFiles();
    }

    /**
     * The supporting files of this SDK. Rows are declared here and in {@link #processOpts()}, and
     * the plan decides which of them are written once the document has been read.
     */
    protected final FilePlan filePlan = new FilePlan();

    /** The supporting files declared so far, for tests of a language's layout. */
    public List<FilePlan.PlannedFile> plannedFiles(Set<FileCondition> facts) {
        return filePlan.files(facts);
    }

    /**
     * Declares the files every client of this language gets. Called at the end of the base
     * {@code processOpts()}, so a row can only use what is resolved by then; a file that depends
     * on an option or on the security schemes carries a {@link FileCondition}.
     */
    protected void planFiles() {
        // No files by default.
    }

    /**
     * The patterns {@code .gitattributes} marks as generated: everything in the API folder and everything
     * in the model folder. A language whose layout puts such files elsewhere too overrides this.
     *
     * @return the patterns, relative to the root of the SDK
     */
    protected List<String> generatedFilePatterns() {
        return List.of(
                LinguistPatterns.everythingIn(outputFolder, apiFileFolder()),
                LinguistPatterns.everythingIn(outputFolder, modelFileFolder()));
    }

    /** Registers the planned files, now that the options and the security schemes are known. */
    private void registerPlannedFiles() {
        additionalProperties.put("generatedFilePatterns", generatedFilePatterns());
        planAuthFiles();
        if (writesCodeSamples()) {
            filePlan.add("code_samples.mustache", "", "code-samples.overlay.yaml");
        }
        final EnumSet<FileCondition> facts = EnumSet.noneOf(FileCondition.class);
        final Map<FileCondition, Boolean> known = new EnumMap<>(FileCondition.class);
        known.put(FileCondition.TESTS, generateTests);
        known.put(FileCondition.UNIT_TESTS, emitUnitTests());
        known.put(FileCondition.EXAMPLES, generateExamples);
        known.put(FileCondition.THREE_STATE, threeStateOptional);
        known.put(FileCondition.BASIC, hasBasicAuth);
        known.put(FileCondition.BEARER, hasBearerAuth);
        known.put(FileCondition.API_KEY, hasApiKeyAuth);
        known.put(FileCondition.DIGEST, hasDigestAuth);
        known.put(FileCondition.CLIENT_CREDENTIALS, hasOAuth2ClientCredentials);
        known.put(FileCondition.PASSWORD, hasOAuth2Password);
        known.put(FileCondition.AUTHORIZATION_CODE, hasOAuth2AuthorizationCode);
        known.put(FileCondition.IMPLICIT, hasOAuth2Implicit);
        known.put(FileCondition.DEVICE_AUTHORIZATION, hasOAuth2DeviceAuthorization);
        known.put(FileCondition.OPENID_CONNECT, hasOpenIdConnect);
        known.put(
                FileCondition.SCHEME_ENV_VARS,
                Boolean.TRUE.equals(additionalProperties.get("hasSecuritySchemeEnvVars")));
        known.forEach((fact, holds) -> {
            if (holds) {
                facts.add(fact);
            }
        });
        for (final FilePlan.PlannedFile file : filePlan.files(facts)) {
            supportingFiles.add(new SupportingFile(file.template(), file.folder(), file.name()));
        }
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

    /** Gives the round-trip description that is made on the pool for the models it is made of, null for others. */
    @Nullable
    private Function<List<ModelMap>, Map<String, Object>> startedRoundTrips;

    /**
     * Describes the finished models for the round-trip test on the pool, while the operations are decided. The
     * stage of the operations changes neither the component schemas nor what a model is.
     *
     * @param models the finished models, which are handed to the supporting files later
     */
    public final void startRoundTrips(final List<ModelMap> models) {
        final OpenAPI document = openAPI;
        final Supplier<Map<String, Object>> started =
                GenerationPool.shared().start(() -> RoundTripSchemas.describe(document, models));
        startedRoundTrips = asked -> asked == models ? started.get() : null;
    }

    /** The description that was started for these models, or one made now for any other list. */
    final Map<String, Object> roundTrips(final List<ModelMap> models) {
        final Function<List<ModelMap>, Map<String, Object>> started = startedRoundTrips;
        startedRoundTrips = null;
        final Map<String, Object> made = started == null ? null : started.apply(models);
        return made == null ? RoundTripSchemas.describe(openAPI, models) : made;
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
        if (decidedErrors != null) {
            writeErrorSchemaFiles(decidedErrors.schemas());
        }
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
            objs.putAll(roundTrips((List<ModelMap>) models));
            decideRoundTripRows(objs);
        }
        for (final String[] kind : new String[][] {{"streamsBinary", "binaryStream"}, {"streamsSse", "sseStream"},
                {"streamsJsonLines", "jsonLinesStream"}, {"hasPagesMethod", "paged"}}) {
            final CodegenOperation found = ExampleOperations.put(objs, kind[0], kind[1]);
            if (found != null) {
                describeExampleOperation(objs, kind[1], found);
            }
        }
        objs.put("hasExampleOperation", example != null);
        if (example != null) {
            objs.put("exampleOperation", example);
            objs.put("exampleOperationApi", exampleApi);
            objs.put("exampleOperationGroup", exampleGroup);
        }
        if (apiInfo instanceof Map && ((Map<String, Object>) apiInfo).get("apis") instanceof List<?> apis) {
            final List<Map<String, Object>> groups = new ReferencePage(openAPI, referenceSyntax(),
                    exampleDefaults::exampleLiteral).groups(apis);
            objs.put("referenceGroups", groups);
            if (writesCodeSamples()) {
                final String title = openAPI == null || openAPI.getInfo() == null
                        ? "" : Objects.toString(openAPI.getInfo().getTitle(), "");
                objs.put("codeSamplesTitle", CodeSamples.quoted("Code samples: " + title));
                objs.put("codeSamples", CodeSamples.of(groups, row -> renderOptionsTemplate("reference_call.mustache", row)));
            }
        }
        objs.put("basePathLiteral", stringLiteralBody(rawBasePath(objs)));
        ProjectMetadata.putTexts(objs, openAPI == null || openAPI.getInfo() == null ? null : openAPI.getInfo().getTitle(),
                this::stringLiteralBody, AbstractBetterCodegen::jsonStringBody);
        objs.put("decided", clientView(objs));
        return super.postProcessSupportingFileData(objs);
    }

    /**
     * The default base URL as the document has it. The generator core stores an absolute URL already
     * escaped by {@code escapeText}, so it is read from the document again and not escaped twice.
     */
    private String rawBasePath(Map<String, Object> objs) {
        final String stored = Objects.toString(objs.get("basePath"), "");
        if (openAPI == null || openAPI.getServers() == null || URLPathUtils.isRelativeUrl(openAPI.getServers())) {
            return stored;
        }
        final String host = URLPathUtils.getHost(openAPI, serverVariableOverrides());
        return host.endsWith("/") ? host.substring(0, host.length() - 1) : host;
    }

    /**
     * Adds what the language needs to print a call of a stream or paged example operation, beyond the
     * operation itself.
     *
     * @param objs the supporting file data
     * @param name the stem of the example's keys, such as {@code sseStream}
     * @param op the example operation
     */
    protected void describeExampleOperation(Map<String, Object> objs, String name, CodegenOperation op) {
    }

    private static boolean needsNoInput(final CodegenOperation op) {
        final boolean security = op.authMethods != null && !op.authMethods.isEmpty();
        final boolean required = op.requiredParams != null && !op.requiredParams.isEmpty();
        return !security && !required && op.bodyParam == null && !op.isDeprecated && !hasStreamMethod(op);
    }

    /** Whether the operation has a stream method, so the buffered call a quickstart makes does not apply to it. */
    @SuppressWarnings("unchecked")
    private static boolean hasStreamMethod(final CodegenOperation op) {
        final Object decorators = op.vendorExtensions.get(OP_DECORATOR_NS);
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
     * Takes the document and makes its component schemas a counting map, so that the shared model cache is checked with one
     * comparison; see {@link VersionedSchemas}.
     */
    @Override
    public void setOpenAPI(OpenAPI openAPI) {
        VersionedSchemas.install(openAPI);
        super.setOpenAPI(openAPI);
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
        VersionedSchemas.install(openAPI);
        super.processOpenAPI(openAPI);
        generating = true;
        generateModelsNamedLikeTypeKeys(openAPI);
        projectMetadata().resolveServers(openAPI);
        // Before any normalisation rule synthesises a oneOf: the warning is about
        // the spec as written, not about the unions the generator adds itself.
        warnAmbiguousOneOfs(openAPI);
        additionalProperties.put(
                "appNameBase",
                appNameBase(openAPI.getInfo() == null ? null : openAPI.getInfo().getTitle()));
        projectMetadata().putInfo(openAPI.getInfo());
        responseSummaries = RawSpecReader.responseSummaries(getInputSpec());
        discriminatorDefaults = RawSpecReader.discriminatorDefaults(getInputSpec(), openAPI);
        // The pipeline input holds these by value and is built on first use, which a rule that ran
        // before this point may already have been.
        pipelineInput = null;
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
        projectMetadata().putLicense(openAPI.getInfo() == null ? null : openAPI.getInfo().getLicense(),
                licenseIdExplicit, licenseUrlExplicit);
        // $id references: the reader inlined a copy of each referenced component, so the named
        // component is restored at each location the document as written references it.
        RawSpecReader.restoreSchemaIdReferences(openAPI, getInputSpec());
        io.github.mridang.codegen.SpecPreChecks.run(openAPI, LOGGER);
        io.github.mridang.codegen.SpecPreChecks.clear(openAPI);
        new InlinePathItemReferencesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // An operation parameter overrides a path-level parameter with the same name and place, also a $ref.
        new io.github.mridang.codegen.rules.OverridePathParametersRule(
                        RawSpecReader.declaredOperations(getInputSpec()))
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
        // #412: items without a type do not make a referenced component an array.
        new io.github.mridang.codegen.rules.UntypedArrayItemsRule(RawSpecReader.itemsOnlyComponents(getInputSpec()))
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // The parser reads `additionalProperties: false` as a boolean schema; the rules below and
        // every generator test for a closed model need it as Boolean.FALSE.
        new io.github.mridang.codegen.rules.NormalizeBooleanAdditionalPropertiesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new io.github.mridang.codegen.rules.NormalizePatternPropertiesRule()
                .apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new NormalizeConstRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new IgnoreReservedHeadersRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        new NormalizeIntegerWidthRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        // D188: the normalisers have typed every tuple before the stock rewrite and the inliner have
        // named the inline ones. A normaliser class of the caller's own drops prefixItems instead, so
        // a tuple component it lost is taken back from the document as written, then the rule runs.
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            RawSpecReader.restoreTupleComponents(openAPI.getComponents().getSchemas(), getInputSpec());
            // A tuple declared inline in a component's property becomes a named component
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
        nameUnnamedOperations(openAPI);
        // F1062 — an operation with several distinct 2xx schemas gets a synthesised
        // oneOf result union plus a status-to-variant mapping (see
        // MultipleSuccessResponsesRule); single-schema operations are untouched.
        new MultipleSuccessResponsesRule().apply(openAPI, java.util.Collections.emptyMap(), LOGGER);
        detectSecuritySchemes(openAPI);
        final List<Map<String, Object>> sharedClientSchemes = securityRequirements.schemeCredentials(openAPI);
        additionalProperties.put("decided", clientView(additionalProperties));
        additionalProperties.put("docText", docText());
        additionalProperties.put("clientSchemes", sharedClientSchemes);
        additionalProperties.put("hasClientSchemes", !sharedClientSchemes.isEmpty());
        final List<Map<String, Object>> sharedSchemeDescriptions = securityRequirements.schemeDescriptions(openAPI);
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
            entry.put("nameLiteral", stringLiteralBody(name));
            entry.put("nameLowerLiteral", stringLiteralBody(lowered));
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
        registerPlannedFiles();
        generatePerSchemeAuthenticators(openAPI);
        processServers(openAPI);
        putShadowableBuiltinTypes(openAPI);
        if (generateTests) {
            writeTestFixtures();
        }
        if (whenProcessed != null) {
            whenProcessed.run();
        }
    }

    @Nullable
    private Runnable whenModelsDecided;

    /**
     * Sets what runs once the shared models are final, before the models of the templates are decorated.
     *
     * @param action the action of the generator that runs this language
     */
    public final void whenModelsDecided(final Runnable action) {
        whenModelsDecided = action;
    }

    @Nullable
    private Runnable whenProcessed;

    /**
     * Sets what runs once the document is processed.
     *
     * @param action the action of the generator that runs this language
     */
    public final void whenProcessed(final Runnable action) {
        whenProcessed = action;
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
        additionalProperties.put("knownServerNamesLiteral", "");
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
            serverMap.put("serverUrlLiteral", stringLiteralBody(Optional.ofNullable(server.getUrl()).orElse("")));
            serverMap.put("serverDescription", server.getDescription());
            serverMap.put("serverDescriptionDoc",
                    server.getDescription() == null ? null : docProseText(server.getDescription()));
            serverMap.put("serverDescriptionBlock",
                    server.getDescription() == null ? null : docBlockText(server.getDescription()));
            serverMap.put("serverUrlDoc", docProseText(Optional.ofNullable(server.getUrl()).orElse("")));
            // OpenAPI 3.2 Server `name` (D153), carried by the 3.2 loader because the model has
            // no field for it; null for a server without one and for every 3.0 or 3.1 document.
            final Object name = server.getExtensions() == null
                    ? null
                    : server.getExtensions().get(OpenApi32ParserExtension.SERVER_NAME);
            serverMap.put("serverName",
                    name instanceof String string && !string.isBlank() ? name : null);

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
                    varMap.put("varNameLiteral", stringLiteralBody(varEntry.getKey()));
                    varMap.put("varDefault", sv.getDefault());
                    varMap.put("varDefaultLiteral", stringLiteralBody(sv.getDefault()));
                    varMap.put("varDescription", sv.getDescription());
                    Optional.ofNullable(sv.getEnum())
                            .filter(e -> !e.isEmpty())
                            .ifPresentOrElse(
                                    enumValues -> {
                                        varMap.put("hasEnumValues", true);
                                        varMap.put("varEnumValues", enumValues);
                                        varMap.put("varEnumValuesLiteral", serverEnumValuesLiteral(enumValues));
                                    },
                                    () -> {
                                        varMap.put("hasEnumValues", false);
                                        varMap.put("varEnumValuesLiteral", serverEnumValuesLiteral(List.of()));
                                    });
                    varList.add(varMap);
                }
                DecidedClient.decideRows(additionalProperties, varList);
                serverMap.put("serverVariables", varList);
            }
            serverMap.put("decided", DecidedClient.row(additionalProperties, serverMap));
            serverList.add(serverMap);
        }
        final boolean anyServerHasVariables =
                serverList.stream().anyMatch(s -> Boolean.TRUE.equals(s.get("hasVariables")));
        additionalProperties.put("hasAnyServerVariables", anyServerHasVariables);
        // The names a failed lookup lists, inside a double-quoted literal of the language.
        additionalProperties.put("knownServerNamesLiteral", stringLiteralBody(
                serverList.stream().map(s -> s.get("serverName")).filter(Objects::nonNull)
                        .map(String::valueOf).collect(Collectors.joining(", ")), '"'));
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
                    && securitySchemeSpecs.all(entry.getKey(), scheme).stream()
                            .anyMatch(spec -> spec.kind() == SchemeKind.DEVICE_AUTHORIZATION)) {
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

    /** Environment variable of every credential field of every scheme (F862). */
    private List<Map<String, Object>> schemeEnvVars = new ArrayList<>();

    /**
     * Computes once, for all twelve languages, the environment variable each credential field of
     * each security scheme may default from, and exposes it as the {@code securitySchemeEnvVars}
     * additional property (scheme id, field, upper snake field and variable name) with
     * {@code envVarPrefix} and {@code hasSecuritySchemeEnvVars}. The prefix is the
     * {@code envVarPrefix} option, else the API title without a trailing SDK (the same in every
     * language, unlike a package name), else {@code API}. {@code envBaseUrlVariable} and
     * {@code envTokenVariable} name the host and token variables every quickstart and README reads,
     * and {@link EnvVarNames#CREDENTIAL_KEYS} the variables of an authenticator without a scheme.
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
        EnvVarNames.CREDENTIAL_KEYS.forEach((key, field) ->
                additionalProperties.put(key, EnvVarNames.variable(prefix, field)));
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
        m.put("oauth2_token", "OAuth2Token");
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
    // planAuthFiles — base implementation (non-abstract)
    // =========================================================================

    /*
     * Registers the language-specific auth supporting files (base class,
     * HTTP-aware interface, and the concrete authenticator classes enabled by
     * the security-scheme flags set in #detectSecuritySchemes).
     *
     * Subclasses that need additional files (e.g. test OAuth helpers, Rust
     * mod.rs) should call super.planAuthFiles() and then
     * add their extras. Subclasses that have no additional files (Ruby, Go,
     * Kotlin, Swift, Dart, Elixir) can skip the override entirely.
     */
    /**
     * Declares the authenticator test files of the golden suite. Called from
     * {@link #planAuthFiles()}; a language without such files declares none.
     */
    protected void planOAuthTestFiles() {
        // No authenticator tests by default.
    }

    /** Declares the files that depend on the security schemes: the runtime classes and their tests. */
    protected void planAuthFiles() {
        if (emitsBaseAuthenticator()) {
            filePlan.add(
                    "auth/base_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("base_authenticator"));
        }
        filePlan.add(
                "auth/http_aware_authenticator.mustache",
                getAuthDir(),
                toAuthFilename(httpAwareAuthenticatorStem()));
        filePlan.when(FileCondition.BASIC, () -> {
            filePlan.add(
                    "auth/basic_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("basic_authenticator"));
        });
        // The client facade's withToken factory builds a BearerAuthenticator whatever
        // schemes the spec declares, so the class is always generated.
        filePlan.add(
                "auth/bearer_authenticator.mustache",
                getAuthDir(),
                toAuthFilename("bearer_authenticator"));
        filePlan.when(FileCondition.DIGEST, () -> {
            filePlan.add(
                    "auth/digest_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("digest_authenticator"));
        });
        filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                    "auth/api_key_location.mustache",
                    getAuthDir(),
                    toAuthFilename("api_key_location"));
            filePlan.add(
                    "auth/api_key_authenticator.mustache",
                    getAuthDir(),
                    toAuthFilename("api_key_authenticator"));
        });
        filePlan.when(FileCondition.ANY_OAUTH_OR_OPENID, () -> {
            filePlan.add(
                    "auth/oauth/oauth2_token_manager.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_token_manager"));
            filePlan.add(
                    "auth/oauth/oauth2_token.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_token"));
        });
        filePlan.when(FileCondition.CLIENT_AUTHENTICATED_FLOW, () -> {
            filePlan.add(
                    "auth/oauth/client_auth_method.mustache",
                    getOAuthDir(),
                    toAuthFilename("client_auth_method"));
        });
        filePlan.when(FileCondition.CLIENT_CREDENTIALS, () -> {
            filePlan.add(
                    "auth/oauth/oauth2_client_credentials_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_client_credentials_authenticator"));
        });
        filePlan.when(FileCondition.PASSWORD, () -> {
            filePlan.add(
                    "auth/oauth/oauth2_password_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_password_authenticator"));
        });
        filePlan.when(FileCondition.AUTHORIZATION_CODE, () -> {
            filePlan.add(
                    "auth/oauth/oauth2_auth_code_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_authorization_code_authenticator"));
        });
        filePlan.when(FileCondition.IMPLICIT, () -> {
            filePlan.add(
                    "auth/oauth/oauth2_implicit_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_implicit_authenticator"));
        });
        filePlan.when(FileCondition.DEVICE_AUTHORIZATION, () -> {
            filePlan.add(
                    "auth/oauth/oauth2_device_authorization_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("oauth2_device_authorization_authenticator"));
        });
        filePlan.when(FileCondition.OPENID_CONNECT, () -> {
            filePlan.add(
                    "auth/oauth/openid_connect_authenticator.mustache",
                    getOAuthDir(),
                    toAuthFilename("openid_connect_authenticator"));
        });

        planOAuthTestFiles();
    }

    // =========================================================================
    // SchemeAuthSpec — language-agnostic descriptor for a single security scheme
    // =========================================================================



    /**
     * Logs one warning per ambiguous oneOf of the spec as loaded. Runs once per
     * generation, before the normalisation rules, and never changes the order of
     * the variants (declaration order is the decode order, D64).
     */
    private void warnAmbiguousOneOfs(final OpenAPI openAPI) {
        for (final String message : io.github.mridang.codegen.generators.model.AmbiguousUnions.messages(openAPI)) {
            LOGGER.warn("{}", message);
        }
    }

    private final SecuritySchemeSpecs securitySchemeSpecs =
            new SecuritySchemeSpecs(name -> rawSecuritySchemes().get(name));

    private final SecurityRequirements securityRequirements = new SecurityRequirements(securitySchemeSpecs);

    /** The scheme's primary authenticator, or null when no authenticator is generated for it. */
    @Nullable
    protected SchemeAuthSpec buildSchemeAuthSpec(String schemeName, SecurityScheme scheme) {
        return securitySchemeSpecs.primary(schemeName, scheme);
    }

    /** Every authenticator a security scheme gets, the primary one first. */
    protected List<SchemeAuthSpec> buildSchemeAuthSpecs(String schemeName, SecurityScheme scheme) {
        return securitySchemeSpecs.all(schemeName, scheme);
    }

    /** The once-per-language claims of {@link #claimFirstScheme}. */
    private final Set<String> schemeClaims = new HashSet<>();

    /**
     * Whether {@code spec} is the first scheme to take {@code claim}, for output that only one
     * scheme of a client carries (a test with a catalogue id, say). An additional OAuth2 flow of a
     * scheme (#91) never takes one: its scheme's primary authenticator already does.
     */
    protected boolean claimFirstScheme(String claim, SchemeAuthSpec spec) {
        return spec.isPrimary() && schemeClaims.add(claim);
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
            final String stem = spec.fileStem();
            // Record the module stem so a language with an explicit module
            // manifest (rust's auth/mod.rs) can declare this generated file.
            // Split by directory so each mod.rs declares only its own files.
            (spec.isOAuth() ? perSchemeOAuthModules : perSchemeAuthModules)
                    .add(Map.of("module", stem));
            schemePascalStems.put(stem, spec.schemeClass() + spec.oauthSuffix() + "Authenticator");
            final String filename = toAuthFilename(stem);
            final String filePath = Path.of(outputFolder, dir, filename).toString();
            writeCleanFile(filePath, code);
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
        if (!(this instanceof WithTypeSignatureSupport ts)) {
            return;
        }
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
        writeCleanFile(companionPath, renderOptionsTemplate(template, ctx));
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
        // Only an authenticator with a token manager can revoke, so the implicit flow gets none.
        final String revocationUrl = raw == null ? null : raw.revocationUrl();
        final boolean revokes = revocationUrl != null && spec.isOAuth() && spec.kind() != SchemeKind.IMPLICIT;
        ctx.put("hasRevocationUrl", revokes);
        if (revokes) {
            ctx.put("revocationUrl", revocationUrl);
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
     * Names the contract type of an API group class or of the client class, the type a fake
     * implements. Templates print it as {@code apiInterfaceName} and {@code clientInterfaceName}.
     *
     * @param className the name of the class that implements the contract
     * @return the name of the contract type, e.g. {@code PetApiInterface}
     */
    protected String interfaceName(String className) {
        return className + "Interface";
    }

    /** The name of the contract type of the client class, decided by {@link #processOpts()}. */
    protected final String clientInterfaceName() {
        return (String) Objects.requireNonNull(additionalProperties.get("clientInterfaceName"));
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
        return CodeNames.rootErrorName(String.valueOf(additionalProperties.get("errorPrefix")), suffix);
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
            final Set<String> words =
                    reader.lines()
                            .map(String::trim)
                            .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                            .map(line -> line.toLowerCase(Locale.ROOT))
                            .collect(Collectors.toCollection(HashSet::new));
            /* The set is kept in static constants of the language descriptors, so it is read-only. */
            return Collections.unmodifiableSet(words);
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
        return NamePipeline.escapeReserved(name, modelDescriptor());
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
        return codeNames().constructorParameterName(name);
    }

    /**
     * Names an inline enum after its property, without the escape that {@link #escapeReservedWord}
     * puts on a reserved-word property: the {@code _} prefix (the {@code object} property becomes
     * {@code _object}, and its enum is {@code ObjectEnum}, not {@code _objectEnum}), the {@code r#}
     * raw prefix, or the {@code _} suffix that Dart uses ({@code class_} gives {@code ClassEnum}).
     */
    @Override
    public String toEnumName(CodegenProperty property) {
        return codeNames().enumTypeName(
                property.baseName == null ? property.name : property.baseName, property.name, property.nameInPascalCase);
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
        if (descriptor.unformattedInteger() != null
                && descriptor.scalarText(TypeNode.ScalarKind.INT64).equals(type)
                && NormalizeIntegerWidthRule.isUnformattedInteger(schema)) {
            return descriptor.unformattedInteger();
        }
        return descriptor.declaresTypes()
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
        if (isDecimalNumber(schema)) {
            final TypeNode.ScalarKind declared = descriptor.formatScalar("number", "decimal");
            return descriptor.scalarText(declared != null ? declared : TypeNode.ScalarKind.DECIMAL);
        }
        if (descriptor.referencesNameTheModel() && schema != null && schema.get$ref() != null) {
            return toModelName(ModelUtils.getSimpleRef(schema.get$ref()));
        }
        final String type = super.getSchemaType(schema);
        if (schema != null && type != null) {
            final TypeNode.ScalarKind formatted = descriptor.formatScalar(type, schema.getFormat());
            if (formatted != null) {
                return descriptor.scalarText(formatted);
            }
        }
        if (schema != null && schema.get$ref() == null
                && "decimal".equals(schema.getFormat())
                && (descriptor.scalarText(TypeNode.ScalarKind.FLOAT64).equals(typeMapping.get(type))
                        || "number".equals(type)) && descriptor.declaresScalar(TypeNode.ScalarKind.DECIMAL)) {
            // A number written as a decimal is the exact decimal, the same as the string form (#157):
            // the base class types a number by its type key, not its format.
            return descriptor.scalarText(TypeNode.ScalarKind.DECIMAL);
        }
        if (schema != null && schema.get$ref() != null && type != null) {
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
            final String model = schema == null ? null : modelNamedLikeATypeKey(schema, type);
            return model != null ? model : typeMapping.get(type);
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
        if (descriptor.modelImport().isEmpty()) {
            return super.toModelImport(name);
        }
        return codeNames().modelImport(name, modelPackage(), () -> modelFileOfClass(name));
    }

    /**
     * A type name that is not a primitive names a model, so a language that declares types from
     * its descriptor writes it through the descriptor's model reference pattern.
     */
    @Override
    public String getTypeDeclaration(String name) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (descriptor.declaresTypes() && !languageSpecificPrimitives.contains(name)) {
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
        return Path.of(outputFolder, CodeNames.modelFolder(
                expandLayout(modelDescriptor().folderDir()), getSourceFolder(), modelPackage)).toString();
    }

    /**
     * Returns the output directory for API source files: the output root and the model
     * descriptor's {@link ModelDescriptor#apiDir()} with its placeholders filled.
     */
    @Override
    public String apiFileFolder() {
        return Path.of(outputFolder, expandLayout(modelDescriptor().apiDir())).toString();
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

    /** Whether the optional nullable properties of a JSON PATCH body hold three states (D460). */
    private boolean threeStateOptional;

    /** The schemas a JSON PATCH body carries when {@link #threeStateOptional} is set, otherwise none (D460). */
    private Set<String> partialSchemas = Set.of();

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
        return schemaDefaults.of(schema);
    }

    /** How a declared default is written; the decisions live in {@link SchemaDefaults}. */
    private final SchemaDefaults.Host defaultsHost = new SchemaDefaults.Host() {
        @Override
        public ModelDescriptor descriptor() {
            return modelDescriptor();
        }

        @Override
        @Nullable
        public OpenAPI openAPI() {
            return AbstractBetterCodegen.this.openAPI;
        }

        @Override
        public String toModelName(final String name) {
            return AbstractBetterCodegen.this.toModelName(name);
        }

        @Override
        public String toVarName(final String name) {
            return AbstractBetterCodegen.this.toVarName(name);
        }

        @Override
        public String getSchemaType(final Schema<?> schema) {
            return AbstractBetterCodegen.this.getSchemaType(schema);
        }

        @Override
        public String escapeText(final String text) {
            return AbstractBetterCodegen.this.escapeText(text);
        }

        @Override
        public String escapeStringDefault(final String text) {
            return AbstractBetterCodegen.this.escapeStringDefault(text);
        }

        @Override
        public String trueLiteral() {
            return getTrueLiteral();
        }

        @Override
        public String falseLiteral() {
            return getFalseLiteral();
        }

        @Override
        public String expandModelLayout(final String pattern) {
            return AbstractBetterCodegen.this.expandModelLayout(pattern);
        }

        @Override
        public String typeText(final Schema<?> schema) {
            return legacyTypeDeclaration(schema);
        }

        @Override
        public String modelPackage() {
            return modelPackage;
        }

        @Override
        public String moduleName() {
            return String.valueOf(additionalProperties.get("moduleName"));
        }

        @Override
        public String enumMemberName(final Schema<?> target, final String value) {
            return AbstractBetterCodegen.this.enumMemberName(target, value, "String");
        }

        @Override
        public String inlineEnumType(final CodegenProperty items, @Nullable final String ownerWire) {
            return AbstractBetterCodegen.this.inlineEnumType(items, ownerWire);
        }

        @Override
        @Nullable
        public String declaredInlineEnumMember(@Nullable final String ownerWire, final String wire) {
            return AbstractBetterCodegen.this.declaredInlineEnumMember(ownerWire, wire);
        }

        @Override
        @Nullable
        public String argumentName(final String property) {
            return modelArgumentName(property);
        }

        @Override
        public boolean isTypeAlias(final String unionType) {
            return isUnionTypeAlias(unionType);
        }

        @Override
        @Nullable
        public String ownedEnumType(final String modelType, final String property) {
            final String type = declaredInlineEnumType(modelType, property);
            return type == null || type.startsWith(modelType) ? type : modelType + "." + type;
        }

        @Override
        @Nullable
        public String ownedEnumMember(final String modelType, final String property, final String wire) {
            return AbstractBetterCodegen.this.declaredInlineEnumMember(modelType, property, wire);
        }
    };

    private final SchemaDefaults schemaDefaults = new SchemaDefaults(defaultsHost);

    /** How the value of an example is written: as a default, and also where a default would be left out. */
    private final SchemaDefaults exampleDefaults = SchemaDefaults.ofExamples(defaultsHost, referenceForms());

    private static final String CODE_SAMPLES = "codeSamples";

    /** Whether the option asks for the overlay that adds the calls of the reference page to the document. */
    private boolean writesCodeSamples() {
        return Boolean.parseBoolean(String.valueOf(additionalProperties.get(CODE_SAMPLES)));
    }

    /**
     * The default forms the language writes in a shorter way in an example, where the literal stands in a
     * caller's file: the text of a form in the model descriptor, and the text used instead of it.
     */
    protected Map<String, String> referenceForms() {
        return Map.of();
    }

    /**
     * The name a caller passes a property of a model by where it builds the model, or null when no
     * argument can have the name.
     *
     * @param property the property's name in the document
     * @return the name of the argument
     */
    @Nullable
    protected String modelArgumentName(String property) {
        return toVarName(property);
    }

    /**
     * Whether a union is an alias of its branches, so that a branch is a value of it as it is.
     *
     * @param unionType the name of the union
     * @return true for an alias
     */
    private boolean isUnionTypeAlias(String unionType) {
        final SharedModelGenerator.Result generated = sharedModels();
        final DecidedModel model = generated == null ? null : generated.modelsByTypeName().get(unionType);
        return model != null && model.aliasUnion();
    }

    /** Whether a name is a generated model, or an enum that a model declares beside itself. */
    protected final boolean isModelOrItsEnum(String name) {
        return generatedModelNames.contains(name) || enumOwner(name) != null;
    }

    /** The model that declares an enum of its own beside itself, such as Pet for PetStatusEnum, or null. */
    @Nullable
    protected final String enumOwner(String name) {
        if (!name.endsWith("Enum") || generatedModelNames.contains(name)) {
            return null;
        }
        final SharedModelGenerator.Result generated = sharedModels();
        final Map<String, DecidedModel> models = generated == null ? Map.of() : generated.modelsByTypeName();
        return generatedModelNames.stream().filter(name::startsWith).filter(owner -> models.containsKey(owner)
                        && Objects.requireNonNull(models.get(owner)).fields().stream().anyMatch(field -> field.shape() != null
                                && field.shape().leaf().enumeration() && name.equals(field.shape().leaf().typeText())))
                .findFirst().orElse(null);
    }

    /** How the language writes the calls of the reference page (D970). */
    protected ReferenceSyntax referenceSyntax() {
        return new ReferenceSyntax();
    }

    /**
     * A default form of the descriptor filled with its values in order ({@code {0}}, {@code {1}}),
     * or null when the descriptor declares no such form.
     */
    @Nullable
    private String defaultForm(final ModelDescriptor.DefaultForm form, final String... values) {
        final String pattern = modelDescriptor().defaultForm(form);
        return pattern == null ? null : ModelDescriptor.fill(expandModelLayout(pattern), values);
    }

    /** How this generator writes a declared default. */
    protected final SchemaDefaults schemaDefaults() {
        return schemaDefaults;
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
        return descriptor.escapeString(text);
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

    private String inlineEnumType(final CodegenProperty items, @Nullable final String ownerWire) {
        final String declared = declaredInlineEnumType(ownerWire);
        return declared != null
                ? declared
                : codeNames().inlineEnumType(currentModelClassname(), items.datatypeWithEnum);
    }

    /**
     * The enum type the shared model declares for the property whose default is being written, as the
     * model's own field prints it, so a default and the declaration name one type. Null when the
     * property or its model is not a decided one.
     */
    @Nullable
    private String declaredInlineEnumType(@Nullable final String ownerWire) {
        return declaredInlineEnumType(currentModelClassname(), ownerWire);
    }

    @Nullable
    private String declaredInlineEnumType(final String classname, @Nullable final String ownerWire) {
        final SharedModelGenerator.Result generated = sharedModels();
        if (generated == null || ownerWire == null) {
            return null;
        }
        final DecidedModel model = inlineEnumIndex(generated).modelsByTypeName.get(classname);
        if (model == null) {
            return null;
        }
        for (final DecidedModel.Field field : model.fields()) {
            if (ownerWire.equals(field.wireName()) && field.shape() != null
                    && field.shape().leaf().enumeration()) {
                return codeNames().declaredInlineEnumType(model.typeName(), field.shape().leaf().typeText());
            }
        }
        return null;
    }

    /**
     * What the inline enum lookups need from one shared result, found once for the result instead of by a walk over every decided
     * model on each ask: the first model of each type name that is a component, and the inline enums of each owner type name in
     * the result's order.
     */
    private static final class InlineEnumIndex {
        private final Map<String, DecidedModel> modelsByTypeName = new HashMap<>();
        private final Map<String, List<DecidedModel>> enumsByOwnerTypeName = new HashMap<>();

        InlineEnumIndex(final SharedModelGenerator.Result generated) {
            for (final DecidedModel model : generated.models().values()) {
                final String key = model.id().key();
                final int hash = key.indexOf('#');
                if (hash < 0) {
                    modelsByTypeName.putIfAbsent(model.typeName(), model);
                    continue;
                }
                final DecidedModel owner = generated.models().get(ModelId.of(key.substring(0, hash)));
                if (owner != null) {
                    enumsByOwnerTypeName.computeIfAbsent(owner.typeName(), name -> new ArrayList<>()).add(model);
                }
            }
        }
    }

    @Nullable
    private SharedModelGenerator.Result inlineEnumIndexOf;

    @Nullable
    private InlineEnumIndex inlineEnumIndex;

    private InlineEnumIndex inlineEnumIndex(final SharedModelGenerator.Result generated) {
        if (inlineEnumIndexOf != generated || inlineEnumIndex == null) {
            inlineEnumIndex = new InlineEnumIndex(generated);
            inlineEnumIndexOf = generated;
        }
        return inlineEnumIndex;
    }

    /**
     * The name the shared model declares for the member of an inline enum, so a default names the
     * constant the enum declares and not the one {@link #toEnumVarName} gives a member outside the
     * models. Null when the property or its model is not a decided one.
     */
    @Nullable
    private String declaredInlineEnumMember(@Nullable final String ownerWire, final String wire) {
        return declaredInlineEnumMember(currentModelClassname(), ownerWire, wire);
    }

    @Nullable
    private String declaredInlineEnumMember(
            final String classname, @Nullable final String ownerWire, final String wire) {
        final SharedModelGenerator.Result generated = sharedModels();
        if (generated == null || ownerWire == null) {
            return null;
        }
        final List<DecidedModel> enums = inlineEnumIndex(generated).enumsByOwnerTypeName.get(classname);
        if (enums == null) {
            return null;
        }
        for (final DecidedModel enumeration : enums) {
            final String key = enumeration.id().key();
            String location = key.substring(key.indexOf('#') + 1);
            while (location.length() > 4 && location.endsWith("Item") && !ownerWire.endsWith("Item")) {
                location = location.substring(0, location.length() - 4);
            }
            if (!ownerWire.equals(location)) {
                continue;
            }
            for (final DecidedModel.Member member : enumeration.members()) {
                if (wire.equals(member.wire())) {
                    return member.name();
                }
            }
        }
        return null;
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
     * Produces the full type declaration for a schema,
     * including generic type parameters for arrays and maps.
     * Delegates to {@link #formatArrayType} and
     * {@link #formatMapType} so subclasses can customize the
     * generic syntax per language.
     */
    @SuppressWarnings("rawtypes")
    @Override
    public String getTypeDeclaration(Schema schema) {
        final SharedModelGenerator.Result decided = schema == null ? null : sharedModels();
        if (decided != null && !sharedBuilding) {
            final String text = decidedTypeText(decided, schema);
            if (text != null) {
                return text;
            }
        }
        return legacyTypeDeclaration(schema);
    }

    /**
     * The type declaration of a schema as the parent generator's hooks print it: used for binary content,
     * which a language streams (a reader, a body source) where a model holds bytes, and for the literal of
     * a default value.
     */
    @SuppressWarnings("rawtypes")
    private String legacyTypeDeclaration(final Schema schema) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (!descriptor.declaresTypes()) {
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

    /**
     * The class name of the model a reference names when the component is called like a type key the type
     * mapping reads (a component {@code file}), else null: the decided type says whether the reference is a
     * model or an alias, so the key of the mapping does not retype a model.
     */
    @SuppressWarnings("rawtypes")
    @Nullable
    private String modelNamedLikeATypeKey(final Schema schema, @Nullable final String type) {
        if (schema.get$ref() == null || type == null || sharedBuilding
                || !type.equals(ModelUtils.getSimpleRef(schema.get$ref()))) {
            return null;
        }
        final SharedModelGenerator.Result decided = sharedModels();
        if (decided == null) {
            return null;
        }
        final TypeNode node = operationTypes(decided).resolve(schema).node();
        if (!(node instanceof TypeNode.Ref ref)) {
            return null;
        }
        final DecidedModel model = decided.models().get(ref.target());
        return model == null ? null : model.typeName();
    }

    /**
     * The printed type of a schema as the shared operation generator decided it, or null when the language
     * prints it itself: an operation prints the type the models print and never a name no model declares.
     */
    @SuppressWarnings("rawtypes")
    @Nullable
    private String decidedTypeText(final SharedModelGenerator.Result decided, final Schema schema) {
        final BuildPosition here = position.here();
        return operationTypes(decided).printedType(
                schema, here.responseHeaderSchemas.contains(schema), streamsBinary(), here.model.isEmpty());
    }

    @Nullable
    private SharedModelGenerator.Result operationTypesSource;
    @Nullable
    private OperationTypes operationTypes;

    /** The operation type decisions of one set of decided models, made once per generation. */
    private OperationTypes operationTypes(final SharedModelGenerator.Result decided) {
        if (operationTypes == null || operationTypesSource != decided) {
            operationTypesSource = decided;
            operationTypes = new OperationTypes(decided);
        }
        return operationTypes;
    }

    /** True when the language maps binary content to a type other than the one its models hold (Go streams it). */
    private boolean streamsBinary() {
        final String mapped = typeMapping.get("file");
        return mapped != null && !mapped.equals(modelDescriptor().scalarText(TypeNode.ScalarKind.BINARY));
    }

    /**
     * Whether this language builds a model or an operation from the document and its own thread's
     * {@link BuildPosition} alone, so that several can be built at a time. A language that keeps a field of its
     * own while it builds one must not answer yes.
     *
     * @return false unless a language opts in
     */
    protected boolean buildsInParallel() {
        return false;
    }

    /**
     * Prepares the building of several models or operations at a time: what they all read and the first of them would make
     * is made here, once.
     *
     * @return whether the language can
     */
    public final boolean readyForParallelBuilding() {
        if (!buildsInParallel()) {
            return false;
        }
        pipelineInput();
        allSdkOwnTypeNames();
        componentNamedAsClass(null);
        final SharedModelGenerator.Result decided = sharedModels();
        if (decided != null) {
            decided.models();
            operationTypes(decided);
            inlineEnumIndex(decided);
        }
        return true;
    }

    /** Remembers the header schemas of a response, through their items, see {@link BuildPosition}. */
    private void noteResponseHeaderSchemas(@Nullable final ApiResponse response) {
        final Set<Schema<?>> responseHeaderSchemas = position.here().responseHeaderSchemas;
        responseHeaderSchemas.clear();
        if (response == null || response.getHeaders() == null) {
            return;
        }
        for (final Header header : response.getHeaders().values()) {
            final Header resolved = ModelUtils.getReferencedHeader(openAPI, header);
            Schema<?> schema = resolved == null ? null : resolved.getSchema();
            while (schema != null && responseHeaderSchemas.add(schema)) {
                final Schema<?> target = ModelUtils.getReferencedSchema(openAPI, schema);
                if (target != null) {
                    responseHeaderSchemas.add(target);
                }
                schema = target != null && ModelUtils.isArraySchema(target) ? target.getItems() : null;
            }
        }
    }

    /**
     * The type of a parameter whose schema is a reference: the type the shared generator decided for the
     * schema, so an alias of a scalar prints as the scalar and an enum as its model, never the raw model
     * name of the base class.
     */
    @Override
    @SuppressWarnings("rawtypes")
    protected String getParameterDataType(final Parameter parameter, final Schema parameterSchema) {
        final SharedModelGenerator.Result decided = sharedModels();
        if (decided != null && !sharedBuilding && parameter.get$ref() == null
                && parameterSchema != null && parameterSchema.get$ref() != null) {
            final String text = operationTypes(decided).printedParameterType(
                    parameterSchema, position.here().responseHeaderSchemas.contains(parameterSchema), streamsBinary());
            if (text != null) {
                return text;
            }
        }
        return super.getParameterDataType(parameter, parameterSchema);
    }

    @SuppressWarnings("rawtypes")
    private String sharedTypeDeclaration(Schema schema) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (ModelUtils.isArraySchema(schema)) {
            final Schema inner = ModelUtils.getSchemaItems(schema);
            if (descriptor.setPattern() != null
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
            if (descriptor.setPattern() != null) {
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
        if (descriptor.qualifiedReference() == null) {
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
        return descriptor.mapKey() == null ? "String" : descriptor.mapKey();
    }

    /**
     * Returns the default value type for map schemas when no
     * {@code additionalProperties} schema is specified. Most
     * languages use {@code Object} but subclasses can override.
     */
    protected String getMapDefaultValueType() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor.mapDefaultValue() == null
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
        return typed ? legacyTypeDeclaration(values) : null;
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
     * Sets {@code isTuple} on the model, so that templates can emit a positional type and its
     * array codec without reading the spec extension themselves. The properties keep the order
     * of the prefixItems.
     */
    private static void markTuple(CodegenModel model, Schema<?> schema) {
        final Map<String, Object> extensions = schema.getExtensions();
        if (extensions == null || !Boolean.TRUE.equals(extensions.get(NormalizePrefixItemsRule.X_TUPLE))) {
            return;
        }
        model.vendorExtensions.put("isTuple", true);
    }

    /**
     * Sanitises a name as upstream does. Upstream runs thirteen patterns over every name; one that holds only
     * letters of ASCII, digits and underscores passes them all unchanged, and most names of a document do.
     *
     * @param name the name
     * @param removeCharRegEx the pattern of the characters that are removed
     * @param exceptionList the patterns that are left alone
     * @return the sanitised name
     */
    @Override
    @SuppressWarnings("NonApiType")
    public String sanitizeName(
            final String name, final String removeCharRegEx, final ArrayList<String> exceptionList) {
        return name != null && "\\W".equals(removeCharRegEx) && isWord(name)
                ? name : super.sanitizeName(name, removeCharRegEx, exceptionList);
    }

    private static boolean isWord(final String name) {
        for (int i = 0; i < name.length(); i++) {
            final char c = name.charAt(i);
            if ((c < 'a' || c > 'z') && (c < 'A' || c > 'Z') && (c < '0' || c > '9') && c != '_') {
                return false;
            }
        }
        return true;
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
        final BuildPosition here = position.here();
        final String enclosing = here.model;
        here.model = toModelName(name);
        try {
            final CodegenModel model = buildModel(name, schema);
            final ModelDescriptor descriptor = modelDescriptor();
            if (descriptor.summaryEndsWithPeriod()) {
                model.description = endWithPeriod(model.description);
            }
            return model;
        } finally {
            here.model = enclosing;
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

    /** Where each thread stands in what it builds. */
    private final BuildPosition.PerThread position = new BuildPosition.PerThread();

    /** The class name of the model whose properties are being built. */
    protected final String currentModelClassname() {
        return position.here().model;
    }

    @SuppressWarnings("rawtypes")
    private CodegenModel buildModel(String name, Schema schema) {
        if (schema != null && schema.getUnevaluatedProperties() != null) {
            final Schema unevaluated = schema.getUnevaluatedProperties();
            if (Boolean.FALSE.equals(unevaluated.getBooleanSchemaValue())) {
                unevaluatedPropertiesFalseSchemas.add(name);
            }
        }
        final BuildPosition here = position.here();
        final PropertyNames enclosingVarNames = here.propertyNames;
        here.propertyNames = new PropertyNames(reservedMemberNames());
        final CodegenModel built;
        try {
            built = super.fromModel(name, schema);
        } finally {
            here.propertyNames = enclosingVarNames;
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
        return complexType != null && !Regexes.matches(complexType, "[A-Za-z_$][\\w$]*");
    }

    /**
     * Hands a discriminated model the variant its {@code defaultMapping} names (#87, D187):
     * {@code vendorExtensions.discriminatorDefault} is the variant's model name. A template
     * decodes a payload whose discriminator is missing or not in the mapping as that variant
     * instead of failing.
     */
    private void markDiscriminatorDefault(String name, CodegenModel model) {
        final String target = discriminatorDefaults.get(name);
        if (target == null || model.discriminator == null) {
            return;
        }
        final String modelName = toModelName(target);
        model.vendorExtensions.put("discriminatorDefault", modelName);
        // Inside a {{#discriminator}} section the name vendorExtensions resolves to the
        // discriminator's own map, so the value is put there as well.
        model.discriminator.getVendorExtensions().put("discriminatorDefault", modelName);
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
        for (final ModelMap modelMap : result.getModels()) {
            orderVariantsAsDeclared(modelMap.getModel());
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
            // Filter the OpenAPI Generator sentinel ghost-enum value
            // ("UnknownDefaultOpenApi" = "11184809") that upstream injects
            // into every string enum. It is not part of the spec and
            // pollutes generated client enums in every language.
            stripGhostEnumValues(model);
            enumDefaults.resolveNonString(model);
            for (final CodegenProperty prop : model.vars) {
                sanitizeByteArrayExample(prop);
                enumDefaults.fix(prop, model);
            }
            for (final CodegenProperty prop : model.allVars) {
                sanitizeByteArrayExample(prop);
                enumDefaults.fix(prop, model);
            }
            for (final CodegenProperty prop : model.optionalVars) {
                enumDefaults.fix(prop, model);
                applyUniqueItemsSetType(prop);
            }
            for (final CodegenProperty prop : model.requiredVars) {
                enumDefaults.fix(prop, model);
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
                // The original variants survive untouched on
                // model.composedSchemas (a List<CodegenProperty> the filter
                // never touches), so the template iterates those for typed
                // (de)serialization.
                if (model.oneOf != null) {
                    model.oneOf = filterNonPrimitiveTypeNames(model.oneOf);
                }
                if (model.anyOf != null) {
                    model.anyOf = filterNonPrimitiveTypeNames(model.anyOf);
                }
            }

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
                            && bucket instanceof CodegenProperty codegenProperty
                            && codegenProperty.dataType != null
                            && codegenProperty.dataType.contains(typeSubstring)) {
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
            // The list is the one of the schema, which the pool may be reading (startFinalModels): only a schema that
            // declares the sentinel itself has something to remove, and it gets a list of its own.
            if (((List<Object>) values).stream().anyMatch(v -> "11184809".equals(String.valueOf(v)))) {
                final List<Object> kept = new ArrayList<>((List<Object>) values);
                kept.removeIf(v -> "11184809".equals(String.valueOf(v)));
                allowableValues.put("values", kept);
            }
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
     * as a string enum constant ({@link ModelDescriptor#stringLiteral}), for templates
     * that have no language-specific string lambda, and {@code singleLine},
     * which folds a multi-line text onto one line for a line comment.
     */
    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "unescapeDocComment",
                        (fragment, writer) ->
                                writer.write(DocText.Unescape.DOUBLE_QUOTED.apply(fragment.execute())))
                .put(
                        "quotedLiteral",
                        (fragment, writer) ->
                                writer.write(modelDescriptor().stringLiteral(fragment.execute())))
                .put(
                        "singleLine",
                        (fragment, writer) -> writer.write(docText().singleLine(fragment.execute())))
                .put("docComment", (fragment, writer) -> writer.write(docText().comment(fragment.execute())))
                .put(
                        "docCommentLine",
                        (fragment, writer) ->
                                writer.write(docText().line(fragment.execute())))
                .put(
                        "doubleQuotedBody",
                        (fragment, writer) -> {
                            final String literal = toDoubleQuotedLiteral(fragment.execute());
                            writer.write(literal.substring(1, literal.length() - 1));
                        });
    }

    /** The doc comment text rules, with this language's comment idiom. */
    protected final DocText docText() {
        return new DocText(modelDescriptor());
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
     * The text as it stands between the quotes of a JSON or TOML basic string, as the
     * {@code doubleQuotedBody} lambda writes it, for a language that prepares manifest values itself.
     */
    protected static String doubleQuotedBodyOf(String text) {
        final String literal = toDoubleQuotedLiteral(text);
        return literal.substring(1, literal.length() - 1);
    }

    /**
     * Renders text as a double-quoted JSON or TOML basic string: backslash,
     * quote and control characters escaped, whatever the SDK language.
     *
     * @param text the raw text
     * @return the quoted literal
     */
    protected static String toDoubleQuotedLiteral(String text) {
        return "\"" + jsonStringBody(text) + "\"";
    }

    /**
     * Escapes text for the inside of a JSON or TOML basic string. This is the rule of the manifest
     * format; the literals of the SDK language are escaped by {@link ModelDescriptor#stringBody(String)}.
     *
     * @param text the raw text
     * @return the text without the quotes around it
     */
    protected static String jsonStringBody(String text) {
        final StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == '"') {
                out.append("\\\"");
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c < 0x20) {
                out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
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
        if (matched.equals(defaultValue) && !isQuotedLiteral(defaultValue) && dataType != null
                && dataType.equals(descriptor.scalarText(TypeNode.ScalarKind.STRING))) {
            return toEnumValue(defaultValue, "String");
        }
        return matched;
    }

    /** How the default of an enum property is written; the decisions live in {@link EnumPropertyDefaults}. */
    private final EnumPropertyDefaults enumDefaults = new EnumPropertyDefaults(new EnumPropertyDefaults.Host() {
        @Override
        public ModelDescriptor descriptor() {
            return modelDescriptor();
        }

        @Override
        @Nullable
        public String defaultForm(final ModelDescriptor.DefaultForm form, final String... values) {
            return AbstractBetterCodegen.this.defaultForm(form, values);
        }

        @Override
        public String enumRawType(final EnumValueKind kind) {
            return AbstractBetterCodegen.this.enumRawType(kind, false);
        }

        @Override
        public String formatEnumLiteral(final EnumValueKind kind, final String value) {
            return AbstractBetterCodegen.this.formatEnumLiteral(kind, value);
        }

        @Override
        public boolean isQuotedLiteral(final String value) {
            return AbstractBetterCodegen.isQuotedLiteral(value);
        }

        @Override
        public char quoteChar() {
            return getQuoteChar();
        }

        @Override
        public String enumMemberName(final CodegenProperty prop, final String wire) {
            return enumNameMapping.containsKey(wire)
                    ? toEnumVarName(wire, prop.dataType)
                    : enumMemberNameForWire(prop, wire, prop.dataType);
        }

        @Override
        @Nullable
        public String enumMemberForWireValue(final CodegenProperty prop, final String wire) {
            return AbstractBetterCodegen.this.enumMemberForWireValue(prop, wire);
        }

        @Override
        @Nullable
        public String formatEnumDefault(final String enumType, final String member) {
            return schemaDefaults.formatEnumDefault(enumType, member);
        }
    });

    /** How this generator writes the default of an enum property. */
    protected final EnumPropertyDefaults enumDefaults() {
        return enumDefaults;
    }

    /**
     * Types an array of an inline enum as a list of the enum its model exports (D273), in the
     * descriptor's set or list pattern, for a language that declares it.
     */
    private void typeInlineEnumArray(final CodegenModel model, final CodegenProperty property) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (!descriptor.typesInlineEnumArrays()) {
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
    protected static boolean buildsDateDefault(final ModelDescriptor descriptor, final CodegenProperty property) {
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

    /*
     * Post-processes a model property to handle unique-item
     * arrays and optionally sanitize example values (Gap 16). Subclasses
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
                    Regexes.replaceFirst(property.datatypeWithEnum, pattern, setType);
            property.dataType = Regexes.replaceFirst(property.dataType, pattern, setType);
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

        // Gap 16: Example value sanitization (Python)
        if (sanitizesExampleValues()) {
            DocExamples.sanitize(property);
        }

        markNativeFormats(property);
        typeInlineEnumArray(model, property);

        final ModelDescriptor descriptor = modelDescriptor();
        if (property.isEnum) {
            property.vendorExtensions.put("enumBaseClause", inlineEnumClause(descriptor, property));
        }
        keepStringForUriSubformats(property, descriptor.scalarText(TypeNode.ScalarKind.STRING));
        applyModelFormats(descriptor, property);
        markDescriptorProperty(model, property, descriptor);
        if (descriptor.inlineEnumArrays()) {
            typeInlineEnumArray(descriptor, model, property);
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
            property.dataType = Regexes.replaceAll(property.dataType, word, text);
        }
        if (property.datatypeWithEnum != null) {
            property.datatypeWithEnum = Regexes.replaceAll(property.datatypeWithEnum, word, text);
        }
        if (items && property.items.dataType != null) {
            property.items.dataType = Regexes.replaceAll(property.items.dataType, word, text);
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
     * flag instead of every language recomputing the format test.
     *
     * @param property the property to mark
     */
    protected static void markNativeFormats(CodegenProperty property) {
        final String fmt = property.dataFormat;
        if (fmt == null || property.isContainer) {
            return;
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
                .filter(ex -> "null".equals(ex) || BYTE_ARRAY_TEXT.matcher(ex).matches())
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
        return CodeNames.apiName(name);
    }

    /** The class name of a schema, as the shared generator names a type ({@link NamePipeline#typeName}). */
    @Override
    public String toModelName(String name) {
        if (name == null) {
            throw new IllegalArgumentException(
                    "A model name was asked for a schema that has no name; a union member that is not"
                            + " a plain reference to a component is the usual cause.");
        }
        // Upstream asks for the class name of every component once per enum property, so the answer is
        // kept; it only changes when uniqueModelNames is assigned, which clears it.
        final String known = modelNameMemo.get(name);
        if (known != null) {
            return known;
        }
        final String unique = uniqueModelNames.get(name);
        final String modelName = unique != null ? unique : baseModelName(name);
        final ModelDescriptor descriptor = modelDescriptor();
        final String answer = NamePipeline.freeForbiddenTypeName(
                descriptor.shadowedBuiltins().getOrDefault(modelName, modelName), descriptor);
        modelNameMemo.put(name, answer);
        return answer;
    }

    /** The class name of each schema name as {@link #toModelName} answers it; cleared when the numbering is reassigned. */
    private final Map<String, String> modelNameMemo = new ConcurrentHashMap<>();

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
                liftMapProperties(schemas, key, container);
            }
        }
    }

    /**
     * A property that is a map of an inline enum has no model of its own either: no language declared
     * the enum its values name. The enum is moved to a component named {@code <Component><Property>Value}
     * and the map refers to it. A property that is an array of an inline enum is left alone, because the
     * languages that type it declare its enum with the model.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void liftMapProperties(
            final Map<String, Schema> schemas, final String owner, final Schema container) {
        if (container.getProperties() == null) {
            return;
        }
        for (final Map.Entry<String, Schema> property : new ArrayList<>(
                ((Map<String, Schema>) container.getProperties()).entrySet())) {
            final Schema value = property.getValue();
            if (value != null && value.get$ref() == null && value.getAdditionalProperties() instanceof Schema) {
                final String name = property.getKey();
                liftChildren(schemas, owner + Character.toUpperCase(name.charAt(0)) + name.substring(1), value, "");
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void liftChildren(
            final Map<String, Schema> schemas, final String owner, final Schema container, final String suffix) {
        if (container instanceof ArraySchema arraySchema && arraySchema.getItems() != null) {
            final Schema items = arraySchema.getItems();
            arraySchema.setItems(liftChild(schemas, owner, items, suffix + "Item"));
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
        // A schema that declares no model (a string, a list or a wrapper of one) claims no class name, as
        // the shared tree numbers only the models it declares: counting it here would call a model
        // StreamLiveInput2 where every reference to it says StreamLiveInput.
        final SharedModelGenerator.Result shared = sharedModels();
        final List<String> keys = new ArrayList<>();
        for (final String key : schemaKeys) {
            if (shared == null || shared.declares(ModelId.of(key))) {
                keys.add(key);
            }
        }
        final List<String> names =
                NamePipeline.uniqueTypes(keys.stream().map(this::baseModelName).collect(Collectors.toList()), keys);
        final Map<String, String> assigned = new HashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            // The decided tree numbers an inline model before a component of the same name, so the name it
            // gives a component is the one every reference prints; the class is declared under that name too.
            final String decided = shared == null ? null : shared.typeName(ModelId.of(keys.get(i)));
            assigned.put(keys.get(i), decided != null ? decided : names.get(i));
        }
        uniqueModelNames = Map.copyOf(assigned);
        modelNameMemo.clear();
        enumTargets = null;
        final Map<String, String> files = new HashMap<>();
        for (final String key : schemaKeys) {
            files.put(toModelName(key), toModelFilename(key));
        }
        modelFileByClass = files;
    }

    /** The class name of a schema name before any numbering for a clash with another schema. */
    private String baseModelName(String name) {
        return baseModelNames.computeIfAbsent(name, key -> {
            final ModelDescriptor descriptor = modelDescriptor();
            return NamePipeline.typeName(NamePipeline.sanitizeTypeName(key, descriptor), descriptor,
                    baseModelInput());
        });
    }

    /**
     * What {@link #baseModelName} names with: the sanitiser and the reserved type names, no symbol words.
     * Built once per set of reserved names, because the input copies the whole set and a document names
     * tens of thousands of schemas. The set object is replaced whenever it is rebuilt, so holding the
     * one the input was built from is the whole of the invalidation.
     */
    private PipelineInput baseModelInput() {
        final Set<String> names = allSdkOwnTypeNames();
        if (baseModelInput == null || baseModelInputNames != names) {
            baseModelInput = new PipelineInput(this::sanitizeName, Map.of(), names);
            baseModelInputNames = names;
            baseModelInputBuilds++;
        }
        return baseModelInput;
    }

    @Nullable private PipelineInput baseModelInput;

    @Nullable private Set<String> baseModelInputNames;

    private int baseModelInputBuilds;

    /** How many times {@link #baseModelName} built its pipeline input, for the tests. */
    int baseModelInputBuilds() {
        return baseModelInputBuilds;
    }

    /** The class name of each schema name before numbering, kept because the name is asked for per model. */
    private final Map<String, String> baseModelNames = new ConcurrentHashMap<>();

    /**
     * Converts a property name to a language-appropriate
     * variable name by sanitizing it, applying subclass
     * casing rules, and escaping if it collides with a
     * reserved word or starts with a digit, as {@link CodeNames} decides.
     */
    @Override
    public String toVarName(String name) {
        final String cased = casedVarName(name);
        final BuildPosition here = position.here();
        final PropertyNames names = here.propertyNames;
        if (names == null || !here.namingProperty) {
            return cased;
        }
        // One-shot: the first name a property asks for is the property's own name; any later
        // name in the same build (an inline enum, a default) is not a property and is not registered.
        here.namingProperty = false;
        here.propertyNamed = true;
        return names.assign(name, cased);
    }

    /**
     * The parent builds a property once per name and schema and hands the same object to every
     * later model that asks, so a cached property never reaches {@code toVarName} and never claims
     * its name in the model being built. A later property of that model could then take the same
     * identifier. The cached property is registered here, and copied when its name has to differ.
     */
    private CodegenProperty resolveCachedPropertyName(final String wireName, final CodegenProperty cached) {
        final PropertyNames names = position.here().propertyNames;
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
        PropertyCache.clear(this);
    }

    /** The variable name of {@code name} before any collision within its model is resolved. */
    private String casedVarName(String name) {
        return codeNames().variableName(name);
    }

    /**
     * The member names a model already has from the language's own methods, so a property of the
     * same name takes a suffix. The default is none; Go's model struct has a String method that a
     * field of the same name would collide with.
     */
    protected Set<String> reservedMemberNames() {
        final ModelDescriptor descriptor = modelDescriptor();
        return new HashSet<>(descriptor.reservedMembers());
    }

    /**
     * The name of an operation parameter, as the shared generator decides it
     * ({@link CodeNames#parameterName}).
     */
    @Override
    public String toParamName(String name) {
        return codeNames().parameterName(name, this::toVarName, !isOptionsMember(name));
    }

    /**
     * Whether the parameter being built is a member of an options type and no argument of the
     * generated method: an optional parameter that is not in the path, or any form field (D412). Such
     * a name takes no suffix for a local it cannot clash with.
     */
    private boolean isOptionsMember(String name) {
        return optionsMemberParameter.get() || formFieldNames.get().contains(name);
    }

    /**
     * Set while the parent builds a parameter that is optional and not in the path. The operations of
     * one run are built on several threads, so the flag belongs to the thread.
     */
    private final ThreadLocal<Boolean> optionsMemberParameter = ThreadLocal.withInitial(() -> false);

    /** Set while the parent builds the fields of a form body: the names of its fields, on this thread. */
    private final ThreadLocal<Set<String>> formFieldNames = ThreadLocal.withInitial(Set::of);

    /** The model file, named by the shared generator ({@link CodeNames#fileName}). */
    @Override
    public String toModelFilename(String name) {
        return codeNames().fileName(toModelName(name));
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

    /** The API file, named by the shared generator ({@link CodeNames#fileName}). */
    @Override
    public String toApiFilename(String name) {
        return codeNames().fileName(toApiName(name));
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
        return codeNames().methodName(sanitizeName(operationId));
    }

    /** The operations of this generation as the shared generator decided them, by the object the base class built. */
    private final IdentityHashMap<CodegenOperation, DecidedOperation> decidedOperations = new IdentityHashMap<>();

    /**
     * The decided view of an operation. It is decided once, at the first use, and every later use reads the same
     * decision.
     *
     * @param op the operation as the parent generator built it
     * @return the decided operation
     */
    protected final DecidedOperation decidedOperation(final CodegenOperation op) {
        return decidedOperations.computeIfAbsent(op, key -> new SharedOperationGenerator(codeNames())
                .decide(key, declaredMethodOperations.contains(key)));
    }

    /** The operations that carry their method themselves, noted when the base class built them. */
    private final Set<CodegenOperation> declaredMethodOperations =
            BuildPosition.collectedByIdentity();

    /**
     * Converts a raw enum value to its language representation.
     * Numeric enums are returned as-is to preserve their type; a string enum is the
     * descriptor's string literal ({@link ModelDescriptor#stringLiteral}), or only its escaped
     * body when the template writes the quotes.
     */
    @Override
    public String toEnumValue(String value, String datatype) {
        if (isNumericEnumDatatype(datatype)) {
            return value;
        }
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor.enumValuesQuotedByTemplate() ? descriptor.escapeString(value) : descriptor.stringLiteral(value);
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
    public String formatEnumLiteral(final EnumValueKind kind, final String value) {
        switch (kind) {
            case INTEGER:
                return EnumKinds.wholeNumberLiteral(value);
            case NUMBER:
                final String decimal = EnumKinds.decimalLiteral(value);
                final ModelDescriptor descriptor = modelDescriptor();
                return descriptor.zeroFloat() != null && "0.0".equals(decimal)
                        ? descriptor.zeroFloat() : decimal;
            case BOOLEAN:
                return Boolean.parseBoolean(value.trim())
                        ? modelDescriptor().trueLiteral() : modelDescriptor().falseLiteral();
            case STRING:
            default:
                if (modelDescriptor().enumValuesQuotedByTemplate()) {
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
        if (descriptor.typedEnumLiterals() && kind == EnumValueKind.INTEGER && isLong) {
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
        if (!(recorded instanceof String string)) {
            return member.equals(declared);
        }
        final EnumValueKind kind = EnumValueKind.valueOf(string);
        if (kind == EnumValueKind.STRING) {
            return member.equals(declared);
        }
        return formatEnumLiteral(kind, member).equals(formatEnumLiteral(kind, declared));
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
        final ModelDescriptor descriptor = modelDescriptor();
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
        final Schema direct = schema == null ? null : EnumKinds.nullableSingleMember(schema);
        final Schema resolved = direct == null ? null
                : direct.get$ref() == null ? direct
                : this.openAPI == null ? null
                : ModelUtils.getSchema(this.openAPI, ModelUtils.getSimpleRef(direct.get$ref()));
        if (!property.isEnum || property.allowableValues == null) {
            /* A property that names an enum component is not an enum itself, but its decoder
             * reads the wire value with the enum's raw type, so that type is recorded here too. */
            if (resolved != null && resolved.getEnum() != null && !resolved.getEnum().isEmpty()) {
                recordEnumKind(property, EnumKinds.resolve(EnumKinds.openApiTypeOf(resolved), resolved.getEnum()));
            }
            return;
        }
        final Object declared = property.allowableValues.get("values");
        final List<?> values = declared instanceof List ? (List<?>) declared : null;
        final String type = resolved == null ? property.openApiType : EnumKinds.openApiTypeOf(resolved);
        final EnumValueKind kind = EnumKinds.resolve(type, values);
        recordEnumKind(property, kind);
    }

    /** Records a property's resolved kind and raw type under {@code vendorExtensions}. */
    private void recordEnumKind(final CodegenProperty property, final EnumValueKind kind) {
        property.vendorExtensions.put("enumValueKind", kind.name());
        property.vendorExtensions.put("enumRawType", enumRawType(kind, property.isLong));
        property.vendorExtensions.put("enumIsString", kind == EnumValueKind.STRING);
        property.vendorExtensions.put(
                "enumBaseClause", modelDescriptor().enumClause(literalKind(kind, property.isLong)));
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
        final EnumValueKind kind = EnumKinds.resolve(EnumKinds.openApiTypeOf(schema), values);
        model.vendorExtensions.put("enumValueKind", kind.name());
        model.vendorExtensions.put("enumRawType", enumRawType(kind, model.isLong));
        model.vendorExtensions.put("enumIsString", kind == EnumValueKind.STRING);
        model.vendorExtensions.put(
                "enumBaseClause", modelDescriptor().enumClause(literalKind(kind, model.isLong)));
    }

    /**
     * Renders the members of a property's enum (or of its array's elements, when the property is an
     * array of an inline enum) for the kind resolved in {@link #fromProperty}. Upstream builds the
     * members in {@link #updateCodegenPropertyEnum}, after the property exists, so this runs there.
     */
    @Override
    public void updateCodegenPropertyEnum(CodegenProperty var) {
        updateEnumMembers(var);
        final CodegenProperty source = var.mostInnerItems != null ? var.mostInnerItems : var;
        applyRecordedEnumKind(source);
    }

    /**
     * What {@code DefaultCodegen#updateCodegenPropertyEnum} of openapi-generator 7.22.0 does, line for line,
     * except for finding the component a property names. That release streams every schema of the document and
     * asks {@link #toModelName} for each one until a class name equals the property's data type, for every
     * enum property: a document of seven thousand schemas asks it hundreds of millions of times. Release 7.28.0
     * has an index of its own but also changes the default of a referenced enum, which is not taken (D304). The answer
     * is the first schema, in the document's order, whose class name is that data type, so it is looked up in
     * {@link #enumTargets}, built once.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void updateEnumMembers(final CodegenProperty var) {
        Map<String, Object> allowableValues = var.allowableValues;
        if (var.mostInnerItems != null) {
            allowableValues = var.mostInnerItems.allowableValues;
        }
        if (allowableValues == null) {
            return;
        }
        final List<Object> values = (List<Object>) allowableValues.get("values");
        if (values == null) {
            return;
        }

        final String varDataType = var.mostInnerItems != null ? var.mostInnerItems.dataType : var.dataType;
        final Optional<Schema> referencedSchema = componentNamedAsClass(varDataType);
        final String dataType =
                referencedSchema.isPresent() ? getTypeDeclaration(referencedSchema.get()) : varDataType;
        final List<EnumVarMap> enumVars = buildEnumVars(values, dataType);
        postProcessEnumVars(enumVars);

        Map<String, Object> extensions =
                var.mostInnerItems != null ? var.mostInnerItems.getVendorExtensions() : var.getVendorExtensions();
        if (referencedSchema.isPresent()) {
            extensions = referencedSchema.get().getExtensions();
        }
        updateEnumVarsWithExtensions(enumVars, extensions, dataType);
        allowableValues.put("enumVars", enumVars);

        if (var.defaultValue != null) {
            final String enumDefaultValue = getEnumDefaultValue(var.defaultValue, dataType);
            String enumName = null;
            for (final Map<String, Object> enumVar : enumVars) {
                if (enumDefaultValue.equals(enumVar.get("value"))) {
                    enumName = (String) enumVar.get("name");
                    break;
                }
            }
            if (enumName != null) {
                var.defaultValue = toEnumDefaultValue(var, enumName);
            }
        }
    }

    /**
     * The first component, in the document's order, whose class name is {@code className}. When the
     * document's schemas are not the counting map that proves them unchanged, the scan upstream does.
     */
    @SuppressWarnings({"rawtypes", "ReferenceEquality"})
    private Optional<Schema> componentNamedAsClass(@Nullable final String className) {
        final Map<String, Schema> schemas = ModelUtils.getSchemas(openAPI);
        if (!(schemas instanceof VersionedSchemas counting)) {
            return schemas.entrySet().stream()
                    .filter(entry -> Objects.equals(className, toModelName(entry.getKey())))
                    .map(Map.Entry::getValue)
                    .findFirst();
        }
        if (enumTargets == null || enumTargetsFrom != counting || enumTargetsVersion != counting.version()
                || enumTargetsSize != counting.size()) {
            final Map<String, Schema> targets = new HashMap<>();
            for (final Map.Entry<String, Schema> entry : counting.entrySet()) {
                targets.putIfAbsent(toModelName(entry.getKey()), entry.getValue());
            }
            enumTargets = targets;
            enumTargetsFrom = counting;
            enumTargetsVersion = counting.version();
            enumTargetsSize = counting.size();
            enumTargetIndexBuilds++;
        }
        return className == null ? Optional.empty() : Optional.ofNullable(enumTargets.get(className));
    }

    /**
     * The first component of the document by class name, as {@link #toModelName} answers it. Valid while
     * the counting map is the one it was built from and has the version it had, and until a class name is
     * renumbered ({@link #dropNameCaches}).
     */
    @SuppressWarnings("rawtypes")
    @Nullable private Map<String, Schema> enumTargets;

    @Nullable private VersionedSchemas enumTargetsFrom;

    private long enumTargetsVersion;

    private int enumTargetsSize;

    private int enumTargetIndexBuilds;

    /** How many times the class name to component index was built, for the tests. */
    int enumTargetIndexBuilds() {
        return enumTargetIndexBuilds;
    }

    /** Forgets every class name asked so far, so the next ask names the schema again. */
    private void dropNameCaches() {
        baseModelNames.clear();
        enumTargets = null;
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
                recordEnumKind(prop, EnumKinds.resolve(EnumKinds.openApiTypeOf(referenced), referenced.getEnum()));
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
     * Converts a raw enum value to a language-appropriate
     * constant name using the descriptor's enum member casing. Returns
     * the descriptor's empty member for blank values, prefixes
     * numeric values with "NUMBER_", checks
     * {@link #getSymbolName} for symbol-to-word mappings (e.g.
     * {@code "+"} → {@code "PLUS"}), and applies reserved-word
     * escaping after casing. Subclasses that need further
     * customization (e.g. Node's {@code enumNameMapping}) should
     * override and call super for the fallback.
     */
    @Override
    public String toEnumVarName(String value, String datatype) {
        return codeNames().enumMemberName(value, isNumericEnumDatatype(datatype));
    }

    /**
     * Leaves the import set alone. The import table holds templates ({@code {base}.SecretString})
     * that the import planner resolves for the types a file really names, so a mapped type that
     * upstream adds here would be printed unresolved, or twice.
     */
    @Override
    protected void addImportMappedType(Set<String> imports, String dataType) {
        // The import planner owns the mapped imports.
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
    protected void postProcessEnumVars(List<EnumVarMap> enumVars) {
        EnumMembers.dedupe(enumVars, "name");
        EnumMembers.renameReserved(enumVars, reservedEnumMembers());
        super.postProcessEnumVars(enumVars);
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
        return descriptor.reservedEnumMembers();
    }

    private Set<String> reservedEnumMembers() {
        final Set<String> reserved = new HashSet<>(getReservedEnumMemberNames());
        reserved.addAll(modelDescriptor().taken(ModelDescriptor.CasingKind.ENUM_MEMBER));
        return reserved;
    }

    /** The spellings an author can use for enum member names, first one wins. */
    protected static final List<String> ENUM_NAME_KEYS =
            List.of("x-enum-varnames", "x-enumNames", "x-enumnames");

    /** The spellings an author can use for enum member descriptions, first one wins. */
    protected static final List<String> ENUM_DESCRIPTION_KEYS =
            List.of("x-enum-descriptions", "x-enumDescriptions", "x-enumdescriptions");

    /** Warnings already logged, so a schema seen once per property copy warns once. */
    private final Set<String> loggedEnumWarnings = BuildPosition.collected();

    /**
     * Adds the raw wire text ({@code wire}) and the position in the schema's
     * own {@code enum} array ({@code specIndex}) to every entry, which an
     * author's names and descriptions are matched against. Upstream drops a
     * {@code null} entry of a nullable enum, so the position is counted in
     * {@code values}, not in the generated list. The templates never read
     * either key.
     */
    @Override
    protected List<EnumVarMap> buildEnumVars(List<Object> values, String dataType) {
        final List<EnumVarMap> enumVars = super.buildEnumVars(values, dataType);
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
            List<EnumVarMap> enumVars,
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
                if (!Regexes.matches(supplied, "(?s).*[\\p{L}\\p{N}].*")) {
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
                EnumMembers.renameReserved(enumVars, reservedEnumMembers());
                EnumMembers.dedupe(enumVars, "name");
            }
        }
        if (descriptionKey != null) {
            for (final Map<String, Object> entry : enumVars) {
                final String text =
                        suppliedEnumText(vendorExtensions.get(descriptionKey), entry);
                if (text != null) {
                    entry.put("enumDescription", SpecProse.unescape(text));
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
            List<EnumVarMap> enumVars) {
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
            if (index instanceof Integer i && i < list.size()) {
                raw = list.get(i);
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

    private static String enumLabel(List<EnumVarMap> enumVars) {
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
        final List<EnumVarMap> enumVars = buildEnumVars(values, datatype);
        postProcessEnumVars(enumVars);
        updateEnumVarsWithExtensions(enumVars, extensions, datatype);
        for (final Map<String, Object> entry : enumVars) {
            if (wire.equals(entry.get("wire"))) {
                return String.valueOf(entry.get("name"));
            }
        }
        return toEnumVarName(wire, datatype);
    }

    /**
     * The declared {@code enumVars} entry (name, wire, description) for a wire value.
     *
     * @deprecated No generator reads it since Go declares no enum type for a parameter (D1062).
     */
    @Deprecated
    @Nullable
    @SuppressWarnings("unchecked")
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
     * to {@link #toEnumVarName} when the property has none.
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
        final ModelDescriptor descriptor = modelDescriptor();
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
        if (descriptor.arrayTemplate() != null) {
            return descriptor.arrayTemplate();
        }
        return formatTemplate(modelDescriptor().listPattern(), "%2$s");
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
        if (descriptor.mapTemplate() != null) {
            return descriptor.mapTemplate();
        }
        return formatTemplate(modelDescriptor().mapPattern(), "%3$s");
    }


    /**
     * Returns the language-specific true literal.
     * Defaults to {@code "true"}; Python overrides to {@code "True"}.
     */
    protected String getTrueLiteral() {
        return modelDescriptor().trueLiteral();
    }

    /**
     * Returns the language-specific false literal.
     * Defaults to {@code "false"}; Python overrides to {@code "False"}.
     */
    protected String getFalseLiteral() {
        return modelDescriptor().falseLiteral();
    }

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

    /**
     * The type names a language's SDK generates beyond the shared set, such as a configuration or a
     * base API class that the language fixes. A language overrides this and adds to the result of
     * {@code super}; a model whose PascalCase name is in the set gets the descriptor's runtime clash suffix.
     *
     * @return the extra type names the language's SDK declares, empty by default
     */
    protected Set<String> sdkOwnTypeNames() {
        final ModelDescriptor descriptor = modelDescriptor();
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
        return descriptor.qualifiedBuiltins();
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
        return descriptor.alwaysQualifyBuiltins();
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

    /** The Options and Server class names of the current document's operations, set by {@link #reserveOperationTypeNames}. */
    private Set<String> operationTypeNames = Set.of();

    /**
     * Reserves the per-operation type names (the Options and Server classes of every operation, D271)
     * before the schema names are settled, so a schema that is named like one takes the {@code Model}
     * suffix as it does for any other SDK type (D253), in all twelve languages. The names are read
     * from the raw document: an operation without an id gets the one the parent generator derives
     * from its path, and the name is built as {@link #decidedOperation} builds it later.
     *
     * @param openAPI the document, whose paths are read and not changed
     */
    private void reserveOperationTypeNames(final OpenAPI openAPI) {
        final Set<String> names = new HashSet<>();
        if (openAPI.getPaths() != null) {
            for (final Map.Entry<String, io.swagger.v3.oas.models.PathItem> path : openAPI.getPaths().entrySet()) {
                if (path.getValue() == null) {
                    continue;
                }
                for (final Map.Entry<io.swagger.v3.oas.models.PathItem.HttpMethod, io.swagger.v3.oas.models.Operation> op :
                        path.getValue().readOperationsMap().entrySet()) {
                    final String original = op.getValue().getOperationId();
                    final String id = getOrGenerateOperationId(
                            op.getValue(), path.getKey(), op.getKey().name().toLowerCase(Locale.ROOT));
                    final String stem = codeNames().operationTypeName(toOperationId(id), original);
                    names.add(stem + "Options");
                    names.add(stem + "Server");
                }
            }
        }
        operationTypeNames = Set.copyOf(names);
        sdkOwnNameCache = null;
        dropNameCaches();
        pipelineInput = null;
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
            names.addAll(operationTypeNames);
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
                (String) additionalProperties.getOrDefault("errorPrefix", DEFAULT_ERROR_PREFIX);
        for (final String suffix : ERROR_SUFFIXES) {
            for (final String stem : ErrorResponses.allStems()) {
                names.add(CodeNames.defaultStatusClassName(stem, suffix));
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
        // The request an operation builds without sending it (D964), exported beside the models.
        names.add("BuiltRequest");
        // The pagination helpers: dart writes a Page and a Paginator file of its own.
        names.add("Page");
        names.add("Paginator");
        if (threeStateOptional) {
            names.add(ModelDescriptor.THREE_STATE_TYPE);
        }
        names.add(Objects.toString(additionalProperties.get("clientClassName"), "Client"));
        return names;
    }

    /**
     * Escapes the text for the inside of a string literal written with the given quote, by the
     * descriptor's rule ({@link ModelDescriptor#stringBody(String, char)}), without the quotes.
     */
    protected final String stringLiteralBody(String text, char quote) {
        return modelDescriptor().stringBody(text, quote);
    }

    /** Escapes the text for the inside of a string literal written with the language's own quote. */
    protected final String stringLiteralBody(@Nullable String text) {
        return modelDescriptor().stringBody(text);
    }

    /**
     * Returns {@code true} if model vars should be sorted so that
     * properties without a default come first. Required by
     * Elixir's {@code defstruct} positional-argument ordering.
     * Default is {@code false}.
     */
    protected boolean sortVarsByDefaultValue() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor.fieldOrder() != ModelDescriptor.FieldOrder.DECLARED;
    }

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
        return !descriptor.primitiveUnionMembers();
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

    /**
     * Returns {@code true} if property example values should be
     * sanitized to valid language syntax. Python needs this to
     * strip Java null literals and byte-array strings, and to
     * quote bare strings. Default is {@code false}.
     */
    protected boolean sanitizesExampleValues() {
        return false;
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

    private static final String OPERATION_METADATA_SOURCE = "metadataSource";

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

    /**
     * The text type of this language, which an event or line that is not decoded is handed over as.
     *
     * @return the printed text type
     */
    protected String streamTextType() {
        return "String";
    }

    /**
     * The printed type of one event or line of a stream.
     *
     * @param stream the decided stream of the operation
     * @return the item type
     */
    protected String streamItemType(DecidedStream stream) {
        return Objects.requireNonNullElse(stream.decodedItemType(), streamTextType());
    }

    /**
     * Whether the events or lines of a stream are decoded as a schema type, rather than handed over as text.
     *
     * @param stream the decided stream of the operation
     * @return whether the item is decoded
     */
    protected boolean isStreamTyped(DecidedStream stream) {
        return !streamTextType().equals(streamItemType(stream));
    }

    /**
     * The word that ends the name of the method that returns the whole result of an operation, with its status
     * code, headers and body. A language declares its own spelling, such as {@code _with_http_info}.
     *
     * @return the suffix of the HTTP-info method name
     */
    protected String httpInfoSuffix() {
        return "WithHttpInfo";
    }

    /**
     * The name the HTTP-info method of an operation is derived from.
     *
     * @param op the operation
     * @return the method name of the operation
     */
    protected String httpInfoMethod(CodegenOperation op) {
        return op.operationId;
    }

    /**
     * The name the language gives the stream method of an operation.
     *
     * @param stream the decided stream of the operation
     * @return the method name
     */
    protected String streamMethodName(DecidedStream stream) {
        return stream.methodName();
    }

    /**
     * Lets a language print what its template needs for each member of a success union, once the
     * members are decided. Called with the operation's decorators, which hold the members only when
     * the operation has more than one success response.
     */
    protected void completeSuccessResponses(Map<String, Object> decorators) {}

    /** Whether a row of a success union decodes into a model itself, not into a container or a scalar. */
    protected static boolean isModelMember(Map<String, Object> row) {
        return row.get("member") instanceof SuccessResponses.Member member && member.isModel();
    }

    /**
     * Stamps the streaming decision of an operation on its decorators, under the names the templates read, and
     * keeps the decision itself on the decided operation for the language to print its stream types from.
     */
    private void populateStreamDecorators(CodegenOperation op, Map<String, Object> d) {
        final DecidedBody body = decideBody(op);
        final DecidedStream stream = DecidedStream.of(op, body);
        decidedOperations.put(op, decidedOperation(op).withStream(body, stream));
        d.put("streamKind", stream.kind().key());
        d.put("streamRecordSeparated", stream.recordSeparated());
        d.put("hasStreamMethod", stream.hasMethod());
        d.put("streamOnly", stream.events());
        d.put("streamItemType", stream.declaredItemType());
        d.put("streamEventIsText", stream.eventIsText());
        d.put("hasStreamRequestBody", stream.requestBody());
        d.put("streamMethodName", streamMethodName(stream));
        d.put("httpInfoName", CodeNames.httpInfoName(httpInfoMethod(op), httpInfoSuffix()));
        // Every operation can hand over its finished request (D964); one that decodes a body can hand over
        // its unread response instead (D965). An operation that already returns a stream needs no second one.
        d.put("asRequestName", CodeNames.companionName(
                stream.events() ? streamMethodName(stream) : httpInfoMethod(op), httpInfoSuffix(), "AsRequest"));
        d.put("streamingResponseName",
                CodeNames.companionName(httpInfoMethod(op), httpInfoSuffix(), "WithStreamingResponse"));
        d.put("hasStreamingResponse", op.returnType != null && !stream.binary() && !stream.events());
        // A stream method of a mixed operation shares the operation id of its buffered method, so the private
        // members a template names after the id take this name instead.
        d.put("helperName", streamTwinPlains.containsKey(op) ? streamMethodName(stream) : op.operationId);
        d.put("streamsBinary", stream.binary());
        d.put("streamsSse", stream.sse());
        d.put("streamsJsonLines", stream.jsonLines());
        d.put("streamsAny", stream.binary() || stream.events());
        if (stream.events()) {
            d.put("streamTyped", isStreamTyped(stream));
            d.put("streamItem", streamItemType(stream));
        }
    }

    /** Which operations are paged and how; configured by the {@code pagination} options. */
    private PaginationDetector paginationDetector = PaginationDetector.fromOptions(null, null);

    /**
     * Stamps the paging decision of an operation on its decorators: {@code hasPagesMethod},
     * {@code pagesMethodName} and, for a paged operation, {@code pagination} (what the templates read). The
     * decision itself is kept on the decided operation. The Options pass and the decorator pass both call it.
     */
    private void populatePaginationDecorators(CodegenOperation op, Map<String, Object> d) {
        d.remove("pagination");
        d.put("hasPagesMethod", false);
        d.put("pagesMethodName", CodeNames.pagesMethodName(op.nickname == null ? op.operationId : op.nickname));
        d.put("pageFetchName", CodeNames.pageFetchName(httpInfoMethod(op), pageFetchPattern()));
        final DecidedPagination paged = paginationDetector.decide(op, decideBody(op));
        decidedOperations.put(op, decidedOperation(op).withPagination(paged));
        if (paged == null) {
            return;
        }
        final Map<String, Object> view = paged.view();
        printPagination(paged, op, view);
        d.put("pagination", view);
        d.put("hasPagesMethod", true);
    }

    /**
     * How the language names the private method that fetches one page: the method name in place of {@code %s}.
     *
     * @return the pattern
     */
    protected String pageFetchPattern() {
        return "%sPage";
    }

    /**
     * Adds what the language prints for a paged operation, such as the type of its paginator, to the values
     * the templates read under {@code pagination}.
     *
     * @param paged the decided paging of the operation
     * @param op the operation
     * @param view the values the templates read
     */
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
    }

    /**
     * The decided paging of an operation, once its decorators are populated.
     *
     * @param op the operation
     * @return the paging, or null when the operation has no paged method
     */
    @Nullable
    protected final DecidedPagination pagedBy(CodegenOperation op) {
        return decidedOperation(op).pagination();
    }

    /** Stamps what the operations of one api file page with, which decides what the file imports. */
    private void putPagedOperationFlags(Map<String, Object> objs, @Nullable List<CodegenOperation> ops) {
        final List<DecidedPagination> paged = new ArrayList<>();
        for (final CodegenOperation op : ops == null ? List.<CodegenOperation>of() : ops) {
            final DecidedPagination decided = pagedBy(op);
            if (decided != null) {
                paged.add(decided);
            }
        }
        objs.put("hasPagedOps", !paged.isEmpty());
        objs.put("hasCursorPagedOps", paged.stream().anyMatch(DecidedPagination::readsCursor));
        objs.put("hasMorePagedOps", paged.stream().anyMatch(DecidedPagination::readsHasMore));
        objs.put("hasBodyPagedOps", paged.stream().anyMatch(p -> p.style() == DecidedPagination.Style.BODY));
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
        if (descriptor.variantNaming() == ModelDescriptor.VariantNaming.TYPE_TEXT) {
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
        // A container variant names its kind, read from the declared text of its type, so
        // [Data] is DataList and [String: Int] StringIntMap. A type that holds a map anywhere
        // takes the map suffix, so a list of maps is a ...Map variant, as the SDKs name it.
        if (type.contains(patternPrefix(descriptor.mapPattern()))) {
            name.append(descriptor.variantMapSuffix());
        } else if (type.startsWith(patternPrefix(descriptor.listPattern()))) {
            name.append(descriptor.variantListSuffix());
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
            final String type = variants.get(i).dataType == null
                    ? descriptor.scalarText(TypeNode.ScalarKind.ANY) : variants.get(i).dataType;
            variants.get(i).vendorExtensions.put("isPlainVariant", descriptor.isPlainVariantType(type));
            variants.get(i).vendorExtensions.put("isObjectVariant", descriptor.isAnyVariantType(type));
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
        if (variant.isMap && descriptor.mapPattern()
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
     * The decided type of one member of a success union: what the operation prints for the recorded schema
     * reference, which is what the union holds.
     */
    private SuccessResponses.Member successMember(final String ref) {
        final Schema<?> schema = new Schema<>().$ref(ref);
        final SharedModelGenerator.Result decided = sharedModels();
        if (decided == null) {
            return SuccessResponses.Member.printed(legacyTypeDeclaration(schema));
        }
        final OperationTypes.Resolved resolved = operationTypes(decided).resolve(schema);
        final String text = decidedTypeText(decided, schema);
        return new SuccessResponses.Member(
                text != null ? text : legacyTypeDeclaration(schema), resolved.node(),
                modelNamesOf(decided, resolved.ref()));
    }

    /** The class names of the models a decided type names. */
    private static SortedSet<String> modelNamesOf(final SharedModelGenerator.Result decided, final TypeRef type) {
        final SortedSet<String> names = new TreeSet<>();
        for (final ModelId id : type.models()) {
            final DecidedModel model = decided.models().get(id);
            if (model != null) {
                names.add(model.typeName());
            }
        }
        return names;
    }

    /**
     * The variant names of the success union of an operation, one per distinct printed type: the names the
     * union model declares when its variants are the recorded schemas one for one, else the names of the
     * printed types.
     */
    private List<String> successVariantNames(final CodegenOperation op, final List<String> types) {
        final SharedModelGenerator.Result decided = sharedModels();
        final Object union = op.vendorExtensions.get(MultipleSuccessResponsesRule.X_SUCCESS_UNION);
        final DecidedModel model = decided == null || union == null
                ? null : decided.models().get(ModelId.of(union.toString()));
        if (model == null || model.variants().size() != types.size()) {
            return successVariantNames(types);
        }
        final List<String> names = new ArrayList<>();
        for (final DecidedModel.Variant variant : model.variants()) {
            names.add(variant.label() != null ? variant.label() : variant.name());
        }
        return names;
    }

    private List<String> successVariantNames(List<String> types) {
        final List<CodegenProperty> typed = new ArrayList<>();
        for (final String type : types) {
            final CodegenProperty property = new CodegenProperty();
            property.dataType = type;
            typed.add(property);
        }
        return variantNames(typed);
    }

    /**
     * The suffix every language gives its error types. It is decided once, here, and a language
     * generator cannot change it: a language that spelled it differently would name the same
     * error differently from the other eleven and would collide with a model called {@code XError}.
     *
     * @return {@link CodeNames#ERROR_SUFFIX}
     */
    protected final String errorSuffix() {
        return CodeNames.ERROR_SUFFIX;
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
     * Adds what the language's per-schema error template prints to the context of one error type.
     *
     * @param context the values the template is rendered with
     */
    protected void decorateErrorSchemaContext(Map<String, Object> context) {}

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
            if (path == null) {
                continue;
            }
            final Map<String, Object> context = new HashMap<>(schema);
            decorateErrorSchemaContext(context);
            writeCleanFile(path, renderOptionsTemplate(template, context));
        }
    }

    /** The error types of the document, decided as its operations are generated. */
    @Nullable
    private DecidedErrors decidedErrors;

    /** The response headers of each operation, decided once (D168). */
    private final IdentityHashMap<CodegenOperation, List<DecidedResponseHeaders>> decidedResponseHeaders =
            new IdentityHashMap<>();

    /**
     * How the language writes the {@code <Operation>ResponseHeaders} type (D168).
     *
     * @return the type, parser and naming idiom of a response header
     */
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(
                ResponseHeaderDialect.SetCookie.NONE, (kind, declared) -> ResponseHeaderDialect.Value.text(declared));
    }

    private void populateResponseHeaders(CodegenOperation op, Map<String, Object> d, String typeStem) {
        final DecidedResponseHeaders headers =
                DecidedResponseHeaders.of(additionalProperties, op, typeStem, responseHeaderDialect())
                        .withDocBlock(this::docBlockText)
                        .withLiteralSpelling(this::stringLiteralBody);
        final List<DecidedResponseHeaders> all = new ArrayList<>();
        all.add(headers);
        all.addAll(DecidedResponseHeaders.ofErrors(additionalProperties, op, typeStem, responseHeaderDialect()).stream()
                .map(error -> error.withDocBlock(this::docBlockText).withLiteralSpelling(this::stringLiteralBody))
                .collect(Collectors.toList()));
        decidedResponseHeaders.put(op, all);
        d.put("hasResponseHeaders", headers.present());
        d.put("responseHeadersClassName", headers.className());
    }

    /** The response headers types written so far, so the methods of one operation that share a type write it once. */
    private final Set<String> writtenResponseHeaders = new HashSet<>();

    private void writeResponseHeadersFiles(List<CodegenOperation> ops) {
        for (final CodegenOperation op : ops) {
            for (final DecidedResponseHeaders headers : decidedResponseHeaders.getOrDefault(op, List.of())) {
                if (!headers.present() || !writtenResponseHeaders.add(headers.className())) {
                    continue;
                }
                final Map<String, Object> context = new HashMap<>();
                context.put("decided", headers);
                context.put("className", headers.className());
                context.put("operationId", op.operationId);
                responseHeadersFiles(op, headers, context).forEach((template, path) -> {
                    writeCleanFile(path, renderOptionsTemplate(template, context));
                });
                responseHeadersWritten(headers.className());
            }
        }
    }

    /**
     * The files of an operation's response headers type, template to path. The default is one file beside
     * the Options class.
     *
     * @param op the operation
     * @param headers the decided headers
     * @param context the template context, to which a language adds its own names
     * @return the template of each file and where it is written, in order
     */
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        return Map.of("api/response_headers.mustache", getOptionsFilePath(op.operationId, headers.className()));
    }

    /**
     * Called after a response headers type was written, for a language that lists its files.
     *
     * @param className the name of the type
     */
    protected void responseHeadersWritten(String className) {
        // nothing to record by default
    }

    /**
     * How the language writes a text that an error may take its message from (D1120): the description
     * of a declared response, or the name of the property that holds the message.
     *
     * @param text the text, or null when the document has none
     * @return the literal, or the language's word for no text
     */
    protected String errorTextLiteral(@Nullable String text) {
        return text == null ? modelDescriptor().nullLiteral() : modelDescriptor().stringLiteral(text);
    }

    /**
     * Exposes the error responses an operation declares on its decorator map and refreshes the
     * spec-level {@code errorSchemas} list, which covers the operations seen so far. The error
     * type files are written from that list once every operation has been seen, in
     * {@link #postProcessSupportingFileData}, since the class a schema subclasses depends on every
     * status it is declared under.
     */
    private void populateErrorResponses(CodegenOperation op, Map<String, Object> d) {
        if (decidedErrors == null) {
            decidedErrors = new DecidedErrors(
                    stem -> codeNames().statusClassName(stem, errorSuffix()),
                    this::toModelFilename,
                    rootErrorName(errorSuffix()),
                    this::errorTextLiteral);
        }
        d.putAll(decidedErrors.add(op));
        final List<Map<String, Object>> schemas = decidedErrors.schemas();
        additionalProperties.put(ERROR_SCHEMAS, schemas);
        additionalProperties.put("hasErrorSchemas", !schemas.isEmpty());
        additionalProperties.put("markedErrorSchemas", decidedErrors.markedSchemas());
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
            final DecidedPagination paged = pagedBy(op);
            final String name = paged == null ? null : paged.itemModel();
            if (name == null) {
                continue;
            }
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
     *   <li>{@code optionsParamRequired} — true iff any options-eligible
     *       parameter is {@code required} (replaces legacy
     *       {@code vendorExtensions.hasRequiredOptions})</li>
     *   <li>{@code hasOptionsParam} — true iff the operation has any
     *       options-eligible parameter (query/header/form/cookie)</li>
     *   <li>{@code requestBodyKind} — one of {@code "none" | "json" |
     *       "form" | "multipart" | "binary" | "text" | "other"}</li>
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
        final Map<String, Object> d = decoratorMap(op.vendorExtensions, OP_DECORATOR_NS);

        // O1 / O2 — Effective Content-Type and Accept
        // D216: a media range (image/*, */*) is never sent as a Content-Type, so a
        // range declared first defaults the request to application/octet-stream.
        final String effectiveConsumes = effectiveRequestMediaType(op.consumes);
        final String effectiveProduces = effectiveMediaType(op.produces);
        d.put("effectiveConsumes", effectiveConsumes);
        d.put("effectiveConsumesComment", blockCommentText(effectiveConsumes));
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
        final DecidedOperation named = decidedOperation(op);
        d.put("optionsClassName", named.optionsClassName());
        d.put("serverClassName", named.serverClassName());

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

        // O8 — Request-body kind (none/json/form/multipart/binary/text/other)
        final DecidedBody body = decideBody(op);
        d.put("requestBodyKind", body.kind().key());
        d.put("requiredMultipartBody", body.requiredMultipart());
        // The missing-body error names the first required form field, not the Options object.
        d.put("firstRequiredFormParam", body.firstRequiredField());
        d.put("firstRequiredFormParamLiteral", stringLiteralBody(body.firstRequiredField()));

        // F1062 — per-status success variants for multi-2xx operations.
        SuccessResponses.of(
                        op.vendorExtensions.get(MultipleSuccessResponsesRule.X_SUCCESS_RESPONSES),
                        this::successMember,
                        types -> successVariantNames(op, types))
                .writeTo(d, op.returnType);
        completeSuccessResponses(d);

        // Streaming (#114): which stream method, if any, the operation gets.
        populateStreamDecorators(op, d);

        // Pagination (#163): which paged method, if any, the operation gets. The Options pass computes it
        // too, before its file is written; it is a pure function of the operation, so both agree.
        populatePaginationDecorators(op, d);

        // Declared error responses: the status class and schema of each non-2xx response.
        populateErrorResponses(op, d);

        // D168: the headers the success responses declare, read through a typed headers type.
        populateResponseHeaders(op, d, named.typeStem());

        // O10 — Return kind classification

        // Convenience booleans (mirrors the {{#list}}{{#-first}}…{{/-first}}{{/list}} pattern)
        d.put("hasQueryParams", op.queryParams != null && !op.queryParams.isEmpty());
        d.put("hasHeaderParams", op.headerParams != null && !op.headerParams.isEmpty());
        d.put("hasFormParams", op.formParams != null && !op.formParams.isEmpty());
        d.put("hasCookieParams", op.cookieParams != null && !op.cookieParams.isEmpty());
        d.put("hasPathParams", op.pathParams != null && !op.pathParams.isEmpty());
        d.put("hasBodyParam", op.bodyParam != null);
        // Shared HTTP method classification (F838).
        d.put("isIdempotentMethod", named.http().idempotent());

        // Phase 1.7 — signatureArgs: ordered list of method-signature parameters
        // (path / body / options / server) so templates can iterate declaratively
        // instead of the nested {{#queryParams}}{{#-first}}…{{^queryParams}}
        // {{#headerParams}}… separator chain that previously appeared in every
        // language's api template. The auth slot intentionally stays per-template
        // since its type varies per auth method (resolved from the outer
        // {{#authMethods}} scope at render time).
        final DecidedOperation decided = new SharedOperationGenerator(codeNames()).withSignature(
                decidedOperation(op), op, anyRequired, mintsOptionsForEveryOperation(), generatedModelNames());
        decidedOperations.put(op, decided);
        final List<Map<String, Object>> sigArgs = new ArrayList<>();
        final List<Map<String, Object>> sigArgsNoServer = new ArrayList<>();
        for (final DecidedOperation.Argument argument : serverPlacement().place(decided.arguments())) {
            sigArgs.add(signatureArg(argument));
        }
        for (final DecidedOperation.Argument argument : decided.arguments()) {
            if (argument.role() != DecidedOperation.Argument.Role.SERVER) {
                sigArgsNoServer.add(signatureArg(argument));
            }
        }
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

        // Propagate the op decorator reference onto every parameter so templates
        // can read {{vendorExtensions.op.optionsClassName}} from inside a
        // parameter sub-scope (e.g. {{#queryParams}}{{#-first}}…{{/-first}}
        // {{/queryParams}}). JMustache resolves vendorExtensions against the
        // innermost scope only, so without this mirror the op-level decorator
        // is invisible to parameter-scoped template blocks.
        propagateOpDecoratorToParams(op, d);
        op.vendorExtensions.put("decided", new DecidedOperationView(op, d::get)
                .withSignatureType(this::signatureTypeSpelling)
                .withDocSpelling(this::docProseText, this::docBlockText)
                .withDeprecationSpelling(this::deprecationDocText)
                .withLiteralSpelling(this::stringLiteralBody));
        attachDocViews(op);
    }

    /**
     * How the language writes a piece of prose from the document (a summary, a heading) in its
     * documentation comments.
     *
     * @param text the prose
     * @return the prose as it is printed
     */
    protected String docProseText(String text) {
        return text;
    }

    /**
     * How the language writes the text of the deprecation marker in a documentation comment.
     *
     * @param text the text, on one line
     * @return the text as it is printed
     */
    protected String deprecationDocText(String text) {
        return docText().line(text);
    }

    /**
     * How the language writes a value from the document that may run over several lines (an example) in
     * its documentation comments.
     *
     * @param text the value
     * @return the value as it is printed
     */
    protected String docBlockText(String text) {
        return text;
    }

    /**
     * How the language writes the description of a model, a field or an enum member as one line of
     * documentation.
     *
     * @param text the description
     * @return the description as it is printed
     */
    protected String docLineText(String text) {
        return text;
    }

    private DecidedClient clientView(Map<String, Object> data) {
        data.putIfAbsent(DecidedClient.Spelling.KEY, new DecidedClient.Spelling(
                this::headerCommentText, this::moduleDocText, this::manifestDescriptionText, this::tagLineText));
        return DecidedClient.of(data);
    }

    /**
     * How the language writes text of the document in the comment at the head of every file.
     *
     * @param text the text
     * @return the text as it is printed
     */
    protected String headerCommentText(String text) {
        return docText().comment(text, "// ");
    }

    /**
     * How the language writes text of the document in the documentation of its root module.
     *
     * @param text the text
     * @return the text as it is printed
     */
    protected String moduleDocText(String text) {
        return text;
    }

    /**
     * How the language writes text of a tag as one line of the documentation of its API class.
     *
     * @param text the text
     * @return the text as it is printed
     */
    protected String tagLineText(String text) {
        return docText().singleLine(text);
    }

    /**
     * How the language writes the description of the package in its manifest: the one escaper of that format, applied
     * to plain text (D41).
     *
     * @param description the description as plain text on one line, never empty
     * @return the description as it is printed
     */
    protected String manifestDescriptionText(String description) {
        return description;
    }

    /**
     * How the language writes text inside a block comment.
     *
     * @param text the text
     * @return the text as it is printed
     */
    protected String blockCommentText(String text) {
        return text;
    }

    /**
     * An identifier without the mark that lets it be a keyword.
     *
     * @param name the identifier
     * @return the identifier without the mark
     */
    protected String bareIdentifier(String name) {
        return name;
    }

    /**
     * How the language writes the default of a field that may be absent.
     *
     * @param value the default as an expression
     * @return the default of the optional field
     */
    protected String optionalDefaultText(String value) {
        return value;
    }

    /**
     * How the language writes the literal of an enum member inside a runtime type name.
     *
     * @param literal the literal
     * @return the token
     */
    protected String enumWireToken(String literal) {
        return literal;
    }

    private void attachDocViews(CodegenOperation op) {
        DecidedViews.docs(op.vendorExtensions, this::docProseText, this::docBlockText);
        parametersOf(op).forEach(
                param -> DecidedViews.docs(param.vendorExtensions, this::docProseText, this::docBlockText));
    }

    /** Every parameter object of the operation, in each list a template may loop over. */
    private static List<CodegenParameter> parametersOf(CodegenOperation op) {
        final List<List<CodegenParameter>> lists = new ArrayList<>(java.util.Arrays.asList(
                op.allParams, op.queryParams, op.headerParams, op.cookieParams, op.formParams, op.pathParams,
                op.bodyParams));
        if (op.bodyParam != null) {
            lists.add(List.of(op.bodyParam));
        }
        final List<CodegenParameter> parameters = new ArrayList<>();
        for (final List<CodegenParameter> list : lists) {
            if (list != null) {
                list.stream().filter(Objects::nonNull).forEach(parameters::add);
            }
        }
        return parameters;
    }

    /**
     * How the language spells a printed type where it annotates a signature. Most languages annotate
     * with the printed type itself.
     *
     * @param type the printed type
     * @return the annotation
     */
    protected String signatureTypeSpelling(String type) {
        return type;
    }

    /**
     * Where the signatures of the language put the server selector of an operation that declares servers.
     *
     * @return the placement
     */
    protected ServerPlacement serverPlacement() {
        return ServerPlacement.AFTER_REQUIRED_OPTIONS;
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
        final Parameter named = parameter == null
                ? null
                : org.openapitools.codegen.utils.ModelUtils.getReferencedParameter(openAPI, parameter);
        final boolean previous = optionsMemberParameter.get();
        optionsMemberParameter.set(named != null && !"path".equals(named.getIn())
                && !Boolean.TRUE.equals(named.getRequired()));
        final CodegenParameter cp;
        try {
            cp = super.fromParameter(parameter, imports);
        } finally {
            optionsMemberParameter.set(previous);
        }
        if (cp.isPathParam) {
            cp.paramName = codeNames().argumentName(cp.paramName);
        }
        final Parameter resolved = parameter == null
                ? null
                : org.openapitools.codegen.utils.ModelUtils.getReferencedParameter(openAPI, parameter);
        // D169: a parameter's single `example` (with no `examples`) is shown like a named one.
        if (resolved != null && resolved.getExample() != null
                && (resolved.getExamples() == null || resolved.getExamples().isEmpty())) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("summary", "Example");
            entry.put("description", "");
            entry.put("value", DocExamples.render(resolved.getExample()));
            cp.vendorExtensions.put("pluralExamples", new ArrayList<>(List.of(entry)));
        }
        if (resolved != null) {
            Schema<?> declared = resolved.getSchema();
            if (declared == null && resolved.getContent() != null && !resolved.getContent().isEmpty()) {
                declared = resolved.getContent().values().iterator().next().getSchema();
            }
            noteDecidedModels(cp, declared);
        }
        QueryStringEncoding.decide(cp, resolved, openAPI, this::stringLiteralBody);
        if (resolved != null && Boolean.TRUE.equals(resolved.getAllowReserved())) {
            cp.vendorExtensions.put("allowReserved", true);
        }
        // D163: OpenAPI 3.2 `style: cookie`, carried by the 3.2 loader because the parser's
        // style enum has no such value.
        if (cp.isCookieParam && resolved != null && resolved.getExtensions() != null
                && OpenApi32ParserExtension.COOKIE_STYLE.equals(
                        resolved.getExtensions().get(OpenApi32ParserExtension.PARAMETER_STYLE))) {
            cp.style = OpenApi32ParserExtension.COOKIE_STYLE;
            cp.vendorExtensions.put("cookieStyle", true);
            cp.vendorExtensions.remove(OpenApi32ParserExtension.PARAMETER_STYLE);
        }
        return cp;
    }

    /** Names the body argument as a variable the language lets the method use (#366). */
    @Override
    @Nullable
    public CodegenParameter fromRequestBody(
            io.swagger.v3.oas.models.parameters.RequestBody body, Set<String> imports, String bodyParameterName) {
        final CodegenParameter cp = super.fromRequestBody(body, imports, bodyParameterName);
        /* A body whose media types declare no schema has no parameter. */
        if (cp == null) {
            return null;
        }
        cp.paramName = codeNames().argumentName(cp.paramName);
        PositionalParts.stampBody(cp, body, openAPI);
        return cp;
    }

    /**
     * An ordered multipart body has no media type here, because the base class takes every multipart body apart into
     * form fields and this one is a single list of unnamed parts (D287).
     */
    @Override
    @Nullable
    protected String getContentType(io.swagger.v3.oas.models.parameters.RequestBody requestBody) {
        return PositionalParts.isOrderedBody(requestBody, openAPI) ? null : super.getContentType(requestBody);
    }

    /** Keeps on a parameter the models its decided type names, which are the models its file imports. */
    private void noteDecidedModels(final CodegenParameter parameter, @Nullable final Schema<?> schema) {
        final SharedModelGenerator.Result decided = sharedModels();
        if (decided == null || schema == null) {
            return;
        }
        parameter.vendorExtensions.put(
                "decidedModels", modelNamesOf(decided, operationTypes(decided).resolve(schema).ref()));
    }

    /**
     * The class names of the models the decided type of a parameter or a form field names, through
     * containers at any depth, sorted.
     *
     * @param parameter the parameter
     * @return the names, empty when the type names no model
     */
    @SuppressWarnings("unchecked")
    protected static Set<String> decidedModels(final CodegenParameter parameter) {
        final Object names = parameter.vendorExtensions.get("decidedModels");
        return names == null ? Collections.emptySet() : Collections.unmodifiableSet((Set<String>) names);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public CodegenParameter fromFormProperty(String name, Schema propertySchema, Set<String> imports) {
        final CodegenParameter cp = super.fromFormProperty(name, propertySchema, imports);
        noteDecidedModels(cp, propertySchema);
        return cp;
    }

    /** Decides how each field of a form or multipart body is written (D164, D165, D166). */
    @Override
    public List<CodegenParameter> fromRequestBodyToFormParameters(
            io.swagger.v3.oas.models.parameters.RequestBody body, Set<String> imports) {
        final Set<String> previous = formFieldNames.get();
        formFieldNames.set(fieldsOf(body));
        final List<CodegenParameter> params;
        try {
            params = super.fromRequestBodyToFormParameters(body, imports);
        } finally {
            formFieldNames.set(previous);
        }
        FormFieldEncoding.decide(openAPI, body, params);
        addPartOptions(params, imports);
        return params;
    }

    /**
     * The names of the fields of a form body. A form field is a member of the options type of its
     * operation, required or not, never an argument of the generated method.
     */
    private Set<String> fieldsOf(io.swagger.v3.oas.models.parameters.RequestBody body) {
        final Set<String> optional = new HashSet<>();
        if (body == null || body.getContent() == null) {
            return optional;
        }
        for (final io.swagger.v3.oas.models.media.MediaType media : body.getContent().values()) {
            Schema<?> schema = media.getSchema() == null ? null : ModelUtils.getReferencedSchema(openAPI, media.getSchema());
            if (schema == null || schema.getProperties() == null) {
                continue;
            }
            optional.addAll(schema.getProperties().keySet());
        }
        return optional;
    }

    /**
     * Gives a multipart part the optional string arguments its Encoding Object asks for (D297, D298): the
     * content type to choose among the several the encoding lists, and the value of each part header whose
     * schema fixes none. They are parameters of the Options type only; no wire list reads them. A name that
     * another field of the body already has takes a number.
     */
    private void addPartOptions(List<CodegenParameter> params, Set<String> imports) {
        final Set<String> taken = new HashSet<>();
        for (final CodegenParameter field : params) {
            taken.add(field.paramName);
        }
        for (final CodegenParameter part : params) {
            if (part.vendorExtensions == null) {
                continue;
            }
            if (part.vendorExtensions.get("partChoices") != null) {
                part.vendorExtensions.put("partTypeOption",
                        partOption(part.baseName + "_content_type", "The content type of the "
                                + part.baseName + " part, one of those its encoding declares.", taken, imports));
            }
            final Object variable = part.vendorExtensions.get("partVariableHeaders");
            if (variable instanceof List) {
                final List<Map<String, Object>> options = new ArrayList<>();
                for (final Object row : (List<?>) variable) {
                    final String name = String.valueOf(((Map<?, ?>) row).get("name"));
                    final Map<String, Object> option = new LinkedHashMap<>();
                    option.put("name", name);
                    option.put("param", partOption(
                            part.baseName + "_" + Regexes.replaceAll(name, "[^0-9A-Za-z]+", "_"),
                            "The value of the " + name + " header of the " + part.baseName + " part.",
                            taken, imports));
                    options.add(option);
                }
                part.vendorExtensions.put("partHeaderOptions", options);
            }
        }
    }

    private CodegenParameter partOption(String wireName, String description,
            Set<String> taken, Set<String> imports) {
        final io.swagger.v3.oas.models.parameters.QueryParameter query =
                new io.swagger.v3.oas.models.parameters.QueryParameter();
        query.setName(wireName);
        query.setDescription(description);
        query.setRequired(false);
        query.setSchema(new io.swagger.v3.oas.models.media.StringSchema());
        final CodegenParameter option = fromParameter(query, imports);
        option.isQueryParam = false;
        option.isFormParam = false;
        option.vendorExtensions = new HashMap<>();
        option.vendorExtensions.put("partOption", true);
        computeDocType(option, true);
        final String base = option.paramName;
        int number = 1;
        while (!taken.add(option.paramName)) {
            number++;
            option.paramName = base + number;
        }
        return option;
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
        final Object decided = p.vendorExtensions.get("decided");
        return decided instanceof DecidedParameter decidedParameter && decidedParameter.queryRequiredNullable();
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
        final Object decorator = op.vendorExtensions.get("op");
        final boolean required = decorator instanceof Map
                && Boolean.TRUE.equals(((Map<?, ?>) decorator).get("optionsParamRequired"));
        for (final List<CodegenParameter> params :
                Arrays.asList(op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            if (params == null) {
                continue;
            }
            for (final CodegenParameter p : params) {
                final Object d = p.vendorExtensions.get("param");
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
     * </ul>
     *
     * <p>How the parameter is written into a request is decided by {@link DecidedParameter} and attached as
     * {@code {{vendorExtensions.decided}}}.
     */
    @SuppressWarnings("unchecked")
    protected void populateParameterDecorators(CodegenParameter param) {
        if (param == null) {
            return;
        }
        final Map<String, Object> d = decoratorMap(param.vendorExtensions, PARAM_DECORATOR_NS);

        // P6 — Plural examples (mirror of vendorExtensions.pluralExamples)
        List<Map<String, Object>> examples = Collections.emptyList();
        if (param.examples != null && !param.examples.isEmpty()) {
            examples = DocExamples.named(param.examples);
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

        param.vendorExtensions.put("decided", DecidedParameter.of(
                param, typeMapping.get("string"), accessorName(param.paramName), isOpenApi32Document())
                .withDocLine(this::docLineText)
                .withSyntax(parameterSyntax()));

        // D164: allowReserved on a form-urlencoded field through its Encoding Object.
        final boolean allowReserved = Boolean.TRUE.equals(param.vendorExtensions.get("allowReserved"));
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
        d.put("partNested", partEncoded ? param.vendorExtensions.get(PositionalParts.NESTED) : null);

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

        // An inline type expression (a map of maps, say) names no class, so a class-only decorator is skipped.
        d.put("complexTypeIsInline", isInlineTypeExpression(property.complexType));
        // Mirror the flag onto the item's OWN decorator namespace. The array
        // @Type block renders inside the {{#items}} scope, and JMustache stops
        // walking the context chain at the (non-null) item.vendorExtensions map
        // — so a flag that lives only on the parent property is invisible there.
        if (property.items != null) {
            final Map<String, Object> itemDeco =
                    decoratorMap(property.items.vendorExtensions, PROP_DECORATOR_NS);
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
    private static DecidedBody decideBody(CodegenOperation op) {
        return DecidedBody.of(op, effectiveMediaType(op.consumes));
    }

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
     * How this language writes the arguments of an operation's signature. Templates read a form as
     * {@code {{{decidedSlot.slotText.<form>}}}} inside a loop over the signature arguments.
     *
     * @return the forms this language declares, none by default
     */
    protected ArgumentSyntax argumentSyntax() {
        return new ArgumentSyntax();
    }

    /**
     * How this language writes a parameter where the text depends on whether it may be absent or
     * null. Templates read a form as {@code {{{vendorExtensions.decided.paramText.<form>}}}}.
     *
     * @return the forms this language declares, none by default
     */
    protected PresenceSyntax parameterSyntax() {
        return new PresenceSyntax();
    }

    /**
     * How this language writes a model property where the text depends on whether it may be absent
     * or null. Templates read a form as {@code {{{fieldText.<form>}}}} in a loop over decided
     * fields, and as {@code {{{vendorExtensions.presence.fieldText.<form>}}}} in a loop over properties.
     *
     * @return the forms this language declares, none by default
     */
    protected PresenceSyntax fieldSyntax() {
        return new PresenceSyntax();
    }

    /** A decided argument under the keys the templates read it by. */
    private Map<String, Object> signatureArg(DecidedOperation.Argument argument) {
        final String kind = argument.role().key();
        final TypeRef type = argument.type();
        final Map<String, Object> m = new HashMap<>();
        m.put("kind", kind);
        m.put("isPath", "path".equals(kind));
        m.put("isBody", "body".equals(kind));
        m.put("isOptions", "options".equals(kind));
        m.put("isServer", "server".equals(kind));
        m.put("decidedSlot", new DecidedArgumentSlot(kind)
                .withSignatureType(m, this::signatureTypeSpelling)
                .withSyntax(argumentSyntax()));
        m.put("paramName", argument.name());
        m.put("dataType", type == null ? null : type.text());
        m.put("nullable", argument.optional());
        m.put("isNullable", argument.nullable());
        return m;
    }

    /**
     * Describes a regex-based post-processing fixup applied to
     * generated files that match a given extension.
     */
    public static class FileContentFixup {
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

        /**
         * A fixup that replaces a fixed text, which needs no regular expression.
         *
         * @param extension the file extension to match
         * @param text the text to find
         * @param replacement the text to put in its place
         * @return the fixup
         */
        public static FileContentFixup literal(String extension, String text, String replacement) {
            return new FileContentFixup(
                    extension, Pattern.compile(text, Pattern.LITERAL), Matcher.quoteReplacement(replacement)) {
                @Override
                String apply(String content) {
                    return content.replace(text, replacement);
                }
            };
        }

        /** Applies the fixup to the text of a file. */
        String apply(String content) {
            return pattern.matcher(content).replaceAll(replacement);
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

    /**
     * Returns {@code true} if primitive and mapped-type imports
     * should be removed from the operation import list during
     * {@link #postProcessOperationsWithModels}. Used by Dart.
     * Default is {@code false}.
     */
    protected boolean filtersOperationImports() {
        return false;
    }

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
                && Regexes.matches(p.baseType, "^[A-Z]\\w*$")) {
            types.add(p.baseType);
        }
        if (p.items != null
                && p.items.baseType != null
                && !languageSpecificPrimitives.contains(p.items.baseType)
                && Regexes.matches(p.items.baseType, "^[A-Z]\\w*$")) {
            types.add(p.items.baseType);
        }
    }

    /**
     * Puts the default User-Agent of the client, {@code <name>/<version> (<language>)}, and its product
     * name alone, where the templates read them. The runtime joins the product name with the public version
     * constant of the SDK, so the version is written once (D409).
     *
     * @param name the name of the package as its registry knows it
     * @param version the version of the package
     */
    protected final void putUserAgentDefault(String name, String version) {
        final String generator = getName();
        final String language = generator.endsWith("-plus")
                ? generator.substring(0, generator.length() - "-plus".length())
                : generator;
        additionalProperties.put("userAgentProduct", name);
        additionalProperties.put("userAgentDefault", name + "/" + version + " (" + language + ")");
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
     * Escapes a media type for the inside of a string literal written with the language's own quote. The
     * stock generator calls this for each declared request and response media type and for nothing else, so
     * a quote, a backslash or a {@code $} in a media type reaches every template and view escaped (D40).
     */
    @Override
    public final String escapeQuotationMark(String input) {
        return stringLiteralBody(input, getQuoteChar());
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
        if (openAPI != null) {
            KeepTitledSchemasApartRule.clear(openAPI, LOGGER);
        }
        VersionedSchemas.install(openAPI);
        if (openAPI != null && openAPI.getComponents() != null
                && openAPI.getComponents().getSchemas() != null) {
            liftInlineEnumsOfComponentContainers(openAPI.getComponents().getSchemas());
            reserveOperationTypeNames(openAPI);
            flattenWrapperChains(openAPI.getComponents().getSchemas());
            mergeScalarAllOf(openAPI.getComponents().getSchemas());
            DiscriminatorWiring.deriveMappings(openAPI.getComponents().getSchemas());
            if (threeStateOptional) {
                partialSchemas = RequestBodyReach.patchSchemaNames(openAPI);
                // Both hold the set by value, and a rule that ran before this point may have built them.
                pipelineInput = null;
                sharedResult = null;
            }
            assignUniqueModelNames(openAPI.getComponents().getSchemas().keySet());
        }
        if (openAPI != null) {
            inlineSecuritySchemeReferences(openAPI);
            mergeTagsOfOneApi(openAPI);
        }
        super.preprocessOpenAPI(openAPI);
        if (openAPI == null) {
            return;
        }
        io.github.mridang.codegen.SpecWarnings.failWhenStrict(openAPI,
                Boolean.getBoolean(io.github.mridang.codegen.SpecWarnings.STRICT_PROPERTY), LOGGER);
        SpecProse.unescape(openAPI);
    }

    /**
     * Gives each server and parameter of an operation an extension map of its own. The base class hands
     * the map of the document's server or parameter to every operation that inherits it from its path, so
     * the decided call that is put on one operation's server would otherwise be put on its siblings'.
     */
    static void giveServersAndParametersTheirOwnExtensions(final CodegenOperation op) {
        if (op.servers != null) {
            for (final CodegenServer server : op.servers) {
                if (server != null && server.vendorExtensions != null) {
                    server.vendorExtensions = new HashMap<>(server.vendorExtensions);
                }
            }
        }
        for (final List<CodegenParameter> params : Arrays.asList(
                op.allParams, op.pathParams, op.queryParams, op.headerParams, op.cookieParams, op.formParams)) {
            if (params == null) {
                continue;
            }
            for (final CodegenParameter param : params) {
                if (param != null && param.vendorExtensions != null) {
                    param.vendorExtensions = new HashMap<>(param.vendorExtensions);
                }
            }
        }
    }

    /**
     * Gives the operations of tags that name one API class the first of those tags. A document that has
     * both brand_protection and Brand Protection would otherwise get two groups of the one class
     * BrandProtectionApi, which is two accessors of one name on the client.
     */
    void mergeTagsOfOneApi(final OpenAPI openAPI) {
        if (openAPI.getPaths() == null) {
            return;
        }
        final Map<String, String> firstTagOfApi = new HashMap<>();
        for (final PathItem item : openAPI.getPaths().values()) {
            for (final Operation operation : item.readOperations()) {
                if (operation.getTags() == null) {
                    continue;
                }
                final List<String> merged = new ArrayList<>();
                for (final String tag : operation.getTags()) {
                    final String canonical = firstTagOfApi.computeIfAbsent(toApiName(sanitizeTag(tag)), api -> tag);
                    if (!merged.contains(canonical)) {
                        merged.add(canonical);
                    }
                }
                operation.setTags(merged);
            }
        }
    }

    /**
     * Turns a component that is an {@code allOf} of scalars of one type (a string that also refers to a
     * timestamp string) into that scalar. It declares no property of its own, so it would otherwise be an
     * empty object where the wire holds a string, and a data class with no parameter in Kotlin.
     */
    @SuppressWarnings("rawtypes")
    static void mergeScalarAllOf(final Map<String, Schema> components) {
        for (final Map.Entry<String, Schema> entry : new ArrayList<>(components.entrySet())) {
            final Schema<?> merged = scalarOfAllOf(entry.getValue(), components, new HashSet<>());
            if (merged != null && entry.getValue() != null && entry.getValue().getAllOf() != null) {
                if (merged.getDescription() == null) {
                    merged.setDescription(entry.getValue().getDescription());
                }
                entry.setValue(merged);
            }
        }
    }

    /** The scalar the {@code allOf} of a schema comes to, or null when a branch is no scalar of that type. */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema<?> scalarOfAllOf(
            @Nullable final Schema<?> schema, final Map<String, Schema> components, final Set<String> seen) {
        if (schema == null || schema.getAllOf() == null || schema.getAllOf().isEmpty()
                || schema.getProperties() != null || schema.getOneOf() != null || schema.getAnyOf() != null
                || schema.getDiscriminator() != null || schema.getAdditionalProperties() != null) {
            return null;
        }
        final Schema<?> merged = new Schema<>();
        for (final Object branch : schema.getAllOf()) {
            Schema<?> part = (Schema<?>) branch;
            if (part.get$ref() != null) {
                final String name = ModelUtils.getSimpleRef(part.get$ref());
                if (!seen.add(name)) {
                    return null;
                }
                final Schema<?> target = components.get(name);
                part = target != null && target.getAllOf() != null ? scalarOfAllOf(target, components, seen) : target;
            }
            if (part == null || part.getAllOf() != null || part.getProperties() != null || part.getOneOf() != null
                    || part.getAnyOf() != null || part.getAdditionalProperties() != null
                    || part.getDiscriminator() != null || part.get$ref() != null) {
                return null;
            }
            final String type = part.getType();
            if (!"string".equals(type) && !"integer".equals(type) && !"number".equals(type)
                    && !"boolean".equals(type)) {
                return null;
            }
            if (merged.getType() != null && !merged.getType().equals(type)) {
                return null;
            }
            merged.setType(type);
            if (part.getFormat() != null) {
                merged.setFormat(part.getFormat());
            }
            if (part.getEnum() != null && merged.getEnum() == null) {
                ((Schema) merged).setEnum(new ArrayList<Object>(part.getEnum()));
            }
            if (part.getPattern() != null) {
                merged.setPattern(part.getPattern());
            }
            if (part.getMinLength() != null) {
                merged.setMinLength(part.getMinLength());
            }
            if (part.getMaxLength() != null) {
                merged.setMaxLength(part.getMaxLength());
            }
            if (part.getMinimum() != null) {
                merged.setMinimum(part.getMinimum());
            }
            if (part.getMaximum() != null) {
                merged.setMaximum(part.getMaximum());
            }
            if (part.getDescription() != null && merged.getDescription() == null) {
                merged.setDescription(part.getDescription());
            }
            if (Boolean.TRUE.equals(part.getNullable())) {
                merged.setNullable(true);
            }
        }
        return merged.getType() == null ? null : merged;
    }

        /** Puts the decided doc text of an operation where the templates read it. */
    private void applyDecidedDocs(CodegenOperation op) {
        if (op == null) {
            return;
        }
        final DecidedOperation.Docs docs = decidedOperation(op).docs();
        op.summary = docs.summary();
        op.notes = docs.notes();
        op.unescapedNotes = docs.unescapedNotes();
        final List<CodegenParameter> documented = new ArrayList<>();
        for (final List<CodegenParameter> params : Arrays.asList(
                op.allParams, op.pathParams, op.queryParams, op.headerParams, op.cookieParams, op.formParams)) {
            if (params != null) {
                documented.addAll(params);
            }
        }
        if (op.bodyParam != null) {
            documented.add(op.bodyParam);
        }
        for (final CodegenParameter p : documented) {
            if (p != null) {
                p.description = SharedOperationGenerator.docText(p.description);
                p.unescapedDescription = SharedOperationGenerator.docText(p.unescapedDescription);
            }
        }
        if (op.responses != null) {
            op.responses.stream().filter(Objects::nonNull)
                    .forEach(r -> r.message = SharedOperationGenerator.docText(r.message));
        }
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
        final BuildPosition here = position.here();
        final boolean outermost = here.propertyDepth == 0;
        if (outermost) {
            forgetCachedProperties();
        }
        here.propertyDepth++;
        here.namingProperty = outermost;
        if (outermost) {
            here.propertyNamed = false;
        }
        CodegenProperty property;
        try {
            property = super.fromProperty(name, p, required, schemaIsFromAdditionalProperties);
        } finally {
            here.propertyDepth--;
            here.namingProperty = false;
        }
        if (outermost && !here.propertyNamed) {
            property = resolveCachedPropertyName(name, property);
        }
        DocExamples.captureForProperty(property, p);
        applyConstAsSingleValueEnum(property, p);
        resolveEnumOfProperty(property, p);
        captureRefSiblingDefault(property, p);
        EnumPropertyDefaults.recordDefaultWire(property, p);
        if (p != null && isNullableContainer(p)) {
            markNullableContainer(property, p);
        }
        if (property.isContainer) {
            /* D225: an array or map default is a real default, unlike the empty collection
             * some languages hand back for every container. An element that is an inline enum
             * needs the codegen property to name its member, so it is rendered here. */
            final String literal = schemaDefaults.containerDefault(p, property);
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
            if (union != null && value != null && SchemaDefaults.isUnion(union)) {
                final String literal = schemaDefaults.unionDefault(union, value, property.dataType);
                if (literal != null) {
                    property.defaultValue = literal;
                    property.vendorExtensions.put("unionDefault", true);
                } else {
                    /* A value that matches no branch, or several, is no default (D235): the scalar the
                     * base class read from the union would not be a value of the union's type. */
                    property.defaultValue = null;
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
        return SchemaDefaults.isUnion(resolved);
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
            if (only instanceof Schema<?> schema) {
                ref = schema.get$ref();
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
            final String declaredMember = declaredMemberName(refName, wire);
            property.vendorExtensions.put("siblingDefaultEnumVar",
                    declaredMember != null ? declaredMember : enumMemberName(target, wire, "String"));
        }
    }

    /**
     * The name the enum model declares for the member of a wire value, or null when the shared tree
     * holds no such enum. A default names the constant the enum declares, so it reads the declared name
     * and not the one {@link #toEnumVarName} gives a member outside the models (which escapes a member
     * that is a reserved word, such as {@code default}, though the declaration does not).
     */
    @Nullable
    private String declaredMemberName(final String component, final String wire) {
        final SharedModelGenerator.Result shared = sharedModels();
        if (shared == null) {
            return null;
        }
        final DecidedModel enumeration = shared.models().get(ModelId.of(component));
        if (enumeration == null) {
            return null;
        }
        for (final DecidedModel.Member member : enumeration.members()) {
            if (wire.equals(member.wire())) {
                return member.name();
            }
        }
        return null;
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
     * The enumVars key a language's enum declaration prints as the member's identifier. Most languages
     * declare {@code name}; a language that declares another spelling overrides this, or declares
     * it in its model descriptor.
     */
    protected String enumMemberIdentifierKey() {
        final ModelDescriptor descriptor = modelDescriptor();
        return descriptor.enumMemberSpelling() == ModelDescriptor.EnumMemberSpelling.LOWER_CASE
                ? "nameLowercase" : "name";
    }

    /** The identifier of the member whose wire value equals {@code wire} under the property's kind, or null. */
    @SuppressWarnings("unchecked")
    @Nullable
    private String enumMemberForWireValue(final CodegenProperty prop, final String wire) {
        if (prop.allowableValues == null) {
            return null;
        }
        final List<EnumVarMap> members;
        if (prop.allowableValues.get("enumVars") instanceof List) {
            members = (List<EnumVarMap>) prop.allowableValues.get("enumVars");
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
        nameStreamTwins(objs);
        paginationDetector.capture(allModels);
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations != null) {
            final String classname = (String) operations.get("classname");
            if (classname != null) {
                operations.put("clientPropertyName", codeNames().clientPropertyName(
                        classname, getVarCasing()::apply, this::isReservedWord, this::escapeReservedWord));
                // The accessor suffix of the client interface (getPet): the property name with
                // its first letter upper-cased, computed here because a template cannot do it.
                operations.put(
                        "clientAccessorSuffix", codeNames().clientAccessorSuffix(classname, getVarCasing()::apply));
                operations.put("apiInterfaceName", interfaceName(classname));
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
                ops.forEach(this::applyDecidedDocs);
            }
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
                    if (op.authMethods != null && op.vendorExtensions != null) {
                        @SuppressWarnings("unchecked")
                        final List<Map<String, Object>> order = (List<Map<String, Object>>)
                                decoratorMap(op.vendorExtensions, OP_DECORATOR_NS).get("securitySchemeOrder");
                        op.authMethods = SecurityRequirements.inSchemeOrder(op.authMethods, order);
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
            objs.put("hasAnySecurityNoneOp", anySecurityNoneOp);
            if (ops != null) {
                final Set<String> declared = new HashSet<>();
                ops.forEach(op -> decideOperationMetadata(op, declared.add(op.operationId)));
            }
            objs.getOperations().put("decided", DecidedClient.of(objs.getOperations(), objs, additionalProperties));
            if (ops != null) {
                enrichOperationServers(ops, operations);
                generateOptionsFilesForOps(ops, objs);
                // Gap BD: surface plural examples on parameters for docstrings
                for (final CodegenOperation op : ops) {
                    DocExamples.captureForParameters(op.allParams);
                    DocExamples.captureForParameters(op.pathParams);
                    DocExamples.captureForParameters(op.queryParams);
                    DocExamples.captureForParameters(op.headerParams);
                    DocExamples.captureForParameters(op.cookieParams);
                    DocExamples.captureForParameters(op.formParams);
                    if (op.bodyParam != null) {
                        DocExamples.captureForParameters(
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
                    if (op.formParams != null) {
                        for (final CodegenParameter part : op.formParams) {
                            populateParameterDecoratorsForList(partOptionsOf(part));
                        }
                    }
                    populateParameterDecoratorsForList(op.cookieParams);
                    populateParameterDecoratorsForList(op.bodyParams);
                    if (op.bodyParam != null) {
                        populateParameterDecorators(op.bodyParam);
                    }
                    stampOptionsNullable(op);
                }
                writeResponseHeadersFiles(ops);
            }
            if (ops != null) {
                applyCentralOperationImports(objs, allModels, ops);
            }
            putErrorSchemaImports(objs, ops);
            putPaginationImports(objs, ops);
            putPagedOperationFlags(objs, ops);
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
        final Set<String> known = modelClassNames(allModels);
        final SharedOperationGenerator generator = new SharedOperationGenerator(codeNames());
        final List<DecidedOperation> decided = new ArrayList<>();
        for (final CodegenOperation op : ops) {
            final DecidedOperation withModels = generator.withModels(decidedOperation(op), op, known,
                    decidedModelsOf(op));
            decidedOperations.put(op, withModels);
            decided.add(withModels);
        }
        final List<Map<String, String>> imports = SharedOperationGenerator.imports(
                Objects.requireNonNullElse(
                        (List<Map<String, String>>) objs.get("imports"), List.<Map<String, String>>of()),
                decided, known, importMapping(), this::toModelImport);
        objs.put("imports", imports);
    }

    /** The list {@link #modelClassNames} last read, compared by identity, and the class names it holds. */
    @Nullable private List<ModelMap> namedModels;
    private int namedModelsSize = -1;
    private Set<String> modelClassNames = Set.of();

    /**
     * The class names of every generated model. Upstream hands over the same list for every tag, so the
     * names are collected once and collected again only for another list or one that grew.
     *
     * @param allModels the models of the document, or null
     * @return the class names, which the caller only reads
     */
    @SuppressWarnings("ReferenceEquality")
    protected final Set<String> modelClassNames(@Nullable final List<ModelMap> allModels) {
        if (allModels == null) {
            return Set.of();
        }
        if (allModels != namedModels || allModels.size() != namedModelsSize) {
            final Set<String> names = new HashSet<>();
            for (final ModelMap modelMap : allModels) {
                final CodegenModel model = modelMap.getModel();
                if (model != null && model.classname != null) {
                    names.add(model.classname);
                }
            }
            namedModels = allModels;
            namedModelsSize = allModels.size();
            modelClassNames = Collections.unmodifiableSet(names);
        }
        return modelClassNames;
    }

    /**
     * The class names of the models the decided types of an operation name beyond its return type: the
     * members of its success union that are containers of models.
     */
    private Set<String> decidedModelsOf(final CodegenOperation op) {
        final Set<String> names = new TreeSet<>();
        final Object recorded = op.vendorExtensions.get(MultipleSuccessResponsesRule.X_SUCCESS_RESPONSES);
        if (recorded instanceof List<?>) {
            for (final Object row : (List<?>) recorded) {
                /* A member that is a model itself is imported or qualified by the language's template. */
                final SuccessResponses.Member member = successMember(String.valueOf(((Map<?, ?>) row).get("ref")));
                if (!member.isModel()) {
                    names.addAll(member.models());
                }
            }
        }
        return names;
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
            // The stream method of a mixed operation takes the Options class of its buffered method.
            if (streamTwinPlains.containsKey(op)) {
                continue;
            }
            // Whether any Options-class field is required is exposed to
            // templates via the operation decorator's
            // {@code vendorExtensions.op.optionsParamRequired} flag (populated
            // by {@link #populateOperationDecorators}). Templates use it to
            // drop the trailing {@code ?} / {@code = nil} sigil and force the
            // caller to pass an Options instance (compile-time check).
            final String className =
                    decidedOperation(op).optionsClassName();
            final String content = generateOptionsFileContent(op, optionsParams, className);
            if (content == null) {
                continue;
            }
            final String filePath = getOptionsFilePath(op.operationId, className);
            writeCleanFile(filePath, content);

            final Map<String, String> meta = new HashMap<>();
            meta.put("optionsClassName", className);
            accumulatedOptionsFiles.add(meta);

            final Map<String, String> importMeta = new HashMap<>();
            importMeta.put("optionsClassName", className);
            importMeta.put("optionsFileName", codeNames().fileName(className));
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
        if (imports != null) {
            imports.removeIf(imp -> !SharedOperationGenerator.importsType(imp.get("import")));
        }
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
     * sets may differ and are never merged. A language that declares these types
     * beside the operation's server type, and not inside it, prints
     * {@code serverVariantTypeName} and {@code serverEnumTypeName}, which start
     * with the name of the server type. Each enum is also listed once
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
            typeDef.put("serverTypeName", decidedOperation(op).serverClassName());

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
                        CodeNames.serverVariantName(server.description, i, variantNames, plainTypeNames);
                variantNames.add(variantName);
                variant.put("variantName", variantName);
                variant.put("serverVariantTypeName", typeDef.get("serverTypeName") + variantName);
                variant.put("url", server.url);
                variant.put("urlLiteral", stringLiteralBody(server.url));
                variant.put("description", server.description);
                variant.put("descriptionBlock",
                        server.description == null ? null : docBlockText(server.description));
                variant.put("descriptionDoc",
                        server.description == null ? null : docProseText(server.description));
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
                        varMap.put("nameLiteral", stringLiteralBody(v.name));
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
                            varMap.put("serverEnumTypeName", typeDef.get("serverTypeName") + enumTypeName);
                            final List<Map<String, String>> enumVals = new ArrayList<>();
                            for (final String e : v.enumValues) {
                                final Map<String, String> ev = new HashMap<>();
                                ev.put("name", CodeNames.serverEnumConstantName(e));
                                ev.put("value", e);
                                ev.put("literal", modelDescriptor().stringLiteral(e));
                                enumVals.add(ev);
                            }
                            EnumMembers.dedupe(enumVals, "name");
                            for (final Map<String, String> ev : enumVals) {
                                ev.put("constantName", serverEnumMemberName(String.valueOf(ev.get("name"))));
                            }
                            // Precomputed lowercase form so templates can use
                            // {{nameLowercase}} instead of invoking
                            // {{#lambda.lowercase}}{{name}}{{/lambda.lowercase}}.
                            for (final Map<String, String> ev : enumVals) {
                                ev.put("nameLowercase", String.valueOf(ev.get("name")).toLowerCase(Locale.ROOT));
                                ev.put("identifierPart", Regexes.replaceAll(String.valueOf(ev.get("name")), "[^A-Za-z0-9]", ""));
                            }
                            varMap.put("enumValues", enumVals);
                            final Map<String, Object> serverEnum = new HashMap<>(varMap);
                            serverEnum.put("typeName", enumTypeName);
                            serverEnum.put("variantName", variantName);
                            serverEnum.put("decided", DecidedClient.row(additionalProperties, serverEnum));
                            serverEnums.add(serverEnum);
                        }
                        varMap.put("variableType", hasEnum
                                ? String.valueOf(varMap.get("serverEnumTypeName"))
                                : typeMapping.getOrDefault("string", "string"));
                        varMap.put("variableValueSuffix", hasEnum ? serverEnumValueSuffix() : "");
                        varMap.put("variableLocalType", hasEnum
                                ? String.valueOf(varMap.get("enumTypeName"))
                                : typeMapping.getOrDefault("string", "string"));
                        varMap.put("decided", DecidedClient.row(additionalProperties, varMap));
                        vars.add(varMap);
                    }
                    variant.put("serverVariables", vars);
                }
                variant.put("decided", DecidedClient.row(additionalProperties, variant));
                variants.add(variant);
            }
            typeDef.put("variants", variants);
            typeDef.put("serverEnums", serverEnums);
            serverTypeDefs.add(typeDef);
        }

        operations.put("serverTypeDefs", serverTypeDefs);
        operations.put("hasServerTypeDefs", !serverTypeDefs.isEmpty());
    }

    /**
     * The list of values a server variable allows, as this language writes it. A variable with no
     * enum gets the spelling of the empty list. Templates print it as {@code varEnumValuesLiteral}.
     *
     * @param values the declared values in document order, empty when the variable has no enum
     * @return the complete list expression
     */
    protected String serverEnumValuesLiteral(List<String> values) {
        return values.stream()
                .map(value -> modelDescriptor().stringLiteral(value))
                .collect(Collectors.joining(", ", "[", "]"));
    }

    /** What this language appends to a server variable of an enum type to read its string. */
    protected String serverEnumValueSuffix() {
        return "";
    }

    /** How this language writes the constant of one admitted value of a server variable. */
    protected String serverEnumMemberName(String name) {
        return name;
    }

    /** How this language writes its client-side validator. */
    protected ConstraintSyntax constraintSyntax() {
        return ConstraintSyntax.declare();
    }

    /** Puts a non-blank tag carrier value under {@code key}, HTML entities decoded. */
    private static void putTagCarrier(
            final Tag tag, final String carrier, final String key, final Map<String, Object> operations) {
        final Object value = tag.getExtensions() == null ? null : tag.getExtensions().get(carrier);
        if (value instanceof String string && !string.isBlank()) {
            operations.put(key, SpecProse.unescape(string.trim()));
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
        noteResponseHeaderSchemas(resolved);
        try {
            return fromPrimaryResponse(responseCode, response, resolved);
        } finally {
            position.here().responseHeaderSchemas.clear();
        }
    }

    private CodegenResponse fromPrimaryResponse(
            final String responseCode, final ApiResponse response, @Nullable final ApiResponse resolved) {
        final ApiResponse copy = primaryFirst(resolved);
        return super.fromResponse(responseCode, copy == null ? response : copy);
    }

    /**
     * Types the return value of an operation from the primary media type of its success response
     * (D261), as {@link #fromResponse} types the response itself. Upstream reads the first declared
     * media type here too, so a response that declares a text or XML type before its JSON type gave a
     * method the type of a body no SDK decodes for it (#816).
     */
    @Override
    @SuppressWarnings("rawtypes")
    protected void handleMethodResponse(
            final Operation operation,
            final Map<String, Schema> schemas,
            final CodegenOperation op,
            final ApiResponse methodResponse,
            final Map<String, String> schemaMappings) {
        final ApiResponse copy = primaryFirst(
                org.openapitools.codegen.utils.ModelUtils.getReferencedApiResponse(openAPI, methodResponse));
        super.handleMethodResponse(operation, schemas, op, copy == null ? methodResponse : copy, schemaMappings);
    }

    /**
     * A copy of a response whose primary media type is declared first, or null when it already is, or
     * when the response declares at most one media type.
     */
    @Nullable
    private static ApiResponse primaryFirst(@Nullable final ApiResponse resolved) {
        if (resolved == null || resolved.getContent() == null || resolved.getContent().size() <= 1) {
            return null;
        }
        final List<String> types = new ArrayList<>(resolved.getContent().keySet());
        final int primary = MediaTypeVariants.primaryIndex(types);
        if (primary == 0) {
            return null;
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
        return copy;
    }

    /**
     * Gives every operation that declares no {@code operationId} the id the generator derives from its
     * path and method (#799). The success union, the methods of the other request media types and the
     * methods of the other response media types are all named from the id before an operation is built,
     * and read the text {@code null} when it is still absent.
     *
     * @param openAPI the document, whose unnamed operations get their id
     */
    private void nameUnnamedOperations(final OpenAPI openAPI) {
        if (openAPI.getPaths() == null) {
            return;
        }
        for (final Map.Entry<String, io.swagger.v3.oas.models.PathItem> path : openAPI.getPaths().entrySet()) {
            if (path.getValue() == null) {
                continue;
            }
            for (final Map.Entry<io.swagger.v3.oas.models.PathItem.HttpMethod, Operation> op :
                    path.getValue().readOperationsMap().entrySet()) {
                final String declared = op.getValue().getOperationId();
                if (declared == null || declared.isBlank()) {
                    // A 3.2 QUERY or additional operation is held under post in a path item of its own
                    // (D159); its name comes from the path and the method the document declares (#832).
                    final String method = io.github.mridang.codegen.OpenApi32ParserExtension
                            .declaredMethod(op.getValue());
                    op.getValue().setOperationId(getOrGenerateOperationId(
                            op.getValue(),
                            io.github.mridang.codegen.OpenApi32ParserExtension.resourcePath(path.getKey()),
                            (method == null ? op.getKey().name() : method).toLowerCase(Locale.ROOT)));
                }
            }
        }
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
            final MixedStreamResponses mixed = MixedStreamResponses.of(openAPI, operation);
            if (mixed == null) {
                final CodegenOperation single = fromSingleOperation(path, httpMethod, operation, servers);
                final List<MediaVariant> responseVariants = new ArrayList<>();
                for (final ResponseMediaVariants.Variant variant : ResponseMediaVariants.of(openAPI, operation)) {
                    responseVariants.add(new MediaVariant(variant.operation(),
                            this.fromOperation(path, httpMethod, variant.operation(), servers), false));
                }
                if (!responseVariants.isEmpty()) {
                    pendingMediaVariants.put(single, responseVariants);
                }
                return single;
            }
            final CodegenOperation buffered =
                    fromSingleOperation(path, httpMethod, mixed.buffered(), servers);
            pendingMediaVariants.put(
                    buffered,
                    List.of(new MediaVariant(
                            mixed.streamed(), this.fromOperation(path, httpMethod, mixed.streamed(), servers), true)));
            return buffered;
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
            variants.add(new MediaVariant(
                    restricted, this.fromOperation(path, httpMethod, restricted, servers), false));
        }
        pendingMediaVariants.put(plain, variants);
        return plain;
    }

    /**
     * Adds the plain variant of an operation to its group, then each of its other media-type variants
     * (D261), which {@link #fromOperation} recorded. The parent makes an operation id unique within
     * its group but leaves the nickname at the id it had before, and then numbers a repeated nickname
     * a second time; the nickname is set to the unique id here so every template reads one name.
     */
    @Override
    public void addOperationToGroup(
            String tag,
            String resourcePath,
            Operation operation,
            CodegenOperation co,
            Map<String, List<CodegenOperation>> operations) {
        super.addOperationToGroup(tag, resourcePath, operation, co, operations);
        co.nickname = co.operationId;
        final List<MediaVariant> variants = pendingMediaVariants.remove(co);
        if (variants == null) {
            return;
        }
        for (final MediaVariant variant : variants) {
            super.addOperationToGroup(
                    tag, resourcePath, variant.operation, variant.codegen, operations);
            if (variant.streamTwin) {
                // The stream method is named after the operation, so the twin keeps the id of its plain method.
                variant.codegen.operationId = co.operationId;
                streamTwinPlains.put(variant.codegen, co);
            }
            variant.codegen.nickname = variant.codegen.operationId;
            mediaVariantPlains.put(variant.codegen, co);
        }
    }

    /**
     * Gives each stream method of a mixed operation the nickname of its buffered method, from which the stream
     * method is named. The parent numbers a nickname that occurs twice in one group, and these share one.
     */
    @SuppressWarnings("unchecked")
    private void nameStreamTwins(OperationsMap objs) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null || operations.get("operation") == null) {
            return;
        }
        for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
            final CodegenOperation plain = streamTwinPlains.get(op);
            if (plain != null) {
                op.nickname = plain.nickname;
            }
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

    /**
     * One further method of an operation: a variant for another request media type (D261), or the stream method of
     * an operation whose success response is also declared as a stream (D120).
     */
    private static final class MediaVariant {
        final Operation operation;
        final CodegenOperation codegen;
        final boolean streamTwin;

        MediaVariant(Operation operation, CodegenOperation codegen, boolean streamTwin) {
            this.operation = operation;
            this.codegen = codegen;
            this.streamTwin = streamTwin;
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
        final DecidedOperation.Http http = SharedOperationGenerator.http(path, httpMethod, operation);
        final String resourcePath = Objects.requireNonNull(http.path());
        final String method = Objects.requireNonNull(http.method());
        final CodegenOperation op = super.fromOperation(resourcePath, method, operation, servers);
        ErrorMessages.describe(op, operation, openAPI);
        giveServersAndParametersTheirOwnExtensions(op);
        if (http.declared()) {
            op.httpMethod = method;
            declaredMethodOperations.add(op);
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
        decoratorMap(op.vendorExtensions, OP_DECORATOR_NS)
                .put("securityNone", isSecurityNone(operation, openAPI));
        final List<Map<String, Object>> schemeOrder = securityRequirements.securitySchemeOrder(operation, openAPI);
        final Map<String, Object> opDecorator = decoratorMap(op.vendorExtensions, OP_DECORATOR_NS);
        opDecorator.put("securitySchemeOrder", schemeOrder);
        opDecorator.put("hasSecuritySchemes", !schemeOrder.isEmpty());
        final List<Map<String, Object>> alternatives = securityRequirements.securityAlternatives(operation, openAPI);
        opDecorator.put("securityAlternatives", alternatives);
        // #271: the OAuth scopes each accepted scheme requires, for the doc comments and the README.
        final String scopeSummary = SecurityRequirements.scopeSummary(alternatives);
        opDecorator.put("scopeSummary", scopeSummary);
        opDecorator.put("hasScopeSummary", !scopeSummary.isEmpty());
        opDecorator.put("scopesNote", scopeSummary.isEmpty()
                ? "" : "Requires the OAuth scopes " + scopeSummary + ".");
        opDecorator.put("scopedCalls", SecurityRequirements.scopedCalls(alternatives, this::scopeStringLiteral));
        opDecorator.put("unscopedCalls", SecurityRequirements.unscopedCalls(alternatives));
        final List<Map<String, Object>> groups = securityRequirements.securityGroups(operation, openAPI);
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
        final List<Map<String, Object>> examples = new OperationExamples(io.github.mridang.codegen.generators.model.DocExamples::named, io.github.mridang.codegen.generators.model.DocExamples::render)
                .of(openAPI, operation);
        DecidedClient.decideRows(additionalProperties, examples);
        opDecorator.put("operationExamples", examples);
        opDecorator.put("hasOperationExamples", !examples.isEmpty());
        // D168, D169: description and example of each declared success response header, read
        // from the document so a header reached through $ref keeps them.
        op.vendorExtensions.put("declaredResponseHeaders", declaredResponseHeaders(operation));
        // D1140: the metadata that the call information, the documentation and the annotation read.
        opDecorator.put(OPERATION_METADATA_SOURCE, OperationMetadata.of(operation, openAPI));
        // D170: the vendor extensions the exposedExtensions option names.
        final List<Map<String, Object>> exposed = ExposedExtensions.of(operation, additionalProperties.get("exposedExtensions"));
        DecidedClient.decideRows(additionalProperties, exposed);
        opDecorator.put("exposedExtensions", exposed);
        opDecorator.put("hasExposedExtensions", !exposed.isEmpty());
        // D971: the reason, the replacement and the dates in the deprecation marker.
        if (op.isDeprecated) {
            opDecorator.put("deprecationMessage", LifecycleNotes.deprecation(operation, this::replacementMethodName));
        }
        // D972: a pre-release operation says so in its description, and in a marker where the language has one.
        final String preRelease = LifecycleNotes.preReleaseNote(operation);
        if (preRelease != null) {
            opDecorator.put("preRelease", LifecycleNotes.preRelease(operation));
            op.notes = LifecycleNotes.append(op.notes, escapeText(preRelease));
            op.unescapedNotes = LifecycleNotes.append(op.unescapedNotes, preRelease);
        }
        // D970: the reference page makes a call of the operation from its declaration.
        opDecorator.put(ReferencePage.DECLARATION, operation);
        return op;
    }

    /**
     * The method of the operation that replaces a deprecated one, as a caller of the SDK writes it. An id the
     * document does not declare is printed as it is, with a warning.
     */
    private String replacementMethodName(final String operationId) {
        final boolean declared = openAPI != null && openAPI.getPaths() != null && openAPI.getPaths().values().stream()
                .flatMap(path -> path.readOperations().stream())
                .anyMatch(each -> operationId.equals(each.getOperationId()));
        if (!declared) {
            LOGGER.warn("Spec warning: x-speakeasy-deprecation-replacement names the operation {}, which the"
                    + " document does not declare", operationId);
            return operationId;
        }
        final boolean streams = openAPI.getPaths().values().stream().flatMap(path -> path.readOperations().stream())
                .filter(each -> operationId.equals(each.getOperationId()))
                .anyMatch(each -> MixedStreamResponses.streamsOnly(openAPI, each));
        return callerMethodName(toOperationId(streams ? operationId + "Stream" : operationId));
    }

    /**
     * The name a caller writes for a method, where it differs from the name of the operation.
     *
     * @param methodName the name of the operation in the language
     * @return the name of the method
     */
    protected String callerMethodName(String methodName) {
        return methodName;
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
                info.put("example", example == null ? "" : DocExamples.render(example));
                out.putIfAbsent(h.getKey().toLowerCase(Locale.ROOT), info);
            }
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
        final String stripped = Regexes.replaceFirst(trimmed, "(?i)\\s+sdk$", "").trim();
        return stripped.isEmpty() ? trimmed : stripped;
    }

    /**
     * Escapes a scope or scheme name for the inside of the string literal an operation passes
     * its scopes in (#271). The default is a double-quoted literal without interpolation.
     *
     * @param name the name as the document spells it
     * @return the body of the literal
     */
    protected String scopeStringLiteral(final String name) {
        return stringLiteralBody(name);
    }

    /**
     * D1140: the decided metadata of an operation, as {@code vendorExtensions.op.metadata} for the
     * constant and the annotation and {@code vendorExtensions.op.metadataDocLines} for the
     * documentation block. The documentation lines are unescaped. Methods of one name share one
     * constant, so {@code metadataDeclarations} holds the metadata for the first of them only.
     */
    private void decideOperationMetadata(final CodegenOperation op, final boolean declaresIt) {
        final Map<String, Object> decorator = decoratorMap(op.vendorExtensions, OP_DECORATOR_NS);
        final Object source = decorator.get(OPERATION_METADATA_SOURCE);
        if (source == null) {
            return;
        }
        final OperationMetadata metadata = (OperationMetadata) source;
        final String id = op.operationIdOriginal != null ? op.operationIdOriginal : op.operationId;
        final Map<String, Object> view = metadata.view(
                id, op.httpMethod, op.path == null ? "" : op.path, this::scopeStringLiteral);
        decorator.put("metadata", List.of(view));
        decorator.put("metadataDeclarations", declaresIt ? List.of(view) : List.of());
        final Object exposed = decorator.get("exposedExtensions");
        final List<String> shown = new ArrayList<>();
        for (final Object row : exposed instanceof List ? (List<?>) exposed : List.of()) {
            shown.add(String.valueOf(((Map<?, ?>) row).get("name")));
        }
        decorator.put("metadataDocLines", metadata.docLines(shown));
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
     *   <li>Operation declares {@code security: []}, or only empty requirements
     *       ({@code security: [{}]}) → unauthenticated → suppress.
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
        return SecurityRequirements.isAnonymous(operation, openAPI);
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
        final Path outputDir = outputPath(getOutputDir());

        final String inputSpec = getInputSpec();
        if (inputSpec != null) {
            final Path specTarget = outputDir.resolve(getTestFixturesDir() + "/openapi.yaml");
            try {
                final Path parent = specTarget.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                final byte[] given = SpecDocuments.given(inputSpec);
                if (given == null) {
                    Files.copy(Path.of(inputSpec), specTarget, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.write(specTarget, given);
                }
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

    /** The parameters a multipart part adds to the Options type (D297, D298): its content type, then its headers. */
    public static List<CodegenParameter> partOptionsOf(CodegenParameter part) {
        final List<CodegenParameter> out = new ArrayList<>();
        if (part.vendorExtensions == null) {
            return out;
        }
        final Object type = part.vendorExtensions.get("partTypeOption");
        if (type instanceof CodegenParameter codegenParameter) {
            out.add(codegenParameter);
        }
        final Object headers = part.vendorExtensions.get("partHeaderOptions");
        if (headers instanceof List) {
            for (final Object row : (List<?>) headers) {
                out.add((CodegenParameter) ((Map<?, ?>) row).get("param"));
            }
        }
        return out;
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
        final List<CodegenParameter> partOptions = new ArrayList<>();
        if (op.formParams != null) {
            for (final CodegenParameter part : op.formParams) {
                partOptions.addAll(partOptionsOf(part));
            }
        }
        groups.add(partOptions);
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
            final Path path = outputPath(filePath);
            Files.createDirectories(path.getParent());
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Failed to write file: {}", filePath, e);
        }
    }

    /**
     * Attaches the documentation views to the data of a side file. The error types of the document are left
     * out: they carry names and statuses only, never documentation text, and a large document has thousands
     * of them, which every side file would walk again.
     *
     * @param context the values the template is rendered with
     */
    void attachDocViews(final Map<String, Object> context) {
        final Object errorSchemas = context.remove(ERROR_SCHEMAS);
        DecidedViews.docs(context, this::docProseText, this::docBlockText);
        if (errorSchemas != null) {
            context.put(ERROR_SCHEMAS, errorSchemas);
        }
    }

    /** The version of the client's data whose entries have their documentation views, compared by identity. */
    @Nullable
    private Map<String, Object> clientWithDocViews;

    /**
     * Completes the data of a side file with the client's data and attaches the documentation views. The client's data
     * is walked once per version: it is the same for thousands of side files.
     *
     * @param context the entries of the side file, which win over the client's
     */
    @SuppressWarnings("ReferenceEquality")
    private void completeSideFileContext(final Map<String, Object> context) {
        attachDocViews(context);
        final Map<String, Object> client = additionalProperties instanceof SharedData shared
                ? shared.version() : additionalProperties;
        if (client != clientWithDocViews || !(additionalProperties instanceof SharedData)) {
            attachDocViews(new HashMap<>(client));
            clientWithDocViews = client;
        }
        client.forEach(context::putIfAbsent);
    }

    /** The key of the error types of the document in the template data. */
    private static final String ERROR_SCHEMAS = "errorSchemas";

    /**
     * Renders a Mustache template from the embedded template directory
     * with the given context map. Used for programmatic per-operation
     * file generation (e.g. Options classes) where the standard
     * apiTemplateFiles mechanism cannot produce per-operation files.
     */
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        completeSideFileContext(context);
        final String templatePath = embeddedTemplateDir + "/" + templateName;
        try {
            Template template = compiledOptionsTemplates.get(templatePath);
            if (template == null) {
                try (InputStream is =
                                getClass().getClassLoader().getResourceAsStream(templatePath);
                        InputStreamReader reader =
                                new InputStreamReader(
                                        Objects.requireNonNull(
                                                is, "Template not found: " + templatePath),
                                        StandardCharsets.UTF_8)) {
                    template = Mustache.compiler()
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
                            .compile(reader);
                }
                compiledOptionsTemplates.put(templatePath, template);
            }
            return template.execute(context);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to render template: " + templatePath, e);
        }
    }

    /** The side-file templates compiled so far by path, so that a file per operation compiles its template once. */
    private final Map<String, Template> compiledOptionsTemplates = new HashMap<>();

    /** How many side-file templates were compiled so far, for the tests. */
    int compiledOptionsTemplateCount() {
        return compiledOptionsTemplates.size();
    }

    /**
     * Generates the Options file of an operation: the class is decided once for every language, then
     * completed by {@link #completeOptions} and rendered.
     *
     * @return the content of the file, or null when the language writes no file for the operation
     */
    @Nullable
    public String generateOptionsFileContent(
            CodegenOperation op, List<CodegenParameter> optionsParams, String className) {
        /* The pass that attaches the named examples runs after the Options files are written. */
        DocExamples.captureForParameters(optionsParams);
        final DecidedOptions options =
                DecidedOptions.of(op, optionsParams, className, AbstractBetterCodegen::isRequiredNullableQuery);
        if (!completeOptions(options)) {
            return null;
        }
        options.context().put("decided", DecidedClient.of(options.context(), additionalProperties));
        options.context().put("secretImports", OptionalBlock.when(holdsSecretParameter(optionsParams)));
        return renderOptionsTemplate("api/options.mustache", options.context());
    }

    /**
     * Whether any parameter of an Options class is a {@code format: password} value, which the
     * language holds as its secret type and so must import.
     *
     * @param params the parameters of the class
     * @return {@code true} when one of them, or the items of one, is a secret
     */
    static boolean holdsSecretParameter(final List<CodegenParameter> params) {
        for (final CodegenParameter p : params) {
            if (p.isPassword
                    || SensitiveValues.isSecretFormat(p.dataFormat)
                    || (p.items != null && (p.items.isPassword || SensitiveValues.isSecretFormat(p.items.dataFormat)))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds to a decided Options class what the language prints in its own way: the type and the name
     * of each field, the imports of the file.
     *
     * @param options the decided class, with its rows and context to complete
     * @return true when the language writes a file for it
     */
    protected boolean completeOptions(DecidedOptions options) {
        return false;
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
        if (this instanceof BarrelFileEmitter barrelFileEmitter) {
            barrelFileEmitter.emitBarrelFiles(optionsFiles);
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
        return directives == null ? null : LineLengthGuard.mark(directives, lines, index);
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

    /** The per-scheme authenticators that declare an oauth2MetadataUrl, for the test template (D190). */
    private final List<Map<String, Object>> oauth2MetadataUrlSchemes = new ArrayList<>();

    /**
     * Adds the {@code oauth2MetadataUrlLiteral} to a scheme context that declares a metadata URL, for every
     * flow's class (the template reads it there), and lists only the primary authenticator of the scheme under
     * {@code oauth2MetadataUrlSchemes} for the generated test (D190).
     *
     * @param ctx the scheme authenticator's context
     * @param primary whether this is the scheme's primary authenticator
     * @param literalOf how the language writes a URL inside a string literal
     * @param entryOf the fields that name the class in the test row, as the language's test template reads them
     */
    protected final void recordOAuth2MetadataUrl(
            final Map<String, Object> ctx,
            final boolean primary,
            final java.util.function.UnaryOperator<String> literalOf,
            final java.util.function.Function<Map<String, Object>, Map<String, Object>> entryOf) {
        if (!Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))) {
            return;
        }
        final String literal = literalOf.apply(String.valueOf(ctx.get("oauth2MetadataUrl")));
        ctx.put("oauth2MetadataUrlLiteral", literal);
        if (!primary) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>(entryOf.apply(ctx));
        entry.put("oauth2MetadataUrlLiteral", literal);
        oauth2MetadataUrlSchemes.add(entry);
        additionalProperties.put("oauth2MetadataUrlSchemes", oauth2MetadataUrlSchemes);
    }

    /** The per-scheme authenticators that declare an x-revocation-url, for the test template. */
    private final List<Map<String, Object>> revocationUrlSchemes = new ArrayList<>();

    /**
     * Adds the {@code revocationUrlLiteral} to a scheme context that declares {@code x-revocation-url}, for
     * every flow's class, and lists only the primary authenticator of the scheme under
     * {@code revocationUrlSchemes} for the generated test.
     *
     * @param ctx the scheme authenticator's context
     * @param primary whether this is the scheme's primary authenticator
     * @param literalOf how the language writes a URL inside a string literal
     * @param entryOf the fields that name the class in the test row, as the language's test template reads them
     */
    protected final void recordRevocationUrl(
            final Map<String, Object> ctx,
            final boolean primary,
            final java.util.function.UnaryOperator<String> literalOf,
            final java.util.function.Function<Map<String, Object>, Map<String, Object>> entryOf) {
        if (!Boolean.TRUE.equals(ctx.get("hasRevocationUrl"))) {
            return;
        }
        final String literal = literalOf.apply(String.valueOf(ctx.get("revocationUrl")));
        ctx.put("revocationUrlLiteral", literal);
        if (!primary) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>(entryOf.apply(ctx));
        entry.put("revocationUrlLiteral", literal);
        revocationUrlSchemes.add(entry);
        additionalProperties.put("revocationUrlSchemes", revocationUrlSchemes);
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
        final ModelDescriptor descriptor = modelDescriptor();
        final List<TypeRef> refs = printedTypes.stream()
                .filter(Objects::nonNull)
                .map(text -> TypeRef.of(text, List.of(), generatedModelNames()))
                .collect(Collectors.toList());
        return new ImportPlanner(descriptor, runtimePackage(), NO_MODEL_TARGETS).plan(refs).libraries().stream()
                .map(path -> path.replace("{base}", runtimePackage()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static final java.util.regex.Pattern FIRST_WORD =
            java.util.regex.Pattern.compile("(?<![\\w.$])(?<!::)[A-Za-z_$][\\w$]*");

    /**
     * The imports of a model's file, planned from the types its template prints: the library lines and the
     * lines of the other models.
     */
    protected final ImportPlanner.Plan planModelImports(final DecidedModel view) {
        final Map<ModelId, DecidedModel> decided =
                Objects.requireNonNull(sharedModels(), "shared models").models();
        final ModelDescriptor descriptor = modelDescriptor();
        final List<TypeRef> refs = new ArrayList<>(view.typeRefs());
        final ModelImportContext context = modelImportContext(decided);
        final Set<String> names = context.names();
        // What the template writes by the shape of the model, which no printed type names.
        final Map<String, ModelId> idsByName = context.idsByName();
        for (final String use : templateUses(view, decided)) {
            refs.add(TypeRef.ofText(use, namedModels(use, view, idsByName), names));
        }
        // A default builds a value of a type the field's own type does not print: a union variant's enum.
        for (final String use : defaultUses(view)) {
            refs.add(TypeRef.ofModels(use, namedModels(use, view, idsByName)));
        }
        return new ImportPlanner(descriptor, runtimePackage(), context.targets()).plan(refs);
    }

    /** What every model's import plan reads from the decided models, built once for a set of decided models. */
    private static final class ModelImportContext {
        private final Map<ModelId, DecidedModel> decided;
        private final int generatedCount;
        private final Set<String> names;
        private final Map<String, ModelId> idsByName;
        private final ImportPlanner.Targets targets;

        ModelImportContext(final Map<ModelId, DecidedModel> decided, final int generatedCount,
                final Set<String> names, final Map<String, ModelId> idsByName,
                final ImportPlanner.Targets targets) {
            this.decided = decided;
            this.generatedCount = generatedCount;
            this.names = names;
            this.idsByName = idsByName;
            this.targets = targets;
        }

        Map<ModelId, DecidedModel> decided() { return decided; }
        int generatedCount() { return generatedCount; }
        Set<String> names() { return names; }
        Map<String, ModelId> idsByName() { return idsByName; }
        ImportPlanner.Targets targets() { return targets; }
    }

    @Nullable private ModelImportContext modelImportContext;

    private ModelImportContext modelImportContext(final Map<ModelId, DecidedModel> decided) {
        final ModelImportContext known = modelImportContext;
        if (known != null && known.decided() == decided && known.generatedCount() == generatedModelNames.size()) {
            return known;
        }
        final Set<String> names = new HashSet<>(generatedModelNames());
        decided.values().forEach(model -> names.add(model.typeName()));
        final Map<String, ModelId> idsByName = new HashMap<>();
        decided.values().forEach(model -> idsByName.put(model.typeName(), model.id()));
        final ModelImportContext built = new ModelImportContext(
                decided, generatedModelNames.size(), Collections.unmodifiableSet(names), idsByName, targets(decided));
        modelImportContext = built;
        return built;
    }

    /**
     * The generated models a text of a model file names, other than the model itself and its inline enums,
     * which its own file declares. Only the first word of a path names a model: {@code Kind.Message} and
     * {@code Kind::Message} are members of an enum, not the model of that name.
     */
    private static List<ModelId> namedModels(
            final String use, final DecidedModel view, final Map<String, ModelId> idsByName) {
        final List<ModelId> named = new ArrayList<>();
        final java.util.regex.Matcher token = FIRST_WORD.matcher(use);
        while (token.find()) {
            final ModelId id = idsByName.get(token.group());
            if (id != null && !id.equals(view.id()) && !id.key().startsWith(view.id().key() + "#")
                    && !named.contains(id)) {
                named.add(id);
            }
        }
        return named;
    }

    /**
     * The defaults a model file writes: the text of each field's default names the types it builds
     * (a union variant, an enum member), so those models are imports of the file whatever the field's own
     * type prints. A model whose template writes no field (a tuple, the base of a discriminated union)
     * writes no default either.
     */
    private static List<String> defaultUses(final DecidedModel view) {
        if (!view.object() || view.positional() || view.discriminatedBase()) {
            return List.of();
        }
        return view.fields().stream()
                .map(DecidedModel.Field::defaultText)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    /** One identifier inside a printed type. */
    private static final Pattern IDENTIFIER_TOKEN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /**
     * The imports of one file that prints the given types outside a model: the library lines and the lines
     * of the generated models the types name.
     *
     * @param printedTypes the types as the file prints them; a null entry prints nothing
     * @throws IllegalStateException when a type names an identifier that is neither generated nor declared
     */
    protected final ImportPlanner.Plan planImportsOf(final Collection<String> printedTypes) {
        final PlannedNames lookup = plannedNames(sharedModels());
        final Map<String, DecidedModel> byName = lookup.byName();
        final Set<String> names = lookup.names();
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
                    final DecidedModel model = byName.get(token.group());
                    if (model == null) {
                        LOGGER.warn("No decided model for '{}' in the type '{}'; no import is planned for it",
                                token.group(), text);
                        continue;
                    }
                    byId.put(model.id(), model);
                    models.add(model.id());
                }
            }
            refs.add(TypeRef.of(text, models, names));
        }
        return new ImportPlanner(modelDescriptor(), runtimePackage(), targets(byId)).plan(refs);
    }

    /**
     * The names {@link #planImportsOf} looks identifiers up in: the decided model of each class name, and every
     * generated class name. Built once for a set of decided models, because a Python run asks once per Options file.
     */
    private static final class PlannedNames {
        @Nullable private final SharedModelGenerator.Result source;
        private final int generatedCount;
        private final Map<String, DecidedModel> byName;
        private final Set<String> names;

        PlannedNames(@Nullable final SharedModelGenerator.Result source, final int generatedCount,
                final Map<String, DecidedModel> byName, final Set<String> names) {
            this.source = source;
            this.generatedCount = generatedCount;
            this.byName = byName;
            this.names = names;
        }

        @Nullable SharedModelGenerator.Result source() { return source; }
        int generatedCount() { return generatedCount; }
        Map<String, DecidedModel> byName() { return byName; }
        Set<String> names() { return names; }
    }

    @Nullable private PlannedNames plannedNames;

    private PlannedNames plannedNames(@Nullable final SharedModelGenerator.Result generated) {
        final PlannedNames known = plannedNames;
        final int count = generatedModelNames.size();
        if (known != null && known.source() == generated && known.generatedCount() == count) {
            return known;
        }
        final Map<String, DecidedModel> byName = new HashMap<>();
        if (generated != null) {
            generated.models().values().forEach(model -> byName.put(model.typeName(), model));
        }
        final Set<String> names = new HashSet<>(generatedModelNames());
        names.addAll(byName.keySet());
        final PlannedNames built =
                new PlannedNames(generated, count, byName, names);
        plannedNames = built;
        return built;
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

    /**
     * The file of each model class, recorded by {@link #assignUniqueModelNames}. A class name is not a schema key: an inline
     * schema titled Link is the key Link and the class Link2, while the component link is the class Link. An import names a
     * class, so its file is read from the class here and never through the key lookup of {@link #toModelName}.
     */
    private Map<String, String> modelFileByClass = Collections.emptyMap();

    /**
     * Runs after the formatter, so no later pass can undo a mark. Every file under the output
     * directory is read as text, and each line still longer than {@link #maxLineLength()} is handed to
     * {@link #markLongLine}. A file that is not text, or that the language does not claim, is not
     * rewritten; a file that is rewritten differs only by the marks.
     */
    void enforceMaxLineLength() {
        final int threads = GenerationThreads.resolve(additionalProperties.get(GenerationThreads.OPTION));
        final long start = System.nanoTime();
        LineLengthGuard.enforce(outputPath(getOutputDir()), maxLineLength(), this::markLongLine, threads);
        LOGGER.info("Line length guard: {} ms on {} thread(s)", (System.nanoTime() - start) / 1_000_000, threads);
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
                outputPath(getOutputDir(), ".openapi-generator", "FILES");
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
        if (file == null || pendingFiles.holds(file) || !Files.exists(outputPath(file.getPath()))) {
            return;
        }

        if (!cleanFiles.remove(file.getPath())) {
            cleanInPlace(file);
        }

        moveSignature(file);
    }

    /** Moves a type-signature file to its target directory (Gap 27); any other file stays where it is. */
    private void moveSignature(final File file) {
        if (this instanceof WithTypeSignatureSupport ts) {
            if (file.getName().endsWith(ts.getSignatureFileExtension())) {
                moveToSignatureDir(file, ts);
                writeSignatureCompanions(file, ts);
            }
        }
    }

    /** The paths written with a clean text whose {@link #postProcessFile} is still to come. */
    private final Set<String> cleanFiles = new HashSet<>();

    /**
     * Records that a file was written with a text that {@link #cleanText} gave, so {@link #postProcessFile}
     * does not read it back.
     *
     * @param file the file, which is handed to {@link #postProcessFile} next
     */
    public final void wroteClean(final File file) {
        cleanFiles.add(file.getPath());
    }

    /**
     * Cleans the text of a file before it is written: runs of blank lines collapse, trailing blank lines go,
     * and the {@link FileContentFixup}s of the file's extension apply.
     *
     * @param fileName the name of the file
     * @param text the rendered text
     * @return the text to write
     */
    public final String cleanText(final String fileName, final String text) {
        String clean = BlankLines.collapse(text);
        for (final FileContentFixup fixup : getFileContentFixups()) {
            if (fileName.endsWith(fixup.extension())) {
                clean = fixup.apply(clean);
            }
        }
        return clean;
    }

    /** Where the files of the generation are: on the disk, unless {@link #writeInto} named another place. */
    private FileSystem outputFiles = FileSystems.getDefault();

    /**
     * Writes the files of the generation into a file system of the caller, such as one in memory.
     *
     * @param files the file system; the output folder and every path in it are paths of this one
     */
    public final void writeInto(final FileSystem files) {
        outputFiles = files;
    }

    /**
     * The path of an output file or folder. Everything that reads or writes the output starts from here, so that
     * the output can be somewhere other than the disk.
     *
     * @param first the path, or its first part
     * @param more the other parts
     * @return the path, in the file system the output is in
     */
    public final Path outputPath(final String first, final String... more) {
        return outputFiles.getPath(first, more);
    }

    /** The files that are rendered and written while the generation goes on. */
    private final PendingFiles pendingFiles = new PendingFiles();

    /**
     * Adds a file whose data is complete to the ones {@link #startPendingFiles} starts.
     *
     * @param file the file
     * @param writer renders the text, cleans it and writes the file
     */
    public final void addPendingFile(final File file, final PendingFiles.Writer writer) {
        pendingFiles.add(file, writer).forEach(this::moveSignature);
    }

    /** Starts the files added by {@link #addPendingFile} and does not wait for them. */
    public final void startPendingFiles() {
        pendingFiles.startAll();
    }

    /** Waits until every file added by {@link #addPendingFile} is written. */
    public final void finishPendingFiles() {
        pendingFiles.writeAll().forEach(this::moveSignature);
    }

    /**
     * Waits until no file added by {@link #addPendingFile} is being written, after the generation failed.
     *
     * @param cause the failure, which takes the failures of the files as suppressed ones
     */
    public final void abandonPendingFiles(final Throwable cause) {
        pendingFiles.abandon(cause);
    }

    /** Whether {@link #writeCleanFile} leaves the writing to the pool. */
    private boolean sideFilesInBackground;

    /**
     * Sets whether the files of single operations are written on the pool, with the file of the API they belong to.
     *
     * @param inBackground true from the first API until {@link #finishPendingFiles} is about to be called
     */
    public final void writeSideFilesInBackground(final boolean inBackground) {
        sideFilesInBackground = inBackground;
    }

    /**
     * Writes a rendered text to a file of its own, once, and finishes the file as upstream does its own. The text is
     * complete, so while the APIs are decided it is cleaned and written on the pool ({@link #addPendingFile}).
     */
    protected final void writeCleanFile(final String filePath, final String content) {
        final File file = Path.of(filePath).toFile();
        if (sideFilesInBackground) {
            addPendingFile(file, () -> writeFile(filePath, cleanText(file.getName(), content)));
        } else {
            writeFile(filePath, cleanText(file.getName(), content));
            wroteClean(file);
        }
        postProcessFile(file, "source");
    }

    /** Cleans a file that something else wrote, such as one copied from the templates as it is. */
    private void cleanInPlace(final File file) {
        try {
            final Path path = outputPath(file.getPath());
            final String content = Files.readString(path, StandardCharsets.UTF_8);
            final String clean = cleanText(file.getName(), content);
            if (!clean.equals(content)) {
                Files.writeString(path, clean, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to clean {}", file, e);
        }
    }

    /**
     * Moves a generated type-signature file from the source directory to the
     * signature collection directory declared by
     * {@link WithTypeSignatureSupport#getSignatureDir()}.
     */
    private void moveToSignatureDir(File file, WithTypeSignatureSupport ts) {
        final Path filePath = outputPath(file.getPath());
        final Path outputDir = outputPath(getOutputDir());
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

    /** Writes the files {@link WithTypeSignatureSupport#signatureCompanions} makes from a finished signature file. */
    private void writeSignatureCompanions(final File file, final WithTypeSignatureSupport ts) {
        final Path outputDir = outputPath(getOutputDir());
        final Path signatureDir = outputDir.resolve(ts.getSignatureDir());
        final Path written = outputPath(file.getPath());
        final Path sourceDir = outputDir.resolve(ts.getSignatureSourceDir());
        final Path relative = (written.startsWith(sourceDir) ? sourceDir : signatureDir).relativize(written);
        final Path signature = signatureDir.resolve(relative);
        try {
            final Map<String, String> companions = ts.signatureCompanions(
                    relative.toString().replace('\\', '/'), Files.readString(signature, StandardCharsets.UTF_8));
            for (final Map.Entry<String, String> companion : companions.entrySet()) {
                final Path path = outputDir.resolve(companion.getKey());
                final Path parent = path.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(path, companion.getValue(), StandardCharsets.UTF_8);
                extraManifestFiles.add(companion.getKey());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write the companions of " + signature, e);
        }
    }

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
        return descriptor.parentForm() == ModelDescriptor.ParentForm.EXTENDS;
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
        return descriptor.discriminatorOnVariant();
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
        return pattern != null
                ? ModelDescriptor.fill(pattern, stringLiteralBody(mappingName, pattern.charAt(0)))
                : "\"" + stringLiteralBody(mappingName, '"') + "\"";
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
                descriptor.defaultForm(ModelDescriptor.DefaultForm.DISCRIMINATOR_MEMBER) != null;
        if (descriptor.rawEnumDefaults()) {
            return literal;
        }
        if (descriptor.discriminatorDefaultIsLiteral()) {
            // The enum post-processing turns the literal into the member of the property's own enum.
            return literal;
        }
        if ((!discriminatorForm && descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER) == null)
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
                : schemaDefaults.formatEnumDefault(enumType, member);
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
        if (!descriptor.inlineEnumsNamedByOwner()) {
            if (declaresInlineEnumsBesideOwner(descriptor) && prop.isEnum && !prop.isEnumRef
                    && !descriptor.rawEnumDefaults() && !descriptor.discriminatorDefaultIsLiteral()) {
                // The enum is a top-level type named after its owning model, so the member is qualified by it.
                final String member = enumMemberForQuotedLiteral(prop, literal);
                return member == null ? null
                        : schemaDefaults.formatEnumDefault(child.classname + prop.enumName, member);
            }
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

    /** Whether an inline enum is a type of its own next to its owner, named owner, property, suffix. */
    private static boolean declaresInlineEnumsBesideOwner(final ModelDescriptor descriptor) {
        return descriptor.inlineEnumTypeSuffix() != null && descriptor.inlineEnumName() == null
                && descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER) != null;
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
        final String wire = withoutQuoteEscapes(literal.substring(1, literal.length() - 1));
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
            if (wire.equals(withoutQuoteEscapes(unquoted))) {
                return String.valueOf(member.get("name"));
            }
        }
        return null;
    }

    /** A literal body with its quotes bare, so a single-quoted and a double-quoted spelling of one value are equal. */
    private static String withoutQuoteEscapes(String body) {
        return body.replace("\\'", "'").replace("\\\"", "\"");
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
        return descriptor.discriminatorDefaultOptional();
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
                    allSdkOwnTypeNames(), tokens, this::expandModelLayout, discriminatorDefaults, partialSchemas);
        }
        return pipelineInput;
    }

    @Nullable
    private PipelineInput pipelineInput;

    /**
     * The names outside the models, decided by the shared generator. It is asked for with every name, so one
     * instance serves the run: the descriptor is a constant, and the sanitiser and the input are read on use.
     * The field has no initialiser, because the constructor of the parent class may ask before it would run.
     */
    protected final CodeNames codeNames() {
        CodeNames names = codeNames;
        if (names == null) {
            names = new CodeNames(modelDescriptor(), this::sanitizeName, this::pipelineInput);
            codeNames = names;
        }
        return names;
    }

    @Nullable
    private CodeNames codeNames;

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
        if (sharedBuilding || openAPI == null
                || openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return sharedResult;
        }
        // Asked once per enum property and tuple reference. A rule may add a component after the first ask, so the result is kept only
        // while every entry is the same object as when it was built.
        final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        if (sharedResult != null && unchangedComponents(schemas)) {
            return sharedResult;
        }
        final Map<String, Schema<?>> components = componentsOf(schemas);
        final SharedModelGenerator.Result result;
        sharedBuilding = true;
        try {
            result = SharedModelGenerator.resolve(components, descriptor, pipelineInput());
            keepShared(result, components, schemas);
        } finally {
            sharedBuilding = false;
        }
        reportDiagnostics(result);
        return result;
    }

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema<?>> componentsOf(final Map<String, Schema> schemas) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        for (final Map.Entry<String, Schema> e : schemas.entrySet()) {
            components.put(e.getKey(), e.getValue());
        }
        return components;
    }

    /** Keeps a result with what it was built from: the components, and the version of the map they came from. */
    @SuppressWarnings("rawtypes")
    private void keepShared(final SharedModelGenerator.Result result, final Map<String, Schema<?>> components,
            final Map<String, Schema> schemas) {
        sharedResult = result;
        sharedComponents = components;
        builtFrom = schemas instanceof VersionedSchemas versionedSchemas ? versionedSchemas : null;
        builtVersion = builtFrom == null ? -1 : builtFrom.version();
    }

    /** The final shared result while it is being made, see {@link #startFinalModels}, and the components it is made from. */
    @Nullable
    private Supplier<SharedModelGenerator.Result> finalModels;

    private Map<String, Schema<?>> finalComponents = Map.of();

    /**
     * Starts to decide the final models on the pool. Building the models changes the document (upstream puts the target
     * of an alias in the place of a reference to it), so the shared models are decided again from the document as it is
     * after that. Nothing changes the document between the last built model and {@link #attachDecidedModels}, which
     * takes the result, so the pool can read it meanwhile.
     */
    public final void startFinalModels() {
        if (openAPI == null || openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema<?>> components = componentsOf(openAPI.getComponents().getSchemas());
        final PipelineInput input = pipelineInput();
        final ModelDescriptor descriptor = modelDescriptor();
        finalComponents = components;
        finalModels = GenerationPool.shared().start(() -> {
            final SharedModelGenerator.Result result = SharedModelGenerator.resolve(components, descriptor, input);
            result.models();
            return result;
        });
    }

    /**
     * Takes the result {@link #startFinalModels} started, unless the components are not the ones it is made from.
     * Without one the next ask decides the models again.
     */
    @SuppressWarnings("rawtypes")
    private void takeFinalModels(final Map<String, Schema> schemas) {
        final Supplier<SharedModelGenerator.Result> started = finalModels;
        final Map<String, Schema<?>> components = finalComponents;
        finalModels = null;
        finalComponents = Map.of();
        sharedResult = null;
        if (started == null) {
            return;
        }
        final SharedModelGenerator.Result result = started.get();
        if (sameComponents(schemas, components)) {
            keepShared(result, components, schemas);
            reportDiagnostics(result);
        }
    }

    private static void reportDiagnostics(final SharedModelGenerator.Result result) {
        for (final String diagnostic : result.diagnostics()) {
            LOGGER.warn("shared model generator: {}", diagnostic);
        }
    }

    /**
     * The counting map the result was built from, or null when the document's schemas were not one, and its version then. While the
     * same counting map still has that version, nothing was added, removed, replaced or reordered in it since the build.
     */
    @Nullable
    private VersionedSchemas builtFrom;

    private long builtVersion;

    /** How many times the cache check compared the components entry by entry. */
    private int componentWalks;

    /** How many times the cache check compared the components entry by entry, for the tests. */
    int componentWalks() {
        return componentWalks;
    }

    /**
     * Whether the components are still the ones the shared result was built from. An unchanged version of the counting map proves it
     * with no walk. Otherwise (the version moved, the schemas are not a counting map, or the document holds another map) every entry
     * is compared, and a match is recorded so that the next ask is a version comparison again.
     */
    @SuppressWarnings({"rawtypes", "ReferenceEquality"})
    private boolean unchangedComponents(final Map<String, Schema> schemas) {
        final VersionedSchemas counting =
                schemas instanceof VersionedSchemas versionedSchemas ? versionedSchemas : null;
        if (counting != null && counting == builtFrom && counting.version() == builtVersion
                && schemas.size() == sharedComponents.size()) {
            return true;
        }
        componentWalks++;
        final long stamp = counting == null ? -1 : counting.version();
        if (!sameComponents(schemas, sharedComponents)) {
            return false;
        }
        builtFrom = counting;
        builtVersion = stamp;
        return true;
    }

    /** True when {@code schemas} holds the same keys, each bound to the same schema object, as {@code from}. */
    @SuppressWarnings({"rawtypes", "ReferenceEquality"})
    private static boolean sameComponents(final Map<String, Schema> schemas, final Map<String, Schema<?>> from) {
        if (schemas.size() != from.size()) {
            return false;
        }
        // Both maps keep the document's order, so the entries are compared pairwise with no hashing; a
        // changed order is a change, and the result is rebuilt.
        final java.util.Iterator<Map.Entry<String, Schema<?>>> built = from.entrySet().iterator();
        for (final Map.Entry<String, Schema> e : schemas.entrySet()) {
            final Map.Entry<String, Schema<?>> was = built.next();
            if (!was.getKey().equals(e.getKey()) || was.getValue() != e.getValue()) {
                return false;
            }
        }
        return true;
    }

    /** The tuple component {@code name} as the shared pipeline decided it, or null when it is not one. */
    @Nullable
    @SuppressWarnings({"rawtypes", "ReferenceEquality"})
    protected final DecidedTuple sharedTuple(@Nullable final String name) {
        if (name == null) {
            return null;
        }
        // Asked once per enum property and per reference, so a hit must not walk every component: while the result is built, the
        // component count is the same and this one schema is the object it was built from, the decision is read straight from the
        // result. Anything else goes through sharedModels(), which checks every component and rebuilds when one changed.
        final SharedModelGenerator.Result built = sharedResult;
        if (built != null && openAPI != null && openAPI.getComponents() != null
                && openAPI.getComponents().getSchemas() != null) {
            final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
            if (sharedBuilding || (schemas.size() == sharedComponents.size()
                    && schemas.get(name) == sharedComponents.get(name))) {
                return built.tuples().get(name);
            }
        }
        final SharedModelGenerator.Result generated = sharedModels();
        return generated == null ? null : generated.tuples().get(name);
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
                if (view instanceof DecidedModel decidedModel) {
                    final List<DecidedModel.Field> required = new ArrayList<>();
                    for (final CodegenProperty prop : model.requiredVars) {
                        if (prop.vendorExtensions.get("decided") instanceof DecidedModel.Field field) {
                            required.add(field);
                        }
                    }
                    decidedModel.note(model.isDeprecated, required);
                }
                for (final List<CodegenProperty> properties : Arrays.asList(model.allVars, model.vars)) {
                    for (final CodegenProperty prop : properties) {
                        if (prop.vendorExtensions.get("decided") instanceof DecidedModel.Field field) {
                            field.note(prop.deprecated, prop.isReadOnly, prop.isWriteOnly);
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
        if (openAPI == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        for (final Map.Entry<String, Schema> e : openAPI.getComponents().getSchemas().entrySet()) {
            components.put(e.getKey(), e.getValue());
        }
        takeFinalModels(openAPI.getComponents().getSchemas());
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
        // Most models declare no inline enum, and then no property of them is asked for one.
        final Set<String> enumOwners = ownersOfInlineEnums(decided);
        final Set<ModelMap> aliases = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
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
                    if (aliasOfScalar(components.get(model.name))) {
                        aliases.add(modelMap);
                    }
                    continue;
                }
                model.vendorExtensions.put("decided", view);
                view.spellDocs(this::docLineText);
                view.spellPresence(fieldSyntax());
                view.spellNames(this::bareIdentifier, this::optionalDefaultText, this::enumWireToken);
                if (model.externalDocumentation != null && model.externalDocumentation.getDescription() != null) {
                    model.vendorExtensions.put(
                            "externalDocText", docProseText(model.externalDocumentation.getDescription()));
                }
                if (model.vars != null) {
                    model.vars.forEach(
                            var -> DecidedViews.docs(var.vendorExtensions, this::docProseText, this::docBlockText));
                }
                final PresenceSyntax fieldForms = fieldSyntax();
                for (final List<CodegenProperty> properties : Arrays.asList(model.vars, model.allVars,
                        model.requiredVars, model.optionalVars, model.readWriteVars, model.parentVars)) {
                    if (properties != null) {
                        properties.forEach(property -> property.vendorExtensions.put(
                                DecidedProperty.KEY, new DecidedProperty(property, fieldForms)));
                    }
                }
                model.vendorExtensions.put("classSnakeName", NamingConvention.SNAKE_CASE.apply(model.classname));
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
                            prop.name = field.name();
                            if (descriptor.decidedDefaults() && field.defaultText() != null) {
                                prop.defaultValue = field.defaultText();
                            }
                            if (field.undefaulted()) {
                                prop.defaultValue = null;
                                prop.vendorExtensions.remove("siblingDefaultIsEnum");
                            }
                            final DecidedModel inlineEnum = enumOwners.contains(owner.key())
                                    ? inlineEnumOf(decided, owner, prop.baseName) : null;
                            if (inlineEnum != null) {
                                prop.vendorExtensions.put("decidedEnum", inlineEnum);
                            }
                        }
                    }
                }
            }
        }
        // The normaliser can leave a schema that listed alternatives as a composed schema with none left
        // (a string written with a oneOf of strings). It is a scalar the shared tree gives no model, so no
        // file is written for it.
        if (!aliases.isEmpty()) {
            for (final ModelsMap modelsMap : models.values()) {
                modelsMap.getModels().removeIf(aliases::contains);
            }
            models.values().removeIf(modelsMap -> modelsMap.getModels().isEmpty());
        }
    }

    /** The keys below which an enum is declared: each part of the key of an inline enum that ends before a location. */
    private static Set<String> ownersOfInlineEnums(final Map<ModelId, DecidedModel> decided) {
        final Set<String> owners = new HashSet<>();
        for (final Map.Entry<ModelId, DecidedModel> entry : decided.entrySet()) {
            if (entry.getValue().kind() == DecidedModel.Kind.ENUM) {
                final String key = entry.getKey().key();
                for (int at = key.indexOf('#'); at >= 0; at = key.indexOf('#', at + 1)) {
                    owners.add(key.substring(0, at));
                }
            }
        }
        return owners;
    }

    /**
     * True for a composed schema that lists no member and no property of its own but states a scalar
     * type, which is that scalar and declares no model.
     */
    @SuppressWarnings("rawtypes")
    private static boolean aliasOfScalar(@Nullable final Schema<?> schema) {
        if (!(schema instanceof io.swagger.v3.oas.models.media.ComposedSchema)) {
            return false;
        }
        final String type = schema.getType();
        return ("string".equals(type) || "integer".equals(type) || "number".equals(type) || "boolean".equals(type))
                && (schema.getAllOf() == null || schema.getAllOf().isEmpty())
                && (schema.getOneOf() == null || schema.getOneOf().isEmpty())
                && (schema.getAnyOf() == null || schema.getAnyOf().isEmpty())
                && (schema.getProperties() == null || schema.getProperties().isEmpty())
                && (schema.getEnum() == null || schema.getEnum().isEmpty());
    }

    /** Gives the rows of the round-trip test the decided view its template reads. */
    private void decideRoundTripRows(final Map<String, Object> objs) {
        for (final String key : List.of("roundTripModels", "roundTripSchemaChunks")) {
            if (objs.get(key) instanceof List) {
                @SuppressWarnings("unchecked")
                final List<Map<String, Object>> rows = (List<Map<String, Object>>) objs.get(key);
                DecidedClient.decideRows(additionalProperties, rows);
            }
        }
    }

    /** Gives the decided view of every model what only the processed model states. */
    private static void noteModels(final Map<String, ModelsMap> models) {
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.vendorExtensions.get("decided") instanceof DecidedModel) {
                    ((DecidedModel) model.vendorExtensions.get("decided")).noteModel(model);
                }
            }
        }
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
     * Removes the models of tuple components for a language whose tuple has no model file: every
     * reference to one already carries the positional type.
     */
    private void dropTupleModels(final Map<String, ModelsMap> result) {
        final ModelDescriptor descriptor = modelDescriptor();
        if (!descriptor.tuplesHaveNoModelFile()) {
            return;
        }
        for (final ModelsMap modelsMap : result.values()) {
            modelsMap.getModels().removeIf(
                    modelMap -> Boolean.TRUE.equals(modelMap.getModel().vendorExtensions.get("isTuple")));
        }
        result.values().removeIf(modelsMap -> modelsMap.getModels().isEmpty());
    }

    /**
     * The upstream escaping with a short cut. Upstream escapes a text as a Java literal and unescapes it
     * again before it replaces anything, which gives a text without a backslash back as it was; so for such
     * a text only the replacements are left to do.
     */
    @SuppressWarnings("NullAway")
    @Override
    public String escapeText(@Nullable final String input) {
        if (input == null || input.indexOf('\\') >= 0) {
            return super.escapeText(input);
        }
        return escapeUnsafeCharacters(
                input.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').replace("\"", "\\\""));
    }

    /** The upstream escaping that keeps line breaks, with the short cut of {@link #escapeText}. */
    @SuppressWarnings("NullAway")
    @Override
    public String escapeTextWhileAllowingNewLines(@Nullable final String input) {
        if (input == null || input.indexOf('\\') >= 0) {
            return super.escapeTextWhileAllowingNewLines(input);
        }
        return escapeUnsafeCharacters(input.replace('\t', ' ').replace("\"", "\\\""));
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
        if (whenModelsDecided != null) {
            whenModelsDecided.run();
        }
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
        // A mapping entry that names a schema outside its union cannot decode into the union (#499).
        DiscriminatorWiring.dropMappingsOutsideUnion(result);
        // Gap 20: Wire discriminator-based parent links. Unions claim their
        // variants in the order the spec declares them, so a variant reused by
        // a later union keeps the first union's supertype (F802).
        if (setsDiscriminatorParent()) {
            wireDiscriminatorParents(result);
        }
        DiscriminatorWiring.markClassicInheritance(result);
        // Every model import list is rebuilt from the walker before the per-model passes below.
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                if (modelMap.getModel() != null) {
                    generatedModelNames.add(modelMap.getModel().classname);
                }
            }
        }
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
                        DiscriminatorWiring.removeFromChild(
                                result, mapped.getModelName(), discPropName);
                    }
                }
            }
        }
        applyDiscriminatorDefaults(result);

        // Heap-indirect properties that participate in a model reference cycle
        // (direct self-reference or mutual recursion) so value-type languages
        // (Rust, Swift) compile instead of producing an infinite-size type.
        RecursionIndirection.apply(result, modelDescriptor());
        // The defaults are spelled first: a validator asks the decided field whether it admits null, and a
        // field with a default is declared without the null that the same field has before its default.
        SpelledDefaults.overlay(result, modelDescriptor(), this::expandModelLayout);
        // D189: the models the opt-in constraint validator checks, for its supporting file.
        final List<CodegenModel> constraintModels = ConstraintChecks.mark(result, openAPI, RequestBodyReach.schemaNames(openAPI));
        constraintSyntax().spell(constraintModels);
        additionalProperties.put("constraintModels", constraintModels);
        additionalProperties.put(
                "constraintModelsBySubtype", ConstraintChecks.bySubtypeFirst(constraintModels));
        additionalProperties.put("hasConstraintModels", !constraintModels.isEmpty());
        int modelCount = 0;
        for (final ModelsMap modelsMap : result.values()) {
            modelCount += modelsMap.getModels().size();
        }
        additionalProperties.put("modelCount", modelCount);
        noteModels(result);
        final ModelDescriptor unionDescriptor = modelDescriptor();
        if (unionDescriptor.parentForm() == ModelDescriptor.ParentForm.UNION) {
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
        if (descriptor.fieldOrder() == ModelDescriptor.FieldOrder.STRUCT_DEFAULT_LAST) {
            for (final ModelsMap modelsMap : result.values()) {
                for (final ModelMap modelMap : modelsMap.getModels()) {
                    modelMap.getModel().vars.sort(Comparator.comparing(p -> hasStructDefault(p) ? 1 : 0));
                }
            }
        }
        noteDocumentationFlags(result);
        planModelFileImports(result);
        return result;
    }

    /**
     * Whether the planner supplies the imports of every model file of this language. When it does, each
     * model carries its planned lines in {@code vendorExtensions} ({@code importLines}, {@code libraryImportLines}
     * and {@code modelImportLines}, with the matching {@code has...} flags) and the template prints them.
     * Default {@code false}.
     */
    protected boolean plansModelImports() {
        return false;
    }

    /**
     * The identifiers the model template writes by the shape of the model, which no printed type names (a decorator,
     * a codec, an error type). Each is imported as the descriptor's import table says. A language whose templates
     * write imports of their own keeps the default.
     *
     * @param view the model whose file is written
     * @param all every decided model, for a fact that lives on another model
     * @return the text the template writes, from which identifiers are read
     */
    protected List<String> templateUses(final DecidedModel view, final Map<ModelId, DecidedModel> all) {
        return Collections.emptyList();
    }

    /** Puts the planned import lines on every model of a language that {@link #plansModelImports()}. */
    private void planModelFileImports(final Map<String, ModelsMap> result) {
        if (!plansModelImports()) {
            return;
        }
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final Object view = model.vendorExtensions.get("decided");
                if (!(view instanceof DecidedModel decidedModel)) {
                    continue;
                }
                final ImportPlanner.Plan plan = planModelImports(decidedModel);
                model.vendorExtensions.put("importLines", plan.lines());
                model.vendorExtensions.put("hasImportLines", !plan.lines().isEmpty());
                model.vendorExtensions.put("libraryImportLines", plan.libraryLines());
                model.vendorExtensions.put("modelImportLines", plan.modelLines());
                model.vendorExtensions.put("hasModelImportLines", !plan.modelLines().isEmpty());
            }
        }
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
        if (carrier instanceof CodegenProperty property) {
            ext = property.vendorExtensions;
        } else if (carrier instanceof CodegenParameter parameter) {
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
                    applyMissingMessage(param, call(objs, op));
                }
            }
            if (op.bodyParam != null) {
                applyWireLiteralToParameter(op.bodyParam);
                applyMissingMessage(op.bodyParam, call(objs, op));
            }
            decoratorMap(op.vendorExtensions, OP_DECORATOR_NS).put("callName", call(objs, op));
        }
    }

    private static String call(final OperationsMap objs, final CodegenOperation op) {
        return objs.getOperations().get("classname") + "." + op.operationId;
    }

    /** Publishes what the refusal of a missing required parameter says, for a double-quoted literal. */
    private void applyMissingMessage(final CodegenParameter param, final String call) {
        param.vendorExtensions.put("missingName",
                modelDescriptor().stringBody(DecidedParameter.missingName(param), '"'));
        param.vendorExtensions.put("missingMessage",
                modelDescriptor().stringBody(DecidedParameter.missingMessage(param, call), '"'));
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
     * Claims the mapped variants of each discriminated union for it, in the order the spec declares the unions.
     *
     * @param allModels the models of the generation
     */
    void wireDiscriminatorParents(Map<String, ModelsMap> allModels) {
        DiscriminatorWiring.wireParents(allModels, openAPI == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null
                ? List.of() : new ArrayList<>(openAPI.getComponents().getSchemas().keySet()));
    }

    /**
     * Gap K: defaults each variant's discriminator property to its mapping value, where the language asks for it.
     *
     * @param result the models of the generation
     */
    void applyDiscriminatorDefaults(final Map<String, ModelsMap> result) {
        if (setsDiscriminatorDefaultOnChildren()) {
            DiscriminatorWiring.applyDefaults(result, demotesDiscriminatorFromRequiredVars(), sortVarsByDefaultValue(),
                    this::formatDiscriminatorDefaultValue, this::discriminatorDefaultFor);
        }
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
    private static final String FORMATTER_CACHE_VOLUME = "kaminoid-formatter-cache";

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

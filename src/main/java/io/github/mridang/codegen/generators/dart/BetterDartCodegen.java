package io.github.mridang.codegen.generators.dart;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import com.samskivert.mustache.Mustache;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.AbstractBetterCodegen.SchemeAuthSpec;
import io.github.mridang.codegen.generators.BarrelFileEmitter;
import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.NamingConvention;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Dart API client that uses the http package for
 * transport and dart:convert for JSON serialization. All type
 * names use PascalCase, variable and method names use camelCase
 * per Dart convention. Filenames use snake_case. The formatter
 * pass invokes dart format inside Docker to enforce canonical
 * Dart formatting.
 */
@SuppressWarnings("unused")
public class BetterDartCodegen extends AbstractBetterCodegen implements BarrelFileEmitter {

    /**
     * The names a model's own body refers to that a member of the same spelling would hide. Members
     * are camel-cased, so only the lowercase built-in types can collide with one: a member {@code int}
     * hides the type in the next {@code int? int;} reference. {@code override} is the annotation
     * name, which a member of that name would hide too. Such a property takes a numeric suffix.
     */
    @Override
    protected Set<String> reservedMemberNames() {
        return Set.of("int", "double", "num", "bool", "dynamic", "override");
    }

    /**
     * The built-in type the SDK's own templates name that a model of the same name would shadow
     * (issue #300). Dart's {@code File} is always written as {@code io.File}: the SDK imports
     * {@code dart:io} with the prefix {@code io} in every file that uses it, so a prefixed name is
     * the only spelling that cannot be shadowed, and it is used in every SDK file alike.
     */
    @Override
    protected Map<String, String> shadowableBuiltinTypes() {
        return Map.of("File", "io.File");
    }

    /** Dart always prints {@code io.File}: the prefixed {@code dart:io} import is the only spelling. */
    @Override
    protected boolean alwaysQualifyBuiltinTypes() {
        return true;
    }

    /**
     * The Dart analyzer rejects a member named like its enclosing class (MEMBER_WITH_CLASS_NAME, issue
     * #308), so a property {@code AccessToken} in the class {@code AccessToken} is renamed
     * {@code AccessTokenValue} and keeps its wire name.
     */
    @Override
    protected boolean memberMayShareTypeName() {
        return false;
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterDartCodegen.class);

    /** D168: the ResponseHeaders classes written so far, exported from the package barrel. */
    private final List<String> responseHeadersClasses = new ArrayList<>();

    protected String packageName = "openapi_client";
    protected String packageVersion = "1.0.0";

    /**
     * Initializes type mappings, template paths, and reserved
     * words for the Dart language. Type mappings convert OpenAPI
     * types to their Dart equivalents (e.g. integer to int,
     * DateTime to DateTime). Reserved words are loaded from a
     * bundled word-list.
     */
    public BetterDartCodegen() {
        outputFolder = Path.of("generated-code", "dart").toString();
        embeddedTemplateDir = templateDir = "templates/dart";

        modelTemplateFiles.put("models/model.mustache", ".dart");
        apiTemplateFiles.put("api/api.mustache", ".dart");

        modelPackage = "models";
        apiPackage = "api";

        typeMapping.put("string", "String");
        typeMapping.put("boolean", "bool");
        typeMapping.put("int", "int");
        typeMapping.put("integer", "int");
        typeMapping.put("long", "int");
        typeMapping.put("short", "int");
        typeMapping.put("float", "double");
        typeMapping.put("double", "double");
        typeMapping.put("number", "double");
        // format: decimal is the exact Decimal of package:decimal (#157). The
        // number-shaped form is picked up in getSchemaType, because the base
        // class types a number by its `number` type key and not its format.
        typeMapping.put("decimal", "Decimal");
        typeMapping.put("Decimal", "Decimal");
        // format:date → DateTime (date-only). Dart has only DateTime (no
        // civil-date type), so a `format: date` value is carried as a DateTime
        // and serialized date-only via ValueSerializer.stringifyDate, matching
        // the typed-date SDKs (and node, which does the same with JS Date).
        // The time component is never sent for a date param/field.
        typeMapping.put("date", "DateTime");
        typeMapping.put("DateTime", "DateTime");
        // 4.8: format:time → RFC 3339 partial-time (e.g. "14:30:00").
        // Dart has no civil-time type outside Flutter (TimeOfDay), and
        // pulling in Flutter for a single struct would explode the
        // dependency surface for any non-UI consumer. Keep `time` as
        // `String`; the generated object_serializer.dart ships a
        // regex-validated guard (HH:MM:SS(.fff)?) callers may use.
        // 4.8: format:duration → google.protobuf.Duration protobuf-JSON
        // ("<seconds>s", e.g. "3600s", "1.5s"). Dart's stdlib `Duration`
        // does NOT round-trip through that form (its toString() prints
        // "HH:MM:SS.mmmmmm"), so the generated iso8601_duration.dart helper
        // provides parseProtobufDuration / formatProtobufDuration to bridge
        // the wire format and `Duration`. No 3rd-party dep required.
        typeMapping.put("time", "String");
        typeMapping.put("duration", "Duration");
        typeMapping.put("array", "List");
        typeMapping.put("List", "List");
        typeMapping.put("set", "Set");
        typeMapping.put("map", "Map");
        typeMapping.put("object", "Object");
        typeMapping.put("AnyType", "Object");
        typeMapping.put("file", "Uint8List");
        typeMapping.put("binary", "Uint8List");
        typeMapping.put("ByteArray", "Uint8List");
        typeMapping.put("byte", "Uint8List");
        // UUID values are exposed as `UuidValue` from `package:uuid`. The wrapper
        // gives a typed public API (instead of a stringly-typed `String`) and
        // validates on construction (`UuidValue.fromString` throws on malformed
        // input). Serialization round-trips via `toString()` / `fromString()`.
        typeMapping.put("UUID", "UuidValue");
        typeMapping.put("URI", "String");

        // Binary surface (byte/binary/file/ByteArray) maps to `Uint8List` from
        // `dart:typed_data`. `Uint8List` IS-A `List<int>` so existing consumer
        // code that expects `List<int>` continues to compile, but generated
        // method signatures expose the tighter type. The import must be wired
        // here so the `api.mustache` `{{#imports}}` loop emits the SDK import.
        importMapping.put("Uint8List", "dart:typed_data");

        languageSpecificPrimitives =
                new HashSet<>(
                        Arrays.asList(
                                "String",
                                "bool",
                                "int",
                                "double",
                                "num",
                                "dynamic",
                                "Object",
                                "void",
                                "Null",
                                "DateTime",
                                "Duration",
                                "List<int>",
                                "Uint8List",
                                "UuidValue",
                                "Decimal"));

        reservedWords = loadReservedWords("/reserved-words/dart.txt");

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated Dart package (default: 1.0.0).").defaultValue("1.0.0"));
        cliOptions.add(CliOption.newString("repositoryUrl",
                "Source repository URL, written to the pubspec repository field and the README."));
        cliOptions.add(CliOption.newString("homepageUrl",
                "Project homepage URL, written to the pubspec homepage field and the README."));
        cliOptions.add(CliOption.newString("documentationUrl",
                "Documentation URL, written to the pubspec documentation field and the README."));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "Issue tracker URL, written to the pubspec issue_tracker field and the README."));
        cliOptions.add(CliOption.newString("authors",
                "Authors, written to the README (a pubspec has no authors field)."));
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "dart-plus";
    }

    /**
     * Core types the generated sources use unqualified. A schema named like one would shadow it
     * in every file that imports the models (D45, F173). {@code Decimal} is the one from
     * {@code package:decimal} that the models use for {@code format: decimal}.
     */
    private static final Set<String> CORE_TYPE_CLASHES =
            Set.of(
                    "String", "int", "double", "num", "bool", "List", "Map", "Set", "Object",
                    "Null", "Future", "Stream", "Type", "Function", "Duration", "DateTime", "Uri",
                    "Error", "Exception", "Iterable", "Decimal");

    /**
     * Prefixes a schema named like a {@code dart:core} type with {@code Model} (D45, F173), so
     * {@code Error} becomes {@code ModelError} instead of shadowing {@code Error}.
     */
    @Override
    public String toModelName(String name) {
        final String modelName = super.toModelName(name);
        return CORE_TYPE_CLASHES.contains(modelName) ? "Model" + modelName : modelName;
    }

    /**
     * Applies {@link #toModelName} to a reference to such a schema. The base class returns the raw
     * schema name for a {@code $ref}, so without this a property typed {@code Error} would name
     * {@code dart:core}'s {@code Error} while the model file declares {@code ModelError}.
     */
    @Override
    @SuppressWarnings("rawtypes")
    public String getSchemaType(Schema schema) {
        final String type = super.getSchemaType(schema);
        /* A number written as a decimal is the exact Decimal, the same as the string form. */
        if (("double".equals(type) || "number".equals(type))
                && schema.get$ref() == null
                && "decimal".equals(schema.getFormat())) {
            return "Decimal";
        }
        if (schema.get$ref() != null && CORE_TYPE_CLASHES.contains(type)
                && type.equals(simpleRefName(schema.get$ref()))) {
            return "Model" + type;
        }
        return type;
    }

    /**
     * The component a {@code $ref} names, without its path. A reference to a component whose
     * schema is a plain scalar resolves to that scalar, so only a reference that names a core
     * type itself is prefixed; a string alias such as {@code SnowflakeType} stays {@code String}.
     */
    static String simpleRefName(final String ref) {
        return ref.substring(ref.lastIndexOf('/') + 1);
    }

    /**
     * The header names the client always treats as sensitive. The client's set literal already
     * holds them, so a spec apiKey header with one of these names is left out of the extension.
     */
    private static final Set<String> STRIP_SET_STANDARD_HEADERS =
            Set.of("authorization", "cookie", "proxy-authorization");

    /**
     * Drops the spec apiKey header names the client's cross-origin strip set already holds. Dart
     * declares that set as a constant, which the analyzer rejects when an element repeats, and a
     * spec naming {@code Authorization} as an apiKey header would repeat {@code authorization}.
     */
    private void dropStandardHeaderNames() {
        final Object raw = additionalProperties.get("apiKeyHeaderNames");
        if (raw instanceof List) {
            final List<Map<String, Object>> kept = withoutStandardHeaderNames((List<?>) raw);
            additionalProperties.put("apiKeyHeaderNames", kept);
            additionalProperties.put("hasApiKeyHeaderNames", !kept.isEmpty());
        }
    }

    /** The entries of {@code headers} whose lowercase name is not one the client already lists. */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> withoutStandardHeaderNames(final List<?> headers) {
        final List<Map<String, Object>> kept = new ArrayList<>();
        for (final Object header : headers) {
            final Map<String, Object> entry = (Map<String, Object>) header;
            if (!STRIP_SET_STANDARD_HEADERS.contains(entry.get("nameLower"))) {
                kept.add(entry);
            }
        }
        return kept;
    }

    /**
     * Names of the arguments the generated operations add to their own signature or body. A path
     * or body parameter named like one would be declared twice, so the shared {@code toParamName}
     * suffixes it with {@code Param} (F1055).
     */
    @Override
    protected Set<String> getInjectedArgumentNames() {
        return Set.of(
                "options", "server", "requestContentType", "path", "auth", "serverUrl", "timeout",
                "headers", "maxRetries", "rawQuery",
                "queryParams", "headerParams", "cookieParts", "operationCookieValueRe", "formBody",
                "requestBody", "declaredConsumes");
    }

    /**
     * An untyped map variant ({@code Map<String, Object>}) has no type to decode into, so it takes the
     * raw payload like any other free-form variant.
     */
    @Override
    protected boolean isFreeFormUnionVariant(final org.openapitools.codegen.CodegenProperty variant) {
        return super.isFreeFormUnionVariant(variant)
                || (variant.isMap && "Map<String, Object>".equals(variant.dataType));
    }

    /**
     * Escapes a reserved word by appending an underscore suffix
     * instead of prepending one. In Dart, names starting with
     * underscore are library-private, so we avoid the prefix.
     */
    @Override
    public String escapeReservedWord(String name) {
        return name + "_";
    }

    /**
     * Keeps {@code type} and {@code function} as plain variable names. The
     * reserved-word list is matched case-insensitively and carries {@code type}
     * and {@code Function}, but neither is a Dart reserved word for a variable:
     * {@code type} is a contextual word only after {@code extension}, and
     * {@code Function} is case-sensitive, so a property named {@code type}
     * stays {@code type} instead of becoming {@code type_}.
     */
    @Override
    protected boolean shouldEscapeReservedVarName(String name) {
        return !"type".equals(name)
                && !"function".equals(name)
                && super.shouldEscapeReservedVarName(name);
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Dart client with http and dart:convert.";
    }

    /**
     * Declares Dart as the target language so that the framework
     * can apply language-specific post-processing steps.
     */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.DART;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "test/spec";
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getVarCasing() {
        return NamingConvention.CAMEL_CASE;
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getOperationIdCasing() {
        return NamingConvention.CAMEL_CASE;
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getEnumCasing() {
        return NamingConvention.CAMEL_CASE;
    }

    /**
     * Names the members of a numeric enum in lowerCamelCase, the casing
     * Dart gives every other enum member. The shared NUMBER_1 spelling
     * fails the analyzer's constant_identifier_names.
     */
    @Override
    public String toEnumVarName(String value, String datatype) {
        final String name = super.toEnumVarName(value, datatype);
        if (isNumericEnumDatatype(datatype) && name.startsWith("NUMBER_")) {
            return "number" + name.substring("NUMBER_".length()).toLowerCase(Locale.ROOT);
        }
        /* A constant named like an inherited member is a duplicate member (the analyzer rejects index). */
        if (DART_ENUM_MEMBERS.contains(name)) {
            return name + "2";
        }
        return name;
    }

    /** The members every Dart enum inherits from Enum and Object (Dart analyzer: a duplicate member). */
    private static final Set<String> DART_ENUM_MEMBERS =
            Set.of("index", "name", "values", "hashCode", "runtimeType", "toString");

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getFilenameCasing() {
        return NamingConvention.SNAKE_CASE;
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "dart:stable@sha256:6440c7d5fd8713b0706d0b6190eb2be7ad896101e225fc9d7657034b23ab0592";
    }

    /** {@inheritDoc} */
    @Override
    protected String[] getFormatterCommands() {
        // No generated file carries an '// ignore_for_file:' directive, so the
        // findings a fixed template block inevitably produces are fixed here
        // rather than silenced. A Mustache template cannot know which imports a
        // given schema or operation ends up using, so the import block is
        // emitted wide and 'unused_import' deletes exactly the ones nothing in
        // the rendered file references; the other five codes are shapes the
        // templates emit uniformly (an explicit super call, a '+'-joined
        // literal) that the analyzer wants written another way.
        //
        // The code list is an allowlist on purpose. An unrestricted 'dart fix
        // --apply' runs every fix producer in the SDK and several of them
        // cascade — 'prefer_final_locals' rewrites 'var x' to an illegal 'final
        // var x', 'unnecessary_null_checks' drops a needed '!' — so only
        // producers verified to leave the tree clean are named.
        return new String[] {
            "dart pub get",
            "dart fix --apply"
                    + " --code=unused_import"
                    + " --code=prefer_adjacent_string_concatenation"
                    + " --code=use_super_parameters"
                    + " --code=unnecessary_nullable_for_final_variable_declarations"
                    + " --code=no_leading_underscores_for_local_identifiers",
            "dart format ."
        };
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> getNumericDataTypes() {
        return Set.of("int", "double", "num");
    }

    /** {@inheritDoc} */
    @Override
    protected String enumRawType(final EnumValueKind kind, final boolean isLong) {
        switch (kind) {
            case INTEGER:
                return "int";
            case NUMBER:
                return "double";
            case BOOLEAN:
                return "bool";
            case STRING:
            default:
                return "String";
        }
    }

    /** {@inheritDoc} */
    @Override
    protected char getQuoteChar() {
        return '\'';
    }

    /** {@inheritDoc} */
    @Override
    protected boolean shouldEscapeQuotationMark() {
        return false;
    }

    /** {@inheritDoc} */
    @Override
    protected String getUniqueItemsSetType() {
        return "Set<";
    }

    /** {@inheritDoc} */
    @Override
    protected String getArrayTypeTemplate() {
        return "List<%2$s>";
    }

    /** {@inheritDoc} */
    @Override
    protected String getMapTypeTemplate() {
        return "Map<%2$s, %3$s>";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "lib";
    }

    /**
     * Returns {@code String} as the map key type because Dart
     * maps use String keys for JSON-derived schemas.
     */
    @Override
    protected String getMapKeyType() {
        return "String";
    }

    /**
     * Returns {@code Object} as the default map value type
     * for Dart's universal base type.
     */
    @Override
    protected String getMapDefaultValueType() {
        return "Object";
    }

    /**
     * Resolves user-supplied options and registers all supporting
     * files for the Dart package structure. Sets up the source
     * layout with models, api, errors, auth, and supporting
     * infrastructure in the lib/src/ directory.
     */
    @Override
    protected List<SupportingFileSpec> getSupportingFileSpecs() {
        final String srcDir = Path.of("lib", "src").toString();
        final String errorsDir = Path.of(srcDir, "errors").toString();
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        final List<SupportingFileSpec> specs = new ArrayList<>(List.of(
            new SupportingFileSpec("readme.mustache", "", "README.md"),
            new SupportingFileSpec("skills.mustache", "", "SKILLS.md"),
            new SupportingFileSpec("configuration.mustache", srcDir, "configuration.dart"),
            new SupportingFileSpec("transport_options.mustache", srcDir, "transport_options.dart"),
            new SupportingFileSpec("server_configuration.mustache", srcDir, "server_configuration.dart"),
            new SupportingFileSpec("servers.mustache", srcDir, "servers.dart"),
            new SupportingFileSpec("errors/root_exception.mustache", errorsDir, errorPrefixSnake() + "_exception.dart"),
            new SupportingFileSpec("errors/api_exception.mustache", errorsDir, "api_exception.dart"),
            new SupportingFileSpec("errors/client_exception.mustache", errorsDir, "client_exception.dart"),
            new SupportingFileSpec("errors/server_exception.mustache", errorsDir, "server_exception.dart"),
            new SupportingFileSpec("errors/bad_request_exception.mustache", errorsDir, "bad_request_exception.dart"),
            new SupportingFileSpec("errors/unauthorized_exception.mustache", errorsDir, "unauthorized_exception.dart"),
            new SupportingFileSpec("errors/forbidden_exception.mustache", errorsDir, "forbidden_exception.dart"),
            new SupportingFileSpec("errors/not_found_exception.mustache", errorsDir, "not_found_exception.dart"),
            new SupportingFileSpec("errors/conflict_exception.mustache", errorsDir, "conflict_exception.dart"),
            new SupportingFileSpec("errors/payment_required_exception.mustache", errorsDir, "payment_required_exception.dart"),
            new SupportingFileSpec("errors/method_not_allowed_exception.mustache", errorsDir, "method_not_allowed_exception.dart"),
            new SupportingFileSpec("errors/request_timeout_exception.mustache", errorsDir, "request_timeout_exception.dart"),
            new SupportingFileSpec("errors/gone_exception.mustache", errorsDir, "gone_exception.dart"),
            new SupportingFileSpec("errors/payload_too_large_exception.mustache", errorsDir, "payload_too_large_exception.dart"),
            new SupportingFileSpec("errors/unsupported_media_type_exception.mustache", errorsDir, "unsupported_media_type_exception.dart"),
            new SupportingFileSpec("errors/locked_exception.mustache", errorsDir, "locked_exception.dart"),
            new SupportingFileSpec("errors/not_implemented_exception.mustache", errorsDir, "not_implemented_exception.dart"),
            new SupportingFileSpec("errors/bad_gateway_exception.mustache", errorsDir, "bad_gateway_exception.dart"),
            new SupportingFileSpec("errors/service_unavailable_exception.mustache", errorsDir, "service_unavailable_exception.dart"),
            new SupportingFileSpec("errors/gateway_timeout_exception.mustache", errorsDir, "gateway_timeout_exception.dart"),
            new SupportingFileSpec("errors/unprocessable_entity_exception.mustache", errorsDir, "unprocessable_entity_exception.dart"),
            new SupportingFileSpec("errors/too_many_requests_exception.mustache", errorsDir, "too_many_requests_exception.dart"),
            new SupportingFileSpec("errors/internal_server_error_exception.mustache", errorsDir, "internal_server_error_exception.dart"),
            new SupportingFileSpec("errors/network_exception.mustache", errorsDir, "network_exception.dart"),
            new SupportingFileSpec("errors/network_timeout_exception.mustache", errorsDir, "network_timeout_exception.dart"),
            new SupportingFileSpec("errors/stream_exception.mustache", errorsDir, "stream_exception.dart"),
            new SupportingFileSpec("errors/response_too_large_exception.mustache", errorsDir, "response_too_large_exception.dart"),
            new SupportingFileSpec("errors/serialization_exception.mustache", errorsDir, "serialization_exception.dart"),
            new SupportingFileSpec("errors/oauth2_server_exception.mustache", errorsDir, "oauth2_server_exception.dart"),
            new SupportingFileSpec("errors/oauth2_token_exception.mustache", errorsDir, "oauth2_token_exception.dart"),
            new SupportingFileSpec("header_selector.mustache", srcDir, "header_selector.dart"),
            new SupportingFileSpec("object_serializer.mustache", srcDir, "object_serializer.dart"),
            new SupportingFileSpec("iso8601_duration.mustache", srcDir, "iso8601_duration.dart"),
            new SupportingFileSpec("value_serializer.mustache", srcDir, "value_serializer.dart"),
            new SupportingFileSpec("constraint_validator.mustache", srcDir, "constraint_validator.dart"),
            new SupportingFileSpec("trace_context_util.mustache", srcDir, "trace_context_util.dart"),
            new SupportingFileSpec("call_hook.mustache", srcDir, "call_hook.dart"),
            new SupportingFileSpec("call_info.mustache", srcDir, "call_info.dart"),
            new SupportingFileSpec("call_outcome.mustache", srcDir, "call_outcome.dart"),
            new SupportingFileSpec("api_response.mustache", srcDir, "api_http_response.dart"),
            new SupportingFileSpec("api_result.mustache", srcDir, "api_result.dart"),
            new SupportingFileSpec("api_stream_response.mustache", srcDir, "api_stream_response.dart"),
            new SupportingFileSpec("body_source.mustache", srcDir, "body_source.dart"),
            new SupportingFileSpec("body_source_files_io.mustache", srcDir, "body_source_files_io.dart"),
            new SupportingFileSpec("body_source_files_web.mustache", srcDir, "body_source_files_web.dart"),
            new SupportingFileSpec("byte_stream.mustache", srcDir, "byte_stream.dart"),
            new SupportingFileSpec("paginator.mustache", srcDir, "paginator.dart"),
            new SupportingFileSpec("page.mustache", srcDir, "page.dart"),
            new SupportingFileSpec("link_header.mustache", srcDir, "link_header.dart"),
            new SupportingFileSpec("errors/pagination_exception.mustache", errorsDir, "pagination_exception.dart"),
            new SupportingFileSpec("errors/cancelled_exception.mustache", errorsDir, "cancelled_exception.dart"),
            new SupportingFileSpec("event_stream.mustache", srcDir, "event_stream.dart"),
            new SupportingFileSpec("server_sent_event.mustache", srcDir, "server_sent_event.dart"),
            new SupportingFileSpec("stream_options.mustache", srcDir, "stream_options.dart"),
            new SupportingFileSpec("cancellation_token.mustache", srcDir, "cancellation_token.dart"),
            new SupportingFileSpec("clock.mustache", srcDir, "clock.dart"),
            new SupportingFileSpec("json_lines_stream.mustache", srcDir, "json_lines_stream.dart"),
            new SupportingFileSpec("sse_stream.mustache", srcDir, "sse_stream.dart"),
            new SupportingFileSpec("retry_after.mustache", srcDir, "retry_after.dart"),
            new SupportingFileSpec("api_client.mustache", srcDir, "api_client.dart"),
            new SupportingFileSpec("abstract_api_client.mustache", srcDir, "abstract_api_client.dart"),
            new SupportingFileSpec("default_api_client.mustache", srcDir, "default_api_client.dart"),
            new SupportingFileSpec("default_api_client_io.mustache", srcDir, "default_api_client_io.dart"),
            new SupportingFileSpec("default_api_client_web.mustache", srcDir, "default_api_client_web.dart"),
            new SupportingFileSpec("environment.mustache", srcDir, "environment.dart"),
            new SupportingFileSpec("environment_io.mustache", srcDir, "environment_io.dart"),
            new SupportingFileSpec("environment_web.mustache", srcDir, "environment_web.dart"),
            new SupportingFileSpec("base_api.mustache", Path.of(srcDir, "api").toString(), "base_api.dart"),
            new SupportingFileSpec("authenticator.mustache", Path.of(srcDir, "auth").toString(), "authenticator.dart"),
            new SupportingFileSpec("barrel.mustache", "lib", pkg + ".dart"),
            new SupportingFileSpec("pubspec.mustache", "", "pubspec.yaml"),
            new SupportingFileSpec("analysis_options.mustache", "", "analysis_options.yaml"),
            new SupportingFileSpec("makefile.mustache", "", "Makefile"),
            new SupportingFileSpec("editorconfig.mustache", "", ".editorconfig"),
            new SupportingFileSpec("gitignore.mustache", "", ".gitignore")
        ));
        if (generateExamples) {
            /* Outside lib/, so it never ships as package API; it imports the package by
             * its own name, and dart analyze covers the directory with the package rules. */
            specs.add(new SupportingFileSpec("examples/quickstart.mustache", "examples", "quickstart.dart"));
        }
        return specs;
    }

    @Override
    public void processOpts() {
        super.processOpts();

        packageName = getPropertyOrDefault("packageName", packageName);
        packageVersion = versionFromOptionOrSpec("packageVersion", packageVersion, AbstractBetterCodegen::isSemver);
        additionalProperties.put("packageName", packageName);
        additionalProperties.put(
                "userAgentDefault", packageName + "/" + packageVersion + " (dart)");

        final String srcDir = Path.of("lib", "src").toString();

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        supportingFiles.add(
                new SupportingFile("client.mustache", srcDir, clientClassFile + ".dart"));

        if (emitUnitTests()) {
            // The dev-dependency manifest: one line per dependency an emitted test
            // imports. Every client keep-lists its own package manifest, so this
            // generator-owned file is the only thing keeping the two in step.
            supportingFiles.add(
                    new SupportingFile(
                            "dev_dependencies.mustache",
                            ".openapi-generator",
                            "DEV-DEPENDENCIES"));
            // Declares every behaviour id the tests carry as a tag, so the runner does not
            // warn about undeclared tags.
            supportingFiles.add(new SupportingFile("dart_test.mustache", "", "dart_test.yaml"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/default_api_client_unit_test.mustache",
                            "test",
                            "default_api_client_unit_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/transport_options_test.mustache",
                            "test",
                            "transport_options_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/header_selector_test.mustache",
                            "test",
                            "header_selector_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/value_serializer_test.mustache",
                            "test",
                            "value_serializer_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/trace_context_util_test.mustache",
                            "test",
                            "trace_context_util_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/call_hook_test.mustache", "test", "call_hook_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/call_hook_recipe_test.mustache",
                            "test",
                            "call_hook_recipe_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/configuration_test.mustache",
                            "test",
                            "configuration_test.dart"));
        }
        if (generateTests) {
            supportingFiles.add(
                    new SupportingFile(
                            "test/testcontainers_helper.mustache",
                            "test",
                            "testcontainers_helper.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/fake_clock.mustache",
                            "test",
                            "fake_clock.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/pet_api_test.mustache", "test", "pet_api_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api/store_api_test.mustache",
                            "test",
                            "store_api_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/default_api_client_test.mustache",
                            "test",
                            "default_api_client_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/object_serializer_test.mustache",
                            "test",
                            "object_serializer_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/base_api_test.mustache", "test", "base_api_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/client_test.mustache",
                            "test",
                            "client_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/readme_test.mustache",
                            "test",
                            "readme_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api_error_test.mustache",
                            "test",
                            "api_error_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/metadata_test.mustache", "test", "metadata_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/composed_schema_test.mustache",
                            "test",
                            "composed_schema_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/server_configuration_test.mustache",
                            "test",
                            "server_configuration_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/server_variable_test.mustache",
                            "test",
                            "server_variable_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/api_result_test.mustache",
                            "test",
                            "api_result_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/event_stream_test.mustache",
                            "test",
                            "event_stream_test.dart"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/default_api_client_web_test.mustache",
                            "test",
                            "default_api_client_web_test.dart"));
        }
    }

    /**
     * Registers the authenticator tests, each only when the spec's security
     * schemes produce the authenticator it exercises. Registered here, not in
     * processOpts: the scheme flags are only set once the spec is parsed.
     */
    @Override
    protected void registerAuthSupportingFiles() {
        super.registerAuthSupportingFiles();
        if (!generateTests) {
            return;
        }
        addTestIf(hasBasicAuth, "basic_authenticator_test");
        addTestIf(hasBearerAuth, "bearer_authenticator_test");
        addTestIf(hasApiKeyAuth, "api_key_authenticator_test");
        addTestIf(hasAnyOAuth2 || hasOpenIdConnect, "oauth2_token_manager_test");
        addTestIf(
                hasOAuth2AuthorizationCode,
                "oauth2_auth_code_authenticator_test",
                "oauth2_authorization_code_authenticator_test");
        addTestIf(hasOAuth2Implicit, "oauth2_implicit_authenticator_test");
        addTestIf(hasOAuth2ClientCredentials, "oauth2_client_credentials_authenticator_test");
        addTestIf(hasOAuth2Password, "oauth2_password_authenticator_test");
        addTestIf(hasOpenIdConnect, "openid_connect_authenticator_test");
    }

    private void addTestIf(boolean condition, String template) {
        addTestIf(condition, template, template);
    }

    private void addTestIf(boolean condition, String template, String file) {
        if (condition) {
            supportingFiles.add(
                    new SupportingFile("test/" + template + ".mustache", "test", file + ".dart"));
        }
    }

    /**
     * Returns the output directory for model source files.
     * Dart models go in lib/src/models/.
     */
    @Override
    public String modelFileFolder() {
        return Path.of(outputFolder, "lib", "src", "models").toString();
    }

    /**
     * Returns the output directory for API source files.
     * Dart APIs go in lib/src/api/.
     */
    @Override
    public String apiFileFolder() {
        return Path.of(outputFolder, "lib", "src", "api").toString();
    }

    /**
     * Returns the Dart default value literal for the given schema.
     * Numeric and boolean defaults use their string representation;
     * string defaults are wrapped in single quotes.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    @Override
    public String toDefaultValue(Schema schema) {
        final Schema resolved = ModelUtils.getReferencedSchema(this.openAPI, schema);
        if ("decimal".equals(resolved.getFormat())) {
            /* A Decimal has no const constructor, so it cannot be a default of the const model. */
            return null;
        }
        final String dateDefault = toDateDefaultValue(resolved);
        if (dateDefault != null) {
            return dateDefault;
        }
        if (ModelUtils.isArraySchema(resolved) || ModelUtils.isMapSchema(resolved)) {
            /* The model is const, so a container default is a const literal (D225); the
             * nested literals are const through the outer one. A literal holding a DateTime
             * cannot be const, and postProcessModelProperty moves it to the decoder. */
            final String literal = toContainerDefaultValue(resolved);
            if (literal == null) {
                return null;
            }
            return literal.contains(DATE_TIME_PARSE) ? literal : "const " + literal;
        }
        if (ModelUtils.isIntegerSchema(resolved)
                || ModelUtils.isNumberSchema(resolved)
                || ModelUtils.isBooleanSchema(resolved)) {
            if (resolved.getDefault() != null) {
                return resolved.getDefault().toString();
            }
        } else if (ModelUtils.isStringSchema(resolved)) {
            if (resolved.getDefault() != null) {
                return "'" + escapeDartString(String.valueOf(resolved.getDefault())) + "'";
            }
        }
        return null;
    }

    /** The call a date or date-time default is written with; it has no const form. */
    private static final String DATE_TIME_PARSE = "DateTime.parse(";

    /** The call a decimal default is written with; it has no const form either. */
    private static final String DECIMAL_PARSE = "Decimal.parse(";

    /** {@inheritDoc} */
    @Override
    @Nullable
    protected String formatUnionDefault(
            final String unionType, final int branch, final String branchType, final String literal) {
        /* Only a scalar branch has a named constructor the union declares, and the constructors
         * are const, so the default stays a const expression. */
        if (!java.util.Set.of("String", "int", "double", "bool").contains(branchType)) {
            return null;
        }
        return unionType + "." + Character.toLowerCase(branchType.charAt(0))
                + branchType.substring(1) + "(" + literal + ")";
    }

    /** {@inheritDoc} */
    @Override
    protected String formatEnumDefault(final String enumType, final String member) {
        return enumType + "." + member;
    }

    /** Parses the wire text as the decoder does, so the default equals a decoded value. */
    @Override
    protected String formatDateDefault(final java.time.LocalDate date) {
        return DATE_TIME_PARSE + "'" + date + "')";
    }

    /** Parses the wire text as the decoder does, so the default equals a decoded value. */
    @Override
    protected String formatDateTimeDefault(final java.time.OffsetDateTime dateTime) {
        return DATE_TIME_PARSE + "'" + dateTime + "')";
    }

    /** Calls the model's const constructor with the properties the default sets. */
    @Override
    protected String formatModelDefault(
            final String modelType, final List<ModelDefaultField> fields) {
        final List<String> arguments = new ArrayList<>();
        for (final ModelDefaultField field : fields) {
            arguments.add(field.varName + ": " + field.literal);
        }
        return modelType + "(" + String.join(", ", arguments) + ")";
    }

    /**
     * Hands the decoder the literal of a default (D225) as {@code vendorExtensions.decodeDefault}.
     * A Dart parameter default must be a constant and {@code DateTime} has no const
     * constructor, so a default that holds a date or date-time is applied only when a payload
     * omits the key: the constructor parameter keeps no default.
     */
    private static void tagDecodeDefault(final CodegenProperty property) {
        final String literal = property.defaultValue;
        if (literal == null || literal.isEmpty()) {
            return;
        }
        property.vendorExtensions.put("decodeDefault", literal);
        if (literal.contains(DATE_TIME_PARSE) || literal.contains(DECIMAL_PARSE)) {
            property.defaultValue = null;
        }
    }

    /** {@inheritDoc} */
    @Override
    @SuppressWarnings("rawtypes")
    protected String formatArrayDefault(
            final Schema schema, final String itemType, final List<String> elements) {
        final String body = String.join(", ", elements);
        return Boolean.TRUE.equals(schema.getUniqueItems())
                ? "<" + itemType + ">{" + body + "}"
                : "<" + itemType + ">[" + body + "]";
    }

    /** {@inheritDoc} */
    @Override
    @SuppressWarnings("rawtypes")
    protected String formatMapDefault(
            final Schema schema,
            final String valueType,
            final List<Map.Entry<String, String>> entries) {
        final List<String> pairs = new ArrayList<>();
        for (final Map.Entry<String, String> entry : entries) {
            pairs.add(entry.getKey() + ": " + entry.getValue());
        }
        return "<String, " + valueType + ">{" + String.join(", ", pairs) + "}";
    }

    /**
     * Surfaces {@code format: duration} to the Dart model template under a
     * plain vendor-extension flag. OpenAPI Generator 7.12 has no
     * {@code isDuration} field on {@code CodegenProperty}, so the model
     * template's existing duration branch — which routes the property
     * through {@code parseProtobufDuration} / {@code formatProtobufDuration}
     * to bridge the protobuf-JSON {@code "<seconds>s"} wire form and Dart's
     * stdlib {@code Duration} — keys off {@code vendorExtensions.isDuration}.
     * Mirrors {@code BetterKotlinCodegen}.
     */
    @Override
    public void postProcessModelProperty(CodegenModel model, CodegenProperty property) {
        super.postProcessModelProperty(model, property);
        tagDuration(property);
        tagDecimal(property);
        propagateEnumRefBackingType(property);
        tagRequiredNullable(property);
        typeInlineEnumArray(model, property);
        typeEnumRefArray(property);
        tagDecodeDefault(property);
        constUnionDefault(property);
    }

    /**
     * A scalar union default is a constructor call in a parameter default, which must be const
     * (D235). An element of a container default is already inside a const literal, so it is not
     * written const again, which the analyzer reports as unnecessary.
     */
    private static void constUnionDefault(final CodegenProperty property) {
        if (Boolean.TRUE.equals(property.vendorExtensions.get("unionDefault"))
                && property.defaultValue != null && !property.defaultValue.startsWith("const ")) {
            property.defaultValue = "const " + property.defaultValue;
        }
    }

    /**
     * An array whose elements name a declared enum by reference is typed as a list of that enum,
     * as {@link #typeInlineEnumArray} types an inline one (D225). The shared layer can resolve an
     * inline enum to a declared enum after the array's type is set, so the container can still
     * read {@code List<String>} while its items name the enum, and the enum's member is then
     * passed where a string is expected. The container type is taken from the items here.
     */
    static void typeEnumRefArray(final CodegenProperty property) {
        final CodegenProperty items = property.items;
        if (property.isEnum || !property.isArray || items == null || !items.isEnumRef
                || items.dataType == null) {
            return;
        }
        final boolean unique = property.dataType != null && property.dataType.startsWith("Set<");
        property.dataType = (unique ? "Set<" : "List<") + items.dataType + ">";
    }

    /**
     * An array whose elements are an inline enum is typed as a list of the enum the model
     * declares, {@code List<ModelXEnum>}, like an array of a referenced enum (D225). The
     * container stops being an enum itself, so its field and codec are the container ones and
     * its items are enum references; the model still declares the enum class, which the
     * template keys on {@code dartEnumClass}.
     */
    private void typeInlineEnumArray(final CodegenModel model, final CodegenProperty property) {
        if (!property.isEnum) {
            return;
        }
        property.vendorExtensions.put("dartEnumClass", true);
        final CodegenProperty items = property.items;
        final CodegenProperty element = innermostArrayItem(property);
        if (!property.isContainer || items == null || element == null || element.allowableValues == null
                || property.enumName == null) {
            return;
        }
        final String enumType = model.classname + property.enumName;
        if (property.allowableValues == null) {
            property.allowableValues = element.allowableValues;
        }
        property.isEnum = false;
        /* Written as a reference to a declared enum, as an array of a referenced enum is. */
        element.isEnumRef = true;
        element.isEnum = false;
        element.isPrimitiveType = false;
        element.dataType = enumType;
        final boolean unique = property.dataType != null && property.dataType.startsWith("Set<");
        property.dataType = inlineEnumArrayType(
                property,
                enumType,
                t -> (unique ? "Set<" : "List<") + t + ">",
                t -> "List<" + t + ">");
    }

    /** {@inheritDoc} */
    @Override
    protected boolean rendersInlineEnumDefaults() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String formatDecimalDefault(final java.math.BigDecimal value) {
        /* A Decimal is parsed from its text, so the element keeps the digits the spec wrote. */
        return DECIMAL_PARSE + "'" + value.toPlainString() + "')";
    }

    /** {@inheritDoc} */
    @Override
    protected String containerDefaultLiteral(final String literal) {
        /* A literal holding a Decimal or a DateTime is parsed, so it cannot be const; the
         * decoder applies it (tagDecodeDefault). */
        return literal.contains(DATE_TIME_PARSE) || literal.contains(DECIMAL_PARSE)
                ? literal : "const " + literal;
    }

    /** {@inheritDoc} */
    @Override
    protected String inlineEnumType(final CodegenProperty items) {
        return currentModelClassname() + items.datatypeWithEnum;
    }

    /**
     * Marks each property the constraint validator checks (D189) with {@code dartNonNull} when its
     * field is typed non-nullable (required and not nullable, the model template's
     * {@code strictRequired}), so the validator reads it without a null check the analyzer would
     * flag as unnecessary, and reports which helper kinds the checks use (pattern, multipleOf, a
     * minimum length or size, a maximum one), so the validator emits each private helper only
     * when it is called (the analyzer rejects an unused private function).
     *
     * @param constraintModels the {@code constraintModels} additional property, a list of models
     * @return whether a pattern, a multipleOf, a minLength/minItems/minProperties and a
     *     maxLength/maxItems/maxProperties check exists, in that order
     */
    @SuppressWarnings("unchecked")
    static boolean[] tagConstraintNullability(@Nullable final Object constraintModels) {
        final boolean[] kinds = new boolean[5];
        if (!(constraintModels instanceof List)) {
            return kinds;
        }
        for (final Object item : (List<Object>) constraintModels) {
            final Object props = ((CodegenModel) item).vendorExtensions.get("constraintProps");
            if (!(props instanceof List)) {
                continue;
            }
            for (final Object entry : (List<Object>) props) {
                final Map<String, Object> view = (Map<String, Object>) entry;
                final Object prop = view.get("prop");
                view.put("dartNonNull", prop instanceof CodegenProperty
                        && ((CodegenProperty) prop).required && !((CodegenProperty) prop).isNullable);
                final boolean decimal = prop instanceof CodegenProperty && Boolean.TRUE.equals(
                        ((CodegenProperty) prop).vendorExtensions.get("isDecimalNumber"));
                final Object checks = view.get("checks");
                if (!(checks instanceof List)) {
                    continue;
                }
                for (final Object check : (List<Object>) checks) {
                    final Map<String, Object> c = (Map<String, Object>) check;
                    // A Decimal field compares only with a Decimal, so its bound is one too.
                    final boolean bound = Boolean.TRUE.equals(c.get("isMinimum"))
                            || Boolean.TRUE.equals(c.get("isMaximum"))
                            || Boolean.TRUE.equals(c.get("isExclusiveMinimum"))
                            || Boolean.TRUE.equals(c.get("isExclusiveMaximum"));
                    if (bound && decimal) {
                        c.put("comparand", "Decimal.parse('" + c.get("limit") + "')");
                        kinds[4] = true;
                    } else {
                        /* dart2js compiles an int to a JavaScript number, so an integer bound beyond
                         * 2^53 is written as the double it rounds to; the VM compares int and double. */
                        c.put(
                                "comparand",
                                String.valueOf(
                                        Boolean.TRUE.equals(c.get("limitBeyondDouble"))
                                                ? c.get("limitDouble")
                                                : c.get("limit")));
                    }
                    kinds[0] |= Boolean.TRUE.equals(c.get("isPattern"));
                    kinds[1] |= Boolean.TRUE.equals(c.get("isMultipleOf"));
                    kinds[2] |= Boolean.TRUE.equals(c.get("isMinLength"))
                            || Boolean.TRUE.equals(c.get("isMinItems"))
                            || Boolean.TRUE.equals(c.get("isMinProperties"));
                    kinds[3] |= Boolean.TRUE.equals(c.get("isMaxLength"))
                            || Boolean.TRUE.equals(c.get("isMaxItems"))
                            || Boolean.TRUE.equals(c.get("isMaxProperties"));
                }
            }
        }
        return kinds;
    }

    /**
     * Splits the {@code required} flag for the model template: a property that is both required
     * and nullable keeps its key mandatory on the wire but accepts and writes an explicit null,
     * so it is typed {@code T?}, decoded through the nullable branch, and always written. Every
     * other required property stays strict.
     *
     * @param property the model property to tag
     */
    static void tagRequiredNullable(final CodegenProperty property) {
        final boolean requiredNullable = property.required && property.isNullable;
        property.vendorExtensions.put("requiredNullable", requiredNullable);
        property.vendorExtensions.put("strictRequired", property.required && !requiredNullable);
    }

    /**
     * Sets the {@code isDuration} vendor-extension flag on the property and on
     * every nested container leaf ({@code items}). The model template's
     * scalar duration branch keys off {@code vendorExtensions.isDuration}, and
     * the array/map {@code toJson} and {@code deserialize_arg} leaf branches
     * read the same flag off {@code items}; OpenAPI Generator only carries
     * {@code dataFormat} on the leaf node, so the flag must be lifted onto the
     * whole items chain for a {@code List<Duration>} / {@code Map<String,
     * Duration>} (or nested) field to serialise via {@code
     * formatProtobufDuration} rather than dumping a raw {@code Duration}.
     */
    private void tagDuration(CodegenProperty property) {
        if (property == null) {
            return;
        }
        property.vendorExtensions.put("isDuration", "duration".equals(property.dataFormat));
        tagDuration(property.items);
    }

    /**
     * Sets the {@code isDecimal}, {@code isDecimalNumber} and {@code isDecimalString} flags on
     * the property and on every nested container leaf ({@code items}). A {@code Decimal} is read
     * and written through its own helpers: the number-shaped form from the source text of the
     * JSON number and back as a bare number, the string-shaped form from and to a JSON string.
     *
     * @param property the property to tag
     */
    static void tagDecimal(@Nullable final CodegenProperty property) {
        if (property == null) {
            return;
        }
        final boolean decimal = "Decimal".equals(property.dataType);
        final boolean string = decimal && "string".equals(property.openApiType);
        property.vendorExtensions.put("isDecimal", decimal);
        property.vendorExtensions.put("isDecimalNumber", decimal && !string);
        property.vendorExtensions.put("isDecimalString", string);
        tagDecimal(property.items);
    }

    /**
     * A property that is a {@code $ref} to a top-level enum ({@code isEnumRef})
     * does not inherit the referenced enum's backing primitive, so its own
     * {@code isInteger}/{@code isLong} flags are false even when the enum is
     * integer-backed. Dart deserializes such fields with an explicit cast
     * ({@code Enum.fromJson(json['x'] as int)}), so the template needs the
     * backing type at the property. Resolve the referenced enum schema and lift
     * its integer-ness onto the property; string-backed enums are unaffected.
     */
    @SuppressWarnings("rawtypes")
    private void propagateEnumRefBackingType(CodegenProperty property) {
        if (property.items != null) {
            propagateEnumRefBackingType(property.items);
        }
        if (!property.isEnumRef || this.openAPI == null) {
            return;
        }
        final String enumName = property.complexType != null ? property.complexType : property.dataType;
        if (enumName == null || openAPI.getComponents() == null) {
            return;
        }
        final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        if (schemas == null) {
            return;
        }
        final Schema referenced = schemas.get(enumName);
        if (referenced != null && ModelUtils.isIntegerSchema(referenced)) {
            property.isInteger = true;
            property.isLong = ModelUtils.isLongSchema(referenced);
        }
    }

    /**
     * Resolves the declared default enum variant identifier after the base
     * pass has normalized enum default values and computed each enumVar's
     * {@code nameLowercase}. Runs in {@code postProcessModels} (not
     * {@code postProcessModelProperty}) because both inputs — the quoted-wire
     * {@code defaultValue} (set by {@code fixEnumDefaultValue}) and the
     * {@code nameLowercase} enumVar key (set by the ghost-enum strip) — are
     * only present here.
     */
    @Override
    public ModelsMap postProcessModels(ModelsMap objs) {
        final ModelsMap result = super.postProcessModels(objs);
        for (final ModelMap modelMap : result.getModels()) {
            final CodegenModel model = modelMap.getModel();
            if (model == null) {
                continue;
            }
            for (final CodegenProperty prop : model.vars) {
                setDefaultEnumVarName(prop);
                applySiblingEnumDefault(prop);
                resolveEnumRefDefault(prop);
            }
        }
        return result;
    }

    /**
     * Realises a tuple schema (D188, #85) for the Dart template. A tuple is a Dart 3 record, which
     * cannot carry a {@code fromJson} factory, so each tuple model gets the base name of its two
     * top-level codec functions, and every property or array item that names a tuple gets the same
     * base name, so the model template calls the codec. Each item gets the expression that writes
     * it, reading the record field by its position ({@code $1} for the first item).
     */
    private static void markTuples(final Map<String, ModelsMap> objs) {
        final Map<String, String> codecs = new HashMap<>();
        for (final ModelsMap modelsMap : objs.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (Boolean.TRUE.equals(model.vendorExtensions.get("isTuple"))) {
                    codecs.put(model.classname, lowerFirst(model.classname));
                }
            }
        }
        if (codecs.isEmpty()) {
            return;
        }
        for (final ModelsMap modelsMap : objs.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                for (final CodegenProperty prop : model.vars) {
                    markTupleReference(prop, codecs);
                    if (prop.items != null) {
                        markTupleReference(prop.items, codecs);
                    }
                }
            }
        }
        for (final ModelsMap modelsMap : objs.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (!codecs.containsKey(model.classname)) {
                    continue;
                }
                model.vendorExtensions.put("dartTupleCodec", codecs.get(model.classname));
                model.vendorExtensions.put("dartTupleOne", model.vars.size() == 1);
                for (int i = 0; i < model.vars.size(); i++) {
                    final CodegenProperty item = model.vars.get(i);
                    item.vendorExtensions.put("dartTupleEncode", encodeTupleItem(item, "$" + (i + 1)));
                }
            }
        }
    }

    /** Gives a property or array item that holds a tuple the codec base name of that tuple. */
    private static void markTupleReference(final CodegenProperty prop, final Map<String, String> codecs) {
        if (prop.isArray || prop.isMap) {
            return;
        }
        final String codec = codecs.get(prop.complexType);
        if (codec != null) {
            prop.vendorExtensions.put("dartTupleCodec", codec);
        }
    }

    /**
     * The Dart expression that writes one tuple item as its JSON value. A nested tuple, an enum, a
     * temporal, uuid, duration, decimal or byte value and a model each go through the function that
     * encodes it; a container and a primitive are written as they are.
     */
    private static String encodeTupleItem(final CodegenProperty item, final String field) {
        final String value = "value." + field;
        final Object codec = item.vendorExtensions.get("dartTupleCodec");
        if (codec != null) {
            return codec + "ToJson(" + value + ")";
        }
        if (item.isArray || item.isMap) {
            return value;
        }
        if (item.isEnum || item.isEnumRef) {
            return value + ".toJson()";
        }
        if (item.isDateTime) {
            return "formatDateTimeOffset(" + value + ")";
        }
        if (item.isDate) {
            return value + ".toIso8601String().substring(0, 10)";
        }
        if (item.isUuid) {
            return value + ".toString()";
        }
        if (Boolean.TRUE.equals(item.vendorExtensions.get("isDuration"))) {
            return "formatProtobufDuration(" + value + ")";
        }
        if (Boolean.TRUE.equals(item.vendorExtensions.get("isDecimalString"))) {
            return "decimalText(" + value + ")";
        }
        if (item.isByteArray) {
            return "base64Encode(" + value + ")";
        }
        return item.isPrimitiveType ? value : value + ".toJson()";
    }

    private static String lowerFirst(final String name) {
        return name.isEmpty() ? name : Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }

    /**
     * Gives every oneOf variant of a model the expression that decodes it, as
     * {@code vendorExtensions.dartVariantDecode}, so the model template emits it as it is. The
     * decision is made here, once per variant, and not in the template's branches.
     */
    private static void markVariantDecodes(final Map<String, ModelsMap> objs) {
        for (final ModelsMap modelsMap : objs.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.getComposedSchemas() == null || model.getComposedSchemas().getOneOf() == null) {
                    continue;
                }
                for (final CodegenProperty variant : model.getComposedSchemas().getOneOf()) {
                    variant.vendorExtensions.put("dartVariantDecode", variantDecode(variant));
                    variant.vendorExtensions.put("dartScalarVariant", isScalarVariant(variant));
                }
            }
        }
    }

    /**
     * The expression that decodes a oneOf variant from {@code json}. A map variant decodes through
     * {@code deserializeMap} with the element decoder of its values. A scalar or array variant
     * (a string, an enum, a date, an array) is decoded from its JSON value through the shared
     * element decoder, so {@code String} is never asked for a {@code fromJson}. Any other variant
     * is a model, decoded through its own {@code fromJson}.
     */
    static String variantDecode(final CodegenProperty variant) {
        if (variant.isMap) {
            return "deserializeMap(json, " + elementDecoder(variant.items) + ")";
        }
        if (isScalarVariant(variant)) {
            return "(" + elementDecoder(variant) + ")(json)";
        }
        return variant.dataType + ".fromJson(json)";
    }

    /**
     * Whether a oneOf variant is decoded from its JSON value rather than from a JSON object, so the
     * union tries it before it requires a {@code Map} (the union's {@code fromJson} guard). A map
     * is decoded from a map and is not one of these.
     */
    static boolean isScalarVariant(final CodegenProperty variant) {
        if (variant.isMap) {
            return false;
        }
        return variant.isArray
                || variant.isByteArray
                || variant.isEnum
                || variant.isEnumRef
                || variant.isDateTime
                || variant.isDate
                || variant.isUuid
                || variant.isPrimitiveType
                || Boolean.TRUE.equals(variant.vendorExtensions.get("isDuration"));
    }

    /**
     * Renders the element decoder of a container's values from the shared {@code deserialize_arg}
     * partial, so the leaf rules (enums, dates, decimals, nested containers) live in one place.
     */
    private static String elementDecoder(final CodegenProperty items) {
    return Mustache.compiler()
                .escapeHTML(false)
                .withLoader(
                        name ->
                                new InputStreamReader(
                                        Objects.requireNonNull(
                                                BetterDartCodegen.class
                                                        .getClassLoader()
                                                        .getResourceAsStream(
                                                                "templates/dart/"
                                                                        + name
                                                                        + ".mustache"),
                                                name),
                                        StandardCharsets.UTF_8))
                .compile("{{>deserialize_arg}}")
                .execute(items)
                .trim();
    }

    /**
     * Realises a classic allOf base and its children (S4) for the Dart template. The shared pass
     * marks them with {@code x-} keys; this pass copies what the template reads under names
     * without the prefix, lists the subtypes a base decodes to (only children that compose it, so
     * a mapping to an unrelated schema never becomes a return of the wrong type), adds the imports
     * each side needs, and records the class that declares each property's enum, so an inherited
     * enum keeps the base's type.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(final Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                registerModelFile(modelMap.getModel().classname);
            }
        }
        markTuples(result);
        markVariantDecodes(result);
        final Map<String, CodegenModel> byName = new HashMap<>();
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                byName.put(modelMap.getModel().classname, modelMap.getModel());
            }
        }
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final boolean isBase = Boolean.TRUE.equals(model.vendorExtensions.get("x-allof-base"));
                final boolean isChild = Boolean.TRUE.equals(model.vendorExtensions.get("x-allof-child"));
                final String parent = isChild
                        ? String.valueOf(model.vendorExtensions.get("x-allof-base-name"))
                        : model.classname;
                model.vendorExtensions.put("dartAllOfBase", isBase);
                model.vendorExtensions.put("dartAllOfChild", isChild);
                if (isChild) {
                    model.vendorExtensions.put("dartAllOfParent", parent);
                    model.imports.add(parent);
                }
                for (final CodegenProperty prop : model.vars) {
                    final boolean inherited = isChild
                            && Boolean.TRUE.equals(prop.vendorExtensions.get("x-inherited"));
                    prop.vendorExtensions.put("dartInherited", inherited);
                    prop.vendorExtensions.put("dartOwner", inherited ? parent : model.classname);
                }
                if (isBase && model.discriminator != null) {
                    final List<Map<String, String>> subtypes = new ArrayList<>();
                    for (final CodegenDiscriminator.MappedModel mapped
                            : model.discriminator.getMappedModels()) {
                        final CodegenModel child = byName.get(mapped.getModelName());
                        if (child == null
                                || !Boolean.TRUE.equals(child.vendorExtensions.get("x-allof-child"))
                                || !model.classname.equals(
                                        String.valueOf(child.vendorExtensions.get("x-allof-base-name")))) {
                            continue;
                        }
                        final Map<String, String> entry = new HashMap<>();
                        entry.put("mappingName", mapped.getMappingName());
                        entry.put("modelName", child.classname);
                        subtypes.add(entry);
                        model.imports.add(child.classname);
                    }
                    model.vendorExtensions.put("dartSubtypes", subtypes);
                }
                if (isBase || isChild) {
                    refreshDartImports(modelMap, model);
                }
            }
        }
        final boolean[] constraintKinds = tagConstraintNullability(additionalProperties.get("constraintModels"));
        additionalProperties.put("dartConstraintHasPattern", constraintKinds[0]);
        additionalProperties.put("dartConstraintHasMultipleOf", constraintKinds[1]);
        additionalProperties.put("dartConstraintHasMinSize", constraintKinds[2]);
        additionalProperties.put("dartConstraintHasMaxSize", constraintKinds[3]);
        additionalProperties.put("dartConstraintHasDecimal", constraintKinds[4]);
        return result;
    }

    /** Rebuilds the {@code dartImports} context of a model after its imports changed. */
    private void refreshDartImports(final ModelMap modelMap, final CodegenModel model) {
        final List<Map<String, String>> importList = new ArrayList<>();
        for (final String importName : model.imports) {
            if (!languageSpecificPrimitives.contains(importName)
                    && !typeMapping.containsValue(importName)) {
                final Map<String, String> entry = new HashMap<>();
                entry.put("classname", importName);
                entry.put("filename", toModelFilename(importName));
                importList.add(entry);
            }
        }
        modelMap.put("dartImports", importList);
        modelMap.put("hasDartImports", !importList.isEmpty());
    }

    /**
     * Gives a property whose {@code $ref} to an enum carries a sibling {@code default} (an OAS
     * 3.1 keyword next to the reference, F866) the same default a component default gets: the
     * shared generator records it as {@code siblingDefault}, and the property has no default of
     * its own because the base class resolves the reference first. It is handed to
     * {@link #resolveEnumRefDefault} as the quoted wire value, which turns it into the typed
     * member, so the constructor, the decode of an absent key and the encode all see it. A
     * component default already on the property wins.
     */
    static void applySiblingEnumDefault(final CodegenProperty property) {
        if (!property.isEnumRef
                || property.defaultValue != null
                || !Boolean.TRUE.equals(property.vendorExtensions.get("siblingDefaultIsEnum"))) {
            return;
        }
        final Object wire = property.vendorExtensions.get("siblingDefault");
        if (wire != null) {
            property.defaultValue = "'" + wire + "'";
        }
    }

    /**
     * A property that is a {@code $ref} to a top-level enum carries the
     * referenced schema's {@code default} as a bare wire literal ({@code
     * 'green'}), which is not assignable to the typed enum field and is not a
     * constant the {@code const} constructor can use. Rewrite it to the
     * declared enum member ({@code Swatch.green}), named exactly as the
     * enum's own declaration names it. A default that matches none of the
     * enum's values is dropped, since no member could represent it.
     */
    @SuppressWarnings("rawtypes")
    private void resolveEnumRefDefault(CodegenProperty property) {
        if (!property.isEnumRef || property.defaultValue == null || this.openAPI == null) {
            return;
        }
        final String enumName =
                property.complexType != null ? property.complexType : property.dataType;
        final Map<String, Schema> schemas =
                openAPI.getComponents() == null ? null : openAPI.getComponents().getSchemas();
        final Schema referenced = schemas == null ? null : schemas.get(enumName);
        final String wanted = unquote(property.defaultValue);
        if (referenced != null && referenced.getEnum() != null) {
            for (final Object value : referenced.getEnum()) {
                if (value != null && sameEnumMember(property, String.valueOf(value), wanted)) {
                    final String datatype = property.isInteger || property.isLong ? "int" : "String";
                    property.defaultValue =
                            property.dataType
                                    + "."
                                    + enumMemberName(referenced, String.valueOf(value), datatype);
                    return;
                }
            }
        }
        property.defaultValue = null;
    }

    /**
     * For an enum property carrying a schema {@code default}, resolves the
     * declared variant identifier (the {@code nameLowercase} the model
     * template uses when it emits the enum's variants) for the variant whose
     * wire value equals the default, and exposes it as the
     * {@code defaultEnumVarName} vendor extension.
     *
     * <p>The template previously rendered the default as
     * {@code {{#lambda.camelcase}}{{{defaultValue}}}{{/lambda.camelcase}}} —
     * a re-camelcased copy of the wire literal. That coincides with the
     * declared variant only for single lowercase words; a wire value such as
     * {@code not-available} or {@code IN_STOCK} would reference a
     * non-existent constant (variants are declared with {@code nameLowercase},
     * not a re-camelcased copy). Matching against the actual enumVars keeps
     * the default pointing at the same identifier the declaration uses.
     */
    @SuppressWarnings("unchecked")
    private void setDefaultEnumVarName(CodegenProperty property) {
        if (property.vendorExtensions.get("enumDefaultMember") instanceof String) {
            // A non-string enum's member is matched by value in the shared layer (AbstractBetterCodegen).
            property.vendorExtensions.put(
                    "defaultEnumVarName", property.vendorExtensions.get("enumDefaultMember"));
            return;
        }
        if (!property.isEnum
                || property.defaultValue == null
                || property.allowableValues == null) {
            return;
        }
        final Object enumVars = property.allowableValues.get("enumVars");
        if (!(enumVars instanceof List)) {
            return;
        }
        final String wanted = unquote(property.defaultValue);
        for (final Map<String, Object> ev : (List<Map<String, Object>>) enumVars) {
            final Object value = ev.get("value");
            final Object nameLowercase = ev.get("nameLowercase");
            if (value != null
                    && nameLowercase != null
                    && sameEnumMember(property, unquote(String.valueOf(value)), wanted)) {
                property.vendorExtensions.put(
                        "defaultEnumVarName", String.valueOf(nameLowercase));
                return;
            }
        }
    }

    /** Dart declares each enum member by its lowercase identifier, so a default names that spelling. */
    @Override
    protected String enumMemberIdentifierKey() {
        return "nameLowercase";
    }

    /** Strips a single layer of surrounding single or double quotes. */
    private static String unquote(String literal) {
        if (literal.length() >= 2
                && ((literal.charAt(0) == '\''
                                && literal.charAt(literal.length() - 1) == '\'')
                        || (literal.charAt(0) == '"'
                                && literal.charAt(literal.length() - 1) == '"'))) {
            return literal.substring(1, literal.length() - 1);
        }
        return literal;
    }

    /**
     * Keep {@code isEnum} on string-typed properties so the Dart
     * model template can emit typed enums (idiomatic Dart) instead
     * of erasing them to {@code String}. The template uses
     * {@code {{dataType}}.fromJson} for inline enums which expects
     * the typed enum class to exist; we generate it at the
     * top-of-file as a normal enum.
     */
    @Override
    protected boolean clearsEnumOnPrimitives() {
        return false;
    }

    /**
     * Enables Gap K (auto-inject discriminator on serialise) for
     * Dart. The Dart constructor template branches on
     * {@code defaultValue} per field, so subtype classes gain
     * {@code DryFood({this.foodType = 'dry', required this.weightKg})}.
     */
    @Override
    protected boolean setsDiscriminatorDefaultOnChildren() {
        return true;
    }

    /** Dart string literals use single quotes by convention. */
    @Override
    protected String formatDiscriminatorDefaultValue(String mappingName) {
        return "'" + mappingName + "'";
    }

    /** {@inheritDoc} */
    @Override
    protected boolean filtersOneOfAnyOfPrimitives() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String getModelImportContextKey() {
        return "dartImports";
    }

    /**
     * Returns the operation signature arguments with the per-operation server placed before the
     * optional-parameters object: required parameters, then server, then options. Adding security
     * to an operation adds the options argument, and it must never move an existing server
     * argument.
     *
     * @param args the shared signature arguments (path, body, options, server)
     * @return a new list with the server entry directly before the options entry
     */
    static List<Map<String, Object>> serverBeforeOptions(final List<Map<String, Object>> args) {
        final List<Map<String, Object>> result = new ArrayList<>();
        Map<String, Object> options = null;
        for (final Map<String, Object> arg : args) {
            if (Boolean.TRUE.equals(arg.get("isOptions"))) {
                options = arg;
            } else if (Boolean.TRUE.equals(arg.get("isServer"))) {
                result.add(arg);
                if (options != null) {
                    result.add(options);
                    options = null;
                }
            } else {
                result.add(arg);
            }
        }
        if (options != null) {
            result.add(options);
        }
        return result;
    }

    /** Reports whether {@code name} is the generated class name of a component schema. */
    private boolean isComponentModelName(final String name) {
        if (openAPI == null
                || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return false;
        }
        for (final String key : openAPI.getComponents().getSchemas().keySet()) {
            if (name.equals(toModelName(key))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Publishes {@code credentialEnvVars}, the environment variables the generated
     * authenticators really read (F862), for the README and SKILLS templates. The shared
     * {@code securitySchemeEnvVars} also names variables for the OAuth schemes, which read none,
     * so documenting that list would promise variables that do nothing.
     */
    @Override
    public void processOpenAPI(final OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        dropStandardHeaderNames();
        // The barrel exports a file only when the registration above emits it. Two of those
        // files are shared by several schemes, so the barrel needs the disjunction as one flag.
        additionalProperties.put(
                "hasClientAuthMethod", hasOAuth2ClientCredentials || hasOAuth2Password);
        additionalProperties.put("hasOAuth2TokenManager", hasAnyOAuth2 || hasOpenIdConnect);
        final List<Map<String, Object>> read = new ArrayList<>();
        final Object shared = additionalProperties.get("securitySchemeEnvVars");
        if (shared instanceof List && openAPI.getComponents() != null
                && openAPI.getComponents().getSecuritySchemes() != null) {
            for (final Object item : (List<?>) shared) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> entry = (Map<String, Object>) item;
                final SecurityScheme scheme =
                        openAPI.getComponents().getSecuritySchemes().get(entry.get("schemeId"));
                if (scheme != null && readsEnvironment(scheme, String.valueOf(entry.get("field")))) {
                    final SchemeAuthSpec spec =
                            buildSchemeAuthSpec(String.valueOf(entry.get("schemeId")), scheme);
                    if (spec != null) {
                        final Map<String, Object> mapped = new HashMap<>(entry);
                        mapped.put("baseClass", spec.baseClass());
                        read.add(mapped);
                    }
                }
            }
        }
        additionalProperties.put("credentialEnvVars", read);
        additionalProperties.put("hasCredentialEnvVars", !read.isEmpty());
        additionalProperties.put("credentialSchemes", credentialSchemes(read));
        additionalProperties.put("clientSchemes", clientSchemes(openAPI));
        additionalProperties.put("metadataUrlSchemes", metadataUrlSchemes);
        additionalProperties.put("deviceSchemes", deviceSchemes);
    }

    /** The first per-scheme device authorization authenticator, for authoauthtwodevice706 (D191). */
    private final List<Map<String, Object>> deviceSchemes = new ArrayList<>();

    /** The first per-scheme authenticator that declares an oauth2MetadataUrl, for authscheme700. */
    private final List<Map<String, Object>> metadataUrlSchemes = new ArrayList<>();

    /**
     * Lists the credentials the client accepts (F857): one per distinct security scheme, named
     * after the scheme, as {@code schemeName} (the key in the spec) and {@code paramName} (the
     * Dart argument).
     *
     * @param openAPI the parsed document
     * @return the schemes the generator builds an authenticator for, in declaration order
     */
    static List<Map<String, Object>> clientSchemes(final OpenAPI openAPI) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (openAPI.getComponents() == null
                || openAPI.getComponents().getSecuritySchemes() == null) {
            return out;
        }
        for (final String name : openAPI.getComponents().getSecuritySchemes().keySet()) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("schemeName", name);
            entry.put("paramName", NamingConvention.CAMEL_CASE.apply(name));
            out.add(entry);
        }
        return out;
    }

    /**
     * Groups the variables the authenticators read by security scheme, for the generated test
     * of the per-scheme authenticators: the class name, a Dart map literal that sets every
     * variable of the scheme, and the first variable name.
     *
     * @param read the entries of {@code credentialEnvVars}, in scheme order
     * @return one entry per scheme with {@code className}, {@code environment} and
     *     {@code firstVariable}
     */
    static List<Map<String, Object>> credentialSchemes(final List<Map<String, Object>> read) {
        final Map<String, List<Map<String, Object>>> bySchemeId = new LinkedHashMap<>();
        for (final Map<String, Object> entry : read) {
            bySchemeId
                    .computeIfAbsent(String.valueOf(entry.get("schemeId")), k -> new ArrayList<>())
                    .add(entry);
        }
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map.Entry<String, List<Map<String, Object>>> scheme : bySchemeId.entrySet()) {
            final String className = wrapperClassName(scheme.getKey(),
                    String.valueOf(scheme.getValue().get(0).get("baseClass")));
            final Map<String, Object> entry = new HashMap<>();
            entry.put("className", className);
            entry.put("environment", environmentLiteral(scheme.getValue(), null));
            entry.put("firstVariable", String.valueOf(scheme.getValue().get(0).get("envName")));
            final Map<String, Object> catalogue = authSchemeTest(className, scheme.getValue());
            entry.put("hasAuthSchemeTest", catalogue != null);
            if (catalogue != null) {
                entry.putAll(catalogue);
            }
            out.add(entry);
        }
        return out;
    }

    /**
     * The name of the generated authenticator class of a scheme. An OAuth2 scheme's wrapper names
     * its flow after the scheme (MachineAuthClientCredentialsAuthenticator); the others take the
     * plain scheme name.
     */
    static String wrapperClassName(final String schemeId, final String baseClass) {
        final String flow;
        switch (baseClass) {
            case "OAuth2ClientCredentialsAuthenticator":
                flow = "ClientCredentials";
                break;
            case "OAuth2PasswordAuthenticator":
                flow = "Password";
                break;
            case "OAuth2AuthorizationCodeAuthenticator":
                flow = "AuthorizationCode";
                break;
            case "OAuth2ImplicitAuthenticator":
                flow = "Implicit";
                break;
            case "OAuth2DeviceAuthorizationAuthenticator":
                flow = "DeviceAuthorization";
                break;
            default:
                flow = "";
        }
        return schemeClassName(schemeId, flow) + flow + "Authenticator";
    }

    /** A Dart map literal that sets each variable of a scheme; {@code emptyName} is set to ''. */
    private static String environmentLiteral(
            final List<Map<String, Object>> fields, @Nullable final String emptyName) {
        final StringBuilder literal = new StringBuilder("{");
        for (final Map<String, Object> field : fields) {
            final String name = String.valueOf(field.get("envName"));
            literal.append(literal.length() > 1 ? ", " : "")
                    .append('\'').append(name).append("': '")
                    .append(name.equals(emptyName) ? "" : "value").append('\'');
        }
        return literal.append('}').toString();
    }

    /**
     * The catalogue case an OAuth or OpenID Connect scheme carries (authscheme 008, 013 to 016):
     * the test name, the variable that is set to an empty value, and the map literal that sets
     * the other variables. A scheme of another kind carries none.
     *
     * @return the three entries to merge into the scheme, or {@code null} when it has no case
     */
    @Nullable
    static Map<String, Object> authSchemeTest(
            final String className, final List<Map<String, Object>> fields) {
        final String baseClass = String.valueOf(fields.get(0).get("baseClass"));
        final String id;
        final String emptyField;
        final String description;
        switch (baseClass) {
            case "OpenIdConnectAuthenticator":
                id = "008";
                emptyField = "clientId";
                description = "the " + className
                        + " treats an empty environment variable as unset and names it";
                break;
            case "OAuth2ClientCredentialsAuthenticator":
                id = "013";
                emptyField = "clientSecret";
                description = "an empty environment variable for the client credentials scheme"
                        + " credential is treated as unset and fails naming the variable";
                break;
            case "OAuth2PasswordAuthenticator":
                id = "014";
                emptyField = "username";
                description = "an empty environment variable for the password scheme credential"
                        + " is treated as unset and fails naming the variable";
                break;
            case "OAuth2AuthorizationCodeAuthenticator":
                id = "015";
                emptyField = "clientId";
                description = "an empty environment variable for the authorization code scheme"
                        + " credential is treated as unset and fails naming the variable";
                break;
            case "OAuth2ImplicitAuthenticator":
                id = "016";
                emptyField = "clientId";
                description = "an empty environment variable for the implicit scheme credential"
                        + " is treated as unset and fails naming the variable";
                break;
            default:
                return null;
        }
        String emptyName = null;
        for (final Map<String, Object> field : fields) {
            if (emptyField.equals(field.get("field"))) {
                emptyName = String.valueOf(field.get("envName"));
            }
        }
        if (emptyName == null) {
            return null;
        }
        final Map<String, Object> out = new HashMap<>();
        out.put("authSchemeTestName", description);
        out.put("authSchemeTestId", "authscheme" + id);
        out.put("emptyVariable", emptyName);
        out.put("emptyEnvironment", environmentLiteral(fields, emptyName));
        return out;
    }

    /** Reports whether the authenticator of {@code scheme} reads {@code field} from the environment. */
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only HTTP scheme constants (basic/bearer)")
    private static boolean readsEnvironment(final SecurityScheme scheme, final String field) {
        if (scheme.getType() == SecurityScheme.Type.APIKEY) {
            return "apiKey".equals(field);
        }
        if (scheme.getType() == SecurityScheme.Type.OAUTH2
                || scheme.getType() == SecurityScheme.Type.OPENIDCONNECT) {
            return "clientId".equals(field) || "clientSecret".equals(field)
                    || "username".equals(field) || "password".equals(field)
                    || "redirectUri".equals(field);
        }
        if (scheme.getType() != SecurityScheme.Type.HTTP || scheme.getScheme() == null) {
            return false;
        }
        final String kind = scheme.getScheme().toLowerCase(Locale.ROOT);
        return ("basic".equals(kind) && ("username".equals(field) || "password".equals(field)))
                || ("bearer".equals(kind) && "token".equals(field));
    }

    /** {@inheritDoc} */
    @Override
    protected boolean filtersOperationImports() {
        return true;
    }

    /**
     * Every operation takes an Options object (F827), so the per-call timeout, headers and
     * retry budget have a slot on an operation that has no parameters of its own, and adding a
     * parameter later never changes the signature.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> uploads = (Map<String, Object>) objs.get("operations");
        if (uploads != null && uploads.get("operation") instanceof List) {
            for (final CodegenOperation op : (List<CodegenOperation>) uploads.get("operation")) {
                markBinaryUpload(op);
                markMultipartFiles(op);
                /* A List<Decimal> or Map<String, Decimal> response decodes through the same
                 * container leaf as a model field, so its items carry the same flags. */
                tagDecimal(op.returnProperty);
            }
        }
        objs = super.postProcessOperationsWithModels(objs, allModels);

        // Optional request-content-type selector (decision H3). An operation
        // that declares MORE THAN ONE request Content-Type (e.g. setPetAvatar:
        // image/jpeg, image/png, application/json) otherwise collapses to the
        // first declared type (`effectiveConsumes`), leaving the others
        // unreachable. We surface a Dart-scoped `hasMultipleConsumes` flag on
        // the existing `op` decorator map so the api template can emit an
        // OPTIONAL trailing `requestContentType` parameter for exactly those
        // operations. When the caller leaves it null the call defaults to the
        // first declared type (`effectiveConsumes`), so existing call sites
        // keep compiling and sending the first type unchanged. This is a
        // language-scoped, non-x-* decorator flag (it lives in the same `op`
        // namespace as `effectiveConsumes`) and touches no shared codegen.
        final Map<String, Object> operations =
                (Map<String, Object>) objs.get("operations");
        if (operations != null) {
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                final Map<String, Map<String, String>> errorImports = new java.util.LinkedHashMap<>();
                for (final CodegenOperation op : ops) {
                    if (op.vendorExtensions == null) {
                        op.vendorExtensions = new HashMap<>();
                    }
                    // The `op` decorator map (populated by the shared
                    // populateOperationDecorators) already holds
                    // effectiveConsumes; extend it in place so the api template
                    // can read both keys from the same namespace.
                    final Object existing = op.vendorExtensions.get("op");
                    final Map<String, Object> opDeco =
                            existing instanceof Map
                                    ? (Map<String, Object>) existing
                                    : new HashMap<>();
                    final boolean hasMultipleConsumes = offersRequestContentTypeSelector(op);
                    opDeco.put("hasMultipleConsumes", hasMultipleConsumes);
                    markBinaryStream(op, opDeco);
                    markPaginator(opDeco);
                    writeResponseHeadersFile(op, opDeco);
                    final Object sigArgs = opDeco.get("signatureArgs");
                    if (sigArgs instanceof List) {
                        opDeco.put(
                                "signatureArgs",
                                serverBeforeOptions((List<Map<String, Object>>) sigArgs));
                    }
                    op.vendorExtensions.put("op", opDeco);
                    final Object declared = opDeco.get("errorSchemaResponses");
                    if (declared instanceof List) {
                        for (final Object row : (List<Object>) declared) {
                            final String className = (String) ((Map<String, Object>) row).get("schemaClassName");
                            errorImports.computeIfAbsent(className, name -> {
                                final Map<String, String> entry = new HashMap<>();
                                entry.put("className", name);
                                entry.put("classFilename", NamingConvention.SNAKE_CASE.apply(name));
                                return entry;
                            });
                        }
                    }
                }
                objs.put("errorImports", new ArrayList<>(errorImports.values()));
            }
        }

        final List<Map<String, String>> imports =
                (List<Map<String, String>>) objs.get("imports");
        if (imports != null) {
            // Drop synthetic SDK imports (e.g. `dart:typed_data` for `Uint8List`) — the
            // template emits these statically at the top of the file, not via `{{#imports}}`.
            imports.removeIf(
                    imp -> {
                        final String value = imp.get("import");
                        return value != null && value.startsWith("dart:");
                    });
            for (final Map<String, String> imp : imports) {
                if (!imp.containsKey("className") && imp.containsKey("import")) {
                    String className = imp.get("import");
                    if (className.contains(".")) {
                        className = className.substring(className.lastIndexOf('.') + 1);
                    }
                    imp.put("className", className);
                    imp.put("filename", toModelFilename(className));
                }
            }
            if (operations != null) {
                addSuccessVariantImports(imports, operations);
            }
        }
        return objs;
    }

    /**
     * A raw binary request body is a {@code BodySource}: the operation takes it, in every
     * signature, instead of a {@code Uint8List}. It runs before the shared pass, which copies the
     * body type into the signature arguments. Multipart and every other body kind keep the type
     * the spec maps.
     */
    static void markBinaryUpload(final CodegenOperation op) {
        final CodegenParameter body = op.bodyParam;
        if (body == null
                || !body.isBinary
                || op.isMultipart
                || (op.formParams != null && !op.formParams.isEmpty())) {
            return;
        }
        body.dataType = "BodySource";
        body.baseType = "BodySource";
        body.datatypeWithEnum = "BodySource";
        if (op.allParams != null) {
            for (final CodegenParameter p : op.allParams) {
                if (p.isBodyParam) {
                    p.dataType = "BodySource";
                    p.baseType = "BodySource";
                    p.datatypeWithEnum = "BodySource";
                }
            }
        }
    }

    /**
     * A file part of a multipart body is a {@code BodySource}, the type a raw binary body takes, so
     * every file input is one type and is streamed, never read whole into memory. An array of files
     * is a {@code List<BodySource>}. Plain bytes are wrapped with {@code BodySource.of}.
     */
    static void markMultipartFiles(final CodegenOperation op) {
        if (!op.isMultipart) {
            return;
        }
        final List<CodegenParameter> params = new ArrayList<>();
        if (op.formParams != null) {
            params.addAll(op.formParams);
        }
        if (op.allParams != null) {
            params.addAll(op.allParams);
        }
        for (final CodegenParameter p : params) {
            final boolean file = p.isFile || p.isBinary;
            final boolean arrayOfFiles = p.isArray && p.items != null && (p.items.isFile || p.items.isBinary);
            /* A list of files is checked first: the generator may mark the list itself as a file. */
            if (arrayOfFiles) {
                p.dataType = "List<BodySource>";
                p.datatypeWithEnum = "List<BodySource>";
            } else if (file && !p.isArray) {
                p.dataType = "BodySource";
                p.baseType = "BodySource";
                p.datatypeWithEnum = "BodySource";
            }
        }
    }

    /**
     * Gives a paged operation the Dart type of its paginator, {@code dartPaginatorType}: the item
     * type and the type of the cursor parameter, or {@code void} for a list that is followed by its
     * {@code Link} header.
     */
    @SuppressWarnings("unchecked")
    static void markPaginator(final Map<String, Object> decorators) {
        final Object pagination = decorators.get("pagination");
        if (!(pagination instanceof Map)) {
            return;
        }
        final Map<String, Object> p = (Map<String, Object>) pagination;
        p.put(
                "dartPaginatorType",
                "Paginator<" + p.get("itemType") + ", "
                        + (Boolean.TRUE.equals(p.get("isUrlPaged")) ? "void" : p.get("cursorType")) + ">");
    }

    /**
     * A binary success response is returned as a {@code ByteStream} by the one operation method
     * (D119), so the return type becomes {@code ByteStream} and the decorator
     * {@code streamsBinary} tells the API template to call {@code invokeApiForStream}.
     */
    static void markBinaryStream(final CodegenOperation op, final Map<String, Object> decorators) {
        final Object kind = decorators.get("streamKind");
        final boolean binary = "binary".equals(kind);
        decorators.put("streamsBinary", binary);
        if (binary) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        }
        final boolean streamOnly = Boolean.TRUE.equals(decorators.get("streamOnly"));
        final boolean sse = "sse".equals(kind) && streamOnly;
        final boolean jsonLines = "jsonlines".equals(kind) && streamOnly;
        decorators.put("streamsSse", sse);
        decorators.put("streamsJsonLines", jsonLines);
        if (sse || jsonLines) {
            final boolean text = sse && Boolean.TRUE.equals(decorators.get("streamEventIsText"));
            final Object declared = decorators.get("streamItemType");
            final String item = !text && declared != null ? declared.toString() : "String";
            decorators.put("streamTyped", !"String".equals(item));
            decorators.put("streamItemDart", item);
            decorators.put("streamItemIsModel", item.matches("[A-Z][A-Za-z0-9_]*")
                    && !Set.of("String", "Object", "DateTime", "Duration", "Uint8List", "UuidValue").contains(item));
            op.returnType = (sse ? "SseStream<" : "JsonLinesStream<") + item + ">";
            op.returnBaseType = sse ? "SseStream" : "JsonLinesStream";
        }
    }

    /**
     * Hands the README and SKILLS the first operation that returns a {@code ByteStream}, as
     * {@code binaryStreamOperation} (with {@code binaryStreamGroup}, its operations map, and
     * {@code hasBinaryStreamOperation}), so the Streaming example calls a real operation of the
     * spec under generation. The first paged operation is handed over the same way, as
     * {@code pagedOperation}. Nothing is rendered when the spec has none.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final String[] flags = {"streamsBinary", "streamsSse", "streamsJsonLines", "hasPagesMethod"};
        final String[] names = {"binaryStream", "sseStream", "jsonLinesStream", "paged"};
        for (int kind = 0; kind < flags.length; kind++) {
            CodegenOperation found = null;
            Object group = null;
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
                            final Object decorators =
                                    op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
                            if (found == null
                                    && decorators instanceof Map
                                    && Boolean.TRUE.equals(((Map<String, Object>) decorators).get(flags[kind]))) {
                                found = op;
                                group = operations;
                            }
                        }
                    }
                }
            }
            final String name = names[kind];
            objs.put("has" + Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Operation", found != null);
            if (found != null) {
                objs.put(name + "Operation", found);
                objs.put(name + "Group", group);
            }
        }
        return super.postProcessSupportingFileData(objs);
    }

    /**
     * Adds an import for every schema of an operation with several 2xx responses: the API
     * class decodes each body as the schema of its status code, so it names the variant
     * models itself and not only their union. A model that is already imported is skipped.
     */
    @SuppressWarnings("unchecked")
    private void addSuccessVariantImports(
            final List<Map<String, String>> imports, final Map<String, Object> operations) {
        final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return;
        }
        final Set<String> known = new HashSet<>();
        for (final Map<String, String> imp : imports) {
            known.add(imp.get("filename"));
        }
        for (final CodegenOperation op : ops) {
            final Object deco = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
            if (!(deco instanceof Map)) {
                continue;
            }
            final Object pagination = ((Map<String, Object>) deco).get("pagination");
            if (pagination instanceof Map) {
                final Object model = ((Map<String, Object>) pagination).get("itemModel");
                if (model != null) {
                    final String className = model.toString();
                    final String filename = toModelFilename(className);
                    if (known.add(filename)) {
                        final Map<String, String> imp = new HashMap<>();
                        imp.put("import", className);
                        imp.put("className", className);
                        imp.put("filename", filename);
                        imports.add(imp);
                    }
                }
            }
            final Object variants = ((Map<String, Object>) deco).get("successVariants");
            if (!(variants instanceof List)) {
                continue;
            }
            for (final Object variant : (List<Object>) variants) {
                final Object type = ((Map<String, Object>) variant).get("returnType");
                if (type == null) {
                    continue;
                }
                final String className = type.toString();
                final String filename = toModelFilename(className);
                if (known.add(filename)) {
                    final Map<String, String> imp = new HashMap<>();
                    imp.put("import", className);
                    imp.put("className", className);
                    imp.put("filename", filename);
                    imports.add(imp);
                }
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return Path.of("lib", "src", "auth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".dart";
    }

    /** {@inheritDoc} */
    @Override
    @SuppressWarnings("StringConcatenationMissingWhitespace")
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only scheme values")
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final String scopes = formatDartScopes(spec.scopes());
        final List<String> imports;
        final String constructorSig;
        final String superCall;

        if ("BasicAuthenticator".equals(spec.baseClass())) {
            imports = List.of("basic_authenticator.dart");
            constructorSig =
                    "required String host, String? username, String? password, "
                            + "(String username, String password) Function()? credentialsProvider, "
                            + "Map<String, String>? environment";
            superCall =
                    "host: host, username: username, password: password, "
                            + "credentialsProvider: credentialsProvider, environment: environment";
        } else if ("DigestAuthenticator".equals(spec.baseClass())) {
            imports = List.of("digest_authenticator.dart");
            constructorSig =
                    "required String host, String? username, String? password, "
                            + "Map<String, String>? environment";
            superCall = "host: host, username: username, password: password, environment: environment";
        } else if ("BearerAuthenticator".equals(spec.baseClass())) {
            imports = List.of("dart:async", "bearer_authenticator.dart");
            constructorSig =
                    "required String host, String? token, "
                            + "FutureOr<String> Function()? tokenProvider, "
                            + "Map<String, String>? environment";
            superCall =
                    "host: host, token: token, tokenProvider: tokenProvider, "
                            + "environment: environment";
        } else if ("ApiKeyAuthenticator".equals(spec.baseClass())) {
            final String loc = NamingConvention.CAMEL_CASE.apply(
                    spec.keyIn() != null
                            ? spec.keyIn().toLowerCase(Locale.ROOT)
                            : "header");
            imports = List.of("api_key_authenticator.dart", "api_key_location.dart");
            constructorSig =
                    "required String host, String? apiKey, String Function()? apiKeyProvider, "
                            + "Map<String, String>? environment";
            superCall =
                    "host: host, keyParamName: '"
                            + escapeDartString(java.util.Objects.toString(spec.keyParamName(), ""))
                            + "', apiKey: apiKey, apiKeyProvider: apiKeyProvider, location: ApiKeyLocation."
                            + loc
                            + ", environment: environment";
        } else if ("OAuth2ClientCredentialsAuthenticator".equals(spec.baseClass())) {
            imports = List.of("oauth2_client_credentials_authenticator.dart");
            constructorSig =
                    "required String host, String? clientId, String? clientSecret, "
                            + "Map<String, String>? environment";
            superCall =
                    "host: host, clientId: clientId, clientSecret: clientSecret, tokenUrl: '"
                            + spec.tokenUrl()
                            + "', scopes: "
                            + scopes
                            + ", environment: environment";
        } else if ("OAuth2PasswordAuthenticator".equals(spec.baseClass())) {
            // An absent refresh URL is omitted, so the base class's null default applies.
            final String refreshArg =
                    spec.refreshUrl() != null ? ", refreshUrl: '" + spec.refreshUrl() + "'" : "";
            imports = List.of("oauth2_password_authenticator.dart");
            constructorSig =
                    "required String host, String? clientId, String? clientSecret, "
                            + "String? username, String? password, "
                            + "Map<String, String>? environment";
            superCall =
                    "host: host, clientId: clientId, clientSecret: clientSecret, tokenUrl: '"
                            + spec.tokenUrl()
                            + "'"
                            + refreshArg
                            + ", username: username, password: password, scopes: "
                            + scopes
                            + ", environment: environment";
        } else if ("OAuth2AuthorizationCodeAuthenticator".equals(spec.baseClass())) {
            // An absent refresh URL is omitted, so the base class's null default applies.
            final String refreshArg =
                    spec.refreshUrl() != null ? ", refreshUrl: '" + spec.refreshUrl() + "'" : "";
            imports = List.of("oauth2_authorization_code_authenticator.dart");
            constructorSig =
                    "required String host, String? clientId, String? clientSecret, "
                            + "String? redirectUri, Map<String, String>? environment";
            superCall =
                    "host: host, clientId: clientId, clientSecret: clientSecret, "
                            + "authorizationUrl: '"
                            + spec.authorizationUrl()
                            + "', tokenUrl: '"
                            + spec.tokenUrl()
                            + "', redirectUri: redirectUri, scopes: "
                            + scopes
                            + refreshArg
                            + ", environment: environment";
        } else if ("OAuth2ImplicitAuthenticator".equals(spec.baseClass())) {
            imports = List.of("oauth2_implicit_authenticator.dart");
            constructorSig = "required String host, String? clientId, "
                    + "Map<String, String>? environment";
            superCall =
                    "host: host, clientId: clientId, authorizationUrl: '"
                            + spec.authorizationUrl()
                            + "', scopes: "
                            + scopes
                            + ", environment: environment";
        } else if ("OAuth2DeviceAuthorizationAuthenticator".equals(spec.baseClass())) {
            final String refreshArg =
                    spec.refreshUrl() != null ? "'" + spec.refreshUrl() + "'" : "null";
            imports = List.of("oauth2_device_authorization_authenticator.dart");
            constructorSig = "required String host, String? clientId, "
                    + "Map<String, String>? environment";
            superCall =
                    "host: host, clientId: clientId, deviceAuthorizationUrl: '"
                            + spec.authorizationUrl()
                            + "', tokenUrl: '"
                            + spec.tokenUrl()
                            + "', scopes: "
                            + scopes
                            + ", refreshUrl: "
                            + refreshArg
                            + ", environment: environment";
            /* D191: authoauthtwodevice706 builds the first device authorization wrapper. */
            if (deviceSchemes.isEmpty()) {
                final Map<String, Object> entry = new HashMap<>();
                entry.put("className", baseSchemeContext(spec).get("className"));
                entry.put("deviceAuthorizationUrlLiteral", "'" + escapeDartString(java.util.Objects.toString(spec.authorizationUrl(), "")) + "'");
                entry.put("tokenUrlLiteral", "'" + escapeDartString(java.util.Objects.toString(spec.tokenUrl(), "")) + "'");
                entry.put("scopesLiteral", scopes);
                if (spec.isPrimary()) {
                    deviceSchemes.add(entry);
                }
            }
        } else if ("OpenIdConnectAuthenticator".equals(spec.baseClass())) {
            imports = List.of("openid_connect_authenticator.dart");
            constructorSig =
                    "required String host, String? clientId, String? clientSecret, "
                            + "String? redirectUri, Map<String, String>? environment";
            superCall =
                    "host: host, openIdConnectUrl: '"
                            + spec.openIdConnectUrl()
                            + "', clientId: clientId, clientSecret: clientSecret, "
                            + "redirectUri: redirectUri, scopes: [], environment: environment";
        } else {
            LOGGER.warn("Unsupported scheme base class: {}", spec.baseClass());
            return "";
        }

        final Map<String, Object> ctx = baseSchemeContext(spec);
        final Object metadataUrl = ctx.get("oauth2MetadataUrl");
        if (metadataUrl != null) {
            final String literal = "'" + escapeDartString(String.valueOf(metadataUrl)) + "'";
            ctx.put("metadataUrlLiteral", literal);
            /* D190: authscheme700 reads the metadata URL of the first scheme that declares one. */
            if (metadataUrlSchemes.isEmpty()) {
                final Map<String, Object> entry = new HashMap<>();
                entry.put("className", ctx.get("className"));
                entry.put("metadataUrlLiteral", literal);
                if (spec.isPrimary()) {
                    metadataUrlSchemes.add(entry);
                }
            }
        }
        ctx.put("envVars", environmentArguments(spec.baseClass(), ctx.get("envVars")));
        ctx.put("imports", imports);
        ctx.put("constructorSignature", constructorSig);
        ctx.put("superCall", superCall);
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /**
     * Names, for each environment variable a scheme's credential field reads (F862), the
     * constructor argument of the base authenticator that takes the variable name, so the
     * per-scheme template can pass {@code usernameVariable: 'NAME'}. The basic, bearer and API
     * key authenticators and the OAuth2 and OpenID Connect ones (#119) read the environment.
     *
     * @param baseClass the base authenticator class of the scheme
     * @param shared the scheme's entries from the shared generator ({@code field}, {@code envName})
     * @return one {@code argName} and {@code envName} entry per variable the scheme reads
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> environmentArguments(
            final String baseClass, @Nullable final Object shared) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (!(shared instanceof List)) {
            return out;
        }
        for (final Object item : (List<Object>) shared) {
            final Map<String, Object> entry = (Map<String, Object>) item;
            final String field = String.valueOf(entry.get("field"));
            final String arg;
            final boolean credentialPair =
                    "BasicAuthenticator".equals(baseClass) || "DigestAuthenticator".equals(baseClass);
            if (credentialPair && "username".equals(field)) {
                arg = "usernameVariable";
            } else if (credentialPair && "password".equals(field)) {
                arg = "passwordVariable";
            } else if (("BearerAuthenticator".equals(baseClass) && "token".equals(field))
                    || ("ApiKeyAuthenticator".equals(baseClass) && "apiKey".equals(field))) {
                arg = "environmentVariable";
            } else if (isOAuthBase(baseClass) && oauthVariableArgument(field) != null) {
                arg = oauthVariableArgument(field);
            } else {
                continue;
            }
            final Map<String, Object> mapped = new HashMap<>(entry);
            mapped.put("argName", arg);
            out.add(mapped);
        }
        return out;
    }

    /** Reports whether {@code baseClass} is an OAuth2 or OpenID Connect authenticator. */
    private static boolean isOAuthBase(final String baseClass) {
        return baseClass.startsWith("OAuth2") || "OpenIdConnectAuthenticator".equals(baseClass);
    }

    /** The base authenticator argument that names the variable of an OAuth credential field. */
    @Nullable
    private static String oauthVariableArgument(final String field) {
        switch (field) {
            case "clientId":
                return "clientIdVariable";
            case "clientSecret":
                return "clientSecretVariable";
            case "username":
                return "usernameVariable";
            case "password":
                return "passwordVariable";
            case "redirectUri":
                return "redirectUriVariable";
            default:
                return null;
        }
    }

    private static String formatDartScopes(@Nullable Map<String, String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return "[]";
        }
        return "['" + String.join("', '", scopes.keySet()) + "']";
    }

    /** {@inheritDoc} */
    @Override
    protected String generateOptionsFileContent(
            CodegenOperation op, List<CodegenParameter> optionsParams, String className) {
        final List<Map<String, Object>> params = new ArrayList<>();
        for (final CodegenParameter p : optionsParams) {
            final Map<String, Object> param = new HashMap<>();
            param.put("name", p.paramName);
            param.put("dataType", p.dataType);
            param.put("required", p.required);
            // D169: the parameter's examples, documented on the Options field.
            Object pluralExamples = p.vendorExtensions == null ? null : p.vendorExtensions.get("pluralExamples");
            if (pluralExamples == null && p.examples != null && !p.examples.isEmpty()) {
                pluralExamples = buildPluralExamplesList(p.examples);
            }
            param.put("pluralExamples", pluralExamples);
            param.put("hasPluralExamples", pluralExamples instanceof List && !((List<?>) pluralExamples).isEmpty());
            param.put("requiredNullable", isRequiredNullableQuery(p));
            // Thread the native CodegenParameter.deprecated flag so the
            // options template can emit @Deprecated on the field, mirroring
            // how operations and model properties already render it.
            param.put("deprecated", p.isDeprecated);
            if (p.description != null && !p.description.isEmpty()) {
                param.put("description", p.description);
            }
            params.add(param);
        }

        final List<Map<String, String>> optionsImports = new ArrayList<>();
        // Dedupe by type name so two params of the same type (e.g. two Swatch
        // enum params) import the model file once, not twice (Dart treats a
        // duplicate import as an analyzer warning/error).
        final Set<String> importedTypes = new HashSet<>();
        for (final CodegenParameter p : optionsParams) {
            /* A BodySource file part is imported from the body_source library, not models/. */
            if (p.baseType != null
                    && !"BodySource".equals(p.baseType)
                    && !languageSpecificPrimitives.contains(p.baseType)
                    && !typeMapping.containsValue(p.baseType)
                    && importedTypes.add(p.baseType)) {
                final Map<String, String> imp = new HashMap<>();
                imp.put("classname", p.baseType);
                imp.put("filename", toModelFilename(p.baseType));
                optionsImports.add(imp);
            }
            // A $ref to a top-level enum carries its enum type name in dataType
            // (baseType is null); the generated enum lives under models/ and
            // must be imported.
            if (p.isEnumRef
                    && p.dataType != null
                    && !languageSpecificPrimitives.contains(p.dataType)
                    && !typeMapping.containsValue(p.dataType)
                    && importedTypes.add(p.dataType)) {
                final Map<String, String> imp = new HashMap<>();
                imp.put("classname", p.dataType);
                imp.put("filename", toModelFilename(p.dataType));
                optionsImports.add(imp);
            }
            // An object-typed parameter ($ref to a model under a style, or a
            // `content` parameter) also carries the model name only in dataType.
            if (p.dataType != null
                    && isComponentModelName(p.dataType)
                    && importedTypes.add(p.dataType)) {
                final Map<String, String> imp = new HashMap<>();
                imp.put("classname", p.dataType);
                imp.put("filename", toModelFilename(p.dataType));
                optionsImports.add(imp);
            }
        }

        final Map<String, Object> context = new HashMap<>();
        context.put("className", className);
        context.put("packageName", packageName);
        context.put("operationId", op.operationId);
        // A paged operation that follows a token cursor can copy its Options with the next cursor,
        // so every page is sent with its own cursor and everything else unchanged.
        final Object opDecorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        final Object pagination =
                opDecorators instanceof Map ? ((Map<?, ?>) opDecorators).get("pagination") : null;
        final boolean cursorCopy =
                pagination instanceof Map
                        && (Boolean.TRUE.equals(((Map<?, ?>) pagination).get("isToken"))
                        || Boolean.TRUE.equals(((Map<?, ?>) pagination).get("isId"))
                        || Boolean.TRUE.equals(((Map<?, ?>) pagination).get("isOffset"))
                        || Boolean.TRUE.equals(((Map<?, ?>) pagination).get("isPage")));
        context.put("hasCursorCopy", cursorCopy);
        if (cursorCopy && pagination instanceof Map) {
            final Map<?, ?> plan = (Map<?, ?>) pagination;
            final Object cursorName = plan.get("requestParamName");
            context.put("cursorType", plan.get("cursorType"));
            for (final Map<String, Object> param : params) {
                param.put("isCursor", Objects.equals(param.get("name"), cursorName));
            }
        }
        context.put("params", params);
        /* A file part of a multipart body is a BodySource, imported from the body_source library. */
        context.put(
                "hasBodySourceImport",
                op.allParams != null
                        && op.allParams.stream()
                                .anyMatch(p -> p.dataType != null && p.dataType.contains("BodySource")));
        context.put("dartImports", optionsImports);
        context.put("hasDartImports", !optionsImports.isEmpty());
        injectAuthFieldContext(op, context);
        /* F857: an operation uses the credential of the scheme its spec names, set on the
         * client; there is no per-call authenticator. */
        context.put("hasAuthField", false);
        // Relative import from lib/src/api/options/ up to the generic
        // Authenticator at lib/src/auth/authenticator.dart, mirroring how
        // model imports are formed (../../models/<file>.dart).
        context.put(
                "authImport",
                "../../auth/"
                        + NamingConvention.SNAKE_CASE.apply(getAuthenticatorTypeName())
                        + ".dart");
        return renderOptionsTemplate("api/options.mustache", context);
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_exception.mustache";
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(getOutputDir(), "lib", "src", "errors", NamingConvention.SNAKE_CASE.apply(className) + ".dart")
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        return Path.of(
                        getOutputDir(), "lib", "src", "api", "options", fileName + ".dart")
                .toString();
    }

    /**
     * D168: writes the {@code <OperationId>ResponseHeaders} class of an operation whose success
     * response declares headers, next to its Options class under {@code lib/src/api/options/},
     * and records it for the package barrel. A field is typed by the header's value kind
     * (String, int, double, bool, DateTime, or a List of one), the type its parser returns.
     */
    @SuppressWarnings("unchecked")
    private void writeResponseHeadersFile(CodegenOperation op, Map<String, Object> opDeco) {
        if (!Boolean.TRUE.equals(opDeco.get("hasResponseHeaders"))) {
            return;
        }
        final String className = Objects.requireNonNull((String) opDeco.get("responseHeadersClassName"));
        final List<Map<String, Object>> declared =
                Objects.requireNonNull((List<Map<String, Object>>) opDeco.get("responseHeaders"));
        final List<Map<String, Object>> rows = new ArrayList<>();
        boolean usesSplit = false;
        boolean usesInteger = false;
        boolean usesNumber = false;
        boolean usesBoolean = false;
        boolean usesDateTime = false;
        boolean usesSetCookie = false;
        for (final Map<String, Object> source : declared) {
            final Map<String, Object> row = new HashMap<>(source);
            final String kind = Objects.requireNonNull((String) row.get("kind"));
            final boolean setCookie = isSetCookie(String.valueOf(row.get("wireName")));
            final String itemType;
            final String parser;
            switch (setCookie ? "set-cookie" : kind) {
                case "set-cookie":
                    itemType = "String";
                    parser = "";
                    usesSetCookie = true;
                    break;
                case "integer":
                case "long":
                    itemType = "int";
                    parser = "_integer";
                    usesInteger = true;
                    break;
                case "number":
                    itemType = "double";
                    parser = "_number";
                    usesNumber = true;
                    break;
                case "boolean":
                    itemType = "bool";
                    parser = "_boolean";
                    usesBoolean = true;
                    break;
                case "date-time":
                    itemType = "DateTime";
                    parser = "_dateTime";
                    usesDateTime = true;
                    break;
                default:
                    itemType = "String";
                    parser = "";
                    break;
            }
            final boolean isArray = Boolean.TRUE.equals(row.get("isArray"));
            usesSplit |= isArray && !setCookie;
            row.put("parser", parser);
            row.put("hasParser", !parser.isEmpty());
            row.put("isSetCookie", setCookie);
            row.put("dartType", setCookie || isArray ? "List<" + itemType + ">" : itemType);
            rows.add(row);
        }
        final Map<String, Object> context = new HashMap<>();
        context.put("className", className);
        context.put("operationId", op.operationId);
        context.put("rows", rows);
        context.put("usesSplit", usesSplit);
        context.put("usesSetCookie", usesSetCookie);
        context.put("usesInteger", usesInteger);
        context.put("usesNumber", usesNumber);
        context.put("usesBoolean", usesBoolean);
        context.put("usesDateTime", usesDateTime);
        final String filePath = getOptionsFilePath(op.operationId, className);
        writeFile(filePath, renderOptionsTemplate("api/response_headers.mustache", context));
        postProcessFile(Path.of(filePath).toFile(), "source");
        responseHeadersClasses.add(className);
    }

    /**
     * The barrel exports, one per file name in first-seen order: an operation with two tags is
     * registered once per tag, and a duplicate export is an analyzer warning.
     */
    static List<Map<String, String>> distinctExports(List<String> fileNames) {
        final List<Map<String, String>> exports = new ArrayList<>();
        for (final String fileName : new java.util.LinkedHashSet<>(fileNames)) {
            final Map<String, String> e = new HashMap<>();
            e.put("fileName", fileName);
            exports.add(e);
        }
        return exports;
    }

    /** {@inheritDoc} */
    @Override
    public void emitBarrelFiles(List<Map<String, String>> optionsFiles) {
        if (optionsFiles.isEmpty()) {
            return;
        }
        final List<String> fileNames = new ArrayList<>();
        for (final Map<String, String> meta : optionsFiles) {
            final String className = Objects.requireNonNull(meta.get("optionsClassName"));
            fileNames.add(NamingConvention.SNAKE_CASE.apply(className));
        }
        for (final String className : responseHeadersClasses) {
            fileNames.add(NamingConvention.SNAKE_CASE.apply(className));
        }
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put("exports", distinctExports(fileNames));
        final String content = renderOptionsTemplate("api/options_barrel.mustache", ctx);
        final Path barrelPath = Path.of(getOutputDir(), "lib", packageName + ".dart");
        try {
            Files.writeString(
                    barrelPath,
                    Files.readString(barrelPath, StandardCharsets.UTF_8) + content,
                    StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOGGER.warn("Failed to append options exports to barrel: {}", ex.getMessage());
        }
    }

    /**
     * Registers the {@code dartString} Mustache lambda, which escapes raw spec
     * text for the inside of a single-quoted Dart string literal: a backslash,
     * a single quote and the {@code $} interpolation sigil are backslash
     * escaped and line breaks become escape sequences, so a description such as
     * {@code Bob's $5} cannot terminate the literal or start an interpolation.
     */
    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "dartString",
                        (fragment, writer) -> writer.write(escapeDartString(fragment.execute())))
                .put(
                        "dartDocLines",
                        (fragment, writer) -> writer.write(toDartDocLines(fragment.execute())));
    }

    /** The dartdoc continuation marker (see {@link #docComment}). */
    @Override
    protected String docCommentPrefix() {
        return "/// ";
    }

    /**
     * Escapes square brackets in dartdoc prose: dartdoc reads {@code [name]} as a reference to a
     * Dart symbol, so a description holding a regex such as {@code ^[a-z]+$} fails the docs build
     * with "unresolved doc reference". A Markdown link {@code [text](url)} keeps its brackets.
     */
    @Override
    protected String escapeDocCommentLine(final String line) {
        final StringBuilder out = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            final char c = line.charAt(i);
            if (c == '[') {
                final int close = line.indexOf(']', i + 1);
                final boolean link = close > 0 && close + 1 < line.length() && line.charAt(close + 1) == '(';
                if (!link) {
                    out.append('\\');
                }
                out.append(c);
            } else if (c == ']') {
                final boolean link = i + 1 < line.length() && line.charAt(i + 1) == '(';
                if (!link) {
                    out.append('\\');
                }
                out.append(c);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Continues a multi-line description inside a {@code ///} doc comment: every
     * line break is followed by the {@code ///} prefix, so the second line of a
     * block-scalar description cannot fall out of the comment into code.
     */
    static String toDartDocLines(final String text) {
        return text.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\n/// ");
    }

    /**
     * Escapes the {@code $} interpolation sigil of a single-quoted Dart
     * literal. (The backslash is doubled by the shared escape and the quote
     * character itself is handled by {@code quoteEnumValue}.)
     */
    @Override
    protected List<String[]> getEnumStringEscapes() {
        return List.<String[]>of(new String[] {"\\$", "\\\\\\$"});
    }

    /** Escapes text for the inside of a single-quoted Dart string literal. */
    static String escapeDartString(final String text) {
        final StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '\'') {
                sb.append("\\'");
            } else if (c == '$') {
                sb.append("\\$");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\t') {
                sb.append("\\t");
            } else if (c == '\r') {
                sb.append("\\r");
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> getReservedEnumMemberNames() {
        return Set.of("value");
    }

    /**
     * Whether a wire header name is Set-Cookie, ignoring ASCII case. Header names are ASCII, so the
     * case-insensitive region match needs no locale-sensitive case mapping.
     */
    private static boolean isSetCookie(final String name) {
        return name.length() == "set-cookie".length() && name.regionMatches(true, 0, "set-cookie", 0, name.length());
    }

    // =========================================================================
    // Import derivation (issue #297, theme 1). Model and enum source files only: the
    // import block of a file under lib/src/models is derived from the identifiers the
    // file uses. APIs, tests, docs and manifests keep their templates' imports.
    // =========================================================================

    /** The comment and string tokens of a Dart file: line comments, block comments and quotes. */
    private static final ImportDeriver.Delimiters DART_DELIMITERS =
            new ImportDeriver.Delimiters("//", "/*", "*/", "'\"");

    /** A plain import as the templates write it. Other import lines are kept verbatim. */
    private static final Pattern PLAIN_IMPORT = Pattern.compile("import '([^']+)';");

    /**
     * The support library every model file imports. Its exports (the serializer helpers, the decimal
     * type, the serialization exception and the uuid type) are not all named in one place, so the
     * import stays in every model file; the formatter's unused-import fix removes it where nothing
     * from it is used.
     */
    private static final String OBJECT_SERIALIZER_IMPORT = "../object_serializer.dart";

    /** Model file name (for example {@code pet.dart}) to the model's import path. */
    private final Map<String, String> modelPathByFile = new HashMap<>();

    /** The import path of a model to its file name, the reverse of {@link #modelPathByFile}. */
    private final Map<String, String> modelFileByPath = new HashMap<>();

    /**
     * Records the file and the import path of one generated model, so that a file name read from a
     * Dart import maps back to the path the deriver knows.
     *
     * @param classname the model's class name
     */
    void registerModelFile(final String classname) {
        final String path = toModelImport(classname);
        final String file = toModelFilename(classname) + ".dart";
        modelPathByFile.put(file, path);
        modelFileByPath.put(path, file);
    }

    /** {@inheritDoc} */
    @Override
    protected Map<String, String> libraryTypeImports() {
        return ImmutableMap.of(
                "Uint8List", "dart:typed_data",
                "base64Encode", "dart:convert",
                "DeepCollectionEquality", "package:collection/collection.dart");
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> neverDropImports() {
        return ImmutableSet.of(OBJECT_SERIALIZER_IMPORT);
    }

    /** {@inheritDoc} */
    @Override
    protected String formatImportLine(final String importPath) {
        return "import '" + importTarget(importPath) + "';";
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> presentImports(final String relativePath, final String fileText) {
        final List<String> lines = Arrays.asList(fileText.split("\n", -1));
        final Set<String> present = new TreeSet<>();
        final int end = leadingRegionEnd(lines);
        for (int i = 0; i < end; i++) {
            final Matcher plain = PLAIN_IMPORT.matcher(lines.get(i).trim());
            if (plain.matches()) {
                present.add(modelPathByFile.getOrDefault(plain.group(1), plain.group(1)));
            }
        }
        return present;
    }

    /** {@inheritDoc} */
    @Override
    protected String rewriteImportBlock(
            final String relativePath, final String fileText, final SortedSet<String> imports) {
        final List<String> lines = Arrays.asList(fileText.split("\n", -1));
        final int end = leadingRegionEnd(lines);
        int first = -1;
        int last = -1;
        for (int i = 0; i < end; i++) {
            if (lines.get(i).trim().startsWith("import ")) {
                if (first < 0) {
                    first = i;
                }
                last = i;
            }
        }
        final int replaceFrom = first < 0 ? end : first;
        final int suffixFrom = first < 0 ? end : last + 1;
        final List<String> block = importBlock(relativePath, imports);
        final List<String> out = new ArrayList<>(lines.subList(0, replaceFrom));
        out.addAll(block);
        for (int i = replaceFrom; i < suffixFrom; i++) {
            final String line = lines.get(i);
            if (!line.isBlank() && !PLAIN_IMPORT.matcher(line.trim()).matches()) {
                out.add(line);
            }
        }
        if (suffixFrom < lines.size()
                && !out.isEmpty()
                && !out.get(out.size() - 1).isBlank()
                && !lines.get(suffixFrom).isBlank()) {
            out.add("");
        }
        out.addAll(lines.subList(suffixFrom, lines.size()));
        return String.join("\n", out);
    }

    /** {@inheritDoc} */
    @Override
    @Nullable
    protected ImportDeriver.Delimiters importDelimiters(final String relativePath) {
        return isModelSourceFile(relativePath) ? DART_DELIMITERS : null;
    }

    /**
     * {@inheritDoc} A Dart enum of a property is declared in the model file that owns the property, and a model
     * that reuses an identical enum refers to it by that name, so the deriver imports it from the owner's file.
     */
    @Override
    protected boolean enumsLiveInOwningModel() {
        return true;
    }

    /** Whether a file is a generated model or enum source file, the only kind the deriver claims. */
    private static boolean isModelSourceFile(final String relativePath) {
        return relativePath.startsWith("lib/src/models/") && relativePath.endsWith(".dart");
    }

    /** The import target of an import path: a model's file name, or the path itself. */
    private String importTarget(final String importPath) {
        final String file = modelFileByPath.get(importPath);
        return file != null ? file : importPath;
    }

    /**
     * The import lines of one file's block, grouped the way the model templates lay them out: the
     * SDK libraries, the packages, the support library, then the sibling model files. A file never
     * imports itself, so its own model is left out.
     */
    private List<String> importBlock(final String relativePath, final SortedSet<String> imports) {
        final String fileName = relativePath.substring(relativePath.lastIndexOf('/') + 1);
        final String self = modelPathByFile.get(fileName);
        final SortedSet<String> sdk = new TreeSet<>();
        final SortedSet<String> packages = new TreeSet<>();
        final SortedSet<String> support = new TreeSet<>();
        final SortedSet<String> models = new TreeSet<>();
        for (final String path : imports) {
            if (path.equals(self)) {
                continue;
            }
            final String target = importTarget(path);
            final String line = formatImportLine(path);
            if (target.startsWith("dart:")) {
                sdk.add(line);
            } else if (target.startsWith("package:")) {
                packages.add(line);
            } else if (path.equals(OBJECT_SERIALIZER_IMPORT)) {
                support.add(line);
            } else {
                models.add(line);
            }
        }
        final List<String> block = new ArrayList<>();
        for (final SortedSet<String> group : List.of(sdk, packages, support, models)) {
            if (group.isEmpty()) {
                continue;
            }
            if (!block.isEmpty()) {
                block.add("");
            }
            block.addAll(group);
        }
        return block;
    }

    /**
     * Where the leading run of a Dart file ends: the comments, blank lines and import directives
     * before the first declaration. An import is legal only there, so a string that happens to hold
     * the word import further down is never read as one.
     */
    private static int leadingRegionEnd(final List<String> lines) {
        int i = 0;
        while (i < lines.size()) {
            final String line = lines.get(i).trim();
            if (line.startsWith("/*")) {
                while (i < lines.size() && !lines.get(i).contains("*/")) {
                    i++;
                }
            } else if (!(line.isEmpty() || line.startsWith("//") || line.startsWith("import "))) {
                break;
            }
            i++;
        }
        return Math.min(i, lines.size());
    }
}

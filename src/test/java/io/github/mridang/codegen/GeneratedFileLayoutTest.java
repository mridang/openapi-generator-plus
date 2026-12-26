package io.github.mridang.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.FileRoleNormaliser.Classified;
import io.github.mridang.codegen.FileRoleNormaliser.Kind;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

/**
 * Keeps the file layout of the twelve generated SDKs consistent. It reads the committed goldens
 * only (no containers), turns every file into a role with {@link FileRoleNormaliser} and compares
 * the languages: a core role every language shares may not be missing, a file that fits no role is
 * extraneous, and one role may not be spelled twice in one language. Every exception below says
 * why it exists; add one only for a real language difference, never to make a run pass.
 *
 * <p>It holds every {@code generated-<language>} lock in read mode so the generator tests, which
 * rewrite the goldens under the write lock, never run while it reads them.
 */
@ResourceLock(value = "generated-csharp", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-dart", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-elixir", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-go", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-java", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-kotlin", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-node", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-php", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-python", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-ruby", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-swift", mode = ResourceAccessMode.READ)
class GeneratedFileLayoutTest {

  private static final Path GOLDENS = Paths.get("src/spec/resources/generated");
  private static final File SPEC = new File("src/spec/resources/specs/petstore/openapi.yaml");

  /** A role is core when at least this many of the twelve languages have it. */
  private static final int CORE_THRESHOLD = 10;

  private static final Set<String> EXCEPTION_SUFFIX =
      new HashSet<>(Arrays.asList("csharp", "dart", "java", "kotlin", "php", "python"));

  /** A core role a language does not have as a file of its own, and why. */
  private static final Map<String, Map<String, String>> ALLOWED_MISSING = new LinkedHashMap<>();

  /** A role only a few languages have, and why this language needs it. */
  private static final Map<String, Map<String, String>> ALLOWED_EXTRA = new LinkedHashMap<>();

  /** A role that may be spelled by two files of one language, and why. */
  private static final Map<String, Map<String, String>> ALLOWED_DUPLICATE = new LinkedHashMap<>();

  /** A file that fits no role but is allowed, by path inside the language folder, and why. */
  private static final Map<String, Map<String, String>> ALLOWED_FILE = new LinkedHashMap<>();

  private static void allow(
      Map<String, Map<String, String>> table, String language, String key, String reason) {
    table.computeIfAbsent(language, k -> new LinkedHashMap<>()).put(key, reason);
  }

  static {
    allow(
        ALLOWED_MISSING,
        "python",
        "error:api",
        "ApiException lives in errors/__init__.py: it subclasses OpenAPIException, which has to be"
            + " defined in the same module to avoid a circular import");
    allow(
        ALLOWED_MISSING,
        "python",
        "error:openapi",
        "OpenAPIException lives in errors/__init__.py as the base every other error imports");
    allow(
        ALLOWED_MISSING,
        "php",
        "apistreamresponse",
        "the PHP transport returns the ByteStream directly, because a PSR-7 body carrier already"
            + " holds the status, headers and open body");
    allow(
        ALLOWED_MISSING,
        "php",
        "jsonlinesstream",
        "a PHP JSON Lines stream is a plain Generator of items, so there is no class to hold");
    allow(
        ALLOWED_MISSING,
        "elixir",
        "streamoptions",
        "the stream settings are a keyword list in the opts argument, as for every other Elixir call");
    allow(
        ALLOWED_MISSING,
        "go",
        "streamoptions",
        "the stream settings are RequestOption values (WithIdleTimeout and friends), as for every other Go call setting");
    allow(
        ALLOWED_MISSING,
        "elixir",
        "linkheader",
        "the RFC 8288 Link header parser is private to the Paginator module in Elixir");
    allow(
        ALLOWED_MISSING,
        "node",
        "page",
        "the Page type lives in paginator.ts beside the Paginator that yields it");
    allow(
        ALLOWED_MISSING,
        "rust",
        "page",
        "the Page type lives in paginator.rs beside the Paginator that yields it");
    allow(
        ALLOWED_MISSING,
        "rust",
        "baseauthenticator",
        "rust has no class inheritance, so the shared authenticator behaviour is a trait default"
            + " in authenticator.rs");

    allow(
        ALLOWED_DUPLICATE,
        "kotlin",
        "tracecontextutil",
        "Kotlin multiplatform: an expect declaration in src/main and its actual in src/jvmMain");
    allow(
        ALLOWED_DUPLICATE,
        "csharp",
        "client",
        "the mock seam: IClient is the interface a fake implements, declared in its own file beside"
            + " the Client class that implements it");
    allow(
        ALLOWED_DUPLICATE,
        "go",
        "bodysource",
        "the options package cannot import the root package (an import cycle), so BodySource is"
            + " declared in pkg/internal/bodysource and pkg/body_source.go re-exports it as an alias"
            + " (D234)");

    allow(
        ALLOWED_DUPLICATE,
        "go",
        "secretstring",
        "the options package cannot import the root package (an import cycle), so SecretString is"
            + " declared in pkg/secret and pkg/secret_string.go re-exports it as an alias (D288)");
    allow(
        ALLOWED_EXTRA,
        "csharp",
        "patchvalue",
        "a T? cannot tell an absent key from a null, so a PATCH body property has a type of its own (D460)");
    allow(
        ALLOWED_EXTRA,
        "dart",
        "patchvalue",
        "a T? cannot tell an absent key from a null, so a PATCH body property has a type of its own (D460)");
    allow(
        ALLOWED_EXTRA,
        "elixir",
        "patchvalue",
        "nil is the null of a PATCH body property, so its absent state needs a value of its own (D460)");
    allow(
        ALLOWED_EXTRA,
        "java",
        "patchvalue",
        "a null reference cannot tell an absent key from a null, so a PATCH body property has a type of its own (D460)");
    allow(
        ALLOWED_EXTRA,
        "kotlin",
        "patchvalue",
        "a T? cannot tell an absent key from a null, so a PATCH body property has a type of its own (D460)");
    allow(
        ALLOWED_EXTRA,
        "php",
        "patchvalue",
        "null is the null of a PATCH body property, so its absent state needs a value of its own (D460)");
    allow(
        ALLOWED_EXTRA,
        "swift",
        "patchvalue",
        "a T? cannot tell an absent key from a null, so a PATCH body property has a type of its own (D460)");
    allow(
        ALLOWED_EXTRA,
        "php",
        "secretstringnormalizer",
        "the Symfony serializer normalizer that wraps a password string in SecretString on decode and"
            + " writes its plain value on encode (D288)");
    allow(
        ALLOWED_EXTRA,
        "rust",
        "error:apierrorinfo",
        "the error facts of the standard errors, kept next to their trait because Rust lets only the"
            + " crate that defines a trait or a type implement the trait for the type, and a very large"
            + " SDK splits them into two crates (D300)");
    allow(
        ALLOWED_EXTRA,
        "php",
        "requestapi",
        "the internal BaseApi subclass that Client holds so that request() goes through the same"
            + " pipeline as an operation (D405)");
    allow(
        ALLOWED_MISSING,
        "go",
        "requestoptions",
        "the options of Request are the RequestOption values of request_option.go, and the context"
            + " carries the cancellation (D405)");
    allow(
        ALLOWED_MISSING,
        "node",
        "requestoptions",
        "RequestOptions is the one per-call options type of every operation, declared in"
            + " api-client.ts, and request() takes it as it is (D405)");
    allow(ALLOWED_EXTRA, "java", "paginatorfactory", "the package-private factories of Paginator, beside the API groups that call them, because Java has no access level that spans the two packages (D1031)");
    allow(ALLOWED_EXTRA, "elixir", "streambody", "the process that owns an open response body, because Req can be read only by the process that sent the request");
    allow(ALLOWED_EXTRA, "ruby", "streambody", "the open response body fed by the producer thread that runs the Faraday request");
    allow(
        ALLOWED_EXTRA,
        "php",
        "streamingapiclient",
        "PHP 8.3 interfaces cannot carry a default method, so the transport that can stream is a"
            + " second interface that the SDK checks at call time (D118)");
    allow(ALLOWED_EXTRA, "php", "rawstreamresponse", "the internal pair of status, headers and open body that a PHP transport hands to the ByteStream");
    allow(ALLOWED_EXTRA, "dart", "bodysourcefilesio", "dart:io file reading of a body source, chosen by conditional import");
    allow(ALLOWED_EXTRA, "dart", "bodysourcefilesweb", "the browser stand-in for file reading of a body source, chosen by conditional import");
    allow(ALLOWED_EXTRA, "swift", "streamtransfer", "the URLSession delegate that feeds the AsyncThrowingStream, because AsyncBytes is absent on Linux");
    allow(ALLOWED_EXTRA, "node", "bytes", "the Uint8Array helpers (base64, UTF-8, concatenation) that replace Buffer, because the SDK runs without Node's Buffer");
    allow(ALLOWED_EXTRA, "dart", "retryafter", "the Retry-After parser shared by the retry loop and the server-sent events reconnect");
    allow(ALLOWED_EXTRA, "rust", "platformnative", "the HTTP backend of a native build (reqwest on hyper, TLS, proxy, the built-in codecs, file bodies), chosen by target against the web backend");
    allow(ALLOWED_EXTRA, "rust", "platformwasm", "the HTTP backend of a wasm32 build (reqwest on the browser's fetch), chosen by target against the native backend, as dart chooses its web client by conditional import");
    allow(ALLOWED_EXTRA, "go", "doc", "a go package description can only live in a package comment file");
    allow(ALLOWED_EXTRA, "go", "tlsfailure", "the TLS failure check that decides a send is never retried, in a file tagged !tinygo because the standard crypto/tls error types are the check");
    allow(ALLOWED_EXTRA, "go", "tlsfailuretinygo", "the same check for TinyGo, whose crypto/tls does not declare those error types, in a file tagged tinygo");
    allow(
        ALLOWED_EXTRA,
        "php",
        "wireformat",
        "the attribute that names the wire format of a uri or ip property is its own class in php");
    for (String language : Arrays.asList("csharp", "dart", "elixir", "java", "php", "ruby", "swift")) {
      allow(
          ALLOWED_EXTRA,
          language,
          "callinfo",
          "the call hook's request description is its own type where the other languages declare it inline");
      allow(
          ALLOWED_EXTRA,
          language,
          "calloutcome",
          "the call hook's result description is its own type where the other languages declare it inline");
    }
    for (String language : Arrays.asList("csharp", "java", "php")) {
      allow(
          ALLOWED_EXTRA,
          language,
          "callobserver",
          "the call hook's observer is its own interface where the other languages return a closure or a state");
    }
    allow(
        ALLOWED_EXTRA,
        "ruby",
        "allofauthenticator",
        "Ruby declares one class per file and the requirement composite must load after the authenticator base class, so it cannot sit in the base API file as in the other languages");
    allow(
        ALLOWED_EXTRA,
        "ruby",
        "allofhttpawareauthenticator",
        "the token-aware variant of the requirement composite, in its own file for the same reason");
    allow(ALLOWED_EXTRA, "php", "callhookchain", "PHP chains hooks in one class, as it does for authenticators");
    allow(ALLOWED_EXTRA, "csharp", "modeljsoncontext", "the context the source generator of System.Text.Json reads (D470)");
    allow(ALLOWED_EXTRA, "csharp", "modelshapes", "how the source-generated decoder builds a model with init properties (D471)");
    allow(ALLOWED_EXTRA, "csharp", "operationmetadata", "the metadata of an operation (D1140) in its own file, one public type per C# file");
    allow(ALLOWED_EXTRA, "csharp", "securityrequirement", "one scheme of a security alternative (D1140), one public type per C# file");
    allow(ALLOWED_EXTRA, "csharp", "operationdetailsattribute", "the attribute that carries the metadata of an operation (D1140)");
    allow(ALLOWED_EXTRA, "csharp", "operationsecurityattribute", "one scheme of one security alternative (D1140): attribute arguments cannot nest objects");
    allow(ALLOWED_EXTRA, "csharp", "operationextensionattribute", "one vendor extension (D1140): attribute arguments cannot nest objects");
    allow(ALLOWED_EXTRA, "csharp", "chainedcallhook", "C# chains hooks in one class behind ICallHook.Chain");
    for (String language : Arrays.asList("csharp", "java", "kotlin", "node", "php", "python", "rust")) {
      allow(
          ALLOWED_EXTRA,
          language,
          "opentelemetrycallhook",
          "the optional OpenTelemetry adapter, shipped only where the language has a stable API package");
    }
    allow(ALLOWED_EXTRA, "go", "otelhook", "the optional OpenTelemetry adapter, its own Go package");
    allow(
        ALLOWED_EXTRA,
        "python",
        "httpxapiclient",
        "the optional transport that sends on the event loop; the other SDKs already send without a thread per call, or block by design (D982)");
    for (String language :
        Arrays.asList("dart", "elixir", "go", "java", "kotlin", "node", "python", "rust")) {
      allow(
          ALLOWED_EXTRA,
          language,
          "clock",
          "the injectable clock (D232); C# uses System.TimeProvider and PHP the PSR-20 ClockInterface, so they ship no clock interface");
    }
    allow(ALLOWED_EXTRA, "swift", "sdkclock", "the injectable clock (D232), named SDKClock so it does not shadow Swift's Clock");
    for (final String language : List.of("python", "php", "node")) {
      allow(ALLOWED_EXTRA, language, "operationmetadata", "the metadata of an operation (D1140) and what carries it on a method");
    }
    allow(ALLOWED_EXTRA, "php", "securityrequirement", "one scheme of a security alternative (D1140), one public type per PHP file");
    allow(ALLOWED_EXTRA, "php", "operationdetails", "the attribute that carries the metadata of an operation (D1140)");
    allow(ALLOWED_EXTRA, "java", "operationmetadata", "the metadata of an operation (D1140) in its own file, one public type per Java file");
    allow(ALLOWED_EXTRA, "go", "operationmetadata", "the metadata of an operation (D1140) that the call information and the documentation read");
    allow(ALLOWED_EXTRA, "rust", "operationmetadata", "the metadata of an operation (D1140) that the call information and the documentation read");
    allow(ALLOWED_EXTRA, "swift", "operationmetadata", "the metadata of an operation (D1140) that the call information and the documentation read");
    allow(ALLOWED_EXTRA, "java", "securityrequirement", "one scheme of a security alternative (D1140), one public type per Java file");
    allow(ALLOWED_EXTRA, "java", "operationdetails", "the annotation that carries the metadata of an operation (D1140)");
    allow(ALLOWED_EXTRA, "kotlin", "operationmetadata", "the metadata of an operation (D1140) in its own file, one public type per file as in Java");
    allow(ALLOWED_EXTRA, "kotlin", "securityrequirement", "one scheme of a security alternative (D1140), one public type per file as in Java");
    allow(ALLOWED_EXTRA, "kotlin", "operationdetails", "the annotation that carries the metadata of an operation (D1140)");
    allow(ALLOWED_EXTRA, "ruby", "operationmetadata", "the metadata of an operation (D1140), one constant per Ruby file");
    allow(ALLOWED_EXTRA, "ruby", "securityrequirement", "one scheme of a security alternative (D1140), one constant per Ruby file");
    allow(ALLOWED_EXTRA, "elixir", "operationmetadata", "the metadata of an operation (D1140), one module per Elixir file");
    allow(ALLOWED_EXTRA, "elixir", "securityrequirement", "one scheme of a security alternative (D1140), one module per Elixir file");
    allow(ALLOWED_EXTRA, "dart", "operationmetadata", "the metadata of an operation (D1140), one file per Dart type");
    allow(ALLOWED_EXTRA, "dart", "securityrequirement", "one scheme of a security alternative (D1140), one file per Dart type");
    allow(ALLOWED_EXTRA, "java", "retryinfo", "the description of a retry (D451) in its own file, one public type per Java file");
    allow(ALLOWED_EXTRA, "ruby", "retryinfo", "the description of a retry (D451) in its own file, one constant per Ruby file");
    allow(ALLOWED_EXTRA, "csharp", "retryinfo", "the description of a retry (D451) in its own file, one public type per C# file");
    allow(ALLOWED_EXTRA, "php", "retryinfo", "the description of a retry (D451) in its own file, one class per PHP file");
    allow(ALLOWED_EXTRA, "php", "retryobserver", "PHP interfaces have no default methods, so the retry notification (D451) is a second interface");
    allow(ALLOWED_EXTRA, "dart", "retryinfo", "the description of a retry (D451) in its own file, as the other hook types of Dart");
    allow(ALLOWED_EXTRA, "swift", "retryinfo", "the description of a retry (D451) in its own file, as CallInfo and CallOutcome are");
    allow(ALLOWED_EXTRA, "java", "systemclock", "the default clock (D232) in its own file, one public type per Java file");
    allow(ALLOWED_EXTRA, "kotlin", "systemclock", "the default clock (D232) object, one public type per file as in Java");
    allow(ALLOWED_EXTRA, "php", "systemclock", "the default PSR-20 clock (D232), one class per PHP file");
    allow(ALLOWED_EXTRA, "ruby", "systemclock", "the default clock (D232); Ruby duck-types the clock, so only the default ships, in a file named after its one constant");
    allow(ALLOWED_EXTRA, "php", "sleeper", "PSR-20 has no sleep, so the wait of the clock (D232) is its own interface");
    allow(ALLOWED_EXTRA, "php", "systemsleeper", "the default sleeper (D232), one class per PHP file");
    allow(ALLOWED_EXTRA, "php", "responseheaders", "the ResponseHeaders container that results, errors and streams share, one class per PHP file");
    allow(ALLOWED_EXTRA, "dart", "abstractapiclient", "dart base class the io and web clients extend");
    allow(ALLOWED_EXTRA, "node", "abstractapiclient", "TypeScript base class the node and web clients extend");
    allow(ALLOWED_EXTRA, "php", "abstractapiclient", "PHP base class the PSR-18 client extends");
    allow(ALLOWED_EXTRA, "swift", "anycodable", "Swift has no dynamic JSON value type, so one is shipped");
    allow(ALLOWED_EXTRA, "elixir", "retryinfo", "the description of a retry (D451) in its own file, one module per Elixir file");
    allow(ALLOWED_EXTRA, "elixir", "apimodule", "the macro every generated API module uses");
    allow(ALLOWED_EXTRA, "node", "brand", "TypeScript nominal-type brand helper");
    allow(ALLOWED_EXTRA, "elixir", "responseheaders", "the ResponseHeaders struct that results, errors and streams match on, kept in its own module so it compiles first");
    allow(ALLOWED_EXTRA, "ruby", "responseheaders", "the ResponseHeaders container that results, errors and streams share, kept in its own Ruby file");
    allow(ALLOWED_EXTRA, "node", "responseheaders", "the ResponseHeaders container that results, errors and streams share, kept in its own TypeScript module");
    allow(ALLOWED_EXTRA, "php", "clientlifecycle", "PHP closes the transport through an explicit lifecycle");
    allow(ALLOWED_EXTRA, "php", "compositeauthenticator", "PHP chains authenticators in one composite");
    allow(ALLOWED_EXTRA, "php", "noauth", "PHP null object for an unauthenticated client");
    allow(ALLOWED_EXTRA, "php", "configurationbuilder", "PHP has no named arguments for the options, so a builder");
    allow(ALLOWED_EXTRA, "php", "transportoptionsbuilder", "PHP builder for the transport options");
    for (String language : Arrays.asList("go", "node", "python", "rust")) {
      allow(
          ALLOWED_EXTRA,
          language,
          "credentials",
          "credential value types for the authenticators, which other languages declare inline");
    }
    allow(ALLOWED_EXTRA, "rust", "decodepath", "the tracker of the path of a decode error (D452), a serde deserializer of its own because serde keeps no path");
    allow(ALLOWED_EXTRA, "rust", "datetime", "rust date-time (de)serialisation helpers");
    allow(ALLOWED_EXTRA, "node", "decodepath", "the path of a decode failure (D452) in its own module, because the models and the serializer import each other");
    allow(ALLOWED_EXTRA, "node", "deepinput", "TypeScript helper that deep-freezes configuration input");
    allow(ALLOWED_EXTRA, "dart", "defaultapiclientio", "dart:io implementation chosen by conditional import");
    allow(ALLOWED_EXTRA, "dart", "defaultapiclientweb", "dart:html implementation chosen by conditional import");
    allow(ALLOWED_EXTRA, "node", "defaultapiclientweb", "browser implementation chosen by the package exports");
    for (String name :
        Arrays.asList(
            "dsawareobjectnormalizer", "dsmapnormalizer", "dssetnormalizer", "dsvectornormalizer",
            "decimalnormalizer", "durationnormalizer")) {
      allow(ALLOWED_EXTRA, "php", name, "Symfony Serializer normaliser for a PHP type it cannot handle");
    }
    allow(ALLOWED_EXTRA, "python", "duration", "python has no ISO-8601 duration type");
    allow(ALLOWED_EXTRA, "dart", "iso8601duration", "dart has no ISO-8601 duration type");
    allow(ALLOWED_EXTRA, "swift", "iso8601duration", "swift has no ISO-8601 duration type");
    allow(ALLOWED_EXTRA, "go", "iso8601", "go has no ISO-8601 duration type");
    allow(ALLOWED_EXTRA, "php", "preciseduration", "PHP DateInterval cannot hold an ISO-8601 duration");
    allow(ALLOWED_EXTRA, "rust", "protoduration", "rust duration parsing for the proto3 JSON form");
    allow(ALLOWED_EXTRA, "dart", "environment", "dart platform detection used by the conditional imports");
    allow(ALLOWED_EXTRA, "dart", "environmentio", "dart:io platform detection");
    allow(ALLOWED_EXTRA, "dart", "environmentweb", "dart:html platform detection");
    allow(ALLOWED_EXTRA, "csharp", "error:errorfactory", "csharp declares the factory that turns a declared error response into its typed error as its own type");
    allow(ALLOWED_EXTRA, "java", "error:errorfactory", "java declares the factory that turns a declared error response into its typed error as its own type");
    allow(ALLOWED_EXTRA, "kotlin", "error:errorfactory", "kotlin declares the factory that turns a declared error response into its typed error as its own type");
    allow(ALLOWED_EXTRA, "swift", "error:errorfactory", "swift declares the factory that turns a declared error response into its typed error as its own type");
    allow(ALLOWED_EXTRA, "rust", "error:configuration", "rust error for an invalid client configuration");
    allow(ALLOWED_EXTRA, "swift", "error:configuration", "swift error for an invalid client configuration");
    allow(ALLOWED_EXTRA, "rust", "error:oauth2authorizationcode", "rust error of the authorization-code flow");
    allow(ALLOWED_EXTRA, "swift", "error:oauth2authorizationcode", "swift error of the authorization-code flow");
    allow(ALLOWED_EXTRA, "go", "errors", "go declares the shared error helpers next to the errors package");
    allow(ALLOWED_EXTRA, "rust", "formurlencode", "rust has no form-encoding in the standard library");
    allow(ALLOWED_EXTRA, "kotlin", "httpclientfactory", "kotlin JVM source set creates the platform HTTP client");
    allow(ALLOWED_EXTRA, "swift", "indirect", "swift indirect-box wrapper for recursive models");
    allow(ALLOWED_EXTRA, "rust", "jsonvalue", "rust dynamic JSON value type");
    allow(ALLOWED_EXTRA, "go", "pathutils", "go path-template helpers");
    allow(ALLOWED_EXTRA, "php", "psr18apiclient", "the PSR-18 client implementation");
    allow(ALLOWED_EXTRA, "java", "challengeauthenticator", "java declares the challenge interface of the digest authenticator in its own file");
    allow(ALLOWED_EXTRA, "php", "deviceauthorization", "PHP class for the device authorization response (one class per file)");
    allow(ALLOWED_EXTRA, "ruby", "deviceauthorization", "Ruby class for the device authorization response (one class per file)");
    allow(ALLOWED_EXTRA, "php", "encodedpart", "PHP multipart part carrying its Encoding Object headers");
    allow(
        ALLOWED_EXTRA,
        "php",
        "explodedfields",
        "PSR-4 has one class per file; the other languages nest it in the value serializer");
    allow(ALLOWED_EXTRA, "php", "orderedparts", "PHP marker for the parts of an ordered multipart body (D287); one class per file, where the other languages use a list type of their own");
    allow(ALLOWED_EXTRA, "php", "rawhttpresponse", "PHP wrapper for the PSR-7 response");
    allow(ALLOWED_EXTRA, "go", "requestoption", "go functional request options");
    for (String language : Arrays.asList("java", "php", "ruby")) {
      allow(ALLOWED_EXTRA, language, "servervariable", "server URL variable type of a server entry");
    }
    allow(ALLOWED_EXTRA, "python", "types", "python shared type aliases");
    allow(ALLOWED_EXTRA, "ruby", "types", "ruby shared type aliases for the RBS signatures");
    allow(ALLOWED_EXTRA, "ruby", "version", "ruby gem version constant");
    allow(ALLOWED_EXTRA, "node", "version", "node exported SDK version constant");
    for (String language : Arrays.asList("java", "kotlin", "php")) {
      allow(
          ALLOWED_EXTRA,
          language,
          "clientinterface",
          "the mock seam: ClientInterface is the top-level client a test fakes, beside Client");
      for (String group : apiTags()) {
        allow(
            ALLOWED_EXTRA,
            language,
            group + "apiinterface",
            "the mock seam: the interface of the " + group + " API group a test fakes");
      }
    }
    allow(
        ALLOWED_EXTRA,
        "swift",
        "clientprotocol",
        "the mock seam: ClientProtocol is the top-level client a test fakes, beside Client");
    for (String group : apiTags()) {
      allow(
          ALLOWED_EXTRA,
          "swift",
          group + "apiprotocol",
          "the mock seam: the protocol of the " + group + " API group a test fakes");
    }

    allow(ALLOWED_FILE, "elixir", "lib/petstore_client/models/models_module.ex", "namespace module of the models");
    allow(ALLOWED_FILE, "go", "pkg/models/date_time.go", "go date-time model helper");
    allow(ALLOWED_FILE, "go", "internal/digestseam/digestseam.go", "go digest test seam, internal to the module");
    allow(ALLOWED_EXTRA, "go", "decodepath", "go decoder that names the value that failed (D452), internal to the module");
    allow(ALLOWED_EXTRA, "go", "protoduration", "go protobuf-JSON duration codec, internal to the module");
    allow(ALLOWED_EXTRA, "go", "exactdecimal", "go exact decimal codec, internal to the module");
    allow(ALLOWED_EXTRA, "go", "tuple", "go generic TupleN types in the public pkg/tuple package, with a JSON array codec; go has no native tuple (#85)");
    allow(ALLOWED_EXTRA, "swift", "exactdecimal", "swift exact decimal type that keeps the scale (D204)");
    allow(ALLOWED_EXTRA, "dart", "cancellationtoken", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "elixir", "cancellationtoken", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "java", "cancellationtoken", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "php", "cancellationtoken", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "python", "cancellationtoken", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "ruby", "cancellationtoken", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "swift", "cancellationtoken", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "php", "cancellationscope", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "dart", "error:cancelled", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "elixir", "error:cancelled", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "ruby", "error:cancelled", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "rust", "error:cancelled", "client-level cancellation (D202)");
    allow(ALLOWED_EXTRA, "php", "error:cancelled", "client-level cancellation (D202)");
    allow(ALLOWED_FILE, "go", "pkg/models/json_marshal.go", "go JSON marshalling helper of the models");
    allow(
        ALLOWED_FILE,
        "go",
        "pkg/models/nullable.go",
        "go three-state Nullable[T] for an optional nullable property with a schema default, beside Set");
    allow(ALLOWED_FILE, "go", "pkg/models/set.go", "go set type used by the models");
    allow(ALLOWED_FILE, "rust", "src/models/base64_serde.rs", "rust serde helper for base64 fields");
  }

  /**
   * The role names of the spec's API groups, sorted. Each group gets one API file per language (an
   * interface or protocol the tests fake), so the mock-seam allowances follow the spec, not a list.
   */
  private static List<String> apiTags() {
    try {
      return new ArrayList<>(new TreeSet<>(FileRoleNormaliser.SpecNames.read(SPEC).groups));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static final class Layout {
    final Map<String, Map<String, List<String>>> roles = new TreeMap<>();
    final List<String> unknown = new ArrayList<>();
    final Set<String> core = new TreeSet<>();
  }

  private static final class Holder {
    static final Layout LAYOUT = load();
  }

  private static Layout layout() {
    return Holder.LAYOUT;
  }

  private static Layout load() {
    try {
      return read();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Layout read() throws IOException {
    FileRoleNormaliser.SpecNames spec = FileRoleNormaliser.SpecNames.read(SPEC);
    Layout result = new Layout();
    for (String language : FileRoleNormaliser.languages()) {
      FileRoleNormaliser normaliser = new FileRoleNormaliser(language, spec);
      for (String file : files(language)) {
        Classified classified = normaliser.classify(file);
        if (classified.kind == Kind.SOURCE) {
          result
              .roles
              .computeIfAbsent(classified.role, k -> new TreeMap<>())
              .computeIfAbsent(language, k -> new ArrayList<>())
              .add(file);
        } else if (classified.kind == Kind.UNKNOWN) {
          result.unknown.add(language + " " + file);
        }
      }
    }
    for (Map.Entry<String, Map<String, List<String>>> role : result.roles.entrySet()) {
      if (role.getValue().size() >= CORE_THRESHOLD) {
        result.core.add(role.getKey());
      }
    }
    return result;
  }

  /**
   * The tracked files of one golden folder, plus new files that are not ignored. Build output a
   * spec run leaves in the folder (caches, lock files) is ignored by git and is not a golden.
   */
  private static List<String> files(String language) throws IOException {
    Path root = GOLDENS.resolve(language);
    Process process =
        new ProcessBuilder(
                "git", "ls-files", "--cached", "--others", "--exclude-standard", "-z", "--", ".")
            .directory(root.toFile())
            .redirectErrorStream(false)
            .start();
    byte[] output = process.getInputStream().readAllBytes();
    try {
      if (process.waitFor() != 0) {
        throw new IOException("git ls-files failed in " + root);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("interrupted while listing " + root, e);
    }
    List<String> files = new ArrayList<>();
    for (String file : new String(output, StandardCharsets.UTF_8).split("\u0000", -1)) {
      if (!file.isEmpty() && Files.isRegularFile(root.resolve(file))) {
        files.add(file);
      }
    }
    Collections.sort(files);
    return files;
  }

  private static boolean allowed(
      Map<String, Map<String, String>> table, String language, String key) {
    Map<String, String> forLanguage = table.get(language);
    return forLanguage != null && forLanguage.containsKey(key);
  }

  private static String expected(Layout layout, String language, String role) {
    Map<String, List<String>> have = layout.roles.get(role);
    String sample = "";
    if (have != null) {
      List<String> sampleFiles = have.values().iterator().next();
      sample = sampleFiles.get(0).replaceAll(".*/", "").replaceAll("\\.[^.]*$", "");
    }
    if (role.startsWith("error:")) {
      sample = sample.replaceAll("(Exception|Error|_exception|_error|-exception|-error)$", "");
      sample = sample + (EXCEPTION_SUFFIX.contains(language) ? "Exception" : "Error");
    }
    return FileRoleNormaliser.expectedFileName(language, sample);
  }

  private static String nearest(Layout layout, String role) {
    String best = "none";
    int bestDistance = Integer.MAX_VALUE;
    for (String candidate : layout.core) {
      int distance = distance(role, candidate);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = candidate;
      }
    }
    return best;
  }

  private static int distance(String a, String b) {
    int[] previous = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) {
      previous[j] = j;
    }
    for (int i = 1; i <= a.length(); i++) {
      int[] current = new int[b.length() + 1];
      current[0] = i;
      for (int j = 1; j <= b.length(); j++) {
        int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
        current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
      }
      previous = current;
    }
    return previous[b.length()];
  }

  @Test
  void aMakefileThatWritesReportsHasAnIgnoreLineForThem() throws IOException {
    for (Path sdk : sdks()) {
      if (Files.readString(sdk.resolve("Makefile")).contains(".out/")) {
        assertThat(Files.readAllLines(sdk.resolve(".gitignore")))
            .as("%s/.gitignore", sdk.getFileName())
            .anyMatch(line -> line.matches("/?\\.out/?"));
      }
    }
  }

  /** What git says of the {@code linguist-generated} attribute of files of one golden, alone in a repository. */
  private static Map<String, String> generatedMarks(Path work, String language, List<String> files)
      throws IOException {
    Path repository = Files.createDirectory(work.resolve(language));
    Files.copy(GOLDENS.resolve(language).resolve(".gitattributes"), repository.resolve(".gitattributes"));
    git(repository, List.of("init", "--quiet"));
    List<String> command = new ArrayList<>(List.of("check-attr", "-z", "linguist-generated", "--"));
    command.addAll(files);
    String[] fields = git(repository, command).split("\u0000", -1);
    Map<String, String> marks = new TreeMap<>();
    for (int i = 0; i + 2 < fields.length; i += 3) {
      marks.put(fields[i], fields[i + 2]);
    }
    assertThat(marks).as("files git answered for in %s", language).hasSameSizeAs(files);
    return marks;
  }

  private static String git(Path repository, List<String> arguments) throws IOException {
    List<String> command = new ArrayList<>(List.of("git"));
    command.addAll(arguments);
    Process process =
        new ProcessBuilder(command).directory(repository.toFile()).redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    try {
      assertThat(process.waitFor()).as("%s: %s", command, output).isZero();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("interrupted while running " + command, e);
    }
    return output;
  }

  /** The files of a golden whose role starts with one of the prefixes, by language. */
  private static Map<String, List<String>> filesOfRoles(String... prefixes) throws IOException {
    Map<String, List<String>> found = new TreeMap<>();
    FileRoleNormaliser.SpecNames spec = FileRoleNormaliser.SpecNames.read(SPEC);
    for (String language : FileRoleNormaliser.languages()) {
      FileRoleNormaliser normaliser = new FileRoleNormaliser(language, spec);
      List<String> matching = new ArrayList<>();
      for (String file : files(language)) {
        Classified classified = normaliser.classify(file);
        if (classified.kind == Kind.PER_SPEC
            && Arrays.stream(prefixes).anyMatch(classified.role::startsWith)) {
          matching.add(file);
        }
      }
      assertThat(matching).as("%s files of %s", language, Arrays.toString(prefixes)).isNotEmpty();
      found.put(language, matching);
    }
    return found;
  }

  @Test
  void gitReadsEveryApiAndOptionsFileAsGenerated(@TempDir Path work) throws IOException {
    for (Map.Entry<String, List<String>> sdk : filesOfRoles("api:", "options:").entrySet()) {
      assertThat(generatedMarks(work, sdk.getKey(), sdk.getValue()))
          .as(sdk.getKey())
          .allSatisfy((file, mark) -> assertThat(mark).as(file).isEqualTo("true"));
    }
  }

  @Test
  void gitReadsEveryModelFileAsGenerated(@TempDir Path work) throws IOException {
    for (Map.Entry<String, List<String>> sdk : filesOfRoles("model:").entrySet()) {
      assertThat(generatedMarks(work, sdk.getKey(), sdk.getValue()))
          .as(sdk.getKey())
          .allSatisfy((file, mark) -> assertThat(mark).as(file).isEqualTo("true"));
    }
  }

  @Test
  void gitReadsNoProjectFileAsGenerated(@TempDir Path work) throws IOException {
    FileRoleNormaliser.SpecNames spec = FileRoleNormaliser.SpecNames.read(SPEC);
    for (String language : FileRoleNormaliser.languages()) {
      FileRoleNormaliser normaliser = new FileRoleNormaliser(language, spec);
      List<String> project = new ArrayList<>();
      for (String file : files(language)) {
        Kind kind = normaliser.classify(file).kind;
        if (kind == Kind.MANIFEST || kind == Kind.TEST || kind == Kind.EXAMPLE) {
          project.add(file);
        }
      }
      assertThat(project).contains("README.md");
      assertThat(generatedMarks(work, language, project))
          .as(language)
          .allSatisfy((file, mark) -> assertThat(mark).as(file).isEqualTo("unspecified"));
    }
  }

  @Test
  void theEditorSettingsIndentAMakefileWithTabs() throws IOException {
    for (Path sdk : sdks()) {
      assertThat(Files.readString(sdk.resolve(".editorconfig")))
          .as("%s/.editorconfig", sdk.getFileName())
          .containsPattern("(?m)^\\[Makefile]\nindent_style = tab$");
    }
  }

  @Test
  void theJavaEditorIndentIsTheIndentOfTheFormatter() throws IOException {
    int indent =
        Files.readAllLines(GOLDENS.resolve("java/src/main/java/com/example/petstore/Clock.java"))
            .stream()
            .filter(line -> line.matches(" +[a-zA-Z@].*"))
            .mapToInt(line -> line.length() - line.stripLeading().length())
            .min()
            .orElseThrow();
    assertThat(Files.readString(GOLDENS.resolve("java/.editorconfig")))
        .contains("[*.java]\nindent_size = " + indent + "\n");
  }

  @Test
  void everyMakefileBuildsTheExamplesBeforeItRunsThem() throws IOException {
    for (Path sdk : sdks()) {
      assertThat(Files.readAllLines(sdk.resolve("Makefile")))
          .as("%s/Makefile", sdk.getFileName())
          .contains("examples-run: examples");
    }
  }

  /** The twelve golden SDK folders. */
  private static List<Path> sdks() throws IOException {
    try (java.util.stream.Stream<Path> folders = Files.list(GOLDENS)) {
      List<Path> sdks =
          folders
              .filter(folder -> Files.exists(folder.resolve("Makefile")))
              .sorted()
              .collect(java.util.stream.Collectors.toList());
      assertThat(sdks).hasSize(12);
      return sdks;
    }
  }

  @Test
  void everyLanguageHasEveryCoreRole() {
    Layout layout = layout();
    List<String> problems = new ArrayList<>();
    for (Map.Entry<String, Map<String, List<String>>> entry : layout.roles.entrySet()) {
      String role = entry.getKey();
      if (!layout.core.contains(role)) {
        continue;
      }
      Set<String> have = entry.getValue().keySet();
      for (String language : FileRoleNormaliser.languages()) {
        if (!have.contains(language) && !allowed(ALLOWED_MISSING, language, role)) {
          problems.add(
              language
                  + " is missing the core role '"
                  + role
                  + "' (languages that have it: "
                  + new TreeSet<>(have)
                  + "); expected a file like "
                  + expected(layout, language, role));
        }
      }
    }
    assertThat(problems).as("missing core roles").isEmpty();
  }

  @Test
  void noLanguageHasAnExtraneousFile() {
    Layout layout = layout();
    List<String> problems = new ArrayList<>();
    for (String entry : layout.unknown) {
      String language = entry.substring(0, entry.indexOf(' '));
      String file = entry.substring(entry.indexOf(' ') + 1);
      if (!allowed(ALLOWED_FILE, language, file)) {
        problems.add(language + " has the extraneous file " + file);
      }
    }
    for (Map.Entry<String, Map<String, List<String>>> role : layout.roles.entrySet()) {
      if (layout.core.contains(role.getKey())) {
        continue;
      }
      for (Map.Entry<String, List<String>> have : role.getValue().entrySet()) {
        if (!allowed(ALLOWED_EXTRA, have.getKey(), role.getKey())) {
          problems.add(
              have.getKey()
                  + " has the extraneous file "
                  + have.getValue()
                  + " (role '"
                  + role.getKey()
                  + "', nearest core role '"
                  + nearest(layout, role.getKey())
                  + "')");
        }
      }
    }
    assertThat(problems).as("extraneous files").isEmpty();
  }

  @Test
  void noRoleIsSpelledTwiceInOneLanguage() {
    Layout layout = layout();
    List<String> problems = new ArrayList<>();
    for (Map.Entry<String, Map<String, List<String>>> role : layout.roles.entrySet()) {
      for (Map.Entry<String, List<String>> have : role.getValue().entrySet()) {
        if (have.getValue().size() > 1 && !allowed(ALLOWED_DUPLICATE, have.getKey(), role.getKey())) {
          problems.add(
              have.getKey() + " spells the role '" + role.getKey() + "' twice: " + have.getValue());
        }
      }
    }
    assertThat(problems).as("duplicated roles").isEmpty();
  }

  @Test
  void everyAllowedExceptionStillApplies() {
    Layout layout = layout();
    List<String> stale = new ArrayList<>();
    for (Map.Entry<String, Map<String, String>> table : ALLOWED_MISSING.entrySet()) {
      for (String role : table.getValue().keySet()) {
        Map<String, List<String>> have = layout.roles.get(role);
        if (!layout.core.contains(role) || (have != null && have.containsKey(table.getKey()))) {
          stale.add(table.getKey() + " no longer needs the missing-role exception " + role);
        }
      }
    }
    for (Map.Entry<String, Map<String, String>> table : ALLOWED_EXTRA.entrySet()) {
      for (String role : table.getValue().keySet()) {
        Map<String, List<String>> have = layout.roles.get(role);
        if (have == null || !have.containsKey(table.getKey()) || layout.core.contains(role)) {
          stale.add(table.getKey() + " no longer needs the extra-role exception " + role);
        }
      }
    }
    for (Map.Entry<String, Map<String, String>> table : ALLOWED_DUPLICATE.entrySet()) {
      for (String role : table.getValue().keySet()) {
        Map<String, List<String>> have = layout.roles.get(role);
        if (have == null || !have.containsKey(table.getKey()) || have.get(table.getKey()).size() < 2) {
          stale.add(table.getKey() + " no longer needs the duplicate-role exception " + role);
        }
      }
    }
    for (Map.Entry<String, Map<String, String>> table : ALLOWED_FILE.entrySet()) {
      for (String file : table.getValue().keySet()) {
        if (!layout.unknown.contains(table.getKey() + " " + file)) {
          stale.add(table.getKey() + " no longer needs the file exception " + file);
        }
      }
    }
    assertThat(stale).as("stale exceptions").isEmpty();
  }

  @Test
  void theCoreRolesAreTheSharedArchitecture() {
    Layout layout = layout();
    assertThat(layout.core)
        .contains(
            "objectserializer",
            "apiclient",
            "baseapi",
            "configuration",
            "valueserializer",
            "headerselector",
            "tracecontextutil",
            "transportoptions",
            "authenticator",
            "oauth2tokenmanager",
            "error:api",
            "error:notfound");
    assertThat(layout.core.size()).isGreaterThanOrEqualTo(50);
  }
}

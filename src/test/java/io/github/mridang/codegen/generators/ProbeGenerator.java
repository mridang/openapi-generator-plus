package io.github.mridang.codegen.generators;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.openapitools.codegen.DefaultGenerator;
import org.openapitools.codegen.config.CodegenConfigurator;

/**
 * Generates an SDK from the PROBE spec rather than the petstore fixture.
 *
 * <p>The probe spec shares no vocabulary with petstore, which is what lets
 * {@link FixtureVocabularyLeakTest} tell a value derived from the spec apart
 * from a literal hardcoded in a template. It also carries the shapes petstore
 * lacks — a leading-acronym tag, a map of byte arrays, and a schema named after
 * the root package — each of which concealed a real defect behind a green suite.
 *
 * <p>Unlike {@link ClientGenerator} this does NOT set {@code generateTests}, so
 * only the templates a real client receives are rendered.
 */
public final class ProbeGenerator {

    private static final String SPEC_RESOURCE = "specs/probe/openapi.yaml";

    /** Every generator this project ships, by registered name. */
    public static final List<String> ALL_GENERATORS =
            List.of(
                    "csharp-plus",
                    "dart-plus",
                    "elixir-plus",
                    "go-plus",
                    "java-plus",
                    "kotlin-plus",
                    "node-plus",
                    "php-plus",
                    "python-plus",
                    "ruby-plus",
                    "rust-plus",
                    "swift-plus");

    private ProbeGenerator() {}

    /**
     * Renders {@code generatorName} from the probe spec into {@code outputDir}.
     *
     * @param generatorName the registered generator name, e.g. {@code java-plus}
     * @param properties additional properties to pass to the codegen
     * @param outputDir the directory to generate into
     * @throws IOException if the spec cannot be read or the output written
     */
    public static void generate(
            String generatorName, Map<String, Object> properties, Path outputDir)
            throws IOException {
        final URL specUrl = ProbeGenerator.class.getClassLoader().getResource(SPEC_RESOURCE);
        if (specUrl == null) {
            throw new IllegalStateException("Could not find probe spec: " + SPEC_RESOURCE);
        }
        generate(generatorName, properties, outputDir, specUrl.getPath());
    }

    /**
     * Renders {@code generatorName} from the spec file at {@code specPath}.
     *
     * @param generatorName the registered generator name
     * @param properties additional properties to pass to the codegen
     * @param outputDir the directory to generate into
     * @param specPath the OpenAPI document to read
     * @throws IOException if the spec cannot be read or the output written
     */
    public static void generate(
            String generatorName,
            Map<String, Object> properties,
            Path outputDir,
            String specPath)
            throws IOException {
        Files.createDirectories(outputDir);

        final CodegenConfigurator configurator =
                new CodegenConfigurator()
                        .setGeneratorName(generatorName)
                        .setInputSpec(specPath)
                        .setOutputDir(outputDir.toString().replace("\\", "/"))
                        .setValidateSpec(false)
                        .setAdditionalProperties(new HashMap<>(properties));

        final DefaultGenerator generator = new DefaultGenerator();
        generator.setGenerateMetadata(false);
        generator.opts(configurator.toClientOptInput()).generate();
    }

    /** A model whose array property of an inline enum has a default, the shape of an inline enum default. */
    public static final String INLINE_ENUM_DEFAULT_SPEC =
            """
                                                          openapi: 3.0.3
                                                          info: {title: Probe, version: 1.0.0}
                                                          paths: {}
                                                          components:
                                                            schemas:
                                                              SubmitTicket:
                                                                type: object
                                                                properties:
                                                                  reply_channels:
                                                                    type: array
                                                                    items: {type: string, enum: [text, audio]}
                                                                    default: [audio]
                                                          """;

    /**
     * Renders {@code generatorName} from {@link #INLINE_ENUM_DEFAULT_SPEC} and returns the text of every
     * generated file, joined.
     *
     * @param generatorName the registered generator name
     * @param directory a scratch directory
     * @return all generated text
     * @throws IOException if the spec cannot be written or the output read
     */
    public static String generateInlineEnumDefault(String generatorName, Path directory) throws IOException {
        return generateText(generatorName, INLINE_ENUM_DEFAULT_SPEC, directory);
    }

    /** An anyOf with a discriminator over two object schemas, the shape of a union its variants could extend. */
    public static final String ANY_OF_DISCRIMINATOR_SPEC =
            """
                                                           openapi: 3.0.3
                                                           info: {title: Probe, version: 1.0.0}
                                                           paths: {}
                                                           components:
                                                             schemas:
                                                               JournalEntry:
                                                                 anyOf:
                                                                   - $ref: '#/components/schemas/TextEntry'
                                                                   - $ref: '#/components/schemas/LinesEntry'
                                                                 discriminator: {propertyName: type}
                                                               TextEntry:
                                                                 type: object
                                                                 required: [type, text]
                                                                 properties:
                                                                   type: {type: string, const: entry}
                                                                   text: {type: string}
                                                               LinesEntry:
                                                                 type: object
                                                                 required: [type, lines]
                                                                 properties:
                                                                   type: {type: string, const: entry}
                                                                   lines: {type: array, items: {type: string}}
                                                           """;

    /**
     * Renders {@code generatorName} from {@code specText} and returns the text of every generated file,
     * joined.
     *
     * @param generatorName the registered generator name
     * @param specText the OpenAPI document
     * @param directory a scratch directory
     * @return all generated text
     * @throws IOException if the spec cannot be written or the output read
     */
    public static String generateText(String generatorName, String specText, Path directory) throws IOException {
        final Path spec = directory.resolve("openapi.yaml");
        Files.writeString(spec, specText);
        final Path out = directory.resolve("out");
        generate(generatorName, Map.of("skipFormatter", "true"), out, spec.toString());
        final StringBuilder text = new StringBuilder();
        try (java.util.stream.Stream<Path> files = Files.walk(out)) {
            for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                try {
                    text.append(Files.readString(file)).append('\n');
                } catch (java.nio.charset.MalformedInputException binary) {
                    // A binary file holds no default.
                }
            }
        }
        return text.toString();
    }

    /**
     * Unions that share their variants: the first is their base, the second has a default, the third has none, and the
     * last maps a value to a schema with no properties, which is no generated model.
     */
    public static final String SHARED_VARIANTS_SPEC = """
                openapi: 3.2.0
                info: {title: Probe, version: 1.0.0}
                paths: {}
                components:
                  schemas:
                    Cat: {type: object, required: [kind], properties: {kind: {type: string}}}
                    Dog: {type: object, required: [kind], properties: {kind: {type: string}}}
                    Other: {type: object, properties: {kind: {type: string}}}
                    Guest:
                      oneOf: [{$ref: '#/components/schemas/Cat'}, {$ref: '#/components/schemas/Dog'}]
                      discriminator: {propertyName: kind, mapping: {kitty: Cat, puppy: '#/components/schemas/Dog'}}
                    Pet:
                      oneOf: [{$ref: '#/components/schemas/Cat'}, {$ref: '#/components/schemas/Dog'}, {$ref: '#/components/schemas/Other'}]
                      discriminator:
                        propertyName: kind
                        mapping: {kitty: Cat, puppy: '#/components/schemas/Dog'}
                        defaultMapping: Other
                    Visitor:
                      oneOf: [{$ref: '#/components/schemas/Cat'}, {$ref: '#/components/schemas/Dog'}]
                      discriminator: {propertyName: kind, mapping: {kitty: Cat, puppy: '#/components/schemas/Dog'}}
                    Bare: {type: object, additionalProperties: false}
                    Keeper:
                      oneOf: [{$ref: '#/components/schemas/Cat'}, {$ref: '#/components/schemas/Bare'}]
                      discriminator: {propertyName: kind, mapping: {kitty: Cat, bare: '#/components/schemas/Bare'}, defaultMapping: Bare}""";
}

package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ProbeGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The dict forms the generator writes for a document whose names and keys are awkward. */
class PythonDictTypesTest {

    private static final String SPEC = """
            openapi: 3.0.3
            info: { title: Acme, version: '1' }
            paths:
              /crates:
                post:
                  operationId: addCrates
                  requestBody:
                    required: true
                    content:
                      application/json:
                        schema: { type: array, items: { $ref: '#/components/schemas/Crate' } }
                  responses: { '204': { description: ok } }
            components:
              schemas:
                Crate:
                  type: object
                  required: [from]
                  properties:
                    from: { type: string }
                    x-size: { type: integer }
                    lids: { type: array, uniqueItems: true, items: { type: string } }
                CrateDict:
                  type: object
                  properties:
                    label: { type: string }
            """;

    private static String crate;
    private static String api;

    @BeforeAll
    static void generate(@TempDir final Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate("python-plus", Map.of("skipFormatter", "true"), out, spec.toString());
        crate = read(out, "crate.py");
        api = read(out, "default_api.py");
    }

    private static String read(final Path out, final String file) throws IOException {
        try (Stream<Path> files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.getFileName().toString().equals(file))
                    .collect(Collectors.toList())
                    .getFirst());
        }
    }

    @Test
    void aSchemaThatHasTheDictNameMovesTheDictToTheLongName() {
        assertTrue(crate.contains("class CrateTypedDict(_CrateTypedDictRequired, _CrateTypedDictOptional):"), crate);
    }

    @Test
    void theKeysAreTheWireNamesAndASetAlsoTakesAList() {
        assertTrue(crate.contains("'from': 'StrictStr',"), crate);
        assertTrue(crate.contains("'x-size': 'Optional[Int64]',"), crate);
        assertTrue(crate.contains("'lids': 'Optional[Union[Set[StrictStr], List[StrictStr]]]',"), crate);
    }

    @Test
    void aListArgumentTakesASequenceOfModelsAndDictsAndIsConverted() {
        assertTrue(api.contains("typing.Sequence[Union[Crate, CrateTypedDict]]"), api);
        assertTrue(api.contains("as_model(List[Crate], crate)"), api);
    }
}

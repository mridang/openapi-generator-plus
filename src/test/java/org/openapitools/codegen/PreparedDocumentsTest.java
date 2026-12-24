package org.openapitools.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.github.mridang.codegen.generators.files.GenerationPool;
import io.github.mridang.codegen.generators.go.BetterGoCodegen;
import io.github.mridang.codegen.generators.php.BetterPHPCodegen;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PreparedDocumentsTest {

    private static final String SPEC = "src/spec/resources/specs/petstore/openapi.yaml";

    private static OpenAPI parse() {
        final ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveResponses(true);
        return new OpenAPIV3Parser().read(SPEC, null, options);
    }

    private static String text(OpenAPI document) throws JsonProcessingException {
        return Json31.mapper().writeValueAsString(document);
    }

    private static <T extends DefaultCodegen> T processed(T config) {
        config.processOpts();
        return config;
    }

    /** The document as {@code configureGeneratorProperties} of upstream leaves it for a language that runs alone. */
    private static OpenAPI preparedByUpstream(CodegenConfig config) {
        final OpenAPI document = parse();
        config.openapiNormalizer().put("NORMALIZE_31SPEC", "true");
        OpenAPINormalizer.createNormalizer(document, config.openapiNormalizer()).normalize();
        final InlineModelResolver resolver = new InlineModelResolver();
        resolver.setInlineSchemaNameMapping(config.inlineSchemaNameMapping());
        resolver.setInlineSchemaOptions(config.inlineSchemaOption());
        resolver.flatten(document);
        return document;
    }

    @Test
    void eachLanguageGetsTheDocumentItWouldHaveMadeAlone() throws JsonProcessingException {
        final PreparedDocuments documents = new PreparedDocuments(parse());
        final String alone = text(preparedByUpstream(processed(new BetterGoCodegen())));
        assertEquals(alone, text(documents.preparedFor(processed(new BetterGoCodegen()))));
        assertEquals(alone, text(documents.preparedFor(processed(new BetterPHPCodegen()))));
    }

    @Test
    void aLanguageThatChangesItsDocumentChangesNoOther() throws JsonProcessingException {
        final OpenAPI parsed = parse();
        final String before = text(parsed);
        final PreparedDocuments documents = new PreparedDocuments(parsed);
        final OpenAPI first = documents.preparedFor(processed(new BetterGoCodegen()));
        final String prepared = text(first);
        first.getComponents().getSchemas().clear();
        first.getPaths().clear();
        final OpenAPI second = documents.preparedFor(processed(new BetterPHPCodegen()));
        assertNotSame(first, second);
        assertEquals(prepared, text(second));
        assertEquals(before, text(parsed));
    }

    @Test
    void languagesWithOtherOptionsDoNotShare() throws JsonProcessingException {
        final PreparedDocuments documents = new PreparedDocuments(parse());
        final BetterGoCodegen filtering = processed(new BetterGoCodegen());
        filtering.openapiNormalizer().put("FILTER", "operationId:addPet");
        final BetterGoCodegen plain = processed(new BetterGoCodegen());
        final String filtered = text(documents.preparedFor(filtering));
        assertNotEquals(filtered, text(documents.preparedFor(plain)));
        assertEquals(filtered, text(documents.preparedFor(filtering)));
    }

    @Test
    void languagesThatAskAtTheSameTimeEachGetTheirOwn() throws JsonProcessingException {
        final PreparedDocuments documents = new PreparedDocuments(parse());
        final List<OpenAPI> all = GenerationPool.shared().map(List.of(1, 2, 3, 4),
                language -> documents.preparedFor(processed(new BetterGoCodegen())));
        final Set<OpenAPI> distinct = Collections.newSetFromMap(new IdentityHashMap<>());
        distinct.addAll(all);
        assertEquals(4, distinct.size());
        for (OpenAPI document : all) {
            assertEquals(text(all.get(0)), text(document));
        }
    }
}

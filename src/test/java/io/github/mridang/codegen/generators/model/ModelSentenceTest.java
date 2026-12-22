package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class ModelSentenceTest {

    private static String about(final Schema<?> schema) {
        final DecidedModel decided = SharedModelGenerator
                .generate(Map.of("Thing", schema), ModelFixtures.javaWithoutCapabilities())
                .models().get(ModelId.of("Thing"));
        return ModelSentence.of(Objects.requireNonNull(decided)).about("Thing");
    }

    @Test
    void eachKindHasOneSentence() {
        assertEquals("Thing is a model class generated from the OpenAPI schema.",
                about(new ObjectSchema().addProperty("a", new StringSchema())));
        assertEquals("Thing is an enumeration of allowed values.", about(new StringSchema()._enum(List.of("a", "b"))));
        assertEquals("Thing is a union type (oneOf).",
                about(new ComposedSchema().oneOf(List.of(new StringSchema(), new ObjectSchema().addProperty("a", new StringSchema())))));
        assertEquals("Thing is a union type (anyOf).",
                about(new ComposedSchema().anyOf(List.of(new StringSchema(), new ObjectSchema().addProperty("a", new StringSchema())))));
    }

    @Test
    void aSchemaThatOnlyRenamesAnotherIsAModelClass() {
        assertEquals("Thing is a model class generated from the OpenAPI schema.", ModelSentence.of(null).about("Thing"));
    }

    @Test
    void aMemberIsDocumentedByItsValue() {
        assertEquals("Represents the value \"on\".", ModelSentence.aboutValue("\"on\""));
    }
}

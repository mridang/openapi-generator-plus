package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AmbiguousUnionsTest {

    private static final String DECODE_SUFFIX =
            ". A payload that matches several variants decodes as the first declared one";

    private static Schema<Object> refTo(String name) {
        Schema<Object> schema = new Schema<>();
        schema.set$ref("#/components/schemas/" + name);
        return schema;
    }

    private static Schema<Object> objectSchema() {
        return typed("object");
    }

    private static Schema<Object> typed(String type) {
        Schema<Object> schema = new Schema<>();
        schema.setType(type);
        return schema;
    }

    private static Schema<Object> oneOfSchema(Schema<?>... variants) {
        Schema<Object> union = new Schema<>();
        union.setOneOf(new ArrayList<>(List.of(variants)));
        return union;
    }

    private static OpenAPI specWith(Map<String, ? extends Schema<?>> schemas) {
        OpenAPI api = new OpenAPI().components(new Components());
        schemas.forEach((name, schema) -> api.getComponents().addSchemas(name, schema));
        return api;
    }

  @Test
  @DisplayName("a oneOf of two object variants without a discriminator is named in one warning")
  void ambiguousOneOfNamesItsObjectVariants() {
    final OpenAPI api = specWith(Map.of(
        "Pet", oneOfSchema(refTo("Cat"), refTo("Dog")),
        "Cat", objectSchema(),
        "Dog", objectSchema()));

    assertEquals(
        List.of("Ambiguous oneOf 'Pet' has no discriminator: Cat and Dog both accept a JSON object"
            + DECODE_SUFFIX),
        AmbiguousUnions.messages(api));
  }

  @Test
  @DisplayName("a oneOf with a discriminator is not ambiguous")
  void discriminatedOneOfIsNotAmbiguous() {
    final Schema<Object> union = oneOfSchema(refTo("Cat"), refTo("Dog"));
    union.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator()
        .propertyName("kind"));
    final OpenAPI api = specWith(Map.of(
        "Pet", union,
        "Cat", objectSchema(),
        "Dog", objectSchema()));

    assertTrue(AmbiguousUnions.messages(api).isEmpty());
  }

  @Test
  @DisplayName("variants that accept different JSON types are not ambiguous")
  void distinctJsonTypesAreNotAmbiguous() {
    final OpenAPI api = specWith(Map.of(
        "Id", oneOfSchema(typed("string"), typed("integer")),
        "Other", oneOfSchema(refTo("Thing"), typed("boolean")),
        "Thing", objectSchema()));

    assertTrue(AmbiguousUnions.messages(api).isEmpty());
  }

  @Test
  @DisplayName("an inline object variant is named by its position in the oneOf")
  void inlineVariantsAreNamedByPosition() {
    final OpenAPI api = specWith(Map.of(
        "Blob", oneOfSchema(objectSchema(), objectSchema(), typed("string"))));

    assertEquals(
        List.of("Ambiguous oneOf 'Blob' has no discriminator: inline variant 1 and inline variant 2"
            + " both accept a JSON object" + DECODE_SUFFIX),
        AmbiguousUnions.messages(api));
  }

  @Test
  @DisplayName("the warning pass leaves the declared variant order untouched")
  void ambiguousOneOfKeepsDeclarationOrder() {
    final Schema<Object> union = oneOfSchema(refTo("Dog"), refTo("Cat"));
    final OpenAPI api = specWith(Map.of(
        "Pet", union,
        "Cat", objectSchema(),
        "Dog", objectSchema()));

    assertEquals(1, AmbiguousUnions.messages(api).size());
    assertEquals("#/components/schemas/Dog", union.getOneOf().get(0).get$ref());
    assertEquals("#/components/schemas/Cat", union.getOneOf().get(1).get$ref());
  }

  @Test
  @DisplayName("a oneOf declared as a property of a schema is checked and named by its path")
  void ambiguousOneOfInPropertyIsNamedByPath() {
    final Schema<Object> owner = objectSchema();
    owner.addProperty("pet", oneOfSchema(refTo("Cat"), refTo("Dog")));
    final OpenAPI api = specWith(Map.of(
        "Owner", owner,
        "Cat", objectSchema(),
        "Dog", objectSchema()));

    assertEquals(
        List.of("Ambiguous oneOf 'Owner.pet' has no discriminator: Cat and Dog both accept a JSON"
            + " object" + DECODE_SUFFIX),
        AmbiguousUnions.messages(api));
  }
}

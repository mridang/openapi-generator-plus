package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RequestBodyReachTest {

  private static Schema<?> ref(String name) {
    return new Schema<>().$ref("#/components/schemas/" + name);
  }

  private static OpenAPI document(Schema<?> body) {
    final Operation operation =
        new Operation()
            .requestBody(
                new RequestBody().content(new Content().addMediaType("application/json", new MediaType().schema(body))));
    final OpenAPI api = new OpenAPI();
    api.setPaths(new Paths().addPathItem("/pets", new PathItem().post(operation)));
    api.setComponents(new Components());
    return api;
  }

  @Test
  @DisplayName("no document reaches nothing")
  void noDocument() {
    assertTrue(RequestBodyReach.schemaNames(null).isEmpty());
  }

  @Test
  @DisplayName("a schema only a response holds is not reached, one a body holds through properties and items is")
  void propertiesAndItems() {
    final OpenAPI api = document(ref("Pet"));
    api.getComponents().addSchemas("Pet", new ObjectSchema()
        .addProperty("owner", ref("Owner"))
        .addProperty("tags", new ArraySchema().items(ref("Tag"))));
    api.getComponents().addSchemas("Owner", new ObjectSchema().addProperty("name", new StringSchema()));
    api.getComponents().addSchemas("Tag", new ObjectSchema());
    api.getComponents().addSchemas("Envelope", new ObjectSchema().addProperty("result", ref("Pet")));
    assertEquals(Set.of("Pet", "Owner", "Tag"), RequestBodyReach.schemaNames(api));
  }

  @Test
  @DisplayName("a model that extends a reached model through allOf is reached")
  void childOfReachedModel() {
    final OpenAPI api = document(new ArraySchema().items(ref("Animal")));
    api.getComponents().addSchemas("Animal", new ObjectSchema());
    api.getComponents().addSchemas("Cat", new ObjectSchema().addAllOfItem(ref("Animal")).addProperty("lives", ref("Lives")));
    api.getComponents().addSchemas("Lives", new ObjectSchema());
    api.getComponents().addSchemas("Unrelated", new ObjectSchema());
    assertEquals(Set.of("Animal", "Cat", "Lives"), RequestBodyReach.schemaNames(api));
  }

  @Test
  @DisplayName("a body written as a named request body component is followed")
  void requestBodyComponent() {
    final OpenAPI api = new OpenAPI();
    api.setComponents(new Components());
    api.getComponents().addRequestBodies(
        "PetBody",
        new RequestBody().content(new Content().addMediaType("application/json", new MediaType().schema(ref("Pet")))));
    api.getComponents().addSchemas("Pet", new ObjectSchema());
    api.setPaths(new Paths().addPathItem(
        "/pets",
        new PathItem().post(new Operation().requestBody(new RequestBody().$ref("#/components/requestBodies/PetBody")))));
    assertEquals(Set.of("Pet"), RequestBodyReach.schemaNames(api));
  }

  @Test
  @DisplayName("only the schemas of a JSON body of a PATCH operation are those of a partial update")
  void patchBodies() {
    final OpenAPI api = document(ref("NewPet"));
    api.getComponents().addSchemas("NewPet", new ObjectSchema());
    api.getComponents().addSchemas("PetPatch", new ObjectSchema().addProperty("owner", ref("OwnerPatch")));
    api.getComponents().addSchemas("OwnerPatch", new ObjectSchema());
    api.getComponents().addSchemas("PetForm", new ObjectSchema());
    final Content content = new Content()
        .addMediaType("application/merge-patch+json; charset=utf-8", new MediaType().schema(ref("PetPatch")))
        .addMediaType("application/x-www-form-urlencoded", new MediaType().schema(ref("PetForm")));
    java.util.Objects.requireNonNull(api.getPaths().get("/pets")).patch(new Operation().requestBody(new RequestBody().content(content)));
    assertEquals(Set.of("PetPatch", "OwnerPatch"), RequestBodyReach.patchSchemaNames(api));
    assertEquals(Set.of("NewPet", "PetPatch", "OwnerPatch", "PetForm"), RequestBodyReach.schemaNames(api));
    assertTrue(RequestBodyReach.patchSchemaNames(null).isEmpty());
  }

  /** A part without a discriminator lends its properties: neither it nor another schema built from it is carried. */
  @Test
  void aPartOfAPatchBodyThatIsNoBaseClassIsNotCarried() {
    final OpenAPI api = document(ref("NewPet"));
    api.getComponents().addSchemas("Audit", new ObjectSchema().addProperty("editor", ref("Editor")));
    api.getComponents().addSchemas("Editor", new ObjectSchema());
    api.getComponents().addSchemas("NewPet", new ComposedSchema().addAllOfItem(ref("Audit")));
    api.getComponents().addSchemas("PetPatch", new ComposedSchema().addAllOfItem(ref("Audit")));
    final Content content = new Content().addMediaType("application/json", new MediaType().schema(ref("PetPatch")));
    java.util.Objects.requireNonNull(api.getPaths().get("/pets"))
        .patch(new Operation().requestBody(new RequestBody().content(content)));
    assertEquals(Set.of("PetPatch", "Editor"), RequestBodyReach.patchSchemaNames(api));
  }

  /** A schema that extends a base class of the body holds three states too, as it hands them up. */
  @Test
  void aBaseClassOfAPatchBodyBringsItsSubtypes() {
    final OpenAPI api = document(ref("NewPet"));
    api.getComponents().addSchemas("NewPet", new ObjectSchema());
    api.getComponents().addSchemas("Home",
        new ObjectSchema().discriminator(new Discriminator().propertyName("kind")));
    api.getComponents().addSchemas("Kennel", new ComposedSchema().addAllOfItem(ref("Home")));
    api.getComponents().addSchemas("Aviary", new ComposedSchema().addAllOfItem(ref("Home")));
    final Content content = new Content().addMediaType("application/json", new MediaType().schema(ref("Kennel")));
    java.util.Objects.requireNonNull(api.getPaths().get("/pets"))
        .patch(new Operation().requestBody(new RequestBody().content(content)));
    assertEquals(Set.of("Home", "Kennel", "Aviary"), RequestBodyReach.patchSchemaNames(api));
  }
}

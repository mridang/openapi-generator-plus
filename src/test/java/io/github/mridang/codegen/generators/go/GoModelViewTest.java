package io.github.mridang.codegen.generators.go;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.ProbeGenerator;
import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The blocks each decision of {@link GoModelView} selects, read from the models it renders. */
class GoModelViewTest {

  private static final String SPEC =
      """
                                     openapi: 3.0.3
                                     info: {title: views, version: '1'}
                                     paths:
                                       /cats:
                                         post:
                                           operationId: addCat
                                           requestBody:
                                             content:
                                               application/json:
                                                 schema: {$ref: '#/components/schemas/Cat'}
                                           responses:
                                             '200': {description: ok}
                                     components:
                                       schemas:
                                         Colour:
                                           type: string
                                           description: A colour.
                                           enum: [red, blue]
                                         Size:
                                           type: string
                                           enum: [small, large]
                                         Cat:
                                           type: object
                                           deprecated: true
                                           externalDocs: {url: 'https://cats.example', description: all cats}
                                           required: [name, owner]
                                           properties:
                                             name: {type: string, description: The name., example: Tom}
                                             owner: {type: string, nullable: true}
                                             lives: {type: integer, format: int32, default: 9}
                                             label: {type: string, nullable: true, default: untitled, minLength: 2}
                                             token: {type: string, format: password, readOnly: true}
                                             pin: {type: string, writeOnly: true, deprecated: true}
                                             mood:
                                               type: string
                                               enum: [calm, wild]
                                         Price:
                                           type: object
                                           required: [total]
                                           properties:
                                             fee: {type: number, format: decimal}
                                             total: {type: string, format: decimal}
                                             note: {type: string}
                                         Open:
                                           type: object
                                           properties:
                                             id: {type: string}
                                           additionalProperties: {type: string}
                                         Animal:
                                           description: Any animal.
                                           oneOf:
                                             - $ref: '#/components/schemas/Cat'
                                             - $ref: '#/components/schemas/Open'
                                         Mapped:
                                           oneOf:
                                             - $ref: '#/components/schemas/Cat'
                                             - $ref: '#/components/schemas/Open'
                                           discriminator:
                                             propertyName: kind
                                             mapping:
                                               cat: '#/components/schemas/Cat'
                                               open: '#/components/schemas/Open'
                                         Some:
                                           anyOf:
                                             - $ref: '#/components/schemas/Cat'
                                             - $ref: '#/components/schemas/Open'
                                     """;

  private static final String CLOSED_SPEC =
      """
                                            openapi: 3.1.0
                                            info: {title: closed, version: '1'}
                                            paths:
                                              /a:
                                                post:
                                                  operationId: add
                                                  requestBody:
                                                    content:
                                                      application/json:
                                                        schema: {$ref: '#/components/schemas/Shut'}
                                                  responses:
                                                    '200': {description: ok}
                                            components:
                                              schemas:
                                                Shut:
                                                  type: object
                                                  unevaluatedProperties: false
                                                  properties:
                                                    id: {type: string}
                                                Both:
                                                  type: object
                                                  unevaluatedProperties: false
                                                  properties:
                                                    id: {type: string}
                                                  additionalProperties: {type: string}
                                            """;

  private String render(Path work, String file) throws IOException {
    return render(work, file, SPEC);
  }

  private String render(Path work, String file, String document) throws IOException {
    final Path spec = work.resolve("spec.yaml");
    Files.writeString(spec, document);
    final Path out = work.resolve("out");
    ProbeGenerator.generate(
        "go-plus", Map.of("packageName", "views", "skipFormatter", "true"), out, spec.toString());
    try (Stream<Path> files = Files.walk(out)) {
      final List<Path> found = files.filter(f -> f.getFileName().toString().equals(file)).collect(java.util.stream.Collectors.toList());
      return Files.readString(found.get(0));
    }
  }

  private static DecidedModel decidedOf(final Schema<?> schema) {
    return java.util.Objects.requireNonNull(SharedModelGenerator
        .generate(Map.of("Pet", schema), new BetterGoCodegen().modelDescriptor()).models().get(ModelId.of("Pet")));
  }

  private static GoModelView modelView(Schema<?> schema) {
    return new GoModelView(new org.openapitools.codegen.CodegenModel(), decidedOf(schema),
        new io.github.mridang.codegen.generators.model.DocText(new BetterGoCodegen().modelDescriptor()));
  }

  @Test
  void aPlainModelIsWrittenAsPlainJsonAndClosed() {
    final GoModelView plain = modelView(ModelFixtures.object(Map.of("a", ModelFixtures.plainString())));
    assertThat(plain.plainStringLines()).containsExactly(true);
    assertThat(plain.secretStringLines()).isEmpty();
    assertThat(plain.closedJsonLines()).containsExactly(true);
    assertThat(plain.openFieldLines()).isEmpty();
    assertThat(plain.plainAliasLines()).containsExactly(true);
    assertThat(plain.rewritesFieldLines()).isEmpty();
  }

  @Test
  void aSecretOrADecimalWritesItsFieldsThroughItsOwnForm() {
    final GoModelView secret = modelView(ModelFixtures.object(Map.of("token", ModelFixtures.string("password"))));
    assertThat(secret.secretStringLines()).containsExactly(true);
    assertThat(secret.plainStringLines()).isEmpty();
    final GoModelView decimal = modelView(ModelFixtures.object(Map.of("fee", ModelFixtures.primitive("number", "decimal"))));
    assertThat(decimal.rewritesFieldLines()).containsExactly(true);
    assertThat(decimal.plainAliasLines()).isEmpty();
  }

  @Test
  void aModelWithUndeclaredKeysKeepsThemInAMap() {
    final Schema<?> open = ModelFixtures.object(Map.of("id", ModelFixtures.plainString()));
    open.setAdditionalProperties(ModelFixtures.plainString());
    final GoModelView view = modelView(open);
    assertThat(view.openFieldLines()).containsExactly(true);
    assertThat(view.closedJsonLines()).isEmpty();
  }

  @Test
  void aUnionIsDecodedByOneOfTheTwoRoutes() {
    final GoModelView union = modelView(ModelFixtures.oneOf("kind",
        ModelFixtures.object(Map.of("a", ModelFixtures.plainString())),
        ModelFixtures.object(Map.of("b", ModelFixtures.plainString()))));
    assertThat(union.discriminatedLines()).isEmpty();
    assertThat(union.oneOfTryLines()).containsExactly(true);
  }

  @Test
  void theCommentOfAnUndescribedModelIsTheGeneratedSentenceOfItsKind() {
    final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
    model.classname = "Pet";
    final io.github.mridang.codegen.generators.model.DocText doc =
        new io.github.mridang.codegen.generators.model.DocText(new BetterGoCodegen().modelDescriptor());
    assertThat(new GoModelView(model, decidedOf(ModelFixtures.object(Map.of("a", ModelFixtures.plainString()))), doc).docLine())
        .isEqualTo("Pet is a model class generated from the OpenAPI schema.");
    assertThat(new GoModelView(model, decidedOf(ModelFixtures.enumOf("a")), doc).docLine())
        .isEqualTo("Pet is an enumeration of allowed values.");
    model.description = "A pet.";
    assertThat(new GoModelView(model, decidedOf(ModelFixtures.object(Map.of("a", ModelFixtures.plainString()))), doc).docLine()).isEqualTo("Pet " + doc.comment("A pet."));
  }

  @Test
  void theNoteOfAMemberCannotEndItsBlockComment() {
    final io.github.mridang.codegen.generators.model.DocText doc =
        new io.github.mridang.codegen.generators.model.DocText(new BetterGoCodegen().modelDescriptor());
    assertThat(new GoModelView.Member("Any", "\"*/*\"", null, doc).valueNote())
        .isEqualTo("represents the value \"*\\/*\".");
  }

  @Test
  void anEnumerationPrintsItsDescriptionOrTheGeneratedSentence(@TempDir Path work) throws IOException {
    assertThat(render(work, "colour.go")).contains("// Colour A colour.")
        .doesNotContain("is an enumeration of allowed values");
    assertThat(render(work, "size.go")).contains("// Size is an enumeration of allowed values.")
        .contains("represents the value");
  }

  @Test
  void aStructPrintsItsNotesDocumentationAndInlineEnums(@TempDir Path work) throws IOException {
    assertThat(render(work, "cat.go"))
        .contains("// Deprecated: This schema is deprecated.")
        .contains("// See https://cats.example all cats")
        .contains("/* Name The name. */")
        .contains("// Example: Tom")
        .contains("// Read-only: the server sets this property.")
        .contains("// Write-only: the server never returns this property.")
        .contains("// Deprecated: This property is deprecated.")
        .contains("is the typed enum for Cat.")
        .contains("`json:\"name\"`")
        .contains("`json:\"lives,omitempty\"`")
        .contains("func (o Cat) WithoutOwner() Cat {")
        .doesNotContain("func (o Cat) WithoutName() Cat {")
        .contains("func (o Cat) WithoutLives() Cat {")
        .contains("masked")
        .contains("required field 'name' must not be null in Cat")
        .doesNotContain("required field 'owner' must not be null")
        .contains("required field 'owner' is missing in Cat")
        .contains("var defaultLives int32 = 9")
        .contains("// An undeclared key is skipped.")
        .contains("encodeSecretFields(b");
  }

  @Test
  void anOptionalNullableFieldWithADefaultIsANullableValueWithItsDefaultAndNullKept(@TempDir Path work)
      throws IOException {
    assertThat(render(work, "cat.go"))
        .contains("Label Nullable[string] `json:\"label\"`")
        .contains("Owner *string")
        .contains("if o.Label.IsUnset() {")
        .contains("var defaultLabel string = \"untitled\"")
        .contains("o.Label = NewNullable(defaultLabel)")
        .contains("Label: NewNullable(defaultLabel),")
        .contains("out.Label = NewNullable(defaultLabel)")
        .contains("func (o Cat) WithLabel(value string) Cat {")
        .contains("o.Label = NewNullable(value)")
        .contains("o.Label = Nullable[string]{}")
        .doesNotContain("o.Label == nil")
        .doesNotContain("Label *string");
  }

  @Test
  void aConstrainedNullableFieldWithADefaultIsCheckedThroughItsValue(@TempDir Path work) throws IOException {
    assertThat(render(work, "constraint_validator.go"))
        .contains("checkConstraints(o.Label.Ptr(), joinConstraintPath(path, \"label\"), constraintsCatLabel)");
  }

  @Test
  void anOpenStructKeepsUndeclaredKeys(@TempDir Path work) throws IOException {
    assertThat(render(work, "open.go"))
        .contains("AdditionalProperties map[string]string")
        .contains("// An undeclared key is kept in AdditionalProperties.")
        .contains("additional property '%s' must not be null in Open")
        .doesNotContain("masked");
  }

  @Test
  void aDecimalFieldIsQuotedOnlyWhenItIsAStringAndOptionalKeysAreOmittedWhenUnset(@TempDir Path work)
      throws IOException {
    assertThat(render(work, "price.go"))
        .contains("exactdecimal.Field{Key: \"fee\", Value: o.Fee}")
        .contains("exactdecimal.Field{Key: \"total\", Value: o.Total, Quoted: true}")
        .contains("`json:\"fee,omitempty\"`")
        .contains("`json:\"note,omitempty\"`")
        .contains("`json:\"total\"`");
  }

  @Test
  void aClosedStructRejectsUndeclaredKeysAndOneWithTypedExtrasKeepsThem(@TempDir Path work) throws IOException {
    final String rejected = "// An undeclared key is rejected (unevaluatedProperties:false).";
    final String kept = "// An undeclared key is kept in AdditionalProperties.";
    final String shut = render(work, "shut.go", CLOSED_SPEC);
    assertThat(shut).contains(rejected).doesNotContain(kept).doesNotContain("// An undeclared key is skipped.");
    final String both = render(work, "both.go", CLOSED_SPEC);
    // additionalProperties evaluates every key, so unevaluatedProperties: false forbids none (#600).
    assertThat(both).contains(kept).doesNotContain(rejected);
  }

  @Test
  void aUnionTriesItsVariantsUnlessADiscriminatorSelectsOne(@TempDir Path work) throws IOException {
    assertThat(render(work, "animal.go"))
        .contains("// Animal Any animal.")
        .contains("case Cat, Open:")
        .contains("data does not match any oneOf schemas for Animal");
    assertThat(render(work, "mapped.go"))
        .contains("// Mapped is a union type (oneOf).")
        .contains("readDiscriminator(data, \"Mapped\", \"kind\")")
        .contains("missing discriminator property");
    assertThat(render(work, "some.go"))
        .contains("// Some is a union type (anyOf).")
        .contains("data does not match any anyOf schemas for Some");
  }
}

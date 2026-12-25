package io.github.mridang.codegen.generators.dart;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings({"NullAway", "unchecked"})
class DartModelViewTest {

  private static Map<String, Schema<?>> props(Object... kv) {
    Map<String, Schema<?>> m = new LinkedHashMap<>();
    for (int i = 0; i < kv.length; i += 2) {
      m.put((String) kv[i], (Schema<?>) kv[i + 1]);
    }
    return m;
  }

  private static DecidedModel decide(Map<String, Schema<?>> components, String name) {
    return SharedModelGenerator.generate(components, DartModelDescriptor.DESCRIPTOR).models().get(ModelId.of(name));
  }

  private static DartModelView view(DecidedModel decided, CodegenModel model) {
    model.vendorExtensions.put("decided", decided);
    return new DartModelView(model, new DocText(DartModelDescriptor.DESCRIPTOR),
        text -> "c:" + text, text -> "P:" + text);
  }

  private static Map<String, Object> only(List<Map<String, Object>> rows) {
    assertThat(rows).hasSize(1);
    return rows.get(0);
  }

  private static CodegenModel named(String name) {
    CodegenModel model = new CodegenModel();
    model.classname = name;
    return model;
  }

  @Test
  void anEnumPrintsItsMembersAndOnlyItsOwnDeclaration() {
    DartModelView view = view(decide(props("Status", enumOf("on", "off")), "Status"), named("Status"));
    Map<String, Object> declared = only(view.enumerations());
    assertThat((List<?>) declared.get("members")).hasSize(2);
    assertThat(declared)
        .containsEntry("toStringExpression", "value")
        .containsEntry("docLine", "Status is an enumeration of allowed values.");
    assertThat(view.objects()).isEmpty();
    assertThat(view.tuples()).isEmpty();
    assertThat(view.oneOfs()).isEmpty();
    assertThat(view.anyOfs()).isEmpty();
    assertThat(view.classBody()).containsExactly(true);
  }

  @Test
  void aDescribedModelPrintsItsDescription() {
    CodegenModel model = new CodegenModel();
    model.classname = "Pet";
    model.description = "A pet";
    Map<String, Object> declared = only(view(decide(props("Pet", object(props("name", string(null)))), "Pet"), model).objects());
    assertThat(declared).containsEntry("descriptions", List.of("A pet")).containsEntry("undescribed", List.of())
        .containsEntry("docLine", "A pet");
  }

  @Test
  void anObjectWithFieldsHasAFieldConstructorAndACopy() {
    Map<String, Object> declared = only(view(
        decide(props("Pet", object(props("name", string(null)))), "Pet"), new CodegenModel()).objects());
    assertThat(declared)
        .containsEntry("fieldConstructors", List.of(true))
        .containsEntry("extraConstructors", List.of())
        .containsEntry("emptyConstructors", List.of())
        .containsEntry("constructorInitializer", "")
        .containsEntry("openKeyScopes", List.of())
        .containsEntry("dumpScope", "")
        .containsEntry("copies", List.of(true))
        .containsEntry("decoders", List.of(true))
        .containsEntry("dispatchers", List.of())
        .containsEntry("extras", List.of());
  }

  @Test
  void anObjectWithoutFieldsOrExtrasEndsItsEqualityAtTheTypeTest() {
    Schema<?> closed = io.github.mridang.codegen.generators.helpers.ModelFixtures.allOf(object(props()));
    Map<String, Object> declared = only(view(decide(props("Empty", closed), "Empty"), new CodegenModel()).objects());
    assertThat(declared)
        .containsEntry("emptyConstructors", List.of(true))
        .containsEntry("equalityHead", ";")
        .containsEntry("equalities", List.of())
        .containsEntry("hashes", List.of())
        .containsEntry("dumps", List.of());
  }

  @Test
  void typedAdditionalPropertiesPrintTheirValueType() {
    Schema<?> open = object(props("name", string(null)));
    open.setAdditionalProperties(primitive("integer", "int64"));
    Map<String, Object> declared = only(view(decide(props("Pet", open), "Pet"), new CodegenModel()).objects());
    assertThat(declared.get("extras")).isEqualTo(List.of(Map.of("extraType", "int")));
    assertThat((List<?>) declared.get("typedExtras")).hasSize(1);
    assertThat(declared).containsEntry("untypedExtras", List.of());
    assertThat(declared)
        .containsEntry("constructorInitializer", " : _additionalProperties = additionalProperties")
        .containsEntry("openKeyScopes", List.of(true))
        .containsEntry("dumpScope", " and the additionalProperties map");
    assertThat((List<?>) declared.get("equalities")).hasSize(2).last().isEqualTo(Map.of("terminator", ";",
        "term", "const DeepCollectionEquality().equals(additionalProperties, other.additionalProperties)"));
    assertThat(declared).containsEntry("equalityHead", " &&");
    final List<?> hashes = (List<?>) declared.get("hashes");
    assertThat(hashes).hasSize(2);
    assertThat(((Map<?, ?>) hashes.get(0)).get("separator")).isEqualTo(", ");
    assertThat(hashes.get(1)).isEqualTo(Map.of(
        "term", "const DeepCollectionEquality().hash(additionalProperties)", "separator", ""));
    assertThat(declared.get("dumps")).isEqualTo(List.of(
        Map.of("term", "name: $name", "separator", ", "),
        Map.of("term", "additionalProperties: $additionalProperties", "separator", "")));
  }

  @Test
  void freeAdditionalPropertiesAreDynamic() {
    Schema<?> open = object(props("name", string(null)));
    open.setAdditionalProperties(new Schema<>());
    Map<String, Object> declared = only(view(decide(props("Pet", open), "Pet"), new CodegenModel()).objects());
    assertThat(declared.get("extras")).isEqualTo(List.of(Map.of("extraType", "dynamic")));
    assertThat(declared).containsEntry("untypedExtras", List.of(true)).containsEntry("extraValue", "wireValue(entry.value)");
  }

  @Test
  void eachFieldIsSortedIntoItsReadItsWriteAndItsParameter() {
    DecidedModel pet = decide(props("Pet", object(props(
        "name", string(null),
        "age", nullable(primitive("integer", "int64")),
        "kind", withDefault(string(null), "cat"),
        "note", string(null)), "name", "age", "kind")), "Pet");
    List<Map<String, Object>> fields = (List<Map<String, Object>>) only(view(pet, new CodegenModel()).objects()).get("modelFields");
    assertThat(fields.get(0))
        .containsEntry("valueChecks", List.of(true))
        .containsEntry("presenceChecks", List.of())
        .containsEntry("requiredReads", List.of(true))
        .containsEntry("requiredParameters", List.of(true))
        .containsEntry("receiver", "this");
    assertThat(fields.get(1))
        .containsEntry("presenceChecks", List.of(true))
        .containsEntry("valueChecks", List.of())
        .containsEntry("optionalReads", List.of(true));
    assertThat((List<?>) fields.get(2).get("fillsDefault")).hasSize(1);
    assertThat(fields.get(3))
        .containsEntry("optionalParameters", List.of(true))
        .containsEntry("optionalReads", List.of(true))
        .containsEntry("looseWrites", List.of(true));
  }

  @Test
  void aSeparatedListPutsACommaAfterEveryTermButTheLast() {
    assertThat(DartModelView.separated(List.of("a", "b"))).isEqualTo(List.of(
        Map.of("term", "a", "separator", ", "), Map.of("term", "b", "separator", "")));
  }

  @Test
  void aDeclarationIsAbstractOnlyWhenItIsAnAllOfBase() {
    assertThat(DartModelView.abstractPrefix(false)).isEmpty();
    assertThat(DartModelView.abstractPrefix(true)).isEqualTo("abstract ");
    assertThat(DartModelView.extendsClause(null)).isEmpty();
    assertThat(DartModelView.extendsClause("Vehicle")).isEqualTo(" extends Vehicle");
  }

  @Test
  void anOptionalFieldWithADefaultIsReadWithIt() {
    DecidedModel pet = decide(props("Pet", object(props("kind", withDefault(string(null), "cat")))), "Pet");
    Map<String, Object> field = DartModelView.field(pet.fields().get(0));
    assertThat((List<?>) field.get("defaultedReads")).hasSize(1);
    assertThat(field).containsEntry("optionalReads", List.of());
  }

  @Test
  void bytesAreComparedByContent() {
    DecidedModel pet = decide(props("Pet", object(props("photo", string("byte"), "name", string(null)))), "Pet");
    assertThat(DartModelView.equalityTerm(pet.fields().get(0)))
        .isEqualTo("const DeepCollectionEquality().equals(photo, other.photo)");
    assertThat(DartModelView.hashTerm(pet.fields().get(0))).isEqualTo("const DeepCollectionEquality().hash(photo)");
    assertThat(DartModelView.equalityTerm(pet.fields().get(1))).isEqualTo("name == other.name");
    assertThat(DartModelView.hashTerm(pet.fields().get(1))).isEqualTo("name");
  }

  @Test
  void aFieldNamedLikeTheParameterOfTheEqualityOperatorIsReadThroughThis() {
    DecidedModel pet = decide(props("Pet", object(props("other", string(null), "name", string(null)))), "Pet");
    assertThat(DartModelView.equalityTerm(pet.fields().get(0))).isEqualTo("this.other == other.other");
    assertThat(DartModelView.equalityTerm(pet.fields().get(1))).isEqualTo("name == other.name");
  }

  @Test
  void aPasswordIsPrintedThroughItsSecretTypeSoAnUnsetOneShowsNull() {
    DecidedModel user = decide(props("User", object(props("secret", string("password"), "name", string(null)))), "User");
    assertThat(DartModelView.dumpTerm(user.fields().get(0))).isEqualTo("secret: $secret");
    assertThat(DartModelView.dumpTerm(user.fields().get(1))).isEqualTo("name: $name");
  }

  @Test
  void aPropertyPrintsItsDocumentationAndExamples() {
    DecidedModel pet = decide(props("Pet", object(props("name", string(null)))), "Pet");
    CodegenModel model = new CodegenModel();
    CodegenProperty property = new CodegenProperty();
    property.description = "The name";
    property.example = "Rex";
    property.vendorExtensions.put("decided", pet.fields().get(0));
    property.vendorExtensions.put("pluralExamples", List.of(Map.of("summary", "Short", "description", "A short one", "value", "Bo")));
    model.vars.add(property);
    model.vars.add(new CodegenProperty());
    List<Map<String, Object>> variables = (List<Map<String, Object>>) only(view(pet, model).objects()).get("variables");
    assertThat(variables.get(0))
        .containsEntry("descriptions", List.of("The name"))
        .containsEntry("examples", List.of("Rex"))
        .containsEntry("namedExamples", List.of(Map.of("summary", "Short", "prose", "A short one", "value", "Bo")));
    assertThat((List<?>) variables.get(0).get("declarations")).hasSize(1);
    assertThat(variables.get(1)).containsEntry("declarations", List.of()).containsEntry("descriptions", List.of());
  }

  @Test
  void aNestedEnumIsDeclaredWithTheClass() {
    DecidedModel pet = decide(props("Pet", object(props("mode", enumOf("low", "high")))), "Pet");
    List<?> nested = (List<?>) only(view(pet, new CodegenModel()).objects()).get("nestedEnums");
    assertThat(nested).hasSize(1);
  }

  @Test
  void externalDocumentationIsLinked() {
    CodegenModel model = new CodegenModel();
    model.externalDocumentation = new io.swagger.v3.oas.models.ExternalDocumentation().url("https://docs").description("Read me");
    Map<String, Object> declared = only(view(decide(props("Pet", object(props("name", string(null)))), "Pet"), model).objects());
    assertThat(declared).containsEntry("externalLinks", List.of(Map.of("url", "https://docs", "text", "Read me")));
  }

  @Test
  void aOneOfOfModelsChecksTheTypeOfTheHeldValue() {
    Map<String, Schema<?>> c = props(
        "Cat", object(props("meow", string(null)), "meow"),
        "Dog", object(props("bark", string(null)), "bark"),
        "Animal", oneOf(null, ref("Cat"), ref("Dog")));
    DartModelView view = view(decide(c, "Animal"), new CodegenModel());
    Map<String, Object> union = only(view.oneOfs());
    List<Map<String, Object>> variants = (List<Map<String, Object>>) union.get("variants");
    assertThat(variants).hasSize(2);
    assertThat((List<?>) variants.get(0).get("keyed")).hasSize(1);
    assertThat((List<?>) variants.get(0).get("guarded")).hasSize(1);
    assertThat(variants.get(0)).containsEntry("unkeyed", List.of()).containsEntry("merged", List.of());
    assertThat(variants.get(0).get("accessors"))
        .isEqualTo(List.of(Map.of("constructorName", "c:Cat", "accessorName", "P:Cat")));
    assertThat((List<?>) union.get("typeChecks")).hasSize(1);
    assertThat(union).containsEntry("triedDecoders", List.of(true)).containsEntry("mappedDecoders", List.of());
    assertThat(view.valueOneOfs()).isEmpty();
  }

  @Test
  void aOneOfOfValuesIsAValueUnion() {
    DartModelView view = view(
        decide(props("Ids", oneOf(null, array(string(null)), string("byte"))), "Ids"), new CodegenModel());
    Map<String, Object> union = only(view.valueOneOfs());
    List<Map<String, Object>> variants = (List<Map<String, Object>>) union.get("variants");
    assertThat(variants.get(0)).containsEntry("accessors", List.of());
    assertThat((List<?>) variants.get(0).get("unkeyed")).hasSize(1);
    assertThat((List<?>) variants.get(0).get("decoded")).hasSize(1);
    assertThat(view.oneOfs()).isEmpty();
  }

  @Test
  void aUnionMatchesWhenEveryVariantCanBeTested() {
    Map<String, Schema<?>> c = props(
        "Cat", object(props("meow", string(null)), "meow"),
        "Animal", oneOf(null, ref("Cat"), string(null)),
        "Many", oneOf(null, ref("Cat"), array(string(null))));
    assertThat(view(decide(c, "Animal"), new CodegenModel()).matches()).isEqualTo(List.of(Map.of("matchCases", List.of(
        Map.of("name", "P:Cat", "typeText", "Cat"), Map.of("name", "P:String", "typeText", "String")))));
    assertThat(view(decide(c, "Many"), new CodegenModel()).matches()).isEmpty();
    assertThat(view(decide(c, "Cat"), new CodegenModel()).matches()).isEmpty();
  }

  @Test
  void aFreeFormVariantMatchesOnlyAsTheLastOne() {
    Map<String, Schema<?>> c = props(
        "Cat", object(props("meow", string(null)), "meow"),
        "OpenLast", oneOf(null, ref("Cat"), object(props())),
        "OpenFirst", oneOf(null, object(props()), ref("Cat")));
    assertThat(view(decide(c, "OpenLast"), new CodegenModel()).matches()).isEqualTo(List.of(Map.of("matchCases", List.of(
        Map.of("name", "P:Cat", "typeText", "Cat"), Map.of("name", "P:Object", "typeText", "Object")))));
    assertThat(view(decide(c, "OpenFirst"), new CodegenModel()).matches()).isEmpty();
  }

  @Test
  void anAnyOfIsDeclaredAsOne() {
    Schema<Object> any = new Schema<>();
    any.setAnyOf(List.of(ref("Cat"), ref("Dog")));
    Map<String, Schema<?>> c = props(
        "Cat", object(props("meow", string(null)), "meow"),
        "Dog", object(props("bark", string(null)), "bark"),
        "Animal", any);
    DartModelView view = view(decide(c, "Animal"), new CodegenModel());
    assertThat(view.anyOfs()).hasSize(1);
    assertThat(view.oneOfs()).isEmpty();
    assertThat(view.valueAnyOfs()).isEmpty();
  }

  @Test
  void aDiscriminatedOneOfDecodesByItsMapping() {
    Map<String, Schema<?>> c = props(
        "Cat", object(props("kind", string(null)), "kind"),
        "Dog", object(props("kind", string(null)), "kind"),
        "Animal", oneOf("kind", ref("Cat"), ref("Dog")));
    DecidedModel decided = decide(c, "Animal");
    DartModelView view = view(decided, new CodegenModel());
    Map<String, Object> union = only(decided.valueUnion() ? view.valueOneOfs() : view.oneOfs());
    if (decided.mapsDiscriminator()) {
      Map<String, Object> decoder = only((List<Map<String, Object>>) union.get("mappedDecoders"));
      assertThat(decoder)
          .containsEntry("discriminatorLiteral", "kind")
          .containsEntry("requiredDiscriminators", List.of(true))
          .containsEntry("fallbacks", List.of());
      assertThat(union).containsEntry("triedDecoders", List.of());
    } else {
      assertThat(union).containsEntry("mappedDecoders", List.of());
    }
  }

  @Test
  void anAnyOfOfValuesIsAValueUnion() {
    Schema<Object> any = new Schema<>();
    any.setAnyOf(List.of(array(string(null)), string("byte")));
    DartModelView view = view(decide(props("Ids", any), "Ids"), new CodegenModel());
    assertThat(view.valueAnyOfs()).hasSize(1);
    assertThat(view.anyOfs()).isEmpty();
  }

  @Test
  void aClosedObjectRejectsUnknownKeysOnlyWhenItIsDecidedClosed() {
    Schema<?> closed = object(props("name", string(null)));
    closed.addExtension("unevaluatedProperties", false);
    DecidedModel decided = decide(props("Pet", closed), "Pet");
    assertThat((List<?>) only(view(decided, new CodegenModel()).objects()).get("closings"))
        .hasSize(decided.closed() && !decided.extended() ? 1 : 0);
  }

  @Test
  void aTupleIsARecordWithACodecPerItem() {
    Schema<?> pair = object(props("item0", string(null), "item1", primitive("integer", "int64")), "item0", "item1");
    pair.addExtension("x-generator-tuple", true);
    DartModelView view = view(decide(props("Pair", pair), "Pair"), new CodegenModel());
    Map<String, Object> tuple = only(view.tuples());
    assertThat(tuple).containsEntry("arity", 2).containsEntry("singleComma", "");
    assertThat(tuple.get("tupleFields")).isEqualTo(List.of(
        Map.of("typeText", "String", "separator", ", "), Map.of("typeText", "int", "separator", "")));
    assertThat((List<?>) tuple.get("codedFields")).hasSize(2);
    assertThat(view.classBody()).isEmpty();
  }

  @Test
  void aDiscriminatedBaseDispatchesToItsSubtypes() {
    Schema<?> base = object(props("kind", string(null)), "kind");
    io.swagger.v3.oas.models.media.Discriminator discriminator = new io.swagger.v3.oas.models.media.Discriminator();
    discriminator.setPropertyName("kind");
    discriminator.mapping("cat", "#/components/schemas/Cat");
    base.setDiscriminator(discriminator);
    Map<String, Schema<?>> c = props(
        "Animal", base,
        "Cat", io.github.mridang.codegen.generators.helpers.ModelFixtures.allOf(
            ref("Animal"), object(props("lives", primitive("integer", "int64")))));
    DecidedModel animal = decide(c, "Animal");
    assertThat(animal.extended()).isTrue();
    CodegenModel named = new CodegenModel();
    named.classname = "Animal";
    Map<String, Object> declared = only(view(animal, named).objects());
    assertThat(declared)
        .containsEntry("abstractPrefix", "abstract ")
        .containsEntry("extendsClause", "")
        .containsEntry("toJsonOverrides", List.of())
        .containsEntry("decoders", List.of())
        .containsEntry("copies", List.of())
        .containsEntry("closings", List.of());
    Map<String, Object> dispatcher = only((List<Map<String, Object>>) declared.get("dispatchers"));
    assertThat(dispatcher)
        .containsEntry("discriminatorLiteral", "kind")
        .containsEntry("requiredDiscriminators", List.of(true))
        .containsEntry("fallbacks", List.of());
    assertThat((List<?>) dispatcher.get("mappings")).isNotEmpty();
  }

  @Test
  void aSubtypeNamesItsParentAndOverridesIt() {
    Schema<?> base = object(props("kind", string(null)), "kind");
    base.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator().propertyName("kind"));
    Map<String, Schema<?>> c = props(
        "Animal", base,
        "Cat", io.github.mridang.codegen.generators.helpers.ModelFixtures.allOf(
            ref("Animal"), object(props("lives", primitive("integer", "int64")))));
    CodegenModel named = new CodegenModel();
    named.classname = "Cat";
    Map<String, Object> declared = only(view(decide(c, "Cat"), named).objects());
    assertThat(declared)
        .containsEntry("abstractPrefix", "")
        .containsEntry("extendsClause", " extends Animal")
        .containsEntry("toJsonOverrides", List.of(true))
        .containsEntry("decoders", List.of(true));
  }

  @Test
  void aTupleOfOneItemIsMarkedSingle() {
    Schema<?> single = object(props("item0", string(null)), "item0");
    single.addExtension("x-generator-tuple", true);
    Map<String, Object> tuple = only(view(decide(props("One", single), "One"), new CodegenModel()).tuples());
    assertThat(tuple).containsEntry("arity", 1).containsEntry("singleComma", ",");
  }

  @Test
  void aNumberEnumWritesItsValueAsANumber() {
    Schema<Object> levels = new Schema<>();
    levels.setType("integer");
    levels.setEnum(List.<Object>of(1, 2));
    DartModelView view = view(decide(props("Level", levels), "Level"), new CodegenModel());
    assertThat(only(view.enumerations())).containsEntry("toStringExpression", "value.toString()");
  }

  @Test
  void anAnyOfOfModelsGuardsEachKeyedVariant() {
    Schema<Object> any = new Schema<>();
    any.setAnyOf(List.of(ref("Cat"), ref("Dog")));
    Map<String, Schema<?>> c = props(
        "Cat", object(props("meow", string(null)), "meow"),
        "Dog", object(props("bark", string(null)), "bark"),
        "Animal", any);
    Map<String, Object> union = only(view(decide(c, "Animal"), new CodegenModel()).anyOfs());
    List<Map<String, Object>> variants = (List<Map<String, Object>>) union.get("variants");
    assertThat(variants).hasSize(2);
    for (Map<String, Object> variant : variants) {
      assertThat((List<?>) variant.get("guarded")).hasSize(1);
      assertThat(variant).containsEntry("merged", List.of()).containsEntry("freeForms", List.of());
    }
    assertThat(union).containsEntry("mappedDecoders", List.of()).containsEntry("triedDecoders", List.of(true));
  }

  @Test
  void aValueVariantOfAnAnyOfIsMergedUnguarded() {
    Schema<Object> any = new Schema<>();
    any.setAnyOf(List.of(array(string(null)), string("byte")));
    Map<String, Object> union = only(view(decide(props("Ids", any), "Ids"), new CodegenModel()).valueAnyOfs());
    for (Map<String, Object> variant : (List<Map<String, Object>>) union.get("variants")) {
      assertThat((List<?>) variant.get("merged")).hasSize(1);
      assertThat(variant).containsEntry("guarded", List.of()).containsEntry("keyed", List.of());
    }
  }
}

package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.dart.DartModelDescriptor;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;

class ConstraintChecksTest {

  @Test
  @DisplayName("an integral bound of an integer property is kept as an integer, exact above 2^53")
  void integerBoundStaysInteger() {
    final CodegenProperty prop = new CodegenProperty();
    prop.isLong = true;
    final IntegerSchema schema = new IntegerSchema();
    schema.setMaximum(new BigDecimal("18014398509481983"));
    final List<Map<String, Object>> checks = ConstraintChecks.checksFor(prop, schema);
    assertEquals("18014398509481983", checks.get(0).get("integerLimit"));
  }

  @Test
  @DisplayName("an integer bound a double cannot hold exactly is flagged, a smaller one is not")
  void integerBoundBeyondExactDoubleIsFlagged() {
    final CodegenProperty prop = new CodegenProperty();
    prop.isLong = true;
    final IntegerSchema beyond = new IntegerSchema();
    beyond.setMaximum(new BigDecimal("18014398509481983"));
    final IntegerSchema small = new IntegerSchema();
    small.setMaximum(new BigDecimal("10"));
    assertEquals(true, ConstraintChecks.checksFor(prop, beyond).get(0).get("limitBeyondDouble"));
    assertEquals(false, ConstraintChecks.checksFor(prop, small).get(0).get("limitBeyondDouble"));
  }

  @Test
  @DisplayName("a fractional bound or a number property has no integer limit")
  void fractionalOrNumberBoundHasNoIntegerLimit() {
    final CodegenProperty integer = new CodegenProperty();
    integer.isInteger = true;
    final IntegerSchema fractional = new IntegerSchema();
    fractional.setMaximum(new BigDecimal("2.5"));
    assertEquals(null, ConstraintChecks.checksFor(integer, fractional).get(0).get("integerLimit"));
    final CodegenProperty number = new CodegenProperty();
    number.isNumber = true;
    final NumberSchema whole = new NumberSchema();
    whole.setMaximum(new BigDecimal("10"));
    assertEquals(null, ConstraintChecks.checksFor(number, whole).get(0).get("integerLimit"));
  }

  @Test
  @DisplayName("a discriminated base is a union, not a plain struct, so it gets no validator of its own")
  void discriminatedBaseIsNotAPlainStruct() {
    final StringSchema kind = new StringSchema();
    kind.setMaxLength(3);
    final ObjectSchema base = new ObjectSchema();
    base.addProperty("kind", kind);
    final CodegenProperty prop = new CodegenProperty();
    prop.baseName = "kind";
    prop.isString = true;
    prop.maxLength = 3;
    final CodegenModel model = new CodegenModel();
    model.classname = "LiveServerEvent";
    model.schemaName = "LiveServerEvent";
    model.discriminator = new org.openapitools.codegen.CodegenDiscriminator();
    model.allVars = List.of(prop);
    model.vars = List.of(prop);
    final ModelMap modelMap = new ModelMap();
    modelMap.setModel(model);
    final ModelsMap modelsMap = new ModelsMap();
    modelsMap.setModels(List.of(modelMap));

    ConstraintChecks.mark(
        Map.of("LiveServerEvent", modelsMap),
        new OpenAPI().components(new Components().addSchemas("LiveServerEvent", base)));

    assertEquals(null, model.vendorExtensions.get("constraintProps"));
  }

  @Test
  @DisplayName("a model no request body carries gets no validator, one it carries does")
  void onlyModelsARequestBodyCarriesAreValidated() {
    final StringSchema code = new StringSchema();
    code.setMaxLength(3);
    final ObjectSchema schema = new ObjectSchema();
    schema.addProperty("code", code);
    final Map<String, ModelsMap> models = new java.util.LinkedHashMap<>();
    for (final String name : List.of("Sent", "Received")) {
      final CodegenProperty prop = new CodegenProperty();
      prop.baseName = "code";
      prop.name = "code";
      prop.isString = true;
      prop.maxLength = 3;
      final CodegenModel model = new CodegenModel();
      model.classname = name;
      model.schemaName = name;
      model.allVars = List.of(prop);
      model.vars = List.of(prop);
      final ModelMap modelMap = new ModelMap();
      modelMap.setModel(model);
      final ModelsMap modelsMap = new ModelsMap();
      modelsMap.setModels(List.of(modelMap));
      models.put(name, modelsMap);
    }
    final Components components = new Components();
    components.addSchemas("Sent", schema);
    components.addSchemas("Received", schema);

    final List<CodegenModel> validated =
        ConstraintChecks.mark(models, new OpenAPI().components(components), java.util.Set.of("Sent"));

    assertEquals(List.of("Sent"), validated.stream().map(m -> m.classname).collect(Collectors.toList()));
  }

  @Test
  @DisplayName("a schema that wraps one anyOf in an allOf is a union, so it gets no validator of its own")
  void wrappedUnionIsNotAPlainStruct() {
    final StringSchema code = new StringSchema();
    code.setMaxLength(3);
    final ObjectSchema member = new ObjectSchema();
    member.addProperty("code", code);
    final ComposedSchema either = new ComposedSchema();
    either.addProperty("code", code);
    either.addAnyOfItem(new Schema<>().$ref("#/components/schemas/Member"));
    either.addAnyOfItem(new Schema<>().$ref("#/components/schemas/Other"));
    final ComposedSchema wrapper = new ComposedSchema();
    wrapper.addAllOfItem(new Schema<>().$ref("#/components/schemas/Either"));
    final Map<String, Schema<?>> schemas =
        Map.of("Member", member, "Other", new ObjectSchema(), "Either", either, "Wrapper", wrapper);
    final CodegenProperty prop = new CodegenProperty();
    prop.baseName = "code";
    prop.isString = true;
    prop.maxLength = 3;
    final CodegenModel model = new CodegenModel();
    model.classname = "Wrapper";
    model.schemaName = "Wrapper";
    model.allVars = List.of(prop);
    model.vars = List.of(prop);
    model.vendorExtensions.put(
        "decided",
        SharedModelGenerator.generate(schemas, DartModelDescriptor.DESCRIPTOR).models().entrySet().stream()
            .filter(e -> e.getKey().toString().contains("Wrapper"))
            .findFirst()
            .orElseThrow()
            .getValue());
    final ModelMap modelMap = new ModelMap();
    modelMap.setModel(model);
    final ModelsMap modelsMap = new ModelsMap();
    modelsMap.setModels(List.of(modelMap));

    final Components components = new Components();
    schemas.forEach(components::addSchemas);
    ConstraintChecks.mark(Map.of("Wrapper", modelsMap), new OpenAPI().components(components));

    assertEquals(null, model.vendorExtensions.get("constraintProps"));
  }

  @Test
  @DisplayName("a property whose generated type is a union is not read as a list of models")
  void aUnionTypedPropertyHasNoItemCheck() {
    final StringSchema code = new StringSchema();
    code.setMaxLength(3);
    final ObjectSchema item = new ObjectSchema();
    item.addProperty("code", code);
    final ArraySchema list = new ArraySchema();
    list.setItems(new Schema<>().$ref("#/components/schemas/Item"));
    final ComposedSchema union = new ComposedSchema();
    union.addAnyOfItem(new StringSchema());
    union.addAnyOfItem(list);
    final ObjectSchema holder = new ObjectSchema();
    holder.addProperty("result", new Schema<>().$ref("#/components/schemas/Union"));
    final Map<String, Schema<?>> schemas = Map.of("Item", item, "Union", union, "Holder", holder);

    final CodegenProperty codeProp = new CodegenProperty();
    codeProp.baseName = "code";
    codeProp.isString = true;
    codeProp.maxLength = 3;
    final CodegenModel itemModel = new CodegenModel();
    itemModel.classname = "Item";
    itemModel.schemaName = "Item";
    itemModel.allVars = List.of(codeProp);
    itemModel.vars = List.of(codeProp);

    final CodegenProperty items = new CodegenProperty();
    items.isModel = true;
    items.complexType = "Item";
    final CodegenProperty result = new CodegenProperty();
    result.baseName = "result";
    result.isArray = true;
    result.items = items;
    result.vendorExtensions.put(
        "decided",
        SharedModelGenerator.generate(schemas, DartModelDescriptor.DESCRIPTOR).models().entrySet().stream()
            .filter(e -> e.getKey().toString().equals("Holder"))
            .findFirst()
            .orElseThrow()
            .getValue()
            .fields()
            .get(0));
    final CodegenModel holderModel = new CodegenModel();
    holderModel.classname = "Holder";
    holderModel.schemaName = "Holder";
    holderModel.allVars = List.of(result);
    holderModel.vars = List.of(result);

    final ModelMap itemMap = new ModelMap();
    itemMap.setModel(itemModel);
    final ModelMap holderMap = new ModelMap();
    holderMap.setModel(holderModel);
    final ModelsMap itemsMap = new ModelsMap();
    itemsMap.setModels(List.of(itemMap));
    final ModelsMap holderModels = new ModelsMap();
    holderModels.setModels(List.of(holderMap));
    final Components components = new Components();
    schemas.forEach(components::addSchemas);

    ConstraintChecks.mark(
        Map.of("Item", itemsMap, "Holder", holderModels), new OpenAPI().components(components));

    assertEquals(null, holderModel.vendorExtensions.get("constraintProps"));
    assertEquals(true, itemModel.vendorExtensions.get("hasConstraintValidation"));
  }

  @Test
  @DisplayName("a property whose generated type is a union is not read as a model")
  void aUnionTypedPropertyHasNoNestedCheck() {
    final StringSchema code = new StringSchema();
    code.setMaxLength(3);
    final ObjectSchema item = new ObjectSchema();
    item.addProperty("code", code);
    final ArraySchema list = new ArraySchema();
    list.setItems(new Schema<>().$ref("#/components/schemas/Item"));
    final ComposedSchema union = new ComposedSchema();
    union.addAnyOfItem(new StringSchema());
    union.addAnyOfItem(new Schema<>().$ref("#/components/schemas/Item"));
    final ObjectSchema holder = new ObjectSchema();
    holder.addProperty("result", new Schema<>().$ref("#/components/schemas/Union"));
    final Map<String, Schema<?>> schemas = Map.of("Item", item, "Union", union, "Holder", holder);

    final CodegenProperty codeProp = new CodegenProperty();
    codeProp.baseName = "code";
    codeProp.isString = true;
    codeProp.maxLength = 3;
    final CodegenModel itemModel = new CodegenModel();
    itemModel.classname = "Item";
    itemModel.schemaName = "Item";
    itemModel.allVars = List.of(codeProp);
    itemModel.vars = List.of(codeProp);

    final CodegenProperty items = new CodegenProperty();
    items.isModel = true;
    items.complexType = "Item";
    final CodegenProperty result = new CodegenProperty();
    result.baseName = "result";
    result.isModel = true;
    result.complexType = "Item";
    result.vendorExtensions.put(
        "decided",
        SharedModelGenerator.generate(schemas, DartModelDescriptor.DESCRIPTOR).models().entrySet().stream()
            .filter(e -> e.getKey().toString().equals("Holder"))
            .findFirst()
            .orElseThrow()
            .getValue()
            .fields()
            .get(0));
    final CodegenModel holderModel = new CodegenModel();
    holderModel.classname = "Holder";
    holderModel.schemaName = "Holder";
    holderModel.allVars = List.of(result);
    holderModel.vars = List.of(result);

    final ModelMap itemMap = new ModelMap();
    itemMap.setModel(itemModel);
    final ModelMap holderMap = new ModelMap();
    holderMap.setModel(holderModel);
    final ModelsMap itemsMap = new ModelsMap();
    itemsMap.setModels(List.of(itemMap));
    final ModelsMap holderModels = new ModelsMap();
    holderModels.setModels(List.of(holderMap));
    final Components components = new Components();
    schemas.forEach(components::addSchemas);

    ConstraintChecks.mark(
        Map.of("Item", itemsMap, "Holder", holderModels), new OpenAPI().components(components));

    assertEquals(null, holderModel.vendorExtensions.get("constraintProps"));
    assertEquals(true, itemModel.vendorExtensions.get("hasConstraintValidation"));
  }

  @Test
  @DisplayName("a subtype comes before its parent and unrelated models keep their order")
  void subtypesComeBeforeTheirParents() {
    final CodegenModel parent = new CodegenModel();
    final CodegenModel other = new CodegenModel();
    final CodegenModel child = new CodegenModel();
    child.parentModel = parent;
    assertEquals(
        List.of(child, parent, other), ConstraintChecks.bySubtypeFirst(List.of(parent, other, child)));
  }

  @Test
  @DisplayName("a validator entry says whether its property admits null, is strict or is a decimal")
  void entriesCarryTheDecidedFacts() {
    final ObjectSchema holder = new ObjectSchema();
    holder.addProperty("amount", new NumberSchema().format("decimal").minimum(BigDecimal.ONE));
    holder.setRequired(List.of("amount"));
    final CodegenProperty amount = new CodegenProperty();
    amount.isNumber = true;
    amount.baseName = "amount";
    amount.vendorExtensions.put(
        "decided",
        SharedModelGenerator.generate(Map.of("Holder", holder), DartModelDescriptor.DESCRIPTOR)
            .models().values().iterator().next().fields().get(0));
    final CodegenModel model = new CodegenModel();
    model.classname = "Holder";
    model.schemaName = "Holder";
    model.allVars = List.of(amount);
    model.vars = List.of(amount);
    final ModelMap modelMap = new ModelMap();
    modelMap.setModel(model);
    final ModelsMap modelsMap = new ModelsMap();
    modelsMap.setModels(List.of(modelMap));

    ConstraintChecks.mark(
        Map.of("Holder", modelsMap),
        new OpenAPI().components(new Components().addSchemas("Holder", holder)));

    final Map<?, ?> entry =
        (Map<?, ?>) ((List<?>) Objects.requireNonNull(model.vendorExtensions.get("constraintProps")))
            .get(0);
    assertEquals(true, entry.get("strict"));
    assertEquals(false, entry.get("admitsNull"));
    assertEquals(true, entry.get("decimalNumber"));
  }

  private static List<String> messages(List<Map<String, Object>> checks) {
    return checks.stream().map(c -> String.valueOf(c.get("message"))).collect(Collectors.toList());
  }

  @Test
  @DisplayName("a plain string gets its length and pattern rules in a fixed order")
  void stringKeywords() {
    final CodegenProperty prop = new CodegenProperty();
    prop.isString = true;
    final StringSchema schema = new StringSchema();
    schema.setPattern("^[a-z]+$");
    schema.setMaxLength(5);
    schema.setMinLength(2);
    final List<Map<String, Object>> checks = ConstraintChecks.checksFor(prop, schema);
    assertEquals(
        List.of(
            "must be at least 2 characters long",
            "must be at most 5 characters long",
            "must match the pattern ^[a-z]+$"),
        messages(checks));
    assertEquals("^[a-z]+$", checks.get(2).get("pattern"));
    assertEquals(true, checks.get(0).get("isMinLength"));
  }

  @Test
  @DisplayName("the OAS 3.1 numeric exclusive bounds and the 3.0 boolean ones read the same")
  void numericBounds() {
    final CodegenProperty prop = new CodegenProperty();
    prop.isNumber = true;
    final NumberSchema v31 = new NumberSchema();
    v31.setExclusiveMinimumValue(BigDecimal.ZERO);
    v31.setExclusiveMaximumValue(new BigDecimal("1.50"));
    v31.setMultipleOf(new BigDecimal("0.5"));
    assertEquals(
        List.of("must be greater than 0", "must be less than 1.5", "must be a multiple of 0.5"),
        messages(ConstraintChecks.checksFor(prop, v31)));
    final NumberSchema v30 = new NumberSchema();
    v30.setMinimum(BigDecimal.ZERO);
    v30.setExclusiveMinimum(true);
    v30.setMaximum(BigDecimal.TEN);
    assertEquals(
        List.of("must be greater than 0", "must be less than or equal to 10"),
        messages(ConstraintChecks.checksFor(prop, v30)));
  }

  @Test
  @DisplayName("an integer limit carries a double literal for languages that compare as doubles")
  void integerLimitLiteral() {
    final CodegenProperty prop = new CodegenProperty();
    prop.isInteger = true;
    final IntegerSchema schema = new IntegerSchema();
    schema.setMinimum(BigDecimal.ONE);
    final Map<String, Object> check = ConstraintChecks.checksFor(prop, schema).get(0);
    assertEquals("1", check.get("limit"));
    assertEquals("1.0", check.get("limitDouble"));
    assertEquals(true, check.get("limitIsInteger"));
  }

  @Test
  @DisplayName("a keyword is checked only on the kind of value it applies to")
  void keywordsFollowTheValueKind() {
    final CodegenProperty uuid = new CodegenProperty();
    uuid.isString = true;
    uuid.isUuid = true;
    final StringSchema schema = new StringSchema();
    schema.setMinLength(1);
    assertTrue(ConstraintChecks.checksFor(uuid, schema).isEmpty());
    final CodegenProperty list = new CodegenProperty();
    list.isArray = true;
    list.isContainer = true;
    final ArraySchema array = new ArraySchema();
    array.setMinItems(1);
    array.setMaxItems(3);
    array.setMinLength(4);
    assertEquals(
        List.of("must have at least 1 items", "must have at most 3 items"),
        messages(ConstraintChecks.checksFor(list, array)));
  }

  @Test
  @DisplayName("a zero lower bound on a string, array or map constrains nothing and gets no check")
  void zeroLowerBoundsAreNotChecked() {
    final CodegenProperty string = new CodegenProperty();
    string.isString = true;
    final StringSchema text = new StringSchema();
    text.setMinLength(0);
    assertTrue(ConstraintChecks.checksFor(string, text).isEmpty());
    final CodegenProperty list = new CodegenProperty();
    list.isArray = true;
    list.isContainer = true;
    final ArraySchema array = new ArraySchema();
    array.setMinItems(0);
    assertTrue(ConstraintChecks.checksFor(list, array).isEmpty());
    final CodegenProperty map = new CodegenProperty();
    map.isMap = true;
    map.isContainer = true;
    final ObjectSchema object = new ObjectSchema();
    object.setMinProperties(0);
    assertTrue(ConstraintChecks.checksFor(map, object).isEmpty());
  }

  @Test
  @DisplayName("a positive lower bound is still checked")
  void positiveLowerBoundsAreChecked() {
    final CodegenProperty string = new CodegenProperty();
    string.isString = true;
    final StringSchema text = new StringSchema();
    text.setMinLength(1);
    assertEquals(
        List.of("must be at least 1 characters long"),
        messages(ConstraintChecks.checksFor(string, text)));
  }

  @Test
  @DisplayName("an integer limit beyond 2^53 is written as the double it rounds to, not as digits")
  void integerLimitBeyondExactDoubleIsWrittenAsADouble() {
    assertEquals("1.8014398509481984E16", ConstraintChecks.doubleLiteral("18014398509481983"));
    assertEquals("9007199254740992.0", ConstraintChecks.doubleLiteral("9007199254740992"));
    assertEquals("10.0", ConstraintChecks.doubleLiteral("10"));
    assertEquals("2.5", ConstraintChecks.doubleLiteral("2.5"));
  }

  @Test
  @DisplayName("a limit is written as plain decimal text without trailing zeros")
  void plainLimits() {
    assertEquals("100", ConstraintChecks.plain(new BigDecimal("1E+2")));
    assertEquals("0", ConstraintChecks.plain(new BigDecimal("0.000")));
    assertEquals("2.5", ConstraintChecks.plain(new BigDecimal("2.50")));
  }

  @Test
  @DisplayName("a constraint property entry exposes its escaped wire name to the template")
  @SuppressWarnings("unchecked")
  void constraintEntryExposesWireLiteral() {
    final CodegenProperty prop = new CodegenProperty();
    prop.isString = true;
    prop.name = "parent";
    prop.baseName = "$parent";
    prop.vendorExtensions.put("wireLiteral", "\\$parent");
    final CodegenModel model = new CodegenModel();
    model.classname = "Shape";
    model.schemaName = "Shape";
    model.allVars = List.of(prop);
    model.vars = List.of(prop);
    final StringSchema parent = new StringSchema();
    parent.setMinLength(2);
    final ObjectSchema shape = new ObjectSchema();
    shape.addProperty("$parent", parent);
    final Components components = new Components();
    components.addSchemas("Shape", shape);
    final OpenAPI openAPI = new OpenAPI();
    openAPI.setComponents(components);
    final ModelMap modelMap = new ModelMap();
    modelMap.setModel(model);
    final ModelsMap modelsMap = new ModelsMap();
    modelsMap.setModels(List.of(modelMap));
    ConstraintChecks.mark(Map.of("Shape", modelsMap), openAPI);
    final List<Map<String, Object>> props =
        (List<Map<String, Object>>) Objects.requireNonNull(model.vendorExtensions.get("constraintProps"));
    final Map<String, Object> view = Objects.requireNonNull(props.get(0));
    final Map<String, Object> ext = (Map<String, Object>) Objects.requireNonNull(view.get("vendorExtensions"));
    assertEquals("\\$parent", ext.get("wireLiteral"));
  }

  private static Map<String, Object> row(int checks) {
    final List<Map<String, Object>> list = new java.util.ArrayList<>();
    for (int i = 0; i < checks; i++) {
      list.add(Map.of("check", "x"));
    }
    return Map.of("properties", List.of(Map.of("checks", list)));
  }

  @Test
  @DisplayName("the validator rows are split so no part holds more models or weight than one JVM class and method")
  void thePartsOfAValidatorAreBounded() {
    final List<Map<String, Object>> many = new java.util.ArrayList<>();
    for (int i = 0; i < ConstraintChecks.PART_MAX_MODELS * 2 + 1; i++) {
      many.add(row(1));
    }
    final List<List<Map<String, Object>>> byCount = ConstraintChecks.parts(many);
    assertEquals(3, byCount.size());
    assertEquals(ConstraintChecks.PART_MAX_MODELS, byCount.get(0).size());
    assertEquals(1, byCount.get(2).size());

    final List<Map<String, Object>> heavy = List.of(row(600), row(600), row(600));
    assertEquals(3, ConstraintChecks.parts(heavy).size());
    assertEquals(1, ConstraintChecks.parts(List.of(row(1), row(1))).size());
    assertTrue(ConstraintChecks.parts(List.of()).isEmpty());
  }
}

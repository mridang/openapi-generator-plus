package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;

class DiscriminatorWiringTest {

    private final Map<String, ModelsMap> models = new TreeMap<>();

    private CodegenModel model(String name) {
        CodegenModel model = new CodegenModel();
        model.name = name;
        model.classname = name;
        ModelMap map = new ModelMap();
        map.setModel(model);
        ModelsMap modelsMap = new ModelsMap();
        modelsMap.setModels(new ArrayList<>(List.of(map)));
        models.put(name, modelsMap);
        return model;
    }

    private CodegenModel union(String name, String variant) {
        CodegenModel union = base(name, variant);
        union.oneOf = new TreeSet<>(Set.of(variant));
        return union;
    }

    private CodegenModel base(String name, String child) {
        CodegenModel base = model(name);
        base.discriminator = new CodegenDiscriminator();
        base.discriminator.setPropertyBaseName("kind");
        base.discriminator.setMappedModels(
                new LinkedHashSet<>(List.of(new CodegenDiscriminator.MappedModel(child.toLowerCase(java.util.Locale.ROOT), child))));
        return base;
    }

    private CodegenProperty kindOf(CodegenModel child) {
        CodegenProperty kind = new CodegenProperty();
        kind.baseName = "kind";
        child.vars.add(kind);
        child.requiredVars.add(kind);
        return kind;
    }

    private void applyDefaults(boolean demote, boolean resort) {
        DiscriminatorWiring.applyDefaults(models, demote, resort, value -> "'" + value + "'",
                (child, prop, literal) -> literal);
    }

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema> unionOf(Schema<?> first, Schema<?> second) {
        Map<String, Schema> schemas = new TreeMap<>();
        schemas.put("First", first);
        schemas.put("Second", second);
        Schema<Object> union = new Schema<>();
        union.setOneOf(List.of(new Schema<>().$ref("#/components/schemas/First"),
                new Schema<>().$ref("#/components/schemas/Second")));
        union.setDiscriminator(new Discriminator().propertyName("type"));
        schemas.put("Call", union);
        return schemas;
    }

    private static Discriminator discriminatorOf(@SuppressWarnings("rawtypes") Map<String, Schema> schemas) {
        return java.util.Objects.requireNonNull(schemas.get("Call")).getDiscriminator();
    }

    private static Schema<?> constMember(String value) {
        Schema<Object> type = new Schema<>();
        type.setConst(value);
        return new Schema<>().addProperty("type", type);
    }

    @Test
    void aMappingIsDerivedFromTheMembersConstants() {
        @SuppressWarnings("rawtypes")
        Map<String, Schema> schemas = unionOf(constMember("function"), constMember("custom"));
        DiscriminatorWiring.deriveMappings(schemas);
        assertEquals(Map.of("function", "#/components/schemas/First", "custom", "#/components/schemas/Second"),
                discriminatorOf(schemas).getMapping());
    }

    @Test
    void aMappingIsDerivedFromASingleValueEnumBehindAllOfAndAReference() {
        @SuppressWarnings("rawtypes")
        Map<String, Schema> schemas = unionOf(new Schema<>().addAllOfItem(new Schema<>().$ref("#/components/schemas/Base")),
                new Schema<>().addProperty("type", new Schema<>().$ref("#/components/schemas/Kind")));
        Schema<String> track = new StringSchema();
        track.setEnum(List.of("track"));
        schemas.put("Base", new Schema<>().addProperty("type", track));
        Schema<String> episode = new StringSchema();
        episode.setEnum(List.of("episode"));
        schemas.put("Kind", episode);
        DiscriminatorWiring.deriveMappings(schemas);
        assertEquals(Map.of("track", "#/components/schemas/First", "episode", "#/components/schemas/Second"),
                discriminatorOf(schemas).getMapping());
    }

    @Test
    void aValueTwoMembersShareIsNotMapped() {
        @SuppressWarnings("rawtypes")
        Map<String, Schema> schemas = unionOf(constMember("entry"), constMember("entry"));
        DiscriminatorWiring.deriveMappings(schemas);
        assertNull(discriminatorOf(schemas).getMapping());
    }

    @Test
    void membersWithoutAConstantAreNotMapped() {
        @SuppressWarnings("rawtypes")
        Map<String, Schema> schemas = unionOf(new Schema<>().addProperty("type", new StringSchema()), new Schema<>());
        DiscriminatorWiring.deriveMappings(schemas);
        assertNull(discriminatorOf(schemas).getMapping());
    }

    @Test
    void aUnionWithOneMemberWithoutAConstantIsNotMapped() {
        @SuppressWarnings("rawtypes")
        Map<String, Schema> schemas = unionOf(constMember("function"), new Schema<>());
        DiscriminatorWiring.deriveMappings(schemas);
        assertNull(discriminatorOf(schemas).getMapping());
    }

    @Test
    void aMappingTheDocumentDeclaresIsKept() {
        @SuppressWarnings("rawtypes")
        Map<String, Schema> schemas = unionOf(constMember("function"), constMember("custom"));
        discriminatorOf(schemas).mapping("fn", "#/components/schemas/First");
        DiscriminatorWiring.deriveMappings(schemas);
        assertEquals(Map.of("fn", "#/components/schemas/First"), discriminatorOf(schemas).getMapping());
    }

    @Test
    void aOneOfUnionIsNotAClassicBase() {
        assertFalse(DiscriminatorWiring.isClassicBase(union("Pet", "Dog")));
    }

    @Test
    void aModelThatOnlyMapsChildrenIsAClassicBase() {
        assertTrue(DiscriminatorWiring.isClassicBase(base("Pet", "Dog")));
    }

    @Test
    void aPropertyTheBaseDeclaresIsInheritedByItsChild() {
        CodegenModel base = base("Pet", "Dog");
        kindOf(base);
        CodegenModel child = model("Dog");
        child.parent = "Pet";
        CodegenProperty inherited = kindOf(child);
        CodegenProperty own = new CodegenProperty();
        own.baseName = "bark";
        child.vars.add(own);
        DiscriminatorWiring.markClassicInheritance(models);
        assertEquals(true, base.vendorExtensions.get("x-allof-base"));
        assertEquals(true, inherited.vendorExtensions.get("x-inherited"));
        assertNull(own.vendorExtensions.get("x-inherited"));
    }

    @Test
    void aBaseNoChildComposesIsNotMarked() {
        CodegenModel base = base("Pet", "Dog");
        model("Dog");
        DiscriminatorWiring.markClassicInheritance(models);
        assertNull(base.vendorExtensions.get("x-allof-base"));
    }

    @Test
    void theFirstDeclaredUnionClaimsASharedVariant() {
        union("Apet", "Dog");
        union("Zpet", "Dog");
        CodegenModel dog = model("Dog");
        DiscriminatorWiring.wireParents(models, List.of("Zpet", "Apet"));
        assertEquals("Zpet", dog.parent);
    }

    @Test
    void unionsWithNoDeclaredOrderAreVisitedByName() {
        union("Zpet", "Dog");
        union("Apet", "Dog");
        CodegenModel dog = model("Dog");
        DiscriminatorWiring.wireParents(models, List.of());
        assertEquals("Apet", dog.parent);
    }

    @Test
    void aMappingEntryOutsideTheUnionIsDropped() {
        CodegenModel union = union("Call", "Dog");
        union.discriminator.getMappedModels().add(new CodegenDiscriminator.MappedModel("cat", "Cat"));
        DiscriminatorWiring.dropMappingsOutsideUnion(models);
        assertEquals(1, union.discriminator.getMappedModels().size());
        assertEquals("Dog", union.discriminator.getMappedModels().iterator().next().getModelName());
    }

    @Test
    void aClassicBaseKeepsItsMapping() {
        CodegenModel base = base("Pet", "Dog");
        DiscriminatorWiring.dropMappingsOutsideUnion(models);
        assertEquals(1, base.discriminator.getMappedModels().size());
    }

    @Test
    void aChildThatHasAParentIsNotClaimed() {
        model("Dog").parent = "Animal";
        assertFalse(DiscriminatorWiring.setParent(models, "Dog", "Pet"));
    }

    @Test
    void aChildThatIsNotGeneratedIsNotClaimed() {
        assertFalse(DiscriminatorWiring.setParent(models, "Ghost", "Pet"));
    }

    @Test
    void theDiscriminatorPropertyIsRemovedFromAChild() {
        CodegenModel dog = model("Dog");
        kindOf(dog);
        DiscriminatorWiring.removeFromChild(models, "Dog", "kind");
        assertTrue(dog.vars.isEmpty());
        assertTrue(dog.requiredVars.isEmpty());
    }

    @Test
    void aVariantTakesItsMappingValueAsDefault() {
        union("Pet", "Dog");
        CodegenProperty kind = kindOf(model("Dog"));
        applyDefaults(false, false);
        assertEquals("'dog'", kind.defaultValue);
        assertTrue(kind.isDiscriminator);
    }

    @Test
    void aDescendantThatIsNoVariantTakesNoDefault() {
        CodegenModel union = union("Pet", "Dog");
        union.discriminator.getMappedModels().add(new CodegenDiscriminator.MappedModel("puppy", "Puppy"));
        CodegenProperty kind = kindOf(model("Puppy"));
        applyDefaults(false, false);
        assertNull(kind.defaultValue);
    }

    @Test
    void aDemotedPropertyMovesToTheOptionalList() {
        union("Pet", "Dog");
        CodegenModel dog = model("Dog");
        CodegenProperty kind = kindOf(dog);
        applyDefaults(true, false);
        assertTrue(dog.requiredVars.isEmpty());
        assertEquals(List.of(kind), dog.optionalVars);
        assertFalse(dog.hasRequired);
    }

    @Test
    void resortingPutsFieldsWithADefaultLast() {
        union("Pet", "Dog");
        CodegenModel dog = model("Dog");
        CodegenProperty kind = kindOf(dog);
        CodegenProperty name = new CodegenProperty();
        name.baseName = "name";
        dog.vars.add(name);
        applyDefaults(false, true);
        assertEquals(List.of(name, kind), dog.vars);
    }

    @Test
    void aMappedValueWinsOverAnImpliedOne() {
        CodegenModel mapped = union("Apet", "Dog");
        mapped.discriminator.setMapping(Map.of("dog", "#/components/schemas/Dog"));
        CodegenModel implicit = union("Zpet", "Dog");
        implicit.discriminator.setMappedModels(
                new LinkedHashSet<>(List.of(new CodegenDiscriminator.MappedModel("Dog", "Dog"))));
        CodegenProperty kind = kindOf(model("Dog"));
        applyDefaults(false, false);
        assertEquals("'dog'", kind.defaultValue);
    }
}

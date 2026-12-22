package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;

/**
 * Wires discriminated models to each other: which union or base a variant belongs to, which of its
 * properties it inherits, and the default its discriminator property takes.
 */
public final class DiscriminatorWiring {

    private DiscriminatorWiring() {
    }

    private static final String SCHEMA_REF_PREFIX = "#/components/schemas/";

    /**
     * Gives every oneOf or anyOf whose discriminator has no mapping the mapping its members declare: the
     * constant (a {@code const} or a single-value enum) each referenced member puts on the discriminator
     * property. The mapping is all or nothing: unless every member is a reference with a constant of its
     * own, the discriminator is left as it is, so no member loses the value its schema name implies.
     *
     * @param schemas the component schemas, with inline schemas already lifted into them
     */
    @SuppressWarnings("rawtypes")
    public static void deriveMappings(Map<String, Schema> schemas) {
        for (Schema<?> union : schemas.values()) {
            if (union == null || union.getDiscriminator() == null
                    || union.getDiscriminator().getPropertyName() == null
                    || (union.getDiscriminator().getMapping() != null
                            && !union.getDiscriminator().getMapping().isEmpty())) {
                continue;
            }
            List<Schema> members = union.getOneOf() != null ? union.getOneOf() : union.getAnyOf();
            if (members == null) {
                continue;
            }
            Map<String, String> mapping = new LinkedHashMap<>();
            for (Schema<?> member : members) {
                String ref = member.get$ref();
                if (ref == null || !ref.startsWith(SCHEMA_REF_PREFIX)) {
                    continue;
                }
                String value = constantOf(schemas, member, union.getDiscriminator().getPropertyName(),
                        new HashSet<>());
                if (value == null) {
                    continue;
                }
                mapping.putIfAbsent(value, ref);
            }
            if (!mapping.isEmpty() && mapping.size() == members.size()) {
                union.getDiscriminator().setMapping(mapping);
            }
        }
    }

    @Nullable
    @SuppressWarnings("rawtypes")
    private static String constantOf(Map<String, Schema> schemas, @Nullable Schema<?> schema, String property,
            Set<String> seen) {
        if (schema == null) {
            return null;
        }
        String ref = schema.get$ref();
        if (ref != null) {
            if (!ref.startsWith(SCHEMA_REF_PREFIX) || !seen.add(ref)) {
                return null;
            }
            return constantOf(schemas, schemas.get(ref.substring(SCHEMA_REF_PREFIX.length())), property, seen);
        }
        Schema<?> declared = schema.getProperties() == null ? null : (Schema<?>) schema.getProperties().get(property);
        if (declared != null && declared.get$ref() != null
                && declared.get$ref().startsWith(SCHEMA_REF_PREFIX)) {
            declared = schemas.get(declared.get$ref().substring(SCHEMA_REF_PREFIX.length()));
        }
        if (declared != null) {
            if (declared.getConst() instanceof String) {
                return (String) declared.getConst();
            }
            List<?> values = declared.getEnum();
            if (values != null && values.size() == 1 && values.getFirst() instanceof String) {
                return (String) values.getFirst();
            }
        }
        if (schema.getAllOf() != null) {
            for (Schema<?> part : schema.getAllOf()) {
                String value = constantOf(schemas, part, property, new HashSet<>(seen));
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    /** How a language spells the default of one child model's discriminator property. */
    @FunctionalInterface
    public interface PropertyDefault {
        /**
         * Spells the default of the property on one variant.
         *
         * @param child the variant that owns the property
         * @param prop the discriminator property on the variant
         * @param literal the mapping name as a literal of the language
         * @return the default to set, or null for none
         */
        @Nullable
        String of(CodegenModel child, CodegenProperty prop, String literal);
    }

    /**
     * Whether the model is the base of a classic allOf inheritance: it carries a discriminator, is not a
     * oneOf or anyOf union, and at least one schema maps to it.
     *
     * @param model the model to test
     * @return true for a classic base
     */
    public static boolean isClassicBase(CodegenModel model) {
        return model.discriminator != null
                && model.oneOf.isEmpty()
                && model.anyOf.isEmpty()
                && model.discriminator.getMappedModels() != null
                && !model.discriminator.getMappedModels().isEmpty();
    }

    /**
     * Marks classic allOf inheritance for the templates: the base gets {@code x-allof-base}, and every
     * property of a mapped child that the base already declares gets {@code x-inherited}.
     *
     * @param allModels the models of the generation
     */
    public static void markClassicInheritance(Map<String, ModelsMap> allModels) {
        Map<String, CodegenModel> byClass = new HashMap<>();
        for (ModelsMap modelsMap : allModels.values()) {
            for (ModelMap modelMap : modelsMap.getModels()) {
                byClass.put(modelMap.getModel().classname, modelMap.getModel());
            }
        }
        for (CodegenModel base : byClass.values()) {
            if (!isClassicBase(base)) {
                continue;
            }
            Set<String> baseProps = new HashSet<>();
            for (CodegenProperty p : base.vars) {
                baseProps.add(p.baseName);
            }
            boolean any = false;
            for (CodegenDiscriminator.MappedModel mapped : base.discriminator.getMappedModels()) {
                CodegenModel child = byClass.get(mapped.getModelName());
                if (child == null || !base.classname.equals(child.parent)) {
                    continue;
                }
                any = true;
                markInherited(child.vars, baseProps);
                markInherited(child.allVars, baseProps);
                markInherited(child.requiredVars, baseProps);
                markInherited(child.optionalVars, baseProps);
                markInherited(child.readWriteVars, baseProps);
            }
            if (any) {
                base.vendorExtensions.put("x-allof-base", true);
            }
        }
    }

    private static void markInherited(@Nullable List<CodegenProperty> props, Set<String> baseProps) {
        if (props == null) {
            return;
        }
        for (CodegenProperty p : props) {
            if (baseProps.contains(p.baseName)) {
                p.vendorExtensions.put("x-inherited", true);
            }
        }
    }

    /**
     * Claims every mapped variant of each discriminated union for that union. The unions are visited in the
     * order the spec declares them (alphabetical when the order is unknown), and the first union to claim a
     * variant keeps it, so a variant's supertype does not depend on which union happens to be visited last.
     *
     * @param allModels the models of the generation
     * @param declared the schema names in the order the spec declares them
     */
    public static void wireParents(Map<String, ModelsMap> allModels, List<String> declared) {
        List<CodegenModel> unions = new ArrayList<>();
        for (ModelsMap modelsMap : allModels.values()) {
            for (ModelMap modelMap : modelsMap.getModels()) {
                CodegenModel model = modelMap.getModel();
                if (model.discriminator != null && !model.oneOf.isEmpty()) {
                    unions.add(model);
                }
            }
        }
        unions.sort(Comparator.comparingInt((CodegenModel m) -> {
            int at = declared.indexOf(m.name);
            return at < 0 ? Integer.MAX_VALUE : at;
        }).thenComparing(m -> m.classname));
        for (CodegenModel union : unions) {
            for (CodegenDiscriminator.MappedModel mapped : union.discriminator.getMappedModels()) {
                setParent(allModels, mapped.getModelName(), union.classname);
            }
        }
    }

    /**
     * Drops the mapping entries of a oneOf or anyOf union that name a schema which is not one of its
     * variants. Such an entry cannot decode into the union, and a template that names the mapped
     * class (an import, a case of the dispatcher, a parent) would name a type the union file does not
     * import. Every language then reads the same mapping: the variants of the union and nothing else.
     * A classic base (a discriminated object with no oneOf or anyOf) keeps its mapping.
     *
     * @param allModels the models of the generation
     */
    public static void dropMappingsOutsideUnion(Map<String, ModelsMap> allModels) {
        for (ModelsMap modelsMap : allModels.values()) {
            for (ModelMap modelMap : modelsMap.getModels()) {
                CodegenModel model = modelMap.getModel();
                if (model.discriminator == null || model.discriminator.getMappedModels() == null
                        || (model.oneOf.isEmpty() && model.anyOf.isEmpty())) {
                    continue;
                }
                model.discriminator.getMappedModels().removeIf(mapped ->
                        !model.oneOf.contains(mapped.getModelName())
                                && !model.anyOf.contains(mapped.getModelName()));
            }
        }
    }

    /**
     * Makes {@code parentName} the parent of the named child, unless the child already has one.
     *
     * @param allModels the models of the generation
     * @param childName the child model's name
     * @param parentName the parent to set
     * @return true when this call claimed the child
     */
    public static boolean setParent(Map<String, ModelsMap> allModels, String childName, String parentName) {
        ModelsMap childModels = allModels.get(childName);
        if (childModels == null) {
            return false;
        }
        boolean claimed = false;
        for (ModelMap modelMap : childModels.getModels()) {
            CodegenModel child = modelMap.getModel();
            if (child.parent == null) {
                child.parent = parentName;
                child.parentSchema = parentName;
                claimed = true;
            }
        }
        return claimed;
    }

    /**
     * Removes the named discriminator property from every field list of the named child, for a language whose
     * union type writes the tag itself.
     *
     * @param allModels the models of the generation
     * @param childName the child model's name
     * @param property the wire name of the discriminator property
     */
    public static void removeFromChild(Map<String, ModelsMap> allModels, String childName, String property) {
        ModelsMap childModels = allModels.get(childName);
        if (childModels == null) {
            return;
        }
        for (ModelMap modelMap : childModels.getModels()) {
            CodegenModel child = modelMap.getModel();
            child.vars.removeIf(p -> property.equals(p.baseName));
            child.requiredVars.removeIf(p -> property.equals(p.baseName));
            child.optionalVars.removeIf(p -> property.equals(p.baseName));
            child.allVars.removeIf(p -> property.equals(p.baseName));
            child.readWriteVars.removeIf(p -> property.equals(p.baseName));
        }
    }

    /**
     * Defaults each variant's discriminator property to its mapping value, so serialization writes it. A value
     * the document maps wins over the schema name another union implies for the same variant, so the unions
     * with a mapping are applied last.
     *
     * @param models the models of the generation
     * @param demote whether the property moves from the required to the optional list
     * @param resort whether the field lists are re-sorted so that fields with a default come last
     * @param literal how the language writes a mapping name as a literal
     * @param propertyDefault how the language spells the default of one property from that literal
     */
    public static void applyDefaults(Map<String, ModelsMap> models, boolean demote, boolean resort,
            UnaryOperator<String> literal, PropertyDefault propertyDefault) {
        List<CodegenModel> unions = new ArrayList<>();
        for (ModelsMap modelsMap : models.values()) {
            for (ModelMap modelMap : modelsMap.getModels()) {
                CodegenModel model = modelMap.getModel();
                if (model.discriminator != null && (!model.oneOf.isEmpty() || isClassicBase(model))) {
                    unions.add(model);
                }
            }
        }
        unions.sort(Comparator.comparing(model -> model.discriminator.getMapping() != null
                && !model.discriminator.getMapping().isEmpty()));
        for (CodegenModel model : unions) {
            String property = model.discriminator.getPropertyBaseName();
            for (CodegenDiscriminator.MappedModel mapped : model.discriminator.getMappedModels()) {
                // A schema that composes a discriminated oneOf through allOf is a descendant in the mapping, but
                // not one of the union's variants, so the union's discriminator values are not its own.
                if (!model.oneOf.isEmpty() && !model.oneOf.contains(mapped.getModelName())) {
                    continue;
                }
                ModelsMap childModels = models.get(mapped.getModelName());
                String value = literal.apply(mapped.getMappingName());
                if (childModels == null) {
                    continue;
                }
                for (ModelMap modelMap : childModels.getModels()) {
                    applyToChild(modelMap.getModel(), property, value, demote, resort, propertyDefault);
                }
            }
        }
    }

    private static void applyToChild(CodegenModel child, String property, String literal, boolean demote,
            boolean resort, PropertyDefault propertyDefault) {
        CodegenProperty target = applyTo(child, child.vars, property, literal, propertyDefault);
        CodegenProperty fromAllVars = applyTo(child, child.allVars, property, literal, propertyDefault);
        if (target == null) {
            target = fromAllVars;
        }
        applyTo(child, child.readWriteVars, property, literal, propertyDefault);
        applyTo(child, child.requiredVars, property, literal, propertyDefault);
        applyTo(child, child.optionalVars, property, literal, propertyDefault);
        if (demote) {
            child.requiredVars.removeIf(p -> property.equals(p.baseName));
            if (target != null && child.optionalVars.stream().noneMatch(p -> property.equals(p.baseName))) {
                child.optionalVars.add(target);
            }
            child.hasRequired = !child.requiredVars.isEmpty();
        }
        if (resort) {
            child.vars.sort(Comparator.comparing(p -> p.defaultValue != null ? 1 : 0));
            child.allVars.sort(Comparator.comparing(p -> p.defaultValue != null ? 1 : 0));
        }
    }

    @Nullable
    private static CodegenProperty applyTo(CodegenModel child, @Nullable List<CodegenProperty> props,
            String property, String literal, PropertyDefault propertyDefault) {
        if (props == null) {
            return null;
        }
        CodegenProperty found = null;
        for (CodegenProperty prop : props) {
            if (property.equals(prop.baseName)) {
                prop.defaultValue = propertyDefault.of(child, prop, literal);
                prop.isDiscriminator = true;
                if (found == null) {
                    found = prop;
                }
            }
        }
        return found;
    }
}

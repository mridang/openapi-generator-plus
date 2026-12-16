package io.github.mridang.codegen.generators.model;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;

/**
 * Marks the model properties that need heap indirection. A language that stores a model by value (Rust,
 * Swift) cannot size a type whose properties reach the type itself, so a property that closes a reference
 * cycle is marked {@code isSelfRecursive} and the template boxes it.
 */
public final class RecursionIndirection {

    private RecursionIndirection() {
    }

    /**
     * Marks every scalar (non-container) model-typed property that participates in a reference cycle, a
     * direct self-reference or mutual recursion (Department.lead to Employee.department and back). Does
     * nothing for a language that does not box.
     *
     * <p>The mark is applied to the property's copy in every var list, because the field declaration and the
     * constructor read different lists. Where the language holds union variants by value too, a variant is an
     * edge of the cycle, and a cycle that closes through a variant with no property in between is boxed on
     * the variant.
     *
     * @param models the models of the generation
     * @param descriptor the language's model descriptor
     */
    public static void apply(Map<String, ModelsMap> models, ModelDescriptor descriptor) {
        if (descriptor.boxing() != ModelDescriptor.Boxing.INDIRECTION) {
            return;
        }
        boolean throughUnions = descriptor.boxesUnionVariants();
        Set<String> modelNames = new HashSet<>();
        for (ModelsMap mm : models.values()) {
            for (ModelMap m : mm.getModels()) {
                modelNames.add(m.getModel().classname);
            }
        }
        Map<String, Set<String>> graph = new HashMap<>();
        for (ModelsMap mm : models.values()) {
            for (ModelMap m : mm.getModels()) {
                CodegenModel model = m.getModel();
                Set<String> targets = graph.computeIfAbsent(model.classname, k -> new HashSet<>());
                for (CodegenProperty p : orEmpty(model.vars)) {
                    if (!p.isContainer && p.complexType != null && modelNames.contains(p.complexType)) {
                        targets.add(p.complexType);
                    }
                }
                if (throughUnions) {
                    addVariants(targets, model.oneOf, modelNames);
                    addVariants(targets, model.anyOf, modelNames);
                }
            }
        }
        for (ModelsMap mm : models.values()) {
            for (ModelMap m : mm.getModels()) {
                CodegenModel model = m.getModel();
                for (List<CodegenProperty> list : List.of(orEmpty(model.vars), orEmpty(model.allVars),
                        orEmpty(model.requiredVars), orEmpty(model.optionalVars))) {
                    for (CodegenProperty p : list) {
                        if (!p.isContainer && p.complexType != null && modelNames.contains(p.complexType)
                                && reaches(graph, p.complexType, model.classname, new HashSet<>())) {
                            mark(p);
                        }
                    }
                }
                if (throughUnions && model.getComposedSchemas() != null) {
                    for (List<CodegenProperty> variants : Arrays.asList(
                            model.getComposedSchemas().getOneOf(), model.getComposedSchemas().getAnyOf())) {
                        for (CodegenProperty variant : orEmpty(variants)) {
                            String target = variant.complexType != null ? variant.complexType : variant.dataType;
                            if (!variant.isContainer && target != null && modelNames.contains(target)
                                    && reaches(graph, target, model.classname, new HashSet<>())) {
                                mark(variant);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void mark(CodegenProperty prop) {
        prop.vendorExtensions.put("isSelfRecursive", true);
    }

    private static List<CodegenProperty> orEmpty(@Nullable List<CodegenProperty> list) {
        return list == null ? List.of() : list;
    }

    private static void addVariants(Set<String> targets, @Nullable Set<String> variants, Set<String> modelNames) {
        if (variants == null) {
            return;
        }
        for (String variant : variants) {
            if (modelNames.contains(variant)) {
                targets.add(variant);
            }
        }
    }

    /** Whether {@code target} is reachable from {@code start}, {@code start} itself included. */
    private static boolean reaches(Map<String, Set<String>> graph, String start, String target, Set<String> seen) {
        if (start.equals(target)) {
            return true;
        }
        if (!seen.add(start)) {
            return false;
        }
        for (String next : graph.getOrDefault(start, Set.of())) {
            if (reaches(graph, next, target, seen)) {
                return true;
            }
        }
        return false;
    }
}

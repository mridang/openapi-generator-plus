package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;

class RecursionIndirectionTest {

    private final Map<String, ModelsMap> models = new TreeMap<>();

    private CodegenProperty property(String owner, String target, boolean container) {
        CodegenProperty prop = new CodegenProperty();
        prop.complexType = target;
        prop.isContainer = container;
        model(owner).vars.add(prop);
        return prop;
    }

    private CodegenModel model(String name) {
        ModelsMap existing = models.get(name);
        if (existing != null) {
            return existing.getModels().get(0).getModel();
        }
        CodegenModel model = new CodegenModel();
        model.classname = name;
        ModelMap map = new ModelMap();
        map.setModel(model);
        ModelsMap modelsMap = new ModelsMap();
        modelsMap.setModels(new ArrayList<>(List.of(map)));
        models.put(name, modelsMap);
        return model;
    }

    private void apply() {
        RecursionIndirection.apply(models, RustModelDescriptor.DESCRIPTOR);
    }

    @Test
    void aSelfReferenceIsMarked() {
        CodegenProperty child = property("Node", "Node", false);
        apply();
        assertEquals(true, child.vendorExtensions.get("isSelfRecursive"));
    }

    @Test
    void bothSidesOfAMutualReferenceAreMarked() {
        CodegenProperty lead = property("Department", "Employee", false);
        CodegenProperty department = property("Employee", "Department", false);
        apply();
        assertEquals(true, lead.vendorExtensions.get("isSelfRecursive"));
        assertEquals(true, department.vendorExtensions.get("isSelfRecursive"));
    }

    @Test
    void aReferenceThatClosesNoCycleIsNotMarked() {
        CodegenProperty owner = property("Pet", "Person", false);
        model("Person");
        apply();
        assertNull(owner.vendorExtensions.get("isSelfRecursive"));
    }

    @Test
    void aContainerIsNotMarked() {
        CodegenProperty children = property("Node", "Node", true);
        apply();
        assertNull(children.vendorExtensions.get("isSelfRecursive"));
    }

    @Test
    void aCycleThroughAUnionVariantIsMarked() {
        CodegenProperty operand = property("FilterNot", "FilterExpression", false);
        model("FilterExpression").oneOf.add("FilterNot");
        apply();
        assertEquals(true, operand.vendorExtensions.get("isSelfRecursive"));
    }

    @Test
    void aLanguageThatDoesNotHoldUnionVariantsByValueLeavesThatCycleAlone() {
        CodegenProperty operand = property("FilterNot", "FilterExpression", false);
        model("FilterExpression").oneOf.add("FilterNot");
        RecursionIndirection.apply(models, GoModelDescriptor.DESCRIPTOR);
        assertNull(operand.vendorExtensions.get("isSelfRecursive"));
    }

    @Test
    void aLanguageThatDoesNotBoxMarksNothing() {
        CodegenProperty child = property("Node", "Node", false);
        RecursionIndirection.apply(models, JavaModelDescriptor.DESCRIPTOR);
        assertNull(child.vendorExtensions.get("isSelfRecursive"));
    }
}

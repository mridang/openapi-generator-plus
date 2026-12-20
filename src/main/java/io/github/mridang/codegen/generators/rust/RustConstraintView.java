package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.openapitools.codegen.CodegenModel;

/** One model of the logicless constraint validator template, with its optional parts decided. */
public final class RustConstraintView {

    private final CodegenModel model;

    RustConstraintView(CodegenModel model) {
        this.model = model;
    }

    public String constraintModel() {
        return RustTexts.text(model.classname);
    }

    private boolean isTuple() {
        return OptionalBlock.isSet(model.vendorExtensions.get("isTuple"));
    }

    public List<Boolean> tupleModel() {
        return OptionalBlock.when(isTuple());
    }

    public List<Boolean> named() {
        return OptionalBlock.when(!isTuple());
    }

    /** The properties the validator of the model reads, with their checks as Rust string literals. */
    public List<Map<String, Object>> properties() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object property : RustTexts.items(model.vendorExtensions.get("constraintProps"))) {
            final Map<String, Object> row = RustTexts.copy(property);
            row.put("checked", OptionalBlock.when(OptionalBlock.isSet(row.get("hasChecks"))));
            row.put("nested", OptionalBlock.when(OptionalBlock.isSet(row.get("hasNestedModel"))));
            row.put("nestedItems", OptionalBlock.when(OptionalBlock.isSet(row.get("hasNestedItemsModel"))));
            final List<Map<String, Object>> checks = new ArrayList<>();
            for (final Object check : RustTexts.items(row.get("checks"))) {
                final Map<String, Object> decided = new HashMap<>(RustTexts.copy(check));
                decided.put("patternInString", RustTexts.inString(RustTexts.text(decided.get("checkPattern"))));
                decided.put("ruleInString", RustTexts.inString(RustTexts.text(decided.get("message"))));
                checks.add(decided);
            }
            row.put("checks", checks);
            rows.add(row);
        }
        return rows;
    }
}

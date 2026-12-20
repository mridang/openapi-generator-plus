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
    private final Map<String, Map<String, Object>> tables;

    RustConstraintView(CodegenModel model, Map<String, Map<String, Object>> tables) {
        this.model = model;
        this.tables = tables;
    }

    public String constraintModel() {
        return RustTexts.text(model.classname);
    }

    private boolean isTuple() {
        return OptionalBlock.isSet(model.vendorExtensions.get("isTuple"));
    }

    public boolean tupleModel() {
        return isTuple();
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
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
            if (!checks.isEmpty()) {
                final StringBuilder signature = new StringBuilder();
                for (final Map<String, Object> check : checks) {
                    signature.append(check.get("checkKind")).append('\u0001').append(check.get("checkLimit"))
                            .append('\u0001').append(check.get("patternInString")).append('\u0001')
                            .append(check.get("ruleInString")).append('\u0002');
                }
                final Map<String, Object> table = tables.computeIfAbsent(signature.toString(), key -> {
                    final Map<String, Object> created = new HashMap<>();
                    created.put("tableId", tables.size());
                    created.put("checks", checks);
                    return created;
                });
                row.put("tableId", table.get("tableId"));
            }
            rows.add(row);
        }
        return rows;
    }
}

package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/** One model of the logicless constraint validator template, with its optional parts decided. */
public final class RustConstraintView {

    /** The largest magnitude at which every integer is also a double. */
    private static final BigInteger EXACT_AS_DOUBLE = BigInteger.ONE.shiftLeft(53);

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

    public List<Boolean> named() {
        return OptionalBlock.when(!isTuple());
    }

    /** The properties the validator of the model reads, with their checks as Rust string literals. */
    public List<Map<String, Object>> properties() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object property : RustTexts.items(model.vendorExtensions.get("constraintProps"))) {
            final Map<String, Object> row = RustTexts.copy(property);
            final List<Map<String, Object>> checks = new ArrayList<>();
            for (final Object check : RustTexts.items(row.get("checks"))) {
                final Map<String, Object> decided = new HashMap<>(RustTexts.copy(check));
                decided.put("patternInString", RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(decided.get("checkPattern"))));
                decided.put("ruleInString", RustModelDescriptor.DESCRIPTOR.stringBody(RustTexts.text(decided.get("message"))));
                decided.put("checkIntegerLimit", integerLimitText(decided.get("integerLimit")));
                checks.add(decided);
            }
            row.put("checks", checks);
            if (!checks.isEmpty()) {
                final StringBuilder signature = new StringBuilder();
                for (final Map<String, Object> check : checks) {
                    signature.append(check.get("checkKind")).append('\u0001').append(check.get("checkLimit"))
                            .append('\u0001').append(check.get("checkIntegerLimit"))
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
            row.put("validationLines", validationLines(row));
            rows.add(row);
        }
        return rows;
    }

    /** The statements that validate one property: its own checks, then the model or the list of models it holds. */
    private static List<String> validationLines(Map<String, Object> row) {
        final String wire = row.get("vendorExtensions") instanceof Map<?, ?> extensions
                ? RustTexts.text(extensions.get("wireLiteral")) : "";
        final String path = "&join(path, \"" + wire + "\")";
        final List<String> lines = new ArrayList<>();
        if (OptionalBlock.isSet(row.get("hasChecks"))) {
            lines.add("check(&self." + row.get("name") + ", " + path + ", CHECKS_" + row.get("tableId") + ")?;");
        }
        final String nested = "self." + row.get("name") + ".validate(" + path + ")?;";
        if (OptionalBlock.isSet(row.get("hasNestedModel"))) {
            lines.add(nested);
        }
        if (OptionalBlock.isSet(row.get("hasNestedItemsModel"))) {
            lines.add(nested);
        }
        return lines;
    }

    /**
     * The integer bound of a check as a Rust option: kept only when a double cannot hold it exactly, so a value one
     * above a bound beyond 2^53 is not rounded onto the bound. Every other bound is compared as a double, as before.
     */
    static String integerLimitText(@Nullable final Object integerLimit) {
        final String text = RustTexts.text(integerLimit);
        if (text.isEmpty()) {
            return "None";
        }
        final BigInteger limit = new BigDecimal(text).toBigIntegerExact();
        return limit.abs().compareTo(EXACT_AS_DOUBLE) > 0 ? "Some(" + limit + ")" : "None";
    }
}

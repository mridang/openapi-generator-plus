package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;

/** What the logicless schema error template loops over for one declared error schema, as {@code rust}. */
public final class RustSchemaErrorView {

    private final Map<String, Object> schema;

    RustSchemaErrorView(Map<String, Object> schema) {
        this.schema = schema;
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(schema);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(schema);
    }






    /**
     * The expression that turns the status error into the parent error this schema is reached through:
     * the status error itself for the API parent, a family parent's conversion, or a conversion through
     * the family error for a parent under a family. Empty when no flag is set.
     */
    public String statusErrorConversion() {
        final String parent = RustTexts.text(schema.get("parentClassName"));
        final StringBuilder expression = new StringBuilder();
        if (flag("parentIsApi")) {
            expression.append("Some(base.clone())");
        }
        if (flag("parentIsClient")) {
            expression.append("ClientException::try_from(base.clone()).ok()");
        }
        if (flag("parentIsServer")) {
            expression.append("ServerException::try_from(base.clone()).ok()");
        }
        if (flag("parentUnderClient")) {
            expression.append("ClientException::try_from(base.clone())\n            .ok()\n")
                    .append("            .and_then(|client_error| ").append(parent).append("::try_from(client_error).ok())");
        }
        if (flag("parentUnderServer")) {
            expression.append("ServerException::try_from(base.clone())\n            .ok()\n")
                    .append("            .and_then(|server_error| ").append(parent).append("::try_from(server_error).ok())");
        }
        return expression.toString();
    }

    private boolean flag(String name) {
        return OptionalBlock.isSet(schema.get(name));
    }

    /** The statuses the schema is declared under, as one list in prose. */
    public String statusList() {
        final StringBuilder list = new StringBuilder();
        for (final Object status : RustTexts.items(schema.get("statuses"))) {
            list.append(list.length() == 0 ? "" : ", ").append(status);
        }
        return list.toString();
    }
}

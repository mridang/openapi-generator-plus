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
     * The one-line expression that turns the status error into the parent error this schema is reached
     * through: the status error itself for the API parent, the conversion of a family parent, or the
     * method chain that goes through the family error of a parent under a family.
     */
    public String statusErrorConversion() {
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
            expression.append(familyChain("Client", "client_error"));
        }
        if (flag("parentUnderServer")) {
            expression.append(familyChain("Server", "server_error"));
        }
        return expression.toString();
    }

    private String familyChain(String family, String binding) {
        final String parent = java.util.Objects.toString(schema.get("parentClassName"), "");
        return family + "Exception::try_from(base.clone()).ok().and_then(|" + binding
                + "| " + parent + "::try_from(" + binding + ").ok())";
    }

    /** The import of the parent error, printed when the schema's parent is not the API error. */
    public List<String> apiParentImportLines() {
        return OptionalBlock.of(flag("parentIsApi") ? null
                : "use crate::errors::" + java.util.Objects.toString(schema.get("parentClassName"), "") + ";");
    }

    /** The import of the client exception, printed when the schema's parent is under the client family. */
    public List<String> clientParentImportLines() {
        return OptionalBlock.of(flag("parentUnderClient") ? "use crate::errors::ClientException;" : null);
    }

    /** The import of the server exception, printed when the schema's parent is under the server family. */
    public List<String> serverParentImportLines() {
        return OptionalBlock.of(flag("parentUnderServer") ? "use crate::errors::ServerException;" : null);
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

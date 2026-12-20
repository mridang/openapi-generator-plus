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

    private List<Boolean> when(String key) {
        return OptionalBlock.when(OptionalBlock.isSet(schema.get(key)));
    }

    public List<Boolean> parentImported() {
        return OptionalBlock.when(!OptionalBlock.isSet(schema.get("parentIsApi")));
    }

    public List<Boolean> isApi() {
        return when("parentIsApi");
    }

    public List<Boolean> isClient() {
        return when("parentIsClient");
    }

    public List<Boolean> isServer() {
        return when("parentIsServer");
    }

    public List<Boolean> underClient() {
        return when("parentUnderClient");
    }

    public List<Boolean> underServer() {
        return when("parentUnderServer");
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

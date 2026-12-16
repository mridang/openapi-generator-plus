package io.github.mridang.codegen.generators.operation;

import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;

/** Picks the operations the README and SKILLS examples call, the same way for every language. */
public final class ExampleOperations {

    private ExampleOperations() {
    }

    /**
     * Finds the first operation whose decorator {@code flag} is set and hands it to the supporting files as
     * {@code <name>Operation}, with {@code <name>Group} (its operations map) and {@code has<Name>Operation}.
     * Nothing but the flag is added when no operation has it.
     *
     * @param data the supporting file data, with the api files under {@code apiInfo}
     * @param flag the operation decorator that marks a candidate
     * @param name the stem of the keys to add
     * @return the operation found, or null
     */
    @Nullable
    @SuppressWarnings("unchecked")
    public static CodegenOperation put(Map<String, Object> data, String flag, String name) {
        CodegenOperation found = null;
        Object group = null;
        Object apiInfo = data.get("apiInfo");
        Object apis = apiInfo instanceof Map ? ((Map<String, Object>) apiInfo).get("apis") : null;
        for (Object api : apis instanceof List ? (List<Object>) apis : List.of()) {
            Object operations = ((Map<String, Object>) api).get("operations");
            Object list = operations instanceof Map ? ((Map<String, Object>) operations).get("operation") : null;
            for (Object candidate : list instanceof List ? (List<Object>) list : List.of()) {
                CodegenOperation op = (CodegenOperation) candidate;
                Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
                if (found == null && decorators instanceof Map
                        && Boolean.TRUE.equals(((Map<String, Object>) decorators).get(flag))) {
                    found = op;
                    group = operations;
                }
            }
        }
        data.put("has" + Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Operation", found != null);
        if (found != null) {
            data.put(name + "Operation", found);
            data.put(name + "Group", group);
        }
        return found;
    }
}

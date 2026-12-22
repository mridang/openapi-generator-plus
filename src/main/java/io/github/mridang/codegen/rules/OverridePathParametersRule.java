package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Makes a parameter of an operation replace the parameter of its path item that has the same
 * {@code name} and {@code in}, also when one of the two is a {@code $ref} into
 * {@code #/components/parameters} (#833).
 *
 * <p>The stock generator and the parser compare a parameter with the ones of the operation before
 * the reference is followed, where it has no name. In an OpenAPI 3.1 or 3.2 document both
 * parameters then reach the operation. In a 3.0 document the parser moves the path-level
 * parameters into each operation and keeps the path-level one of the pair, so the parameter the
 * operation wrote is gone from the parsed document.
 *
 * <p>The rule does two things. Where the path item still holds its parameters and an operation
 * overrides one of them through a reference, every operation of the path item takes the path-level
 * parameters it does not override, in their order and after its own, and the path item's list is
 * emptied, so the stock generator adds nothing a second time. Where the path item holds none, the
 * parameters the document wrote for the operation (read by {@code RawSpecReader}) take the place
 * of the parameters with their {@code name} and {@code in}. A path item with no such override is
 * left exactly as it was.
 */
public final class OverridePathParametersRule implements CustomNormalizationRule {

    /**
     * The parameters each operation wrote that override a path-level parameter, keyed by
     * {@code "METHOD path"}.
     */
    private final Map<String, List<Parameter>> written;

    /**
     * @param written the overriding parameters of each operation as the document wrote them, keyed
     *     by the upper-case method, a space and the path
     */
    public OverridePathParametersRule(final Map<String, List<Parameter>> written) {
        this.written = written;
    }

    @Override
    public void apply(final OpenAPI openAPI, final Map<String, String> ruleConfig, final Logger logger) {
        if (openAPI.getPaths() == null) {
            return;
        }
        for (final Map.Entry<String, PathItem> path : openAPI.getPaths().entrySet()) {
            final PathItem item = path.getValue();
            if (item == null) {
                continue;
            }
            final List<Parameter> shared = item.getParameters();
            if (shared != null && !shared.isEmpty()) {
                if (overridesThroughReference(openAPI, item, shared)) {
                    for (final Operation operation : item.readOperations()) {
                        operation.setParameters(merged(openAPI, operation.getParameters(), shared));
                    }
                    item.setParameters(null);
                }
                continue;
            }
            for (final Map.Entry<PathItem.HttpMethod, Operation> operation : item.readOperationsMap().entrySet()) {
                final List<Parameter> own = written.get(operation.getKey().name() + " " + path.getKey());
                if (own != null && !own.isEmpty()) {
                    operation.getValue().setParameters(
                            replaced(openAPI, operation.getValue().getParameters(), own));
                }
            }
        }
    }

    /** Whether an operation of the path item overrides a shared parameter where one of the two is a reference. */
    private static boolean overridesThroughReference(
            final OpenAPI openAPI, final PathItem item, final List<Parameter> shared) {
        for (final Operation operation : item.readOperations()) {
            if (operation.getParameters() == null) {
                continue;
            }
            for (final Parameter own : operation.getParameters()) {
                final String key = key(openAPI, own);
                for (final Parameter parameter : shared) {
                    if (key != null && key.equals(key(openAPI, parameter))
                            && (own.get$ref() != null || parameter.get$ref() != null)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** The operation's own parameters, then the shared ones it does not override. */
    private static List<Parameter> merged(
            final OpenAPI openAPI, @Nullable final List<Parameter> own, final List<Parameter> shared) {
        final List<Parameter> all = own == null ? new ArrayList<>() : new ArrayList<>(own);
        final List<String> keys = new ArrayList<>();
        for (final Parameter parameter : all) {
            final String key = key(openAPI, parameter);
            if (key != null) {
                keys.add(key);
            }
        }
        for (final Parameter parameter : shared) {
            final String key = key(openAPI, parameter);
            if (key == null) {
                all.add(parameter);
            } else if (!keys.contains(key)) {
                all.add(parameter);
                keys.add(key);
            }
        }
        return all;
    }

    /**
     * The parameters with each written parameter in the place of the first one that has its
     * {@code name} and {@code in}, and any further one with them removed; a written parameter the
     * list does not hold is added at the end.
     */
    private static List<Parameter> replaced(
            final OpenAPI openAPI, @Nullable final List<Parameter> current, final List<Parameter> own) {
        final List<Parameter> all = current == null ? new ArrayList<>() : new ArrayList<>(current);
        for (final Parameter parameter : own) {
            final String key = key(openAPI, parameter);
            if (key == null) {
                continue;
            }
            int placed = -1;
            for (int i = all.size() - 1; i >= 0; i--) {
                if (key.equals(key(openAPI, all.get(i)))) {
                    all.remove(i);
                    placed = i;
                }
            }
            if (placed < 0) {
                all.add(parameter);
            } else {
                all.add(placed, parameter);
            }
        }
        return all;
    }

    /** The {@code in} and {@code name} of a parameter after its reference is followed, or null when it has none. */
    @Nullable private static String key(final OpenAPI openAPI, final Parameter parameter) {
        Parameter resolved = parameter;
        for (int hops = 0; hops < 32 && resolved != null && resolved.get$ref() != null; hops++) {
            final String ref = resolved.get$ref();
            if (openAPI.getComponents() == null || openAPI.getComponents().getParameters() == null) {
                return null;
            }
            resolved = openAPI.getComponents().getParameters().get(ref.substring(ref.lastIndexOf('/') + 1));
        }
        if (resolved == null || resolved.getName() == null || resolved.getIn() == null) {
            return null;
        }
        return resolved.getIn() + ":" + resolved.getName();
    }
}

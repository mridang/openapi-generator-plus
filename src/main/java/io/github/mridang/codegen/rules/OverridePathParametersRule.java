package io.github.mridang.codegen.rules;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Lets an operation parameter override a parameter of its path item (OpenAPI "Path Item Object":
 * a parameter with the same {@code name} and {@code in} at the operation replaces the one at the
 * path), also when the path-level parameter is a reference to {@code #/components/parameters}.
 *
 * <p>The stock generator compares a reference with the operation's parameters before it follows
 * the reference, so the name of a referenced parameter is empty and the match is missed. This
 * rule follows each reference first, gives every operation the path-level parameters it does not
 * override, and clears the path-level list so that the stock generator does not add them again.
 */
public class OverridePathParametersRule implements CustomNormalizationRule {

    private static final String PREFIX = "#/components/parameters/";
    private static final int MAX_HOPS = 32;

    @Nullable private final OpenAPI declared;

    /** A rule for a document whose operations still hold their own parameters. */
    public OverridePathParametersRule() {
        this(null);
    }

    /**
     * A rule that can restore the parameters the operations declare themselves.
     *
     * @param declared the document read again without merging path-level parameters into its operations, or
     *     null when it cannot be read again. A 3.0 document is merged by the reader before any rule runs: the
     *     path-level parameter replaces the operation's own, which only this copy still holds (#833).
     */
    @SuppressFBWarnings(
            value = "EI_EXPOSE_REP2",
            justification = "the document is only read, to restore the parameters an operation declares")
    public OverridePathParametersRule(@Nullable final OpenAPI declared) {
        this.declared = declared;
    }

    @Override
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        if (openAPI.getPaths() == null) {
            return;
        }
        final Components components = openAPI.getComponents();
        for (Map.Entry<String, PathItem> pathEntry : openAPI.getPaths().entrySet()) {
            final PathItem item = pathEntry.getValue();
            if (item == null) {
                continue;
            }
            restoreDeclared(pathEntry.getKey(), item, components);
            if (item.getParameters() == null || item.getParameters().isEmpty()) {
                continue;
            }
            for (Operation operation : item.readOperations()) {
                final Set<String> own = new HashSet<>();
                if (operation.getParameters() != null) {
                    for (Parameter parameter : operation.getParameters()) {
                        own.add(identity(resolve(parameter, components)));
                    }
                }
                final List<Parameter> merged = new ArrayList<>();
                for (Parameter parameter : item.getParameters()) {
                    if (!own.contains(identity(resolve(parameter, components)))) {
                        merged.add(parameter);
                    }
                }
                for (Parameter parameter : merged) {
                    operation.addParametersItem(parameter);
                }
            }
            item.setParameters(null);
        }
    }

    /**
     * Puts back the parameter an operation declares where the reader replaced it with the path-level
     * parameter of the same name and place.
     */
    private void restoreDeclared(final String path, final PathItem item, @Nullable final Components components) {
        if (declared == null || declared.getPaths() == null) {
            return;
        }
        final PathItem raw = declared.getPaths().get(path);
        if (raw == null) {
            return;
        }
        final Set<String> inherited = new HashSet<>();
        if (raw.getParameters() != null) {
            for (Parameter parameter : raw.getParameters()) {
                inherited.add(identity(resolve(parameter, declared.getComponents())));
            }
        }
        final Map<PathItem.HttpMethod, Operation> processed = item.readOperationsMap();
        for (Map.Entry<PathItem.HttpMethod, Operation> entry : raw.readOperationsMap().entrySet()) {
            final Operation operation = processed.get(entry.getKey());
            if (operation == null || operation.getParameters() == null || entry.getValue().getParameters() == null) {
                continue;
            }
            for (Parameter own : entry.getValue().getParameters()) {
                if (own.get$ref() != null || own.getName() == null || own.getIn() == null
                        || !inherited.contains(identity(own))) {
                    continue;
                }
                final List<Parameter> parameters = operation.getParameters();
                for (int i = 0; i < parameters.size(); i++) {
                    final Parameter held = resolve(parameters.get(i), components);
                    if (identity(held).equals(identity(own))) {
                        parameters.set(i, own);
                    }
                }
            }
        }
    }

    private static String identity(Parameter parameter) {
        return parameter.getIn() + ":" + parameter.getName();
    }

    private static Parameter resolve(Parameter parameter, @Nullable Components components) {
        Parameter current = parameter;
        for (int hops = 0; hops < MAX_HOPS; hops++) {
            final String ref = current.get$ref();
            if (ref == null || !ref.startsWith(PREFIX) || components == null
                    || components.getParameters() == null) {
                return current;
            }
            final Parameter next = components.getParameters().get(ref.substring(PREFIX.length()));
            if (next == null) {
                return current;
            }
            current = next;
        }
        return current;
    }
}

package io.github.mridang.codegen.rules;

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

    @Override
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        if (openAPI.getPaths() == null) {
            return;
        }
        final Components components = openAPI.getComponents();
        for (PathItem item : openAPI.getPaths().values()) {
            if (item == null || item.getParameters() == null || item.getParameters().isEmpty()) {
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

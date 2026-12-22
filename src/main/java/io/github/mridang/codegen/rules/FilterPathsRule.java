package io.github.mridang.codegen.rules;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Implements a custom rule to filter API paths based on regular expressions.
 * Only paths that match at least one of the provided regex patterns will be kept
 * in the OpenAPI specification. Paths that do not match any pattern are removed.
 * <p>
 * If the OpenAPI object's paths are null or empty there is nothing to filter, and the rule
 * leaves the document as it is.
 */
public class FilterPathsRule implements CustomNormalizationRule {

    /**
     * Applies the rule to filter API paths based on regular expressions.
     *
     * @param openAPI    The OpenAPI object to be modified.
     * @param ruleConfig A map containing the configuration for this rule.
     *                   It expects a key defined by {@code RULE_VALUE_KEY}
     *                   whose value is a comma-separated string of regex patterns.
     * @param logger     A logger instance for logging messages.
     * @throws RuntimeException If no regex patterns are provided in the rule config.
     */
    @Override
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        String regexPatternsString = ruleConfig.get(RULE_VALUE_KEY);
        if (regexPatternsString == null || regexPatternsString.isEmpty()) {
            logger.warn("FILTER_PATHS rule enabled, but no regex value provided. Skipping.");
            return;
        }

        List<String> regexPatterns = Arrays.asList(regexPatternsString.split(","));

        logger.info("Starting FILTER_PATHS rule. Patterns: {}", regexPatterns);

        Paths originalPaths = openAPI.getPaths();
        if (originalPaths == null || originalPaths.isEmpty()) {
            logger.info("The document has no paths, so there is nothing to filter.");
            return;
        }

        // Compiled on first use, in order: a pattern after the first one that matches is never compiled.
        final Pattern[] compiled = new Pattern[regexPatterns.size()];
        Paths newPaths = new Paths();
        for (Map.Entry<String, PathItem> entry : originalPaths.entrySet()) {
            String path = entry.getKey();
            // The 3.2 loader keys a QUERY or custom-method operation by its path and its method (D159).
            String resource = OpenApi32ParserExtension.resourcePath(path);
            PathItem pathItem = entry.getValue();

            boolean matchesAnyRegex = false;
            for (int i = 0; i < compiled.length; i++) {
                if (compiled[i] == null) {
                    compiled[i] = Pattern.compile(regexPatterns.get(i));
                }
                Matcher matcher = compiled[i].matcher(resource);
                if (matcher.find()) {
                    matchesAnyRegex = true;
                    break;
                }
            }

            if (matchesAnyRegex) {
                newPaths.addPathItem(path, pathItem);
                logger.debug("Keeping path '{}' as it matches a regex pattern.", path);
            } else {
                logger.info("Removing path '{}' as it does not match any regex pattern.", path);
            }
        }

        openAPI.setPaths(newPaths);
        logger.info("FILTER_PATHS rule completed.");
    }
}

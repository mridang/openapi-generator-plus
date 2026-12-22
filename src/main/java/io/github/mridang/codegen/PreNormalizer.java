package io.github.mridang.codegen;

import io.github.mridang.codegen.rules.KeepTitledSchemasApartRule;
import io.swagger.v3.oas.models.OpenAPI;
import java.util.Map;

/**
 * The stock normaliser with {@link SpecPreChecks} run first, so the checks see the document
 * before the stock OpenAPI 3.1 rewrite drops keywords from array schemas. Every generator
 * selects it unless the caller names another normaliser class.
 */
public class PreNormalizer extends StableOpenAPINormalizer {

    /**
     * Constructs the normaliser.
     *
     * @param openAPI    The document to normalise.
     * @param inputRules The normaliser rules.
     */
    public PreNormalizer(OpenAPI openAPI, Map<String, String> inputRules) {
        super(openAPI, inputRules);
    }

    @Override
    protected void normalize() {
        SpecPreChecks.run(this.openAPI, LOGGER);
        // The stock 3.1 rewrite turns an anyOf of untyped branches into a composite the
        // generators name "anyOf<>", so it is collapsed to the untyped nullable schema first.
        new io.github.mridang.codegen.rules.CollapseUntypedAnyOfRule()
                .apply(this.openAPI, java.util.Collections.emptyMap(), LOGGER);
        // The stock rewrite empties a oneOf of constants (and drops its type), so the
        // constants become one enum first, or the schema is generated as an empty model.
        new io.github.mridang.codegen.rules.NormalizeConstRule()
                .apply(this.openAPI, java.util.Collections.emptyMap(), LOGGER);
        // Only scalar constants make an enum type; this runs after the constants become enums.
        new io.github.mridang.codegen.rules.DropStructuredEnumRule()
                .apply(this.openAPI, java.util.Collections.emptyMap(), LOGGER);
        super.normalize();
        KeepTitledSchemasApartRule.mark(this.openAPI, LOGGER);
    }
}

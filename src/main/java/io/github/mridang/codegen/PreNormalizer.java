package io.github.mridang.codegen;

import io.github.mridang.codegen.rules.KeepTitledSchemasApartRule;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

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
        // The stock 3.1 rewrite builds a new array schema without the prefixItems, so a tuple becomes
        // its object model first. It comes before the rules below, so they see its positions as well.
        new io.github.mridang.codegen.rules.NormalizePrefixItemsRule()
                .apply(this.openAPI, java.util.Collections.emptyMap(), LOGGER);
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
        SpecWarnings.report(this.openAPI, LOGGER);
        KeepTitledSchemasApartRule.mark(this.openAPI, LOGGER);
    }

    @Override
    protected Filter createFilter(OpenAPI openApi, String filters) {
        return new DeclaredMethodFilter(filters);
    }

    /**
     * The stock {@code FILTER} rule, matching an operation on the method and the path the document
     * declares. The 3.2 loader holds a QUERY operation, or one of {@code additionalOperations}, in
     * the {@code post} field of a path item of its own (D159), so the stock rule would see it as a
     * POST of another path.
     */
    static final class DeclaredMethodFilter extends Filter {

        /**
         * Creates the filter.
         *
         * @param filters the value of the {@code FILTER} rule
         */
        DeclaredMethodFilter(String filters) {
            super(filters);
        }

        @Override
        public void apply(String path, PathItem pathItem, Map<String, Function<PathItem, Operation>> methods) {
            String declared = OpenApi32ParserExtension.declaredMethod(pathItem.getPost());
            if (declared == null) {
                super.apply(path, pathItem, methods);
                return;
            }
            // A method is written as declared or, like the fixed methods, in lower case.
            String name = methodFilters.contains(declared) ? declared : declared.toLowerCase(Locale.ROOT);
            super.apply(OpenApi32ParserExtension.resourcePath(path), pathItem, Map.of(name, PathItem::getPost));
        }
    }
}

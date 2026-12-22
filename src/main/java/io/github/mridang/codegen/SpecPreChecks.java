package io.github.mridang.codegen;

import io.github.mridang.codegen.rules.BinaryContentRule;
import io.github.mridang.codegen.rules.ComposeReferenceSiblingsRule;
import io.github.mridang.codegen.rules.DropEmptyPropertyNamesRule;
import io.github.mridang.codegen.rules.DropScalarPropertiesRule;
import io.github.mridang.codegen.rules.HoistDefsRule;
import io.github.mridang.codegen.rules.HoistNestedAllOfObjectsRule;
import io.github.mridang.codegen.rules.InlineDeepReferencesRule;
import io.github.mridang.codegen.rules.MergeConditionalPropertiesRule;
import io.github.mridang.codegen.rules.NormalizeDiscriminatedBasesRule;
import io.github.mridang.codegen.rules.NormalizePrefixItemsRule;
import io.github.mridang.codegen.rules.NormalizeUnevaluatedPropertiesRule;
import io.github.mridang.codegen.rules.StreamedMediaTypeRule;
import io.github.mridang.codegen.rules.UnwrapAnnotatedInlineSchemaRule;
import io.github.mridang.codegen.rules.WarnUnsupportedKeywordsRule;
import io.swagger.v3.oas.models.OpenAPI;
import java.util.Collections;
import org.slf4j.Logger;

/**
 * The passes that must see the document as the parser left it, before the stock OpenAPI 3.1
 * normaliser rewrites it: the stock normaliser rebuilds every array schema and drops
 * {@code contains}, {@code minContains}, {@code maxContains} and {@code unevaluatedItems}, so
 * their warnings would never be logged, and the {@code $defs} hoist must run before anything
 * resolves a reference, and the properties of {@code then} and {@code else} are merged before
 * the inline model resolver names the inline schemas. {@link PreNormalizer} runs them first; the generator runs them again in
 * {@code preprocessOpenAPI} only when the normaliser did not (it is switched off, or the strict
 * check failed inside it, where the generator swallows the exception).
 */
public final class SpecPreChecks {

    private static final String DONE = "x-codegen-plus-prechecked";

    private SpecPreChecks() {}

    /** Hoists {@code $defs}, resolves references into components, drops unnamed properties and warns about the unsupported keywords, once per document. */
    public static void run(OpenAPI openAPI, Logger logger) {
        if (openAPI.getExtensions() != null && openAPI.getExtensions().containsKey(DONE)) {
            return;
        }
        new HoistDefsRule().apply(openAPI, Collections.emptyMap(), logger);
        new InlineDeepReferencesRule().apply(openAPI, Collections.emptyMap(), logger);
        // A $ref whose neighbours shape the value becomes an allOf before any rule skips it as a $ref.
        new ComposeReferenceSiblingsRule().apply(openAPI, Collections.emptyMap(), logger);
        new NormalizeUnevaluatedPropertiesRule().apply(openAPI, Collections.emptyMap(), logger);
        new BinaryContentRule().apply(openAPI, Collections.emptyMap(), logger);
        new DropEmptyPropertyNamesRule().apply(openAPI, Collections.emptyMap(), logger);
        new HoistNestedAllOfObjectsRule().apply(openAPI, Collections.emptyMap(), logger);
        new MergeConditionalPropertiesRule().apply(openAPI, Collections.emptyMap(), logger);
        // Both run before the stock normaliser and its inline model resolver, which name a model
        // for every schema that looks like one.
        new DropScalarPropertiesRule().apply(openAPI, Collections.emptyMap(), logger);
        new UnwrapAnnotatedInlineSchemaRule().apply(openAPI, Collections.emptyMap(), logger);
        new NormalizeDiscriminatedBasesRule().apply(openAPI, Collections.emptyMap(), logger);
        // The stock normaliser drops prefixItems, and only a component or its property is read back
        // from the document as written, so every other tuple becomes its object model here (#679).
        NormalizePrefixItemsRule.nested().apply(openAPI, Collections.emptyMap(), logger);
        StreamedMediaTypeRule.check(openAPI, logger);
        WarnUnsupportedKeywordsRule.check(openAPI, logger);
        openAPI.addExtension(DONE, true);
    }

    /** Removes the marker {@link #run} leaves, so it never reaches a template. */
    public static void clear(OpenAPI openAPI) {
        if (openAPI.getExtensions() != null) {
            openAPI.getExtensions().remove(DONE);
            if (openAPI.getExtensions().isEmpty()) {
                openAPI.setExtensions(null);
            }
        }
    }
}

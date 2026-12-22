package org.openapitools.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.mridang.codegen.generators.files.GenerationPool;
import io.swagger.v3.oas.models.media.StringSchema;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PropertyCacheTest {

    @Test
    @DisplayName("a thread finds the properties it built, and emptying its cache leaves the others alone")
    void eachThreadHasItsOwnCache() {
        final DefaultCodegen codegen = new DefaultCodegen();
        PropertyCache.keepPerThread(codegen);
        final StringSchema schema = new StringSchema();
        final CodegenProperty mine = codegen.fromProperty("name", schema);
        assertSame(mine, codegen.fromProperty("name", schema));
        final CodegenProperty theirs = GenerationPool.shared().start(() -> {
            final CodegenProperty built = codegen.fromProperty("name", schema);
            PropertyCache.clear(codegen);
            return built;
        }).get();
        assertNotSame(mine, theirs);
        assertEquals(mine, theirs);
        assertSame(mine, codegen.fromProperty("name", schema));
        PropertyCache.clear(codegen);
        assertNotSame(mine, codegen.fromProperty("name", schema));
    }
}

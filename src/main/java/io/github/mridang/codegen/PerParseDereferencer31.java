package io.github.mridang.codegen;

import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.reference.DereferencerContext;
import io.swagger.v3.parser.reference.OpenAPIDereferencer;
import io.swagger.v3.parser.reference.OpenAPIDereferencer31;
import java.util.Iterator;

/**
 * Keeps two OpenAPI 3.1 documents that are read at the same time apart.
 *
 * <p>swagger-parser holds one {@link OpenAPIDereferencer31} for the whole JVM, and that object
 * keeps the document it is working on in a field. Two parses that overlap therefore hand one
 * caller the other caller's document, and a generator then writes the wrong SDK without any
 * error. The parser puts a dereferencer registered as a service ahead of its own, so this one takes
 * every 3.1 document and gives each parse a fresh stock dereferencer.
 *
 * <p>It is also the first place of this generator that every 3.1 document passes, whatever started
 * the read, so it does two more things. It keeps the authorisation a URL was read with, for the
 * readers of the document as written. And it reads a document again whose messages come from
 * constructs that OpenAPI 3.1 allows and the stock reader refuses.
 */
public final class PerParseDereferencer31 extends OpenAPIDereferencer31 {

    @Override
    public void dereference(DereferencerContext context, Iterator<OpenAPIDereferencer> chain) {
        final String location = context.getRootUri();
        if (location != null) {
            SpecDocuments.remember(location, context.getAuths());
            final SwaggerParseResult result = context.getSwaggerParseResult();
            if (!result.getMessages().isEmpty()) {
                final SwaggerParseResult second = OpenApi32ParserExtension.reread31(
                        location, context.getAuths(), context.getParseOptions());
                if (second != null && second.getOpenAPI() != null) {
                    result.setOpenAPI(second.getOpenAPI());
                    result.setMessages(second.getMessages());
                    return;
                }
            }
        }
        new OpenAPIDereferencer31().dereference(context, chain);
    }
}

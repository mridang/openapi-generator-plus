package io.github.mridang.codegen;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.swagger.v3.parser.core.models.AuthorizationValue;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.reference.DereferencerContext;
import io.swagger.v3.parser.reference.OpenAPIDereferencer;
import io.swagger.v3.parser.reference.OpenAPIDereferencer31;
import io.swagger.v3.parser.reference.OpenAPI31Traverser;
import io.swagger.v3.parser.reference.Reference;
import io.swagger.v3.parser.reference.ReferenceVisitor;
import io.swagger.v3.parser.reference.Traverser;
import io.swagger.v3.parser.urlresolver.PermittedUrlsChecker;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;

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
        (location != null && SpecDocuments.given(location) != null ? new InMemory() : new OpenAPIDereferencer31())
                .dereference(context, chain);
    }

    /** The stock visitor reads the document again to resolve the references in it; this one finds it in memory. */
    private static final class InMemory extends OpenAPIDereferencer31 {

        @Override
        public ReferenceVisitor buildReferenceVisitorWithContext(
                DereferencerContext context, Reference reference, Traverser traverser) {
            if (!(traverser instanceof OpenAPI31Traverser stock)) {
                throw new IllegalArgumentException("Not the traverser of an OpenAPI 3.1 document: " + traverser);
            }
            return new ReferenceVisitor(reference, stock, new HashSet<>(), new HashMap<>(), context) {
                @Override
                @SuppressFBWarnings(
                        value = "THROWS_METHOD_THROWS_CLAUSE_BASIC_EXCEPTION",
                        justification = "The method of the stock visitor declares it")
                public String readURI(String absoluteUri, List<AuthorizationValue> auths,
                        PermittedUrlsChecker permitted) throws Exception {
                    final byte[] given = SpecDocuments.given(absoluteUri);
                    return given == null ? super.readURI(absoluteUri, auths, permitted)
                            : new String(given, StandardCharsets.UTF_8);
                }
            };
        }
    }
}

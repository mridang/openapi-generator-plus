package io.github.mridang.codegen;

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
 */
public final class PerParseDereferencer31 extends OpenAPIDereferencer31 {

    @Override
    public void dereference(DereferencerContext context, Iterator<OpenAPIDereferencer> chain) {
        new OpenAPIDereferencer31().dereference(context, chain);
    }
}

package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.openapitools.codegen.CodegenModel;

/**
 * What the logicless enum templates read for one decided enum: a model of its own, or one a model's
 * property declares, which is documented with the text of that model.
 */
public final class RustEnumView {

    private final DecidedModel decided;
    private final CodegenModel model;
    private final DocText docText;

    RustEnumView(DecidedModel decided, CodegenModel model, DocText docText) {
        this.decided = decided;
        this.model = model;
        this.docText = docText;
    }

    public String typeName() {
        return decided.typeName();
    }

    public String rawType() {
        return RustTexts.text(decided.rawType());
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided, this);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(decided, this);
    }

    public boolean rawForm() {
        return !decided.integerEnum() && !decided.stringValued();
    }

    public boolean stringForm() {
        return !decided.integerEnum() && decided.stringValued();
    }

    /** The property that declares the enum, when a property does. */
    public List<String> declaringFields() {
        final String field = decided.declaringField();
        return OptionalBlock.of(OptionalBlock.isSet(field) ? field : null);
    }


    /** The first doc line of the enum: its description, or the sentence that stands for one. */
    public String enumDoc() {
        return OptionalBlock.isSet(model.description) ? docText.comment(RustTexts.text(model.description))
                : decided.fallbackDoc(decided.typeName());
    }

    /** The first doc line of an enum no property declares; a declared one is documented by its property. */
    public List<String> standaloneDocs() {
        return OptionalBlock.isSet(decided.declaringField()) ? List.of() : List.of(enumDoc());
    }

    /** The members, each with its doc line, and the first marked as the default. */
    public List<Map<String, Object>> members() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedModel.Member member : decided.members()) {
            rows.add(member(member.name(), member.literal(), member.doc(), rows.isEmpty(), docText));
        }
        return rows;
    }

    static Map<String, Object> member(String name, String literal, @javax.annotation.Nullable String doc,
            boolean first, DocText docText) {
        final Map<String, Object> row = new HashMap<>();
        row.put("name", name);
        row.put("literal", literal);
        row.put("doc", OptionalBlock.isSet(doc) ? docText.line(RustTexts.text(doc))
                : DecidedModel.Member.fallbackDoc(literal));
        row.put("defaultAttributes", OptionalBlock.when(first));
        return row;
    }
}

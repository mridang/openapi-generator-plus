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

    public String classname() {
        return RustTexts.text(model.classname);
    }

    public String rawType() {
        return RustTexts.text(decided.rawType());
    }

    public List<Boolean> integerForm() {
        return OptionalBlock.when(decided.integerEnum());
    }

    public List<Boolean> rawForm() {
        return OptionalBlock.when(!decided.integerEnum() && !decided.stringValued());
    }

    public List<Boolean> stringForm() {
        return OptionalBlock.when(!decided.integerEnum() && decided.stringValued());
    }

    /** The property that declares the enum, when a property does. */
    public List<String> declaringFields() {
        final String field = decided.declaringField();
        return OptionalBlock.of(RustTexts.given(field) ? field : null);
    }

    public List<Boolean> standalone() {
        return OptionalBlock.when(!RustTexts.given(decided.declaringField()));
    }

    public List<String> descriptions() {
        return OptionalBlock.of(
                RustTexts.given(model.description) ? docText.comment(RustTexts.text(model.description)) : null);
    }

    public List<Boolean> undescribed() {
        return OptionalBlock.when(!RustTexts.given(model.description));
    }

    /** The description of an enum no property declares; a declared one is documented by its property. */
    public List<String> standaloneDescriptions() {
        return RustTexts.given(decided.declaringField()) ? List.of() : descriptions();
    }

    public List<Boolean> standaloneUndescribed() {
        return OptionalBlock.when(
                !RustTexts.given(decided.declaringField()) && !RustTexts.given(model.description));
    }

    /** The members, each with its doc line or none, and the first marked as the default. */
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
        row.put("docs", OptionalBlock.of(RustTexts.given(doc) ? docText.line(RustTexts.text(doc)) : null));
        row.put("undocumented", OptionalBlock.when(!RustTexts.given(doc)));
        row.put("defaulted", OptionalBlock.when(first));
        return row;
    }
}

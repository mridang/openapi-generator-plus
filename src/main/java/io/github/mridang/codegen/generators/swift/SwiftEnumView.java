package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/** One Swift enum, top-level or nested in a model, as the logicless enum template prints it. */
public final class SwiftEnumView {

    private final DecidedModel model;
    private final UnaryOperator<String> line;

    SwiftEnumView(DecidedModel model, UnaryOperator<String> line) {
        this.model = model;
        this.line = line;
    }

    /** The name of the enum. */
    public String typeName() {
        return model.typeName();
    }

    /** The property the enum is declared for. */
    public String declaringField() {
        return Objects.toString(model.declaringField(), "");
    }

    /** The raw value type, when Swift has one for the values. */
    public List<String> rawTypes() {
        return OptionalBlock.of(model.booleanValued() ? null : model.rawType());
    }

    /** One item when the values are booleans, which have no raw value type. */
    public List<Boolean> booleans() {
        return OptionalBlock.when(model.booleanValued());
    }

    /** The members of the enum. */
    public List<Map<String, Object>> members() {
        final List<Map<String, Object>> members = new ArrayList<>();
        for (final DecidedModel.Member member : model.members()) {
            members.add(member(member.name(), member.literal(), member.doc(), model.booleanValued(), line));
        }
        return members;
    }

    static Map<String, Object> member(
            String name,
            String literal,
            @javax.annotation.Nullable String doc,
            boolean booleanValued,
            UnaryOperator<String> line) {
        return Map.of(
                "name", name,
                "literal", Objects.toString(literal, ""),
                "docs", OptionalBlock.of(doc == null || doc.isEmpty() ? null : line.apply(doc)),
                "rawValues", OptionalBlock.when(!booleanValued));
    }
}

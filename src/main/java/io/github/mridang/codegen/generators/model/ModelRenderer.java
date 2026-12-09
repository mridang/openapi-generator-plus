package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * Applies one {@link ModelDescriptor} to a checked graph and its decisions, and returns the
 * {@link DecidedModel} of each model. The output is a pure function of its inputs, so every part of
 * it is an exact string a unit test can assert. The renderer decides no name and no presence; it
 * only spells what the descriptor and the decisions say.
 */
public final class ModelRenderer {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final String HOLE = "{0}";

    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;

    private ModelRenderer(ModelDecisions decisions, ModelDescriptor descriptor) {
        this.decisions = decisions;
        this.descriptor = descriptor;
    }

    /** Renders every model of {@code graph}, in canonical id order. */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor) {
        ModelRenderer r = new ModelRenderer(decisions, descriptor);
        Map<ModelId, DecidedModel> out = new LinkedHashMap<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            out.put(e.getKey(), r.model(e.getKey(), e.getValue()));
        }
        return out;
    }

    private DecidedModel model(ModelId id, Model m) {
        Set<String> printed = new TreeSet<>();
        List<DecidedModel.Field> fields = new ArrayList<>();
        List<DecidedModel.Member> members = new ArrayList<>();
        List<DecidedModel.Variant> variants = new ArrayList<>();
        String parent = null;
        String discriminator = null;
        String additional = null;
        String defaultText = null;
        DecidedModel.Kind kind;
        String form;
        if (m instanceof ObjectModel) {
            ObjectModel o = (ObjectModel) m;
            kind = DecidedModel.Kind.OBJECT;
            form = descriptor.objectForm().name();
            discriminator = o.discriminator();
            if (o.parent() != null) {
                parent = decisions.typeName(o.parent());
            }
            if (o.additionalProperties() != null) {
                additional = typeText(o.additionalProperties());
                printed.add(additional);
            }
            for (int i = 0; i < o.fields().size(); i++) {
                fields.add(field(id, i, o.fields().get(i), printed));
            }
        } else if (m instanceof EnumModel) {
            EnumModel en = (EnumModel) m;
            kind = DecidedModel.Kind.ENUM;
            form = descriptor.enumForm().name();
            if (en.defaultValue() != null) {
                defaultText = literal(en.defaultValue());
            }
            printed.add(literalPattern(en.rawKind()));
            for (int i = 0; i < en.members().size(); i++) {
                Model.Member member = en.members().get(i);
                members.add(new DecidedModel.Member(decisions.memberName(id, i),
                        memberLiteral(en.rawKind(), member.wireValue()), member.doc()));
            }
        } else {
            UnionModel u = (UnionModel) m;
            kind = DecidedModel.Kind.UNION;
            form = descriptor.unionForm().name();
            discriminator = u.discriminator();
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                String type = boxedText(typeText(v.type()), decisions.boxedVariant(id, i), id + " variant " + i);
                printed.add(type);
                variants.add(new DecidedModel.Variant(decisions.variantName(id, i), v.wireName(),
                        v.discriminatorValue(), type));
            }
        }
        String fileName = decisions.fileName(id);
        String rawType = m instanceof EnumModel ? rawTypeText(((EnumModel) m).rawKind()) : null;
        return new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form,
                m.doc(), parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, rawType);
    }

    /** The descriptor's enum raw type text for a raw kind. */
    private String rawTypeText(Literal.Kind kind) {
        switch (kind) {
            case BOOL:
                return descriptor.enumRawText(TypeNode.ScalarKind.BOOL);
            case INT32:
                return descriptor.enumRawText(TypeNode.ScalarKind.INT32);
            case INT64:
                return descriptor.enumRawText(TypeNode.ScalarKind.INT64);
            case FLOAT64:
                return descriptor.enumRawText(TypeNode.ScalarKind.FLOAT64);
            case DECIMAL:
                return descriptor.enumRawText(TypeNode.ScalarKind.DECIMAL);
            default:
                return descriptor.enumRawText(TypeNode.ScalarKind.STRING);
        }
    }

    private DecidedModel.Field field(ModelId owner, int index, Model.Field f, Set<String> printed) {
        String type = fieldType(owner, index, f);
        printed.add(type);
        String def = null;
        if (f.defaultValue() != null) {
            def = literal(f.defaultValue());
            printed.add(literalPattern(f.defaultValue().kind()));
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        return new DecidedModel.Field(decisions.fieldName(owner, index), f.wireName(), type,
                cell.marker(), def, decisions.boxed(owner, index), f.readOnly(), f.writeOnly(), f.doc());
    }

    /** Wraps a boxed recursive edge in the descriptor's boxing pattern; the language must box it. */
    private String boxedText(String base, boolean boxed, String what) {
        if (!boxed) {
            return base;
        }
        if (descriptor.boxing() != Boxing.INDIRECTION || descriptor.boxingPattern() == null) {
            throw new IllegalStateException(what + " is boxed, which the language does not box");
        }
        return descriptor.boxingPattern().replace(HOLE, base);
    }

    /**
     * The printed type of a field. The boxing is applied first, so the boxed text is innermost. A
     * nilable container uses the descriptor's container pattern; otherwise the presence cell wraps
     * the text, unless the cell skips an indirection the boxing already made.
     */
    private String fieldType(ModelId owner, int index, Model.Field f) {
        boolean boxed = decisions.boxed(owner, index);
        String base = boxedText(typeText(f.type()), boxed, owner + " field " + index);
        boolean container = f.type() instanceof TypeNode.ListOf || f.type() instanceof TypeNode.MapOf;
        if (container && descriptor.nilableContainers()) {
            return descriptor.ifNilableContainer(f.presence()).replace(HOLE, base);
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        if (boxed && cell.ifIndirect() == IfIndirect.SKIP) {
            return base;
        }
        return cell.type().replace(HOLE, base);
    }

    /** The printed type of a type node, without any presence cell. */
    String typeText(TypeNode t) {
        if (t instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) t;
            String unformatted = descriptor.unformattedInteger();
            if (s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null) {
                return unformatted;
            }
            String unformattedNumber = descriptor.unformattedNumber();
            if (s.origin() == TypeNode.Origin.UNFORMATTED_NUMBER && unformattedNumber != null) {
                return unformattedNumber;
            }
            return descriptor.scalarText(s.kind());
        }
        if (t instanceof TypeNode.ListOf) {
            TypeNode.ListOf list = (TypeNode.ListOf) t;
            String pattern = list.unique() && descriptor.setPattern() != null
                    ? descriptor.setPattern() : descriptor.listPattern();
            return pattern.replace(HOLE, typeText(list.item()));
        }
        if (t instanceof TypeNode.MapOf) {
            return descriptor.mapPattern().replace(HOLE, typeText(((TypeNode.MapOf) t).value()));
        }
        return decisions.typeName(((TypeNode.Ref) t).target());
    }

    /** The pattern of a literal kind. Its identifiers are imports; its value is data and is not. */
    private String literalPattern(Literal.Kind kind) {
        String pattern = descriptor.literal(kind);
        if (pattern == null) {
            throw new IllegalStateException(descriptor.language() + " has no literal pattern for " + kind);
        }
        return pattern;
    }

    private String literal(Literal lit) {
        String value = lit.kind() == Literal.Kind.STRING ? escape(lit.value()) : lit.value();
        return literalPattern(lit.kind()).replace(HOLE, value);
    }

    /**
     * The literal of one enum member. A text value escapes the backslash, then CR, LF and TAB when
     * the descriptor escapes control characters, then the quote its pattern wraps it in
     * ({@code o'clock} is {@code 'o\\'clock'}).
     */
    private String memberLiteral(Literal.Kind kind, String wire) {
        String pattern = literalPattern(kind);
        int hole = pattern.indexOf(HOLE);
        if (kind != Literal.Kind.STRING || hole <= 0) {
            return pattern.replace(HOLE, wire);
        }
        String quote = pattern.substring(hole - 1, hole);
        String body = wire.replace("\\", "\\\\");
        if (descriptor.escapesControlCharacters()) {
            body = body.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t");
        }
        return pattern.replace(HOLE, body.replace(quote, "\\" + quote));
    }

    /** Escapes a string for a double-quoted literal: a backslash and a quote are the only cases. */
    static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String path(String fileName) {
        String file = descriptor.file().replace("{Name}", fileName);
        return descriptor.dir().isEmpty() ? file : descriptor.dir() + "/" + file;
    }

    /** The imports are the descriptor's import for each identifier printed in the file. */
    private Set<String> imports(Set<String> printed) {
        Set<String> out = new TreeSet<>();
        for (String text : printed) {
            Matcher m = IDENTIFIER.matcher(text);
            while (m.find()) {
                String name = descriptor.importFor().get(m.group());
                if (name != null) {
                    out.add(name);
                }
            }
        }
        return out;
    }
}

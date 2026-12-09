package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The invariants of section "Invariants" of the shared design, checked on every generation. Each
 * violation names the model it concerns. A violation fails generation; it is never logged and
 * skipped. I12 (determinism) is a property of two runs and is checked by the caller's tests, and
 * I13 holds by construction because the resolver adds a diagnostic for every skipped construct.
 */
public final class ModelInvariants {

    private static final Pattern NAME = Pattern.compile("[A-Za-z_`][A-Za-z0-9_.`]*");

    private ModelInvariants() {
    }

    /** Returns every violation, in model order. An empty list means the graph is valid. */
    public static List<String> violations(ModelGraph graph, ModelDecisions decisions, ModelDescriptor d) {
        List<String> out = new ArrayList<>();
        checkReferences(graph, out);
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            ModelId id = e.getKey();
            Model m = e.getValue();
            checkName(id, decisions.typeName(id), "type", d, out);
            checkName(id, decisions.fileName(id), "file", d, out);
            if (m instanceof ObjectModel) {
                checkObject(graph, decisions, d, (ObjectModel) m, out);
            } else if (m instanceof EnumModel) {
                checkEnum(decisions, d, (EnumModel) m, out);
            } else if (m instanceof UnionModel) {
                checkUnion(decisions, d, (UnionModel) m, out);
            }
            checkCapabilities(decisions, d, m, out);
        }
        checkUniqueTypeNames(graph, decisions, d, out);
        checkBoxing(graph, decisions, d, out);
        return out;
    }

    /** Throws when any invariant is violated, naming the first violations. */
    public static void check(ModelGraph graph, ModelDecisions decisions, ModelDescriptor d) {
        List<String> found = violations(graph, decisions, d);
        if (!found.isEmpty()) {
            throw new IllegalStateException(d.language() + " model generation failed: " + found);
        }
    }

    /** I1: every reference, parent and variant type names a declared model. */
    private static void checkReferences(ModelGraph graph, List<String> out) {
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            for (TypeNode t : typesOf(e.getValue())) {
                for (ModelId target : refsOf(t)) {
                    if (!graph.models().containsKey(target)) {
                        out.add("I1 " + e.getKey() + " refers to undeclared model " + target);
                    }
                }
            }
            if (e.getValue() instanceof ObjectModel && ((ObjectModel) e.getValue()).parent() != null) {
                ModelId parent = ((ObjectModel) e.getValue()).parent();
                if (!graph.models().containsKey(parent)) {
                    out.add("I1 " + e.getKey() + " has undeclared parent " + parent);
                }
            }
        }
    }

    /** A file name in kebab case keeps the hyphens its casing writes. */
    private static final Pattern KEBAB_FILE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]*");
    /** The identifier kind a name of the given description is cased and escaped as. */
    private static ModelDescriptor.CasingKind casingOf(String kind) {
        switch (kind) {
            case "field":
                return ModelDescriptor.CasingKind.FIELD;
            case "member":
                return ModelDescriptor.CasingKind.ENUM_MEMBER;
            case "file":
                return ModelDescriptor.CasingKind.FILE;
            default:
                return ModelDescriptor.CasingKind.TYPE;
        }
    }

    private static void checkName(ModelId id, String name, String kind, ModelDescriptor d, List<String> out) {
        if (name == null || name.isEmpty()) {
            out.add("I2 " + id + " has an empty " + kind + " name");
            return;
        }
        final boolean kebabFile = "file".equals(kind)
                && d.casing(ModelDescriptor.CasingKind.FILE) == io.github.mridang.codegen.generators.NamingConvention.KEBAB_CASE;
        if (!(kebabFile ? KEBAB_FILE_NAME : NAME).matcher(name).matches()) {
            out.add("I2 " + id + " has an invalid " + kind + " name " + name);
        }
        if (Character.isDigit(name.charAt(0))) {
            out.add("I2 " + id + " has a " + kind + " name that starts with a digit: " + name);
        }
        ModelDescriptor.CasingKind casing = casingOf(kind);
        if (d.escapes(casing) && d.reserved(casing).contains(name)) {
            out.add("I2 " + id + " has a reserved " + kind + " name " + name);
        }
        if (name.length() > d.maxLength()) {
            out.add("I2 " + id + " has a " + kind + " name longer than " + d.maxLength() + ": " + name);
        }
        if ("type".equals(kind) && d.shadowedBuiltins().containsKey(name)) {
            out.add("I3 " + id + " uses the shadowed built-in " + name + " unqualified");
        }
    }

    /** I3: type names and file names are unique within the whole set (file names ignore case when needed). */
    private static void checkUniqueTypeNames(ModelGraph graph, ModelDecisions decisions, ModelDescriptor d,
            List<String> out) {
        Set<String> types = new HashSet<>();
        Set<String> files = new HashSet<>();
        for (ModelId id : graph.models().keySet()) {
            if (!types.add(decisions.typeName(id))) {
                out.add("I3 type name " + decisions.typeName(id) + " is used by more than one model");
            }
            String file = d.caseSensitiveFiles() ? decisions.fileName(id)
                    : decisions.fileName(id).toLowerCase(Locale.ROOT);
            if (!files.add(file)) {
                out.add("I3 file name " + decisions.fileName(id) + " is used by more than one model");
            }
        }
    }

    private static void checkObject(ModelGraph graph, ModelDecisions decisions, ModelDescriptor d,
            ObjectModel m, List<String> out) {
        Set<String> names = new HashSet<>();
        List<Model.Field> fields = m.fields();
        for (int i = 0; i < fields.size(); i++) {
            Model.Field f = fields.get(i);
            String name = decisions.fieldName(m.id(), i);
            checkName(m.id(), name, "field", d, out);
            if (!names.add(name)) {
                out.add("I3 " + m.id() + " has two fields named " + name);
            }
            if (f.defaultValue() != null) {
                checkDefault(graph, m.id(), f, out);
            }
        }
        if (m.parent() != null) {
            checkParent(graph, m, out);
        }
    }

    /** I4: a default's kind matches its field's type, and an enum default is a member. */
    private static void checkDefault(ModelGraph graph, ModelId owner, Model.Field f, List<String> out) {
        Literal lit = f.defaultValue();
        if (lit != null && !defaultFits(graph, f.type(), lit)) {
            out.add("I4 " + owner + "." + f.wireName() + " has a default of kind " + lit.kind()
                    + " that does not match its type");
        }
    }

    /** Whether a literal is a legal value of a type: a null, a scalar, an enum member, or a container of them. */
    private static boolean defaultFits(ModelGraph graph, TypeNode type, Literal lit) {
        switch (lit.kind()) {
            case NULL:
                return true;
            case LIST:
            case SET:
                if (!(type instanceof TypeNode.ListOf)) {
                    return false;
                }
                for (Literal item : lit.items()) {
                    if (!defaultFits(graph, ((TypeNode.ListOf) type).item(), item)) {
                        return false;
                    }
                }
                return true;
            case MAP:
                if (!(type instanceof TypeNode.MapOf)) {
                    return false;
                }
                for (Literal value : lit.entries().values()) {
                    if (!defaultFits(graph, ((TypeNode.MapOf) type).value(), value)) {
                        return false;
                    }
                }
                return true;
            case UNION: {
                Model target = type instanceof TypeNode.Ref ? graph.models().get(((TypeNode.Ref) type).target()) : null;
                int branch = Integer.parseInt(lit.value());
                return target instanceof UnionModel && branch < ((UnionModel) target).variants().size()
                        && defaultFits(graph, ((UnionModel) target).variants().get(branch).type(), lit.items().get(0));
            }
            case MODEL: {
                Model target = type instanceof TypeNode.Ref ? graph.models().get(((TypeNode.Ref) type).target()) : null;
                if (!(target instanceof ObjectModel)) {
                    return false;
                }
                for (Map.Entry<String, Literal> entry : lit.entries().entrySet()) {
                    Model.Field field = null;
                    for (Model.Field candidate : ((ObjectModel) target).fields()) {
                        if (candidate.wireName().equals(entry.getKey())) {
                            field = candidate;
                        }
                    }
                    if (field == null || !defaultFits(graph, field.type(), entry.getValue())) {
                        return false;
                    }
                }
                return true;
            }
            default:
                break;
        }
        Literal.Kind expected = null;
        if (type instanceof TypeNode.Scalar) {
            expected = Literal.forScalar(((TypeNode.Scalar) type).kind()).orElse(null);
        } else if (type instanceof TypeNode.Ref) {
            Model target = graph.models().get(((TypeNode.Ref) type).target());
            if (target instanceof EnumModel) {
                EnumModel en = (EnumModel) target;
                expected = en.rawKind();
                if (!memberValues(en).contains(lit.value())) {
                    return false;
                }
            }
        }
        return expected != null && expected == lit.kind() && Literal.fits(lit.kind(), lit.value());
    }

    private static Set<String> memberValues(EnumModel en) {
        Set<String> values = new HashSet<>();
        for (Model.Member mem : en.members()) {
            values.add(mem.wireValue());
        }
        return values;
    }

    private static void checkParent(ModelGraph graph, ObjectModel m, List<String> out) {
        Model parent = graph.models().get(m.parent());
        if (!(parent instanceof ObjectModel) || ((ObjectModel) parent).discriminator() == null) {
            out.add("I7 " + m.id() + " inherits from " + m.parent() + ", which is not an object with a discriminator");
        }
        if (inheritanceCycles(graph, m)) {
            out.add("I7 " + m.id() + " inherits through a cycle of parents");
        }
        for (Model candidate : graph.models().values()) {
            if (candidate instanceof UnionModel) {
                for (Model.Variant v : ((UnionModel) candidate).variants()) {
                    if (refsOf(v.type()).contains(m.parent())) {
                        out.add("I7 " + m.parent() + " is a union variant and cannot be a parent (S4)");
                    }
                }
            }
        }
    }

    /** I8: members exist, are unique by name and by wire value, and the raw kind follows the members. */
    private static void checkEnum(ModelDecisions decisions, ModelDescriptor d, EnumModel en, List<String> out) {
        if (en.members().isEmpty()) {
            out.add("I8 " + en.id() + " has no members");
        }
        Set<String> wires = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < en.members().size(); i++) {
            if (!wires.add(en.members().get(i).wireValue())) {
                out.add("I8 " + en.id() + " has two members with the wire value " + en.members().get(i).wireValue());
            }
            String name = decisions.memberName(en.id(), i);
            checkName(en.id(), name, "member", d, out);
            if (!names.add(name)) {
                out.add("I8 " + en.id() + " has two members named " + name);
            }
        }
        for (Model.Member member : en.members()) {
            if (!Literal.fits(en.rawKind(), member.wireValue())) {
                out.add("I8 " + en.id() + " has a raw kind that does not follow its members");
                break;
            }
        }
        if (en.defaultValue() != null && (en.defaultValue().kind() != en.rawKind()
                || !memberValues(en).contains(en.defaultValue().value()))) {
            out.add("I4 " + en.id() + " has a default that is not one of its members");
        }
    }

    /** I9: variants exist, are unique by name, and discriminator values are unique. */
    private static void checkUnion(ModelDecisions decisions, ModelDescriptor d, UnionModel u, List<String> out) {
        if (u.variants().isEmpty()) {
            out.add("I9 " + u.id() + " has no variants");
        }
        Set<String> names = new HashSet<>();
        Set<String> values = new HashSet<>();
        for (int i = 0; i < u.variants().size(); i++) {
            Model.Variant v = u.variants().get(i);
            String name = decisions.variantName(u.id(), i);
            checkName(u.id(), name, "variant", d, out);
            if (!names.add(name)) {
                out.add("I9 " + u.id() + " has two variants named " + name);
            }
            if (v.discriminatorValue() != null && !values.add(v.discriminatorValue())) {
                out.add("I9 " + u.id() + " has two variants with the discriminator value " + v.discriminatorValue());
            }
        }
    }

    /** I5: a model derives a trait only when every type it reaches derives it too. */
    private static void checkCapabilities(ModelDecisions decisions, ModelDescriptor d, Model m, List<String> out) {
        if (decisions.equatable(m.id()) && d.equality() == ModelDescriptor.Equality.NONE) {
            out.add("I5 " + m.id() + " derives equality, which the language cannot express");
        }
        if (decisions.hashable(m.id()) && d.hashing() == ModelDescriptor.Hashing.NONE) {
            out.add("I5 " + m.id() + " derives hashing, which the language cannot express");
        }
        for (ModelId target : reachedRefs(m)) {
            if (decisions.equatable(m.id()) && !decisions.equatable(target)) {
                out.add("I5 " + m.id() + " derives equality but reaches " + target + ", which does not");
            }
            if (decisions.hashable(m.id()) && !decisions.hashable(target)) {
                out.add("I5 " + m.id() + " derives hashing but reaches " + target + ", which does not");
            }
        }
    }

    /**
     * I6: a recursive direct edge is boxed exactly when the language boxes it. The edges are the
     * object fields and the union variants that are direct references, so a cycle through a union
     * (object to union to object) is checked the same way as a cycle of fields.
     */
    private static void checkBoxing(ModelGraph graph, ModelDecisions decisions, ModelDescriptor d, List<String> out) {
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            ModelId owner = e.getKey();
            if (e.getValue() instanceof ObjectModel) {
                List<Model.Field> fields = ((ObjectModel) e.getValue()).fields();
                for (int i = 0; i < fields.size(); i++) {
                    if (fields.get(i).type() instanceof TypeNode.Ref) {
                        ModelId target = ((TypeNode.Ref) fields.get(i).type()).target();
                        checkEdge(graph, d, owner + "." + fields.get(i).wireName(), target, owner,
                                decisions.boxed(owner, i), out);
                    }
                }
            } else if (e.getValue() instanceof UnionModel) {
                List<Model.Variant> variants = ((UnionModel) e.getValue()).variants();
                for (int i = 0; i < variants.size(); i++) {
                    if (variants.get(i).type() instanceof TypeNode.Ref) {
                        ModelId target = ((TypeNode.Ref) variants.get(i).type()).target();
                        checkEdge(graph, d, owner + " variant " + variants.get(i).wireName(), target, owner,
                                decisions.boxedVariant(owner, i), out);
                    }
                }
            }
        }
    }

    private static void checkEdge(ModelGraph graph, ModelDescriptor d, String where, ModelId target,
            ModelId owner, boolean boxed, List<String> out) {
        boolean recursive = reachesDirectly(graph, target, owner);
        if (boxed && d.boxing() != Boxing.INDIRECTION) {
            out.add("I6 " + where + " is boxed and the language does not box it");
        } else if (recursive && d.boxing() == Boxing.INDIRECTION && !boxed) {
            out.add("I6 " + where + " is recursive and not boxed");
        }
    }

    /** True when following the parents from {@code m} comes back to {@code m} (I7). */
    private static boolean inheritanceCycles(ModelGraph graph, ObjectModel m) {
        Set<ModelId> seen = new HashSet<>();
        ModelId cur = m.parent();
        while (cur != null && seen.add(cur)) {
            if (cur.equals(m.id())) {
                return true;
            }
            Model next = graph.models().get(cur);
            cur = next instanceof ObjectModel ? ((ObjectModel) next).parent() : null;
        }
        return false;
    }

    /** True when a model is reached from {@code from} through direct references (object fields and union variants). */
    private static boolean reachesDirectly(ModelGraph graph, ModelId from, ModelId to) {
        Set<ModelId> seen = new HashSet<>();
        List<ModelId> stack = new ArrayList<>();
        stack.add(from);
        while (!stack.isEmpty()) {
            ModelId cur = stack.remove(stack.size() - 1);
            if (cur.equals(to)) {
                return true;
            }
            if (!seen.add(cur)) {
                continue;
            }
            Model m = graph.models().get(cur);
            if (m instanceof ObjectModel) {
                for (Model.Field f : ((ObjectModel) m).fields()) {
                    addDirect(f.type(), stack);
                }
            } else if (m instanceof UnionModel) {
                for (Model.Variant v : ((UnionModel) m).variants()) {
                    addDirect(v.type(), stack);
                }
            }
        }
        return false;
    }

    private static void addDirect(TypeNode t, List<ModelId> stack) {
        if (t instanceof TypeNode.Ref) {
            stack.add(((TypeNode.Ref) t).target());
        }
    }

    private static List<TypeNode> typesOf(Model m) {
        List<TypeNode> types = new ArrayList<>();
        if (m instanceof ObjectModel) {
            ObjectModel o = (ObjectModel) m;
            for (Model.Field f : o.fields()) {
                types.add(f.type());
            }
            if (o.additionalProperties() != null) {
                types.add(o.additionalProperties());
            }
        } else if (m instanceof UnionModel) {
            for (Model.Variant v : ((UnionModel) m).variants()) {
                types.add(v.type());
            }
        }
        return types;
    }

    private static List<ModelId> reachedRefs(Model m) {
        List<ModelId> out = new ArrayList<>();
        for (TypeNode t : typesOf(m)) {
            out.addAll(refsOf(t));
        }
        return out;
    }

    /** Every model a type refers to, through containers. */
    static List<ModelId> refsOf(TypeNode t) {
        List<ModelId> out = new ArrayList<>();
        collect(t, out);
        return out;
    }

    private static void collect(TypeNode t, List<ModelId> out) {
        if (t instanceof TypeNode.Ref) {
            out.add(((TypeNode.Ref) t).target());
        } else if (t instanceof TypeNode.ListOf) {
            collect(((TypeNode.ListOf) t).item(), out);
        } else if (t instanceof TypeNode.MapOf) {
            collect(((TypeNode.MapOf) t).value(), out);
        }
    }
}

package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** An enum. Its raw kind is computed from its members, never copied from the schema (RC-5). */
public final class EnumModel extends Model {

    private static final Pattern INTEGER = Pattern.compile("-?\\d+");

    private final List<Model.Member> members;
    @Nullable
    private final Literal defaultValue;
    private final Literal.Kind rawKind;
    @Nullable
    private final TypeNode.Scalar base;

    public EnumModel(ModelId id, @Nullable String doc, List<Model.Member> members, @Nullable Literal defaultValue) {
        this(id, doc, members, defaultValue, null);
    }

    /**
     * An enum whose schema declares the scalar type {@code base}, which a language that writes an
     * inline enum as its raw type prints in the field type.
     */
    public EnumModel(ModelId id, @Nullable String doc, List<Model.Member> members, @Nullable Literal defaultValue,
            @Nullable TypeNode.Scalar base) {
        super(id, doc);
        this.members = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(members, "members")));
        this.defaultValue = defaultValue;
        this.rawKind = rawKindOf(this.members);
        this.base = base;
    }

    /**
     * Returns the raw kind of a set of members: BOOL when every value is {@code true} or {@code
     * false}, INT32 or INT64 when every value is an integer, and STRING otherwise.
     */
    public static Literal.Kind rawKindOf(List<Model.Member> members) {
        boolean allBool = !members.isEmpty();
        boolean allInt = !members.isEmpty();
        boolean allInt32 = !members.isEmpty();
        for (Model.Member m : members) {
            String v = m.wireValue();
            allBool &= "true".equals(v) || "false".equals(v);
            allInt &= INTEGER.matcher(v).matches();
            allInt32 &= allInt && Literal.fits(Literal.Kind.INT32, v);
        }
        if (allBool) {
            return Literal.Kind.BOOL;
        }
        if (allInt32) {
            return Literal.Kind.INT32;
        }
        if (allInt) {
            return Literal.Kind.INT64;
        }
        return Literal.Kind.STRING;
    }

    public List<Model.Member> members() {
        return members;
    }

    /** The default value, or null. */
    @Nullable
    public Literal defaultValue() {
        return defaultValue;
    }

    public Literal.Kind rawKind() {
        return rawKind;
    }

    /** The scalar type the enum's schema declares, or null when it was not recorded. */
    @Nullable
    public TypeNode.Scalar base() {
        return base;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof EnumModel)) {
            return false;
        }
        EnumModel m = (EnumModel) o;
        return m.id().equals(id()) && m.doc().equals(doc()) && m.members.equals(members)
                && Objects.equals(m.defaultValue, defaultValue) && Objects.equals(m.base, base);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id(), doc(), members, defaultValue, base);
    }
}

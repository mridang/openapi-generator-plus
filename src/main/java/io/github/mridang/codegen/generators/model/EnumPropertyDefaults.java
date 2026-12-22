package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * The one decision, for all languages, of how the default of an enum property is written: matched to
 * its member by wire value, then spelled as the {@link ModelDescriptor} says.
 */
public final class EnumPropertyDefaults {

    /** The dot between an enum and its member. */
    private static final Pattern MEMBER_DOT = Pattern.compile("\\s*\\.\\s*");

    /** What the decision reads from the generator that writes the defaults. */
    public interface Host {
        ModelDescriptor descriptor();

        /** The descriptor's default form filled with the values, or null when it declares none. */
        @Nullable
        String defaultForm(ModelDescriptor.DefaultForm form, String... values);

        /** The raw type of an enum of the kind; empty when the language's enum has none. */
        String enumRawType(EnumValueKind kind);

        String formatEnumLiteral(EnumValueKind kind, String value);

        boolean isQuotedLiteral(String value);

        char quoteChar();

        /** The member a wire value names, as the language declares it. */
        String enumMemberName(CodegenProperty prop, String wire);

        /** The member whose value equals the wire text, or null when none does. */
        @Nullable
        String enumMemberForWireValue(CodegenProperty prop, String wire);

        /** A member of an enum type as a default. */
        @Nullable
        String formatEnumDefault(String enumType, String member);
    }

    private final Host host;

    /**
     * Creates the enum defaults of one generator.
     *
     * @param host the generator's spellings
     */
    public EnumPropertyDefaults(final Host host) {
        this.host = host;
    }

    /** The wire value in the language's quote character. */
    private String quoted(final String value) {
        final char q = host.quoteChar();
        return q + value + q;
    }

    /**
     * Fixes a property's default value when the base class has set it to a
     * Java-style enum reference (e.g. {@code "StatusEnum.Placed"}). The default
     * spelling depends on the descriptor: the raw value, the member, or the wire
     * value in the language's quote character. The {@code model} parameter gives access to
     * {@code model.classname}.
     *
     * @param prop  the property whose {@code defaultValue} may need rewriting
     * @param model the enclosing model (provides {@code classname})
     */
    public void fix(CodegenProperty prop, CodegenModel model) {
        final ModelDescriptor descriptor = host.descriptor();
        if (descriptor.refSiblingEnumDefaultIsMember() && prop.defaultValue == null
                && Boolean.TRUE.equals(prop.vendorExtensions.get("siblingDefaultIsEnum"))
                && prop.vendorExtensions.get("siblingDefaultEnumType") != null) {
            prop.defaultValue = host.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                    String.valueOf(prop.vendorExtensions.get("siblingDefaultEnumType")),
                    String.valueOf(prop.vendorExtensions.get("siblingDefaultEnumVar")));
        }
        if (descriptor.rawEnumDefaults()
                && !descriptor.enumDefaultIsMember()
                && prop.isEnum
                && prop.vendorExtensions.get("enumDefaultMember") instanceof String) {
            final EnumValueKind kind =
                    EnumValueKind.valueOf(String.valueOf(prop.vendorExtensions.get("enumValueKind")));
            if (host.enumRawType(kind).isEmpty()) {
                // An enum with no raw type cannot be built from a raw value: its default is the case.
                prop.defaultValue = host.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                        model.classname + prop.enumName,
                        String.valueOf(prop.vendorExtensions.get("enumDefaultMember")));
            } else {
                // A number or integer enum takes the raw value of the member, which the template wraps.
                prop.defaultValue = host.formatEnumLiteral(kind, String.valueOf(prop.vendorExtensions.get("enumDefaultWire")));
            }
            return;
        }
        if (descriptor.inlineEnumsNamedByOwner()) {
            // The base sets an enum REFERENCE ("StatusEnum.PLACED"); an inline enum is named after
            // its owner, so the member is written as the descriptor's member of OrderStatusEnum.
            if (prop.defaultValue != null && prop.isEnum && !prop.isContainer && prop.defaultValue.contains(".")
                    && !host.isQuotedLiteral(prop.defaultValue)) {
                final String[] parts = MEMBER_DOT.split(prop.defaultValue, 2);
                if (parts.length == 2) {
                    prop.defaultValue = host.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                            model.classname + parts[0], parts[1]);
                }
            }
            return;
        }
        if (descriptor.enumDefaultIsMember()) {
            return;
        }
        if (descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER) != null) {
            fixEnumDefaultMember(prop, model);
            return;
        }
        if (prop.defaultValue != null && prop.isEnum && prop.defaultValue.contains(".")
                && !host.isQuotedLiteral(prop.defaultValue) && !isNonStringEnum(prop)) {
            final String varName = prop.defaultValue.substring(
                    prop.defaultValue.lastIndexOf('.') + 1);
            // The base class sets the default to an enum REFERENCE
            // ({@code StatusEnum.Placed}); the segment after the dot is the
            // generated variant identifier, whose casing is the variant-name
            // casing (e.g. {@code Placed}, {@code MEDIUM}), NOT the wire value
            // ({@code placed}, {@code medium}). Neither force-lowercasing nor
            // keeping the identifier verbatim is correct in general -- sanitized
            // variants such as {@code OnHold} (wire {@code on-hold}) match
            // neither. Map the identifier back to its declared wire value via
            // the enumVars table so the emitted literal is always the exact wire
            // string, whatever its casing.
            final String wireValue = enumWireValueForVariant(prop, varName);
            prop.defaultValue =
                    quoted(wireValue != null ? wireValue : varName);
        }
    }

    /**
     * Names the member of an enum-typed property's default, in the descriptor's enum-member form
     * (TypeScript {@code OrderStatusEnum.Placed}): a string literal is not assignable to a string
     * enum, so the default must name the member. A non-string enum's member is already matched by
     * value ({@code enumDefaultMember}).
     */
    private void fixEnumDefaultMember(CodegenProperty prop, CodegenModel model) {
        final String enumTypeName = model.classname + prop.enumName;
        if (prop.vendorExtensions.get("enumDefaultMember") instanceof String) {
            prop.defaultValue = host.formatEnumDefault(enumTypeName, (String) prop.vendorExtensions.get("enumDefaultMember"));
            return;
        }
        if (prop.defaultValue != null && prop.isEnum && prop.allowableValues != null) {
            String raw = prop.defaultValue;
            // The default is the quoted wire value, or an earlier member reference.
            if (raw.length() >= 2
                    && raw.charAt(0) == host.quoteChar()
                    && raw.charAt(raw.length() - 1) == host.quoteChar()) {
                raw = raw.substring(1, raw.length() - 1);
            } else if (raw.contains(".") && !isWireValueOf(prop, raw)) {
                raw = raw.substring(raw.lastIndexOf('.') + 1);
            }
            final String memberName = host.enumMemberName(prop, raw);
            prop.defaultValue = host.formatEnumDefault(enumTypeName, memberName);
        }
    }

    /** Whether {@code wire} is the wire value of one of the property's enum members. */
    @SuppressWarnings("unchecked")
    private static boolean isWireValueOf(final CodegenProperty prop, final String wire) {
        if (prop.allowableValues == null || !(prop.allowableValues.get("enumVars") instanceof List)) {
            return false;
        }
        for (final Object entry : (List<Object>) prop.allowableValues.get("enumVars")) {
            if (entry instanceof Map && wire.equals(((Map<String, Object>) entry).get("wire"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves the declared wire value of an enum variant given its generated
     * variant identifier (the segment after the dot in a base-class enum
     * default reference). Returns {@code null} when the property carries no
     * matching {@code enumVars} entry, in which case the caller falls back to
     * the identifier itself.
     *
     * @param prop    the enum property whose {@code allowableValues} hold the
     *     variant table
     * @param varName the generated variant identifier (e.g. {@code Placed})
     * @return the variant's wire value (e.g. {@code placed}), or {@code null}
     */
    @SuppressWarnings("unchecked")
    @Nullable
    static String enumWireValueForVariant(CodegenProperty prop, String varName) {
        if (prop.allowableValues == null) {
            return null;
        }
        final Object enumVars = prop.allowableValues.get("enumVars");
        if (!(enumVars instanceof List)) {
            return null;
        }
        for (final Object entry : (List<Object>) enumVars) {
            if (!(entry instanceof Map)) {
                continue;
            }
            final Map<String, Object> ev = (Map<String, Object>) entry;
            if (varName.equals(String.valueOf(ev.get("name")))) {
                final Object value = ev.get("value");
                if (value != null) {
                    return stripEnumValueQuotes(String.valueOf(value));
                }
            }
        }
        return null;
    }

    /** Strips a single layer of surrounding single or double quotes. */
    private static String stripEnumValueQuotes(String literal) {
        if (literal.length() >= 2) {
            final char first = literal.charAt(0);
            final char last = literal.charAt(literal.length() - 1);
            if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
                return literal.substring(1, literal.length() - 1);
            }
        }
        return literal;
    }

    /**
     * Keeps the wire text of an enum property's declared default in {@code enumDefaultWire}, so the
     * default is matched to its member by value and not by the text a language happened to render.
     * A default written next to a {@code $ref} is the one the property capture found;
     * otherwise the property's own default is used.
     */
    @SuppressWarnings("rawtypes")
    public static void recordDefaultWire(final CodegenProperty property, @Nullable final Schema p) {
        if (property == null) {
            return;
        }
        Object wire = property.vendorExtensions.get("siblingDefault");
        if (wire == null && p != null) {
            wire = p.getDefault();
        }
        if (wire == null && p != null && p.getConst() != null) {
            wire = p.getConst();
        }
        if (wire == null && p != null && p.getEnum() != null && p.getEnum().size() == 1) {
            // The parser turns a const into a one-value enum, so that value is the const's default.
            wire = p.getEnum().getFirst();
        }
        if (wire != null) {
            property.vendorExtensions.put("enumDefaultWire", String.valueOf(wire));
        }
    }

    /**
     * Gives each non-string enum property with a declared default the enum member that default names,
     * written as {@code datatypeWithEnum.Member} the way the string enum default already is. The member
     * is matched by value (a default {@code 1} names the member {@code 1.0} of a number enum). A default
     * that names no member is dropped, since no member could represent it. A string enum keeps the
     * default upstream gave it.
     */
    public void resolveNonString(final CodegenModel model) {
        resolveNonStringEnumDefaults(model.vars);
        resolveNonStringEnumDefaults(model.allVars);
        resolveNonStringEnumDefaults(model.requiredVars);
        resolveNonStringEnumDefaults(model.optionalVars);
    }

    private void resolveNonStringEnumDefaults(final List<CodegenProperty> props) {
        for (final CodegenProperty prop : props) {
            if (!prop.isEnum || !isNonStringEnum(prop)
                    || !(prop.vendorExtensions.get("enumDefaultWire") instanceof String)) {
                continue;
            }
            final String wire = (String) prop.vendorExtensions.get("enumDefaultWire");
            final String member = host.enumMemberForWireValue(prop, wire);
            prop.defaultValue = member == null ? null : prop.datatypeWithEnum + "." + member;
            if (member != null) {
                prop.vendorExtensions.put("enumDefaultMember", member);
            }
        }
    }

    /** Whether an enum property's values resolved to a kind other than string (number, integer, boolean). */
    static boolean isNonStringEnum(final CodegenProperty prop) {
        return prop.vendorExtensions.get("enumValueKind") instanceof String
                && EnumValueKind.valueOf((String) prop.vendorExtensions.get("enumValueKind"))
                        != EnumValueKind.STRING;
    }
}

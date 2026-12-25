package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;

/**
 * The only place a name is made. {@link #apply} runs the seven steps of the shared design on one
 * raw key; {@link #resolveCollisions} runs step 7 over one scope. The output is deterministic: the
 * same key gives the same name on every run and every machine.
 */
public final class NamePipeline {

    private static final int HASH_HEX_DIGITS = 8;
    private static final String HASH_PREFIX = "_";
    /**
     * The longest a type name or a file name may be, whatever the language allows (D296). A file name is limited to
     * 255 bytes by the common file systems, and a class file adds its extension, a snake-cased name adds one
     * underscore per word and a test file adds a suffix; 128 leaves room for all of them. No schema name of the
     * benchmark specs reaches it (the longest, Twilio's, is 107 characters), so it only ever acts on a name nobody
     * could type or read.
     */
    static final int MAX_TYPE_NAME_LENGTH = 128;
    private static final String INVALID = "[^A-Za-z0-9_]";
    /** Kebab case separates words with a hyphen, so a name in that casing keeps its hyphens. */
    private static final String INVALID_KEBAB = "[^A-Za-z0-9_-]";

    private NamePipeline() {
    }

    /**
     * Returns the name of one raw key for one kind of identifier.
     *
     * @param raw the raw key, for example a component key or a property name
     * @param convention the casing of the kind
     * @param descriptor the language's name rules
     * @param canonicalKey the canonical key of the node, used for the long-name hash
     */
    public static String apply(String raw, NamingConvention convention, ModelDescriptor descriptor,
            String canonicalKey) {
        return finish(convention.apply(raw), descriptor, canonicalKey, descriptor.reserved(), true,
                convention == NamingConvention.KEBAB_CASE, false, null);
    }

    /**
     * Returns the name of one raw key for one kind of identifier, with the descriptor's casing of
     * that kind. A field name also follows the descriptor's rule for names written only in
     * capitals ({@link #caseField}); a reserved word of a kind the descriptor leaves unescaped is
     * kept as it is.
     */
    public static String apply(String raw, CasingKind kind, ModelDescriptor descriptor, String canonicalKey) {
        boolean typeLike = kind == CasingKind.TYPE || kind == CasingKind.FILE;
        String cleaned = typeLike ? sanitizeTypeName(raw, descriptor)
                : kind == CasingKind.FIELD ? sanitizeFieldName(raw, descriptor) : raw;
        if (typeLike && !hasWordCharacter(cleaned)) {
            // The same name typeName gives a key with nothing to name a type from, so a type and its file agree.
            cleaned = descriptor.typeEscapeWord() + hashOf(Regexes.replaceFirst(raw, "^_+", ""));
        }
        String cased = kind == CasingKind.FIELD ? caseField(cleaned, descriptor)
                : descriptor.casing(kind).apply(cleaned);
        String name = finish(cased, descriptor, canonicalKey, descriptor.reserved(kind), descriptor.escapes(kind),
                descriptor.casing(kind) == NamingConvention.KEBAB_CASE, typeLike, kind);
        return typeLike ? freeForbiddenTypeName(name, descriptor) : name;
    }

    /** Applies the descriptor's field-name clean-up rules, in order, to a wire name. */
    public static String sanitizeFieldName(String raw, ModelDescriptor descriptor) {
        String name = raw;
        for (Map.Entry<String, String> rule : descriptor.fieldNameSanitizers().entrySet()) {
            String next = Regexes.replaceAll(name, rule.getKey(), rule.getValue());
            if (!next.isEmpty()) {
                name = next;
            }
        }
        return name;
    }

    /** Applies the descriptor's type-name clean-up rules, in order, to a raw type name. */
    public static String sanitizeTypeName(String raw, ModelDescriptor descriptor) {
        String name = latinised(raw);
        for (Map.Entry<String, String> rule : descriptor.typeNameSanitizers().entrySet()) {
            name = Regexes.replaceAll(name, rule.getKey(), rule.getValue());
        }
        return name;
    }

    /**
     * Prefixes a type name the language refuses in any letter case ({@code String} in PHP) with the
     * descriptor's prefix; any other name is returned as it is.
     */
    public static String freeForbiddenTypeName(String name, ModelDescriptor descriptor) {
        return descriptor.forbiddenTypeNames().contains(name.toLowerCase(Locale.ROOT))
                ? descriptor.forbiddenTypePrefix() + name : name;
    }

    /**
     * Applies the field casing of the descriptor, after its rule for a name written only in
     * capitals, digits and underscores: {@code PRESERVE} keeps {@code MAX_RETRIES} as written, and
     * {@code LOWERCASE_FIRST} lower-cases {@code HTTP_METHOD} before casing it.
     */
    public static String caseField(String raw, ModelDescriptor descriptor) {
        NamingConvention casing = descriptor.casing(CasingKind.FIELD);
        switch (descriptor.uppercaseNames()) {
            case PRESERVE:
                return Regexes.matches(raw, "^[A-Z0-9_]*$") ? capitalsWithoutEdges(raw, casing) : casing.apply(raw);
            case LOWERCASE_FIRST:
                return Regexes.matches(raw, "^[A-Z_]*$") ? casing.apply(capitalsWithoutEdges(raw, casing).toLowerCase(Locale.ROOT))
                        : casing.apply(raw);
            case APPLY_CASING:
            default:
                return casing.apply(raw);
        }
    }

    /**
     * An all-capitals name without its leading and trailing underscores ({@code __ENCODING__} is
     * {@code ENCODING}), so a language that exports by the first letter does not hide it. A name that
     * is only underscores is cased as any other.
     */
    private static String capitalsWithoutEdges(String raw, NamingConvention casing) {
        String trimmed = Regexes.replaceAll(raw, "^_+|_+$", "");
        return trimmed.isEmpty() ? casing.apply(raw) : trimmed;
    }

    /** Steps 3 to 6 on a cased name. */
    private static String finish(String cased, ModelDescriptor descriptor, String canonicalKey,
            Set<String> reserved, boolean escapes, boolean keepsHyphen, boolean typeLike,
            @Nullable CasingKind kind) {
        String name = cased;
        // Step 3: replace each character the language cannot use; a casing's own separator stays.
        name = Regexes.replaceAll(name, keepsHyphen ? INVALID_KEBAB : INVALID, "_");
        if (name.isEmpty()) {
            name = "_";
        }
        // Step 4: a leading digit gets the descriptor's prefix.
        if (Character.isDigit(name.charAt(0))) {
            name = descriptor.digitPrefix() + name;
        }
        // Step 5: a shadowed built-in takes its qualified spelling, a reserved word is escaped.
        String qualified = descriptor.shadowedBuiltins().get(name);
        if (qualified != null) {
            name = qualified;
        } else if (escapes && descriptor.isReserved(reserved, name)) {
            if (typeLike && descriptor.typeEscapePrefix() != null) {
                name = descriptor.typeEscapePrefix() + name;
            } else {
                name = kind == null ? escapeReserved(name, descriptor) : escapeReserved(name, kind, descriptor);
            }
        }
        // Step 6: a name longer than maxLength keeps a prefix and a stable hash of its key. A type or
        // file name is held to the shorter limit of limitTypeName, so a class and its file agree.
        if (typeLike) {
            name = limitTypeName(name, descriptor);
        } else if (name.length() > descriptor.maxLength()) {
            name = name.substring(0, descriptor.maxLength() - HASH_PREFIX.length() - HASH_HEX_DIGITS)
                    + HASH_PREFIX + hashOf(canonicalKey);
        }
        return name;
    }

    /**
     * Resolves step 7 over one scope. Candidates are visited in canonical key order; the first
     * keeps its name, and each later one that collides gets the next number. For file names with
     * {@code caseSensitiveFiles} false, the comparison ignores case.
     *
     * @param candidates the canonical key of each node, mapped to its base name
     * @return the final name of each canonical key, in the same order
     */
    public static Map<String, String> resolveCollisions(Map<String, String> candidates,
            ModelDescriptor descriptor, boolean ignoreCase) {
        Map<String, String> out = new TreeMap<>();
        Set<String> used = new HashSet<>();
        for (Map.Entry<String, String> e : new TreeMap<>(candidates).entrySet()) {
            out.put(e.getKey(), claim(e.getValue(), used, descriptor, ignoreCase));
        }
        return out;
    }

    /**
     * Resolves step 7 over one scope whose declared order is given by the list itself, not by any
     * string key: a declared field, member or variant at index {@code i} is visited at position
     * {@code i}, so the first declared one keeps its name at eleven or more siblings too.
     *
     * @param bases the base name of each node, in declared order
     * @return the final name of each node, in the same order
     */
    public static List<String> resolveInOrder(List<String> bases, ModelDescriptor descriptor, boolean ignoreCase) {
        List<String> out = new ArrayList<>(bases.size());
        Set<String> used = new HashSet<>();
        for (String base : bases) {
            out.add(claim(base, used, descriptor, ignoreCase));
        }
        return Collections.unmodifiableList(out);
    }

    private static final String ADDITIONAL_PROPERTIES_HOLDER = "additionalProperties";

    /**
     * Settles the clashes between the fields of one model in declared order, without regard to
     * case. A field named like a member every object has (the descriptor's reserved members) is
     * numbered. A field marked inherited is also numbered when its name equals one of the {@code
     * composed} names an allOf model takes before its fields; a field not marked is not.
     *
     * @param bases the base name of each field, in declared order
     * @param inherited whether each field comes from a {@code $ref} member of an allOf
     * @param composed the names the model took before its fields
     */
    public static List<String> resolveFields(List<String> bases, List<Boolean> inherited, List<String> composed,
            ModelDescriptor descriptor) {
        Set<String> seeds = new HashSet<>();
        for (String name : composed) {
            seeds.add(comparable(name, true));
        }
        List<String> out = new ArrayList<>(bases.size());
        Set<String> used = new HashSet<>();
        // The member that holds the undeclared properties of a model is named like this in every SDK,
        // so a declared property of that name is numbered rather than sharing the identifier.
        String holder = comparable(caseField(ADDITIONAL_PROPERTIES_HOLDER, descriptor), true);
        for (int i = 0; i < bases.size(); i++) {
            String base = bases.get(i);
            String name = base;
            for (int n = 2; used.contains(comparable(name, true))
                    || holder.equals(comparable(name, true))
                    || descriptor.reservedMembers().contains(name)
                    || (inherited.get(i) && seeds.contains(comparable(name, true))); n++) {
                name = base + n;
            }
            used.add(comparable(name, true));
            out.add(name);
        }
        return Collections.unmodifiableList(out);
    }

    private static String claim(String base, Set<String> used, ModelDescriptor descriptor, boolean ignoreCase) {
        String name = base;
        int next = 1;
        while (!used.add(comparable(name, ignoreCase))) {
            next++;
            String suffix = Integer.toString(next);
            String stem = base;
            if (stem.length() + suffix.length() > descriptor.maxLength()) {
                stem = stem.substring(0, descriptor.maxLength() - suffix.length());
            }
            name = stem + suffix;
        }
        return name;
    }

    /**
     * A wire name that is one symbol followed by a digit ({@code +1}, {@code -1}) spells the symbol's
     * word in front ({@code Plus1}, {@code Minus1}), since sanitising would drop the symbol and leave
     * the digit alone, and two such names would then clash. Any other name is returned as it is.
     */
    private static String symbolledDigits(String wire, PipelineInput input) {
        if (wire.length() < 2 || !Character.isDigit(wire.charAt(1))) {
            return wire;
        }
        String symbol = input.symbolName(wire.substring(0, 1));
        return symbol == null ? wire : symbol + wire.substring(1);
    }

    /**
     * Names one field from its wire name, before any clash with another field is settled. The wire
     * name is sanitised, a leading digit gets the digit word, the name is cased under the
     * descriptor's all-capitals rule, and a reserved word, or an inherited member the field must not
     * shadow, is escaped.
     */
    public static String fieldName(String wire, ModelDescriptor descriptor, PipelineInput input) {
        String name = input.sanitize(sanitizeFieldName(symbolledDigits(wire, input), descriptor));
        if (!name.isEmpty() && Character.isDigit(name.charAt(0))) {
            name = descriptor.memberDigitWord() + name;
        }
        String cased = caseField(name, descriptor);
        if (descriptor.fieldsDropLeadingUnderscore()) {
            cased = Regexes.replaceFirst(cased, "^_+(?=.)", "");
        }
        if (!cased.isEmpty() && Character.isDigit(cased.charAt(0))) {
            // Casing drops a leading underscore, so a sanitised "_1" can come out of casing as "1". The
            // digit word goes in front and the name is cased again, as the type and member paths do.
            cased = caseField(descriptor.memberDigitWord() + cased, descriptor);
        }
        boolean escapes = descriptor.escapes(ModelDescriptor.CasingKind.FIELD)
                && !descriptor.isUnreservedField(cased);
        if (escapes && descriptor.inheritedMembers().contains(cased)) {
            return escapeReserved(cased, descriptor);
        }
        return escapes ? escapeReserved(cased, ModelDescriptor.CasingKind.FIELD, descriptor) : cased;
    }

    /**
     * Names one type from its raw key, before any clash with another type is settled. The key is
     * sanitised; a reserved word (compared without regard to case) or a key that starts with a digit
     * gets the type escape word; the result is cased. A shadowed built-in takes its qualified
     * spelling, a name equal to a primitive takes the clash prefix, and a name the generated runtime
     * declares in this run takes the runtime clash suffix.
     */
    public static String typeName(String raw, ModelDescriptor descriptor, PipelineInput input) {
        String name = input.sanitize(latinised(raw));
        if (!hasWordCharacter(name)) {
            // Nothing of the key survives (a key in another script, or only punctuation): the name is the
            // escape word and a stable hash of the key, so it is legal, unique to the key and the same
            // in every language.
            name = descriptor.typeEscapeWord() + hashOf(Regexes.replaceFirst(raw, "^_+", ""));
        }
        return limitTypeName(uncappedTypeName(name, descriptor, input), descriptor);
    }

    private static String uncappedTypeName(String sanitised, ModelDescriptor descriptor, PipelineInput input) {
        String name = sanitised;
        if (descriptor.reserved(ModelDescriptor.CasingKind.TYPE).contains(name.toLowerCase(Locale.ROOT))) {
            name = descriptor.typeEscapeWord() + name;
        }
        if (!name.isEmpty() && Character.isDigit(name.charAt(0))) {
            name = descriptor.typeEscapeWord() + name;
        }
        String cased = descriptor.casing(ModelDescriptor.CasingKind.TYPE).apply(name);
        if (!cased.isEmpty() && Character.isDigit(cased.charAt(0))) {
            // Casing drops a leading underscore (an inline name such as _2STATUS_r1126), which can
            // leave a digit first; the escape word goes in front and the name is cased again.
            cased = descriptor.casing(ModelDescriptor.CasingKind.TYPE).apply(descriptor.typeEscapeWord() + cased);
        }
        String shadowed = descriptor.shadowedBuiltins().get(cased);
        if (shadowed != null) {
            return freeForbiddenTypeName(shadowed, descriptor);
        }
        cased = freeForbiddenTypeName(cased, descriptor);
        if (!descriptor.typeClashPrefix().isEmpty() && descriptor.primitives().contains(cased)) {
            return descriptor.typeClashPrefix() + cased;
        }
        if (input.runtimeTypeNames().contains(cased)) {
            return cased + descriptor.runtimeClashSuffix();
        }
        return cased;
    }

    /** Whether a sanitised key still has a letter or a digit to name a type from. */
    private static boolean hasWordCharacter(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps a type or file name within {@link #MAX_TYPE_NAME_LENGTH} (or the descriptor's own limit, when that is
     * shorter): a longer name keeps its first characters and ends with an underscore and a stable hash of the
     * whole name. The hash is of the name, not of its key, so a class and the file that holds it, which are
     * decided on two paths, are cut at the same place and agree.
     */
    static String limitTypeName(String name, ModelDescriptor descriptor) {
        int limit = Math.min(descriptor.maxLength(), MAX_TYPE_NAME_LENGTH);
        if (name.length() <= limit) {
            return name;
        }
        return name.substring(0, limit - HASH_PREFIX.length() - HASH_HEX_DIGITS) + HASH_PREFIX + hashOf(name);
    }

    /**
     * A key spelled with accented Latin letters, written the way those letters are spelled without the marks
     * ({@code Café} is {@code Cafe}), so that nothing of the word is lost and no language is handed a character
     * it cannot put in a name. A letter the key has in another script is left for the generator's sanitiser,
     * which drops it.
     */
    public static String latinised(String raw) {
        boolean ascii = true;
        for (int i = 0; i < raw.length() && ascii; i++) {
            ascii = raw.charAt(i) < 128;
        }
        if (ascii) {
            return raw;
        }
        String decomposed = Regexes.replaceAll(Normalizer.normalize(raw, Normalizer.Form.NFD), "\\p{M}+", "");
        StringBuilder out = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            char c = decomposed.charAt(i);
            switch (c) {
                case '\u00df' -> out.append("ss");
                case '\u00e6' -> out.append("ae");
                case '\u00c6' -> out.append("AE");
                case '\u0153' -> out.append("oe");
                case '\u0152' -> out.append("OE");
                case '\u00f8' -> out.append('o');
                case '\u00d8' -> out.append('O');
                case '\u00f0', '\u0111' -> out.append('d');
                case '\u00d0', '\u0110' -> out.append('D');
                case '\u00fe' -> out.append("th");
                case '\u00de' -> out.append("TH");
                case '\u0142' -> out.append('l');
                case '\u0141' -> out.append('L');
                case '\u0131' -> out.append('i');
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Settles clashes between type names in declared order, without regard to case: the first
     * keeps its name, and a later one gets the smallest number from {@code 2} up that no earlier
     * name has ({@code Status}, {@code STATUS2}).
     *
     * @param bases the base name of each type, in declared order
     * @return the final names, in the same order
     */
    public static List<String> uniqueTypes(List<String> bases) {
        return claimTypes(bases, indexOrder(bases.size()));
    }

    /**
     * Settles clashes between type names in the order of the keys they came from ({@code String.compareTo}),
     * not in the order the document wrote them, so a spec whose schemas are reordered keeps its names: of
     * {@code Model} and {@code model} the first key in that order keeps {@code Model} and the other is
     * {@code Model2}.
     *
     * @param bases the base name of each type
     * @param keys the key each base name came from, parallel to {@code bases}
     * @return the final names, in the order of {@code bases}
     */
    public static List<String> uniqueTypes(List<String> bases, List<String> keys) {
        List<Integer> order = indexOrder(bases.size());
        order.sort((x, y) -> keys.get(x).compareTo(keys.get(y)));
        return claimTypes(bases, order);
    }

    private static List<Integer> indexOrder(int size) {
        List<Integer> order = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            order.add(i);
        }
        return order;
    }

    private static List<String> claimTypes(List<String> bases, List<Integer> order) {
        Set<String> taken = new HashSet<>();
        String[] out = new String[bases.size()];
        for (int index : order) {
            String base = bases.get(index);
            String unique = base;
            for (int n = 2; taken.contains(unique.toLowerCase(Locale.ROOT)); n++) {
                unique = base + n;
            }
            taken.add(unique.toLowerCase(Locale.ROOT));
            out[index] = unique;
        }
        return Collections.unmodifiableList(java.util.Arrays.asList(out));
    }

    /**
     * Names the members of one enum in declared order. Each wire value is named by
     * {@link #enumMember}; a later member whose name repeats an earlier one, without regard to
     * case, gets {@code _2}, {@code _3} ({@code 2}, {@code 3} for a name without underscores), and a
     * member named like something the enum type declares itself gets the same kind of suffix. An
     * author's word for a member then replaces the derived name and the two passes run again.
     *
     * @param members the members, in declared order
     * @param numeric whether the enum's values are numbers, which are named {@code NUMBER_<value>}
     * @return the member names, in declared order
     */
    public static List<String> enumMembers(List<Model.Member> members, boolean numeric,
            ModelDescriptor descriptor, PipelineInput input) {
        List<String> names = new ArrayList<>(members.size());
        for (Model.Member m : members) {
            names.add(spelled(enumMember(m.wireValue(), numeric, descriptor, input), descriptor));
        }
        dedupeMembers(names);
        renameTakenMembers(names, descriptor.taken(ModelDescriptor.CasingKind.ENUM_MEMBER));
        boolean supplied = false;
        for (int i = 0; i < members.size(); i++) {
            String author = members.get(i).authorName();
            if (author != null) {
                names.set(i, spelled(enumMember(author, false, descriptor, input), descriptor));
                supplied = true;
            }
        }
        if (supplied) {
            renameTakenMembers(names, descriptor.taken(ModelDescriptor.CasingKind.ENUM_MEMBER));
            dedupeMembers(names);
        }
        return Collections.unmodifiableList(names);
    }

    /** A member name as the enum declaration spells it: a language of lower-case atoms lowers it. */
    private static String spelled(String name, ModelDescriptor descriptor) {
        return descriptor.enumMemberSpelling() == ModelDescriptor.EnumMemberSpelling.LOWER_CASE
                ? name.toLowerCase(java.util.Locale.ROOT) : name;
    }

    /**
     * Names one enum member from its wire value (or an author's word). The empty value is the
     * descriptor's empty member; a number is the number prefix and the value with {@code -},
     * {@code +} and {@code .} spelled out, cased when the descriptor says so; a value that is one symbol is the input's word for it;
     * anything else is sanitised, cased, and stripped of one leading and one trailing underscore.
     * A name left with no letter or digit spells the value's code points, a name that starts with
     * a digit gets the member digit word, and a reserved word is escaped.
     */
    public static String enumMember(String value, boolean numeric, ModelDescriptor descriptor,
            PipelineInput input) {
        if (value.isEmpty()) {
            return descriptor.emptyEnumMember();
        }
        String prefix = descriptor.numericMemberPrefix();
        if (numeric && prefix != null) {
            // The same spelling as the enum names outside the models: number1_dot_5, numberminus_1.
            return prefix + value.replace("-", "MINUS_").replace("+", "PLUS_").replace(".", "_DOT_")
                    .toLowerCase(Locale.ROOT);
        }
        if (numeric) {
            String number = descriptor.numberMemberPrefix()
                    + value.replace("-", "MINUS_").replace("+", "PLUS_").replace(".", "_DOT_");
            return descriptor.casesNumericMembers()
                    ? descriptor.casing(ModelDescriptor.CasingKind.ENUM_MEMBER).apply(number.toLowerCase(Locale.ROOT))
                    : number;
        }
        NamingConvention casing = descriptor.casing(ModelDescriptor.CasingKind.ENUM_MEMBER);
        String symbol = input.symbolName(value);
        if (symbol != null) {
            return casing.apply(symbol);
        }
        String cleaned = Regexes.replaceFirst(
                Regexes.replaceFirst(casing.apply(input.sanitize(value)), "^_", ""), "_$", "");
        if (cleaned.replace("_", "").isEmpty()) {
            return casing.apply(emptyFallback(value));
        }
        if (Character.isDigit(cleaned.charAt(0))) {
            return casing.apply(descriptor.memberDigitWord()) + cleaned;
        }
        return descriptor.escapes(ModelDescriptor.CasingKind.ENUM_MEMBER)
                ? escapeReserved(cleaned, ModelDescriptor.CasingKind.ENUM_MEMBER, descriptor)
                : cleaned;
    }

    /**
     * The stand-in for a value whose sanitised name is empty: {@code SPACE_<length>} for a
     * whitespace-only value, otherwise {@code VALUE} and the upper-hex code points, each after an
     * underscore ({@code @@} gives {@code VALUE_0040_0040}). The caller applies its casing.
     */
    public static String emptyFallback(String value) {
        if (value.isBlank()) {
            return "SPACE_" + value.length();
        }
        StringBuilder hex = new StringBuilder("VALUE");
        value.codePoints().forEach(cp -> hex.append('_').append(String.format(Locale.ROOT, "%04X", cp)));
        return hex.toString();
    }

    /**
     * Renames, in declared order, every name that repeats an earlier one without regard to case,
     * appending {@code _<n>} ({@code <n>} when the name has no underscore) with the smallest
     * {@code n >= 2} no member has.
     */
    static void dedupeMembers(List<String> names) {
        Set<String> taken = new HashSet<>();
        for (String name : names) {
            taken.add(name.toLowerCase(Locale.ROOT));
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (seen.add(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            String separator = name.contains("_") ? "_" : "";
            String unique = name;
            for (int n = 2; taken.contains(unique.toLowerCase(Locale.ROOT)); n++) {
                unique = name + separator + n;
            }
            taken.add(unique.toLowerCase(Locale.ROOT));
            seen.add(unique.toLowerCase(Locale.ROOT));
            names.set(i, unique);
        }
    }

    /** Gives a member named like something the enum type declares the suffix a duplicate gets. */
    static void renameTakenMembers(List<String> names, Set<String> reserved) {
        if (reserved.isEmpty()) {
            return;
        }
        Set<String> taken = new HashSet<>(names);
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (!reserved.contains(name)) {
                continue;
            }
            String separator = name.contains("_") ? "_" : "";
            String unique = name + separator + 2;
            for (int n = 3; taken.contains(unique); n++) {
                unique = name + separator + n;
            }
            taken.add(unique);
            names.set(i, unique);
        }
    }

    private static String comparable(String name, boolean ignoreCase) {
        return ignoreCase ? name.toLowerCase(Locale.ROOT) : name;
    }

    /**
     * Escapes a reserved word with the descriptor's language-wide rule. The caller decides that
     * {@code name} is reserved; this only spells the escape.
     */
    public static String escapeReserved(String name, ModelDescriptor descriptor) {
        String fallback = descriptor.escapeFallback(name);
        return fallback != null ? fallback : spell(name, descriptor.escape(), descriptor.escapeText());
    }

    /**
     * Step 5 for one identifier kind: {@code name} escaped with the kind's rule when it is one of
     * the kind's reserved words, and unchanged otherwise.
     */
    public static String escapeReserved(String name, CasingKind kind, ModelDescriptor descriptor) {
        if (!descriptor.escapes(kind) || !descriptor.isReserved(descriptor.reserved(kind), name)) {
            return name;
        }
        String fallback = descriptor.escapeFallback(name);
        return fallback != null ? fallback : spell(name, descriptor.escape(kind), descriptor.escapeText(kind));
    }

    private static String spell(String name, ModelDescriptor.EscapeRule rule, String text) {
        switch (rule) {
            case PREFIX:
                return text + name;
            case BACKTICK:
                return "`" + name + "`";
            case CASED_SUFFIX:
                return casedSuffix(name, text);
            case SUFFIX:
            default:
                return name + text;
        }
    }

    private static String casedSuffix(String name, String text) {
        String stem = Regexes.replaceFirst(name, "^_+", "");
        if (stem.isEmpty()) {
            return "underscore" + text;
        }
        return stem.chars().noneMatch(Character::isLowerCase)
                ? stem + "_" + text.toUpperCase(Locale.ROOT) : stem + text;
    }

    /** Returns the first eight lowercase hex digits of the SHA-256 of the UTF-8 key. */
    static String hashOf(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(HASH_HEX_DIGITS);
            for (int i = 0; i < HASH_HEX_DIGITS / 2; i++) {
                hex.append(String.format(Locale.ROOT, "%02x", digest[i] & 0xff));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}

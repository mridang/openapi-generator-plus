package io.github.mridang.codegen.generators.ruby;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * Reads the types and the method forms of an RBS signature and spells them for Sorbet, so that both
 * signature trees of the gem state the same decided type (D480).
 *
 * <p>Three RBS types have no Sorbet form and are spelled {@code T.untyped}: an interface, which Sorbet has
 * no structural type for; {@code top}; and a proc that takes keywords or a rest argument.
 */
final class RubyRbiTypes {

    /** The spelling of the RBS type {@code untyped}. */
    static final String UNTYPED = "T.untyped";

    /** The spelling of the RBS return type {@code void}, which is a method of the signature and not a type. */
    static final String VOID = "void";

    private static final String NILABLE = "T.nilable(";
    private static final String NIL = "NilClass";

    private static final Pattern TOKEN = Pattern.compile(
            "\\s*(->|::|[\\[\\](){}|&^,*?]|:[A-Za-z_]\\w*|\"[^\"]*\"|'[^']*'|-?\\d+|[A-Za-z_]\\w*|:)");

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_]\\w*");

    /** The core generics Sorbet spells under {@code T::}, each with the number of arguments it takes there. */
    private static final Map<String, Integer> CORE_GENERICS =
            Map.of("Array", 1, "Hash", 2, "Set", 1, "Range", 1, "Enumerable", 1, "Enumerator", 1);

    /** The core classes that are generic in RBS and that Sorbet declares without type parameters. */
    private static final Set<String> PLAIN_IN_SORBET = Set.of("ObjectSpace::WeakMap");

    /** The words of RBS that are not the name of a class. */
    private static final Map<String, String> KEYWORDS = Map.of(
            "bool", "T::Boolean",
            "untyped", UNTYPED,
            "top", UNTYPED,
            "bot", "T.noreturn",
            "nil", NIL,
            "self", "T.self_type",
            "instance", "T.attached_class",
            "true", "TrueClass",
            "false", "FalseClass",
            VOID, VOID);

    private final String source;
    private final List<String> tokens;
    private final Map<String, String> names;
    private int next;

    /**
     * @param source the RBS text of a type or of one or more method forms
     * @param names what a bare name stands for: a type parameter in scope or a class a {@code use} line names
     */
    RubyRbiTypes(final String source, final Map<String, String> names) {
        this.source = source;
        this.tokens = tokensOf(source);
        this.names = names;
    }

    /** How a parameter is passed. */
    enum Passing {
        POSITIONAL,
        OPTIONAL,
        REST,
        KEYWORD,
        OPTIONAL_KEYWORD,
        KEYWORD_REST
    }

    /**
     * One parameter of a method.
     *
     * @param passing how the parameter is passed
     * @param name the name the parameter is declared with
     * @param type the Sorbet type
     */
    record Parameter(Passing passing, String name, String type) {

        /** The parameter as the method definition writes it. */
        String declaration() {
            return switch (passing) {
                case POSITIONAL -> name;
                case OPTIONAL -> name + " = T.unsafe(nil)";
                case REST -> "*" + name;
                case KEYWORD -> name + ":";
                case OPTIONAL_KEYWORD -> name + ": T.unsafe(nil)";
                case KEYWORD_REST -> "**" + name;
            };
        }
    }

    /**
     * One form of a method.
     *
     * @param typeParameters the type parameters of the method itself
     * @param parameters the parameters, without the block
     * @param block the Sorbet type of the block, or {@code null} when the form takes none
     * @param returns the Sorbet type of the result, or {@link #VOID}
     */
    record Form(List<String> typeParameters, List<Parameter> parameters, @Nullable String block, String returns) {

        Form {
            typeParameters = List.copyOf(typeParameters);
            parameters = List.copyOf(parameters);
        }
    }

    /** The Sorbet spelling of a text that is one type. */
    static String of(final String type, final Map<String, String> names) {
        final RubyRbiTypes reader = new RubyRbiTypes(type, names);
        final String spelled = reader.type();
        reader.expectEnd();
        return VOID.equals(spelled) ? UNTYPED : spelled;
    }

    /** The forms of a method signature, in the order the signature lists them. */
    List<Form> forms() {
        final List<Form> forms = new ArrayList<>();
        do {
            forms.add(form());
        } while (accept("|"));
        expectEnd();
        return forms;
    }

    private Form form() {
        final List<String> own = new ArrayList<>();
        if (accept("[")) {
            do {
                own.add(take());
            } while (accept(","));
            expect("]");
        }
        if (!own.isEmpty()) {
            final Map<String, String> inner = new HashMap<>(names);
            own.forEach(name -> inner.put(name, "T.type_parameter(:" + name + ")"));
            final RubyRbiTypes reader = new RubyRbiTypes(source, inner);
            reader.next = next;
            final Form form = reader.form();
            next = reader.next;
            return new Form(own, form.parameters(), form.block(), form.returns());
        }
        final List<Parameter> parameters = parameters();
        String block = null;
        final boolean optionalBlock = "?".equals(peek()) && accept("?");
        if (accept("{")) {
            final List<Parameter> taken = parameters();
            expect("->");
            final String proc = proc(taken, optional());
            block = optionalBlock ? nilable(proc) : proc;
            expect("}");
        }
        expect("->");
        return new Form(List.of(), parameters, block, optional());
    }

    private List<Parameter> parameters() {
        final List<Parameter> parameters = new ArrayList<>();
        expect("(");
        while (!accept(")")) {
            parameters.add(parameter(parameters.size()));
            if (!")".equals(peek())) {
                expect(",");
            }
        }
        return parameters;
    }

    private Parameter parameter(final int position) {
        if (accept("*")) {
            final boolean keywords = accept("*");
            final String type = type();
            return new Parameter(keywords ? Passing.KEYWORD_REST : Passing.REST,
                    declaredName(keywords ? "kwargs" : "args"), type);
        }
        final boolean optional = accept("?");
        if (next + 1 < tokens.size() && ":".equals(tokens.get(next + 1))) {
            final String name = take();
            expect(":");
            return new Parameter(optional ? Passing.OPTIONAL_KEYWORD : Passing.KEYWORD, name, type());
        }
        final String type = type();
        return new Parameter(optional ? Passing.OPTIONAL : Passing.POSITIONAL, declaredName("arg" + position), type);
    }

    /** The name written after the type of a parameter, or the fallback when RBS leaves the name out. */
    private String declaredName(final String fallback) {
        return IDENTIFIER.matcher(peek()).matches() ? take() : fallback;
    }

    /** A type at the widest: a union of types. */
    private String type() {
        final List<String> members = new ArrayList<>();
        do {
            members.add(intersection());
        } while (accept("|"));
        return members.size() == 1 ? members.getFirst() : union(members);
    }

    private String intersection() {
        final List<String> members = new ArrayList<>();
        do {
            members.add(optional());
        } while (accept("&"));
        return members.size() == 1 ? members.getFirst() : "T.all(" + String.join(", ", members) + ")";
    }

    private String optional() {
        String type = simple();
        while (accept("?")) {
            type = nilable(type);
        }
        return type;
    }

    private String simple() {
        if (accept("(")) {
            final String type = type();
            expect(")");
            return type;
        }
        if (accept("[")) {
            return "[" + String.join(", ", arguments()) + "]";
        }
        if (accept("^")) {
            final List<Parameter> parameters = parameters();
            expect("->");
            return proc(parameters, optional());
        }
        final String token = peek();
        final char first = token.isEmpty() ? ' ' : token.charAt(0);
        if (first == '"' || first == '\'') {
            next++;
            return "String";
        }
        if (Character.isDigit(first) || first == '-') {
            next++;
            return "Integer";
        }
        if (first == ':' && token.length() > 1 && !"::".equals(token)) {
            next++;
            return "Symbol";
        }
        return named();
    }

    /** A class, a generic, a type parameter or a keyword. */
    private String named() {
        final StringBuilder path = new StringBuilder(accept("::") ? "::" : "");
        String last = take();
        path.append(last);
        while (accept("::")) {
            last = take();
            path.append("::").append(last);
        }
        final String name = path.toString();
        if ("singleton".equals(name) && accept("(")) {
            final String type = type();
            expect(")");
            return "T.class_of(" + type + ")";
        }
        final List<String> arguments = accept("[") ? arguments() : List.of();
        if (last.startsWith("_")) {
            return UNTYPED;
        }
        final String keyword = KEYWORDS.get(name);
        if (keyword != null) {
            return keyword;
        }
        final Integer arity = CORE_GENERICS.get(name);
        if (arity != null) {
            final List<String> filled = new ArrayList<>(arguments.subList(0, Math.min(arity, arguments.size())));
            while (filled.size() < arity) {
                filled.add(UNTYPED);
            }
            return "T::" + name + "[" + String.join(", ", filled) + "]";
        }
        final String known = names.getOrDefault(name, name);
        return arguments.isEmpty() || PLAIN_IN_SORBET.contains(name) ? known : known + "[" + String.join(", ", arguments) + "]";
    }

    /** The types up to the closing bracket, whose opening one is read. */
    private List<String> arguments() {
        final List<String> arguments = new ArrayList<>();
        do {
            final String type = type();
            arguments.add(VOID.equals(type) ? UNTYPED : type);
        } while (accept(","));
        expect("]");
        return arguments;
    }

    private static String proc(final List<Parameter> parameters, final String returns) {
        for (final Parameter parameter : parameters) {
            if (parameter.passing() != Passing.POSITIONAL && parameter.passing() != Passing.OPTIONAL) {
                return UNTYPED;
            }
        }
        final String taken = parameters.isEmpty()
                ? ""
                : ".params(" + parameters.stream()
                        .map(parameter -> parameter.name() + ": " + parameter.type())
                        .collect(Collectors.joining(", ")) + ")";
        return "T.proc" + taken + result(returns);
    }

    /** The end of a signature: its result. */
    static String result(final String returns) {
        return VOID.equals(returns) ? ".void" : ".returns(" + returns + ")";
    }

    private static String nilable(final String type) {
        return UNTYPED.equals(type) || NIL.equals(type) || type.startsWith(NILABLE) ? type : NILABLE + type + ")";
    }

    private static String union(final List<String> members) {
        final Set<String> kept = new LinkedHashSet<>();
        boolean nil = false;
        for (final String member : members) {
            if (UNTYPED.equals(member)) {
                return UNTYPED;
            }
            if (NIL.equals(member)) {
                nil = true;
            } else if (member.startsWith(NILABLE)) {
                nil = true;
                kept.add(member.substring(NILABLE.length(), member.length() - 1));
            } else {
                kept.add(member);
            }
        }
        final String type = kept.size() == 1
                ? kept.iterator().next()
                : "T.any(" + String.join(", ", kept) + ")";
        return nil ? nilable(type) : type;
    }

    private static List<String> tokensOf(final String source) {
        final String text = source.strip();
        final List<String> tokens = new ArrayList<>();
        final Matcher matcher = TOKEN.matcher(text);
        int end = 0;
        while (end < text.length()) {
            if (!matcher.find(end) || matcher.start() != end) {
                throw unreadable(source, "an unknown character at " + end);
            }
            tokens.add(matcher.group(1));
            end = matcher.end();
        }
        return tokens;
    }

    private String peek() {
        return next < tokens.size() ? tokens.get(next) : "";
    }

    private String take() {
        final String token = peek();
        if (!IDENTIFIER.matcher(token).matches()) {
            throw unreadable(source, "a name expected and '" + token + "' found");
        }
        next++;
        return token;
    }

    private boolean accept(final String token) {
        if (!token.equals(peek())) {
            return false;
        }
        next++;
        return true;
    }

    private void expect(final String token) {
        if (!accept(token)) {
            throw unreadable(source, "'" + token + "' expected and '" + peek() + "' found");
        }
    }

    private void expectEnd() {
        if (next < tokens.size()) {
            throw unreadable(source, "the end expected and '" + peek() + "' found");
        }
    }

    private static IllegalArgumentException unreadable(final String source, final String why) {
        return new IllegalArgumentException(
                String.format(Locale.ROOT, "Cannot read the RBS signature \"%s\": %s", source.strip(), why));
    }
}

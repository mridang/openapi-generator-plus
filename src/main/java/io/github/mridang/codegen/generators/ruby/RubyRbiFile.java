package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.ruby.RubyRbiTypes.Form;
import io.github.mridang.codegen.generators.ruby.RubyRbiTypes.Parameter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * Writes the Sorbet RBI file of one RBS signature file, declaration by declaration, so that the two trees
 * the gem ships state the same types and cannot drift apart (D480).
 *
 * <p>An RBI file states what a caller can use, so four kinds of declaration are left out: a private method,
 * an instance variable, an RBS interface, and a constant or class outside the module of the gem, which the
 * RBI files of that other gem declare.
 */
final class RubyRbiFile {

    /** The longest signature that stays on one line. */
    private static final int LINE_LIMIT = 120;

    private static final Pattern LINE_BREAK = Pattern.compile("\\R");
    private static final Pattern COMMA = Pattern.compile("\\s*,\\s*");
    private static final Pattern USE = Pattern.compile("use (\\S+::(\\w+))");
    private static final Pattern SCOPE = Pattern.compile(
            "(class|module|interface) ([\\w:]+)(?:\\[([^\\]]*)\\])?(?: < ([\\w:]+)(?:\\[(.*)\\])?)?");
    private static final Pattern MIXIN = Pattern.compile("(include|extend) ([\\w:]+)(?:\\[(.*)\\])?");
    private static final Pattern ATTRIBUTE = Pattern.compile("(attr_(?:reader|writer|accessor)) (\\w+[?!]?): (.+)");
    private static final Pattern CONSTANT = Pattern.compile("([A-Z]\\w*): (.+)");
    private static final Pattern METHOD = Pattern.compile("def ((?:self\\.)?)(\\S+): (.+)");
    private static final Pattern VARIABLE = Pattern.compile("[@$]\\w+: .+");

    /** What the last line written was, which decides whether a blank line comes before the next one. */
    private enum Last {
        OPENING,
        CONSTANT,
        MEMBER
    }

    /** An open class or module: the names its types can use, and whether a {@code private} line was read. */
    private static final class Scope {
        private final Map<String, String> names;
        private boolean restricted;

        private Scope(final Map<String, String> names) {
            this.names = names;
        }
    }

    private final String rootModule;
    private final Map<String, String> uses = new HashMap<>();
    private final Deque<Scope> scopes = new ArrayDeque<>();
    private final List<String> comments = new ArrayList<>();
    private final StringBuilder out = new StringBuilder();
    private Last last = Last.OPENING;

    private RubyRbiFile(final String moduleName) {
        final int separator = moduleName.indexOf("::");
        rootModule = separator < 0 ? moduleName : moduleName.substring(0, separator);
    }

    /**
     * The RBI text of an RBS file.
     *
     * @param moduleName the module of the gem; a declaration outside its first segment is left out
     * @param rbs the text of the RBS file
     * @return the text of the RBI file, or an empty text when the file declares nothing of the gem
     */
    static String of(final String moduleName, final String rbs) {
        final RubyRbiFile file = new RubyRbiFile(moduleName);
        file.read(statements(rbs));
        return file.out.isEmpty() ? "" : "# typed: true\n\n" + file.out;
    }

    /** The statements of the text, each on one line: a line that starts with a bar continues the one before. */
    private static List<String> statements(final String rbs) {
        final List<String> statements = new ArrayList<>();
        for (final String line : LINE_BREAK.splitAsStream(rbs).map(String::strip).toList()) {
            if (line.startsWith("|") && !statements.isEmpty()) {
                statements.add(statements.removeLast() + " " + line);
            } else if (!line.isEmpty()) {
                statements.add(line);
            }
        }
        return statements;
    }

    private void read(final List<String> statements) {
        int skipped = 0;
        for (final String statement : statements) {
            final Matcher scope = SCOPE.matcher(statement);
            final boolean opens = scope.matches();
            if (skipped > 0) {
                skipped += opens ? 1 : "end".equals(statement) ? -1 : 0;
            } else if (statement.startsWith("#")) {
                comments.add(statement);
            } else {
                if (opens && leavesOut(scope)) {
                    skipped = 1;
                } else if (opens) {
                    open(scope);
                } else {
                    member(statement);
                }
                comments.clear();
            }
        }
    }

    private boolean leavesOut(final Matcher scope) {
        final String name = scope.group(2);
        return "interface".equals(scope.group(1))
                || scopes.isEmpty() && !name.equals(rootModule) && !name.startsWith(rootModule + "::");
    }

    private void open(final Matcher scope) {
        final Map<String, String> names = new HashMap<>(uses);
        final String parameters = scope.group(3);
        final List<String> members = new ArrayList<>();
        if (parameters != null) {
            for (final String parameter : COMMA.splitAsStream(parameters).toList()) {
                /* A type member called T would hide the T module of Sorbet, and Enumerable calls its own Elem. */
                final String member = "T".equals(parameter) ? "Elem" : parameter;
                names.put(parameter, member);
                members.add(member + " = type_member");
            }
        }
        final String parent = scope.group(4);
        write(Last.MEMBER, scope.group(1) + " " + scope.group(2) + (parent == null ? "" : " < " + parent));
        scopes.push(new Scope(names));
        last = Last.OPENING;
        if (scope.group(5) != null) {
            members.add(fixedElement(scope.group(5), names));
        }
        if (!members.isEmpty()) {
            write(Last.CONSTANT, "extend T::Generic");
            members.forEach(member -> write(Last.CONSTANT, member));
        }
    }

    private void member(final String statement) {
        final Matcher use = USE.matcher(statement);
        if (use.matches()) {
            uses.put(Objects.requireNonNull(use.group(2)), "::" + use.group(1));
            return;
        }
        if (scopes.isEmpty() || VARIABLE.matcher(statement).matches()) {
            return;
        }
        final Scope scope = scopes.element();
        if ("end".equals(statement)) {
            scopes.pop();
            comments.clear();
            last = Last.OPENING;
            write(Last.MEMBER, "end");
        } else if ("private".equals(statement)) {
            scope.restricted = true;
        } else if (!statement.startsWith("private ")) {
            declaration(statement, scope);
        }
    }

    private void declaration(final String statement, final Scope scope) {
        final Matcher constant = CONSTANT.matcher(statement);
        if (constant.matches()) {
            write(Last.CONSTANT, constant.group(1) + " = T.let(T.unsafe(nil), "
                    + RubyRbiTypes.of(constant.group(2), scope.names) + ")");
            return;
        }
        final Matcher mixin = MIXIN.matcher(statement);
        if (mixin.matches()) {
            mix(mixin, scope);
            return;
        }
        final Matcher attribute = ATTRIBUTE.matcher(statement);
        if (attribute.matches()) {
            if (!scope.restricted) {
                attribute(attribute, scope);
            }
            return;
        }
        final Matcher method = METHOD.matcher(statement);
        if (!method.matches()) {
            throw new IllegalArgumentException("Cannot read the RBS declaration \"" + statement + "\"");
        }
        if (!scope.restricted) {
            method(method.group(1) + method.group(2), new RubyRbiTypes(method.group(3), scope.names).forms());
        }
    }

    private void mix(final Matcher mixin, final Scope scope) {
        write(Last.CONSTANT, mixin.group(1) + " " + mixin.group(2));
        /* A mixin over the type parameter that is spelled Elem shares that member. */
        if (mixin.group(3) != null && !"Elem".equals(scope.names.get(mixin.group(3)))) {
            write(Last.CONSTANT, "extend T::Generic");
            write(Last.CONSTANT, fixedElement(mixin.group(3), scope.names));
        }
    }

    private static String fixedElement(final String type, final Map<String, String> names) {
        return "Elem = type_member { { fixed: " + RubyRbiTypes.of(type, names) + " } }";
    }

    private void attribute(final Matcher attribute, final Scope scope) {
        final String name = attribute.group(2);
        final String type = RubyRbiTypes.of(attribute.group(3), scope.names);
        final String taken = "attr_writer".equals(attribute.group(1)) ? "params(" + name + ": " + type + ")." : "";
        write(Last.MEMBER, "sig { " + taken + "returns(" + type + ") }", attribute.group(1) + " :" + name);
    }

    /**
     * Writes a method. Sorbet tells two forms apart only by their block, so of forms that take other
     * parameters the first is kept, which is the keyword form of a value class.
     */
    private void method(final String name, final List<Form> forms) {
        final Form first = forms.getFirst();
        final List<String> lines = new ArrayList<>();
        String block = null;
        for (final Form form : forms) {
            if (form.parameters().equals(first.parameters())) {
                lines.addAll(signature(form));
                block = block == null ? form.block() : block;
            }
        }
        final List<String> declared =
                new ArrayList<>(first.parameters().stream().map(Parameter::declaration).toList());
        if (block != null) {
            declared.add("&blk");
        }
        lines.add("def " + name + (declared.isEmpty() ? "" : "(" + String.join(", ", declared) + ")") + "; end");
        write(Last.MEMBER, lines.toArray(String[]::new));
    }

    private List<String> signature(final Form form) {
        final String generic = form.typeParameters().isEmpty()
                ? ""
                : form.typeParameters().stream()
                        .map(parameter -> ":" + parameter)
                        .collect(Collectors.joining(", ", "type_parameters(", ")."));
        final List<String> taken = new ArrayList<>(form.parameters().stream()
                .map(parameter -> parameter.name() + ": " + parameter.type())
                .toList());
        final @Nullable String block = form.block();
        if (block != null) {
            taken.add("blk: " + block);
        }
        final String result = RubyRbiTypes.result(form.returns());
        final String line = "sig { " + generic
                + (taken.isEmpty() ? result.substring(1) : "params(" + String.join(", ", taken) + ")" + result) + " }";
        if (taken.isEmpty() || indent().length() + line.length() <= LINE_LIMIT) {
            return List.of(line);
        }
        final List<String> lines = new ArrayList<>(List.of("sig do", "  " + generic + "params("));
        for (int i = 0; i < taken.size(); i++) {
            lines.add("    " + taken.get(i) + (i == taken.size() - 1 ? "" : ","));
        }
        lines.add("  )" + result);
        lines.add("end");
        return lines;
    }

    private void write(final Last kind, final String... lines) {
        if (!out.isEmpty() && last != Last.OPENING && !(last == Last.CONSTANT && kind == Last.CONSTANT)) {
            out.append('\n');
        }
        final String indent = indent();
        comments.forEach(comment -> out.append(indent).append(comment).append('\n'));
        comments.clear();
        for (final String line : lines) {
            out.append(indent).append(line).append('\n');
        }
        last = kind;
    }

    private String indent() {
        return "  ".repeat(scopes.size());
    }
}

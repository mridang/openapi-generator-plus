package io.github.mridang.codegen.generators.model;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.CamelizeOption;
import org.openapitools.codegen.utils.StringUtils;

/**
 * Decides the expression that reads or writes a value of a {@link Shape}.
 *
 * <p>A language declares its syntax as rules: in a named set, a condition on the shape and the text
 * to write when it holds. The selection, the order and the descent into items are decided here. A
 * condition is a comma-separated list of shape flags, each optionally negated with {@code !}; every
 * rule of a set whose condition holds contributes its text, in declaration order; an empty condition
 * always holds.
 *
 * <p>The text may contain {@code %{type}}, {@code %{raw}} and {@code %{ref}} (the shape's printed
 * type, raw type and referenced name), {@code %{fn}} (the stem of a tuple's codec functions),
 * {@code %{name}} and {@code %{wire}} (the field's name and wire literal), {@code %{self:set}} and
 * {@code %{item:set}} (another set applied to the shape or to its item), and {@code %{flag?text}}
 * (the text when the flag holds; {@code !flag} negates).
 */
public final class ShapeCodec {

    private static final ShapeCodec NONE = new ShapeCodec();

    private final Map<String, List<Rule>> sets = new HashMap<>();

    private static final class Rule {
        private final String condition;
        private final String text;

        Rule(String condition, String text) {
            this.condition = condition;
            this.text = text;
        }
    }

    /** A codec with no rules, for a language whose templates print none of its expressions. */
    public static ShapeCodec none() {
        return NONE;
    }

    /** An empty codec to declare rules on. */
    public static ShapeCodec declare() {
        return new ShapeCodec();
    }

    /**
     * Adds a rule to the end of a set.
     *
     * @param set the name of the set
     * @param condition the flags that must hold
     * @param text what the rule writes
     * @return this codec
     */
    public ShapeCodec rule(String set, String condition, String text) {
        sets.computeIfAbsent(set, key -> new ArrayList<>()).add(new Rule(condition, text));
        return this;
    }

    /**
     * The text a set writes for a shape.
     *
     * @param set the name of the set
     * @param shape the value's shape
     * @param name the field's name, or empty outside a field
     * @param wire the field's wire literal, or empty outside a field
     * @return the text of every rule of the set whose condition holds
     */
    public String render(String set, Shape shape, String name, String wire) {
        final List<Rule> rules = sets.get(set);
        if (rules == null) {
            throw new IllegalArgumentException("No shape codec set named " + set);
        }
        final StringBuilder out = new StringBuilder();
        for (final Rule rule : rules) {
            if (holds(rule.condition, shape)) {
                expand(rule.text, shape, name, wire, out);
            }
        }
        return out.toString();
    }

    private void expand(String text, Shape shape, String name, String wire, StringBuilder out) {
        int from = 0;
        for (int open = text.indexOf("%{"); open >= 0; open = text.indexOf("%{", from)) {
            out.append(text, from, open);
            final int close = text.indexOf('}', open);
            out.append(placeholder(text.substring(open + 2, close), shape, name, wire));
            from = close + 1;
        }
        out.append(text, from, text.length());
    }

    private String placeholder(String body, Shape shape, String name, String wire) {
        final int condition = body.indexOf('?');
        if (condition >= 0) {
            return holds(body.substring(0, condition), shape) ? body.substring(condition + 1) : "";
        }
        if (body.startsWith("self:")) {
            return render(body.substring(5), shape, name, wire);
        }
        if (body.startsWith("item:")) {
            final Shape item = shape.item();
            return item == null ? "" : render(body.substring(5), item, name, wire);
        }
        switch (body) {
            case "type":
                return shape.typeText();
            case "raw":
                return String.valueOf(shape.rawText());
            case "ref":
                return String.valueOf(shape.refName());
            case "fn":
                return functionStem(shape.typeText());
            case "name":
                return name;
            case "wire":
                return wire;
            default:
                throw new IllegalArgumentException("Unknown shape codec placeholder " + body);
        }
    }

    /** The stem of the names of the functions that read and write a tuple of the given type. */
    public static String functionStem(String type) {
        return StringUtils.camelize(type, CamelizeOption.LOWERCASE_FIRST_LETTER);
    }

    private static boolean holds(String condition, Shape shape) {
        if (condition.isEmpty()) {
            return true;
        }
        for (final String term : condition.split(",", -1)) {
            final boolean negated = term.startsWith("!");
            if (flag(negated ? term.substring(1) : term, shape) == negated) {
                return false;
            }
        }
        return true;
    }

    private static boolean flag(String name, Shape shape) {
        switch (name) {
            case "list": return shape.list();
            case "map": return shape.map();
            case "tuple": return shape.tuple();
            case "object": return shape.object();
            case "enumeration": return shape.enumeration();
            case "union": return shape.union();
            case "nullable": return shape.nullable();
            case "unique": return shape.unique();
            case "castable": return shape.castable();
            case "projected": return shape.projected();
            case "named": return shape.named();
            case "asIs": return shape.asIs();
            case "int32": return shape.int32();
            case "int64": return shape.int64();
            case "unformattedInteger": return shape.unformattedInteger();
            case "floating": return shape.floating();
            case "floatLike": return shape.floatLike();
            case "decimal": return shape.decimal();
            case "declaredDecimalNumber": return shape.declaredDecimalNumber();
            case "decimalString": return shape.decimalString();
            case "bool": return shape.bool();
            case "text": return shape.text();
            case "uri": return shape.uri();
            case "ipv4": return shape.ipv4();
            case "ipv6": return shape.ipv6();
            case "uuid": return shape.uuid();
            case "date": return shape.date();
            case "dateTime": return shape.dateTime();
            case "time": return shape.time();
            case "duration": return shape.duration();
            case "bytes": return shape.bytes();
            case "secret": return shape.secret();
            default: throw new IllegalArgumentException("Unknown shape flag " + name);
        }
    }

    /** The sets of a codec applied to one shape, as a map a template looks expressions up in. */
    static Map<String, String> view(ShapeCodec codec, Shape shape, String name, String wire) {
        return new AbstractMap<String, String>() {
            @Override
            @Nullable
            public String get(Object key) {
                return codec.render(String.valueOf(key), shape, name, wire);
            }

            @Override
            public boolean containsKey(Object key) {
                return codec.sets.containsKey(String.valueOf(key));
            }

            @Override
            public Set<Map.Entry<String, String>> entrySet() {
                return Set.of();
            }
        };
    }
}

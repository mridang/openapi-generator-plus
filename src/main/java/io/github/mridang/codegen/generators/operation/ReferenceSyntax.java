package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.openapitools.codegen.CodegenParameter;

/**
 * How a language writes the calls of the reference page: an argument, the Options object, and an
 * argument that no value can be made up for, which the example takes as a parameter of its function.
 * Every pattern is one line; the layout around the call is in the template of the page.
 */
public final class ReferenceSyntax {

    private static final Pattern STRINGS = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'");
    private static final Pattern NAME = Pattern.compile("(?<![\\w$.:\\\\])[A-Za-z_]\\w*");
    private static final String ARGUMENT = "argument";
    private static final String PARAMETER = "parameter";

    private final ArgumentSyntax slots = new ArgumentSyntax();
    private String options = "%{type}(%{fields})";
    private String field = "%{name}: %{value}";
    private List<String> printImports = List.of();
    private String variable = "%{name}";
    private String streamTail = "";
    private String mediaTypeTail = "";
    private boolean dropsTrailing = true;
    private boolean dropsAfterRequiredOptions = true;
    private boolean dropsOnStreams = true;
    private Function<CodegenParameter, String> fieldName = parameter -> parameter.paramName;
    private Function<CodegenParameter, String> fieldType = parameter -> parameter.dataType;
    private Predicate<CodegenParameter> fieldTakesValue = parameter -> true;
    private BiFunction<CodegenParameter, String, String> fieldValue = (parameter, value) -> value;
    private BiFunction<CodegenParameter, String, String> fieldArgument = (parameter, name) -> name;
    private List<String> order = List.of();
    private UnaryOperator<String> literals = UnaryOperator.identity();
    private UnaryOperator<String> types = UnaryOperator.identity();
    private java.util.function.BinaryOperator<String> passing = (type, value) -> value;
    private BiFunction<List<String>, List<String>, List<String>> imports = (values, types) -> List.of();
    private BiFunction<List<String>, List<String>, List<String>> names = (values, types) -> List.of();

    /**
     * Declares how an argument of a slot is passed. A slot the caller may leave out ends in {@code ?} and
     * is written with an empty pattern when the call leaves it out.
     *
     * @param slot the slot, as {@link ArgumentSyntax} names it
     * @param pattern the text, with {@code %{name}} and {@code %{value}}
     * @return this syntax
     */
    public ReferenceSyntax argument(String slot, String pattern) {
        slots.form(ARGUMENT, slot, pattern);
        return this;
    }

    /**
     * Declares how the function of an example takes an argument it cannot make up.
     *
     * @param slot the slot, as {@link ArgumentSyntax} names it
     * @param pattern the text, with {@code %{name}} and {@code %{type}}
     * @return this syntax
     */
    public ReferenceSyntax parameter(String slot, String pattern) {
        slots.form(PARAMETER, slot, pattern);
        return this;
    }

    /**
     * Declares how an Options object is built from its required fields.
     *
     * @param object the object, with {@code %{type}} and {@code %{fields}}
     * @param member one field, with {@code %{name}} and {@code %{value}}
     * @return this syntax
     */
    public ReferenceSyntax options(String object, String member) {
        this.options = OptionalBlock.oneLine("options", object);
        this.field = OptionalBlock.oneLine("field", member);
        return this;
    }

    /**
     * Declares the name an Options field has where it is set, when it is not the parameter's name.
     *
     * @param name the name of a parameter's field
     * @return this syntax
     */
    public ReferenceSyntax fieldName(Function<CodegenParameter, String> name) {
        this.fieldName = name;
        return this;
    }

    /**
     * Declares the type an Options field is declared with, when it is not the parameter's type.
     *
     * @param type the type of a parameter's field
     * @return this syntax
     */
    public ReferenceSyntax fieldType(Function<CodegenParameter, String> type) {
        this.fieldType = type;
        return this;
    }

    /**
     * Declares what an example that prints imports, in a language that has no built-in way to print.
     *
     * @param names the packages
     * @return this syntax
     */
    public ReferenceSyntax printImports(String... names) {
        this.printImports = List.of(names);
        return this;
    }

    List<String> printImports() {
        return printImports;
    }

    /**
     * Declares how the function of an example names one of its own parameters.
     *
     * @param pattern the text, with {@code %{name}}
     * @return this syntax
     */
    public ReferenceSyntax variable(String pattern) {
        this.variable = OptionalBlock.oneLine("variable", pattern);
        return this;
    }

    /**
     * Declares how a value is given to an Options field, such as the wrapper of a nullable one.
     *
     * @param form the text given, from the parameter and the value
     * @return this syntax
     */
    public ReferenceSyntax fieldValue(BiFunction<CodegenParameter, String, String> form) {
        this.fieldValue = form;
        return this;
    }

    /**
     * Declares how a parameter of the example's function is given to an Options field, when the two differ
     * in type.
     *
     * @param form the text given, from the parameter and its name
     * @return this syntax
     */
    public ReferenceSyntax fieldArgument(BiFunction<CodegenParameter, String, String> form) {
        this.fieldArgument = form;
        return this;
    }

    /**
     * Declares the order of the slots in a signature, in a language that does not put the required
     * arguments first.
     *
     * @param kinds the kinds of the slots, as {@link ArgumentSyntax} names them
     * @return this syntax
     */
    public ReferenceSyntax order(String... kinds) {
        this.order = List.of(kinds);
        return this;
    }

    /** The place of a slot in the signature; every slot has the same one when the language declares no order. */
    int place(@javax.annotation.Nullable Object kind) {
        return order.indexOf(String.valueOf(kind));
    }

    /**
     * Declares the Options fields a literal can be given to; any other field is an argument of the example.
     *
     * @param takesValue whether the field of a parameter takes a literal
     * @return this syntax
     */
    public ReferenceSyntax fieldTakesValue(Predicate<CodegenParameter> takesValue) {
        this.fieldTakesValue = takesValue;
        return this;
    }

    /**
     * Declares what a stream method takes after its declared arguments, in a language that has no
     * optional arguments.
     *
     * @param argument the argument passed last
     * @return this syntax
     */
    public ReferenceSyntax streamTail(String argument) {
        this.streamTail = OptionalBlock.oneLine("streamTail", argument);
        return this;
    }

    /**
     * Declares what the method of an operation that offers a choice of request media types takes last,
     * in a language that has no optional arguments.
     *
     * @param argument the argument passed last
     * @return this syntax
     */
    public ReferenceSyntax mediaTypeTail(String argument) {
        this.mediaTypeTail = OptionalBlock.oneLine("mediaTypeTail", argument);
        return this;
    }

    /**
     * Declares that every argument is passed, because the language has no optional arguments.
     *
     * @return this syntax
     */
    public ReferenceSyntax everyArgument() {
        this.dropsTrailing = false;
        return this;
    }

    /**
     * Declares that an optional body is passed when the Options object is required, because the method then
     * has no form without it.
     *
     * @return this syntax
     */
    public ReferenceSyntax bodyAfterRequiredOptions() {
        this.dropsAfterRequiredOptions = false;
        return this;
    }

    /**
     * Declares that a stream method has no form without its optional arguments.
     *
     * @return this syntax
     */
    public ReferenceSyntax everyStreamArgument() {
        this.dropsOnStreams = false;
        return this;
    }

    /**
     * Declares how a type written for the inside of the SDK reads in a caller's file.
     *
     * @param spelling the change of the type's text
     * @return this syntax
     */
    public ReferenceSyntax types(UnaryOperator<String> spelling) {
        this.types = spelling;
        return this;
    }

    /**
     * Declares how a value is passed to an argument of a type, such as a reference to it.
     *
     * @param form the text passed, from the type and the value
     * @return this syntax
     */
    public ReferenceSyntax passing(java.util.function.BinaryOperator<String> form) {
        this.passing = form;
        return this;
    }

    /**
     * Declares how a literal written for the inside of the SDK reads in a caller's file.
     *
     * @param spelling the change of the literal's text
     * @return this syntax
     */
    public ReferenceSyntax literals(UnaryOperator<String> spelling) {
        this.literals = spelling;
        return this;
    }

    /**
     * Declares the import lines of an example.
     *
     * @param lines the lines for the values it writes and the types its function names
     * @return this syntax
     */
    public ReferenceSyntax imports(BiFunction<List<String>, List<String>, List<String>> lines) {
        this.imports = lines;
        return this;
    }

    /**
     * Declares the names an example imports beside the client, in a language that lists them in one line.
     *
     * @param listed the names for the values it writes and the types its function names
     * @return this syntax
     */
    public ReferenceSyntax names(BiFunction<List<String>, List<String>, List<String>> listed) {
        this.names = listed;
        return this;
    }

    List<String> names(List<String> values, List<String> types) {
        return names.apply(values, types).stream().distinct().sorted().toList();
    }

    String argument(String kind, boolean omitted, String name, String value) {
        return slots.write(kind, omitted, name, "").getOrDefault(ARGUMENT, value).replace("%{value}", value);
    }

    String parameter(String kind, boolean optional, String name, String type) {
        return slots.write(kind, optional, name, type).getOrDefault(PARAMETER, name);
    }

    String options(String type, List<String> fields) {
        return options.replace("%{type}", type).replace("%{fields}", String.join(", ", fields));
    }

    String field(CodegenParameter parameter, String value) {
        return field.replace("%{name}", fieldName.apply(parameter))
                .replace("%{value}", fieldValue.apply(parameter, value));
    }

    /** A field given a parameter of the example's function. */
    String argumentField(CodegenParameter parameter, String name) {
        return field.replace("%{name}", fieldName.apply(parameter))
                .replace("%{value}", fieldArgument.apply(parameter, name));
    }

    boolean fieldTakesValue(CodegenParameter parameter) {
        return fieldTakesValue.test(parameter);
    }

    String fieldType(CodegenParameter parameter) {
        return fieldType.apply(parameter);
    }

    String mediaTypeTail() {
        return mediaTypeTail;
    }

    boolean dropsTrailing(boolean streams, boolean optionsRequired) {
        return dropsTrailing && (dropsOnStreams || !streams) && (dropsAfterRequiredOptions || !optionsRequired);
    }

    String type(String text) {
        return types.apply(text);
    }

    String passing(String type, String value) {
        return passing.apply(type, value);
    }

    String literal(String text) {
        return literals.apply(text);
    }

    String named(String name) {
        return variable.replace("%{name}", name);
    }

    String streamTail() {
        return streamTail;
    }

    List<String> imports(List<String> values, List<String> types) {
        return imports.apply(values, types).stream().distinct().sorted().toList();
    }

    /**
     * The names of a set that a piece of code uses outside its string literals.
     *
     * @param code the pieces of code
     * @param known the names to look for
     * @return the names found, each once, in the order of the code
     */
    public static List<String> namesIn(List<String> code, Predicate<String> known) {
        final List<String> found = new ArrayList<>();
        for (final String each : code) {
            final java.util.regex.Matcher names = NAME.matcher(STRINGS.matcher(each).replaceAll("\"\""));
            while (names.find()) {
                if (known.test(names.group()) && !found.contains(names.group())) {
                    found.add(names.group());
                }
            }
        }
        return found;
    }

    /**
     * Rewrites a piece of code and leaves its string literals as they are.
     *
     * @param code the code
     * @param spelling the change of the code between two strings
     * @return the changed code
     */
    public static String outsideStrings(String code, UnaryOperator<String> spelling) {
        final StringBuilder out = new StringBuilder();
        final java.util.regex.Matcher strings = STRINGS.matcher(code);
        int from = 0;
        while (strings.find()) {
            out.append(spelling.apply(code.substring(from, strings.start()))).append(strings.group());
            from = strings.end();
        }
        return out.append(spelling.apply(code.substring(from))).toString();
    }

    /**
     * Rewrites the names of a piece of code that belong to a set, outside its string literals.
     *
     * @param code the code
     * @param known the names to rewrite
     * @param spelling the text of a name
     * @return the code with the names rewritten
     */
    public static String rename(String code, Predicate<String> known, UnaryOperator<String> spelling) {
        return outsideStrings(code, plain -> renamePlain(plain, known, spelling));
    }

    private static String renamePlain(String code, Predicate<String> known, UnaryOperator<String> spelling) {
        return NAME.matcher(code).replaceAll(match -> java.util.regex.Matcher.quoteReplacement(
                known.test(match.group()) ? spelling.apply(match.group()) : match.group()));
    }
}

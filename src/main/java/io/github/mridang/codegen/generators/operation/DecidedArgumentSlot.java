package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Which slot of a method signature one argument fills. A template reads it from {@code decided} inside the
 * argument and prints the form of that slot.
 */
public final class DecidedArgumentSlot {

    private Map<String, Object> argument = Map.of();
    private UnaryOperator<String> signatureType = UnaryOperator.identity();
    private ArgumentSyntax syntax = new ArgumentSyntax();

    private final String kind;

    /**
     * Creates the slot.
     *
     * @param kind the kind of the argument: {@code path}, {@code body}, {@code options} or {@code server}
     */
    public DecidedArgumentSlot(String kind) {
        this.kind = kind;
    }

    /** Whether the argument is a path parameter. */
    public boolean slotPath() {
        return "path".equals(kind);
    }

    /** Whether the argument is the request body. */
    public boolean slotBody() {
        return "body".equals(kind);
    }

    /** Whether the argument is the Options object. */
    public boolean slotOptions() {
        return "options".equals(kind);
    }

    /** Whether the argument is the server selector. */
    public boolean slotServer() {
        return "server".equals(kind);
    }

    /** The argument's type as the language spells it in a signature annotation. */
    public String slotSignatureType() {
        final Object type = argument.get("dataType");
        return signatureType.apply(type == null ? "" : type.toString());
    }

    /** Each form as a block of one line, or none when the form is empty. */
    public Map<String, List<String>> slotLines() {
        return OptionalBlock.lines(slotText());
    }

    /** The argument in each form the language declares, by form name. */
    public Map<String, String> slotText() {
        final Object name = argument.get("paramName");
        final Object type = argument.get("dataType");
        final Object accepted = argument.getOrDefault("acceptedType", type);
        return syntax.write(kind, Boolean.TRUE.equals(argument.get("nullable")),
                name == null ? "" : name.toString(), type == null ? "" : type.toString(),
                accepted == null ? "" : accepted.toString());
    }

    /**
     * Gives the slot the forms the language writes an argument in.
     *
     * @param forms the language's argument syntax
     * @return this slot
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "the syntax is the language's declaration and is only read")
    public DecidedArgumentSlot withSyntax(ArgumentSyntax forms) {
        this.syntax = forms;
        return this;
    }

    /**
     * Gives the slot its argument and the language's spelling of a type in a signature annotation.
     *
     * @param entry the signature entry, read when the template asks
     * @param spelling the spelling of a printed type
     * @return this slot
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "the entry is read when the template asks, after later passes completed it")
    public DecidedArgumentSlot withSignatureType(Map<String, Object> entry, UnaryOperator<String> spelling) {
        this.argument = entry;
        this.signatureType = spelling;
        return this;
    }
}

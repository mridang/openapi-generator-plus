package io.github.mridang.codegen.generators.operation;

import java.util.function.BinaryOperator;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * How one language writes a typed response header (D168). It holds idiom only: the type and the parser of a
 * value kind, the spelling of a list and of a field name, and the escaping of a description. Which headers an
 * operation has, their kinds and what a file needs to parse them are decided by {@link DecidedResponseHeaders}.
 */
public final class ResponseHeaderDialect {

    /** The kind of one header value. */
    public enum Kind {
        STRING("string"), INTEGER("integer"), LONG("long"), NUMBER("number"), BOOLEAN("boolean"),
        DATE_TIME("date-time");

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        /** The name of the kind, as the D168 error message writes it. */
        public String key() {
            return key;
        }
    }

    /** How a language reads a declared {@code Set-Cookie} header, whose lines may hold a comma. */
    public enum SetCookie {
        /** Like any other header. */
        NONE,
        /** Marked for the template, with the declared shape and type. */
        MARKED,
        /** A list of its lines, typed by the declared kind. */
        LINES,
        /** A list of its lines, each a string. */
        LINES_OF_STRINGS
    }

    /** The parser a value needs. */
    public enum Parser {
        NONE, INTEGER, LONG, INT64, FLOAT, DOUBLE, DECIMAL, BOOLEAN, DATE_TIME
    }

    /** The type of one header value and how it is parsed. */
    public static final class Value {
        private final String type;
        private final Parser parser;
        @Nullable
        private final String call;

        private Value(String type, Parser parser, @Nullable String call) {
            this.type = type;
            this.parser = parser;
            this.call = call;
        }

        /**
         * A value with a type, a parser and what the template prints for the parser.
         *
         * @param type the type as the language writes it
         * @param parser the parser the value needs
         * @param call what the template prints for the parser, or null
         * @return the value
         */
        public static Value of(String type, Parser parser, @Nullable String call) {
            return new Value(type, parser, call);
        }

        /** A value read as it is. */
        public static Value text(String type) {
            return new Value(type, Parser.NONE, null);
        }
    }

    /** Gives the type and the parser of a value. */
    @FunctionalInterface
    public interface Values {
        /**
         * Returns the type and parser of a value.
         *
         * @param kind the kind of the value
         * @param declaredType the type the schema of the value has in the language
         * @return the type and parser of the value
         */
        Value of(Kind kind, String declaredType);
    }

    /** Spells the type of a header field from the type of one value. */
    @FunctionalInterface
    public interface Fields {
        /**
         * Returns the type of a field.
         *
         * @param item the type of one value
         * @param list whether the field holds a list
         * @return the type of the field
         */
        String of(String item, boolean list);
    }

    /** Writes the expression that parses one value. */
    @FunctionalInterface
    public interface Reads {
        /**
         * Returns the expression that parses one value.
         *
         * @param header the header, whose kind is not a string
         * @param text the expression that holds the text of the value
         * @return the expression that parses the text
         */
        String of(DecidedResponseHeaders.Header header, String text);
    }

    private final SetCookie setCookie;
    private final Values values;
    private Reads reads = (header, text) -> text;
    private Fields fields = (item, list) -> item;
    @Nullable
    private Fields docTypes;
    private UnaryOperator<String> descriptions = UnaryOperator.identity();
    private BinaryOperator<String> fieldNames = (wireName, varName) -> varName;

    private ResponseHeaderDialect(SetCookie setCookie, Values values) {
        this.setCookie = setCookie;
        this.values = values;
    }

    /**
     * A dialect whose fields have the type of their value.
     *
     * @param setCookie how the language reads a declared {@code Set-Cookie}
     * @param values the type and parser of each value
     * @return a dialect whose fields have the type of their value
     */
    public static ResponseHeaderDialect of(SetCookie setCookie, Values values) {
        return new ResponseHeaderDialect(setCookie, values);
    }

    /** Sets how the type of a field is spelled. */
    public ResponseHeaderDialect fields(Fields spelling) {
        this.fields = spelling;
        return this;
    }

    /** Sets how one value is parsed, for a language whose template prints the expression. */
    public ResponseHeaderDialect reads(Reads expression) {
        this.reads = expression;
        return this;
    }

    /** Sets how the type of a field is spelled where it is documented or declared a second time. */
    public ResponseHeaderDialect docTypes(Fields spelling) {
        this.docTypes = spelling;
        return this;
    }

    /** Sets how the description of a header is prepared for the doc comment. */
    public ResponseHeaderDialect descriptions(UnaryOperator<String> escaping) {
        this.descriptions = escaping;
        return this;
    }

    /** Sets the name of a field, from the wire name of the header and the name the base class gave it. */
    public ResponseHeaderDialect fieldNames(BinaryOperator<String> naming) {
        this.fieldNames = naming;
        return this;
    }

    SetCookie setCookie() {
        return setCookie;
    }

    String type(Value value) {
        return value.type;
    }

    Parser parser(Value value) {
        return value.parser;
    }

    @Nullable
    String call(Value value) {
        return value.call;
    }

    Value value(Kind kind, String declaredType) {
        return values.of(kind, declaredType);
    }

    String read(DecidedResponseHeaders.Header header, String text) {
        return reads.of(header, text);
    }

    String field(String item, boolean list) {
        return fields.of(item, list);
    }

    String docType(String item, boolean list) {
        return (docTypes == null ? fields : docTypes).of(item, list);
    }

    @Nullable
    String description(String description) {
        return descriptions.apply(description);
    }

    String fieldName(String wireName, String varName) {
        return fieldNames.apply(wireName, varName);
    }
}

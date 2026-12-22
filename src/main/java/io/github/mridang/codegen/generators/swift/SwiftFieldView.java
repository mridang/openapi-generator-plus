package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Shape;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * One stored field of a Swift model as the logicless model templates print it: which statement
 * decodes it, which one encodes it, and the values those statements print. Every choice is a list
 * of no items or one.
 */
public final class SwiftFieldView {

    private final DecidedModel.Field field;
    private final int index;
    private final boolean last;

    SwiftFieldView(DecidedModel.Field field, int index, boolean last) {
        this.field = field;
        this.index = index;
        this.last = last;
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private boolean shape(Predicate<Shape> test) {
        final Shape shape = field.shape();
        return shape != null && test.test(shape);
    }

    private boolean item(Predicate<Shape> test) {
        return shape(shape -> {
            final Shape item = shape.item();
            return item != null && test.test(item);
        });
    }

    private boolean required() {
        return field.required();
    }

    private boolean defaulted() {
        return OptionalBlock.isSet(field.defaultText());
    }

    /** The name of the property. */
    public String name() {
        return field.name();
    }

    /** The value a mirror shows for the property: its name, or the mask when the property is redacted. */
    public String mirroredValue() {
        return mirroredValue(field.redacted(), field.name());
    }

    static String mirroredValue(boolean redacted, String name) {
        return redacted ? "\"***\" as Any" : name + " as Any";
    }

    /** The declared type of the property. */
    public String typeText() {
        return field.typeText();
    }

    /** The type of a present value of the property. */
    public String valueTypeText() {
        return Objects.toString(field.valueTypeText(), "");
    }

    /** The key of the property on the wire, as the inside of a string literal. */
    public String wireLiteral() {
        return Objects.toString(field.wireLiteral(), "");
    }

    /** The forms of the property that depend on whether it may be absent. */
    public Map<String, String> fieldText() {
        return field.fieldText();
    }

    /** The expressions that read and write the property. */
    public Map<String, String> coded() {
        return field.coded();
    }

    /** The default of the property, empty when it has none. */
    public String defaultText() {
        return Objects.toString(field.defaultText(), "");
    }

    /** The position of the property, counted from one. */
    public int position() {
        return index + 1;
    }

    /** What follows the property in a list on one line. */
    public String separator() {
        return last ? "" : ", ";
    }

    /** What follows the property in a conjunction. */
    public String conjunction() {
        return last ? "" : " && ";
    }

    /** The values of this view by name, as blocks of one item or none. */
    public java.util.Map<String, List<Object>> opt() {
        return io.github.mridang.codegen.generators.DecidedFlags.value(this);
    }

    /**
     * The default clause of the initialiser parameter: the schema default when the schema declares one, else
     * {@code nil} for an optional field, else nothing.
     */
    public String initDefault() {
        return initDefault(defaulted() ? defaultText() : null, required());
    }

    /** The default clause for a field whose schema default (or null) and requiredness are given. */
    static String initDefault(@javax.annotation.Nullable String defaultText, boolean required) {
        if (defaultText != null) {
            return " = " + defaultText;
        }
        return required ? "" : " = nil";
    }

    /** The checked number reader of the property, when it has one. */
    private boolean checked() {
        return OptionalBlock.isSet(field.checkedNumber());
    }

    /** The arity of the tuple the property holds, when it holds one. */
    public List<Integer> tuples() {
        return OptionalBlock.of(field.tupleArity());
    }

    /** One item when the property holds no tuple. */
    public List<Boolean> singles() {
        return when(field.tupleArity() == null);
    }

    /** The comparison of the property of two models: the tuple comparison when it holds a tuple, else {@code ==}. */
    public String equality() {
        return equality(field.name(), field.tupleArity());
    }

    static String equality(final String name, @javax.annotation.Nullable final Integer arity) {
        return arity == null
                ? "lhs." + name + " == rhs." + name
                : "ObjectSerializer.sameTuple" + arity + "(lhs." + name + ", rhs." + name + ")";
    }

    /** The member access of each element of the tuple the property holds, such as {@code .0}. */
    public List<String> tupleSlots() {
        return memberAccess(field.tupleSlots());
    }

    /** The member access of each element index, such as {@code .0} for index {@code 0}. */
    static List<String> memberAccess(List<String> indexes) {
        final List<String> slots = new java.util.ArrayList<>();
        for (final String index : indexes) {
            slots.add("." + index);
        }
        return slots;
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(field, this);
    }

    /** The flags of the shared views this view reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(field, this);
    }


    /** One item when the value must be an absolute URI. */
    public boolean uriChecks() {
        return shape(Shape::uri);
    }

    /** One item when the value must be an IPv4 address. */
    public boolean ipv4Checks() {
        return shape(Shape::ipv4);
    }

    /** One item when the value must be an IPv6 address. */
    public boolean ipv6Checks() {
        return shape(Shape::ipv6);
    }

    /** One item when every item must be an IPv4 address. */
    public boolean ipv4ItemChecks() {
        return item(Shape::ipv4);
    }

    /** One item when every item must be an IPv6 address. */
    public boolean ipv6ItemChecks() {
        return item(Shape::ipv6);
    }

    enum Codec {
        TUPLE, DECIMAL, CHECKED, TEMPORAL_CONTAINER, TEMPORAL, PLAIN
    }

    Codec decoder() {
        if (field.tupleArity() != null) {
            return Codec.TUPLE;
        }
        if (shape(Shape::decimalString)) {
            return Codec.DECIMAL;
        }
        if (checked()) {
            return Codec.CHECKED;
        }
        return temporalOrPlain();
    }

    private Codec temporalOrPlain() {
        if (!field.holdsTemporal()) {
            return Codec.PLAIN;
        }
        return shape(Shape::list) || shape(Shape::map) ? Codec.TEMPORAL_CONTAINER : Codec.TEMPORAL;
    }

    private List<Boolean> decodes(Codec codec, boolean printed) {
        return when(decoder() == codec && printed);
    }

    private boolean nullable() {
        return field.nullable();
    }

    /** One item for a required decimal that may be null. */
    public List<Boolean> nullableDecimalReads() {
        return decodes(Codec.DECIMAL, required() && nullable());
    }

    /** One item for a required decimal. */
    public List<Boolean> requiredDecimalReads() {
        return decodes(Codec.DECIMAL, required() && !nullable());
    }

    /** One item for an optional decimal with a default. */
    public List<Boolean> defaultedDecimalReads() {
        return decodes(Codec.DECIMAL, !required() && defaulted());
    }

    /** One item for an optional decimal. */
    public List<Boolean> optionalDecimalReads() {
        return decodes(Codec.DECIMAL, !required() && !defaulted());
    }

    /** The reader of a checked number with a default. */
    @javax.annotation.Nullable
    public String defaultedCheckedReads() {
        return decoder() == Codec.CHECKED && defaulted() ? field.checkedNumber() : null;
    }

    /** The reader of a checked number without a default. */
    @javax.annotation.Nullable
    public String checkedReads() {
        return decoder() == Codec.CHECKED && !defaulted() ? field.checkedNumber() : null;
    }

    /** One item for a list or map of temporal values. */
    public List<Boolean> temporalContainers() {
        return decodes(Codec.TEMPORAL_CONTAINER, true);
    }

    /** One item for a required temporal value. */
    public List<Boolean> requiredTemporalReads() {
        return decodes(Codec.TEMPORAL, required());
    }

    /** One item for an optional temporal value with a default. */
    public List<Boolean> defaultedTemporalReads() {
        return decodes(Codec.TEMPORAL, !required() && defaulted());
    }

    /** One item for an optional temporal value. */
    public List<Boolean> optionalTemporalReads() {
        return decodes(Codec.TEMPORAL, !required() && !defaulted());
    }

    /** One item for a required value with a default. */
    public List<Boolean> requiredDefaultedReads() {
        return decodes(Codec.PLAIN, required() && defaulted());
    }

    /** One item for a required value. */
    public List<Boolean> requiredReads() {
        return decodes(Codec.PLAIN, required() && !defaulted());
    }

    /** One item for an optional value with a default. */
    public List<Boolean> defaultedReads() {
        return decodes(Codec.PLAIN, !required() && defaulted());
    }

    /** One item for an optional value. */
    public List<Boolean> optionalReads() {
        return decodes(Codec.PLAIN, !required() && !defaulted());
    }

    /** One item for a list or map of temporal values that is optional and has a default. */
    public boolean defaultedContainerReads() {
        return !required() && defaulted();
    }

    private String coded(String key) {
        return Objects.toString(coded().get(key), "");
    }

    /** The statement that reads an optional list or map of temporal values, when the property is one. */
    public List<String> optionalContainerReadLines() {
        return !required() && !defaulted()
                ? List.of("self." + name() + " = try container.decodeIfPresent(" + coded("textWire")
                        + ".self, forKey: ." + name() + ").map { " + coded("textDecode") + " }")
                : List.of();
    }

    /** The statement that reads a required list or map of temporal values that may be null. */
    public List<String> nullableContainerReadLines() {
        return required() && nullable()
                ? List.of("self." + name() + " = try container.decode(" + coded("textWire") + "?.self, forKey: ."
                        + name() + ").map { " + coded("textDecode") + " }")
                : List.of();
    }

    /** The statement that reads a required list or map of temporal values. */
    public List<String> requiredContainerReadLines() {
        return required() && !nullable()
                ? List.of("self." + name() + " = try container.decode(" + coded("textWire") + ".self, forKey: ."
                        + name() + ")." + coded("mapper") + " { " + coded("itemDecode") + " }")
                : List.of();
    }

    /** The statement that writes a required list or map of temporal values that may be null. */
    public List<String> nullableContainerWriteLines() {
        return required() && nullable()
                ? List.of("try container.encode(try self." + name() + ".map { " + coded("textEncode") + " }, forKey: ."
                        + name() + ")")
                : List.of();
    }

    /** The statement that writes a required list or map of temporal values. */
    public List<String> requiredContainerWriteLines() {
        return required() && !nullable()
                ? List.of("try container.encode(try self." + name() + "." + coded("mapper") + " { "
                        + coded("itemEncode") + " }, forKey: ." + name() + ")")
                : List.of();
    }

    /** The statement that writes an optional list or map of temporal values. */
    public List<String> optionalContainerWriteLines() {
        return !required()
                ? List.of("try container." + optionalEncoder() + "(try self." + name() + ".map { "
                        + coded("textEncode") + " }, forKey: ." + name() + ")")
                : List.of();
    }

    /** The checks of the values of the property that must be a URI or an IP address, in the order they are made. */
    public List<String> formatCheckLines() {
        final List<String> lines = new java.util.ArrayList<>();
        if (uriChecks()) {
            lines.add("try ObjectSerializer.requireAbsoluteUri(self." + name() + ", property: \"" + wireLiteral() + "\")");
        }
        if (ipv4Checks()) {
            lines.add(ipCheck("ipv4"));
        }
        if (ipv6Checks()) {
            lines.add(ipCheck("ipv6"));
        }
        if (ipv4ItemChecks()) {
            lines.add(ipCheck("ipv4"));
        }
        if (ipv6ItemChecks()) {
            lines.add(ipCheck("ipv6"));
        }
        return lines;
    }

    private String ipCheck(String format) {
        return "try ObjectSerializer.requireIpAddress(self." + name() + ", format: \"" + format + "\", property: \""
                + wireLiteral() + "\")";
    }

    /** How an optional property is written: with its null, or left out when it is nil. */
    public String optionalEncoder() {
        return field.writesNull() ? "encode" : "encodeIfPresent";
    }

    enum Writer {
        TUPLE, DECIMAL, TEMPORAL_CONTAINER, TEMPORAL, UUID, UUID_ITEMS, ORDERED
    }

    Writer encoder() {
        if (field.tupleArity() != null) {
            return Writer.TUPLE;
        }
        if (shape(Shape::decimalString)) {
            return Writer.DECIMAL;
        }
        if (field.holdsTemporal()) {
            return shape(Shape::list) || shape(Shape::map) ? Writer.TEMPORAL_CONTAINER : Writer.TEMPORAL;
        }
        if (shape(Shape::uuid)) {
            return Writer.UUID;
        }
        return item(Shape::uuid) ? Writer.UUID_ITEMS : Writer.ORDERED;
    }

    private List<Boolean> encodes(Writer writer, boolean whenRequired) {
        return when(encoder() == writer && required() == whenRequired);
    }

    /** One item for a required decimal. */
    public List<Boolean> requiredDecimalWrites() {
        return encodes(Writer.DECIMAL, true);
    }

    /** One item for an optional decimal. */
    public List<Boolean> optionalDecimalWrites() {
        return encodes(Writer.DECIMAL, false);
    }

    /** One item for a required temporal value. */
    public List<Boolean> requiredTemporalWrites() {
        return encodes(Writer.TEMPORAL, true);
    }

    /** One item for an optional temporal value. */
    public List<Boolean> optionalTemporalWrites() {
        return encodes(Writer.TEMPORAL, false);
    }

    /** One item for a required UUID. */
    public List<Boolean> requiredUuidWrites() {
        return encodes(Writer.UUID, true);
    }

    /** One item for an optional UUID. */
    public List<Boolean> optionalUuidWrites() {
        return encodes(Writer.UUID, false);
    }

    /** One item for a required collection of UUIDs. */
    public List<Boolean> requiredUuidItemWrites() {
        return encodes(Writer.UUID_ITEMS, true);
    }

    /** One item for an optional collection of UUIDs. */
    public List<Boolean> optionalUuidItemWrites() {
        return encodes(Writer.UUID_ITEMS, false);
    }

    /** One item for any other required value. */
    public List<Boolean> requiredWrites() {
        return encodes(Writer.ORDERED, true);
    }

    /** One item for any other optional value. */
    public List<Boolean> optionalWrites() {
        return encodes(Writer.ORDERED, false);
    }

}

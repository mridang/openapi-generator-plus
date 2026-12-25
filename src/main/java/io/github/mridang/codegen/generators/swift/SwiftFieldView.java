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

    private static final String DECIMAL_MAP = ".map { try ObjectSerializer.decodeDecimalString($0) }";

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
        return mirroredValue(field.redacted(), field.threeState() && field.redacted() ? access() : field.name(),
                field.threeState() || field.typeText().endsWith("?"));
    }

    /**
     * The value a mirror shows for a property: the property itself, the mask for a redacted one, and for a
     * redacted optional one the mask when it is set and nil when it is not.
     */
    static String mirroredValue(boolean redacted, String name, boolean optional) {
        if (!redacted) {
            return name + " as Any";
        }
        return optional ? name + ".map { _ in \"***\" } as Any" : "\"***\" as Any";
    }

    /** The expression that reads the value of the property: its name, or the value a three-state one holds (D460). */
    public String access() {
        return field.valueAccess();
    }

    /**
     * What the decoder assigns the value it read to: the property, or a constant the three-state property is
     * made from (D460).
     */
    public String target() {
        return field.threeState() ? "let " + field.fieldBareName() + "Held" : "self." + name();
    }

    /** The statement that makes a three-state property from the value read and the presence of its key (D460). */
    public List<String> threeStateReadLines() {
        return OptionalBlock.of(field.threeState()
                ? "self." + name() + " = container.contains(." + name() + ") ? ." + "of(" + field.fieldBareName()
                        + "Held) : .absent" : null);
    }

    /** The statement that writes the null of a three-state property, which a write of its value leaves out (D460). */
    public List<String> threeStateWriteLines() {
        return OptionalBlock.of(field.threeState()
                ? "if case .null = self." + name() + " { try container.encodeNil(forKey: ." + name() + ") }" : null);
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
        return field.threeState() ? " = .absent" : initDefault(defaulted() ? defaultText() : null, required());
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

    /** The comparison of the property of two models: the tuple comparison when it holds a tuple, else {@code ==}. */
    public String equality() {
        return equality(field.tupleArity() == null ? field.name() : access(), field.tupleArity());
    }

    static String equality(final String name, @javax.annotation.Nullable final Integer arity) {
        return arity == null
                ? "lhs." + name + " == rhs." + name
                : "ObjectSerializer.sameTuple" + arity + "(lhs." + name + ", rhs." + name + ")";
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

    /** One item for an optional decimal with a default. */
    public List<Boolean> defaultedDecimalReads() {
        return decodes(Codec.DECIMAL, !required() && defaulted());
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

    /** One item for an optional temporal value with a default. */
    public List<Boolean> defaultedTemporalReads() {
        return decodes(Codec.TEMPORAL, !required() && defaulted());
    }

    /** One item for a required value with a default. */
    public List<Boolean> requiredDefaultedReads() {
        return decodes(Codec.PLAIN, required() && defaulted());
    }

    /** One item for an optional value with a default. */
    public List<Boolean> defaultedReads() {
        return decodes(Codec.PLAIN, !required() && defaulted());
    }

    /** One item for a list or map of temporal values that is optional and has a default. */
    public boolean defaultedContainerReads() {
        return !required() && defaulted();
    }

    /** The statement that reads the property, none for one whose read takes its default or has forms of its own. */
    public List<String> readLines() {
        final String key = "forKey: ." + name() + ")";
        final String value = switch (decoder()) {
            case TUPLE -> "try ObjectSerializer.decodeTuple" + form("tupleSuffix") + field.tupleArity() + "(container, " + key;
            case DECIMAL -> decimalRead(key);
            case CHECKED, TEMPORAL_CONTAINER -> null;
            case TEMPORAL -> temporalRead(key);
            case PLAIN -> defaulted() ? null : required()
                    ? "try container.decode(" + typeText() + ".self, " + key
                    : "try container.decodeIfPresent(" + valueTypeText() + ".self, " + key;
        };
        return OptionalBlock.of(value == null ? null : target() + " = " + value);
    }

    @javax.annotation.Nullable
    private String decimalRead(String key) {
        if (!required()) {
            return defaulted() ? null
                    : "try container.decodeIfPresent(String.self, " + key + DECIMAL_MAP;
        }
        return nullable()
                ? "try container.decode(String?.self, " + key + DECIMAL_MAP
                : "try ObjectSerializer.decodeDecimalString(try container.decode(String.self, " + key + ")";
    }

    @javax.annotation.Nullable
    private String temporalRead(String key) {
        if (required()) {
            return form("decodeOpen") + coded("codec") + form("decodeClose");
        }
        return defaulted() ? null
                : "try container.decodeIfPresent(String.self, " + key + ".map { try ObjectSerializer.decode"
                        + coded("codec") + "($0) }";
    }

    /** The statements that add the property to a hasher: a tuple is not Hashable, so its elements are added. */
    public List<String> hashLines() {
        if (field.tupleArity() == null) {
            return List.of("hasher.combine(" + name() + ")");
        }
        return memberAccess(field.tupleSlots()).stream()
                .map(slot -> "hasher.combine(" + name() + form("chain") + slot + ")")
                .toList();
    }

    private String form(String key) {
        return Objects.toString(fieldText().get(key), "");
    }

    private String coded(String key) {
        return Objects.toString(coded().get(key), "");
    }

    /** The statement that reads an optional list or map of temporal values, when the property is one. */
    public List<String> optionalContainerReadLines() {
        return !required() && !defaulted()
                ? List.of(target() + " = try container.decodeIfPresent(" + coded("textWire")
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
                ? List.of("try container." + optionalEncoder() + "(try self." + access() + ".map { "
                        + coded("textEncode") + " }, forKey: ." + name() + ")")
                : List.of();
    }

    /** The checks of the values of the property that must be a URI or an IP address, in the order they are made. */
    public List<String> formatCheckLines() {
        final List<String> lines = new java.util.ArrayList<>();
        if (shape(Shape::uri)) {
            lines.add("try ObjectSerializer.requireAbsoluteUri(self." + access() + ", property: \"" + wireLiteral() + "\")");
        }
        if (shape(Shape::ipv4)) {
            lines.add(ipCheck("ipv4"));
        }
        if (shape(Shape::ipv6)) {
            lines.add(ipCheck("ipv6"));
        }
        if (item(Shape::ipv4)) {
            lines.add(ipCheck("ipv4"));
        }
        if (item(Shape::ipv6)) {
            lines.add(ipCheck("ipv6"));
        }
        return lines;
    }

    private String ipCheck(String format) {
        return "try ObjectSerializer.requireIpAddress(self." + access() + ", format: \"" + format + "\", property: \""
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

    /** The statement that writes the property, none for a list or map of temporal values, which has its own forms. */
    public List<String> writeLines() {
        final String self = "self." + access();
        final String encode = "try container." + (required() ? "encode" : optionalEncoder()) + "(";
        final String value = switch (encoder()) {
            case TUPLE -> null;
            case DECIMAL -> required() ? form("decimalText") : self + ".map { $0.description }";
            case TEMPORAL_CONTAINER -> null;
            case TEMPORAL -> required()
                    ? "try " + form("encodeOpen") + coded("codec") + form("encodeClose")
                    : "try " + self + ".map { try ObjectSerializer.encode" + coded("codec") + "($0) }";
            case UUID -> self + (required() ? form("chain") : "?") + ".uuidString.lowercased()";
            case UUID_ITEMS -> required() ? form("lowercaseUuids")
                    : self + ".map { ObjectSerializer.lowercaseUuids($0) }";
            case ORDERED -> "ObjectSerializer.ordered(" + self + ")";
        };
        if (encoder() == Writer.TUPLE) {
            return List.of("try ObjectSerializer.encodeTuple" + form("tupleSuffix") + field.tupleArity() + "(" + self
                    + ", into: &container, forKey: ." + name() + ")");
        }
        return OptionalBlock.of(value == null ? null : encode + value + ", forKey: ." + name() + ")");
    }
}

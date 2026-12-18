package io.github.mridang.codegen.generators.model;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * The one decision, for all languages, of how the default of a scalar kind is written as a typed
 * value: which {@link ModelDescriptor.DefaultForm} the kind takes and which parts of the declared
 * text fill its pattern. A language only declares the pattern.
 *
 * <p>The parts, by kind:
 * <ul>
 * <li>uri, uuid, ipv4, ipv6, decimal: {@code {0}} the text. A uuid also has {@code {1}} its sixteen
 * bytes, and an address has {@code {1}} its numbers (four octets, or eight groups).</li>
 * <li>bytes and binary: {@code {0}} the declared text, {@code {1}} the bytes as numbers,
 * {@code {2}} the bytes as {@code \x} escapes, {@code {3}} the bytes in base64.</li>
 * <li>date: {@code {0}} the text, {@code {1}} to {@code {3}} the year, month and day.</li>
 * <li>date-time: {@code {0}} the text, {@code {1}} the seconds since the epoch, {@code {2}} to
 * {@code {8}} the fields down to the nanosecond, {@code {9}} the offset in seconds.</li>
 * <li>time: {@code {0}} the text, {@code {1}} to {@code {4}} the hour, minute, second and
 * nanosecond.</li>
 * <li>duration: {@code {0}} the text, {@code {1}} the whole seconds, {@code {2}} the nanoseconds of
 * the second, {@code {3}} all microseconds, {@code {4}} all nanoseconds, {@code {5}} the
 * attoseconds of the second.</li>
 * </ul>
 */
public final class ScalarDefaults {

    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3}\\.){3}\\d{1,3}");
    private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");
    private static final Pattern UUID = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private static final String[] NONE = new String[0];

    private ScalarDefaults() {
    }

    /** The default form a kind takes, or null for a kind whose default is a plain literal. */
    @Nullable
    public static ModelDescriptor.DefaultForm formOf(TypeNode.ScalarKind kind) {
        switch (kind) {
            case DATE:
                return ModelDescriptor.DefaultForm.DATE;
            case DATE_TIME:
                return ModelDescriptor.DefaultForm.DATE_TIME;
            case URI:
                return ModelDescriptor.DefaultForm.URI;
            case UUID:
                return ModelDescriptor.DefaultForm.UUID;
            case TIME:
                return ModelDescriptor.DefaultForm.TIME;
            case DURATION:
                return ModelDescriptor.DefaultForm.DURATION;
            case BYTES:
                return ModelDescriptor.DefaultForm.BYTES;
            case BINARY:
                return ModelDescriptor.DefaultForm.BINARY;
            case IPV4:
                return ModelDescriptor.DefaultForm.IPV4;
            case IPV6:
                return ModelDescriptor.DefaultForm.IPV6;
            case DECIMAL:
                return ModelDescriptor.DefaultForm.DECIMAL;
            default:
                return null;
        }
    }

    /**
     * The kind of a string of this format whose default is typed, or null. A date and a date-time are
     * not listed: the generator reads their declared text apart.
     */
    @Nullable
    public static TypeNode.ScalarKind kindOfStringFormat(@Nullable String format) {
        if (format == null) {
            return null;
        }
        switch (format) {
            case "uri":
                return TypeNode.ScalarKind.URI;
            case "uuid":
                return TypeNode.ScalarKind.UUID;
            case "time":
                return TypeNode.ScalarKind.TIME;
            case "duration":
                return TypeNode.ScalarKind.DURATION;
            case "byte":
                return TypeNode.ScalarKind.BYTES;
            case "binary":
                return TypeNode.ScalarKind.BINARY;
            case "ipv4":
                return TypeNode.ScalarKind.IPV4;
            case "ipv6":
                return TypeNode.ScalarKind.IPV6;
            case "decimal":
                return TypeNode.ScalarKind.DECIMAL;
            default:
                return null;
        }
    }

    /**
     * The default of a kind in the descriptor's form for it, layout placeholders kept, or null when
     * the language declares no form (it holds the kind as its string) or the text is no value of the
     * kind.
     */
    @Nullable
    public static String render(ModelDescriptor descriptor, TypeNode.ScalarKind kind, String value) {
        String pattern = pattern(descriptor, kind);
        if (pattern == null) {
            return null;
        }
        String[] parts = parts(descriptor, kind, value);
        if (parts.length == 0) {
            return null;
        }
        for (int i = parts.length; i <= 9; i++) {
            if (pattern.contains("{" + i + "}")) {
                return null;
            }
        }
        return ModelDescriptor.fill(pattern, parts);
    }

    /** True when the language writes a default of the kind as a typed value. */
    static boolean isTyped(ModelDescriptor descriptor, TypeNode.ScalarKind kind) {
        return pattern(descriptor, kind) != null;
    }

    @Nullable
    private static String pattern(ModelDescriptor descriptor, TypeNode.ScalarKind kind) {
        ModelDescriptor.DefaultForm form = formOf(kind);
        if (form == null) {
            return null;
        }
        String pattern = descriptor.defaultForm(form);
        return pattern == null && kind == TypeNode.ScalarKind.DECIMAL
                ? descriptor.literal(Literal.Kind.DECIMAL) : pattern;
    }

    /** The parts of the text, none when it is no value of the kind. */
    private static String[] parts(ModelDescriptor descriptor, TypeNode.ScalarKind kind, String value) {
        String text = descriptor.escapeString(value);
        try {
            switch (kind) {
                case DATE:
                    LocalDate date = LocalDate.parse(value);
                    return new String[] {date.toString(), Integer.toString(date.getYear()),
                        Integer.toString(date.getMonthValue()), Integer.toString(date.getDayOfMonth())};
                case DATE_TIME:
                    return instantParts(OffsetDateTime.parse(value));
                case UUID:
                    return UUID.matcher(value).matches()
                            ? new String[] {text, numbers(uuidBytes(java.util.UUID.fromString(value)))} : NONE;
                case IPV4:
                case IPV6:
                    return addressParts(kind, value, text);
                case BYTES:
                    return byteParts(text, Base64.getDecoder().decode(value));
                case BINARY:
                    return byteParts(text, value.getBytes(StandardCharsets.UTF_8));
                case TIME:
                    LocalTime time = LocalTime.parse(value);
                    return new String[] {text, Integer.toString(time.getHour()), Integer.toString(time.getMinute()),
                        Integer.toString(time.getSecond()), Integer.toString(time.getNano())};
                case DURATION:
                    java.time.Duration duration = java.time.Duration.parse(value);
                    long nanos = duration.toNanos();
                    return new String[] {text, Long.toString(duration.getSeconds()),
                        Integer.toString(duration.getNano()), Long.toString(nanos / 1_000), Long.toString(nanos),
                        Long.toString(duration.getNano() * 1_000_000_000L)};
                case DECIMAL:
                    new java.math.BigDecimal(value);
                    return new String[] {text};
                default:
                    return new String[] {text};
            }
        } catch (DateTimeParseException | IllegalArgumentException | ArithmeticException e) {
            return NONE;
        }
    }

    private static String[] instantParts(OffsetDateTime at) {
        String seconds = java.math.BigDecimal.valueOf(at.toEpochSecond())
                .add(java.math.BigDecimal.valueOf(at.getNano(), 9)).stripTrailingZeros().toPlainString();
        return new String[] {at.toString(), seconds, Integer.toString(at.getYear()),
            Integer.toString(at.getMonthValue()), Integer.toString(at.getDayOfMonth()), Integer.toString(at.getHour()),
            Integer.toString(at.getMinute()), Integer.toString(at.getSecond()), Integer.toString(at.getNano()),
            Integer.toString(at.getOffset().getTotalSeconds())};
    }

    private static String[] addressParts(TypeNode.ScalarKind kind, String value, String text) {
        Pattern shape = kind == TypeNode.ScalarKind.IPV4 ? IPV4 : IPV6;
        if (!shape.matcher(value).matches()) {
            return NONE;
        }
        try {
            byte[] address = InetAddress.getByName(value).getAddress();
            if (kind == TypeNode.ScalarKind.IPV4) {
                return new String[] {text, numbers(address)};
            }
            if (address.length != 16) {
                return NONE;
            }
            List<String> groups = new ArrayList<>();
            for (int i = 0; i < address.length; i += 2) {
                groups.add(Integer.toString(((address[i] & 0xff) << 8) | (address[i + 1] & 0xff)));
            }
            return new String[] {text, String.join(", ", groups)};
        } catch (UnknownHostException e) {
            return NONE;
        }
    }

    private static String[] byteParts(String text, byte[] bytes) {
        StringBuilder escapes = new StringBuilder();
        for (byte b : bytes) {
            escapes.append(String.format("\\x%02x", b & 0xff));
        }
        return new String[] {text, numbers(bytes), escapes.toString(), Base64.getEncoder().encodeToString(bytes)};
    }

    private static byte[] uuidBytes(java.util.UUID uuid) {
        return java.nio.ByteBuffer.allocate(16).putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits()).array();
    }

    private static String numbers(byte[] bytes) {
        List<String> numbers = new ArrayList<>(bytes.length);
        for (byte b : bytes) {
            numbers.add(Integer.toString(b & 0xff));
        }
        return String.join(", ", numbers);
    }
}

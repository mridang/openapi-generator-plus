package io.github.mridang.codegen.generators.auth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * One challenge of a {@code WWW-Authenticate} header (RFC 9110 section 11.6.1), read the way every SDK
 * reads it (D1123).
 *
 * <p>This is the reference the twelve parsers are written from: the expected results of the cases in
 * {@link ChallengeRules#cases()}, which the test suite of every SDK runs, are computed here.
 *
 * <p>The parser never fails. It keeps what it can read:
 *
 * <ul>
 *   <li>a challenge starts at the start of the header or after a comma, with a token that no {@code =}
 *       follows; a scheme named anywhere else is skipped;
 *   <li>a parameter is {@code name=token} or {@code name="quoted"}, with a backslash escaping the next
 *       character inside the quotes and spaces allowed around the {@code =}; the comma between two
 *       parameters may be missing, and a quote that is never closed runs to the end of the header;
 *   <li>names are compared without case and the first of two equal names is kept;
 *   <li>the credentials-like {@code token68} of a scheme such as {@code Negotiate} is skipped;
 *   <li>any other character is skipped.
 * </ul>
 *
 * @param scheme the scheme as the server wrote it
 * @param parameters every parameter by its lower-cased name, in the order of the header
 */
public record AuthenticationChallenge(String scheme, Map<String, String> parameters) {

    private static final Pattern SECONDS = Pattern.compile("[0-9]{1,9}");
    private static final String TOKEN_SYMBOLS = "!#$%&'*+-.^_`|~";
    private static final String TOKEN68_SYMBOLS = "-._~+/";

    /** Copies the parameters. */
    public AuthenticationChallenge {
        parameters = Collections.unmodifiableMap(new LinkedHashMap<>(parameters));
    }

    /**
     * The seconds of {@code max_age} (RFC 9470).
     *
     * @return the seconds, or null when the parameter is absent or not one to nine decimal digits
     */
    @Nullable
    public Integer maxAge() {
        final String text = parameters.get("max_age");
        return text != null && SECONDS.matcher(text).matches() ? Integer.valueOf(text) : null;
    }

    /**
     * Reads the challenges of a header.
     *
     * @param header the header value; several header lines are joined with a comma first
     * @return the challenges in the order of the header, empty when it holds none
     */
    public static List<AuthenticationChallenge> parse(String header) {
        final List<AuthenticationChallenge> challenges = new ArrayList<>();
        final int length = header.length();
        String scheme = null;
        Map<String, String> parameters = new LinkedHashMap<>();
        boolean schemeMayStart = true;
        int at = 0;
        while (at < length) {
            final char next = header.charAt(at);
            if (next == ',') {
                schemeMayStart = true;
                at++;
                continue;
            }
            if (next == '"') {
                at = endOfQuoted(header, at);
                continue;
            }
            final int nameEnd = endOfToken(header, at);
            if (nameEnd == at) {
                at++;
                continue;
            }
            final String name = header.substring(at, nameEnd);
            final int afterName = skipSpaces(header, nameEnd);
            if (afterName < length && header.charAt(afterName) == '=') {
                final int valueStart = skipSpaces(header, afterName + 1);
                final boolean quoted = valueStart < length && header.charAt(valueStart) == '"';
                final int valueEnd = quoted ? endOfQuoted(header, valueStart) : endOfBareValue(header, valueStart);
                if (scheme != null) {
                    parameters.putIfAbsent(
                            name.toLowerCase(Locale.ROOT),
                            quoted ? unquoted(header, valueStart) : header.substring(valueStart, valueEnd));
                }
                schemeMayStart = false;
                at = valueEnd;
                continue;
            }
            at = nameEnd;
            if (schemeMayStart) {
                if (scheme != null) {
                    challenges.add(new AuthenticationChallenge(scheme, parameters));
                }
                scheme = name;
                parameters = new LinkedHashMap<>();
                schemeMayStart = false;
                at = endOfToken68(header, afterName);
            }
        }
        if (scheme != null) {
            challenges.add(new AuthenticationChallenge(scheme, parameters));
        }
        return challenges;
    }

    /**
     * The challenge handed to the callback: the first one that names an {@code error}, else the first.
     *
     * @param challenges the challenges of a response, in order
     * @return the challenge, or null when there is none
     */
    @Nullable
    public static AuthenticationChallenge toAnswer(List<AuthenticationChallenge> challenges) {
        for (final AuthenticationChallenge challenge : challenges) {
            if (challenge.parameters().containsKey("error")) {
                return challenge;
            }
        }
        return challenges.isEmpty() ? null : challenges.get(0);
    }

    private static int skipSpaces(String text, int from) {
        int at = from;
        while (at < text.length() && (text.charAt(at) == ' ' || text.charAt(at) == '\t')) {
            at++;
        }
        return at;
    }

    private static int endOfToken(String text, int from) {
        int at = from;
        while (at < text.length()
                && (isLetterOrDigit(text.charAt(at)) || TOKEN_SYMBOLS.indexOf(text.charAt(at)) >= 0)) {
            at++;
        }
        return at;
    }

    private static int endOfBareValue(String text, int from) {
        int at = from;
        while (at < text.length() && ", \t".indexOf(text.charAt(at)) < 0) {
            at++;
        }
        return at;
    }

    /** The place after a quoted text that starts at {@code from}; the end of the header when it is never closed. */
    private static int endOfQuoted(String text, int from) {
        int at = from + 1;
        while (at < text.length() && text.charAt(at) != '"') {
            at += text.charAt(at) == '\\' ? 2 : 1;
        }
        return Math.min(at + 1, text.length());
    }

    private static String unquoted(String text, int from) {
        final StringBuilder value = new StringBuilder();
        for (int at = from + 1; at < text.length() && text.charAt(at) != '"'; at++) {
            if (text.charAt(at) == '\\' && at + 1 < text.length()) {
                at++;
            }
            value.append(text.charAt(at));
        }
        return value.toString();
    }

    /**
     * The place after a {@code token68} that starts at {@code from} and that a comma or the end of the
     * header follows; {@code from} when there is none.
     */
    private static int endOfToken68(String text, int from) {
        int at = from;
        while (at < text.length()
                && (isLetterOrDigit(text.charAt(at)) || TOKEN68_SYMBOLS.indexOf(text.charAt(at)) >= 0)) {
            at++;
        }
        if (at == from) {
            return from;
        }
        while (at < text.length() && text.charAt(at) == '=') {
            at++;
        }
        at = skipSpaces(text, at);
        return at == text.length() || text.charAt(at) == ',' ? at : from;
    }

    private static boolean isLetterOrDigit(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }
}

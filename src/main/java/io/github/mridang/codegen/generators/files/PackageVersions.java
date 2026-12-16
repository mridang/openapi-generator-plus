package io.github.mridang.codegen.generators.files;

import java.util.regex.Pattern;

/** Which version strings the package registry of each ecosystem accepts. */
public final class PackageVersions {

    private static final Pattern MAVEN_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]*");

    private PackageVersions() {
    }

    /** Whether a version is a semantic version (semver.org), as npm, pub, Cargo, SwiftPM, Hex and NuGet read it. */
    public static boolean isSemver(final String version) {
        final int plus = version.indexOf('+');
        final String withoutBuild = plus < 0 ? version : version.substring(0, plus);
        if (plus >= 0 && !dotSeparatedIdentifiers(version.substring(plus + 1), "-")) {
            return false;
        }
        final int dash = withoutBuild.indexOf('-');
        final String core = dash < 0 ? withoutBuild : withoutBuild.substring(0, dash);
        if (dash >= 0 && !dotSeparatedIdentifiers(withoutBuild.substring(dash + 1), "-")) {
            return false;
        }
        final String[] parts = core.split("\\.", -1);
        if (parts.length != 3) {
            return false;
        }
        for (final String part : parts) {
            if (part.isEmpty() || !part.chars().allMatch(Character::isDigit)
                    || (part.length() > 1 && part.charAt(0) == '0')) {
                return false;
            }
        }
        return true;
    }

    /** Whether a version is a PEP 440 public version, as PyPI reads it. */
    public static boolean isPep440(final String version) {
        int pos = digitsEnd(version, 0);
        if (pos == 0) {
            return false;
        }
        while (pos + 1 < version.length() && version.charAt(pos) == '.' && isAsciiDigit(version.charAt(pos + 1))) {
            pos = digitsEnd(version, pos + 1);
        }
        if (version.startsWith("rc", pos) || version.startsWith("a", pos) || version.startsWith("b", pos)) {
            final int letters = version.startsWith("rc", pos) ? 2 : 1;
            final int end = digitsEnd(version, pos + letters);
            if (end == pos + letters) {
                return false;
            }
            pos = end;
        }
        for (final String segment : new String[] {".post", ".dev"}) {
            if (version.startsWith(segment, pos)) {
                final int end = digitsEnd(version, pos + segment.length());
                if (end == pos + segment.length()) {
                    return false;
                }
                pos = end;
            }
        }
        return pos == version.length();
    }

    /**
     * The index just past the run of ASCII digits that starts at {@code from}; {@code from} itself when
     * there is none. A linear scan, so PEP 440 checks a long version without recursing per segment.
     */
    private static int digitsEnd(final String text, final int from) {
        int i = from;
        while (i < text.length() && isAsciiDigit(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isAsciiDigit(final char c) {
        return c >= '0' && c <= '9';
    }

    /** Whether a version is a Maven version string, as a Maven or Gradle artifact takes it. */
    public static boolean isMavenVersion(final String version) {
        return MAVEN_PATTERN.matcher(version).matches();
    }

    /** Whether a version is a RubyGems version, as a gem takes it. */
    public static boolean isGemVersion(final String version) {
        final int dash = version.indexOf('-');
        final String release = dash < 0 ? version : version.substring(0, dash);
        if (dash >= 0) {
            final String suffix = version.substring(dash + 1);
            if (suffix.isEmpty() || !allMatch(suffix, ".-")) {
                return false;
            }
        }
        final String[] parts = release.split("\\.", -1);
        if (parts[0].isEmpty() || !parts[0].chars().allMatch(Character::isDigit)) {
            return false;
        }
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].isEmpty() || !allMatch(parts[i], "")) {
                return false;
            }
        }
        return true;
    }

    /** Whether text is one or more dot-separated, non-empty identifiers of ASCII letters, digits and {@code extra}. */
    private static boolean dotSeparatedIdentifiers(final String text, final String extra) {
        for (final String identifier : text.split("\\.", -1)) {
            if (identifier.isEmpty() || !allMatch(identifier, extra)) {
                return false;
            }
        }
        return true;
    }

    /** Whether every character of text is an ASCII letter, an ASCII digit or one of {@code extra}. */
    private static boolean allMatch(final String text, final String extra) {
        return text.chars().allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z') || extra.indexOf(c) >= 0);
    }
}

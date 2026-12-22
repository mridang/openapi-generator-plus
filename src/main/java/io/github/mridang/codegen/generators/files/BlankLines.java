package io.github.mridang.codegen.generators.files;

/**
 * The blank lines of a generated file: a run of blank lines becomes one, and the file does not end with any.
 * Guarded template sections leave such runs behind.
 *
 * <p>The rule works on the text before it is written, so a file is written once and never read back.
 */
public final class BlankLines {

    private BlankLines() {}

    /**
     * Collapses the blank lines of a text. A text that needs no change is returned as it is, line endings
     * included; any other is given back with the line ending of the platform after every line.
     *
     * @param text the text of a file
     * @return the text to write
     */
    public static String collapse(String text) {
        return isCollapsed(text) ? text : rebuild(text);
    }

    private static boolean isCollapsed(String text) {
        final int length = text.length();
        boolean blankBefore = false;
        for (int start = 0; start < length; ) {
            final int end = endOfLine(text, start);
            final boolean blank = isBlank(text, start, end);
            if (blank && blankBefore) {
                return false;
            }
            blankBefore = blank;
            start = startOfNext(text, end);
        }
        return !blankBefore;
    }

    private static String rebuild(String text) {
        final String ending = System.lineSeparator();
        final StringBuilder out = new StringBuilder(text.length() + ending.length());
        final int length = text.length();
        boolean blankBefore = false;
        int lastWritten = 0;
        for (int start = 0; start < length; ) {
            final int end = endOfLine(text, start);
            final boolean blank = isBlank(text, start, end);
            if (!blank || !blankBefore) {
                out.append(text, start, end).append(ending);
            }
            if (!blank) {
                lastWritten = out.length();
            }
            blankBefore = blank;
            start = startOfNext(text, end);
        }
        out.setLength(lastWritten);
        return out.toString();
    }

    /** A line ends at a line feed, a carriage return, or the end of the text. */
    private static int endOfLine(String text, int start) {
        int end = start;
        while (end < text.length() && text.charAt(end) != '\n' && text.charAt(end) != '\r') {
            end++;
        }
        return end;
    }

    private static int startOfNext(String text, int end) {
        final boolean pair = end + 1 < text.length() && text.charAt(end) == '\r' && text.charAt(end + 1) == '\n';
        return end + (pair ? 2 : 1);
    }

    private static boolean isBlank(String text, int start, int end) {
        for (int i = start; i < end; ) {
            final int codePoint = text.codePointAt(i);
            if (!Character.isWhitespace(codePoint)) {
                return false;
            }
            i += Character.charCount(codePoint);
        }
        return true;
    }
}

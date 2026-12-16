package io.github.mridang.codegen.generators.files;

import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * How a language's linter is told to skip its line-length check, in the linter's own words: a directive for the line
 * below, and a pair that turns the check off and on around a multi-line string, where a comment would become part of
 * the text. The opening and closing comment tokens wrap each directive, and the multi-line pattern matches a line
 * that opens a multi-line string, with the word that closes the string as its first group.
 */
public final class LineLengthDirectives {
    private final String commentOpen;
    private final String commentClose;
    private final String ignoreNextLine;
    private final String disable;
    private final String enable;
    @Nullable private final Pattern multiLineStringOpen;

    public LineLengthDirectives(
            String commentOpen,
            String commentClose,
            String ignoreNextLine,
            String disable,
            String enable,
            @Nullable Pattern multiLineStringOpen) {
        this.commentOpen = commentOpen;
        this.commentClose = commentClose;
        this.ignoreNextLine = ignoreNextLine;
        this.disable = disable;
        this.enable = enable;
        this.multiLineStringOpen = multiLineStringOpen;
    }

    /** The directive as a comment of its own, in the linter's comment tokens. */
    public String comment(String directive) {
        return commentOpen + " " + directive + (commentClose.isEmpty() ? "" : " " + commentClose);
    }

    public String ignoreNextLine() {
        return ignoreNextLine;
    }

    public String disable() {
        return disable;
    }

    public String enable() {
        return enable;
    }

    @Nullable
    public Pattern multiLineStringOpen() {
        return multiLineStringOpen;
    }
}

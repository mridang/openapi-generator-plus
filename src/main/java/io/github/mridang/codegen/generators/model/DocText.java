package io.github.mridang.codegen.generators.model;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * Decides the text of a doc comment: how description prose is unescaped, folded and continued over
 * several lines. The rules are the same in every language; the comment marker and the escaping of one
 * line are the language's idiom and come from its {@link ModelDescriptor}.
 */
public final class DocText {

    /** The characters Sphinx reads as inline markup. */
    private static final Pattern RST_MARKUP = Pattern.compile("([\\\\*`|_])");

    /** A run of white space. */
    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");

    /** Line breaks with the white space around them. */
    private static final Pattern LINE_BREAKS = Pattern.compile("\\s*[\\r\\n]+\\s*");

    /** One line break with the white space around it. */
    private static final Pattern LINE_BREAK = Pattern.compile("\\s*(\\r\\n|\\r|\\n)\\s*");

    /** What a language escapes in one line of documentation prose. */
    public enum Escape {
        /** Nothing: the prose is written as it is. */
        NONE {
            @Override
            public String apply(String line) {
                return line;
            }
        },
        /**
         * Javadoc: angle brackets and a bare ampersand are markup to doclint and a comment terminator
         * ends the comment, so each is wrapped in an inline literal tag. The ampersand goes first, so
         * the tags added after it are not rewritten. An inline tag in the prose is written inert. A
         * backslash before a {@code u} is a Unicode escape to the compiler even in a comment, so the
         * two are kept apart.
         */
        JAVADOC {
            @Override
            public String apply(String line) {
                // An inline tag the prose writes ({@link x}) would be read as Javadoc, and a link to a name
                // the class lacks fails the build: its @ is written as a literal tag.
                return line.replace("{@", "\u0000")
                        .replace("&", "{@literal &}")
                        .replace("<", "{@literal <}")
                        .replace(">", "{@literal >}")
                        .replace("*/", "*{@literal /}")
                        .replace("\\u", "\\{@literal u}")
                        .replace("\u0000", "{{@literal @}");
            }
        },
        /**
         * KDoc: Kotlin block comments nest, so an opening delimiter is as harmful as a closing one, and
         * a square bracket is a reference to a declaration unless it opens a Markdown link: text such
         * as {@code [aliases...]} is read as a qualified name and does not parse.
         */
        KDOC {
            @Override
            public String apply(String line) {
                return DARTDOC.apply(line.replace("*/", "* /").replace("/*", "/ *"));
            }
        },
        /** C# XML documentation: a line with a markup character is a CDATA section. */
        XML {
            @Override
            public String apply(String line) {
                if (line.indexOf('<') < 0 && line.indexOf('>') < 0 && line.indexOf('&') < 0) {
                    return line;
                }
                return "<![CDATA[" + line.replace("]]>", "]]]]><![CDATA[>") + "]]>";
            }
        },
        /**
         * PHPDoc: no comment terminator and no code span. A double quote without a partner opens a string that
         * the parsers of the comment read up to the next quote, over the tags between the two, so it is written
         * as a single quote.
         */
        PHPDOC {
            @Override
            public String apply(String line) {
                final String text = line.replace("*/", "*_/").replace("`", "");
                if (text.chars().filter(c -> c == '"').count() % 2 == 0) {
                    return text;
                }
                final int unpaired = text.lastIndexOf('"');
                return text.substring(0, unpaired) + "'" + text.substring(unpaired + 1);
            }
        },
        /** TSDoc: no comment terminator, and an inline tag the prose writes ({@code x}) is escaped so TypeDoc keeps it as text. */
        TSDOC {
            @Override
            public String apply(String line) {
                return line.replace("*/", "*\\/").replace("{@", "\\{\\@");
            }
        },
        /** dartdoc: a square bracket is a reference to a declaration unless it opens a Markdown link. */
        DARTDOC {
            @Override
            public String apply(String line) {
                StringBuilder out = new StringBuilder(line.length());
                for (int i = 0; i < line.length(); i++) {
                    char c = line.charAt(i);
                    if (c == '[') {
                        int close = line.indexOf(']', i + 1);
                        boolean link = close > 0 && close + 1 < line.length() && line.charAt(close + 1) == '(';
                        if (!link) {
                            out.append('\\');
                        }
                    } else if (c == ']') {
                        boolean link = i + 1 < line.length() && line.charAt(i + 1) == '(';
                        if (!link) {
                            out.append('\\');
                        }
                    }
                    out.append(c);
                }
                return out.toString();
            }
        },
        /** rustdoc: angle brackets are HTML and square brackets are intra-doc links. */
        RUSTDOC {
            @Override
            public String apply(String line) {
                return line.replace("<", "\\<").replace(">", "\\>").replace("[", "\\[").replace("]", "\\]");
            }
        },
        /** A Python docstring: a triple quote would end it. */
        DOCSTRING {
            @Override
            public String apply(String line) {
                return line.replace("\"\"\"", "\\\"\\\"\\\"");
            }
        },
        /**
         * Raw text of the document inside a Python docstring, which is not a raw string: a backslash starts an
         * escape sequence and a triple quote ends the string.
         */
        DOCSTRING_TEXT {
            @Override
            public String apply(String line) {
                return DOCSTRING.apply(line.replace("\\", "\\\\"));
            }
        },
        /** reStructuredText: the characters Sphinx reads as inline markup are escaped. */
        RST {
            @Override
            public String apply(String line) {
                return RST_MARKUP.matcher(line).replaceAll("\\\\$1");
            }
        },
        /** A star in a Python docstring, which reStructuredText reads as emphasis. */
        RST_STAR {
            @Override
            public String apply(String line) {
                return line.replace("*", "\\\\*");
            }
        },
        /** A block comment whose only hazard is its own terminator. */
        BLOCK_END {
            @Override
            public String apply(String line) {
                return line.replace("*/", "*\\/");
            }
        },
        /** An Elixir heredoc: a backslash and an interpolation are read, and a triple quote ends it. */
        HEREDOC {
            @Override
            public String apply(String line) {
                return heredoc(line).replace("\"\"\"", "\\\"\\\"\\\"");
            }
        },
        /** YARD: a word in braces is a link, so it is written as code font. */
        YARD {
            @Override
            public String apply(String line) {
                return codeSpans(line);
            }
        };

        /** One line of prose as it is written in the documentation. */
        public abstract String apply(String line);
    }

    /** How the string-literal escaping of a description is reversed. */
    public enum Unescape {
        /** A double-quoted literal: an escaped double quote and a doubled backslash. */
        DOUBLE_QUOTED('"'),
        /** A single-quoted literal (Ruby): an escaped single quote and a doubled backslash. */
        SINGLE_QUOTED('\'');

        private final char quote;

        Unescape(char quote) {
            this.quote = quote;
        }

        /** The escaped text as it reads. */
        public String apply(String text) {
            if (text.indexOf('\\') < 0) {
                return text;
            }
            StringBuilder sb = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\\' && i + 1 < text.length()) {
                    char next = text.charAt(i + 1);
                    if (next == quote || next == '\\') {
                        sb.append(next);
                        i++;
                        continue;
                    }
                }
                sb.append(c);
            }
            return sb.toString();
        }
    }

    /** How the value of a doc tag is spelled for the language's tag parser. */
    public enum TagValue {
        /** As it is. */
        PLAIN {
            @Override
            public String apply(String value) {
                return value;
            }
        },
        /** PHPDoc reads a value that opens with a parenthesis as a type, so such a value is quoted. */
        PHPDOC {
            @Override
            public String apply(String value) {
                if (!value.startsWith("(")) {
                    return value;
                }
                return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
            }
        };

        /** The value, already safe for the comment, as it is written after the tag. */
        public abstract String apply(String value);
    }

    /**
     * Free text on one line of a Markdown document: line breaks fold and an opening angle bracket is escaped,
     * because Markdown reads {@code <word>} as an HTML tag and drops it from the page.
     *
     * @param text the raw text, or {@code null}, which is empty
     */
    public static String markdownLine(@Nullable String text) {
        return text == null ? "" : WHITE_SPACE.matcher(text).replaceAll(" ").trim().replace("<", "\\<");
    }

    /**
     * Text inside a double-quoted XML attribute, where a CDATA section cannot stand: the characters XML
     * reserves there become numeric references, the one form the generated sources allow.
     *
     * @param text the raw text, or {@code null}, which is empty
     */
    public static String xmlAttribute(@Nullable String text) {
        return text == null ? "" : text.replace("&", "&#38;").replace("<", "&#60;").replace("\"", "&#34;");
    }

    private static final Pattern WORD_OR_SPACE = Pattern.compile("\\S+|\\s+");

    /**
     * Writes every run of words that holds braces as one code span: a span opens on the first word with
     * a brace and closes on the word that balances it, so an example with a space in it stays whole.
     */
    private static String codeSpans(String line) {
        final StringBuilder out = new StringBuilder();
        final Matcher parts = WORD_OR_SPACE.matcher(line);
        int depth = 0;
        boolean open = false;
        while (parts.find()) {
            final String part = parts.group();
            final boolean word = !Character.isWhitespace(part.charAt(0));
            if (word) {
                final boolean braced = part.indexOf('{') >= 0 || part.indexOf('}') >= 0;
                if (!open && braced) {
                    out.append("<tt>");
                    open = true;
                    depth = 0;
                }
                if (open) {
                    depth += part.chars().map(c -> c == '{' ? 1 : c == '}' ? -1 : 0).sum();
                }
            }
            out.append(part);
            if (open && word && depth <= 0) {
                out.append("</tt>");
                open = false;
            }
        }
        if (open) {
            out.append("</tt>");
        }
        return out.toString();
    }

    /**
     * Escapes what an Elixir heredoc reads: a backslash and the start of an interpolation.
     *
     * @param text the raw text, or {@code null}, which is empty
     */
    public static String heredoc(@Nullable String text) {
        return text == null ? "" : text.replace("\\", "\\\\").replace("#{", "\\#{");
    }

    private final ModelDescriptor descriptor;

    @SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "ModelDescriptor is immutable data, so sharing the reference is safe")
    public DocText(ModelDescriptor descriptor) {
        this.descriptor = descriptor;
    }

    /**
     * Folds a text onto one line for a one-line context (a parameter line, a list item, a link), with
     * the language's escaping of such a context.
     */
    public String singleLine(String text) {
        return descriptor.docSingleLineEscape().apply(LINE_BREAKS.matcher(text).replaceAll(" ").trim());
    }

    /** One line of prose made safe for the language's comment syntax. */
    public String escapeLine(String line) {
        return descriptor.docLineEscape().apply(line);
    }

    /** A text folded onto one line and made safe for the language's comment syntax. */
    public String line(String text) {
        if (descriptor.docLineKeepsEdges()) {
            return escapeLine(LINE_BREAK.matcher(text).replaceAll(" "));
        }
        return escapeLine(singleLine(text));
    }

    /** Free prose as the body of a doc comment in the language's own comment style. */
    public String comment(@Nullable String text) {
        return comment(text, descriptor.docCommentPrefix());
    }

    /**
     * Free prose as the body of a doc comment with an explicit continuation prefix, for a comment style
     * whose continuation lines differ from the language's marker. The text is normalised to LF,
     * unescaped, stripped of surrounding blank lines and of trailing space per line, and every line
     * after the first is prefixed, so a description with a line break stays inside the comment. The
     * template writes the marker of the first line.
     *
     * @param text the raw description, or {@code null}
     * @param prefix the marker written before every line after the first
     * @return the comment body, without the marker of the first line
     */
    public String comment(@Nullable String text, String prefix) {
        return comment(text, prefix, descriptor.docLineEscape());
    }

    /**
     * Free prose as the body of a comment with an explicit continuation prefix and escaping, for a
     * comment that is not the language's doc comment and so has other hazards.
     *
     * @param text the raw description, or {@code null}
     * @param prefix the marker written before every line after the first
     * @param escape what the comment escapes in one line
     * @return the comment body, without the marker of the first line
     */
    public String comment(@Nullable String text, String prefix, Escape escape) {
        if (text == null) {
            return "";
        }
        String prose = descriptor.docProseUnescape().apply(text.replace("\r\n", "\n").replace("\r", "\n")).strip();
        String[] lines = prose.split("\n", -1);
        StringBuilder out = new StringBuilder(prose.length() + lines.length * prefix.length());
        for (int i = 0; i < lines.length; i++) {
            String line = escape.apply(lines[i].stripTrailing());
            if (i > 0) {
                out.append('\n');
                out.append(line.isEmpty() ? prefix.stripTrailing() : prefix + line);
            } else {
                out.append(line);
            }
        }
        return out.toString();
    }

    /**
     * The value of a doc tag such as {@code @example}: folded onto one line, made safe for the comment,
     * and then spelled as the language's tag parser needs it.
     */
    public String tagValue(@Nullable String text) {
        return descriptor.docTagValueSpelling().apply(comment(text == null ? null : singleLine(text)));
    }
}

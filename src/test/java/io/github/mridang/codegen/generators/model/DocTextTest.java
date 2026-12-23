package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.csharp.CSharpModelDescriptor;
import io.github.mridang.codegen.generators.dart.DartModelDescriptor;
import io.github.mridang.codegen.generators.elixir.ElixirModelDescriptor;
import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor;
import io.github.mridang.codegen.generators.node.NodeModelDescriptor;
import io.github.mridang.codegen.generators.php.PhpModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.github.mridang.codegen.generators.ruby.RubyModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import io.github.mridang.codegen.generators.swift.SwiftModelDescriptor;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocTextTest {

    private static DocText of(ModelDescriptor descriptor) {
        return new DocText(descriptor);
    }

    @Test
    void aMultiLineDescriptionKeepsEveryContinuationLineInsideTheComment() {
        assertAll(
                () -> assertEquals("first\n * second\n *\n * third",
                        of(JavaModelDescriptor.DESCRIPTOR).comment("first\nsecond\n\nthird")),
                () -> assertEquals("first\n/// second", of(RustModelDescriptor.DESCRIPTOR).comment("first\nsecond")),
                () -> assertEquals("first\n// second", of(GoModelDescriptor.DESCRIPTOR).comment("first\r\nsecond")),
                () -> assertEquals("first\n# second", of(RubyModelDescriptor.DESCRIPTOR).comment("first\rsecond")),
                () -> assertEquals("first\n/// second", of(SwiftModelDescriptor.DESCRIPTOR).comment("first\nsecond  ")),
                () -> assertEquals("first\nsecond", of(PythonModelDescriptor.DESCRIPTOR).comment("first\nsecond", "")));
    }

    @Test
    void aSingleLineDescriptionIsWrittenUnchangedInEveryLanguage() {
        for (ModelDescriptor descriptor : List.of(
                CSharpModelDescriptor.DESCRIPTOR, DartModelDescriptor.DESCRIPTOR, ElixirModelDescriptor.DESCRIPTOR,
                GoModelDescriptor.DESCRIPTOR, JavaModelDescriptor.DESCRIPTOR, KotlinModelDescriptor.DESCRIPTOR,
                NodeModelDescriptor.DESCRIPTOR, PhpModelDescriptor.DESCRIPTOR, PythonModelDescriptor.DESCRIPTOR,
                RubyModelDescriptor.DESCRIPTOR, RustModelDescriptor.DESCRIPTOR, SwiftModelDescriptor.DESCRIPTOR)) {
            assertEquals("A plain sentence, with punctuation.",
                    of(descriptor).comment("A plain sentence, with punctuation."), descriptor.language());
        }
        assertEquals("", of(JavaModelDescriptor.DESCRIPTOR).comment(null));
    }

    @Test
    void anInlineJavadocTagInProseIsWrittenInert() {
        assertEquals("via {{@literal @}link applyToTeam} and {@literal <}",
                of(JavaModelDescriptor.DESCRIPTOR).comment("via {@link applyToTeam} and <"));
    }

    @Test
    void anInlineTagInProseIsEscapedForTypeDoc() {
        assertEquals("see \\{\\@code x}", of(NodeModelDescriptor.DESCRIPTOR).comment("see {@code x}"));
    }

    @Test
    void aCommentTerminatorIsEscapedInTheSpellingOfEachLanguage() {
        assertAll(
                () -> assertEquals("a *{@literal /} b", of(JavaModelDescriptor.DESCRIPTOR).comment("a */ b")),
                () -> assertEquals("a * / b", of(KotlinModelDescriptor.DESCRIPTOR).comment("a */ b")),
                () -> assertEquals("a *_/ b", of(PhpModelDescriptor.DESCRIPTOR).comment("a */ b")),
                () -> assertEquals("a *\\/ b", of(NodeModelDescriptor.DESCRIPTOR).comment("a */ b")),
                () -> assertEquals("a */ b", of(RustModelDescriptor.DESCRIPTOR).comment("a */ b")),
                () -> assertEquals("a *{@literal /} b", of(JavaModelDescriptor.DESCRIPTOR).line("a */\nb")));
    }

    @Test
    void aTripleQuoteIsEscapedForPythonAndElixir() {
        assertAll(
                () -> assertEquals("a\\\"\\\"\\\"b", of(PythonModelDescriptor.DESCRIPTOR).comment("a\"\"\"b", "")),
                () -> assertEquals("a\\\"\\\"\\\"b", of(ElixirModelDescriptor.DESCRIPTOR).comment("a\"\"\"b", "")),
                () -> assertEquals("a\\\"\\\"\\\"b", of(PythonModelDescriptor.DESCRIPTOR).singleLine("a\"\"\"b")));
    }

    @Test
    void anElixirHeredocKeepsContinuationLinesAtTheDelimiterIndent() {
        assertEquals("first\n  second \\\\ \\#{x}",
                of(ElixirModelDescriptor.DESCRIPTOR).comment("first\nsecond \\ #{x}"));
    }

    @Test
    void aQuotedDescriptionIsReadBackAsProse() {
        assertAll(
                () -> assertEquals("say \"hi\"", of(JavaModelDescriptor.DESCRIPTOR).comment("say \\\"hi\\\"")),
                () -> assertEquals("a 'b' <tt>{petId}</tt>", of(RubyModelDescriptor.DESCRIPTOR).comment("a \\'b\\' {petId}")));
    }

    @Test
    void theStringLiteralEscapingOfAQuoteAndABackslashIsReversed() {
        assertEquals("a \"b\" \\ \\n", DocText.Unescape.DOUBLE_QUOTED.apply("a \\\"b\\\" \\\\ \\n"));
    }

    @Test
    void aTextIsFoldedOntoOneLine() {
        assertEquals("a b c", of(GoModelDescriptor.DESCRIPTOR).singleLine("  a  \r\n  b\nc "));
    }

    @Test
    void aTagValueIsSpelledForTheTagParserOfTheLanguage() {
        assertAll(
                () -> assertEquals("\"(\\\"a\\\") b\"", of(PhpModelDescriptor.DESCRIPTOR).tagValue("(\"a\") b")),
                () -> assertEquals("(a) b", of(JavaModelDescriptor.DESCRIPTOR).tagValue("(a)\nb")),
                () -> assertEquals("", of(JavaModelDescriptor.DESCRIPTOR).tagValue(null)));
    }

    @Test
    void theStringLiteralEscapingOfASingleQuotedLiteralIsReversed() {
        assertEquals("a 'b' \\ \\\"", DocText.Unescape.SINGLE_QUOTED.apply("a \\'b\\' \\\\ \\\""));
    }

    @Test
    void aHeredocReadsNoBackslashAndNoInterpolation() {
        assertAll(
                () -> assertEquals("a\\\\b \\#{c}", DocText.heredoc("a\\b #{c}")),
                () -> assertEquals("", DocText.heredoc(null)));
    }

    @Test
    void aBracedWordIsCodeFontInYard() {
        assertEquals("plain 'text' & more", DocText.Escape.YARD.apply("plain 'text' & more"));
        assertEquals("<tt>{petId}</tt>", DocText.Escape.YARD.apply("{petId}"));
    }

    @Test
    void anExampleWithASpaceInItIsOneCodeSpanInYard() {
        assertEquals("<tt>{\"memoId\":\"m1\",\"text\":\"Restock on Friday\"}</tt>",
                DocText.Escape.YARD.apply("{\"memoId\":\"m1\",\"text\":\"Restock on Friday\"}"));
        assertEquals("see <tt>{\"a\": {\"b\": 1}}</tt> and <tt>{id}</tt>.",
                DocText.Escape.YARD.apply("see {\"a\": {\"b\": 1}} and {id}."));
    }

    @Test
    void aCodeSpanInPhpDocProseIsWrittenWithoutItsBackticks() {
        assertEquals("a manager is written \"the boss\" in the records",
                DocText.Escape.PHPDOC.apply("a manager is written `\"the boss\"` in the records"));
    }

    /** An open quote reads on to the next one, over the {@code @param} between them (phpdoc-parser). */
    @Test
    void aPhpDocQuoteWithoutAPartnerOpensNoString() {
        assertAll(
                () -> assertEquals("a 5' board", DocText.Escape.PHPDOC.apply("a 5\" board")),
                () -> assertEquals("holds \"\"' quotes", DocText.Escape.PHPDOC.apply("holds \"\"\" quotes")),
                () -> assertEquals("[\"a\",\"b\"]", DocText.Escape.PHPDOC.apply("[\"a\",\"b\"]")));
    }

    @Test
    void squareBracketsInDartdocProseAreEscapedButALinkIsKept() {
        assertAll(
                () -> assertEquals("holds ^\\[a-z\\]+$", DocText.Escape.DARTDOC.apply("holds ^[a-z]+$")),
                () -> assertEquals("see [the docs](https://example.com)",
                        DocText.Escape.DARTDOC.apply("see [the docs](https://example.com)")));
    }

    @Test
    void squareBracketsInKdocProseAreEscapedButALinkIsKept() {
        assertAll(
                () -> assertEquals("canonical_hostname \\[aliases...\\]",
                        DocText.Escape.KDOC.apply("canonical_hostname [aliases...]")),
                () -> assertEquals("\\[Mozilla's code of conduct\\]\\[Mozilla CoC\\]",
                        DocText.Escape.KDOC.apply("[Mozilla's code of conduct][Mozilla CoC]")),
                () -> assertEquals("see [the docs](https://example.com) / * here",
                        DocText.Escape.KDOC.apply("see [the docs](https://example.com) /* here")));
    }

    @Test
    void onlyAParenthesisedPhpTagValueIsQuoted() {
        assertAll(
                () -> assertEquals("email", DocText.TagValue.PHPDOC.apply("email")),
                () -> assertEquals("\"(^[a-zA-Z0-9._%+-]+)\"", DocText.TagValue.PHPDOC.apply("(^[a-zA-Z0-9._%+-]+)")),
                () -> assertEquals("sold Sold pets", DocText.TagValue.PHPDOC.apply("sold Sold pets")));
    }

    @Test
    void aLanguageCanKeepTheEdgesOfAFoldedLine() {
        DocText text = new DocText(io.github.mridang.codegen.generators.node.NodeModelDescriptor.DESCRIPTOR);
        org.junit.jupiter.api.Assertions.assertEquals(" a *\\/ b ", text.line(" a */ \n  b\n"));
    }

    @Test
    void reStructuredTextMarkupIsEscaped() {
        assertEquals("a\\*b \\`c\\` d\\_e \\|f", DocText.Escape.RST.apply("a*b `c` d_e |f"));
    }

    @Test
    void onlyTheStarOfADocstringIsEscaped() {
        assertEquals("a\\\\*b `c`", DocText.Escape.RST_STAR.apply("a*b `c`"));
    }

    @Test
    void onlyTheTerminatorOfABlockCommentIsEscaped() {
        assertEquals("a *\\/ <b>", DocText.Escape.BLOCK_END.apply("a */ <b>"));
    }

    @Test
    void aCommentWithItsOwnEscapingDoesNotUseTheDocEscaping() {
        assertEquals("a <b>\n# c",
                of(JavaModelDescriptor.DESCRIPTOR).comment("a <b>\nc", "# ", DocText.Escape.NONE));
    }

    @Test
    void aMarkdownLineKeepsAnAngleBracketAsText() {
        assertEquals("Cats & \\<API> `x`='y'", DocText.markdownLine(" Cats &\n <API> `x`='y'"));
        assertEquals("", DocText.markdownLine(null));
    }

    @Test
    void anXmlAttributeEscapesOnlyWhatXmlReserves() {
        assertEquals("https://x/?a=1&#38;b='2'&#34;&#60;`", DocText.xmlAttribute("https://x/?a=1&b='2'\"<`"));
        assertEquals("", DocText.xmlAttribute(null));
    }
}

package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * The values and optional blocks the logicless node templates read. Every method decides whether a
 * part of a file is printed and what a value looks like; the text around it stays in the template.
 */
final class NodeTemplateBlocks {

    private NodeTemplateBlocks() {}

    /**
     * A block holding a text written by {@code writer}, or no items when the text is missing or empty.
     *
     * @param value the text, or null
     * @param writer how the text is written where the block prints it
     * @return an empty list, or a list holding the written text
     */
    static List<String> text(@Nullable Object value, UnaryOperator<String> writer) {
        final String text = string(value);
        return OptionalBlock.of(text.isEmpty() ? null : writer.apply(text));
    }

    /**
     * Puts the values of the comment at the head of every file ({@code api_info}).
     *
     * @param data the template data
     * @param doc the doc comment rules of the language
     */
    static void putFileHeader(Map<String, Object> data, DocText doc) {
        data.put("headerAppNames", text(data.get("appName"), value -> doc.comment(value, "// ")));
        data.put("headerDescriptions", text(data.get("appDescriptionProse"), value -> doc.comment(value, "// ")));
        data.put("headerVersions", text(data.get("version"), doc::comment));
    }

    /**
     * Puts the optional blocks and literals of the project files that follow from the options.
     *
     * @param data the template data
     * @param literal how a text is written as a TypeScript string literal
     */
    static void putProjectBlocks(Map<String, Object> data, UnaryOperator<String> literal) {
        final boolean examples = OptionalBlock.isSet(data.get("generateExamples"));
        data.put("exampleBlocks", OptionalBlock.when(examples));
        data.put("makefileExampleTargets", makefileExampleTargets(examples));
        data.put("jestExcludedExamples", jestExcludedExamples(examples));
        final boolean tests = OptionalBlock.isSet(data.get("generateTests"));
        data.put("testBlocks", OptionalBlock.when(tests));
        data.put("typedocComma", typedocComma(tests));
        data.put("lintedDirsSuffix", lintedDirsSuffix(tests));
        data.put("optionsBarrelBlocks", OptionalBlock.when(OptionalBlock.isSet(data.get("hasAnyOptionsClasses"))));
        data.put("npmNameLiteral", literal.apply(string(data.get("npmName"))));
        data.put("packageVersionLiteral", literal.apply(string(data.get("packageVersion"))));
    }


    /**
     * The words that add the test directory to the directories the linter covers.
     *
     * @param tests whether the package has generated tests
     * @return the words, or empty
     */
    static String lintedDirsSuffix(boolean tests) {
        return tests ? " and test/" : "";
    }

    /**
     * The comma that ends the typedoc entry when the test dependencies follow it.
     *
     * @param tests whether the package has generated tests
     * @return the comma, or empty
     */
    static String typedocComma(boolean tests) {
        return tests ? "," : "";
    }

    /**
     * The make targets the examples add to the phony list.
     *
     * @param examples whether the package has compiled examples
     * @return the targets, each with its leading space, or empty
     */
    static String makefileExampleTargets(boolean examples) {
        return examples ? " examples examples-run" : "";
    }

    /**
     * The entry that keeps the examples out of the Jest type check.
     *
     * @param examples whether the package has compiled examples
     * @return the entry with its leading comma, or empty
     */
    static String jestExcludedExamples(boolean examples) {
        return examples ? ", \"examples\"" : "";
    }

    static String string(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }
}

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
        data.put("exampleBlocks", OptionalBlock.when(truthy(data.get("generateExamples"))));
        data.put("testBlocks", OptionalBlock.when(truthy(data.get("generateTests"))));
        data.put("optionsBarrelBlocks", OptionalBlock.when(truthy(data.get("hasAnyOptionsClasses"))));
        data.put("npmNameLiteral", literal.apply(string(data.get("npmName"))));
        data.put("packageVersionLiteral", literal.apply(string(data.get("packageVersion"))));
    }

    /**
     * Puts the blocks of the supporting files that read what the shared generator decided.
     *
     * @param data the template data, after the shared decisions were made
     * @param literal how a text is written as a TypeScript string literal
     */
    static void putSupportingBlocks(Map<String, Object> data, UnaryOperator<String> literal) {
    }

    static boolean truthy(@Nullable Object value) {
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value.toString());
    }

    static String string(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }
}

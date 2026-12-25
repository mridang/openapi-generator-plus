package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * The values the logicless Ruby templates of the whole SDK read: every optional part is a list of
 * no items or one, decided here, and every text of the document is already written for a comment.
 */
final class RubyTemplateValues {

    private RubyTemplateValues() {}

    /**
     * Adds the values of the header every Ruby file opens with.
     *
     * @param properties the properties of the generation, read and extended
     * @param doc writes prose for a Ruby comment
     */
    static void putHeader(final Map<String, Object> properties, final DocText doc) {
        properties.put("rubyHeaderNames", comments(properties.get("appName"), doc));
        properties.put("rubyHeaderDescriptions", comments(properties.get("appDescriptionProse"), doc));
        properties.put("rubyHeaderVersions", comments(properties.get("version"), doc));
    }

    /**
     * Adds the optional blocks that depend on the options of the generation.
     *
     * @param properties the properties of the generation, read and extended
     */
    static void putOptions(final Map<String, Object> properties) {
        final boolean tests = flag(properties.get("generateTests"));
        properties.put("rubyTestBlocks", OptionalBlock.when(tests));
        properties.put("rubyLintedPaths", tests ? "lib/ and test/" : "lib/");
        properties.put("rubyExampleBlocks", OptionalBlock.when(flag(properties.get("generateExamples"))));
        properties.put("rubyUnitTestBlocks", OptionalBlock.when(flag(properties.get("emitUnitTests"))));
        properties.put("rubyErrorParentFiles", OptionalBlock.of(properties.get("apiErrorParentFile")));
    }

    static boolean flag(@Nullable final Object value) {
        return value != null && Boolean.parseBoolean(String.valueOf(value));
    }

    static List<String> comments(@Nullable final Object value, final DocText doc) {
        return OptionalBlock.of(value == null ? null : doc.comment(String.valueOf(value)));
    }
}

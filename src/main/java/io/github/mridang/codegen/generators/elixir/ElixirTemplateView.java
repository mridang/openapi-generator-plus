package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * The values of the Elixir templates that depend on the generator's properties, decided here so the
 * templates only print them. It reads the properties when a template asks, because the framework sets
 * some of them after the generator's options are processed.
 */
public final class ElixirTemplateView {

    private final Map<String, Object> properties;
    private final UnaryOperator<String> comment;

    ElixirTemplateView(Map<String, Object> properties, UnaryOperator<String> comment) {
        this.properties = properties;
        this.comment = comment;
    }

    private List<String> commentOf(String key) {
        final Object value = properties.get(key);
        return OptionalBlock.of(OptionalBlock.isSet(value) ? comment.apply(String.valueOf(value)) : null);
    }

    /** The name of the API as comment text, none when the document has no title. */
    public List<String> appNameComments() {
        return commentOf("appName");
    }

    /** The version of the document as comment text, empty when it has none. */
    public String versionComment() {
        return String.join("", commentOf("version"));
    }

    /** The directories the formatter reads, with the examples when the package has them. */
    public String formatterDirectories() {
        return isSet("generateExamples") ? "{config,lib,test,examples}" : "{config,lib,test}";
    }

    /** The phony targets of the examples, with a leading space, or none without examples. */
    public String phonyExamples() {
        return isSet("generateExamples") ? " examples examples-run" : "";
    }

    /** One item when the package has tests, so the Credo list includes their directory. */
    public List<Boolean> testsDirectories() {
        return OptionalBlock.when(isSet("hasUnitTests"));
    }

    /** One item when the package has tests, so the Credo list includes the test directory of each app. */
    public List<Boolean> appsTestsDirectories() {
        return OptionalBlock.when(isSet("hasUnitTests"));
    }

    /** The line of the dependency list for the round trip test, which only the whole test tree has. */
    public List<String> roundTripDependencyLines() {
        return OptionalBlock.of(isSet("generateTests")
                ? "stream_data ~> 1.1  # test/object_serializer_test.exs (the D220 round trip)"
                : null);
    }

    private boolean isSet(String key) {
        return OptionalBlock.isSet(properties.get(key));
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(properties);
    }



}

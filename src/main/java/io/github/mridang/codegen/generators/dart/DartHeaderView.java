package io.github.mridang.codegen.generators.dart;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/** The texts of the header comment every generated Dart file starts with. */
@SuppressFBWarnings(
        value = {"EI_EXPOSE_REP", "EI_EXPOSE_REP2"},
        justification = "a template view over the generator's properties, read when the template asks")
public final class DartHeaderView {

    private final Map<String, Object> properties;
    private final DocText docs;

    /**
     * Creates the view.
     *
     * @param properties the additional properties of the generator, read when the template asks
     * @param docs the doc comment rules of the language
     */
    public DartHeaderView(Map<String, Object> properties, DocText docs) {
        this.properties = properties;
        this.docs = docs;
    }

    private List<String> comment(@Nullable Object value) {
        final String text = Objects.toString(value, "");
        return text.isEmpty() ? List.of() : List.of(docs.comment(text, "// "));
    }

    /** The title of the document as comment text, when it has one. */
    public List<String> nameLines() {
        return comment(properties.get("appName"));
    }

    /** The description of the document as comment text, when it has one. */
    public List<String> descriptionLines() {
        return comment(properties.get("appDescriptionProse"));
    }

    /** The version of the document as comment text. */
    public String version() {
        final String version = Objects.toString(properties.get("version"), "");
        return version.isEmpty() ? "" : docs.comment(version);
    }
}

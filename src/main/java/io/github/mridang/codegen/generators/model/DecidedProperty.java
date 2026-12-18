package io.github.mridang.codegen.generators.model;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.PresenceSyntax;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenProperty;

/**
 * One property of a model loop, written in the forms the language declares by presence. A template
 * reads it from {@code vendorExtensions.presence} inside the loop. The property is read when the
 * template asks, so its presence is the one the template's own loop sees.
 */
public final class DecidedProperty {

    /** The vendor extension a property carries this view under. */
    public static final String KEY = "presence";

    private final CodegenProperty property;
    private final PresenceSyntax syntax;

    /**
     * Creates the view.
     *
     * @param property the property
     * @param syntax the language's forms
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "both are read when the template asks")
    public DecidedProperty(CodegenProperty property, PresenceSyntax syntax) {
        this.property = property;
        this.syntax = syntax;
    }

    /** The property in each form the language declares by presence, by form name. */
    public Map<String, String> fieldText() {
        return syntax.write(property.required, property.isNullable, false, this::placeholder);
    }

    @Nullable
    private Object placeholder(String key) {
        if (key.startsWith("ext:")) {
            return property.vendorExtensions.get(key.substring(4));
        }
        switch (key) {
            case "name":
                return property.name;
            case "type":
                return property.dataType;
            case "wire":
                return property.baseName;
            default:
                return null;
        }
    }
}

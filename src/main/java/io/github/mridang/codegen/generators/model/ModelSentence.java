package io.github.mridang.codegen.generators.model;

import javax.annotation.Nullable;

/**
 * The sentence that documents a model, and a member of an enumeration, for which the document gives no
 * description. It is the same in every language; a language writes it in its own comment syntax.
 */
public enum ModelSentence {
    ENUMERATION("is an enumeration of allowed values."),
    CLASS("is a model class generated from the OpenAPI schema."),
    ONE_OF("is a union type (oneOf)."),
    ANY_OF("is a union type (anyOf).");

    private final String predicate;

    ModelSentence(String predicate) {
        this.predicate = predicate;
    }

    /**
     * The sentence for the kind of a model.
     *
     * @param model the decided model, or null for a schema that only renames another
     * @return the sentence
     */
    public static ModelSentence of(@Nullable DecidedModel model) {
        if (model == null || model.object()) {
            return CLASS;
        }
        return model.enumeration() ? ENUMERATION : model.inclusiveUnion() ? ANY_OF : ONE_OF;
    }

    /**
     * The sentence about one type.
     *
     * @param name the name of the type in the language
     * @return the name and what it is
     */
    public String about(String name) {
        return name + " " + predicate;
    }

    /**
     * The sentence about an enumeration member.
     *
     * @param literal the value of the member as the language writes it
     * @return the sentence, to be made safe for the comment it goes into
     */
    public static String aboutValue(String literal) {
        return "Represents the value " + literal + ".";
    }
}

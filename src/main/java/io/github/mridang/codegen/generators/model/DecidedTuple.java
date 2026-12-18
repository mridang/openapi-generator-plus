package io.github.mridang.codegen.generators.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A tuple component of the document as the language writes it: the type text of the positional type
 * every reference to it takes, and one item per position with its printed type and a sample value.
 * A tuple is not a model: it has no file; a runtime converter and a test fixture read this view.
 */
public final class DecidedTuple {

    /** One position of a tuple. */
    public static final class Item {
        private final int number;
        private final String typeText;
        private final String sample;
        private final boolean last;

        Item(int number, String typeText, String sample, boolean last) {
            this.number = number;
            this.typeText = Objects.requireNonNull(typeText, "typeText");
            this.sample = Objects.requireNonNull(sample, "sample");
            this.last = last;
        }

        /** The one-based position. */
        public int number() {
            return number;
        }

        /** The zero-based position. */
        public int index() {
            return number - 1;
        }

        /** The printed type of the item. */
        public String typeText() {
            return typeText;
        }

        /** A sample value of the item in the language, from the descriptor's sample literals. */
        public String sample() {
            return sample;
        }

        /** True for the last position. */
        public boolean last() {
            return last;
        }
    }

    private final String component;
    private final String typeName;
    private final String typeText;
    private final List<Item> items;

    DecidedTuple(String component, String typeName, String typeText, List<Item> items) {
        this.component = Objects.requireNonNull(component, "component");
        this.typeName = Objects.requireNonNull(typeName, "typeName");
        this.typeText = Objects.requireNonNull(typeText, "typeText");
        this.items = Collections.unmodifiableList(items);
    }

    /** The name of the component in the document. */
    public String component() {
        return component;
    }

    /** The component's name as a type name; a runtime type for the tuple is named from it. */
    public String typeName() {
        return typeName;
    }

    /** The positional type: the descriptor's tuple pattern over the printed item types. */
    public String typeText() {
        return typeText;
    }

    public List<Item> items() {
        return items;
    }

    public int arity() {
        return items.size();
    }

    /** True for a tuple of one item, which some languages spell differently. */
    public boolean single() {
        return items.size() == 1;
    }
}

package io.github.mridang.codegen.generators;

import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.SCHEMA_REF;
import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.list;
import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.obj;
import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.ref;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * The nesting dimension of the shape matrix: every allowed chain of one to three wrappers around
 * an object, written once with the members of each wrapper inline and once as components that
 * reference each other.
 *
 * <p>The covering array of {@link ShapeMatrixDimensions} pairs a feature with a slot, a name style
 * and a modifier, so it never writes a composition inside a composition, and a pairwise array
 * cannot express a triple. A chain is an ordered list of wrapper kinds, outermost first. Each
 * wrapper holds the next one and, for a composition, one sibling object. The innermost wrapper
 * holds the leaf object. The rows of the covering array and its pair counts are not touched: the
 * schemas of this class are extra components under the Nest prefix.
 */
final class ShapeMatrixNesting {

  /** The longest chain. */
  static final int MAX_DEPTH = 3;

  /** The leaf object every chain ends in. It has the discriminator property of the variants. */
  static final String LEAF = "NestLeaf";

  private static final String PREFIX = "Nest";

  /** The kinds of wrapper. */
  enum Kind {
    ALL_OF("AllOf"),
    ONE_OF("OneOf"),
    ANY_OF("AnyOf"),
    DISCRIMINATED_MAPPED("DiscMapped"),
    DISCRIMINATED_UNMAPPED("DiscUnmapped"),
    NULLABLE("Nullable"),
    ARRAY("Array"),
    MAP("Map");

    private final String label;

    Kind(String label) {
      this.label = label;
    }

    String label() {
      return label;
    }

    boolean discriminated() {
      return this == DISCRIMINATED_MAPPED || this == DISCRIMINATED_UNMAPPED;
    }
  }

  /** Whether a chain's members are written inside the chain or as components of their own. */
  enum Form {
    INLINE("Inline"),
    REFERENCED("Ref");

    private final String label;

    Form(String label) {
      this.label = label;
    }

    String label() {
      return label;
    }
  }

  private ShapeMatrixNesting() {}

  /**
   * Whether a chain is allowed. A nullable never holds a nullable, and a discriminated union holds
   * only objects that can carry the discriminator property: the leaf, an allOf of them, or another
   * discriminated union.
   */
  static boolean allowed(List<Kind> chain) {
    if (chain.isEmpty() || chain.size() > MAX_DEPTH) {
      return false;
    }
    for (int i = 0; i + 1 < chain.size(); i++) {
      Kind outer = chain.get(i);
      Kind inner = chain.get(i + 1);
      if (outer == Kind.NULLABLE && inner == Kind.NULLABLE) {
        return false;
      }
      if (outer.discriminated() && inner != Kind.ALL_OF && !inner.discriminated()) {
        return false;
      }
    }
    return true;
  }

  /** Every allowed chain of one to {@link #MAX_DEPTH} wrappers, shortest first. */
  static List<List<Kind>> chains() {
    List<List<Kind>> out = new ArrayList<>();
    List<List<Kind>> level = new ArrayList<>();
    level.add(List.of());
    for (int depth = 1; depth <= MAX_DEPTH; depth++) {
      List<List<Kind>> next = new ArrayList<>();
      for (List<Kind> prefix : level) {
        for (Kind kind : Kind.values()) {
          List<Kind> chain = new ArrayList<>(prefix);
          chain.add(kind);
          if (allowed(chain)) {
            next.add(List.copyOf(chain));
          }
        }
      }
      out.addAll(next);
      level = next;
    }
    return out;
  }

  /** The component name of a chain, for example NestRefAllOfOneOfArray. */
  static String name(Form form, List<Kind> chain) {
    StringBuilder name = new StringBuilder(PREFIX).append(form.label());
    for (Kind kind : chain) {
      name.append(kind.label());
    }
    return name.toString();
  }

  /**
   * Every component of the dimension, in a fixed order: the leaf, the siblings, then each chain
   * once inline and once referenced.
   */
  static Map<String, Object> schemas() {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put(LEAF, leafSchema());
    for (int level = 1; level <= MAX_DEPTH; level++) {
      out.put(sibling(level), siblingSchema(level));
      out.put(extra(level), extraSchema(level));
    }
    for (List<Kind> chain : chains()) {
      out.put(name(Form.INLINE, chain), inline(chain, 0));
    }
    for (List<Kind> chain : chains()) {
      out.put(name(Form.REFERENCED, chain), referenced(chain, 0));
    }
    return out;
  }

  /** The sibling variant of a union at a level: an object that has the discriminator property. */
  private static String sibling(int level) {
    return PREFIX + "Sibling" + level;
  }

  private static Map<String, Object> siblingSchema(int level) {
    return obj(
        "type",
        "object",
        "required",
        list("kind"),
        "properties",
        obj("kind", obj("type", "string", "enum", list("sibling" + level)), "n", obj("type", "integer")));
  }

  /** The sibling of an allOf at a level: an object that adds its own property. */
  private static String extra(int level) {
    return PREFIX + "Extra" + level;
  }

  private static Map<String, Object> extraSchema(int level) {
    return obj("type", "object", "properties", obj("extra" + level, obj("type", "string")));
  }

  private static int level(List<Kind> chain, int index) {
    return chain.size() - index;
  }

  /** The chain from an index on, with every member written inside it. */
  private static Map<String, Object> inline(List<Kind> chain, int index) {
    String tag = name(Form.INLINE, chain);
    Map<String, Object> inner =
        index + 1 < chain.size() ? inline(chain, index + 1) : tagged(leafSchema(), tag);
    return wrap(
        chain.get(index),
        level(chain, index),
        inner,
        null,
        tagged(siblingCopy(chain, index), tag));
  }

  /**
   * The object with one more property, named after the chain, so that two chains never write the
   * same inline object and a generator that names an inline object by its content cannot fold the
   * chains onto one model. A reference is left as it is.
   */
  @SuppressWarnings("unchecked")
  private static Map<String, Object> tagged(Map<String, Object> schema, String tag) {
    Object properties = schema.get("properties");
    if (properties instanceof Map) {
      Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) properties);
      copy.put("from" + tag, obj("type", "string"));
      Map<String, Object> out = new LinkedHashMap<>(schema);
      out.put("properties", copy);
      return out;
    }
    return schema;
  }

  /** The chain from an index on, with each wrapper a component that references the next. */
  private static Map<String, Object> referenced(List<Kind> chain, int index) {
    String innerName =
        index + 1 < chain.size()
            ? name(Form.REFERENCED, chain.subList(index + 1, chain.size()))
            : LEAF;
    return wrap(
        chain.get(index),
        level(chain, index),
        ref(innerName),
        innerName,
        ref(siblingOf(chain, index)));
  }

  private static String siblingOf(List<Kind> chain, int index) {
    int level = level(chain, index);
    return chain.get(index) == Kind.ALL_OF ? extra(level) : sibling(level);
  }

  private static Map<String, Object> leafSchema() {
    return obj(
        "type",
        "object",
        "required",
        list("kind"),
        "properties",
        obj("kind", obj("type", "string", "enum", list("leaf")), "value", obj("type", "string")));
  }

  /**
   * The sibling written inside the chain: a copy of the shared component. A mapped discriminator
   * names its sibling in the mapping, so the sibling is a reference there, because a mapping value
   * is a component and the schema it names must be one of the union's variants.
   */
  private static Map<String, Object> siblingCopy(List<Kind> chain, int index) {
    int level = level(chain, index);
    if (chain.get(index) == Kind.DISCRIMINATED_MAPPED) {
      return ref(sibling(level));
    }
    return chain.get(index) == Kind.ALL_OF ? extraSchema(level) : siblingSchema(level);
  }

  /**
   * One wrapper around an inner schema. The inner schema is a reference when {@code innerName} is
   * given. A mapped discriminator maps the sibling and, when the inner schema is a reference, the
   * inner schema, because a mapping value can only name a component.
   */
  private static Map<String, Object> wrap(
      Kind kind,
      int level,
      Map<String, Object> inner,
      @Nullable String innerName,
      Map<String, Object> sibling) {
    switch (kind) {
      case ALL_OF:
        return obj("allOf", list(inner, sibling));
      case ONE_OF:
        return obj("oneOf", list(inner, sibling));
      case ANY_OF:
        return obj("anyOf", list(inner, sibling));
      case DISCRIMINATED_UNMAPPED:
        return obj("oneOf", list(inner, sibling), "discriminator", obj("propertyName", "kind"));
      case DISCRIMINATED_MAPPED:
        Map<String, Object> mapping = new LinkedHashMap<>();
        mapping.put("sibling" + level, SCHEMA_REF + sibling(level));
        if (innerName != null) {
          mapping.put("inner" + level, SCHEMA_REF + innerName);
        }
        return obj(
            "oneOf",
            list(inner, sibling),
            "discriminator",
            obj("propertyName", "kind", "mapping", mapping));
      case NULLABLE:
        return obj("anyOf", list(inner, obj("type", "null")));
      case ARRAY:
        return obj("type", "array", "items", inner);
      case MAP:
        return obj("type", "object", "additionalProperties", inner);
      default:
        throw new IllegalStateException(kind.name());
    }
  }
}

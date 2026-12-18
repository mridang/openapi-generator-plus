package io.github.mridang.codegen.generators;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The method variants of an operation that declares several request media types (D261).
 *
 * <p>An operation whose request body declares more than one media type gets one method per type,
 * in all twelve SDKs. The variant for the JSON type ({@code application/json} or a {@code +json}
 * type) keeps the plain operation name; with no JSON type the first declared type keeps it. Every
 * other variant takes the operation name plus the suffix of its type, and each variant is typed
 * from its own media type's schema. This class holds the suffix table, so the naming is decided
 * once for all languages; the generator derives every name from the suffix it returns.
 */
public final class MediaTypeVariants {

  /** Suffixes that are not the subtype in Pascal case, keyed by the bare lower-case type. */
  private static final Map<String, String> NAMED_SUFFIXES =
      Map.of(
          "multipart/form-data", "FormData",
          "application/x-www-form-urlencoded", "Form",
          "text/plain", "Text",
          "application/octet-stream", "Octet");

  private MediaTypeVariants() {}

  /**
   * Returns the media type without its parameters, trimmed and lower-cased, so
   * {@code Application/JSON; charset=utf-8} is {@code application/json}.
   *
   * @param mediaType the declared media type, may be {@code null}
   * @return the bare lower-case type, or the empty string for {@code null}
   */
  public static String bareType(String mediaType) {
    if (mediaType == null) {
      return "";
    }
    final int semicolon = mediaType.indexOf(';');
    final String bare = semicolon < 0 ? mediaType : mediaType.substring(0, semicolon);
    return bare.trim().toLowerCase(Locale.ROOT);
  }

  /**
   * Returns whether the type is the JSON variant: {@code application/json} or a {@code +json}
   * structured-syntax type.
   *
   * @param mediaType the declared media type
   * @return true for the JSON family
   */
  public static boolean isJson(String mediaType) {
    final String bare = bareType(mediaType);
    return bare.equals("application/json") || bare.endsWith("+json");
  }

  /**
   * Returns the index of the variant that keeps the plain operation name: the exact
   * {@code application/json} when declared, else the first {@code +json} type, else the first
   * declared type.
   *
   * @param mediaTypes the declared request media types, in declaration order, not empty
   * @return the index of the plain variant
   */
  public static int primaryIndex(List<String> mediaTypes) {
    for (int i = 0; i < mediaTypes.size(); i++) {
      if (bareType(mediaTypes.get(i)).equals("application/json")) {
        return i;
      }
    }
    for (int i = 0; i < mediaTypes.size(); i++) {
      if (isJson(mediaTypes.get(i))) {
        return i;
      }
    }
    return 0;
  }

  /**
   * Returns the suffix of each declared type, in declaration order. The plain variant is still
   * given an entry, so a caller that names it uses {@link #primaryIndex} and skips that entry.
   *
   * <p>The suffix is the named entry of the table for the common types (a form, a text, an octet
   * stream), otherwise the subtype in Pascal case ({@code image/jpeg} is {@code Jpeg},
   * {@code image/svg+xml} is {@code SvgXml}). A media range is the type with {@code Any} for the
   * subtype ({@code image/*} is {@code ImageAny}, {@code *}{@code /*} is {@code Any}). When two
   * types would share a suffix, both take the full form {@code <Type><Subtype>} ({@code text/xml}
   * is {@code TextXml}).
   *
   * @param mediaTypes the declared request media types, in declaration order
   * @return one suffix per type, in the same order
   */
  public static List<String> suffixes(List<String> mediaTypes) {
    final List<String> base = new ArrayList<>();
    for (final String mediaType : mediaTypes) {
      base.add(baseSuffix(mediaType));
    }
    final List<String> result = new ArrayList<>();
    for (int i = 0; i < mediaTypes.size(); i++) {
      final String suffix = base.get(i);
      final boolean shared = base.indexOf(suffix) != base.lastIndexOf(suffix);
      result.add(shared ? fullSuffix(mediaTypes.get(i)) : suffix);
    }
    return result;
  }

  /**
   * Returns the suffix of one type as {@link #suffixes} computes it when it stands alone.
   *
   * @param mediaType the declared request media type
   * @return the Pascal-case suffix
   */
  static String baseSuffix(String mediaType) {
    final String bare = bareType(mediaType);
    final String named = NAMED_SUFFIXES.get(bare);
    if (named != null) {
      return named;
    }
    final int slash = bare.indexOf('/');
    final String type = slash < 0 ? bare : bare.substring(0, slash);
    final String subtype = slash < 0 ? "" : bare.substring(slash + 1);
    if (type.equals("*")) {
      return "Any";
    }
    if (subtype.equals("*")) {
      return pascal(type) + "Any";
    }
    return pascal(subtype);
  }

  /**
   * Returns the full suffix {@code <Type><Subtype>} used when two types share a base suffix.
   *
   * @param mediaType the declared request media type
   * @return the Pascal-case type and subtype joined
   */
  private static String fullSuffix(String mediaType) {
    final String bare = bareType(mediaType);
    final int slash = bare.indexOf('/');
    if (slash < 0) {
      return pascal(bare);
    }
    return pascal(bare.substring(0, slash)) + pascal(bare.substring(slash + 1));
  }

  /**
   * Returns the suffix as it is written into a raw operation identifier: a leading underscore and
   * the suffix in snake case ({@code FormData} is {@code _form_data}). The generator's own naming
   * then gives each language its spelling, so {@code setPetAvatar} with this suffix is
   * {@code setPetAvatarFormData} in Java and {@code set_pet_avatar_form_data} in Python.
   *
   * @param suffix a suffix returned by {@link #suffixes}
   * @return the underscore-prefixed snake-case suffix
   */
  public static String rawSuffix(String suffix) {
    final StringBuilder out = new StringBuilder("_");
    for (int i = 0; i < suffix.length(); i++) {
      final char c = suffix.charAt(i);
      if (Character.isUpperCase(c) && i > 0) {
        out.append('_');
      }
      out.append(Character.toLowerCase(c));
    }
    return out.toString();
  }

  /**
   * Upper-cases the first letter of each run of letters and digits and removes the rest, so
   * {@code svg+xml} is {@code SvgXml} and {@code vnd.api+json} is {@code VndApiJson}.
   */
  private static String pascal(String text) {
    final StringBuilder out = new StringBuilder();
    boolean upper = true;
    for (int i = 0; i < text.length(); i++) {
      final char c = text.charAt(i);
      if (Character.isLetterOrDigit(c)) {
        out.append(upper ? Character.toUpperCase(c) : c);
        upper = false;
      } else {
        upper = true;
      }
    }
    return out.toString();
  }
}

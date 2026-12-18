package io.github.mridang.codegen.spec.parity;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The shape of a behaviour id and the name normalisation the parity check matches by. A behaviour
 * id is an area (lower-case letters only) followed by exactly three digits, for example {@code
 * transport014}; a test carries it in its metadata, never in its name (see {@link TestIdIndex}).
 */
public final class BehaviourId {

  /** Matches a catalogue id: lower-case letters, then exactly three digits. */
  public static final Pattern CATALOGUE_ID = Pattern.compile("[a-z]+\\d{3}");

  private BehaviourId() {}

  /** The lower-cased name with every character that is not a letter or digit removed. */
  static String squash(String rawName) {
    return rawName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
  }
}

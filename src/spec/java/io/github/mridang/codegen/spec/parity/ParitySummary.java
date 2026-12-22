package io.github.mridang.codegen.spec.parity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What one language's client spec reported: how many tests ran and the canonical key of each, so
 * a later spec can compare the languages without running them again.
 */
public final class ParitySummary {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  /** Separates the suite a test was reported under from its name in {@link #names()}. */
  private static final char SUITE_SEPARATOR = '\u001F';

  private final String language;
  private final long writtenAt;
  private final int total;
  private final SortedSet<String> keys;
  private final List<String> errors;
  private final List<String> names;
  private final SortedMap<String, String> ids;
  private final SortedMap<String, String> skipped;

  public ParitySummary(
      String language, long writtenAt, int total, SortedSet<String> keys, List<String> errors) {
    this(language, writtenAt, total, keys, errors, List.of());
  }

  public ParitySummary(
      String language,
      long writtenAt,
      int total,
      SortedSet<String> keys,
      List<String> errors,
      List<String> names) {
    this(language, writtenAt, total, keys, errors, names, Map.of(), Map.of());
  }

  /**
   * @param ids the behaviour id of each test of {@code names}, read from the test's metadata in
   *     the sources (see {@link TestIdIndex}); a test without an entry in {@code ids} or {@code
   *     skipped} carries no id
   * @param skipped the behaviour id of each test of {@code names} the runner skipped
   */
  public ParitySummary(
      String language,
      long writtenAt,
      int total,
      SortedSet<String> keys,
      List<String> errors,
      List<String> names,
      Map<String, String> ids,
      Map<String, String> skipped) {
    this.language = language;
    this.writtenAt = writtenAt;
    this.total = total;
    this.keys = Collections.unmodifiableSortedSet(new TreeSet<>(keys));
    this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
    this.names = Collections.unmodifiableList(new ArrayList<>(names));
    this.ids = Collections.unmodifiableSortedMap(new TreeMap<>(ids));
    this.skipped = Collections.unmodifiableSortedMap(new TreeMap<>(skipped));
  }

  /** The behaviour id of each test of {@link #names()} that ran and carries one. */
  public SortedMap<String, String> ids() {
    return ids;
  }

  /**
   * The behaviour id of each test of {@link #names()} that the runner skipped. Such a test does not
   * cover its behaviour, so its id is not in {@link #ids()}.
   */
  public SortedMap<String, String> skipped() {
    return skipped;
  }

  /**
   * Every reported test case, sorted, duplicates kept: its suite and its raw name joined by
   * {@link #qualify(String, String)}, so that two tests with the same name in different suites
   * (a "redacts secret" test in every authenticator's suite) stay two tests.
   */
  public List<String> names() {
    return names;
  }

  /** One reported test: the suite (class, module or file) it ran under, and its raw name. */
  public static String qualify(String suite, String name) {
    return suite.trim() + SUITE_SEPARATOR + name;
  }

  /** The raw name of a test recorded by {@link #qualify(String, String)}. */
  public static String nameOf(String test) {
    int at = test.indexOf(SUITE_SEPARATOR);
    return at < 0 ? test : test.substring(at + 1);
  }

  /** The suite of a test recorded by {@link #qualify(String, String)}, empty when it has none. */
  public static String suiteOf(String test) {
    int at = test.indexOf(SUITE_SEPARATOR);
    return at < 0 ? "" : test.substring(0, at);
  }

  public String language() {
    return language;
  }

  /** Epoch milliseconds at which the report was read. */
  public long writtenAt() {
    return writtenAt;
  }

  /** The number of test cases the reports hold, before the keys are de-duplicated. */
  public int total() {
    return total;
  }

  /** The canonical {@code subject::test} keys, sorted. */
  public SortedSet<String> keys() {
    return keys;
  }

  /** Reports that could not be read, one message each. */
  public List<String> errors() {
    return errors;
  }

  /** The subjects of {@link #keys()}, sorted. */
  public SortedSet<String> groups() {
    SortedSet<String> groups = new TreeSet<>();
    for (String key : keys) {
      groups.add(key.substring(0, key.indexOf("::")));
    }
    return groups;
  }

  public String toJson() {
    ObjectNode root = MAPPER.createObjectNode();
    root.put("language", language);
    root.put("writtenAt", writtenAt);
    root.put("total", total);
    ArrayNode errorNodes = root.putArray("errors");
    errors.forEach(errorNodes::add);
    ArrayNode nameNodes = root.putArray("names");
    names.forEach(nameNodes::add);
    ObjectNode idNodes = root.putObject("ids");
    ids.forEach(idNodes::put);
    ObjectNode skippedNodes = root.putObject("skipped");
    skipped.forEach(skippedNodes::put);
    ArrayNode keyNodes = root.putArray("keys");
    keys.forEach(keyNodes::add);
    try {
      return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  public static ParitySummary fromJson(String json) throws IOException {
    JsonNode root = MAPPER.readTree(json);
    SortedSet<String> keys = new TreeSet<>();
    root.path("keys").forEach(node -> keys.add(node.asText()));
    List<String> errors = new ArrayList<>();
    root.path("errors").forEach(node -> errors.add(node.asText()));
    List<String> names = new ArrayList<>();
    root.path("names").forEach(node -> names.add(node.asText()));
    Map<String, String> ids = new TreeMap<>();
    root.path("ids").properties().forEach(e -> ids.put(e.getKey(), e.getValue().asText()));
    Map<String, String> skipped = new TreeMap<>();
    root.path("skipped")
        .properties()
        .forEach(e -> skipped.put(e.getKey(), e.getValue().asText()));
    return new ParitySummary(
        root.path("language").asText(),
        root.path("writtenAt").asLong(),
        root.path("total").asInt(),
        keys,
        errors,
        names,
        ids,
        skipped);
  }
}

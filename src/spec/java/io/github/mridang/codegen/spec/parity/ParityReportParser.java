package io.github.mridang.codegen.spec.parity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Reads the JUnit XML reports of one language into a {@link ParitySummary}. Handles both the
 * {@code <testsuites>} root of a combined report and the {@code <testsuite>} root of a per-class
 * one, and every level of nested suites. A report that is not well-formed XML (a form feed in a
 * Dart test name once made the whole file unreadable) is recorded as an error rather than
 * skipped, because a language whose tests cannot be read must not pass as having none missing.
 */
public final class ParityReportParser {

  private ParityReportParser() {}

  /**
   * Parses every {@code *.xml} file directly under {@code reportsDir}.
   *
   * @param language the short language id
   * @param reportsDir the folder the language's test runner wrote its reports to; may be missing
   * @param writtenAt the time to record in the summary
   */
  public static ParitySummary parse(String language, Path reportsDir, long writtenAt) {
    return parse(language, reportsDir, writtenAt, TestIdIndex.empty());
  }

  /**
   * As {@link #parse(String, Path, long)}, and records the behaviour id of each test that {@code
   * index} resolves from the test's metadata in the sources. A name that two tests with different
   * ids match equally well is recorded as an error, so it fails the comparison rather than being
   * counted against the wrong behaviour. The id of a test the runner skipped is kept apart, in
   * {@link ParitySummary#skipped()}, because a test that did not run checks nothing.
   *
   * @param index the ids of the language's tests, read from the generated SDK
   */
  public static ParitySummary parse(
      String language, Path reportsDir, long writtenAt, TestIdIndex index) {
    SortedSet<String> keys = new TreeSet<>();
    Map<String, String> ids = new TreeMap<>();
    Map<String, String> skipped = new TreeMap<>();
    List<String> errors = new ArrayList<>();
    int[] total = {0};
    List<String> names = new ArrayList<>();
    if (!Files.isDirectory(reportsDir)) {
      errors.add("no reports directory at " + reportsDir);
      return new ParitySummary(language, writtenAt, 0, keys, errors, names, ids, skipped);
    }
    List<Path> files;
    try (Stream<Path> stream = Files.list(reportsDir)) {
      files =
          stream
              .filter(p -> p.getFileName().toString().endsWith(".xml"))
              .sorted()
              .collect(Collectors.toList());
    } catch (IOException e) {
      errors.add("cannot list " + reportsDir + ": " + e.getMessage());
      return new ParitySummary(language, writtenAt, 0, keys, errors, names, ids, skipped);
    }
    for (Path file : files) {
      try {
        collect(language, document(file).getDocumentElement(), keys, names, total, index, ids, skipped, errors);
      } catch (Exception e) {
        errors.add("cannot read " + file.getFileName() + ": " + e.getMessage());
      }
    }
    Collections.sort(names);
    return new ParitySummary(language, writtenAt, total[0], keys, errors, names, ids, skipped);
  }

  private static Document document(Path file) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(false);
    factory.setValidating(false);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    DocumentBuilder builder = factory.newDocumentBuilder();
    return builder.parse(file.toFile());
  }

  /**
   * The class, suite or file a test ran under. A JVM test is keyed by its own class: the
   * {@code classname} of a nested test is the binary name of its class ({@code Outer$Inner}), while
   * the enclosing suite element of a nested class is not reliable, so the same test can be listed
   * under several suite elements with different names. Every other runner keeps the class and the
   * suite element together.
   */
  private static String suiteOf(String language, Element testcase, Element suite) {
    String classname = testcase.getAttribute("classname").trim();
    if (("java".equals(language) || "kotlin".equals(language)) && !classname.isEmpty()) {
      return classname;
    }
    return (classname + " " + suite.getAttribute("name")).trim();
  }

  /** Whether the runner reported the test as skipped: its element holds a {@code <skipped>} child. */
  private static boolean isSkipped(Element testcase) {
    NodeList children = testcase.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      if ("skipped".equals(children.item(i).getNodeName())) {
        return true;
      }
    }
    return false;
  }

  private static void collect(String language, Element element, SortedSet<String> keys,
      List<String> names, int[] total, TestIdIndex index, Map<String, String> ids,
      Map<String, String> skipped, List<String> errors) {
    NodeList children = element.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node child = children.item(i);
      if (child.getNodeType() != Node.ELEMENT_NODE) {
        continue;
      }
      Element childElement = (Element) child;
      if ("testcase".equals(childElement.getTagName()) && "testsuite".equals(element.getTagName())) {
        total[0]++;
        String name = childElement.getAttribute("name");
        String suite = suiteOf(language, childElement, element);
        String test = ParitySummary.qualify(suite, name);
        names.add(test);
        TestIdIndex.Lookup lookup = index.lookup(suite, name);
        Map<String, String> target = isSkipped(childElement) ? skipped : ids;
        lookup.id().ifPresent(id -> target.put(test, id));
        if (!lookup.ambiguous().isEmpty()) {
          String error = "test " + name + " matches the tests of " + lookup.ambiguous()
              + " equally well; give one of them a different name";
          if (!errors.contains(error)) {
            errors.add(error);
          }
        }
        keys.add(
            TestNameNormaliser.normalise(
                    language,
                    childElement.getAttribute("classname"),
                    element.getAttribute("name"),
                    childElement.getAttribute("name"))
                .canonical());
      } else {
        collect(language, childElement, keys, names, total, index, ids, skipped, errors);
      }
    }
  }
}

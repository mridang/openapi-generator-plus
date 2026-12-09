package io.github.mridang.codegen.generators.helpers;

import java.util.List;

/**
 * The per-language rules the generated model files are checked against, held as data. A rule is a
 * regular expression or a word list; the checks themselves are in the test, so a language is added
 * here and not by a new branch of code.
 *
 * <p>The names of the languages are the generator names without their {@code -plus} suffix, as
 * {@code BenchmarkRunner} takes them. Reserved words come from the resource {@code
 * reserved-words/<name>.txt} of each language.
 */
public final class ModelOutputRules {

  /** One language's rules. */
  public static final class Language {

    /** The language name, as {@code BenchmarkRunner} takes it. */
    public final String name;

    /** The extension of a model file. */
    public final String extension;

    /** A declared type name must match this whole expression. */
    public final String typeGrammar;

    /** Finds a type declaration; group 1 is the declared name (a dotted name is split on dots). */
    public final String typeDeclaration;

    /** Finds a member declaration (field, property, enum member); group 1 is the name. */
    public final String memberDeclaration;

    /** A line that is a comment and so carries no type reference. */
    public final String commentLine;

    /** A line that imports or uses another module; the names it holds are imported. */
    public final String importLine;

    /** Names the language provides without a declaration. */
    public final List<String> builtins;

    /** Generic container words that must take type arguments, as {@code List<T>} does. */
    public final List<String> containers;

    /** The characters that may follow a container word where its type arguments are written. */
    public final String containerOpeners;

    Language(
        String name,
        String extension,
        String typeGrammar,
        String typeDeclaration,
        String memberDeclaration,
        String commentLine,
        String importLine,
        List<String> builtins,
        List<String> containers,
        String containerOpeners) {
      this.name = name;
      this.extension = extension;
      this.typeGrammar = typeGrammar;
      this.typeDeclaration = typeDeclaration;
      this.memberDeclaration = memberDeclaration;
      this.commentLine = commentLine;
      this.importLine = importLine;
      this.builtins = builtins;
      this.containers = containers;
      this.containerOpeners = containerOpeners;
    }
  }

  private static final String IDENT = "[A-Za-z_][A-Za-z0-9_]*";

  /** The twelve languages, in the order the generator names them. */
  public static final List<Language> LANGUAGES =
      List.of(
          new Language(
              "java",
              ".java",
              IDENT,
              "\\b(?:class|interface|enum|record)\\s+(" + IDENT + ")",
              "\\b(?:private|public|protected)\\s+[\\w.<>?,\\[\\] ]+?\\s+(" + IDENT + ")\\s*[;=]",
              "^\\s*(?://|/?\\*)",
              "^\\s*(?:import|package)\\s",
              List.of("String", "Integer", "Long", "Double", "Float", "Boolean", "Object", "Byte",
                  "Short", "Character", "Number", "Void", "BigDecimal", "BigInteger", "UUID",
                  "LocalDate", "OffsetDateTime", "Instant", "Optional", "Exception", "Override",
                  "Deprecated", "Iterable", "Collection", "Math", "System", "Enum", "Record"),
              List.of("List", "Map", "Set", "HashMap", "ArrayList", "HashSet"),
              "<"),
          new Language(
              "kotlin",
              ".kt",
              IDENT,
              "\\b(?:class|interface|object)\\s+(" + IDENT + ")",
              "\\bval\\s+(" + IDENT + ")",
              "^\\s*(?://|/?\\*)",
              "^\\s*(?:import|package)\\s|^@file:",
              List.of("String", "Int", "Long", "Double", "Float", "Boolean", "Any", "Byte",
                  "Short", "Char", "Unit", "Nothing", "Number", "Exception", "Enum", "Serializable",
                  "UByteArray", "ByteArray", "UUID", "LocalDate", "Instant", "Map", "Pair"),
              List.of("List", "Map", "Set", "MutableList", "MutableMap", "MutableSet"),
              "<"),
          new Language(
              "csharp",
              ".cs",
              IDENT,
              "\\b(?:class|enum|record|struct|interface)\\s+(" + IDENT + ")",
              "\\b(" + IDENT + ")\\s*\\{\\s*get",
              "^\\s*(?://|/\\*)",
              "^\\s*(?:using|namespace)\\s",
              List.of("String", "Int32", "Int64", "Double", "Single", "Boolean", "Object", "Byte",
                  "Decimal", "Guid", "DateTime", "DateTimeOffset", "Nullable", "Exception",
                  "Enum", "Uri", "Stream"),
              List.of("List", "Dictionary", "HashSet", "IEnumerable", "ICollection"),
              "<"),
          new Language(
              "php",
              ".php",
              IDENT,
              "\\b(?:class|interface|enum|trait)\\s+(" + IDENT + ")",
              "\\b(?:public|protected|private)\\s+(?:readonly\\s+)?(?:[\\w\\\\|?]+\\s+)?\\$(" + IDENT + ")",
              "^\\s*(?://|/?\\*|#)",
              "^\\s*use\\s|^\\s*namespace\\s",
              List.of("Exception", "Stringable", "Hashable", "Map", "Set", "Vector", "Pair",
                  "DateTimeImmutable", "Serializable", "SerializedName", "Generator"),
              List.of(),
              ""),
          new Language(
              "python",
              ".py",
              IDENT,
              "^class\\s+(" + IDENT + ")",
              "^\\s+(" + IDENT + ")\\s*:",
              "^\\s*#",
              "^\\s*(?:import|from)\\s",
              List.of("str", "int", "float", "bool", "bytes", "object", "Exception", "Enum",
                  "BaseModel", "Field", "ConfigDict", "Any", "Optional", "Union", "Literal",
                  "Annotated", "UUID", "Decimal", "Field"),
              List.of("List", "Dict", "Set", "Tuple"),
              "["),
          new Language(
              "ruby",
              ".rbs",
              "[A-Z][A-Za-z0-9_]*",
              "^\\s*(?:class|module|type|interface)\\s+([A-Z][A-Za-z0-9_]*)",
              "^\\s*def\\s+(" + IDENT + ")",
              "^\\s*#",
              "^\\s*(?:require|use)\\s",
              List.of("String", "Integer", "Float", "Symbol", "Hash", "Array", "Object", "Time",
                  "Date", "BasicObject", "Exception", "StandardError", "Numeric", "Boolean"),
              List.of("Array", "Hash"),
              "["),
          new Language(
              "node",
              ".ts",
              "[A-Za-z_$][A-Za-z0-9_$]*",
              "\\b(?:class|interface|enum|type)\\s+([A-Za-z_$][A-Za-z0-9_$]*)",
              "^\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\??:",
              "^\\s*(?://|/?\\*)",
              "^\\s*(?:import|export\\s+\\*|export\\s+\\{)",
              List.of("String", "Number", "Boolean", "Object", "Date", "Error", "Array", "Record",
                  "Map", "Set", "Promise", "Uint8Array", "Partial", "Readonly", "BigInt", "Symbol",
                  "Function", "JSON", "Math", "Buffer", "Decimal"),
              List.of("Array", "Record", "Map", "Set"),
              "<"),
          new Language(
              "dart",
              ".dart",
              IDENT,
              "\\bclass\\s+(" + IDENT + ")",
              "\\bfinal\\s+[\\w<>?]+\\??\\s+(" + IDENT + ")",
              "^\\s*(?://|/?\\*)",
              "^\\s*(?:import|export|part)\\s",
              List.of("String", "int", "double", "num", "bool", "Object", "DateTime", "Uri",
                  "Exception", "Map", "List", "Set", "Iterable", "Duration", "BigInt", "Uint8List",
                  "Future", "Function", "Enum", "Null"),
              List.of("List", "Map", "Set"),
              "<"),
          new Language(
              "go",
              ".go",
              IDENT,
              "\\btype\\s+(" + IDENT + ")\\s+struct",
              "^\\t([A-Z][A-Za-z0-9_]*)\\s",
              "^\\s*//",
              "^\\s*(?:import|package)\\s|^\\t\\\"",
              List.of("String", "Int", "Int64", "Float64", "Bool", "Error", "Time", "Duration",
                  "Reader", "Writer", "Context", "Mutex", "Client", "Option", "Response", "Request",
                  "Value", "Decoder", "Encoder", "Null", "UUID", "Date"),
              List.of(),
              ""),
          new Language(
              "rust",
              ".rs",
              IDENT,
              "\\b(?:struct|enum|type)\\s+(" + IDENT + ")",
              "\\bpub\\s+(" + IDENT + ")\\s*:",
              "^\\s*(?://|/?\\*)",
              "^\\s*(?:use|mod|pub use)\\s",
              List.of("String", "Vec", "Option", "Result", "Box", "HashMap", "HashSet", "Value",
                  "Self", "Default", "Debug", "Clone", "Serialize", "Deserialize", "Error",
                  "Display", "Ordering", "Cow", "Url", "Duration", "DateTime", "Uuid", "Decimal",
                  "Bytes", "PartialEq", "Eq", "Hash", "Default", "Serialize", "Deserialize"),
              List.of("Vec", "HashMap", "HashSet"),
              "<"),
          new Language(
              "swift",
              ".swift",
              IDENT,
              "\\b(?:struct|enum|class|protocol|typealias)\\s+(" + IDENT + ")",
              "\\b(?:let|var|case)\\s+(" + IDENT + ")",
              "^\\s*(?://|/\\*|///)",
              "^\\s*import\\s",
              List.of("String", "Int", "Int64", "Double", "Float", "Bool", "Any", "AnyObject",
                  "Data", "Date", "URL", "UUID", "Error", "Decimal", "Optional", "Codable",
                  "Hashable", "Encodable", "Decodable", "Sendable", "CaseIterable", "Never",
                  "CustomStringConvertible", "Void", "Result"),
              List.of("Array", "Dictionary", "Set"),
              "<"),
          new Language(
              "elixir",
              ".ex",
              "[A-Z][A-Za-z0-9_]*",
              "defmodule\\s+([A-Z][A-Za-z0-9_.]*)",
              "\\bdef\\s+(" + IDENT + ")",
              "^\\s*#",
              "^\\s*(?:import|alias|use|require)\\s",
              List.of("String", "Integer", "Float", "Atom", "Map", "List", "Keyword", "Date",
                  "DateTime", "Decimal", "URI", "Jason", "Enum", "Kernel", "Access", "Exception",
                  "Stream", "Agent", "Task", "Regex", "Base", "Mix"),
              List.of(),
              ""));

  private ModelOutputRules() {}
}

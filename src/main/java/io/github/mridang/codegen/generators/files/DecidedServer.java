package io.github.mridang.codegen.generators.files;

import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * What a template needs to know about one server, one server variant or one server variable, decided
 * from the data the shared generator built for it.
 */
public final class DecidedServer {

  private final Map<String, Object> data;
  private final String variableType;
  private final String variableValueSuffix;

  private DecidedServer(Map<String, Object> data, String variableType, String variableValueSuffix) {
    this.data = data;
    this.variableType = variableType;
    this.variableValueSuffix = variableValueSuffix;
  }

  /**
   * Attaches the view to the data of a server or a server variant, under {@code decided}.
   *
   * @param data the data the templates are rendered with
   */
  public static void attach(Map<String, Object> data) {
    data.put("decided", new DecidedServer(data, "", ""));
  }

  /**
   * Attaches the view to the data of a server variable, under {@code decided}.
   *
   * @param data the data of the variable
   * @param stringType the type of a variable that takes any text
   * @param enumType the type of a variable that takes one of an enumerated set of values
   * @param enumValueSuffix what reads the text out of a value of {@code enumType}
   */
  public static void attachVariable(
      Map<String, Object> data, String stringType, String enumType, String enumValueSuffix) {
    final boolean enumerated = Boolean.TRUE.equals(data.get("hasEnumValues"));
    data.put(
        "decided",
        new DecidedServer(data, enumerated ? enumType : stringType, enumerated ? enumValueSuffix : ""));
  }

  /** Whether the server has a description. */
  public boolean serverDescribed() {
    return data.get("serverDescription") != null;
  }

  /** Whether the server has a name. */
  public boolean serverNamed() {
    return data.get("serverName") != null;
  }

  /** Whether the URL of the server or the variant has variables. */
  public boolean serverTemplated() {
    return Boolean.TRUE.equals(data.get("hasVariables"));
  }

  /** Whether the variant has a description that is not blank. */
  public boolean variantDescribed() {
    return Boolean.TRUE.equals(data.get("hasDescription"));
  }

  /** The enums the variables of an operation's servers declare. */
  public Object serverDeclaredEnums() {
    return data.getOrDefault("serverEnums", List.of());
  }

  /** Whether the variable has a description. */
  public boolean variableDescribed() {
    return data.get("varDescription") != null;
  }

  /** Whether the variable takes one of an enumerated set of values. */
  public boolean variableEnumerated() {
    return Boolean.TRUE.equals(data.get("hasEnumValues"));
  }

  /** The values an enumerated server variable admits, as the document writes them. */
  public Object variableAdmittedValues() {
    return data.getOrDefault("varEnumValues", List.of());
  }

  /** The members of the enum of a variable: name and literal. */
  @Nullable
  public Object variableMembers() {
    return data.get("enumValues");
  }

  /** The type the variable is declared with. */
  public String variableType() {
    return variableType;
  }

  /** What follows a reference to the variable to read its text: empty for a plain text variable. */
  public String variableValueSuffix() {
    return variableValueSuffix;
  }
}

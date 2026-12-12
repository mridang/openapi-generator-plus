package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MediaTypeVariantsTest {

  @Test
  @DisplayName("the bare type drops parameters and is lower-cased")
  void bareType() {
    assertEquals("application/json", MediaTypeVariants.bareType("Application/JSON; charset=utf-8"));
  }

  @Test
  @DisplayName("application/json and a +json type are the JSON family, nothing else is")
  void jsonFamily() {
    assertTrue(MediaTypeVariants.isJson("application/json"));
    assertTrue(MediaTypeVariants.isJson("application/json; charset=utf-8"));
    assertTrue(MediaTypeVariants.isJson("application/merge-patch+json"));
    assertFalse(MediaTypeVariants.isJson("text/plain"));
    assertFalse(MediaTypeVariants.isJson("application/jsonl"));
  }

  @Test
  @DisplayName("the exact application/json keeps the plain name, ahead of an earlier +json type")
  void primaryPrefersExactJson() {
    assertEquals(
        2,
        MediaTypeVariants.primaryIndex(
            List.of("image/jpeg", "image/png", "application/json")));
    assertEquals(
        1,
        MediaTypeVariants.primaryIndex(
            List.of("application/merge-patch+json", "application/json")));
  }

  @Test
  @DisplayName("with a +json type and no exact JSON the first +json type keeps the plain name")
  void primaryFallsBackToPlusJson() {
    assertEquals(
        1,
        MediaTypeVariants.primaryIndex(
            List.of("application/xml", "application/vnd.api+json")));
  }

  @Test
  @DisplayName("with no JSON type the first declared type keeps the plain name")
  void primaryIsFirstWithoutJson() {
    assertEquals(0, MediaTypeVariants.primaryIndex(List.of("multipart/form-data", "application/octet-stream")));
    assertEquals(0, MediaTypeVariants.primaryIndex(List.of("text/plain")));
  }

  @Test
  @DisplayName("the table names the common types, the subtype names the rest")
  void namedAndSubtypeSuffixes() {
    assertEquals(
        List.of("Jpeg", "Png", "Json"),
        MediaTypeVariants.suffixes(List.of("image/jpeg", "image/png", "application/json")));
    assertEquals(
        List.of("FormData", "Form", "Text", "Octet"),
        MediaTypeVariants.suffixes(
            List.of(
                "multipart/form-data",
                "application/x-www-form-urlencoded",
                "text/plain",
                "application/octet-stream")));
  }

  @Test
  @DisplayName("structured-syntax suffixes are word-cased from the subtype")
  void structuredSyntaxSuffixes() {
    assertEquals(List.of("SvgXml"), MediaTypeVariants.suffixes(List.of("image/svg+xml")));
    assertEquals(List.of("VndApiJson"), MediaTypeVariants.suffixes(List.of("application/vnd.api+json")));
  }

  @Test
  @DisplayName("a media range is named by its type with Any, and */* is Any")
  void mediaRangeSuffixes() {
    assertEquals(List.of("ImageAny"), MediaTypeVariants.suffixes(List.of("image/*")));
    assertEquals(List.of("Any"), MediaTypeVariants.suffixes(List.of("*/*")));
  }

  @Test
  @DisplayName("two types with the same subtype take the full type and subtype")
  void sharedSubtypeUsesFullForm() {
    assertEquals(
        List.of("TextXml", "ApplicationXml"),
        MediaTypeVariants.suffixes(List.of("text/xml", "application/xml")));
  }

  @Test
  @DisplayName("the raw operation identifier suffix is the snake-case suffix with a leading underscore")
  void rawSuffix() {
    assertEquals("_jpeg", MediaTypeVariants.rawSuffix("Jpeg"));
    assertEquals("_form_data", MediaTypeVariants.rawSuffix("FormData"));
    assertEquals("_svg_xml", MediaTypeVariants.rawSuffix("SvgXml"));
    assertEquals("_image_any", MediaTypeVariants.rawSuffix("ImageAny"));
  }
}

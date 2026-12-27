package com.github.lucene_gosen.core.dictionary;

import java.util.List;
import java.util.Objects;

/**
 * Immutable POS hierarchy, ordered from broad category to fine category, with
 * the conjugation type and form. UniDic is the primary scheme (up to four
 * levels). Other dictionaries keep their own vocabulary here; IPADIC has a
 * separate, partial table that relates its labels to UniDic.
 *
 * @param levels category names; levels without a value are left out
 * @param conjugationalType conjugation type, "*" if there is none
 * @param conjugationalForm conjugation form, "*" if there is none
 */
public record PartOfSpeech(List<String> levels, String conjugationalType,
    String conjugationalForm) {
  public PartOfSpeech {
    levels = List.copyOf(levels);
    Objects.requireNonNull(conjugationalType, "conjugationalType");
    Objects.requireNonNull(conjugationalForm, "conjugationalForm");
  }

  /** Hierarchy without conjugation. */
  public PartOfSpeech(List<String> levels) { this(levels, "*", "*"); }

  /** Display label used by the token and Lucene APIs. Excludes the conjugation. */
  public String label() { return String.join("-", levels); }
}

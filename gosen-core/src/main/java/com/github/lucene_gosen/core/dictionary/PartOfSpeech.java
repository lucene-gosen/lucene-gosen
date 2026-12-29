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
 * @param englishLabel English name for display, resolved by the module that owns the
 *     dictionary; null if there is none. It only describes the category, so
 *     {@code equals} and {@code hashCode} ignore it.
 */
public record PartOfSpeech(List<String> levels, String conjugationalType,
    String conjugationalForm, String englishLabel) {
  public PartOfSpeech {
    levels = List.copyOf(levels);
    Objects.requireNonNull(conjugationalType, "conjugationalType");
    Objects.requireNonNull(conjugationalForm, "conjugationalForm");
  }

  /** Category without an English label. */
  public PartOfSpeech(List<String> levels, String conjugationalType, String conjugationalForm) {
    this(levels, conjugationalType, conjugationalForm, null);
  }

  /** Hierarchy without conjugation and without an English label. */
  public PartOfSpeech(List<String> levels) { this(levels, "*", "*"); }

  /** Display label used by the token and Lucene APIs. Excludes the conjugation. */
  public String label() { return String.join("-", levels); }

  @Override
  public boolean equals(Object object) {
    return object instanceof PartOfSpeech other && levels.equals(other.levels)
        && conjugationalType.equals(other.conjugationalType)
        && conjugationalForm.equals(other.conjugationalForm);
  }

  @Override
  public int hashCode() { return Objects.hash(levels, conjugationalType, conjugationalForm); }
}

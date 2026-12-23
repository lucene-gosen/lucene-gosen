package com.github.lucene_gosen.core.dictionary;

import java.util.List;

/**
 * Immutable POS hierarchy, ordered from broad category to fine category.
 * Levels retain dictionary vocabulary; cross-dictionary linguistic equivalence
 * and category granularity will be defined with the UniDic adapter.
 */
public record PartOfSpeech(List<String> levels) {
  public PartOfSpeech {
    levels = List.copyOf(levels);
  }

  /** Legacy display label used by existing token and Lucene APIs. */
  public String label() { return String.join("-", levels); }
}

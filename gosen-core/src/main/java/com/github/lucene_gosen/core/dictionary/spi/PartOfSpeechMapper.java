package com.github.lucene_gosen.core.dictionary.spi;

import com.github.lucene_gosen.core.dictionary.PartOfSpeech;

/** Converts a dictionary-specific POS label to a common hierarchical value. */
@FunctionalInterface
public interface PartOfSpeechMapper {
  /** Maps a non-null source label, preserving its information. */
  PartOfSpeech map(String source);
}

package com.github.lucene_gosen.dictionary.ipadic;

import com.github.lucene_gosen.core.dictionary.PartOfSpeech;
import com.github.lucene_gosen.core.dictionary.spi.PartOfSpeechMapper;
import java.util.List;

/** Lossless mapping of IPADIC and NAIST-Chasen hierarchical POS labels. */
public final class IpadicPartOfSpeechMapper implements PartOfSpeechMapper {
  @Override
  public PartOfSpeech map(String source) {
    return new PartOfSpeech(List.of(source.split("-", -1)));
  }
}

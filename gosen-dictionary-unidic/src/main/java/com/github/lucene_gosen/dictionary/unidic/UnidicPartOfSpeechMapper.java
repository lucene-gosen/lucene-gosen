package com.github.lucene_gosen.dictionary.unidic;

import com.github.lucene_gosen.core.dictionary.PartOfSpeech;
import com.github.lucene_gosen.core.dictionary.spi.PartOfSpeechMapper;
import java.util.List;

/** Maps UniDic POS columns to the common hierarchy, which is UniDic's own.
 * Levels without a value ("*") are left out; nothing else is changed.
 */
public final class UnidicPartOfSpeechMapper implements PartOfSpeechMapper {
  /**
   * @param source the first four columns (pos1 to pos4) or six columns (with cType
   *     and cForm) of a UniDic feature row, separated by commas, for example
   *     {@code 動詞,一般,*,*,五段-ラ行,終止形-一般}
   * @throws IllegalArgumentException if the number of columns is different
   */
  @Override
  public PartOfSpeech map(String source) {
    return map(List.of(source.split(",", -1)));
  }

  PartOfSpeech map(List<String> columns) {
    if (columns.size() != 4 && columns.size() != 6)
      throw new IllegalArgumentException("Expected 4 or 6 UniDic POS columns: " + columns);
    var levels = columns.subList(0, 4).stream().filter(level -> !level.equals("*")).toList();
    return columns.size() == 4 ? new PartOfSpeech(levels)
        : new PartOfSpeech(levels, columns.get(4), columns.get(5));
  }
}

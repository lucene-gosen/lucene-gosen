/*
 * Copyright (C) 2002-2007
 * Taku Kudoh <taku-ku@is.aist-nara.ac.jp>
 * Takashi Okamoto <tora@debian.org>
 * Matt Francis <asbel@neosheffield.co.uk>
 *
 * This library is free software; you can redistribute it and/or modify it under
 * the terms of the GNU Lesser General Public License as published by the Free
 * Software Foundation; either version 2.1 of the License, or any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this library; if not, write to the Free Software Foundation, Inc.,
 * 59 Temple Place, Suite 330, Boston, MA 02111-1307 USA
 *
 */

package com.github.lucene_gosen.dictionary.ipadic;

import com.github.lucene_gosen.core.ReadingProcessor;
import com.github.lucene_gosen.core.StringTagger;
import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.dictionary.Tokenizer;
import com.github.lucene_gosen.core.dictionary.Viterbi;
import com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * IPADIC/NAIST-Chasen convenience entry points. Opened dictionaries are cached;
 * each call creates a new stateful analyzer. No factory singleton is exposed.
 * Applications needing explicit dictionary lifetime can use IpadicDictionaryLoader.
 */
public final class SenFactory {
  public static final String unknownPOS = "未知語";
  private static final Map<String, Dictionary> dictionaries = new ConcurrentHashMap<>();
  private SenFactory() {}

  private static Tokenizer getTokenizer(String directory, boolean katakana) {
    String key = directory == null || directory.isBlank() ? "" : directory;
    Dictionary dictionary = dictionaries.computeIfAbsent(key, source -> {
      try {
        return new IpadicDictionaryLoader(source).load();
      } catch (IOException ex) {
        throw new UncheckedIOException(ex);
      }
    });
    return new JapaneseTokenizer(dictionary, unknownPOS, katakana);
  }

  /** Creates an independent text/Reader tokenizer. */
  public static TextTokenizer getTextTokenizer(String directory, boolean katakana) {
    return new TextTokenizer(getTokenizer(directory, katakana));
  }

  /** @deprecated Use getTextTokenizer. */
  @Deprecated
  public static StringTagger getStringTagger(String directory, boolean katakana) {
    return new StringTagger(getTokenizer(directory, katakana));
  }

  /** Creates an independent Viterbi engine. */
  public static Viterbi getViterbi(String directory, boolean katakana) {
    return new Viterbi(getTokenizer(directory, katakana));
  }

  /** Creates an independent reading processor. */
  public static ReadingProcessor getReadingProcessor(String directory, boolean katakana) {
    return new ReadingProcessor(getTokenizer(directory, katakana));
  }
}

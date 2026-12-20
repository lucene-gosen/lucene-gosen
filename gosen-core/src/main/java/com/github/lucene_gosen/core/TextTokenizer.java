/*
 * Copyright (C) 2002-2007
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

package com.github.lucene_gosen.core;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import com.github.lucene_gosen.core.dictionary.Sentence;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.dictionary.Tokenizer;
import com.github.lucene_gosen.core.dictionary.Viterbi;
import com.github.lucene_gosen.core.filter.StreamFilter;

/**
 * Core tokenization API for text and Reader input, independent of Lucene.
 * Results and their Morpheme data are immutable. Instances and their cursors
 * are stateful and must not be used concurrently. In-memory overloads wrap
 * IOException from a custom Tokenizer in UncheckedIOException; Reader cursors
 * propagate checked IOException from their Reader or legacy analyze overrides.
 */
public class TextTokenizer {
  private final Viterbi viterbi;
  private final List<StreamFilter> filters = new ArrayList<>();

  public TextTokenizer(Tokenizer tokenizer) {
    viterbi = new Viterbi(tokenizer);
  }

  public void addFilter(StreamFilter filter) { filters.add(filter); }
  public void removeFilters() { filters.clear(); }

  /** Returns an owned, unmodifiable snapshot of the best token sequence. */
  public List<Token> tokenize(CharSequence text) {
    return List.copyOf(tokenize(text, new ArrayList<>()));
  }

  /**
   * Reuses the supplied mutable list. A post-processing filter may return a
   * different list (including an unmodifiable list), so callers must use the
   * returned value. A null filter result is treated as an empty list.
   */
  public List<Token> tokenize(CharSequence text, List<Token> reuse) {
    return tokenize(text.toString().toCharArray(), reuse);
  }

  /** Same list-ownership contract as tokenize(CharSequence, List). */
  public List<Token> tokenize(char[] text, List<Token> reuse) {
    try {
      return tokenizeChecked(text, reuse);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  final List<Token> tokenizeChecked(char[] text, List<Token> reuse) throws IOException {
    Sentence sentence = new Sentence(text);
    for (StreamFilter filter : filters) filter.preProcess(sentence);
    List<Token> tokens = viterbi.getBestTokens(sentence, reuse);
    for (int i = filters.size() - 1; i >= 0; i--) {
      tokens = filters.get(i).postProcess(tokens);
      if (tokens == null) tokens = List.of();
    }
    return tokens;
  }

  // Compatibility hook for legacy analyze overrides that can throw IOException.
  List<Token> tokenizeForCursor(CharSequence text, List<Token> reuse) throws IOException {
    return tokenize(text, reuse);
  }

  /**
   * Opens a cursor with the standard 4096-character buffering and sentence
   * boundaries. The caller owns the Reader; the cursor never closes it.
   */
  public TokenCursor tokenize(Reader reader) {
    return new TokenCursor(this, reader);
  }
}

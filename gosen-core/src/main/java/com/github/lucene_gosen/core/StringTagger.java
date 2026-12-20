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
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.dictionary.Tokenizer;

/**
 * Compatibility facade for string analysis.
 * @deprecated use TextTokenizer and tokenize instead.
 */
@Deprecated
public class StringTagger extends TextTokenizer {
  public StringTagger(Tokenizer tokenizer) { super(tokenizer); }

  public List<Token> analyze(String surface, List<Token> reuse) throws IOException {
    return super.tokenizeChecked(surface.toCharArray(), reuse);
  }

  public List<Token> analyze(char[] surface, List<Token> reuse) throws IOException {
    return super.tokenizeChecked(surface, reuse);
  }

  /** Keep legacy analyze overrides as the facade's extension point. */
  @Override
  public List<Token> tokenize(CharSequence surface, List<Token> reuse) {
    try {
      return analyze(surface.toString(), reuse);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public List<Token> tokenize(char[] surface, List<Token> reuse) {
    try {
      return analyze(surface, reuse);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  List<Token> tokenizeForCursor(CharSequence surface, List<Token> reuse) throws IOException {
    return analyze(surface.toString(), reuse);
  }

  /** @deprecated use tokenize(CharSequence) for an owned snapshot. */
  @Deprecated
  public List<Token> analyze(String surface) throws IOException {
    return analyze(surface, new ArrayList<>());
  }

  /** @deprecated use tokenize(char[], List) instead. */
  @Deprecated
  public List<Token> analyze(char[] surface) throws IOException {
    return analyze(surface, new ArrayList<>());
  }
}

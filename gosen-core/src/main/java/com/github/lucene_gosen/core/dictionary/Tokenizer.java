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

package com.github.lucene_gosen.core.dictionary;

import java.io.IOException;
import java.util.Objects;

/**
 * A String Tokenizer
 * 
 * <p> The Tokenizer uses a {@link Dictionary} to assist the decomposition of
 * strings into potential morphemes
 */
public abstract class Tokenizer {
  
  /**
   * The {@link Dictionary}  used to find possible morphemes
   */
  protected final Dictionary dictionary;
  
  protected final Candidate unknownCandidate;
  protected final Candidate bosCandidate;
  protected final Candidate eosCandidate;

  /**
   * The part-of-speech code to use for unknown tokens
   */
  protected final String unknownPartOfSpeechDescription;

  /**
   * The flag value that enables Gosen to determine whether concatenating consecutive Unknown Katakana tokens or not
   */
  protected final boolean tokenizeUnknownKatakana;

  /**
   * @return Returns the flag value
   */
  public boolean isTokenizeUnknownKatakan() {
    return tokenizeUnknownKatakana;
  }

  /**
   * @return Returns the dictionary used to find possible morphemes
   */
  public Dictionary getDictionary() {
    return dictionary;
  }
  
  /** Immutable BOS metadata, also used for the extra three-node context. */
  public Candidate getBOSCandidate() { return bosCandidate; }

  public Candidate getEOSCandidate() { return eosCandidate; }

  public Candidate getUnknownCandidate(char[] surface, int start, int length, int span) {
    return unknownCandidate.at(start, length, span);
  }

  /**
   * Returns candidates in priority order. Implementations must preserve this
   * order because equal-cost path selection depends on it.
   */
  public abstract java.util.List<Candidate> lookup(SentenceIterator iterator, char[] surface)
      throws IOException;

  /**
   * Constructs a new {@link Tokenizer} that uses the specified
   * {@link Dictionary} to find possible morphemes within a given string
   * 
   * @param dictionary The {@link Dictionary} to search within
   * @param unknownPartOfSpeechDescription The part-of-speech code to use for
   *        unknown tokens. They have no English label.
   * @param tokenizeUnknownKatakana Grouping unknown tokens as one token
   */
  public Tokenizer(Dictionary dictionary, String unknownPartOfSpeechDescription, boolean tokenizeUnknownKatakana) {
    this(dictionary, unknownPartOfSpeechDescription, null, tokenizeUnknownKatakana);
  }

  /**
   * Constructs a new {@link Tokenizer} whose unknown tokens also have an English label
   *
   * @param dictionary The {@link Dictionary} to search within
   * @param unknownPartOfSpeech The part of speech to use for unknown tokens, not null. Only
   *        {@link PartOfSpeech#label()} and {@link PartOfSpeech#englishLabel()} are used;
   *        the conjugation of unknown tokens is null, as in the other constructor.
   * @param tokenizeUnknownKatakana Grouping unknown tokens as one token
   */
  public Tokenizer(Dictionary dictionary, PartOfSpeech unknownPartOfSpeech, boolean tokenizeUnknownKatakana) {
    this(dictionary, Objects.requireNonNull(unknownPartOfSpeech, "unknownPartOfSpeech").label(),
        unknownPartOfSpeech.englishLabel(), tokenizeUnknownKatakana);
  }

  private Tokenizer(Dictionary dictionary, String unknownPartOfSpeechDescription, String unknownEnglishLabel,
      boolean tokenizeUnknownKatakana) {
    this.dictionary = dictionary;
    this.unknownPartOfSpeechDescription = unknownPartOfSpeechDescription;
    
    this.bosCandidate = dictionary.getBOSToken().at(0, 0, 0);
    this.eosCandidate = dictionary.getEOSToken().at(0, 0, 0);
    Morpheme unknownMorpheme = new Morpheme(unknownPartOfSpeechDescription,
        null, null, "*", new String[0], new String[0], null)
        .withPartOfSpeechEnglishLabel(unknownEnglishLabel);
    this.unknownCandidate = dictionary.getUnknownToken()
        .withDictionaryCost((short) 30000).withMorpheme(unknownMorpheme);

    this.tokenizeUnknownKatakana = tokenizeUnknownKatakana;
  }
}

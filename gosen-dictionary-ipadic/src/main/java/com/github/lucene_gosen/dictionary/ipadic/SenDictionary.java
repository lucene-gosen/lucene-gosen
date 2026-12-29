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

import com.github.lucene_gosen.core.dictionary.Candidate;
import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.dictionary.Morpheme;
import com.github.lucene_gosen.core.dictionary.PartOfSpeech;

import com.github.lucene_gosen.dictionary.ipadic.compiler.SenToken;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

import com.github.lucene_gosen.core.trie.CharIterator;
import com.github.lucene_gosen.core.trie.TrieSearcher;

/**
 * Stateless, thread-safe access to a compiled Sen dictionary.
 * Input buffers and arrays are not modified. Buffer storage is shared and must
 * not be modified by callers while the dictionary is in use.
 */
public class SenDictionary extends Dictionary {

  /** Mapped buffer of the token file (token.sen) */
  private final ByteBuffer tokenBuffer;

  /** Mapped buffer of the part-of-speech information file (partOfSpeech.sen) */
  private final ByteBuffer partOfSpeechInfoBuffer;

  /** Mapped buffer of the Trie data (trie.sen) */
  private final IntBuffer trieBuffer;

  /** Mapped buffer of the connection cost matrix file (connectionCost.sen) */
  private final ShortBuffer connectionCostBuffer;

  /** Size of the first extent of the connection cost matrix */
  private final int connectionSize1;

  /** Size of the second extent of the connection cost matrix */
  private final int connectionSize2;

  /** Size of the third extent of the connection cost matrix */
  private final int connectionSize3;

  private final Candidate bosToken;
  private final Candidate eosToken;
  private final Candidate unknownToken;

  private final String[] posIndex;
  /** English labels by the same index as posIndex; null elements have no label. */
  private final String[] posEnglishLabels;
  private final String[] conjTypeIndex;
  private final String[] conjFormIndex;

  /** Immutable BOS connection metadata; no linguistic data is decoded. */
  public Candidate getBOSToken() { return bosToken; }
  /** Immutable EOS connection metadata; no linguistic data is decoded. */
  public Candidate getEOSToken() { return eosToken; }
  /** Immutable unknown-word connection metadata. */
  public Candidate getUnknownToken() { return unknownToken; }

  private Candidate readEntry(ByteBuffer buffer, boolean decode) {
    SenToken token = new SenToken();
    token.read(buffer);
    return new Candidate(decode ? readMorpheme(token.partOfSpeechIndex) : null,
        token.rcAttr2, token.rcAttr1, token.lcAttr, token.cost,
        0, token.length, token.length);
  }

  /** Decodes an entry with a cursor owned by this call. */
  Morpheme readMorpheme(int partOfSpeechIndex) {
    ByteBuffer buffer = partOfSpeechInfoBuffer.duplicate().order(partOfSpeechInfoBuffer.order());
    buffer.position(partOfSpeechIndex);
    char[] temp = new char[512];
    int pos = DictionaryUtil.readVInt(buffer);
    String partOfSpeech = posIndex[pos];
    String conjugationalType = conjTypeIndex[DictionaryUtil.readVInt(buffer)];
    String conjugationalForm = conjFormIndex[DictionaryUtil.readVInt(buffer)];
    int length = DictionaryUtil.readVInt(buffer);
    String basicForm = "*";
    if (length != 0) {
      if (length > temp.length) temp = new char[length];
      DictionaryUtil.readString(buffer, temp, 0, length);
      basicForm = new String(temp, 0, length);
    }
    int readingData = DictionaryUtil.readVInt(buffer);
    int numReadings = readingData >>> 1;
    List<String> readings = new ArrayList<>(numReadings);
    List<String> pronunciations = new ArrayList<>(numReadings);
    for (int i = 0; i < numReadings; i++) {
      length = DictionaryUtil.readVInt(buffer);
      int readingLength = length >>> 1;
      if (readingLength > temp.length) temp = new char[readingLength];
      if ((readingData & 1) == 0) {
        DictionaryUtil.readKatakana(buffer, temp, 0, readingLength);
      } else {
        DictionaryUtil.readString(buffer, temp, 0, readingLength);
      }
      String reading = new String(temp, 0, readingLength);
      readings.add(reading);
      if ((length & 1) != 0) {
        int pronunciationLength = DictionaryUtil.readVInt(buffer);
        if (pronunciationLength > temp.length) temp = new char[pronunciationLength];
        if ((readingData & 1) == 0) {
          DictionaryUtil.readKatakana(buffer, temp, 0, pronunciationLength);
        } else {
          DictionaryUtil.readString(buffer, temp, 0, pronunciationLength);
        }
        pronunciations.add(new String(temp, 0, pronunciationLength));
      } else {
        pronunciations.add(reading);
      }
    }
    return new Morpheme(partOfSpeech, conjugationalType, conjugationalForm,
        basicForm, readings, pronunciations, null, "", "", "", "", "", posEnglishLabels[pos]);
  }

  /** Connection matrix cost plus the right candidate's dictionary cost. */
  public int getCost(Candidate previous, Candidate left, Candidate right) {
    final int position = connectionSize3 * (connectionSize2 * previous.rcAttr2()
        + left.rcAttr1()) + right.lcAttr();
    return connectionCostBuffer.get(position) + right.dictionaryCost();
  }

  /**
   * Fully decoded, immutable matches in trie order. Advances the iterator by
   * the longest match. No storage pointers or sentinel entries escape.
   */
  public List<Candidate> commonPrefixSearch(CharIterator iterator) {
    int[] trieSearchResults = new int[256];
    ByteBuffer buffer = tokenBuffer.duplicate().order(tokenBuffer.order());
    int n = TrieSearcher.commonPrefixSearch(trieBuffer, iterator, trieSearchResults);
    int total = 0;
    for (int i = 0; i < n; i++) total += trieSearchResults[i] & 0xff;
    List<Candidate> results = new ArrayList<>(total);
    for (int i = 0; i < n; i++) {
      int k = trieSearchResults[i] & 0xff;
      int p = trieSearchResults[i] >> 8;
      buffer.position((int) ((p + 3) * SenToken.SIZE));
      for (int j = 0; j < k; j++) results.add(readEntry(buffer, true));
    }
    return List.copyOf(results);
  }

  /**
   * Creates a thread-safe dictionary from each buffer's current position to its
   * limit. All dictionary offsets are relative to these positions. Input buffer
   * positions, limits, byte orders, contents and index arrays are not modified.
   * Arrays are copied; buffer storage is shared and must remain unchanged.
   */
  public SenDictionary(ShortBuffer connectionCostBuffer, ByteBuffer partOfSpeechInfoBuffer, ByteBuffer tokenBuffer, IntBuffer trieBuffer, String[] posIndex,
      String[] conjTypeIndex, String[] conjFormIndex) {
    // Map connection cost file
    ShortBuffer buffer = connectionCostBuffer.slice().asReadOnlyBuffer();

    connectionSize1 = buffer.get();
    connectionSize2 = buffer.get();
    connectionSize3 = buffer.get();

    int expectedSize = 3 + (connectionSize1 * connectionSize2 * connectionSize3);
    if (expectedSize != buffer.limit()) {
      throw new RuntimeException("Expected connection cost file to be " + (2 * expectedSize) + " bytes, but was " + (2 * buffer.limit()));
    }

    this.connectionCostBuffer = buffer.slice();

    // Map position information file.
    this.partOfSpeechInfoBuffer = partOfSpeechInfoBuffer.slice().asReadOnlyBuffer().order(partOfSpeechInfoBuffer.order());

    // Map token file
    this.tokenBuffer = tokenBuffer.slice().asReadOnlyBuffer().order(tokenBuffer.order());
    ByteBuffer tokens = this.tokenBuffer.duplicate().order(this.tokenBuffer.order());
    this.bosToken = readEntry(tokens, false);
    this.eosToken = readEntry(tokens, false);
    this.unknownToken = readEntry(tokens, false);

    // Map double array trie dictionary
    this.trieBuffer = trieBuffer.slice().asReadOnlyBuffer();

    // indexes (unique POS values, etc)
    IpadicPartOfSpeechMapper mapper = new IpadicPartOfSpeechMapper();
    this.posIndex = new String[posIndex.length];
    this.posEnglishLabels = new String[posIndex.length];
    for (int i = 0; i < posIndex.length; i++) {
      PartOfSpeech pos = mapper.map(posIndex[i]);
      this.posIndex[i] = pos.label();
      this.posEnglishLabels[i] = pos.englishLabel();
    }
    this.conjTypeIndex = conjTypeIndex.clone();
    this.conjFormIndex = conjFormIndex.clone();

  }
}

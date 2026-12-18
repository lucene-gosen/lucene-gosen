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
public class Dictionary {
  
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
  
  /** A CToken representing a beginning-of-string */
  private final CToken bosToken;
  
  /** A CToken representing an end-of-string */
  private final CToken eosToken;
  
  /** A CToken representing an unknown morpheme */
  private final CToken unknownToken;
  
  private final String[] posIndex;
  private final String[] conjTypeIndex;
  private final String[] conjFormIndex;

  /**
   * Gets a unique beginning-of-string {@link CToken <code>CToken</code>}. The {@link CToken <code>CToken</code>} returned by this method is
   * freshly cloned and not an alias of any other {@link CToken <code>CToken</code>}
   *
   * @return A beginning-of-string CToken
   */
  public CToken getBOSToken() {
    return bosToken.clone();
  }
  
  /**
   * Gets a unique end-of-string {@link CToken <code>CToken</code>}. The {@link CToken <code>CToken</code>} returned by this method is
   * freshly cloned and not an alias of any other {@link CToken <code>CToken</code>}
   *
   * @return An end-of-string CToken
   */
  public CToken getEOSToken() {
    return eosToken.clone();
  }
  
  /**
   * Gets a unique unknown-morpheme {@link CToken <code>CToken</code>}. The {@link CToken <code>CToken</code>} returned by this method is
   * freshly cloned and not an alias of any other {@link CToken <code>CToken</code>}
   *
   * @return A unknown-morpheme CToken
   */
  public CToken getUnknownToken() {
    return unknownToken.clone();
  }
  
  /** Decodes an entry with a cursor owned by this call. */
  Morpheme readMorpheme(int partOfSpeechIndex) {
    ByteBuffer buffer = partOfSpeechInfoBuffer.duplicate().order(partOfSpeechInfoBuffer.order());
    buffer.position(partOfSpeechIndex);
    char[] temp = new char[512];
    String partOfSpeech = posIndex[DictionaryUtil.readVInt(buffer)];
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
        basicForm, readings, pronunciations, null);
  }

  /**
   * Retrieves the cost between three Nodes from the connection cost matrix
   * 
   * @param lNode2 The first Node
   * @param lNode The second Node
   * @param rNode The third Node
   * @return The connection cost
   */
  public int getCost(Node lNode2, Node lNode, Node rNode) {
    final int position = connectionSize3 * (connectionSize2 * lNode2.rcAttr2 + lNode.rcAttr1) + rNode.lcAttr;
    return connectionCostBuffer.get(position) + rNode.dictionaryCost;
  }
  
  /**
   * Searches for possible morphemes starting at the current position of a
   * CharIterator. The iterator is advanced by the length of the longest
   * matching morpheme 
   *
   * @param iterator The iterator to search from 
   * @return Call-owned tokens, followed by a token with terminator set to true
   */
  public CToken[] commonPrefixSearch(CharIterator iterator) {
    int size = 0;
    int[] trieSearchResults = new int[256];
    ByteBuffer buffer = tokenBuffer.duplicate().order(tokenBuffer.order());
    
    int n = TrieSearcher.commonPrefixSearch(trieBuffer, iterator, trieSearchResults);
    int total = 0;
    for (int i = 0; i < n; i++) total += trieSearchResults[i] & 0xff;
    CToken[] results = new CToken[total + 1];

    for (int i = 0; i < n; i++) {
      int k = trieSearchResults[i] & 0xff;
      int p = trieSearchResults[i] >> 8;
    
      buffer.position((int) ((p + 3) * CToken.SIZE));
    
      for (int j = 0; j < k; j++) {
        CToken token = new CToken();
        token.read(buffer);
        results[size++] = token;
      }
    }
    
    // Null terminate
    results[size] = new CToken();
    results[size].terminator = true;
    
    return results;
  }
  
  /**
   * Creates a thread-safe dictionary from each buffer's current position to its
   * limit. All dictionary offsets are relative to these positions. Input buffer
   * positions, limits, byte orders, contents and index arrays are not modified.
   * Arrays are copied; buffer storage is shared and must remain unchanged.
   */
  public Dictionary(ShortBuffer connectionCostBuffer, ByteBuffer partOfSpeechInfoBuffer, ByteBuffer tokenBuffer, IntBuffer trieBuffer, String[] posIndex,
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
    this.bosToken = new CToken();
    this.bosToken.read(tokens);
    this.eosToken = new CToken();
    this.eosToken.read(tokens);
    this.unknownToken = new CToken();
    this.unknownToken.read(tokens);
    
    // Map double array trie dictionary
    this.trieBuffer = trieBuffer.slice().asReadOnlyBuffer();
    
    // indexes (unique POS values, etc)
    this.posIndex = posIndex.clone();
    this.conjTypeIndex = conjTypeIndex.clone();
    this.conjFormIndex = conjFormIndex.clone();
    
  }
}

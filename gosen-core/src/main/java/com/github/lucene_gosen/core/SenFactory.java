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

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.github.lucene_gosen.core.util.IOUtils;

import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.dictionary.Tokenizer;
import com.github.lucene_gosen.core.dictionary.Viterbi;
import com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer;

/**
 * A factory to manage creation of {@link Viterbi}, {@link TextTokenizer}, {@link StringTagger}, and
 * {@link ReadingProcessor} objects<br><br>
 * 
 * <b>Thread Safety:</b> This class and all its public methods are thread safe.
 * The objects constructed by the factory are <b>NOT</b> thread safe and should
 * not be accessed simultaneously by multiple threads
 */
public class SenFactory {
  
  private static final Map<String,SenFactory> map = new ConcurrentHashMap<String,SenFactory>();
  private static final String EMPTY_DICTIONARYDIR_KEY = "NO_DICTIONARY_INSTANCE";

  public static final String unknownPOS = "未知語";

  private final String[] posIndex, conjTypeIndex, conjFormIndex;
  private final ByteBuffer costs, pos, tokens, trie;

  /**
   * Get the singleton factory instance
   *
   * @param dictionaryDir a directory of dictionaries
   * @return the factory instance
     */
  public synchronized static SenFactory getInstance(String dictionaryDir) {
    
    String key = (dictionaryDir == null || dictionaryDir.trim().length() == 0) ? EMPTY_DICTIONARYDIR_KEY : dictionaryDir; 
    SenFactory instance = map.get(key);
    if (instance == null) {
      try {
        instance = new SenFactory(dictionaryDir);
        map.put(key, instance);
      } catch (IOException ex) {
        throw new RuntimeException(ex);
      }
    }
    
    return instance;
  }

  /**
   * Constructor for Sen, which is an Japanese Morphological Analyzer
   *
   * @param dictionaryDir
   * @throws IOException
   */
  private SenFactory(String dictionaryDir) throws IOException {
    InputStream in = null;
    DataInputStream din = null;

    // read main data files
    try {
      in = getInputStream("header.sen", dictionaryDir);
      din = new DataInputStream(in);
      costs = loadBuffer("connectionCost.sen", din.readInt(), dictionaryDir).asReadOnlyBuffer();
      pos = loadBuffer("partOfSpeech.sen", din.readInt(), dictionaryDir).asReadOnlyBuffer();
      tokens = loadBuffer("token.sen", din.readInt(), dictionaryDir).asReadOnlyBuffer();
      trie = loadBuffer("trie.sen", din.readInt(), dictionaryDir).asReadOnlyBuffer();
    } finally {
      IOUtils.closeWhileHandlingException(din, in);
    }

    // read index files
    try {
      in = getInputStream("posIndex.sen", dictionaryDir);
      din = new DataInputStream(in);
      posIndex = new String[din.readChar()];
      for (int i = 0; i < posIndex.length; i++) {
        posIndex[i] = din.readUTF();
      }
    
      conjTypeIndex = new String[din.readChar()];
      for (int i = 0; i < conjTypeIndex.length; i++) {
        conjTypeIndex[i] = din.readUTF();
      }
    
      conjFormIndex = new String[din.readChar()];
      for (int i = 0; i < conjFormIndex.length; i++) {
        conjFormIndex[i] = din.readUTF();
      }
    } finally {
      IOUtils.closeWhileHandlingException(din, in);
    }
  }

  /**
   * @param name
   * @param dictionaryDir
   * @return
   * @throws IOException
   */
  private static InputStream getInputStream(String name, String dictionaryDir) throws IOException{
    InputStream in = null;
    if(dictionaryDir == null || dictionaryDir.trim().length() == 0){
      in = SenFactory.class.getResourceAsStream(name);
    }else{
      in = new FileInputStream(new File(dictionaryDir, name));
    }
    if(in == null){
      throw new RuntimeException("Not found resource["+name+"]. dictionaryDir=["+dictionaryDir+"]");
    }
    return in;
  }

  /**
   * Load specified dictionary data into ByteBuffer
   *
   * @param resource
   * @param size
   * @param dictionaryDir
   * @return
   * @throws IOException
   */
  private static ByteBuffer loadBuffer(String resource, int size, String dictionaryDir) throws IOException {
    InputStream in = null;
    try {
      in = getInputStream(resource, dictionaryDir);
    ByteBuffer buffer = ByteBuffer.allocateDirect(size);
    buffer.limit(size);
    
    byte[] buf = new byte[1024];
    
    while (true) {
      int numBytes = in.read(buf);
      if (numBytes == -1) break;
      
      buffer.put(buf, 0, numBytes);
    }
    
    buffer.rewind();
    
    return buffer;
    } finally {
      IOUtils.closeWhileHandlingException(in);
    }
  }
  
  /**
   * Builds a Tokenizer for the given dictionary configuration
   *
   * @param dictionaryDir The dictionary configuration filename
   * @param tokenizeUnknownKatakana
   * @return The constructed Tokenizer
   */
  private static Tokenizer getTokenizer(String dictionaryDir, boolean tokenizeUnknownKatakana) {
    SenFactory localInstance = SenFactory.getInstance(dictionaryDir);
    
    return new JapaneseTokenizer(
            new Dictionary(
                    localInstance.costs.asShortBuffer(),
                    localInstance.pos.duplicate(),
                    localInstance.tokens.duplicate(),
                    localInstance.trie.asIntBuffer(),
                    localInstance.posIndex,
                    localInstance.conjTypeIndex,
                    localInstance.conjFormIndex
            ),
            unknownPOS,
            tokenizeUnknownKatakana);
  }
  
  /**
   * Creates a Viterbi from the given configuration
   *
   * @param dictionaryDir a directory of dictionary
   * @param tokenizeUnknownKatakana
   * @return A Viterbi
   */
  static Viterbi getViterbi(String dictionaryDir, boolean tokenizeUnknownKatakana) {
    // for test only
    return new Viterbi(getTokenizer(dictionaryDir, tokenizeUnknownKatakana));
  }
  
  /**
   * Creates a StringTagger from the given configuration
   *
   * @param dictionaryDir a directory of dictionary
   * @param tokenizeUnknownKatakana
   * @return A StringTagger
   * @deprecated use getTextTokenizer instead.
   */
  @Deprecated
  public static StringTagger getStringTagger(String dictionaryDir, boolean tokenizeUnknownKatakana) {
    return new StringTagger(getTokenizer(dictionaryDir, tokenizeUnknownKatakana));
  }
  
  /**
   * Creates the core text/Reader tokenizer with the existing dictionary loader.
   * @param dictionaryDir dictionary directory; null or empty loads the default
   *     dictionary from the classpath
   * @param tokenizeUnknownKatakana whether to group unknown katakana characters into one token
   * @return a new stateful TextTokenizer
   */
  public static TextTokenizer getTextTokenizer(String dictionaryDir, boolean tokenizeUnknownKatakana) {
    return new TextTokenizer(getTokenizer(dictionaryDir, tokenizeUnknownKatakana));
  }

  /**
   * Creates a ReadingProcessor from the given configuration
   *
   * @param dictionaryDir
   * @param tokenizeUnknownKatakana
   * @return The reading processor
   */
  static ReadingProcessor getReadingProcessor(String dictionaryDir, boolean tokenizeUnknownKatakana) {
    //for test only
    return new ReadingProcessor(getTokenizer(dictionaryDir, tokenizeUnknownKatakana));
  }

}

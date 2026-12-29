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

import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.dictionary.spi.DictionaryLoader;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Objects;

/** Sen binary loader for IPADIC and compatible NAIST-Chasen dictionaries. */
public final class IpadicDictionaryLoader implements DictionaryLoader {
  private static final String RESOURCES = "com/github/lucene_gosen/dictionary/ipadic/";
  private final String dictionaryDir;
  /** Finds the dictionary resources if there is no dictionaryDir. */
  private final ClassLoader classLoader;

  /** Null or blank selects dictionary resources in this adapter's package, read through
   * the class loader of this class.
   */
  public IpadicDictionaryLoader(String dictionaryDir) {
    this(dictionaryDir, IpadicDictionaryLoader.class.getClassLoader());
  }

  private IpadicDictionaryLoader(String dictionaryDir, ClassLoader classLoader) {
    this.dictionaryDir = dictionaryDir;
    this.classLoader = classLoader;
  }

  /** Read the compiled dictionary from the class path of this class.
   * @return a loader for the dictionary resources
   */
  public static IpadicDictionaryLoader fromClasspath() {
    return new IpadicDictionaryLoader(null);
  }
  /** Read the compiled dictionary visible to a class loader. The resources are the
   * {@code .sen} files under {@code com/github/lucene_gosen/dictionary/ipadic/}.
   * @param loader class loader that finds the compiled dictionary
   * @return a loader for the dictionary resources
   */
  public static IpadicDictionaryLoader fromClasspath(ClassLoader loader) {
    return new IpadicDictionaryLoader(null, Objects.requireNonNull(loader));
  }

  @Override
  public Dictionary load() throws IOException {
    final ByteBuffer costs, pos, tokens, trie;
    try (DataInputStream header = new DataInputStream(open("header.sen"))) {
      costs = loadBuffer("connectionCost.sen", header.readInt());
      pos = loadBuffer("partOfSpeech.sen", header.readInt());
      tokens = loadBuffer("token.sen", header.readInt());
      trie = loadBuffer("trie.sen", header.readInt());
    }
    try (DataInputStream index = new DataInputStream(open("posIndex.sen"))) {
      String[] posIndex = readIndex(index);
      String[] conjTypeIndex = readIndex(index);
      String[] conjFormIndex = readIndex(index);
      return new SenDictionary(costs.asShortBuffer(), pos, tokens,
          trie.asIntBuffer(), posIndex, conjTypeIndex, conjFormIndex);
    }
  }

  private static String[] readIndex(DataInputStream input) throws IOException {
    String[] values = new String[input.readChar()];
    for (int i = 0; i < values.length; i++) values[i] = input.readUTF();
    return values;
  }

  private InputStream open(String name) throws IOException {
    if (dictionaryDir != null && !dictionaryDir.isBlank()) {
      return new FileInputStream(new File(dictionaryDir, name));
    }
    InputStream input = classLoader.getResourceAsStream(RESOURCES + name);
    if (input == null) throw new FileNotFoundException("Not found dictionary resource: " + RESOURCES + name);
    return input;
  }

  private ByteBuffer loadBuffer(String name, int size) throws IOException {
    if (size < 0) throw new IOException("Negative dictionary size for " + name + ": " + size);
    ByteBuffer buffer = ByteBuffer.allocateDirect(size);
    try (DataInputStream input = new DataInputStream(open(name))) {
      byte[] chunk = new byte[Math.min(8192, size)];
      while (buffer.hasRemaining()) {
        int count = Math.min(chunk.length, buffer.remaining());
        input.readFully(chunk, 0, count);
        buffer.put(chunk, 0, count);
      }
      if (input.read() != -1) throw new IOException("Dictionary exceeds header size: " + name);
    }
    buffer.flip();
    return buffer.asReadOnlyBuffer();
  }
}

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

package com.github.lucene_gosen.dictionary.ipadic.compiler;

import java.io.DataOutput;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Mutable 14-byte Sen storage entry used only by the compiler and loader.
 * This is a binary codec, not a runtime morpheme or analysis result.
 */
final public class SenToken implements Cloneable {
  
  /** The length in bytes of a stored SenToken */
  final public static long SIZE = 14;
  
  /** Used in Viterbi path cost calculation */
  public short rcAttr2 = 0;
  
  /** Used in Viterbi path cost calculation */
  public short rcAttr1 = 0;
  
  /** Used in Viterbi path cost calculation */
  public short lcAttr = 0;
  
  /** The length of the morpheme this SenToken wraps */
  public short length = 0;
  
  /** The cost of this SenToken */
  public short cost = 0;
  
  /**
   * The file index in the part-of-speech information file of the morpheme 
   * data this SenToken wraps
   */
  public int partOfSpeechIndex = 0;
  

  /**
   * Read a SenToken from a ByteBuffer
   *
   * @param buffer The ByteBuffer to read from
   */
  public void read(ByteBuffer buffer) {  
    rcAttr2 = buffer.getShort();
    rcAttr1 = buffer.getShort();
    lcAttr = buffer.getShort();
    length = buffer.getShort();
    cost = buffer.getShort();
    partOfSpeechIndex = buffer.getInt();
  }
  
  /**
   * Write a SenToken to a DataOutput
   *
   * @param output The DataOutput to write to
   * @param token The SenToken to write
   * @throws IOException
   */
  public static void write(DataOutput output, SenToken token) throws IOException {
    output.writeShort(token.rcAttr2);
    output.writeShort(token.rcAttr1);
    output.writeShort(token.lcAttr);
    output.writeShort(token.length);
    output.writeShort(token.cost);
    output.writeInt(token.partOfSpeechIndex);
  }
  
  @Override
  public SenToken clone() {
    // Class contains only shorts and ints - a shallow copy is sufficient
    try {
      return (SenToken) super.clone();
    } catch (CloneNotSupportedException e) {
      throw new RuntimeException(e); // Can't happen
    }
  }
}

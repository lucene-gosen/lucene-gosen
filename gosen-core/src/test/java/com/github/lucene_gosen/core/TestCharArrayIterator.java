/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.github.lucene_gosen.core;

import java.text.CharacterIterator;

import static org.junit.Assert.*;
import org.junit.Test;

public class TestCharArrayIterator {
  @Test
  public void testBasicUsage() {
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText("testing".toCharArray(), 0, "testing".length());
    assertEquals(0, ci.getBeginIndex());
    assertEquals(7, ci.getEndIndex());
    assertEquals(0, ci.getIndex());
    assertEquals('t', ci.current());
    assertEquals('e', ci.next());
    assertEquals('g', ci.last());
    assertEquals('n', ci.previous());
    assertEquals('t', ci.first());
    assertEquals(CharacterIterator.DONE, ci.previous());
  }

  @Test
  public void testFirst() {
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText("testing".toCharArray(), 0, "testing".length());
    ci.next();
    // Sets the position to getBeginIndex() and returns the character at that position. 
    assertEquals('t', ci.first());
    assertEquals(ci.getBeginIndex(), ci.getIndex());
    // or DONE if the text is empty
    ci.setText(new char[] {}, 0, 0);
    assertEquals(CharacterIterator.DONE, ci.first());
  }

  @Test
  public void testLast() {
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText("testing".toCharArray(), 0, "testing".length());
    // Sets the position to getEndIndex()-1 (getEndIndex() if the text is empty) 
    // and returns the character at that position. 
    assertEquals('g', ci.last());
    assertEquals(ci.getIndex(), ci.getEndIndex() - 1);
    // or DONE if the text is empty
    ci.setText(new char[] {}, 0, 0);
    assertEquals(CharacterIterator.DONE, ci.last());
    assertEquals(ci.getEndIndex(), ci.getIndex());
  }

  @Test
  public void testCurrent() {
    CharArrayIterator ci = new CharArrayIterator();
    // Gets the character at the current position (as returned by getIndex()). 
    ci.setText("testing".toCharArray(), 0, "testing".length());
    assertEquals('t', ci.current());
    ci.last();
    ci.next();
    // or DONE if the current position is off the end of the text.
    assertEquals(CharacterIterator.DONE, ci.current());
  }

  @Test
  public void testNext() {
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText("te".toCharArray(), 0, 2);
    // Increments the iterator's index by one and returns the character at the new index.
    assertEquals('e', ci.next());
    assertEquals(1, ci.getIndex());
    // or DONE if the new position is off the end of the text range.
    assertEquals(CharacterIterator.DONE, ci.next());
    assertEquals(ci.getEndIndex(), ci.getIndex());
  }

  @Test
  public void testSetIndex() {
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText("test".toCharArray(), 0, "test".length());
    assertThrows(IllegalArgumentException.class, () -> ci.setIndex(-1));
    assertThrows(IllegalArgumentException.class, () -> ci.setIndex(5));
    assertEquals('t', ci.setIndex(0));
    assertEquals(CharacterIterator.DONE, ci.setIndex(4));
    assertEquals(4, ci.getIndex());
  }

  @Test
  public void testNonZeroStart() {
    char[] text = "_test_".toCharArray();
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText(text, 1, 4);
    assertSame(text, ci.getText());
    assertEquals(1, ci.getStart());
    assertEquals(4, ci.getLength());
    assertEquals(0, ci.getBeginIndex());
    assertEquals(4, ci.getEndIndex());
    assertEquals('t', ci.first());
    assertEquals('e', ci.setIndex(1));
    assertEquals('t', ci.last());
    assertEquals(CharacterIterator.DONE, ci.next());
    assertEquals(CharacterIterator.DONE, ci.next());
    assertEquals('t', ci.previous());
    assertEquals('t', ci.first());
    assertEquals(CharacterIterator.DONE, ci.previous());
    assertEquals(0, ci.getIndex());
    assertThrows(IllegalArgumentException.class, () -> ci.setIndex(-1));
    assertThrows(IllegalArgumentException.class, () -> ci.setIndex(5));
  }

  @Test
  public void testEmptySliceAtEnd() {
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText("test".toCharArray(), 4, 0);
    assertEquals(0, ci.getIndex());
    assertEquals(0, ci.getEndIndex());
    assertEquals(CharacterIterator.DONE, ci.current());
    assertEquals(CharacterIterator.DONE, ci.first());
    assertEquals(CharacterIterator.DONE, ci.last());
    assertEquals(CharacterIterator.DONE, ci.next());
    assertEquals(CharacterIterator.DONE, ci.previous());
    assertEquals(CharacterIterator.DONE, ci.setIndex(0));
    assertThrows(IllegalArgumentException.class, () -> ci.setIndex(-1));
    assertThrows(IllegalArgumentException.class, () -> ci.setIndex(1));
  }

  @Test
  public void testSurrogateWorkaroundBoundaries() {
    assertEquals('\uD7FF', CharArrayIterator.jvmBugWorkaround('\uD7FF'));
    assertEquals(',', CharArrayIterator.jvmBugWorkaround('\uD800'));
    assertEquals(',', CharArrayIterator.jvmBugWorkaround('\uDFFF'));
    assertEquals('\uE000', CharArrayIterator.jvmBugWorkaround('\uE000'));
  }

  @Test
  public void testClone() {
    char text[] = "testing".toCharArray();
    CharArrayIterator ci = new CharArrayIterator();
    ci.setText(text, 0, text.length);
    ci.next();
    CharArrayIterator ci2 = (CharArrayIterator) ci.clone();
    assertEquals(ci.getIndex(), ci2.getIndex());
    assertEquals(ci.next(), ci2.next());
    ci2.first();
    assertEquals(2, ci.getIndex());
    assertEquals(0, ci2.getIndex());
    assertEquals(ci.last(), ci2.last());
  }
}

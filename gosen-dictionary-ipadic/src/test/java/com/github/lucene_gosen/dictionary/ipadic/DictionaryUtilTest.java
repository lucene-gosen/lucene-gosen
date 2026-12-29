/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.github.lucene_gosen.dictionary.ipadic;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

import static org.junit.Assert.*;

/**
 * Unit tests for {@link DictionaryUtil} encoding helpers.
 *
 * <p>{@code readVInt}/{@code writeVInt} use a variable-length encoding where
 * each byte holds 7 payload bits; the high bit signals that more bytes follow.
 * The thresholds below exercise each branch of the unwound loop in
 * {@code readVInt}.
 */
public class DictionaryUtilTest {

  // -----------------------------------------------------------------------
  // writeKatakana / readKatakana
  // -----------------------------------------------------------------------

  @Test
  public void testKatakanaRoundTrip() throws IOException {
    String katakana = "アイウエオカキクケコ";
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    DictionaryUtil.writeKatakana(new DataOutputStream(baos), katakana);

    char[] result = new char[katakana.length()];
    DictionaryUtil.readKatakana(ByteBuffer.wrap(baos.toByteArray()), result, 0, katakana.length());
    assertEquals(katakana, new String(result));
  }

  @Test
  public void testKatakanaRoundTripSingleChar() throws IOException {
    String katakana = "ン";
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    DictionaryUtil.writeKatakana(new DataOutputStream(baos), katakana);

    char[] result = new char[1];
    DictionaryUtil.readKatakana(ByteBuffer.wrap(baos.toByteArray()), result, 0, 1);
    assertEquals(katakana, new String(result));
  }

  @Test
  public void testKatakanaEncodingIsSingleByte() throws IOException {
    String katakana = "テスト";
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    DictionaryUtil.writeKatakana(new DataOutputStream(baos), katakana);
    assertEquals("each katakana char encodes to 1 byte", katakana.length(), baos.size());
  }

  // -----------------------------------------------------------------------
  // readString
  // -----------------------------------------------------------------------

  // No off > 0 test: len acts as an end offset, and production callers use off = 0 only.
  @Test
  public void testReadStringRoundTrip() throws IOException {
    String s = "テスト文字列";
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    DataOutputStream dos = new DataOutputStream(baos);
    for (char c : s.toCharArray()) {
      dos.writeChar(c);
    }

    char[] result = new char[s.length()];
    DictionaryUtil.readString(ByteBuffer.wrap(baos.toByteArray()), result, 0, s.length());
    assertEquals(s, new String(result));
  }

  /** The smallest and largest value of each encoded length, plus the single-byte value 1. */
  @Test
  public void variableLengthIntegersAtLengthBoundaries() throws Exception {
    int[][] ranges = {{0, 1, 0x7F}, {0x80, 0x3FFF}, {0x4000, 0x1FFFFF}, {0x200000, 0xFFFFFFF},
        {0x10000000, Integer.MAX_VALUE}};
    for (int i = 0; i < ranges.length; i++) {
      for (int value : ranges[i]) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DictionaryUtil.writeVInt(new DataOutputStream(bytes), value);
        assertEquals(i + 1, bytes.size());
        ByteBuffer buffer = ByteBuffer.wrap(bytes.toByteArray());
        assertEquals(value, DictionaryUtil.readVInt(buffer));
        assertFalse(buffer.hasRemaining());
      }
    }
  }
}

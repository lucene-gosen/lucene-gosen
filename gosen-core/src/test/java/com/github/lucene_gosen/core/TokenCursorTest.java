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

import com.github.lucene_gosen.dictionary.ipadic.SenFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import com.github.lucene_gosen.core.dictionary.Token;
import org.junit.Test;
import static org.junit.Assert.*;

public class TokenCursorTest {
  private TokenCursor stream(Reader reader) {
    return SenFactory.getTextTokenizer(SenTestUtil.IPADIC_DIR, false).tokenize(reader);
  }

  // Check every token range, including transitions across internal buffers.
  private void assertText(TokenCursor stream, String text) throws IOException {
    int previousEnd = 0;
    int count = 0;
    Token token;
    while ((token = stream.next()) != null) {
      int start = token.getStart();
      int end = start + token.getLength();
      assertTrue(start >= previousEnd);
      assertEquals(text.substring(start, end), token.getSurface());
      assertTrue(text.substring(previousEnd, start).isBlank());
      previousEnd = end;
      count++;
    }
    assertTrue(text.substring(previousEnd).isBlank());
    assertTrue(count > 0);
    assertEquals(text.length(), stream.end());
    assertNull(stream.next());
  }

  @Test
  public void testTokenizationAndSentenceStarts() throws Exception {
    String text = "東京都。大阪府。";
    TokenCursor stream = stream(new StringReader(text));
    List<String> surfaces = new ArrayList<>();
    List<Integer> starts = new ArrayList<>();
    List<Boolean> sentenceStarts = new ArrayList<>();
    Token token;
    while ((token = stream.next()) != null) {
      surfaces.add(token.getSurface());
      starts.add(token.getStart());
      sentenceStarts.add(token.isSentenceStart());
    }
    assertEquals(List.of("東京", "都", "。", "大阪", "府", "。"), surfaces);
    assertEquals(List.of(0, 2, 3, 4, 6, 7), starts);
    assertEquals(List.of(true, false, false, true, false, false), sentenceStarts);
    assertEquals(text.length(), stream.end());
  }

  @Test
  public void testEmptyAndWhitespace() throws Exception {
    for (String text : List.of("", " ", "\n\r\t  ")) {
      TokenCursor stream = stream(new StringReader(text));
      assertNull(stream.next());
      assertNull(stream.next());
      assertEquals(text.length(), stream.end());
    }
  }

  @Test
  public void testBufferBoundariesWithoutSafeEnd() throws Exception {
    for (int length : new int[] {4095, 4096, 4097, 8193}) {
      String text = "あ".repeat(length);
      assertText(stream(new StringReader(text)), text);
    }
  }

  @Test
  public void testSafeEndsAndLeftover() throws Exception {
    for (char separator : new char[] {'\r', '\n', '\u0085', '\u2028', '\u2029'}) {
      // The safe end precedes the buffer boundary, leaving text for the next refill.
      String prefix = "東京。".repeat(1300) + separator;
      String text = prefix + "大阪。".repeat(100);
      TokenCursor stream = stream(new StringReader(text));
      int count = 0;
      boolean separatorSeen = false;
      Token token;
      while ((token = stream.next()) != null) {
        // Legacy StringTagger skips CR/LF, but emits NEL/LS/PS themselves as tokens.
        // They belong to the usable prefix; Osaka still starts at prefix.length().
        // BreakIterator gives NEL its own sentence, while LS/PS follow the last period.
        if (token.getStart() == prefix.length() - 1) {
          assertTrue(separator != '\r' && separator != '\n');
          assertFalse(separatorSeen);
          assertEquals(2600, count);
          assertEquals(String.valueOf(separator), token.getSurface());
          assertEquals(1, token.getLength());
          assertEquals(separator == '\u0085', token.isSentenceStart());
          separatorSeen = true;
          continue;
        }
        int sentence = count / 2;
        int expectedStart = sentence < 1300 ? sentence * 3
            : prefix.length() + (sentence - 1300) * 3;
        assertEquals(expectedStart + (count % 2 == 0 ? 0 : 2), token.getStart());
        assertEquals(count % 2 == 0, token.isSentenceStart());
        assertEquals(count % 2 == 1 ? "。" : sentence < 1300 ? "東京" : "大阪",
            token.getSurface());
        count++;
      }
      assertEquals(separator != '\r' && separator != '\n', separatorSeen);
      assertEquals(2800, count);
      assertEquals(text.length(), stream.end());
    }
  }

  @Test
  public void testShortReaderReads() throws Exception {
    String text = "東京都。\n大阪府。".repeat(600);
    Reader reader = new StringReader(text) {
      @Override
      public int read(char[] buffer, int offset, int length) throws IOException {
        return super.read(buffer, offset, Math.min(7, length));
      }
    };
    assertText(stream(reader), text);
  }

  @Test
  public void testResetWithReplacementReader() throws Exception {
    TokenCursor stream = stream(new StringReader("東京。".repeat(1500)));
    assertNotNull(stream.next());
    stream.reset(new StringReader("大阪府。"));
    assertEquals(0, stream.end());
    assertText(stream, "大阪府。");
    stream.reset(new StringReader("京都。"));
    assertText(stream, "京都。");
  }

  @Test
  public void testResetWithSameReader() throws Exception {
    StringReader reader = new StringReader("東京都。");
    TokenCursor stream = stream(reader);
    assertNotNull(stream.next());
    reader.reset();
    stream.reset();
    assertEquals(0, stream.end());
    assertText(stream, "東京都。");
  }

  @Test
  public void testIOExceptionPropagation() {
    IOException failure = new IOException("read failure");
    Reader reader = new Reader() {
      @Override
      public int read(char[] buffer, int offset, int length) throws IOException {
        throw failure;
      }
      @Override
      public void close() {}
    };
    TokenCursor stream = stream(reader);
    assertSame(failure, assertThrows(IOException.class, stream::next));
  }
  @Test
  public void endBeforeNextAndSplitCrLfAndEmptySegments() throws Exception {
    String text = " ".repeat(4095) + "\r\n東京。\n  \n大阪。";
    TokenCursor cursor = stream(new StringReader(text));
    assertEquals(0, cursor.end());
    assertText(cursor, text);
  }
}

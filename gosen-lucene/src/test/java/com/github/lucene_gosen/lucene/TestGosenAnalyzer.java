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

package com.github.lucene_gosen.lucene;

import java.io.IOException;

import com.github.lucene_gosen.core.SenTestUtil;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.tests.analysis.BaseTokenStreamTestCase;
import org.junit.Test;

/**
 * Simple tests for {@link GosenAnalyzer} 
 */
public class TestGosenAnalyzer extends BaseTokenStreamTestCase {
  /** This test fails with NPE when the 
   * stopwords file is missing in classpath */
  @Test
  public void testResourcesAvailable() {
    new GosenAnalyzer(SenTestUtil.IPADIC_DIR);
  }
  
  /**
   * An example sentence, test removal of particles, etc by POS,
   * lemmatization with the basic form, and that position increments
   * and offsets are correct.
   */
  @Test
  public void testBasics() throws IOException {
    assertAnalyzesTo(new GosenAnalyzer(SenTestUtil.IPADIC_DIR), "多くの学生が試験に落ちた。",
      new String[] { "多く", "学生", "試験", "落ちる" },
      new int[] { 0, 3, 6,  9 },
      new int[] { 2, 5, 8, 11 },
      new int[] { 1, 2, 2,  2 }
    );
  }

  /**
   * Tests a sentence that consists of Katakana characters
   */
  @Test
  public void testUnknownKatakanaSentence() throws IOException {
    assertAnalyzesTo(new GosenAnalyzer(SenTestUtil.IPADIC_DIR, false), "メイフラワーアレンジメント",
            new String[] { "メイフラワーアレンジメント" },
            new int[] { 0 },
            new int[] { 13 }
    );
  }

  /**
   * Tests a sentence that consists of Katakana characters
   */
  @Test
  public void testUnknownKatakanaSentence2() throws IOException {
    assertAnalyzesTo(new GosenAnalyzer(SenTestUtil.IPADIC_DIR, true), "メイフラワーアレンジメント",
            new String[] { "メ", "イ", "フラワ", "アレンジメント" },
            new int[] { 0, 1, 2, 6, },
            new int[] { 1, 2, 6, 13 }
    );
  }

  /**
   * Analyzes random unicode strings, to ensure no exception
   * (results could be completely bogus, but makes sure we don't crash on some input)
   */
  @Test
  public void testReliability() throws IOException {
    Analyzer analyzer = new GosenAnalyzer(SenTestUtil.IPADIC_DIR);
    checkRandomData(random(), analyzer, 10000*RANDOM_MULTIPLIER);
  }

  @Test
  public void testDefaultConstructor() throws IOException {
    // GosenAnalyzer() uses bundled dictionary (null dictionaryDir)
    GosenAnalyzer analyzer = new GosenAnalyzer();
    assertNotNull(analyzer);
    analyzer.close();
  }

  @Test
  public void testGetDefaultStopSet() {
    assertNotNull(GosenAnalyzer.getDefaultStopSet());
    assertFalse(GosenAnalyzer.getDefaultStopSet().isEmpty());
  }

  @Test
  public void testGetDefaultStopTags() {
    assertNotNull(GosenAnalyzer.getDefaultStopTags());
    assertFalse(GosenAnalyzer.getDefaultStopTags().isEmpty());
  }

  @Test
  public void testStemExclusionSet() throws IOException {
    // Constructor with stemExclusionSet exercises the SetKeywordMarkerFilter branch
    org.apache.lucene.analysis.CharArraySet exclusionSet = new org.apache.lucene.analysis.CharArraySet(1, true);
    exclusionSet.add("落ちた");
    GosenAnalyzer analyzer = new GosenAnalyzer(
        (org.apache.lucene.analysis.CharArraySet) GosenAnalyzer.getDefaultStopSet(),
        GosenAnalyzer.getDefaultStopTags(),
        exclusionSet,
        SenTestUtil.IPADIC_DIR
    );
    assertNotNull(analyzer);
    analyzer.close();
  }

  @Test
  public void testFullConstructor() throws IOException {
    GosenAnalyzer analyzer = new GosenAnalyzer(
        (org.apache.lucene.analysis.CharArraySet) GosenAnalyzer.getDefaultStopSet(),
        GosenAnalyzer.getDefaultStopTags(),
        org.apache.lucene.analysis.CharArraySet.EMPTY_SET,
        SenTestUtil.IPADIC_DIR,
        false
    );
    assertAnalyzesTo(analyzer, "多くの学生が試験に落ちた。",
        new String[] { "多く", "学生", "試験", "落ちる" }
    );
  }

  /** The constructor for an opened dictionary gives the same result as the dictionary directory. */
  @Test
  public void testOpenedDictionary() throws IOException {
    String text = "コーヒーを飲んだ。ググればメイフラワーに行けるのか？";
    for (boolean split : new boolean[] {false, true}) {
      com.github.lucene_gosen.core.dictionary.Tokenizer tokenizer =
          new com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer(
              new com.github.lucene_gosen.dictionary.ipadic.IpadicDictionaryLoader(SenTestUtil.IPADIC_DIR).load(),
              com.github.lucene_gosen.dictionary.ipadic.SenFactory.unknownPOS, split);
      try (GosenAnalyzer expected = new GosenAnalyzer(SenTestUtil.IPADIC_DIR, split);
          GosenAnalyzer actual = new GosenAnalyzer((org.apache.lucene.analysis.CharArraySet) GosenAnalyzer.getDefaultStopSet(),
              GosenAnalyzer.getDefaultStopTags(), org.apache.lucene.analysis.CharArraySet.EMPTY_SET, tokenizer)) {
        assertEquals(terms(expected, text), terms(actual, text));
        assertFalse(terms(actual, text).isEmpty());
      }
    }
  }

  private static java.util.List<String> terms(GosenAnalyzer analyzer, String text) throws IOException {
    java.util.List<String> terms = new java.util.ArrayList<>();
    try (org.apache.lucene.analysis.TokenStream stream = analyzer.tokenStream("f", text)) {
      var term = stream.addAttribute(org.apache.lucene.analysis.tokenattributes.CharTermAttribute.class);
      stream.reset();
      while (stream.incrementToken()) terms.add(term.toString());
      stream.end();
    }
    return terms;
  }
}

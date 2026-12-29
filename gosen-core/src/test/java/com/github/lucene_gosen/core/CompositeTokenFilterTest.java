/*
 * Copyright (C) 2006-2007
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

import static com.github.lucene_gosen.core.SenTestUtil.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import com.github.lucene_gosen.core.dictionary.Morpheme;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.filter.stream.CompositeTokenFilter;

import static org.junit.Assert.*;
import org.junit.Test;

/**
 * Test Composite Token filter
 */
public class CompositeTokenFilterTest {
  /**
   * Number composite
   * 
   * @throws IOException 
   */
  @Test
  public void testCompositeFilter1() throws IOException {
    String testString = "１１０９";
    
    Token[] testTokens = new Token[] {
        new Token ("１１０９", 13572, 0, 4, new Morpheme ("名詞-数", "*", "*", "*", new String[]{"イチイチゼロキュウ"}, new String[]{"イチイチゼロキュー"}, null))
    };
    
    
    StringTagger tagger = getStringTagger();
    CompositeTokenFilter filter = new CompositeTokenFilter();
    filter.readRules (new BufferedReader (new StringReader ("名詞-数 名詞-数 名詞-数記号")));
    tagger.addFilter (filter);
    
    List<Token> tokens = tagger.analyze(testString, new ArrayList<>());
    
    compareTokens (testTokens, tokens);
  }
  
  /**
   * Number composite
   * 
   * @throws IOException 
   */
  @Test
  public void testCompositeFilter2() throws IOException {
    String testString = "ロンドン０１７１ー１２３４５６７";
    
    Token[] testTokens = new Token[] {
        new Token ("ロンドン", 3040, 0, 4, new Morpheme ("名詞-固有名詞-地域-一般", "*", "*", "*", new String[]{"ロンドン"}, new String[]{"ロンドン"}, null)),
        new Token ("０１７１", 26418, 4, 4, new Morpheme ("名詞-数", "*", "*", "*", new String[]{"ゼロイチナナイチ"}, new String[]{"ゼロイチナナイチ"}, null)),
        new Token ("ー", 40038, 8, 1, new Morpheme ("未知語", null, null, "*", new String[]{}, new String[]{}, null)),
        new Token ("１２３４５６７", 322155, 9, 7, new Morpheme ("名詞-数", "*", "*", "*", new String[]{"イチニサンヨンゴロクナナ"}, new String[]{"イチニサンヨンゴロクナナ"}, null)),
    };
    
    
    StringTagger tagger = getStringTagger();
    CompositeTokenFilter filter = new CompositeTokenFilter();
    filter.readRules (new BufferedReader (new StringReader ("名詞-数 名詞-数 名詞-数記号")));
    tagger.addFilter (filter);
    
    List<Token> tokens = tagger.analyze(testString, new ArrayList<>());
    
    compareTokens (testTokens, tokens);
  }

  /**
   * Number composite
   * 
   * @throws IOException 
   */
  @Test
  public void testCompositeFilter3() throws IOException {
    String testString = "ロンドン０１７１ー１２３４５６７";
    
    Token[] testTokens = new Token[] {
        new Token ("ロンドン", 3040, 0, 4, new Morpheme ("名詞-固有名詞-地域-一般", "*", "*", "*", new String[]{"ロンドン"}, new String[]{"ロンドン"}, null)),
        new Token ("０１７１", 26418, 4, 4, new Morpheme ("名詞-数", "*", "*", "*", new String[]{"ゼロイチナナイチ"}, new String[]{"ゼロイチナナイチ"}, null)),
        new Token ("ー", 40038, 8, 1, new Morpheme ("未知語", null, null, "*", new String[]{}, new String[]{}, null)),
        new Token ("１２３４５６７", 322155, 9, 7, new Morpheme ("名詞-数", "*", "*", "*", new String[]{"イチニサンヨンゴロクナナ"}, new String[]{"イチニサンヨンゴロクナナ"}, null)),
    };
    
    
    StringTagger tagger = getStringTagger();
    CompositeTokenFilter filter = new CompositeTokenFilter();
    filter.readRules (new BufferedReader (new StringReader ("名詞-数 名詞-数 名詞-数記号")));
    tagger.addFilter (filter);
    
    List<Token> tokens = tagger.analyze(testString, new ArrayList<>());
    
    compareTokens (testTokens, tokens);
  }
  
  /**
   * UnknownPOS composite
   * 
   * @throws IOException 
   */
  @Test
  public void testUnknownWordCompositeFilter() throws IOException {
    String testString = "ニンテンドーDSi";
    
    Token[] testTokens = new Token[] {
        new Token ("ニンテンドーDSi", 93001, 0, 9, new Morpheme ("未知語", null, null, "*", new String[]{}, new String[]{}, null))
    };
    
    
    StringTagger tagger = getStringTagger();
    CompositeTokenFilter filter = new CompositeTokenFilter();
    filter.readRules (new BufferedReader (new StringReader ("未知語 未知語")));
    tagger.addFilter (filter);
    
    List<Token> tokens = tagger.analyze(testString, new ArrayList<>());
    
    compareTokens (testTokens, tokens);
  }

  /** Rules have only POS codes, so a label is known only if a merged token has the code. */
  @Test
  public void mergedTokenKeepsEnglishLabelOfSameCode() throws IOException {
    assertEquals("numeric", mergedLabel("数 数"));
    assertEquals("numeric", mergedLabel("数 数 記号"));
    assertEquals("symbol", mergedLabel("記号 数 記号"));
    assertNull(mergedLabel("複合 数 記号"));
  }

  private static String mergedLabel(String rule) throws IOException {
    List<Token> tokens = new ArrayList<>();
    for (String[] pos : new String[][] {{"数", "numeric"}, {"数", "numeric"}, {"記号", "symbol"}}) {
      tokens.add(new Token("a", 0, tokens.size(), 1,
          new Morpheme(pos[0], "*", "*", "*", List.of(), List.of(), null).withPartOfSpeechEnglishLabel(pos[1])));
    }
    CompositeTokenFilter filter = new CompositeTokenFilter();
    filter.readRules(new BufferedReader(new StringReader(rule)));
    return filter.postProcess(tokens).get(0).getMorpheme().getPartOfSpeechEnglishLabel();
  }

  @Test
  public void mergePreservesLegacyBasicFormExpansionWithoutMutatingInputs() throws IOException {
    Token first = new Token("a", 7, 3, 1,
        new Morpheme("merge", "*", "*", "*", List.of("A"), List.of("A"), null), true);
    Token second = new Token("b", 11, 4, 1,
        new Morpheme("merge", "*", "*", "base", List.of("B"), List.of("B"), null));
    CompositeTokenFilter filter = new CompositeTokenFilter();
    filter.readRules(new BufferedReader(new StringReader("merged merge")));
    List<Token> result = filter.postProcess(List.of(first, second));
    assertEquals(1, result.size());
    Token merged = result.get(0);
    assertEquals("ab", merged.getSurface());
    assertEquals("abbase", merged.getMorpheme().getBasicForm());
    assertEquals(18, merged.getCost());
    assertEquals(3, merged.getStart());
    assertEquals(2, merged.getLength());
    assertTrue(merged.isSentenceStart());
    assertEquals("a", first.getSurface());
    assertEquals("*", first.getMorpheme().getBasicForm());
    assertEquals(7, first.getCost());
  }
}

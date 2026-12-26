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
import java.util.Objects;

import com.github.lucene_gosen.core.TokenCursor;
import com.github.lucene_gosen.dictionary.ipadic.SenFactory;
import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.dictionary.Morpheme;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.filter.StreamFilter;

import org.apache.lucene.analysis.Tokenizer;
import com.github.lucene_gosen.lucene.tokenAttributes.BasicFormAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.ConjugationAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.CostAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.PartOfSpeechAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.PronunciationsAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.ReadingsAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.SentenceStartAttribute;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.util.AttributeFactory;

/**
 * This is a Japanese tokenizer which uses "Sen" morphological
 * analyzer.
 * <p>
 * sets the surface form as the term text, but also sets these attributes:
 * <ul>
 *   <li>{@link BasicFormAttribute}
 *   <li>{@link ConjugationAttribute}
 *   <li>{@link PartOfSpeechAttribute}
 *   <li>{@link PronunciationsAttribute}
 *   <li>{@link ReadingsAttribute}
 *   <li>{@link CostAttribute}
 *   <li>{@link SentenceStartAttribute}
 * </ul>
 */
public final class GosenTokenizer extends Tokenizer {
  private final TokenCursor tagger;

  // Term attributes
  private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
  private final OffsetAttribute offsetAtt = addAttribute(OffsetAttribute.class);
  
  // morphological attributes
  private final BasicFormAttribute basicFormAtt = addAttribute(BasicFormAttribute.class);
  private final ConjugationAttribute conjugationAtt = addAttribute(ConjugationAttribute.class);
  private final PartOfSpeechAttribute partOfSpeechAtt = addAttribute(PartOfSpeechAttribute.class);
  private final PronunciationsAttribute pronunciationsAtt = addAttribute(PronunciationsAttribute.class);
  private final ReadingsAttribute readingsAtt = addAttribute(ReadingsAttribute.class);
  
  // sentence increment
  private final SentenceStartAttribute sentenceAtt = addAttribute(SentenceStartAttribute.class);

  // viterbi cost
  private final CostAttribute costAtt = addAttribute(CostAttribute.class);
  // viterbi costs from Token.getCost() are cumulative,
  // so we accumulate this so we can then subtract to present an absolute cost.
  private int accumulatedCost = 0;

  // Default value for UNKNOWN Katakana tokenization
  public static final boolean DEFAULT_UNKNOWN_KATAKANA_TOKENIZATION = false;


  /**
   * Constructors
   */
  public GosenTokenizer(StreamFilter filter, String dictionaryDir, boolean tokenizeUnknownKatakana) {
    this(DEFAULT_TOKEN_ATTRIBUTE_FACTORY, filter, dictionaryDir, tokenizeUnknownKatakana);
  }

  /**
   * Create A new GosenTokenizer
   *
   * @param factory the AttributeFactory to use
   * @param filter stream filter
   * @param dictionaryDir lucene-gosen dictionary directory
   * @param tokenizeUnknownKatakana determine whether segmenting unknown katakana or not
   */
  public GosenTokenizer(AttributeFactory factory, StreamFilter filter, String dictionaryDir, boolean tokenizeUnknownKatakana) {
    this(factory, filter, SenFactory.getTextTokenizer(dictionaryDir, tokenizeUnknownKatakana));
  }

  /**
   * Create a new GosenTokenizer for any opened dictionary with the default AttributeFactory.
   *
   * @param filter stream filter, or null
   * @param tokenizer core tokenizer with the opened dictionary, not null
   */
  public GosenTokenizer(StreamFilter filter, com.github.lucene_gosen.core.dictionary.Tokenizer tokenizer) {
    this(DEFAULT_TOKEN_ATTRIBUTE_FACTORY, filter, tokenizer);
  }

  /**
   * Create a new GosenTokenizer for any opened dictionary, for example UniDic.
   *
   * @param factory the AttributeFactory to use
   * @param filter stream filter, or null
   * @param tokenizer core tokenizer with the opened dictionary, not null
   */
  public GosenTokenizer(AttributeFactory factory, StreamFilter filter,
      com.github.lucene_gosen.core.dictionary.Tokenizer tokenizer) {
    this(factory, filter, new TextTokenizer(Objects.requireNonNull(tokenizer, "tokenizer")));
  }

  private GosenTokenizer(AttributeFactory factory, StreamFilter filter, TextTokenizer tokenizer) {
    super(factory);
    if (filter != null) {
      tokenizer.addFilter(filter);
    }
    tagger = tokenizer.tokenize(this.input);
  }

  @Override
  public boolean incrementToken() throws IOException {
    Token token = tagger.next();
    if (token == null) {
      return false;
    } else {
      clearAttributes();
      final Morpheme m = token.getMorpheme();
    
      // note, unlike the previous implementation, we set the surface form
      termAtt.setEmpty().append(token.getSurface());
      final int cost = token.getCost();
      
      if (token.isSentenceStart()) {
        accumulatedCost = 0;
        sentenceAtt.setSentenceStart(true);
      }
      
      costAtt.setCost(cost - accumulatedCost);
      accumulatedCost = cost;
      basicFormAtt.setMorpheme(m);
      conjugationAtt.setMorpheme(m);
      partOfSpeechAtt.setMorpheme(m);
      pronunciationsAtt.setMorpheme(m);
      readingsAtt.setMorpheme(m);
      offsetAtt.setOffset(correctOffset(token.getStart()), correctOffset(token.end()));
      return true;
    }
  }

  @Override
  public void close() throws IOException {
    super.close();
    tagger.reset(input);
  }

  @Override
  public void reset() throws IOException {
    super.reset();
    tagger.reset(input);
    accumulatedCost = 0;
  }

  @Override
  public void end() throws IOException {
    super.end();
    // set final offset
    final int finalOffset = correctOffset(tagger.end());
    offsetAtt.setOffset(finalOffset, finalOffset);
  }
}

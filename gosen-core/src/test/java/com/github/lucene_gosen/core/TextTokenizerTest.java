package com.github.lucene_gosen.core;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import com.github.lucene_gosen.core.dictionary.Morpheme;
import com.github.lucene_gosen.core.dictionary.Sentence;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.filter.StreamFilter;
import org.junit.Test;
import static org.junit.Assert.*;

public class TextTokenizerTest {
  private TextTokenizer tokenizer() {
    return SenFactory.getTextTokenizer(SenTestUtil.IPADIC_DIR, false);
  }

  @Test
  public void snapshotsSurviveLaterAnalysisAndAcceptCharSequence() throws Exception {
    TextTokenizer tokenizer = tokenizer();
    List<Token> first = tokenizer.tokenize(new StringBuilder("東京都"));
    assertEquals(List.of("東京", "都"), first.stream().map(Token::getSurface).toList());
    List<Token> saved = new ArrayList<>(first);
    tokenizer.tokenize("大阪府");
    assertEquals(saved, first);
    assertThrows(UnsupportedOperationException.class, first::clear);
    List<Token> reuse = new ArrayList<>();
    assertSame(reuse, tokenizer.tokenize("京都", reuse));
    assertFalse(reuse.isEmpty());
  }

  @Test
  public void filtersRunPreInRegistrationOrderAndPostInReverseOrder() throws Exception {
    TextTokenizer tokenizer = tokenizer();
    List<String> calls = new ArrayList<>();
    for (String name : List.of("a", "b")) {
      tokenizer.addFilter(new StreamFilter() {
        public void preProcess(Sentence sentence) { calls.add("pre-" + name); }
        public List<Token> postProcess(List<Token> tokens) {
          calls.add("post-" + name);
          return tokens;
        }
      });
    }
    tokenizer.tokenize("東京");
    assertEquals(List.of("pre-a", "pre-b", "post-b", "post-a"), calls);
    calls.clear();
    tokenizer.tokenize("東京".toCharArray(), new ArrayList<>());
    assertEquals(List.of("pre-a", "pre-b", "post-b", "post-a"), calls);
    tokenizer.removeFilters();
    calls.clear();
    tokenizer.tokenize("東京");
    assertTrue(calls.isEmpty());
  }

  @Test
  public void readerTokensRemainValidAcrossRefillAndReset() throws Exception {
    String text = "東京。".repeat(1500);
    TokenCursor cursor = tokenizer().tokenize(new StringReader(text));
    Token first = cursor.next();
    assertEquals("東京", first.getSurface());
    assertTrue(first.isSentenceStart());
    int cost = first.getCost();
    while (cursor.next() != null) {}
    assertEquals(text.length(), cursor.end());
    assertEquals(0, first.getStart());
    assertEquals(cost, first.getCost());
    cursor.reset(new StringReader("大阪府。"));
    assertEquals(0, cursor.end());
    Token replacement = cursor.next();
    assertEquals("大阪", replacement.getSurface());
    assertEquals(0, replacement.getStart());
    assertTrue(replacement.isSentenceStart());
    assertEquals("東京", first.getSurface());
    assertEquals(0, first.getStart());
  }

  @Test
  public void legacyStandardCursorHonorsAnalyzeOverrides() throws Exception {
    StringTagger facade = new StringTagger(null) {
      @Override
      public List<Token> analyze(String text, List<Token> reuse) {
        reuse.clear();
        reuse.add(new Token(text, 17, 0, text.length(), new Morpheme()));
        return reuse;
      }
    };
    StreamTagger2 cursor = new StreamTagger2(facade, new StringReader("東京。"));
    Token token = cursor.next();
    assertEquals("東京。", token.getSurface());
    assertEquals(17, token.getCost());
    assertTrue(token.isSentenceStart());
    assertNull(cursor.next());
  }
}

package com.github.lucene_gosen.core;

import com.github.lucene_gosen.dictionary.ipadic.SenFactory;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import com.github.lucene_gosen.core.dictionary.Sentence;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.filter.StreamFilter;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReplacementListTest {
  private static class Replacement implements StreamFilter {
    final int mode;
    List<Token> returned;
    Replacement(int mode) { this.mode = mode; }
    public void preProcess(Sentence sentence) {}
    public List<Token> postProcess(List<Token> tokens) {
      returned = switch (mode) {
        case 0 -> List.copyOf(tokens);
        case 1 -> List.of();
        case 2 -> new ArrayList<>(tokens);
        default -> null;
      };
      return returned;
    }
  }

  @Test
  public void textOverloadsHonorReplacementOwnershipAndNullMeansEmpty() {
    for (int mode = 0; mode < 4; mode++) {
      TextTokenizer tokenizer = SenFactory.getTextTokenizer(SenTestUtil.IPADIC_DIR, false);
      Replacement filter = new Replacement(mode);
      tokenizer.addFilter(filter);
      for (boolean chars : new boolean[] {false, true}) {
        List<Token> reuse = new ArrayList<>();
        List<Token> result = chars ? tokenizer.tokenize("東京".toCharArray(), reuse)
            : tokenizer.tokenize("東京", reuse);
        if (mode == 3) assertTrue(result.isEmpty());
        else assertSame(filter.returned, result);
        if (mode == 0 || mode == 2) {
          assertNotSame(reuse, result);
          assertEquals(reuse, result);
        }
      }
      List<Token> snapshot = tokenizer.tokenize("東京");
      assertEquals(mode == 1 || mode == 3, snapshot.isEmpty());
      assertThrows(UnsupportedOperationException.class,
          () -> snapshot.add(new Token("x", 0, 0, 1, null)));
    }
  }

  @Test
  public void cursorOwnsRelocatedTokensAcrossChunksAndReset() throws Exception {
    String text = "東京。\n".repeat(1500);
    for (int mode = 0; mode < 4; mode++) {
      TextTokenizer tokenizer = SenFactory.getTextTokenizer(SenTestUtil.IPADIC_DIR, false);
      Replacement filter = new Replacement(mode);
      tokenizer.addFilter(filter);
      TokenCursor cursor = tokenizer.tokenize(new StringReader(text));
      for (int pass = 0; pass < 2; pass++) {
        int count = 0;
        Token token;
        while ((token = cursor.next()) != null) {
          int sentence = count / 2;
          assertEquals(sentence * 4 + (count % 2 == 0 ? 0 : 2), token.start());
          assertEquals(count % 2 == 0, token.sentenceStart());
          count++;
        }
        assertEquals(mode == 1 || mode == 3 ? 0 : 3000, count);
        assertEquals(text.length(), cursor.end());
        if (mode == 0 || mode == 2) assertEquals(0, filter.returned.get(0).start());
        cursor.reset(new StringReader(text));
        assertEquals(0, cursor.end());
      }
    }
  }

  @Test
  public void legacyStreamAcceptsReplacementListsWithHasNextAndNext() throws Exception {
    for (int mode = 0; mode < 4; mode++) {
      for (boolean hasNext : new boolean[] {false, true}) {
        StringTagger tagger = SenTestUtil.getStringTagger();
        Replacement filter = new Replacement(mode);
        tagger.addFilter(filter);
        StreamTagger stream = new StreamTagger(tagger, new StringReader("東京。".repeat(100)));
        int count = 0;
        Token token;
        while ((!hasNext || stream.hasNext()) && (token = stream.next()) != null) {
          assertEquals(count / 2 * 3 + (count % 2 == 0 ? 0 : 2), token.start());
          assertEquals(count % 2 == 0, token.sentenceStart());
          count++;
        }
        assertEquals(mode == 1 || mode == 3 ? 0 : 200, count);
        if (mode == 0 || mode == 2) assertEquals(0, filter.returned.get(0).start());
      }
    }
  }

  @Test
  public void nullIsNormalizedBeforeNextFilter() {
    TextTokenizer tokenizer = SenFactory.getTextTokenizer(SenTestUtil.IPADIC_DIR, false);
    List<List<Token>> received = new ArrayList<>();
    tokenizer.addFilter(new StreamFilter() {
      public void preProcess(Sentence sentence) {}
      public List<Token> postProcess(List<Token> tokens) {
        received.add(tokens);
        return tokens;
      }
    });
    tokenizer.addFilter(new Replacement(3));
    assertTrue(tokenizer.tokenize("東京").isEmpty());
    assertEquals(List.of(List.of()), received);
  }
}

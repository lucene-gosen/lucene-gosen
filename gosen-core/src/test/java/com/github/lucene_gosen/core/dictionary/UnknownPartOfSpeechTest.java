package com.github.lucene_gosen.core.dictionary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer;
import com.github.lucene_gosen.core.trie.CharIterator;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** The part of speech that the constructors of Tokenizer give to unknown words. */
public class UnknownPartOfSpeechTest {
  /** A dictionary without words. */
  private static final Dictionary EMPTY = new Dictionary() {
    private final Candidate boundary = new Candidate(null, (short) 0, (short) 0, (short) 0, (short) 0, 0, 0, 0);
    public Candidate getBOSToken() { return boundary; }
    public Candidate getEOSToken() { return boundary; }
    public Candidate getUnknownToken() { return boundary; }
    public int getCost(Candidate previous, Candidate left, Candidate right) { return right.dictionaryCost(); }
    public List<Candidate> commonPrefixSearch(CharIterator iterator) { return List.of(); }
  };

  /** The unknown word "xyz", first without and then with a reading constraint. */
  private static List<Morpheme> unknownWords(Tokenizer tokenizer) throws IOException {
    Sentence constrained = new Sentence("xyz");
    constrained.setReadingConstraint(new Reading(0, 3, "エックスワイゼット"));
    List<Morpheme> result = new ArrayList<>();
    for (Sentence sentence : List.of(new Sentence("xyz"), constrained)) {
      List<Token> tokens = new Viterbi(tokenizer).getBestTokens(sentence, new ArrayList<>());
      assertEquals(1, tokens.size());
      result.add(tokens.get(0).getMorpheme());
    }
    assertEquals(List.of(), result.get(0).getReadings());
    assertEquals(List.of("エックスワイゼット"), result.get(1).getReadings());
    return result;
  }

  @Test
  public void nullPartOfSpeechIsRejected() {
    NullPointerException e = assertThrows(NullPointerException.class,
        () -> new JapaneseTokenizer(EMPTY, (PartOfSpeech) null, false));
    assertEquals("unknownPartOfSpeech", e.getMessage());
  }

  @Test
  public void conjugationIsNotUsed() throws Exception {
    PartOfSpeech pos = new PartOfSpeech(List.of("未知語"), "五段", "基本形", "unknown");
    for (Morpheme morpheme : unknownWords(new JapaneseTokenizer(EMPTY, pos, false))) {
      assertEquals("未知語", morpheme.getPartOfSpeech());
      assertEquals("unknown", morpheme.getPartOfSpeechEnglishLabel());
      assertNull(morpheme.getConjugationalType());
      assertNull(morpheme.getConjugationalForm());
    }
  }

  @Test
  public void stringHasNoEnglishLabel() throws Exception {
    for (Morpheme morpheme : unknownWords(new JapaneseTokenizer(EMPTY, "未知語", false))) {
      assertEquals("未知語", morpheme.getPartOfSpeech());
      assertNull(morpheme.getPartOfSpeechEnglishLabel());
    }
  }
}

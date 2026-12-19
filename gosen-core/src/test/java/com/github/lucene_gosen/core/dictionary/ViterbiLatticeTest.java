package com.github.lucene_gosen.core.dictionary;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ViterbiLatticeTest {
  @Test
  public void rcAttr2ExpansionKeepsContextThatNormalBestConnectionWouldDiscard() throws Exception {
    List<Integer> lookups = new ArrayList<>();
    Viterbi viterbi = new Viterbi(tokenizer(true, lookups));
    List<Token> result = viterbi.getBestTokens(new Sentence("abc"), new ArrayList<>());
    assertEquals(List.of(0, 1, 1, 2), lookups);
    assertEquals("first", result.get(0).getMorpheme().getPartOfSpeech());
    assertEquals(List.of(1, 1, -9), result.stream().map(Token::getCost).toList());
  }

  @Test
  public void equalCostsSelectEarliestInsertedPredecessor() throws Exception {
    Viterbi viterbi = new Viterbi(tokenizer(false, new ArrayList<>()));
    List<Token> result = viterbi.getBestTokens(new Sentence("abc"), new ArrayList<>());
    assertEquals("first", result.get(0).getMorpheme().getPartOfSpeech());
    assertEquals(List.of(0, 0, 0), result.stream().map(Token::getCost).toList());
  }

  private Tokenizer tokenizer(boolean special, List<Integer> lookups) {
    Dictionary dictionary = new Dictionary(
        ShortBuffer.wrap(new short[] {2, 1, 2, 0, 0, 0, -10}),
        ByteBuffer.allocate(0), ByteBuffer.allocate((int) CToken.SIZE * 3),
        IntBuffer.allocate(0), new String[0], new String[0], new String[0]);
    return new Tokenizer(dictionary, "unknown", false) {
      @Override
      public Node lookup(SentenceIterator iterator, char[] surface) {
        int position = iterator.origin();
        lookups.add(position);
        Node node = candidate(position, position == 0 ? "first" : "following");
        if (position == 0) {
          node.rcAttr2 = (short) (special ? 1 : 0);
          node.dictionaryCost = (short) (special ? 1 : 0);
          node.rnext = candidate(position, "second");
        }
        if (position == 2) {
          node.lcAttr = 1;
        }
        return node;
      }
    };
  }

  private Node candidate(int position, String label) {
    Node node = new Node();
    node.start = position;
    node.length = node.span = 1;
    node.morpheme = new Morpheme(label, null, null, "*", List.of(), List.of(), null);
    return node;
  }
}

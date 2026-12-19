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

  @Test
  public void rcAttr2AtSentenceEndDoesNotLookUpTrailingSuccessor() throws Exception {
    BoundaryFixture fixture = new BoundaryFixture();
    fixture.special = true;
    assertEquals(1, fixture.analyse(new Sentence("a")).size());
    assertEquals(List.of(0), fixture.lookups);
  }

  @Test
  public void rcAttr2RewindSkipsExpansionAfterLeadingWhitespace() throws Exception {
    assertOriginMismatch(new Sentence(" abc"), List.of(1, 2, 3));
  }

  @Test
  public void rcAttr2RewindSkipsExpansionAfterBreakingIgnoreSpan() throws Exception {
    Sentence sentence = new Sentence("xabc");
    sentence.setBreakingIgnoreSpan(0, (short) 1);
    assertOriginMismatch(sentence, List.of(1, 2, 3));
  }

  @Test
  public void rcAttr2RewindSkipsExpansionAfterMultiCharacterConstraint() throws Exception {
    Sentence sentence = new Sentence("abcd");
    sentence.setReadingConstraint(new Reading(0, 2, "reading"));
    assertOriginMismatch(sentence, List.of(0, 2, 3));
  }

  @Test
  public void rcAttr2RewindSkipsExpansionWhenTrailingWhitespaceExhaustsOrigins() throws Exception {
    assertOriginMismatch(new Sentence("a  "), List.of(0));
  }

  private void assertOriginMismatch(Sentence sentence, List<Integer> expected) throws Exception {
    BoundaryFixture fixture = new BoundaryFixture();
    fixture.special = true;
    fixture.onlyFirstSpecial = true;
    List<Token> result = fixture.analyse(sentence);
    assertEquals(expected, fixture.lookups);
    assertEquals(expected.size(), result.size());
  }

  @Test
  public void rcAttr2ExpansionIsOnlyOneLayerEvenForSpecialSuccessor() throws Exception {
    BoundaryFixture fixture = new BoundaryFixture();
    fixture.special = true;
    assertEquals(3, fixture.analyse(new Sentence("abc")).size());
    // Expansion at 1 does not recursively look up 2; normal lookup at 1 does.
    assertEquals(List.of(0, 1, 1, 2, 2), fixture.lookups);
  }

  @Test
  public void equalCostExpandedSuccessorWinsOverLaterNormalLookup() throws Exception {
    BoundaryFixture fixture = new BoundaryFixture();
    fixture.special = true;
    List<Token> result = fixture.analyse(new Sentence("ab"));
    assertEquals(List.of(0, 1, 1), fixture.lookups);
    assertEquals("lookup-2", result.get(1).getMorpheme().getPartOfSpeech());
    assertEquals(List.of(0, 0), result.stream().map(Token::getCost).toList());
  }

  @Test
  public void whitespaceOnlySentenceConnectsEosDirectlyToBos() throws Exception {
    BoundaryFixture fixture = new BoundaryFixture();
    assertTrue(fixture.analyse(new Sentence("   ")).isEmpty());
    assertTrue(fixture.lookups.isEmpty());
    assertEquals(List.of(fixture.bos), fixture.eosPredecessors);
  }

  @Test
  public void trailingWhitespaceConnectsEosToLastMorpheme() throws Exception {
    BoundaryFixture fixture = new BoundaryFixture();
    List<Token> result = fixture.analyse(new Sentence("a  "));
    assertEquals(1, result.size());
    assertEquals(0, result.get(0).getStart());
    assertEquals(1, result.get(0).getLength());
    assertEquals(List.of(fixture.candidates.get(0)), fixture.eosPredecessors);
  }

  @Test
  public void emptyAndWhitespaceInputsClearAndReturnReuseList() throws Exception {
    for (String text : List.of("", "   ")) {
      BoundaryFixture fixture = new BoundaryFixture();
      List<Token> reuse = new ArrayList<>();
      reuse.add(new Token("x", candidate(0, "stale")));
      assertSame(reuse, new Viterbi(fixture.tokenizer).getBestTokens(new Sentence(text), reuse));
      assertTrue(reuse.isEmpty());
      assertTrue(fixture.lookups.isEmpty());
    }
  }

  @Test
  public void synthesizedConstrainedUnknownIncludesSkippedWhitespaceInSpan() throws Exception {
    BoundaryFixture fixture = new BoundaryFixture();
    fixture.matchConstraint = false;
    Sentence sentence = new Sentence(" ab");
    sentence.setReadingConstraint(new Reading(1, 2, "constrained"));
    List<Token> result = fixture.analyse(sentence);
    assertEquals(List.of(1), fixture.lookups);
    assertNotNull(fixture.unknown);
    assertEquals(3, fixture.unknown.span);
    assertEquals(2, fixture.unknown.length);
    assertEquals(1, fixture.unknown.start);
    assertEquals(List.of("constrained"), fixture.unknown.morpheme.getReadings());
    assertEquals(1, result.size());
    assertEquals("ab", result.get(0).getSurface());
    assertEquals(List.of("constrained"), result.get(0).getMorpheme().getReadings());
  }

  /** Zero connection costs make lookup order and EOS predecessors observable. */
  private class BoundaryFixture {
    final List<Integer> lookups = new ArrayList<>();
    final List<Node> candidates = new ArrayList<>();
    final List<Node> eosPredecessors = new ArrayList<>();
    final Node bos = new Node();
    final Node eos = new Node();
    Node unknown;
    boolean special;
    boolean onlyFirstSpecial;
    boolean matchConstraint = true;
    final Dictionary dictionary = new Dictionary(
        ShortBuffer.wrap(new short[] {1, 1, 1, 0}), ByteBuffer.allocate(0),
        ByteBuffer.allocate((int) CToken.SIZE * 3), IntBuffer.allocate(0),
        new String[0], new String[0], new String[0]) {
      @Override
      public int getCost(Node previous, Node left, Node right) {
        if (right == eos) {
          eosPredecessors.add(left);
        }
        return 0;
      }
    };
    final Tokenizer tokenizer = new Tokenizer(dictionary, "unknown", false) {
      @Override
      public Node getBOSNode() {
        bos.prev = new Node();
        return bos;
      }

      @Override
      public Node getEOSNode() {
        return eos;
      }

      @Override
      public Node lookup(SentenceIterator iterator, char[] surface) {
        int position = iterator.origin();
        lookups.add(position);
        Node node = candidate(position, "lookup-" + lookups.size());
        Reading constraint = currentSentence.getReadingConstraint(position);
        if (constraint != null && matchConstraint) {
          node.length = constraint.length;
          node.morpheme = new Morpheme("constrained", null, null, "*",
              List.of(constraint.text), List.of(), null);
        }
        node.span = node.length + iterator.skippedCharCount();
        node.rcAttr2 = (short) (special && (!onlyFirstSpecial || lookups.size() == 1) ? 1 : 0);
        candidates.add(node);
        return node;
      }

      @Override
      public Node getUnknownNode(char[] surface, int start, int length, int span) {
        unknown = super.getUnknownNode(surface, start, length, span);
        return unknown;
      }
    };
    Sentence currentSentence;

    List<Token> analyse(Sentence sentence) throws Exception {
      currentSentence = sentence;
      return new Viterbi(tokenizer).getBestTokens(sentence, new ArrayList<>());
    }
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

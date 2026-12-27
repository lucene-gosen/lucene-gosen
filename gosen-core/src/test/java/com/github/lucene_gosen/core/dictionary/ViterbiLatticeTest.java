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
      reuse.add(candidate(0, "stale").toToken("x", 0));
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
    assertEquals(3, fixture.unknown.span());
    assertEquals(2, fixture.unknown.length());
    assertEquals(1, fixture.unknown.start());
    assertTrue(fixture.unknown.morpheme().getReadings().isEmpty());
    assertEquals(1, result.size());
    assertEquals("ab", result.get(0).getSurface());
    assertEquals(List.of("constrained"), result.get(0).getMorpheme().getReadings());
    // The conjugation of the tokenizer's unknown word is kept; IPADIC has none.
    assertNull(result.get(0).getMorpheme().getConjugationalType());
    assertNull(result.get(0).getMorpheme().getConjugationalForm());
  }

  /** Zero connection costs make lookup order and EOS predecessors observable. */
  private class BoundaryFixture {
    final List<Integer> lookups = new ArrayList<>();
    final List<Candidate> candidates = new ArrayList<>();
    final List<Candidate> eosPredecessors = new ArrayList<>();
    final Candidate bos = emptyCandidate();
    final Candidate eos = emptyCandidate();
    Candidate unknown;
    boolean special;
    boolean onlyFirstSpecial;
    boolean matchConstraint = true;
    final Dictionary dictionary = new com.github.lucene_gosen.dictionary.ipadic.SenDictionary(
        ShortBuffer.wrap(new short[] {1, 1, 1, 0}), ByteBuffer.allocate(0),
        ByteBuffer.allocate((int) com.github.lucene_gosen.dictionary.ipadic.compiler.SenToken.SIZE * 3), IntBuffer.allocate(0),
        new String[0], new String[0], new String[0]) {
      @Override
      public int getCost(Candidate previous, Candidate left, Candidate right) {
        if (right == eos) {
          eosPredecessors.add(left);
        }
        return 0;
      }
    };
    final Tokenizer tokenizer = new Tokenizer(dictionary, "unknown", false) {
      @Override
      public Candidate getBOSCandidate() {
        return bos;
      }

      @Override
      public Candidate getEOSCandidate() {
        return eos;
      }

      @Override
      public List<Candidate> lookup(SentenceIterator iterator, char[] surface) {
        int position = iterator.origin();
        lookups.add(position);
        Candidate node = candidate(position, "lookup-" + lookups.size());
        Reading constraint = currentSentence.getReadingConstraint(position);
        if (constraint != null && matchConstraint) {
          node = node.at(position, constraint.length, constraint.length)
              .withMorpheme(new Morpheme("constrained", null, null, "*",
                  List.of(constraint.text), List.of(), null));
        }
        node = new Candidate(node.morpheme(),
            (short) (special && (!onlyFirstSpecial || lookups.size() == 1) ? 1 : 0),
            (short) 0, (short) 0, (short) 0, position,
            node.length(), node.length() + iterator.skippedCharCount());
        candidates.add(node);
        return List.of(node);
      }

      @Override
      public Candidate getUnknownCandidate(char[] surface, int start, int length, int span) {
        unknown = super.getUnknownCandidate(surface, start, length, span);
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
    Dictionary dictionary = new com.github.lucene_gosen.dictionary.ipadic.SenDictionary(
        ShortBuffer.wrap(new short[] {2, 1, 2, 0, 0, 0, -10}),
        ByteBuffer.allocate(0), ByteBuffer.allocate((int) com.github.lucene_gosen.dictionary.ipadic.compiler.SenToken.SIZE * 3),
        IntBuffer.allocate(0), new String[0], new String[0], new String[0]);
    return new Tokenizer(dictionary, "unknown", false) {
      @Override
      public List<Candidate> lookup(SentenceIterator iterator, char[] surface) {
        int position = iterator.origin();
        lookups.add(position);
        Candidate node = new Candidate(
            candidate(position, position == 0 ? "first" : "following").morpheme(),
            (short) (position == 0 && special ? 1 : 0), (short) 0,
            (short) (position == 2 ? 1 : 0),
            (short) (position == 0 && special ? 1 : 0),
            position, 1, 1);
        return position == 0 ? List.of(node, candidate(position, "second")) : List.of(node);
      }
    };
  }

  private Candidate candidate(int position, String label) {
    return new Candidate(new Morpheme(label, null, null, "*", List.of(), List.of(), null),
        (short) 0, (short) 0, (short) 0, (short) 0, position, 1, 1);
  }

  private Candidate emptyCandidate() {
    return new Candidate(null, (short) 0, (short) 0, (short) 0, (short) 0, 0, 0, 0);
  }
}

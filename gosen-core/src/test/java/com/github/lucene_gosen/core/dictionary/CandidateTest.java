package com.github.lucene_gosen.core.dictionary;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CandidateTest {
  @Test
  public void canonicalComponentsEqualityAndNullMorpheme() {
    Candidate candidate = new Candidate(null, (short) 1, (short) 2, (short) 3,
        (short) 4, 5, 6, 7);
    assertNull(candidate.morpheme());
    assertEquals(1, candidate.rcAttr2());
    assertEquals(2, candidate.rcAttr1());
    assertEquals(3, candidate.lcAttr());
    assertEquals(4, candidate.dictionaryCost());
    assertEquals(5, candidate.start());
    assertEquals(6, candidate.length());
    assertEquals(7, candidate.span());
    Candidate copy = candidate.at(5, 6, 7);
    assertEquals(candidate, copy);
    assertEquals(candidate.hashCode(), copy.hashCode());
    assertTrue(candidate.toString().contains("morpheme=null"));
    assertNotEquals(candidate, null);
    assertNotEquals(candidate, "candidate");
    for (Candidate other : List.of(
        candidate.withMorpheme(new Morpheme()),
        new Candidate(null, (short) 9, (short) 2, (short) 3, (short) 4, 5, 6, 7),
        new Candidate(null, (short) 1, (short) 9, (short) 3, (short) 4, 5, 6, 7),
        new Candidate(null, (short) 1, (short) 2, (short) 9, (short) 4, 5, 6, 7),
        candidate.withDictionaryCost((short) 9), candidate.at(9, 6, 7),
        candidate.at(5, 9, 7), candidate.at(5, 6, 9))) {
      assertNotEquals(candidate, other);
      assertNotEquals(other, candidate);
    }
  }

  @Test
  public void slicesUseStartAndLengthAndCheckStringBounds() {
    Morpheme morpheme = new Morpheme();
    Candidate original = new Candidate(morpheme, (short) 0, (short) 0, (short) 0,
        (short) 0, 0, 1, 1);
    Candidate slice = original.at(2, 3, 4);
    Token token = slice.toToken("xx東京。", 123);
    assertEquals("東京。", token.surface());
    assertEquals(2, token.start());
    assertEquals(3, token.length());
    assertEquals(123, token.cost());
    assertSame(morpheme, token.morpheme());
    assertFalse(token.sentenceStart());
    assertEquals(0, original.start());
    assertEquals("", original.at(5, 0, 0).toToken("xx東京。", 0).surface());
    assertEquals("x", original.toToken("x", 0).surface());
    assertThrows(IndexOutOfBoundsException.class,
        () -> original.at(-1, 1, 1).toToken("x", 0));
    assertThrows(IndexOutOfBoundsException.class,
        () -> original.at(0, 2, 2).toToken("x", 0));
    assertThrows(IndexOutOfBoundsException.class,
        () -> original.at(0, -1, 0).toToken("x", 0));
    assertThrows(NullPointerException.class, () -> original.toToken(null, 0));
  }

}

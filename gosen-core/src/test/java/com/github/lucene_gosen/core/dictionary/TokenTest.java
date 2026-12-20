package com.github.lucene_gosen.core.dictionary;

import org.junit.Test;
import static org.junit.Assert.*;

public class TokenTest {
  @Test
  public void relocationRetainsOriginalResultAndLegacyEquality() {
    Morpheme morpheme = new Morpheme();
    Token original = new Token("abc", 42, 1, 3, morpheme);
    Token relocated = original.at(4097, true);
    assertEquals(1, original.getStart());
    assertFalse(original.isSentenceStart());
    assertEquals(4100, relocated.end());
    assertEquals(42, relocated.getCost());
    assertSame(morpheme, relocated.getMorpheme());
    assertEquals(original, original.at(1, true));
    assertEquals(original.hashCode(), original.at(1, true).hashCode());
  }

  @Test
  public void canonicalComponentsAndNullFields() {
    Morpheme morpheme = new Morpheme();
    Token token = new Token("abc", 42, 1, 3, morpheme, true);
    assertEquals("abc", token.surface());
    assertEquals(42, token.cost());
    assertEquals(1, token.start());
    assertEquals(3, token.length());
    assertSame(morpheme, token.morpheme());
    assertTrue(token.sentenceStart());
    assertEquals("abc", token.toString());
    for (Token nullable : new Token[] {
        new Token(null, 0, 0, 0, morpheme),
        new Token("abc", 0, 0, 3, null), new Token(null, 0, 0, 0, null)}) {
      Token copy = nullable.at(nullable.start(), true);
      assertEquals(nullable, copy);
      assertEquals(nullable.hashCode(), copy.hashCode());
      assertEquals(nullable.surface(), nullable.toString());
    }
    assertNotEquals(token, null);
    assertNotEquals(token, "abc");
    for (Token other : new Token[] {
        new Token("xyz", 42, 1, 3, morpheme),
        new Token(null, 42, 1, 3, morpheme),
        new Token("abc", 43, 1, 3, morpheme),
        new Token("abc", 42, 2, 3, morpheme),
        new Token("abc", 42, 1, 2, morpheme),
        new Token("abc", 42, 1, 3, null),
        new Token("abc", 42, 1, 3, new Morpheme("different", null, null, null,
            java.util.List.of(), java.util.List.of(), null))}) {
      assertNotEquals(token, other);
      assertNotEquals(other, token);
    }
  }

  @Test
  public void relocationAllowsZeroLengthAndRetainsOtherComponents() {
    Token original = new Token("", 9, 5, 0, null, true);
    Token relocated = original.at(0, false);
    assertEquals(0, relocated.start());
    assertEquals(0, relocated.end());
    assertEquals(0, relocated.length());
    assertEquals("", relocated.surface());
    assertEquals(9, relocated.cost());
    assertNull(relocated.morpheme());
    assertFalse(relocated.sentenceStart());
    assertEquals(5, original.start());
    assertTrue(original.sentenceStart());
  }
}

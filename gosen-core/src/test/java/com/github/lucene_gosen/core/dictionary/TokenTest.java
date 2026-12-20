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
}

package com.github.lucene_gosen.core.dictionary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.util.List;
import org.junit.Test;

public class MorphemeTest {
  private static Morpheme morpheme(String lemma) {
    return new Morpheme("動詞-一般", "五段-ラ行", "未然形-一般", "走る", List.of("ハシラ"), List.of("ハシラ"), null,
        lemma, "走る", "ハシル", "ハシラ", "ハシラ");
  }

  @Test
  public void featuresOfUnidic() {
    Morpheme m = morpheme("走る");
    assertEquals("走る", m.getLemma());
    assertEquals("走る", m.getOrthBase());
    assertEquals("ハシル", m.getLForm());
    assertEquals("ハシラ", m.getKana());
    assertEquals("ハシラ", m.getPron());
    assertNotEquals(m, morpheme("奔る"));
    assertEquals("動詞,一般,*,*,五段-ラ行,未然形-一般,走る,ハシラ,ハシラ", m.toString());
  }

  @Test
  public void featuresAreEmptyWhenNotSupplied() {
    for (Morpheme m : List.of(new Morpheme(),
        new Morpheme("名詞-一般", "*", "*", "*", List.of("ジ"), List.of("ジ"), null),
        new Morpheme("名詞-一般", "*", "*", "*", new String[] {"ジ"}, new String[] {"ジ"}, null),
        new Morpheme(null, null, null, null, List.of(), List.of(), null, null, null, null, null, null))) {
      assertEquals(List.of("", "", "", "", ""),
          List.of(m.lemma(), m.orthBase(), m.lForm(), m.kana(), m.pron()));
    }
  }

  @Test
  public void englishLabelIsOnlyForDisplay() {
    Morpheme plain = morpheme("走る");
    assertNull(plain.getPartOfSpeechEnglishLabel());
    Morpheme labeled = plain.withPartOfSpeechEnglishLabel("verb");
    assertEquals("verb", labeled.getPartOfSpeechEnglishLabel());
    assertEquals(plain, labeled);
    assertEquals(plain.hashCode(), labeled.hashCode());
    assertEquals(plain.toString(), labeled.toString());
    assertEquals("ハシル", labeled.getLForm());

    PartOfSpeech pos = new PartOfSpeech(List.of("動詞"), "五段-ラ行", "終止形-一般");
    PartOfSpeech labeledPos = new PartOfSpeech(List.of("動詞"), "五段-ラ行", "終止形-一般", "verb");
    assertNull(pos.englishLabel());
    assertNull(new PartOfSpeech(List.of("動詞")).englishLabel());
    assertEquals("verb", labeledPos.englishLabel());
    assertEquals(pos, labeledPos);
    assertEquals(pos.hashCode(), labeledPos.hashCode());
  }

  /** equals is written by hand, so check that every other component takes part. */
  @Test
  public void everyOtherComponentIsCompared() {
    String[] values = {"a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l"};
    Morpheme original = morpheme(values);
    assertEquals(original, morpheme(values.clone()));
    assertEquals(original.hashCode(), morpheme(values.clone()).hashCode());
    for (int i = 0; i < values.length; i++) {
      String[] changed = values.clone();
      changed[i] = "changed";
      assertNotEquals("component " + i, original, morpheme(changed));
    }
    PartOfSpeech pos = new PartOfSpeech(List.of("a"), "b", "c");
    for (PartOfSpeech other : List.of(new PartOfSpeech(List.of("x"), "b", "c"),
        new PartOfSpeech(List.of("a"), "x", "c"), new PartOfSpeech(List.of("a"), "b", "x"))) {
      assertNotEquals(pos, other);
    }
  }

  private static Morpheme morpheme(String[] v) {
    return new Morpheme(v[0], v[1], v[2], v[3], List.of(v[4]), List.of(v[5]), v[6], v[7], v[8], v[9], v[10], v[11]);
  }

  @Test
  public void partOfSpeechHasConjugation() {
    PartOfSpeech noun = new PartOfSpeech(List.of("名詞", "数詞"));
    assertEquals("*", noun.conjugationalType());
    assertEquals("*", noun.conjugationalForm());
    PartOfSpeech verb = new PartOfSpeech(List.of("動詞", "一般"), "五段-ラ行", "終止形-一般");
    assertEquals("動詞-一般", verb.label());
    assertNotEquals(verb, new PartOfSpeech(verb.levels()));
    assertThrows(NullPointerException.class, () -> new PartOfSpeech(List.of(), null, "*"));
  }
}

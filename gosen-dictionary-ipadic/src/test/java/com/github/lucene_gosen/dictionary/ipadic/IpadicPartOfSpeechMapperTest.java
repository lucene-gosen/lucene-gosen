package com.github.lucene_gosen.dictionary.ipadic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.github.lucene_gosen.core.dictionary.PartOfSpeech;
import com.github.lucene_gosen.core.dictionary.Reading;
import com.github.lucene_gosen.core.dictionary.Sentence;
import com.github.lucene_gosen.core.dictionary.Token;
import java.io.FileNotFoundException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class IpadicPartOfSpeechMapperTest {
  private static String englishLabel(String label) {
    return new IpadicPartOfSpeechMapper().map(label).englishLabel();
  }

  @Test
  public void englishLabelDoesNotChangeTheCategory() {
    PartOfSpeech pos = new IpadicPartOfSpeechMapper().map("名詞-サ変接続");
    assertEquals(new PartOfSpeech(List.of("名詞", "サ変接続")), pos);
    assertEquals("名詞-サ変接続", pos.label());
  }

  @Test
  public void unidicCounterpartHasNoEnglishLabel() {
    assertNull(new IpadicPartOfSpeechMapper().mapToUnidic("名詞-サ変接続").orElseThrow().englishLabel());
  }

  @Test
  public void nullIsRejected() {
    assertThrows(NullPointerException.class, () -> new IpadicPartOfSpeechMapper().map(null));
  }

  /** Empty levels are kept, so that label() always gives the source back. */
  @Test
  public void emptyLevelsAreKept() {
    PartOfSpeech empty = new IpadicPartOfSpeechMapper().map("");
    assertEquals(List.of(""), empty.levels());
    assertEquals("", empty.label());
    assertNull(empty.englishLabel());
    PartOfSpeech trailing = new IpadicPartOfSpeechMapper().map("名詞-");
    assertEquals(List.of("名詞", ""), trailing.levels());
    assertEquals("名詞-", trailing.label());
    assertNull(trailing.englishLabel());
  }

  /** The same check as in gosen-lucene, for the resources of this module only. */
  @Test
  public void missingResourcesAreNamed() throws Exception {
    Map<String, String> owners = Map.of("$UnidicTable", "unidic-pos.tsv",
        "$EnglishLabels", "pos-translations.properties");
    URL[] urls = {PartOfSpeech.class.getProtectionDomain().getCodeSource().getLocation(),
        IpadicPartOfSpeechMapper.class.getProtectionDomain().getCodeSource().getLocation()};
    try (URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader()) {
      @Override
      public URL getResource(String name) {
        return owners.values().stream().anyMatch(name::endsWith) ? null : super.getResource(name);
      }
    }) {
      for (Map.Entry<String, String> owner : owners.entrySet()) {
        Throwable cause = assertThrows(ExceptionInInitializerError.class,
            () -> Class.forName(IpadicPartOfSpeechMapper.class.getName() + owner.getKey(), true, loader)).getCause();
        assertTrue(String.valueOf(cause), cause instanceof UncheckedIOException);
        assertTrue(String.valueOf(cause.getCause()), cause.getCause() instanceof FileNotFoundException);
        assertTrue(cause.getCause().getMessage(), cause.getCause().getMessage().contains(owner.getValue()));
      }
    }
  }

  /** Unknown words do not come from the dictionary, but have the label too. */
  @Test
  public void unknownWordsHaveEnglishLabel() throws Exception {
    Sentence plain = new Sentence("xyz");
    Sentence constrained = new Sentence("xyz");
    constrained.setReadingConstraint(new Reading(0, 3, "エックスワイゼット"));
    for (Sentence sentence : List.of(plain, constrained)) {
      List<Token> tokens = SenFactory.getViterbi("dictionary/ipadic/compiled-dictionaries/"
          + "com/github/lucene_gosen/dictionary/ipadic", false).getBestTokens(sentence, new ArrayList<>());
      assertEquals(1, tokens.size());
      assertEquals(SenFactory.unknownPOS, tokens.get(0).getMorpheme().getPartOfSpeech());
      assertEquals("unknown", tokens.get(0).getMorpheme().getPartOfSpeechEnglishLabel());
      assertEquals(sentence == plain ? List.of() : List.of("エックスワイゼット"),
          tokens.get(0).getMorpheme().getReadings());
    }
  }

  @Test
  public void allEnglishLabels() {
    assertEquals("noun", englishLabel("名詞"));
    assertEquals("noun-common", englishLabel("名詞-一般"));
    assertEquals("noun-proper", englishLabel("名詞-固有名詞"));
    assertEquals("noun-proper-misc", englishLabel("名詞-固有名詞-一般"));
    assertEquals("noun-proper-person", englishLabel("名詞-固有名詞-人名"));
    assertEquals("noun-proper-person-misc", englishLabel("名詞-固有名詞-人名-一般"));
    assertEquals("noun-proper-person-surname", englishLabel("名詞-固有名詞-人名-姓"));
    assertEquals("noun-proper-person-given_name", englishLabel("名詞-固有名詞-人名-名"));
    assertEquals("noun-proper-organization", englishLabel("名詞-固有名詞-組織"));
    assertEquals("noun-proper-place", englishLabel("名詞-固有名詞-地域"));
    assertEquals("noun-proper-place-misc", englishLabel("名詞-固有名詞-地域-一般"));
    assertEquals("noun-proper-place-country", englishLabel("名詞-固有名詞-地域-国"));
    assertEquals("noun-pronoun", englishLabel("名詞-代名詞"));
    assertEquals("noun-pronoun-misc", englishLabel("名詞-代名詞-一般"));
    assertEquals("noun-pronoun-contraction", englishLabel("名詞-代名詞-縮約"));
    assertEquals("noun-adverbial", englishLabel("名詞-副詞可能"));
    assertEquals("noun-verbal", englishLabel("名詞-サ変接続"));
    assertEquals("noun-adjective-base", englishLabel("名詞-形容動詞語幹"));
    assertEquals("noun-numeric", englishLabel("名詞-数"));
    assertEquals("noun-affix", englishLabel("名詞-非自立"));
    assertEquals("noun-affix-misc", englishLabel("名詞-非自立-一般"));
    assertEquals("noun-affix-adverbial", englishLabel("名詞-非自立-副詞可能"));
    assertEquals("noun-affix-aux", englishLabel("名詞-非自立-助動詞語幹"));
    assertEquals("noun-affix-adjective-base", englishLabel("名詞-非自立-形容動詞語幹"));
    assertEquals("noun-special", englishLabel("名詞-特殊"));
    assertEquals("noun-special-aux", englishLabel("名詞-特殊-助動詞語幹"));
    assertEquals("noun-suffix", englishLabel("名詞-接尾"));
    assertEquals("noun-suffix-misc", englishLabel("名詞-接尾-一般"));
    assertEquals("noun-suffix-person", englishLabel("名詞-接尾-人名"));
    assertEquals("noun-suffix-place", englishLabel("名詞-接尾-地域"));
    assertEquals("noun-suffix-verbal", englishLabel("名詞-接尾-サ変接続"));
    assertEquals("noun-suffix-aux", englishLabel("名詞-接尾-助動詞語幹"));
    assertEquals("noun-suffix-adjective-base", englishLabel("名詞-接尾-形容動詞語幹"));
    assertEquals("noun-suffix-adverbial", englishLabel("名詞-接尾-副詞可能"));
    assertEquals("noun-suffix-classifier", englishLabel("名詞-接尾-助数詞"));
    assertEquals("noun-suffix-special", englishLabel("名詞-接尾-特殊"));
    assertEquals("noun-suffix-conjunctive", englishLabel("名詞-接続詞的"));
    assertEquals("noun-verbal_aux", englishLabel("名詞-動詞非自立的"));
    assertEquals("noun-quotation", englishLabel("名詞-引用文字列"));
    assertEquals("noun-nai_adjective", englishLabel("名詞-ナイ形容詞語幹"));
    assertEquals("prefix", englishLabel("接頭詞"));
    assertEquals("prefix-nominal", englishLabel("接頭詞-名詞接続"));
    assertEquals("prefix-verbal", englishLabel("接頭詞-動詞接続"));
    assertEquals("prefix-adjectival", englishLabel("接頭詞-形容詞接続"));
    assertEquals("prefix-numerical", englishLabel("接頭詞-数接続"));
    assertEquals("verb", englishLabel("動詞"));
    assertEquals("verb-main", englishLabel("動詞-自立"));
    assertEquals("verb-auxiliary", englishLabel("動詞-非自立"));
    assertEquals("verb-suffix", englishLabel("動詞-接尾"));
    assertEquals("adjective", englishLabel("形容詞"));
    assertEquals("adjective-main", englishLabel("形容詞-自立"));
    assertEquals("adjective-auxiliary", englishLabel("形容詞-非自立"));
    assertEquals("adjective-suffix", englishLabel("形容詞-接尾"));
    assertEquals("adverb", englishLabel("副詞"));
    assertEquals("adverb-misc", englishLabel("副詞-一般"));
    assertEquals("adverb-particle_conjunction", englishLabel("副詞-助詞類接続"));
    assertEquals("adnominal", englishLabel("連体詞"));
    assertEquals("conjunction", englishLabel("接続詞"));
    assertEquals("particle", englishLabel("助詞"));
    assertEquals("particle-case", englishLabel("助詞-格助詞"));
    assertEquals("particle-case-misc", englishLabel("助詞-格助詞-一般"));
    assertEquals("particle-case-quote", englishLabel("助詞-格助詞-引用"));
    assertEquals("particle-case-compound", englishLabel("助詞-格助詞-連語"));
    assertEquals("particle-conjunctive", englishLabel("助詞-接続助詞"));
    assertEquals("particle-dependency", englishLabel("助詞-係助詞"));
    assertEquals("particle-adverbial", englishLabel("助詞-副助詞"));
    assertEquals("particle-interjective", englishLabel("助詞-間投助詞"));
    assertEquals("particle-coordinate", englishLabel("助詞-並立助詞"));
    assertEquals("particle-final", englishLabel("助詞-終助詞"));
    assertEquals("particle-adverbial/conjunctive/final", englishLabel("助詞-副助詞／並立助詞／終助詞"));
    assertEquals("particle-adnominalizer", englishLabel("助詞-連体化"));
    assertEquals("particle-adnominalizer", englishLabel("助詞-副詞化"));
    assertEquals("particle-special", englishLabel("助詞-特殊"));
    assertEquals("auxiliary-verb", englishLabel("助動詞"));
    assertEquals("interjection", englishLabel("感動詞"));
    assertEquals("symbol", englishLabel("記号"));
    assertEquals("symbol-misc", englishLabel("記号-一般"));
    assertEquals("symbol-period", englishLabel("記号-句点"));
    assertEquals("symbol-comma", englishLabel("記号-読点"));
    assertEquals("symbol-space", englishLabel("記号-空白"));
    assertEquals("symbol-open_bracket", englishLabel("記号-括弧開"));
    assertEquals("symbol-close_bracket", englishLabel("記号-括弧閉"));
    assertEquals("symbol-alphabetic", englishLabel("記号-アルファベット"));
    assertEquals("other", englishLabel("その他"));
    assertEquals("other-interjection", englishLabel("その他-間投"));
    assertEquals("filler", englishLabel("フィラー"));
    assertEquals("non-verbal", englishLabel("非言語音"));
    assertEquals("fragment", englishLabel("語断片"));
    assertEquals("unknown", englishLabel("未知語"));
  }

  @Test
  public void commonEnglishLabels() {
    assertEquals("noun-suffix-verbal", englishLabel("名詞-接尾-サ変接続"));
    assertEquals("noun", englishLabel("名詞"));
    assertEquals("verb-main", englishLabel("動詞-自立"));
    assertEquals("adjective", englishLabel("形容詞"));
    assertEquals("particle", englishLabel("助詞"));
    assertEquals("auxiliary-verb", englishLabel("助動詞"));
    assertEquals("symbol-period", englishLabel("記号-句点"));
    assertEquals("symbol-comma", englishLabel("記号-読点"));
    assertEquals("unknown", englishLabel("未知語"));
    assertEquals("prefix", englishLabel("接頭詞"));
    assertEquals("conjunction", englishLabel("接続詞"));
    assertEquals("adnominal", englishLabel("連体詞"));
    assertEquals("adverb", englishLabel("副詞"));
    assertEquals("interjection", englishLabel("感動詞"));
    assertNull(englishLabel("unknown-pos"));
  }
}

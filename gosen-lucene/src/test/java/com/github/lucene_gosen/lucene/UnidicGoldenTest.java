/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.github.lucene_gosen.lucene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.TokenCursor;
import com.github.lucene_gosen.core.dictionary.Candidate;
import com.github.lucene_gosen.core.dictionary.Morpheme;
import com.github.lucene_gosen.core.dictionary.SentenceIterator;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.dictionary.Tokenizer;
import com.github.lucene_gosen.dictionary.unidic.UnidicDictionary;
import com.github.lucene_gosen.dictionary.unidic.UnidicDictionaryLoader;
import com.github.lucene_gosen.dictionary.unidic.UnidicStopTags;
import com.github.lucene_gosen.dictionary.unidic.UnidicTokenizer;
import com.github.lucene_gosen.lucene.tokenAttributes.BasicFormAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.PronunciationsAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.ReadingsAttribute;

import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.junit.AfterClass;
import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Compares the UniDic analysis with the MeCab reference {@code golden/unidic/}.
 * Skipped unless {@code -Dunidic.dictionary=<directory>} names a dictionary built from
 * unidic-cwj-202512; see {@code golden/README.md}.
 *
 * <p>Every difference that is accepted is listed in this class. Anything else fails, and so
 * does a listed difference that no longer occurs.
 */
public class UnidicGoldenTest {
  private static final Path REFERENCE =
      GoldenTokenizationTest.GOLDEN_DIR.resolve("unidic").resolve("mecab-reference.golden.txt");

  private static UnidicDictionary dictionary;
  private static Map<String, String> corpus;
  private static Map<String, List<Row>> reference;

  /** The compared columns. word: start, end, surface; analysis: all other columns except S. */
  record Row(int start, int end, String surface, String analysis, boolean sentenceStart) {
    String word() { return start + "-" + end + " " + surface; }
  }

  @BeforeClass
  public static void load() throws IOException {
    String directory = System.getProperty("unidic.dictionary");
    Assume.assumeTrue("Enable with -Dunidic.dictionary=/path/to/built/unidic", directory != null);
    dictionary = UnidicDictionaryLoader.fromDirectory(Path.of(directory)).load();
    corpus = GoldenTokenizationTest.loadCorpus(GoldenTokenizationTest.CORPUS);
    reference = readReference();
    assertEquals(corpus.keySet(), reference.keySet());
  }

  @AfterClass
  public static void release() {
    dictionary = null;
  }

  // --- Known differences ------------------------------------------------------------------------

  /** Decision D6: gosen skips CR. The reference has an unknown word for it. */
  private static List<Row> withoutCarriageReturns(List<Row> rows) {
    return rows.stream().filter(row -> !row.surface.matches("(\\\\r)+")).toList();
  }

  /**
   * Differences caused by sentence splitting, per case: description and number of tokens.
   * gosen analyzes each BreakIterator sentence by itself; MeCab analyzes a whole line, and the
   * reference marks sentence starts with a simple rule.
   */
  private static final Map<String, Map<String, Integer>> SENTENCE_DIFFERENCES = new TreeMap<>(Map.of(
      // BreakIterator keeps a closing bracket after "。" in the sentence; the reference does not.
      "boundary.quote-period", Map.of(
          "sentence start only in MeCab: 」", 2,
          "sentence start only in gosen: と", 1,
          "sentence start only in gosen: 彼", 1),
      "boundary.paren-period", Map.of(
          "sentence start only in MeCab: ）", 1,
          "sentence start only in gosen: 次", 1),
      // BreakIterator ends a sentence at U+2029 (not at U+2028).
      "boundary.paragraph-separator", Map.of(
          "sentence start only in gosen: 二", 1),
      // One line of 1,022 sentences. Without the preceding "。" as context, "あ" becomes a filler
      // (the first one is the same). The 4,096-char buffer also ends inside "住んでい|ます".
      "long.buffer-boundary-japanese", Map.of(
          "analysis of あ: 感動詞-一般\tあっ\t*\t*\t[ア]\t[ア]\t7026"
              + " -> 感動詞-フィラー\tあー\t*\t*\t[ア]\t[ア]\t6320", 1021,
          "analysis of い: 動詞-非自立可能\t居る\t上一段-ア行\t連用形-一般\t[イ]\t[イ]\t12059"
              + " -> 助詞-終助詞\tい\t*\t*\t[イ]\t[イ]\t10270", 1,
          "sentence start only in gosen: ます", 1)));

  // --- Tests ------------------------------------------------------------------------------------

  /** Same input unit as MeCab (one line): all columns except S must be equal. */
  @Test
  public void linesMatchMecab() {
    WordCosts tokenizer = new WordCosts(new UnidicTokenizer(dictionary, false));
    TextTokenizer text = new TextTokenizer(tokenizer);
    List<String> differences = new ArrayList<>();
    int tokens = 0;
    for (Map.Entry<String, String> e : corpus.entrySet()) {
      List<Row> actual = new ArrayList<>();
      int offset = 0;
      for (String line : e.getValue().split("\n", -1)) {
        for (Token token : text.tokenize(line)) {
          actual.add(tokenizer.row(token.at(token.getStart() + offset, false)));
        }
        offset += line.length() + 1;
      }
      List<Row> expected = withoutCarriageReturns(reference.get(e.getKey())).stream()
          .map(r -> new Row(r.start, r.end, r.surface, r.analysis, false)).toList();
      tokens += expected.size();
      compare(e.getKey(), expected, actual, differences);
    }
    assertTrue(String.join("\n", differences), differences.isEmpty());
    System.out.println("UNIDIC GOLDEN lines: cases=" + corpus.size() + " tokens=" + tokens + " differences=0");
  }

  /** The normal Reader input of gosen, which splits sentences with BreakIterator. */
  @Test
  public void sentencesMatchMecabExceptKnownDifferences() throws IOException {
    WordCosts tokenizer = new WordCosts(new UnidicTokenizer(dictionary, false));
    TextTokenizer text = new TextTokenizer(tokenizer);
    Map<String, Map<String, Integer>> found = new TreeMap<>();
    for (Map.Entry<String, String> e : corpus.entrySet()) {
      List<Row> actual = new ArrayList<>();
      TokenCursor cursor = text.tokenize(new StringReader(e.getValue()));
      for (Token token; (token = cursor.next()) != null;) {
        actual.add(tokenizer.row(token));
      }
      assertEquals(e.getKey(), e.getValue().length(), cursor.end());
      Map<String, Integer> differences = differences(withoutCarriageReturns(reference.get(e.getKey())), actual);
      if (!differences.isEmpty()) {
        found.put(e.getKey(), differences);
      }
    }
    assertEquals(SENTENCE_DIFFERENCES, found);
    System.out.println("UNIDIC GOLDEN sentences: known differences " + found);
  }

  /** Words are paired by position; a different segmentation shows up as unpaired words. */
  private static Map<String, Integer> differences(List<Row> expected, List<Row> actual) {
    Map<String, Integer> result = new TreeMap<>();
    Map<String, Row> remaining = new LinkedHashMap<>();
    for (Row row : expected) remaining.put(row.word(), row);
    for (Row gosen : actual) {
      Row mecab = remaining.remove(gosen.word());
      if (mecab == null) {
        result.merge("word only in gosen: " + gosen.surface, 1, Integer::sum);
        continue;
      }
      if (!gosen.analysis.equals(mecab.analysis)) {
        result.merge("analysis of " + gosen.surface + ": " + mecab.analysis + " -> " + gosen.analysis, 1, Integer::sum);
      }
      if (gosen.sentenceStart != mecab.sentenceStart) {
        result.merge("sentence start only in " + (gosen.sentenceStart ? "gosen: " : "MeCab: ") + gosen.surface,
            1, Integer::sum);
      }
    }
    for (Row row : remaining.values()) result.merge("word only in MeCab: " + row.surface, 1, Integer::sum);
    return result;
  }

  /**
   * tokenizeUnknownKatakana has no MeCab counterpart. It only affects cases with katakana, and
   * the unknown katakana words it makes have one character.
   */
  @Test
  public void splitOptionOnlyAffectsKatakana() {
    TextTokenizer compat = new TextTokenizer(new UnidicTokenizer(dictionary, false));
    TextTokenizer split = new TextTokenizer(new UnidicTokenizer(dictionary, true));
    List<String> changed = new ArrayList<>();
    for (Map.Entry<String, String> e : corpus.entrySet()) {
      List<Token> tokens = split.tokenize(e.getValue());
      if (!tokens.equals(compat.tokenize(e.getValue()))) {
        changed.add(e.getKey());
      }
      for (Token token : tokens) {
        if (token.getMorpheme().getLemma().isEmpty() && token.getSurface().matches("[ァ-ヺー-ヿｦ-ﾟ]+")) {
          assertEquals(e.getKey(), 1, token.getLength());
        }
      }
    }
    assertEquals(SPLIT_CASES, changed);
  }

  private static final List<String> SPLIT_CASES = List.of(
      "basic.halfwidth-mixed", "katakana.in-sentence", "katakana.halfwidth", "boundary.prolonged-katakana");

  /** BasicFormAttribute has orthBase (decision D6); the lemma does not reach the attributes. */
  @Test
  public void attributesHaveOrthBaseKanaAndPron() throws IOException {
    assertAttributes("これはテストだった", "これ/これ/[コレ]/[コレ]", "は/は/[ハ]/[ワ]",
        "テスト/テスト/[テスト]/[テスト]", "だっ/だ/[ダッ]/[ダッ]", "た/た/[タ]/[タ]");
    assertAttributes("東京へ走らない", "東京/東京/[トウキョウ]/[トーキョー]", "へ/へ/[ヘ]/[エ]",
        "走ら/走る/[ハシラ]/[ハシラ]", "ない/ない/[ナイ]/[ナイ]");
    // Unknown words and symbols: "*" keeps the term in GosenBasicFormFilter.
    assertAttributes("ヌルポガ。", "ヌルポガ/*/[]/[]", "。/。/[]/[]");
    assertAttributes("2*3", "2/2/[ニ]/[ニ]", "*/*/[]/[]", "3/3/[サン]/[サン]");
  }

  /** The default filter chain with the stop tags of the UniDic module. */
  @Test
  public void analyzerIndexesOrthBase() throws IOException {
    try (GosenAnalyzer analyzer = new GosenAnalyzer(org.apache.lucene.analysis.CharArraySet.EMPTY_SET,
            UnidicStopTags.getDefault(), org.apache.lucene.analysis.CharArraySet.EMPTY_SET,
            new UnidicTokenizer(dictionary, false));
        TokenStream stream = analyzer.tokenStream("f", "お寿司のサーバーを走らせた。")) {
      CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
      List<String> terms = new ArrayList<>();
      stream.reset();
      while (stream.incrementToken()) terms.add(term.toString());
      stream.end();
      assertEquals(List.of("寿司", "サーバ", "走る"), terms);
    }
  }

  private static void assertAttributes(String text, String... expected) throws IOException {
    try (GosenTokenizer stream = new GosenTokenizer(TokenStream.DEFAULT_TOKEN_ATTRIBUTE_FACTORY, null,
        new UnidicTokenizer(dictionary, false))) {
      stream.setReader(new StringReader(text));
      CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
      BasicFormAttribute basic = stream.addAttribute(BasicFormAttribute.class);
      ReadingsAttribute readings = stream.addAttribute(ReadingsAttribute.class);
      PronunciationsAttribute pron = stream.addAttribute(PronunciationsAttribute.class);
      List<String> actual = new ArrayList<>();
      stream.reset();
      while (stream.incrementToken()) {
        actual.add(term + "/" + basic.getBasicForm() + "/" + readings.getReadings() + "/" + pron.getPronunciations());
      }
      stream.end();
      assertEquals(List.of(expected), actual);
    }
  }

  // --- Helpers ----------------------------------------------------------------------------------

  private static void compare(String id, List<Row> expected, List<Row> actual, List<String> differences) {
    for (int i = 0; i < Math.max(expected.size(), actual.size()); i++) {
      Row e = i < expected.size() ? expected.get(i) : null;
      Row a = i < actual.size() ? actual.get(i) : null;
      if (e == null || !e.equals(a)) {
        differences.add("[" + id + "] token " + i + "\n  mecab: " + e + "\n  gosen: " + a);
        return;
      }
    }
  }

  private static Map<String, List<Row>> readReference() throws IOException {
    Map<String, List<Row>> cases = new LinkedHashMap<>();
    List<Row> rows = null;
    // Not Files.readAllLines(): only LF separates lines here.
    for (String line : Files.readString(REFERENCE, StandardCharsets.UTF_8).split("\r?\n")) {
      if (line.startsWith(GoldenTokenizationTest.CASE_PREFIX)) {
        rows = new ArrayList<>();
        cases.put(line.substring(GoldenTokenizationTest.CASE_PREFIX.length()), rows);
        continue;
      }
      String[] f = line.split("\t", -1);
      if (rows != null && f.length == 12) {
        rows.add(new Row(Integer.parseInt(f[2]), Integer.parseInt(f[3]), f[1],
            String.join("\t", f[4], f[5], f[6], f[7], f[8], f[9], f[10]), f[11].equals("S")));
      }
    }
    return cases;
  }

  /**
   * Records the word cost of each candidate. The reference has word costs (decision D6), but a
   * {@link Token} only has the accumulated cost of the path.
   */
  private static final class WordCosts extends Tokenizer {
    private final Tokenizer delegate;
    private final Map<Morpheme, Short> costs = new IdentityHashMap<>();

    WordCosts(Tokenizer delegate) {
      super(delegate.getDictionary(), "unused", delegate.isTokenizeUnknownKatakan());
      this.delegate = delegate;
    }

    @Override
    public List<Candidate> lookup(SentenceIterator iterator, char[] surface) throws IOException {
      List<Candidate> candidates = delegate.lookup(iterator, surface);
      for (Candidate candidate : candidates) {
        costs.put(candidate.morpheme(), candidate.dictionaryCost());
      }
      return candidates;
    }

    Row row(Token token) {
      Morpheme m = token.getMorpheme();
      // Unknown words have no lemma; the reference writes "*" for them.
      boolean unknown = m.getLemma().isEmpty();
      return new Row(token.getStart(), token.end(), GoldenTokenizationTest.escape(token.getSurface()),
          String.join("\t",
              GoldenTokenizationTest.escape(m.getPartOfSpeech()),
              unknown ? "*" : GoldenTokenizationTest.escape(m.getLemma()),
              GoldenTokenizationTest.escape(m.getConjugationalType()),
              GoldenTokenizationTest.escape(m.getConjugationalForm()),
              GoldenTokenizationTest.list(m.getReadings()),
              GoldenTokenizationTest.list(m.getPronunciations()),
              Short.toString(costs.get(m))),
          token.isSentenceStart());
    }
  }
}

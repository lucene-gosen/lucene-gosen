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
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.github.lucene_gosen.core.SenTestUtil;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import com.github.lucene_gosen.lucene.tokenAttributes.BasicFormAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.ConjugationAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.CostAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.PartOfSpeechAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.PronunciationsAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.ReadingsAttribute;
import com.github.lucene_gosen.lucene.tokenAttributes.SentenceStartAttribute;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.junit.Test;

/**
 * Golden (snapshot) tests for the tokenizer output.
 *
 * <p>The corpus in {@code gosen-lucene/src/test/resources/golden/corpus.txt} is tokenized with
 * {@link GosenTokenizer} for every dictionary and every
 * {@code tokenizeUnknownKatakana} mode, and the full per-token output is compared
 * with the expected files under {@code gosen-lucene/src/test/resources/golden/<dictionary>/}.
 * The goal is to detect <em>any</em> change in the analysis output during the
 * refactoring, so the expected files record the current behaviour as-is
 * (it is not a statement that the current output is linguistically correct).
 *
 * <p>This is a plain JUnit 4 test (not a {@code LuceneTestCase}) on purpose:
 * no randomization is involved, so the result is deterministic.
 *
 * <h2>Regenerating the expected files</h2>
 *
 * Only regenerate when an output change is intended, and review the diff of the
 * expected files before committing. Regeneration happens only when explicitly
 * requested via the environment variable {@code GOSEN_GOLDEN_UPDATE=true}
 * (or the system property {@code -Dgosen.golden.update=true} when running from an IDE):
 *
 * <pre>
 * GOSEN_GOLDEN_UPDATE=true ./gradlew :gosen-lucene:test --tests 'com.github.lucene_gosen.lucene.GoldenTokenizationTest' --rerun
 * git diff gosen-lucene/src/test/resources/golden/
 * </pre>
 *
 * In a normal run the expected files are never written. On mismatch the actual
 * output is written to {@code build/golden-actual/<dictionary>/} so that it can be
 * compared with {@code diff -u}.
 *
 * <h2>Adding a dictionary</h2>
 *
 * Add a test method calling {@link #check(String, String, boolean)} with the new
 * dictionary name and compiled dictionary directory, then regenerate. Expected files
 * go to {@code golden/<dictionary>/katakana-compat.golden.txt} and
 * {@code golden/<dictionary>/katakana-split.golden.txt}
 * (see {@code gosen-lucene/src/test/resources/golden/README.md}).
 *
 * <p>This does not apply to UniDic. {@code golden/unidic/mecab-reference.golden.txt} is a
 * reference made with MeCab, not a snapshot of the gosen output. It is not read by this test and
 * {@code GOSEN_GOLDEN_UPDATE} does not update it; the README describes how it is generated.
 */
public class GoldenTokenizationTest {

  static final Path GOLDEN_DIR = Paths.get("gosen-lucene", "src", "test", "resources", "golden");
  static final Path CORPUS = GOLDEN_DIR.resolve("corpus.txt");
  static final Path ACTUAL_DIR = Paths.get("build", "golden-actual");

  static final String CASE_PREFIX = "=== ";
  static final int MAX_INPUT_DISPLAY = 200;

  /** Matches {@code ${repeat:N:text}} in a corpus line (text is escaped, must not contain '}'). */
  private static final Pattern REPEAT = Pattern.compile("\\$\\{repeat:(\\d+):([^}]*)\\}");

  // ---------------------------------------------------------------------------------------------

  @Test
  public void testIpadicKatakanaCompat() throws IOException {
    check("ipadic", SenTestUtil.IPADIC_DIR, false);
  }

  @Test
  public void testIpadicKatakanaSplit() throws IOException {
    check("ipadic", SenTestUtil.IPADIC_DIR, true);
  }

  @Test
  public void testNaistChasenKatakanaCompat() throws IOException {
    check("naist-chasen", SenTestUtil.NAIST_CHASEN_DIR, false);
  }

  @Test
  public void testNaistChasenKatakanaSplit() throws IOException {
    check("naist-chasen", SenTestUtil.NAIST_CHASEN_DIR, true);
  }

  @Test
  public void testUnescape() {
    assertEquals("a\tb\nc\r\\　", unescape("a\\tb\\nc\\r\\\\\\u3000"));
  }

  @Test(expected = IllegalArgumentException.class)
  public void testUnescapeTrailingBackslash() {
    unescape("abc\\");
  }

  @Test(expected = IllegalArgumentException.class)
  public void testUnescapeShortUnicodeEscape() {
    unescape("abc\\u30");
  }

  @Test(expected = IllegalArgumentException.class)
  public void testUnescapeNonHexUnicodeEscape() {
    unescape("\\u30G0");
  }

  // There is no UniDic test yet. golden/unidic/ holds a MeCab reference, which is not created or
  // updated with GOSEN_GOLDEN_UPDATE. How the UniDic support is compared with it is decided when
  // that support is added; see golden/README.md.

  // ---------------------------------------------------------------------------------------------

  static boolean updateRequested() {
    return Boolean.parseBoolean(System.getProperty("gosen.golden.update"))
        || Boolean.parseBoolean(System.getenv("GOSEN_GOLDEN_UPDATE"));
  }

  static String goldenFileName(boolean tokenizeUnknownKatakana) {
    return (tokenizeUnknownKatakana ? "katakana-split" : "katakana-compat") + ".golden.txt";
  }

  private void check(String dictionaryName, String dictionaryDir, boolean tokenizeUnknownKatakana)
      throws IOException {
    assertTrue("Compiled dictionary not found: " + dictionaryDir
            + " (run ./gradlew test, which compiles the dictionaries first)",
        Files.isDirectory(Paths.get(dictionaryDir)));

    Map<String, String> corpus = loadCorpus(CORPUS);
    String header = header(dictionaryName, tokenizeUnknownKatakana);
    Map<String, String> actual = new LinkedHashMap<>();
    try (Analyzer analyzer = newAnalyzer(dictionaryDir, tokenizeUnknownKatakana)) {
      for (Map.Entry<String, String> e : corpus.entrySet()) {
        actual.put(e.getKey(), renderCase(analyzer, e.getKey(), e.getValue()));
      }

      // The same analyzer is reused for a second pass: the output must not depend on
      // previously analyzed text (guards against state leaking between documents).
      for (Map.Entry<String, String> e : corpus.entrySet()) {
        assertEquals("Non-deterministic output on reuse for case " + e.getKey(),
            actual.get(e.getKey()), renderCase(analyzer, e.getKey(), e.getValue()));
      }
    }

    String actualText = header + String.join("\n", actual.values());
    Path expectedFile = GOLDEN_DIR.resolve(dictionaryName).resolve(goldenFileName(tokenizeUnknownKatakana));

    if (updateRequested()) {
      Files.createDirectories(expectedFile.getParent());
      Files.write(expectedFile, actualText.getBytes(StandardCharsets.UTF_8));
      System.out.println("[golden] regenerated " + expectedFile);
      return;
    }

    if (!Files.exists(expectedFile)) {
      Path actualFile = writeActual(dictionaryName, tokenizeUnknownKatakana, actualText);
      fail("Golden file missing: " + expectedFile + " (actual output written to " + actualFile
          + "). Regenerate with GOSEN_GOLDEN_UPDATE=true, see GoldenTokenizationTest javadoc.");
    }

    String expectedText = new String(Files.readAllBytes(expectedFile), StandardCharsets.UTF_8);
    if (expectedText.equals(actualText)) {
      return;
    }

    Path actualFile = writeActual(dictionaryName, tokenizeUnknownKatakana, actualText);
    Map<String, String> expected = splitCases(expectedText);
    StringBuilder msg = new StringBuilder();
    msg.append("Tokenization output differs from ").append(expectedFile).append('\n');
    msg.append("  diff -u ").append(expectedFile).append(' ').append(actualFile).append('\n');
    int reported = 0;
    for (String id : union(expected.keySet(), actual.keySet())) {
      String exp = expected.get(id);
      String act = actual.get(id);
      if (exp != null && exp.equals(act)) {
        continue;
      }
      if (reported++ >= 10) {
        msg.append("  ... (more cases differ)\n");
        break;
      }
      if (exp == null) {
        msg.append("  [").append(id).append("] not in golden file (new corpus case?)\n");
      } else if (act == null) {
        msg.append("  [").append(id).append("] in golden file but not in corpus\n");
      } else {
        msg.append("  [").append(id).append("] ").append(firstDifference(exp, act)).append('\n');
      }
    }
    if (reported == 0) {
      msg.append("  (header differs)\n");
    }
    msg.append("If the change is intended, regenerate with GOSEN_GOLDEN_UPDATE=true (see GoldenTokenizationTest javadoc).");
    fail(msg.toString());
  }

  private static Analyzer newAnalyzer(final String dictionaryDir, final boolean tokenizeUnknownKatakana) {
    return new Analyzer() {
      @Override
      protected TokenStreamComponents createComponents(String field) {
        Tokenizer tokenizer = new GosenTokenizer(null, dictionaryDir, tokenizeUnknownKatakana);
        return new TokenStreamComponents(tokenizer, tokenizer);
      }
    };
  }

  private static String header(String dictionaryName, boolean tokenizeUnknownKatakana) {
    return "# lucene-gosen golden tokenization output. GENERATED FILE - do not edit by hand.\n"
        + "# Regenerate: GOSEN_GOLDEN_UPDATE=true ./gradlew :gosen-lucene:test --tests '"
        + GoldenTokenizationTest.class.getName() + "' --rerun\n"
        + "# dictionary: " + dictionaryName + "\n"
        + "# tokenizeUnknownKatakana: " + tokenizeUnknownKatakana + "\n"
        + "# columns: index, surface, startOffset, endOffset, partOfSpeech, basicForm,"
        + " conjugationalType, conjugationalForm, readings, pronunciations, cost, sentenceStart\n"
        + "# notation: <null> = null, [a,b] = list, strings escaped with \\t \\n \\r \\\\ \\uXXXX\n"
        + "\n";
  }

  /** Renders the output for one corpus case. Ends with a newline. */
  private static String renderCase(Analyzer analyzer, String id, String text) throws IOException {
    StringBuilder sb = new StringBuilder();
    sb.append(CASE_PREFIX).append(id).append('\n');
    // The input line is informational only (the corpus is the source of truth),
    // so very long inputs are abbreviated to keep the file readable.
    String input = escape(text);
    if (input.length() > MAX_INPUT_DISPLAY) {
      input = input.substring(0, MAX_INPUT_DISPLAY) + "... (" + text.length() + " chars)";
    }
    sb.append("input: ").append(input).append('\n');

    List<String> rows = new ArrayList<>();
    int finalOffset;
    try (TokenStream ts = analyzer.tokenStream("golden", text)) {
      CharTermAttribute term = ts.addAttribute(CharTermAttribute.class);
      OffsetAttribute offset = ts.addAttribute(OffsetAttribute.class);
      PartOfSpeechAttribute pos = ts.addAttribute(PartOfSpeechAttribute.class);
      BasicFormAttribute basic = ts.addAttribute(BasicFormAttribute.class);
      ConjugationAttribute conj = ts.addAttribute(ConjugationAttribute.class);
      ReadingsAttribute readings = ts.addAttribute(ReadingsAttribute.class);
      PronunciationsAttribute pron = ts.addAttribute(PronunciationsAttribute.class);
      CostAttribute cost = ts.addAttribute(CostAttribute.class);
      SentenceStartAttribute sentence = ts.addAttribute(SentenceStartAttribute.class);

      ts.reset();
      int i = 0;
      while (ts.incrementToken()) {
        rows.add(String.join("\t",
            Integer.toString(i++),
            escape(term.toString()),
            Integer.toString(offset.startOffset()),
            Integer.toString(offset.endOffset()),
            escape(pos.getPartOfSpeech()),
            escape(basic.getBasicForm()),
            escape(conj.getConjugationalType()),
            escape(conj.getConjugationalForm()),
            list(readings.getReadings()),
            list(pron.getPronunciations()),
            Integer.toString(cost.getCost()),
            sentence.getSentenceStart() ? "S" : "-"));
      }
      ts.end();
      finalOffset = offset.endOffset();
    }

    sb.append("finalOffset: ").append(finalOffset).append('\n');
    sb.append("tokens: ").append(rows.size()).append('\n');
    for (String row : rows) {
      sb.append(row).append('\n');
    }
    return sb.toString();
  }

  private static String list(List<String> values) {
    if (values == null) {
      return "<null>";
    }
    StringBuilder sb = new StringBuilder("[");
    for (int i = 0; i < values.size(); i++) {
      if (i > 0) {
        sb.append(',');
      }
      sb.append(escape(values.get(i)));
    }
    return sb.append(']').toString();
  }

  /** Escapes a value so that it fits on one tab separated line. */
  static String escape(String s) {
    if (s == null) {
      return "<null>";
    }
    StringBuilder sb = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '\\': sb.append("\\\\"); break;
        case '\t': sb.append("\\t"); break;
        case '\n': sb.append("\\n"); break;
        case '\r': sb.append("\\r"); break;
        default:
          if (Character.isISOControl(c) || Character.isSurrogate(c) && !isPairedSurrogate(s, i)
              || c == ',' || c == '[' || c == ']' || c == '\u3000' || c == '\u00a0'
              || c == '\u2028' || c == '\u2029') {
            sb.append(String.format("\\u%04X", (int) c));
          } else {
            sb.append(c);
          }
      }
    }
    return sb.toString();
  }

  private static boolean isPairedSurrogate(String s, int i) {
    char c = s.charAt(i);
    if (Character.isHighSurrogate(c)) {
      return i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1));
    }
    return i > 0 && Character.isHighSurrogate(s.charAt(i - 1));
  }

  /**
   * Loads the corpus: one case per line, {@code id<TAB>text}. Blank lines and lines
   * starting with '#' are ignored. The text supports the escapes {@code \t \n \r \\ \}uXXXX}
   * and {@code ${repeat:N:text}} for long inputs.
   */
  static Map<String, String> loadCorpus(Path file) throws IOException {
    Map<String, String> corpus = new LinkedHashMap<>();
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    for (int n = 0; n < lines.size(); n++) {
      String line = lines.get(n);
      if (line.isEmpty() || line.startsWith("#")) {
        continue;
      }
      int tab = line.indexOf('\t');
      if (tab <= 0) {
        throw new IllegalArgumentException(file + ":" + (n + 1) + ": expected 'id<TAB>text'");
      }
      String id = line.substring(0, tab);
      if (!id.matches("[A-Za-z0-9._-]+")) {
        throw new IllegalArgumentException(file + ":" + (n + 1) + ": invalid case id '" + id + "'");
      }
      if (corpus.put(id, expandRepeats(line.substring(tab + 1))) != null) {
        throw new IllegalArgumentException(file + ":" + (n + 1) + ": duplicate case id '" + id + "'");
      }
    }
    return corpus;
  }

  private static String expandRepeats(String raw) {
    Matcher m = REPEAT.matcher(raw);
    StringBuilder sb = new StringBuilder();
    int last = 0;
    while (m.find()) {
      sb.append(unescape(raw.substring(last, m.start())));
      String unit = unescape(m.group(2));
      int count = Integer.parseInt(m.group(1));
      for (int i = 0; i < count; i++) {
        sb.append(unit);
      }
      last = m.end();
    }
    sb.append(unescape(raw.substring(last)));
    return sb.toString();
  }

  static String unescape(String s) {
    StringBuilder sb = new StringBuilder(s.length());
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c != '\\') {
        sb.append(c);
        continue;
      }
      if (i + 1 >= s.length()) {
        throw new IllegalArgumentException("Trailing backslash (escape it as \\\\) in: " + s);
      }
      char next = s.charAt(++i);
      switch (next) {
        case 't': sb.append('\t'); break;
        case 'n': sb.append('\n'); break;
        case 'r': sb.append('\r'); break;
        case '\\': sb.append('\\'); break;
        case 'u': {
          String hex = s.substring(i + 1, Math.min(i + 5, s.length()));
          if (hex.length() < 4 || !hex.matches("[0-9A-Fa-f]{4}")) {
            throw new IllegalArgumentException(
                "Invalid \\u escape (expected 4 hex digits) '\\u" + hex + "' in: " + s);
          }
          sb.append((char) Integer.parseInt(hex, 16));
          i += 4;
          break;
        }
        default:
          throw new IllegalArgumentException("Unknown escape \\" + next + " in: " + s);
      }
    }
    return sb.toString();
  }

  /** Splits a golden file into case id to case text (same shape as {@link #renderCase}). */
  private static Map<String, String> splitCases(String text) {
    Map<String, String> cases = new LinkedHashMap<>();
    String id = null;
    StringBuilder current = null;
    for (String line : text.split("\n", -1)) {
      if (line.startsWith(CASE_PREFIX)) {
        if (id != null) {
          cases.put(id, current.toString());
        }
        id = line.substring(CASE_PREFIX.length());
        current = new StringBuilder();
      }
      if (id != null) {
        current.append(line).append('\n');
      }
    }
    if (id != null) {
      cases.put(id, current.toString());
    }
    // renderCase() output ends with '\n' and cases are joined with '\n',
    // so each case in the file is followed by one empty line: normalize it away.
    for (Map.Entry<String, String> e : cases.entrySet()) {
      String v = e.getValue();
      while (v.endsWith("\n\n")) {
        v = v.substring(0, v.length() - 1);
      }
      e.setValue(v);
    }
    return cases;
  }

  private static String firstDifference(String expected, String actual) {
    String[] exp = expected.split("\n", -1);
    String[] act = actual.split("\n", -1);
    for (int i = 0; i < Math.max(exp.length, act.length); i++) {
      String e = i < exp.length ? exp[i] : "<missing>";
      String a = i < act.length ? act[i] : "<missing>";
      if (!e.equals(a)) {
        return "line " + i + " of case:\n      expected: " + e + "\n      actual:   " + a;
      }
    }
    return "(no line difference)";
  }

  private static List<String> union(Iterable<String> a, Iterable<String> b) {
    List<String> ids = new ArrayList<>();
    for (String id : a) {
      ids.add(id);
    }
    for (String id : b) {
      if (!ids.contains(id)) {
        ids.add(id);
      }
    }
    return ids;
  }

  private static Path writeActual(String dictionaryName, boolean tokenizeUnknownKatakana, String text)
      throws IOException {
    Path file = ACTUAL_DIR.resolve(dictionaryName).resolve(goldenFileName(tokenizeUnknownKatakana));
    Files.createDirectories(file.getParent());
    Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    return file;
  }
}

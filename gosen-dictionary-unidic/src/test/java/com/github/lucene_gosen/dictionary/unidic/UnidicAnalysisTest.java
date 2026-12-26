package com.github.lucene_gosen.dictionary.unidic;

import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.dictionary.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.Assert.*;

/** Loader, unknown words and analysis with a small generated dictionary. */
public class UnidicAnalysisTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  private Path built;
  private UnidicDictionary dictionary;

  /** IDs 1 to 4; 3 and 4 have equal costs. All costs are 0 except 1 -> 2 (-70). */
  @Before public void build() throws IOException {
    Path p = temporary.newFolder().toPath();
    Files.createDirectory(p.resolve("license"));
    Files.writeString(p.resolve("license/BSD"), "BSD\n");
    Files.writeString(p.resolve("license/COPYING"), "COPYING\n");
    Files.writeString(p.resolve("README.md"), "README\n");
    Files.writeString(p.resolve("dicrc"), "cost-factor = 700\n");
    Files.writeString(p.resolve("char.def"), """
        # name invoke group length
        DEFAULT  0 1 0  # comment
        SPACE    0 1 0
        KANJI    0 0 2
        ALPHA    1 1 0
        KATAKANA 1 1 3
        NUMBER   0 1 0
        0x0020 SPACE
        0x0041..0x005A ALPHA
        0x0061..0x007A ALPHA
        0x30A1..0x30FF KATAKANA
        0x4E00..0x9FA5 KANJI
        0x4E00 NUMBER KANJI
        0x4E8C NUMBER KANJI
        """);
    Files.writeString(p.resolve("unk.def"), """
        DEFAULT,1,1,3000,補助記号,一般,*,*,*,*
        SPACE,1,1,3000,補助記号,空白,*,*,*,*
        KANJI,1,1,5000,名詞,普通名詞,一般,*,*,*
        KANJI,1,1,6000,名詞,固有名詞,一般,*,*,*
        ALPHA,1,1,4000,名詞,普通名詞,一般,*,*,*
        KATAKANA,1,1,4000,名詞,普通名詞,一般,*,*,*
        NUMBER,1,1,4000,名詞,数詞,*,*,*,*
        """);
    Files.writeString(p.resolve("feature.def"), "BIGRAM A:%L[0]/%R[0]\n");
    String ids = "0 BOS/EOS\n1 N\n2 V\n3 X\n4 Y\n";
    Files.writeString(p.resolve("right-id.def"), ids);
    Files.writeString(p.resolve("left-id.def"), ids);
    Files.writeString(p.resolve("model.def"), "0.1\tA:N/V\n");
    var matrix = ByteBuffer.allocate(4 + 2 * 25).order(ByteOrder.LITTLE_ENDIAN);
    matrix.putShort((short) 5).putShort((short) 5);
    for (int l = 0; l < 5; l++) for (int r = 0; r < 5; r++) matrix.putShort((short) (r == 1 && l == 2 ? -70 : 0));
    Files.write(p.resolve("matrix.bin"), matrix.array());
    Files.writeString(p.resolve("lex.csv"),
        row("走ら", 2, 100, "動詞,一般,*,*,五段-ラ行,未然形-一般", "ハシル", "走る", "ハシラ", "走る", "ハシラ")
        + row("これ", 1, 100, "代名詞,*,*,*,*,*", "コレ", "此れ", "コレ", "これ", "コレ")
        + row("これ", 1, 100, "感動詞,一般,*,*,*,*", "コレ", "これ-second", "コレ", "これ", "コレ")
        + row("。", 1, 100, "補助記号,句点,*,*,*,*", "*", "。", "*", "。", "*")
        + row("テスト", 1, 100, "名詞,普通名詞,サ変可能,*,*,*", "テスト", "テスト-test", "テスト", "テスト", "テスト")
        + row("a", 1, 9000, "記号,文字,*,*,*,*", "エー", "Ａ", "エー", "a", "エー"));
    built = temporary.newFolder().toPath();
    UnidicBuilder.build(p, built, "fixture");
    dictionary = UnidicDictionaryLoader.fromDirectory(built).load();
  }
  private static String row(String surface, int id, int cost, String pos, String lForm, String lemma,
      String pron, String orthBase, String kana) {
    String[] f = new String[29]; Arrays.fill(f, "*");
    System.arraycopy(pos.split(","), 0, f, 0, 6);
    f[6] = lForm; f[7] = lemma; f[8] = surface; f[9] = pron; f[10] = orthBase; f[20] = kana;
    return surface + "," + id + "," + id + "," + cost + "," + String.join(",", f) + "\n";
  }
  private static List<Token> tokens(UnidicDictionary dictionary, String text, boolean split) {
    return new TextTokenizer(new UnidicTokenizer(dictionary, split)).tokenize(text);
  }
  private String surfaces(String text, boolean split) {
    return tokens(dictionary, text, split).stream().map(Token::getSurface).collect(Collectors.joining("/"));
  }
  /** Lengths of the candidates at the start of the text, in lookup order. */
  private List<Integer> lengths(String text, boolean split) {
    var iterator = new Sentence(text).iterator();
    assertTrue(iterator.hasNextOrigin());
    iterator.nextOrigin();
    return new UnidicTokenizer(dictionary, split).lookup(iterator, text.toCharArray()).stream().map(Candidate::length).toList();
  }

  @Test public void morphemesCarryUnidicFeatures() {
    var tokens = tokens(dictionary, "これ走ら。", false);
    assertEquals(new Morpheme("代名詞", "*", "*", "これ", List.of("コレ"), List.of("コレ"), null,
        "此れ", "これ", "コレ", "コレ", "コレ"), tokens.get(0).getMorpheme());
    assertEquals(new Morpheme("動詞-一般", "五段-ラ行", "未然形-一般", "走る", List.of("ハシラ"), List.of("ハシラ"), null,
        "走る", "走る", "ハシル", "ハシラ", "ハシラ"), tokens.get(1).getMorpheme());
    // "*" means no value: no reading rather than a reading "*".
    assertEquals(new Morpheme("補助記号-句点", "*", "*", "。", List.of(), List.of(), null, "。", "。", "", "", ""),
        tokens.get(2).getMorpheme());
    // Accumulated: word costs, and the connection cost -70 between これ and 走ら.
    assertEquals(List.of(100, 130, 230), tokens.stream().map(Token::getCost).toList());
  }
  @Test public void unknownWordsHaveNoLexicalFeatures() {
    assertEquals(new Morpheme("名詞-普通名詞-一般", "*", "*", "*", List.of(), List.of(), null),
        tokens(dictionary, "Lucene", false).get(0).getMorpheme());
  }
  @Test public void unknownWordCandidatesFollowCharDef() {
    assertEquals(List.of(1, 1, 2, 2), lengths("山川海", false));      // no group, up to 2; two templates
    assertEquals(List.of(3), lengths("abc.", false).subList(1, 2));   // known a, then the group
    assertEquals(List.of(4, 1, 2, 3), lengths("アイウエ", false));     // group, then 1 to 3
    assertEquals(List.of(2, 1), lengths("アイ", false));               // the group is not repeated
    assertEquals(List.of(3, 3, 1, 2), lengths("テスト", false));       // known, then the group
    assertEquals(List.of(2), lengths("これは", false).subList(0, 1));
    assertEquals(2, lengths("これは", false).size());                  // no invoke: known words only
  }
  @Test public void groupsFollowTheCategoriesOfNeighbours() {
    // A character with two categories is grouped with a neighbour that has either of them.
    assertEquals(List.of(3), lengths("一二山a", false));
    assertEquals(List.of(1), lengths("一a", false));
  }
  @Test public void groupsAreLimitedLikeMecab() {
    assertEquals(List.of(25, 1, 2, 3), lengths("ア".repeat(25), false));
    assertEquals(List.of(1, 2, 3), lengths("ア".repeat(26), false));
    assertEquals(List.of(25), lengths("Z".repeat(25), false));
    assertEquals(List.of(1), lengths("Z".repeat(26), false));
  }
  @Test public void splitOptionMakesSingleKatakanaWithoutDictionaryWord() {
    assertEquals(List.of(1), lengths("アイウエ", true));
    assertEquals(List.of(3), lengths("テスト", true));
    assertEquals("ア/イ/テスト/ウ", surfaces("アイテストウ", true));
    assertEquals("アイテストウ", surfaces("アイテストウ", false));
    assertEquals("Lucene", surfaces("Lucene", true));
  }
  @Test public void supplementaryCharactersStayWhole() {
    assertEquals(List.of(4), lengths("🍣🍣", false));
    assertEquals("🍣/山", surfaces("🍣山", false));
    assertEquals(List.of(1), lengths("\uD83C", false));
    assertEquals("\uDF63", surfaces("\uDF63", false));
  }
  @Test public void whitespaceAndCarriageReturnAreSkipped() {
    var tokens = tokens(dictionary, " これ\r\n\t走ら\r", false);
    assertEquals("これ/走ら", surfaces(" これ\r\n\t走ら\r", false));
    assertEquals(List.of(1, 6), tokens.stream().map(Token::getStart).toList());
    assertEquals("ab/ab", surfaces("ab\rab", false));
  }
  @Test public void equalCostsPreferTheFirstEntry() {
    assertEquals("此れ", tokens(dictionary, "これ", false).get(0).getMorpheme().getLemma());
  }
  @Test public void readingConstraintUsesTheCategoryOfTheText() throws Exception {
    var sentence = new Sentence("これ山川");
    sentence.setReadingConstraint(new Reading(2, 2, "ヤマカワ"));
    var tokens = new Viterbi(new UnidicTokenizer(dictionary, false)).getBestTokens(sentence, new ArrayList<>());
    assertEquals("山川", tokens.get(1).getSurface());
    assertEquals("名詞-普通名詞-一般", tokens.get(1).getMorpheme().getPartOfSpeech());
    assertEquals(List.of("ヤマカワ"), tokens.get(1).getMorpheme().getReadings());
  }

  @Test public void allSourcesGiveTheSameDictionary() throws Exception {
    Path expanded = temporary.newFolder().toPath();
    UnidicExpander.expand(built, expanded);
    assertEquals(Files.readString(built.resolve("license/BSD")), Files.readString(expanded.resolve("license/BSD")));
    var mapped = UnidicDictionaryLoader.fromDirectory(expanded).load();
    assertTrue(mapped.matrix().isMapped());
    assertFalse(dictionary.matrix().isMapped());

    Path root = temporary.newFolder().toPath(), data = root.resolve("com/github/lucene_gosen/dictionary/unidic/data");
    Files.createDirectories(data);
    try (var files = Files.list(built)) {
      for (Path file : files.filter(Files::isRegularFile).toList()) Files.copy(file, data.resolve(file.getFileName()));
    }
    try (var loader = new URLClassLoader(new URL[]{root.toUri().toURL()}, null)) {
      var resources = UnidicDictionaryLoader.fromClasspath(loader).load();
      short[][] dense = ConnectionCosts.read(UnidicSource.directory(built)).expand();
      for (var d : List.of(dictionary, mapped, resources)) {
        assertEquals("fixture", d.version());
        for (int r = 0; r < 5; r++) for (int l = 0; l < 5; l++) assertEquals(dense[r][l], d.matrix().get(r, l));
        // BOS row, N, and V = X = Y; columns V and the rest.
        assertEquals(3, d.matrix().storedRows());
        assertEquals(2, d.matrix().storedColumns());
        assertEquals(tokens(dictionary, "これ走ら。アイウ山", false), tokens(d, "これ走ら。アイウ山", false));
      }
    }
  }
  @Test public void missingDataIsReported() throws Exception {
    // The ordinary test class path has no data JAR.
    assertThrows(FileNotFoundException.class, () -> UnidicDictionaryLoader.fromClasspath().load());
    assertThrows(IOException.class, () -> UnidicDictionaryLoader.fromDirectory(built.resolve("missing")).load());
  }
  @Test public void expandedMatrixIsValidated() throws Exception {
    Path expanded = temporary.newFolder().toPath();
    UnidicExpander.expand(built, expanded);
    assertThrows(IOException.class, () -> UnidicExpander.expand(built, expanded));
    Path file = expanded.resolve(ConnectionMatrix.FILE);
    byte[] original = Files.readAllBytes(file);
    // magic, build digest, dimensions, row reference, length
    for (int at : new int[]{0, 8, 40, 44, 48, 52, 56}) {
      byte[] bytes = original.clone(); bytes[at] ^= 0x7F;
      Files.write(file, bytes);
      assertThrows("byte " + at, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(expanded).load());
    }
    for (int length : new int[]{10, 60, original.length - 1, original.length + 1}) {
      Files.write(file, Arrays.copyOf(original, length));
      assertThrows("length " + length, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(expanded).load());
    }
  }
  @Test public void invalidDefinitionsAreRejected() throws Exception {
    String chars = Files.readString(built.resolve("char.def")), unk = Files.readString(built.resolve("unk.def"));
    for (String bad : List.of("0x0020 MISSING", "0x0030..0x0020 SPACE", "0x110000 SPACE", "0xZZ SPACE", "0x0020",
        "OTHER 1 1", "OTHER 2 1 0", "OTHER 1 1 -1", "SPACE 0 1 0", "OTHER 0 1 0")) {
      Files.writeString(built.resolve("char.def"), chars + bad + "\n");
      assertThrows(bad, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(built).load());
    }
    assertThrows(IOException.class, () -> new CharacterDefinitions("SPACE 0 1 0\n"));
    Files.writeString(built.resolve("char.def"), chars);
    for (String bad : List.of("DEFAULT,1,1,0,補助記号", "DEFAULT,5,1,0,a,*,*,*,*,*", "DEFAULT,1,5,0,a,*,*,*,*,*", "DEFAULT,1,1,40000,a,*,*,*,*,*")) {
      Files.writeString(built.resolve("unk.def"), unk + bad + "\n");
      assertThrows(bad, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(built).load());
    }
  }

  @Test public void partOfSpeechMapper() {
    var mapper = new UnidicPartOfSpeechMapper();
    var verb = mapper.map("動詞,一般,*,*,五段-ラ行,終止形-一般");
    assertEquals(new PartOfSpeech(List.of("動詞", "一般"), "五段-ラ行", "終止形-一般"), verb);
    assertEquals("動詞-一般", verb.label());
    assertEquals(new PartOfSpeech(List.of("名詞", "固有名詞", "人名", "姓")), mapper.map("名詞,固有名詞,人名,姓"));
    assertEquals("助動詞", mapper.map("助動詞,*,*,*,助動詞-タ,終止形-一般").label());
    assertThrows(IllegalArgumentException.class, () -> mapper.map("名詞"));
  }
  @Test public void defaultStopTags() {
    var tags = UnidicStopTags.getDefault();
    assertTrue(tags.containsAll(List.of("助詞-格助詞", "助動詞", "補助記号-句点", "空白")));
    assertFalse(tags.contains("名詞-普通名詞-一般"));
    assertFalse(tags.contains("動詞-非自立可能"));
    assertThrows(UnsupportedOperationException.class, () -> tags.add("x"));
  }
}

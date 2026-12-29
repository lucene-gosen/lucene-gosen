package com.github.lucene_gosen.dictionary.unidic;

import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.dictionary.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import static org.junit.Assert.*;

/** Loader, unknown words and analysis with a small generated dictionary. */
public class UnidicAnalysisTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  private Path built;
  private UnidicDictionary dictionary;

  @Before public void build() throws IOException {
    built = temporary.newFolder().toPath();
    UnidicTestDictionary.build(temporary.newFolder().toPath(), built);
    dictionary = UnidicDictionaryLoader.fromDirectory(built).load();
  }
  private void assertRejected(String message, Path directory, String name, byte[] contents) throws IOException {
    Path damaged = temporary.newFolder().toPath();
    UnidicTestDictionary.copyWith(directory, damaged, name, contents);
    assertThrows(message, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(damaged).load());
  }
  private static List<Token> tokens(UnidicDictionary dictionary, String text, boolean split) {
    return new TextTokenizer(new UnidicTokenizer(dictionary, split)).tokenize(text);
  }
  private String surfaces(String text, boolean split) {
    return tokens(dictionary, text, split).stream().map(Token::getSurface).collect(Collectors.joining("/"));
  }
  /** Lengths of the candidates at the start of the text, in lookup order. */
  private List<Integer> lengths(String text, boolean split) { return lengths(dictionary, text, split); }
  private static List<Integer> lengths(UnidicDictionary dictionary, String text, boolean split) {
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
  /** A group that is too long is not a candidate, so a fixed length equal to it is not a repetition. */
  @Test public void fixedLengthsBeyondTheGroupingLimit() throws Exception {
    Path directory = temporary.newFolder().toPath();
    String chars = Files.readString(built.resolve("char.def")).replace("KATAKANA 1 1 3", "KATAKANA 1 1 30");
    UnidicTestDictionary.copyWith(built, directory, "char.def", chars.getBytes(StandardCharsets.UTF_8));
    var custom = UnidicDictionaryLoader.fromDirectory(directory).load();
    assertEquals(lengthsUpTo(24, 25), lengths(custom, "ア".repeat(25), false)); // the group, not repeated
    assertEquals(lengthsUpTo(26), lengths(custom, "ア".repeat(26), false));
    assertEquals(lengthsUpTo(30), lengths(custom, "ア".repeat(40), false));
  }
  /** The given first lengths, then 1 to last. */
  private static List<Integer> lengthsUpTo(int last, int... first) {
    var result = new ArrayList<Integer>();
    for (int length : first) result.add(length);
    for (int length = 1; length <= last; length++) result.add(length);
    return result;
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
    assertEquals("*", tokens.get(1).getMorpheme().getConjugationalType());
    assertEquals("*", tokens.get(1).getMorpheme().getConjugationalForm());
  }
  /** "*" is a character of the text here, not a missing value. */
  @Test public void asteriskInText() {
    var tokens = tokens(dictionary, "2*3＊", false);
    assertEquals(List.of("2", "*", "3", "＊"), tokens.stream().map(Token::getSurface).toList());
    assertEquals(new Morpheme("補助記号-一般", "*", "*", "*", List.of(), List.of(), null, "＊", "*", "", "", ""),
        tokens.get(1).getMorpheme());
    // Unknown words: basicForm "*" stands for the surface, and orthBase is empty.
    for (int i : new int[]{0, 2, 3}) {
      assertEquals("*", tokens.get(i).getMorpheme().getBasicForm());
      assertEquals("", tokens.get(i).getMorpheme().getOrthBase());
    }
  }
  @Test public void tokenizerCanBeSharedByThreads() throws Exception {
    var shared = new UnidicTokenizer(dictionary, false);
    var texts = List.of("これ走ら。", "アイウ山川", "2*3 Lucene", "テスト一二山a");
    var expected = texts.stream().map(text -> new TextTokenizer(shared).tokenize(text)).toList();
    int threads = 8;
    var start = new CyclicBarrier(threads);
    try (var executor = Executors.newFixedThreadPool(threads)) {
      var results = new ArrayList<Future<?>>();
      for (int t = 0; t < threads; t++) {
        int first = t;
        results.add(executor.submit(() -> {
          var text = new TextTokenizer(shared);
          start.await(30, TimeUnit.SECONDS);
          for (int i = first; i < first + 2000; i++)
            assertEquals(expected.get(i % texts.size()), text.tokenize(texts.get(i % texts.size())));
          return null;
        }));
      }
      for (var result : results) result.get();
    }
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
    // The output directory is checked before the dictionary is read.
    var e = assertThrows(IOException.class, () -> UnidicExpander.expand(built.resolve("missing"), expanded));
    assertTrue(e.getMessage(), e.getMessage().startsWith("Output directory must be empty"));
    byte[] original = Files.readAllBytes(expanded.resolve(ConnectionMatrix.FILE));
    // magic, build digest, dimensions, row reference, length
    for (int at : new int[]{0, 8, 40, 44, 48, 52, 56}) {
      byte[] bytes = original.clone(); bytes[at] ^= 0x7F;
      assertRejected("byte " + at, expanded, ConnectionMatrix.FILE, bytes);
    }
    for (int length : new int[]{10, 60, original.length - 1, original.length + 1})
      assertRejected("length " + length, expanded, ConnectionMatrix.FILE, Arrays.copyOf(original, length));
  }
  @Test public void invalidDefinitionsAreRejected() throws Exception {
    String chars = Files.readString(built.resolve("char.def")), unk = Files.readString(built.resolve("unk.def"));
    for (String bad : List.of("0x0020 MISSING", "0x0030..0x0020 SPACE", "0x110000 SPACE", "0xZZ SPACE", "0x0020",
        "OTHER 1 1", "OTHER 2 1 0", "OTHER 1 1 -1", "SPACE 0 1 0", "OTHER 0 1 0"))
      assertRejected(bad, built, "char.def", (chars + bad + "\n").getBytes(StandardCharsets.UTF_8));
    assertThrows(IOException.class, () -> new CharacterDefinitions("SPACE 0 1 0\n"));
    for (String bad : List.of("DEFAULT,1,1,0,補助記号", "DEFAULT,5,1,0,a,*,*,*,*,*", "DEFAULT,1,5,0,a,*,*,*,*,*", "DEFAULT,1,1,40000,a,*,*,*,*,*"))
      assertRejected(bad, built, "unk.def", (unk + bad + "\n").getBytes(StandardCharsets.UTF_8));
  }
  @Test public void invalidCharacterCodesAreRejected() throws Exception {
    String category = "DEFAULT 0 1 0\n";
    for (String code : List.of("0x", "0xZZ", "0x0020..0x", "0x100000000")) {
      var e = assertThrows(code, IOException.class, () -> new CharacterDefinitions(category + code + " DEFAULT\n"));
      assertTrue(code, e.getCause() instanceof NumberFormatException);
    }
    for (String code : List.of("0x+0020", "0x-0020", "0x10000", "0x0020..", "0x0020..x", "0x0020..0030"))
      assertThrows(code, IOException.class, () -> new CharacterDefinitions(category + code + " DEFAULT\n"));
    assertEquals("DEFAULT", new CharacterDefinitions(category + "0x0000..0xFFFF DEFAULT\n").get(0xFFFF).name());
  }
  @Test public void atMost31CategoriesAreAccepted() throws Exception {
    var text = new StringBuilder("DEFAULT 0 1 0\n");
    for (int i = 1; i < 31; i++) text.append("C").append(i).append(" 0 1 0\n");
    var characters = new CharacterDefinitions(text + "0x0041 C30\n0x0042 C29 C30\n0x0043 C29\n");
    assertEquals(31, characters.names().size());
    assertEquals("C30", characters.get('A').name());
    assertTrue(characters.get('A').isKindOf(characters.get('B')));
    assertFalse(characters.get('A').isKindOf(characters.get('C')));
    assertThrows(IOException.class, () -> new CharacterDefinitions(text + "C31 0 1 0\n"));
  }

  @Test public void partOfSpeechMapper() {
    var mapper = new UnidicPartOfSpeechMapper();
    var verb = mapper.map("動詞,一般,*,*,五段-ラ行,終止形-一般");
    assertEquals(new PartOfSpeech(List.of("動詞", "一般"), "五段-ラ行", "終止形-一般"), verb);
    assertEquals("動詞-一般", verb.label());
    assertEquals(new PartOfSpeech(List.of("名詞", "固有名詞", "人名", "姓")), mapper.map("名詞,固有名詞,人名,姓"));
    assertEquals("助動詞", mapper.map("助動詞,*,*,*,助動詞-タ,終止形-一般").label());
    // UniDic has no English labels, not even for a label that IPADIC also has.
    assertNull(mapper.map("助動詞,*,*,*,助動詞-タ,終止形-一般").englishLabel());
    for (String columns : List.of("", "名詞", "名詞,固有名詞,人名", "名詞,固有名詞,人名,姓,*", "名詞,固有名詞,人名,姓,*,*,*"))
      assertThrows(columns, IllegalArgumentException.class, () -> mapper.map(columns));
    // No level has a value.
    for (String columns : List.of("*,*,*,*", "*,*,*,*,*,*")) {
      assertEquals(new PartOfSpeech(List.of()), mapper.map(columns));
      assertEquals("", mapper.map(columns).label());
    }
  }
  @Test public void defaultStopTags() {
    var tags = UnidicStopTags.getDefault();
    assertTrue(tags.containsAll(List.of("助詞-格助詞", "助動詞", "補助記号-句点", "空白")));
    assertFalse(tags.contains("名詞-普通名詞-一般"));
    assertFalse(tags.contains("動詞-非自立可能"));
    assertThrows(UnsupportedOperationException.class, () -> tags.add("x"));
  }
}

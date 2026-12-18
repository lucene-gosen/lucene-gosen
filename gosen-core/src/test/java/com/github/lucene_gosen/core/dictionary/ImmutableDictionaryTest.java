package com.github.lucene_gosen.core.dictionary;

import static org.junit.Assert.*;

import com.github.lucene_gosen.core.trie.CharIterator;
import com.github.lucene_gosen.core.trie.TrieBuilder;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.Test;

public class ImmutableDictionaryTest {
  @Test
  public void morphemeCopiesListsAndArrays() {
    String[] readings = {"ヨミ"};
    Morpheme literal = new Morpheme("名詞", "*", "*", "*", readings, readings, null);
    readings[0] = "changed";
    assertEquals(List.of("ヨミ"), literal.getReadings());
    List<String> mutable = new ArrayList<>(List.of("ヨミ"));
    Morpheme record = new Morpheme("名詞", "*", "*", "*", mutable, mutable, null);
    mutable.clear();
    assertEquals(literal, record);
    assertEquals(literal.hashCode(), record.hashCode());
    assertThrows(UnsupportedOperationException.class, () -> record.getReadings().add("x"));
    assertThrows(UnsupportedOperationException.class, () -> record.getPronunciations().clear());
    assertEquals("名詞,*,*,*,*,*,*,ヨミ,ヨミ", record.toString());
    assertNull(new Morpheme().getBasicForm());
    assertTrue(new Morpheme().getReadings().isEmpty());
  }

  @Test
  public void resultsAndMorphemesSurviveInterleavedSearches() throws Exception {
    Dictionary dictionary = dictionary();
    CToken[] first = search(dictionary, "ab");
    assertFalse(first[0].terminator);
    assertFalse(first[1].terminator);
    assertTrue(first[2].terminator);
    CToken[] second = search(dictionary, "a");
    assertNotSame(first, second);
    assertNotSame(first[0], second[0]);
    assertFalse(first[1].terminator);
    first[0].cost = -99;
    assertEquals(7, second[0].cost);
    assertTrue(search(dictionary, "z")[0].terminator);
    Morpheme a = new Morpheme(dictionary, second[0].partOfSpeechIndex);
    Morpheme b = new Morpheme(dictionary, first[1].partOfSpeechIndex);
    assertEquals(List.of("ア"), a.getReadings());
    assertEquals(List.of("イ"), b.getReadings());
    assertEquals("*", a.getBasicForm());
    CToken bos = dictionary.getBOSToken();
    bos.cost = -99;
    assertEquals(0, dictionary.getBOSToken().cost);
  }

  @Test
  public void sharedDictionarySupportsConcurrentReads() throws Exception {
    Dictionary dictionary = dictionary();
    try (var executor = Executors.newFixedThreadPool(4)) {
      List<Callable<Void>> tasks = new ArrayList<>();
      for (int thread = 0; thread < 4; thread++) {
        tasks.add(() -> {
          for (int i = 0; i < 500; i++) {
            CToken[] tokens = search(dictionary, "ab");
            assertEquals(7, tokens[0].cost);
            assertEquals(9, tokens[1].cost);
            assertTrue(tokens[2].terminator);
            assertEquals(List.of("ア"), new Morpheme(dictionary, tokens[0].partOfSpeechIndex).getReadings());
            assertEquals(List.of("イ"), new Morpheme(dictionary, tokens[1].partOfSpeechIndex).getPronunciations());
          }
          return null;
        });
      }
      for (var future : executor.invokeAll(tasks)) future.get();
    }
  }

  @Test
  public void emptyMorphemeToStringAndNullListContract() {
    assertEquals("*,*,*,*,null,null,null,null,null", new Morpheme().toString());
    assertThrows(NullPointerException.class, () ->
        new Morpheme(null, null, null, null, (List<String>) null, List.of(), null));
    assertThrows(NullPointerException.class, () ->
        new Morpheme(null, null, null, null, List.of(), java.util.Arrays.asList((String) null), null));
  }

  @Test
  public void decodesLongStringsAndMultipleNonKatakanaReadings() throws Exception {
    String basic = "基".repeat(513);
    List<String> readings = List.of("よ".repeat(600), "別読み");
    List<String> pronunciations = List.of("は".repeat(700), "別発音");
    Dictionary dictionary = fixture(ByteOrder.BIG_ENDIAN, 0, 1, 1,
        basic, readings, pronunciations, false);
    Morpheme decoded = dictionary.readMorpheme(search(dictionary, "a")[0].partOfSpeechIndex);
    assertEquals(basic, decoded.getBasicForm());
    assertEquals(readings, decoded.getReadings());
    assertEquals(pronunciations, decoded.getPronunciations());
  }

  @Test
  public void decodesLongCompactKatakanaAndDifferentPronunciation() throws Exception {
    Dictionary dictionary = fixture(ByteOrder.BIG_ENDIAN, 0, 1, 1, "",
        List.of("ア".repeat(513)), List.of("イ".repeat(600)), true);
    assertEquals(List.of("ア".repeat(513)), dictionary.readMorpheme(0).getReadings());
    assertEquals(List.of("イ".repeat(600)), dictionary.readMorpheme(0).getPronunciations());
  }

  @Test
  public void decodesZeroReadings() throws Exception {
    Morpheme decoded = fixture(ByteOrder.BIG_ENDIAN, 0, 1, 1, "",
        List.of(), List.of(), true).readMorpheme(0);
    assertEquals("*", decoded.getBasicForm());
    assertTrue(decoded.getReadings().isEmpty());
    assertTrue(decoded.getPronunciations().isEmpty());
  }

  @Test
  public void sizesResultsForHomonymsAndMoreThan255Matches() throws Exception {
    Dictionary dictionary = fixture(ByteOrder.BIG_ENDIAN, 0, 255, 2, "",
        List.of(), List.of(), true);
    CToken[] one = search(dictionary, "a");
    assertEquals(256, one.length);
    assertTrue(one[255].terminator);
    CToken[] exactBoundary = search(fixture(ByteOrder.BIG_ENDIAN, 0, 255, 1, "",
        List.of(), List.of(), true), "ab");
    assertEquals(257, exactBoundary.length);
    assertFalse(exactBoundary[255].terminator);
    assertTrue(exactBoundary[256].terminator);
    CToken[] both = search(dictionary, "ab");
    assertEquals(258, both.length);
    for (int i = 0; i < 257; i++) {
      assertFalse(both[i].terminator);
      assertEquals(i + 10, both[i].cost);
    }
    assertTrue(both[257].terminator);
    assertEquals(1, search(dictionary, "z").length);
  }

  @Test
  public void preservesLittleEndianAndNonzeroBufferPositions() throws Exception {
    for (ByteOrder order : List.of(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
      Dictionary dictionary = fixture(order, 7, 2, 1, "基本",
          List.of("よみ", "べつ"), List.of("はつおん", "べつ"), false);
      assertEquals(10, dictionary.getBOSToken().cost);
      assertEquals(11, dictionary.getEOSToken().cost);
      assertEquals(12, dictionary.getUnknownToken().cost);
      CToken[] tokens = search(dictionary, "ab");
      assertEquals(4, tokens.length);
      assertEquals(12, tokens[2].cost);
      Morpheme decoded = dictionary.readMorpheme(tokens[2].partOfSpeechIndex);
      assertEquals("基本", decoded.getBasicForm());
      assertEquals(List.of("よみ", "べつ"), decoded.getReadings());
      assertEquals(List.of("はつおん", "べつ"), decoded.getPronunciations());
      assertEquals(23, dictionary.getCost(new Node(), new Node(), new Node()));
    }
  }

  private static Dictionary fixture(ByteOrder order, int padding, int firstCount,
      int secondCount, String basic, List<String> readings, List<String> pronunciations,
      boolean compact) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(bytes);
    for (int i = 0; i < 3; i++) DictionaryUtil.writeVInt(out, 0);
    DictionaryUtil.writeVInt(out, basic.length());
    writeChars(out, basic, order);
    DictionaryUtil.writeVInt(out, (readings.size() << 1) | (compact ? 0 : 1));
    for (int i = 0; i < readings.size(); i++) {
      String reading = readings.get(i);
      String pronunciation = pronunciations.get(i);
      boolean different = !reading.equals(pronunciation);
      DictionaryUtil.writeVInt(out, (reading.length() << 1) | (different ? 1 : 0));
      if (compact) DictionaryUtil.writeKatakana(out, reading);
      else writeChars(out, reading, order);
      if (different) {
        DictionaryUtil.writeVInt(out, pronunciation.length());
        if (compact) DictionaryUtil.writeKatakana(out, pronunciation);
        else writeChars(out, pronunciation, order);
      }
    }
    ByteBuffer pos = ByteBuffer.allocate(padding + 2 * bytes.size()).order(order);
    pos.position(padding);
    pos.put(bytes.toByteArray()).put(bytes.toByteArray()).position(padding);
    ByteBuffer tokens = ByteBuffer.allocate(padding + (3 + firstCount + secondCount) * 14).order(order);
    tokens.position(padding);
    for (int i = 0; i < 3 + firstCount + secondCount; i++) {
      tokens.putShort((short) 0).putShort((short) 0).putShort((short) 0)
          .putShort((short) (i < 3 + firstCount ? 1 : 2))
          .putShort((short) (i < 3 ? i + 10 : i + 7)).putInt(bytes.size());
    }
    tokens.position(padding);
    Path trieFile = Files.createTempFile("immutable-boundary", ".trie");
    IntBuffer trie;
    try {
      new TrieBuilder(new String[]{"a", "ab"},
          new int[]{firstCount, (firstCount << 8) | secondCount}, 2).build(trieFile.toString());
      IntBuffer source = ByteBuffer.wrap(Files.readAllBytes(trieFile)).asIntBuffer();
      trie = ByteBuffer.allocate((padding + source.remaining()) * 4).order(order).asIntBuffer();
      trie.position(padding);
      trie.put(source).position(padding);
    } finally {
      Files.deleteIfExists(trieFile);
    }
    ShortBuffer costs = ByteBuffer.allocate((padding + 4) * 2).order(order).asShortBuffer();
    costs.position(padding);
    costs.put(new short[]{1, 1, 1, 23}).position(padding);
    Dictionary dictionary = new Dictionary(costs, pos, tokens, trie,
        new String[]{"名詞"}, new String[]{"*"}, new String[]{"*"});
    assertEquals(padding, costs.position());
    assertEquals(padding, pos.position());
    assertEquals(padding, tokens.position());
    assertEquals(padding, trie.position());
    assertEquals(order, pos.order());
    assertEquals(order, tokens.order());
    return dictionary;
  }

  private static void writeChars(DataOutputStream out, String value, ByteOrder order) throws Exception {
    for (char c : value.toCharArray()) out.writeChar(order == ByteOrder.BIG_ENDIAN ? c : Character.reverseBytes(c));
  }

  private static CToken[] search(Dictionary dictionary, String text) {
    return dictionary.commonPrefixSearch(new CharIterator() {
      private int index;
      public boolean hasNext() { return index < text.length(); }
      public char next() { return text.charAt(index++); }
    });
  }

  private static Dictionary dictionary() throws Exception {
    ByteArrayOutputStream posBytes = new ByteArrayOutputStream();
    DataOutputStream pos = new DataOutputStream(posBytes);
    writeMorpheme(pos, "ア");
    int secondIndex = posBytes.size();
    writeMorpheme(pos, "イ");
    ByteArrayOutputStream tokenBytes = new ByteArrayOutputStream();
    DataOutputStream tokens = new DataOutputStream(tokenBytes);
    for (int i = 0; i < 3; i++) CToken.write(tokens, new CToken());
    CToken a = new CToken();
    a.cost = 7;
    a.length = 1;
    CToken.write(tokens, a);
    CToken b = new CToken();
    b.cost = 9;
    b.length = 2;
    b.partOfSpeechIndex = secondIndex;
    CToken.write(tokens, b);
    Path trie = Files.createTempFile("immutable-dictionary", ".trie");
    IntBuffer trieBuffer;
    try {
      new TrieBuilder(new String[]{"a", "ab"}, new int[]{1, 257}, 2).build(trie.toString());
      trieBuffer = ByteBuffer.wrap(Files.readAllBytes(trie)).asIntBuffer();
    } finally {
      Files.deleteIfExists(trie);
    }
    ByteBuffer posBuffer = ByteBuffer.wrap(posBytes.toByteArray());
    ByteBuffer tokenBuffer = ByteBuffer.wrap(tokenBytes.toByteArray());
    ShortBuffer costs = ShortBuffer.wrap(new short[]{1, 1, 1, 0});
    String[] posIndex = {"名詞"};
    Dictionary dictionary = new Dictionary(costs, posBuffer, tokenBuffer, trieBuffer,
        posIndex, new String[]{"*"}, new String[]{"*"});
    assertEquals(0, costs.position());
    assertEquals(0, tokenBuffer.position());
    posIndex[0] = "changed";
    posBuffer.position(posBuffer.limit());
    tokenBuffer.position(tokenBuffer.limit());
    assertEquals("名詞", new Morpheme(dictionary, 0).getPartOfSpeech());
    return dictionary;
  }

  private static void writeMorpheme(DataOutputStream out, String reading) throws Exception {
    for (int i = 0; i < 4; i++) DictionaryUtil.writeVInt(out, 0);
    DictionaryUtil.writeVInt(out, 2); // One compact katakana reading, same pronunciation.
    DictionaryUtil.writeVInt(out, reading.length() << 1);
    DictionaryUtil.writeKatakana(out, reading);
  }
}

package com.github.lucene_gosen.dictionary.ipadic;
import com.github.lucene_gosen.core.dictionary.*;

import static org.junit.Assert.*;

import com.github.lucene_gosen.dictionary.ipadic.compiler.SenToken;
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
    SenDictionary dictionary = dictionary();
    List<Candidate> first = search(dictionary, "ab");
    assertEquals(2, first.size());
    List<Candidate> second = search(dictionary, "a");
    assertNotSame(first, second);
    assertEquals(2, first.size());
    assertEquals(7, second.get(0).dictionaryCost());
    assertTrue(search(dictionary, "z").isEmpty());
    Morpheme a = second.get(0).morpheme();
    Morpheme b = first.get(1).morpheme();
    assertEquals(List.of("ア"), a.getReadings());
    assertEquals(List.of("イ"), b.getReadings());
    assertEquals("*", a.getBasicForm());
    assertThrows(UnsupportedOperationException.class, () -> first.clear());
    assertEquals(0, dictionary.getBOSToken().dictionaryCost());
  }

  @Test
  public void sharedDictionarySupportsConcurrentReads() throws Exception {
    SenDictionary dictionary = dictionary();
    try (var executor = Executors.newFixedThreadPool(4)) {
      List<Callable<Void>> tasks = new ArrayList<>();
      for (int thread = 0; thread < 4; thread++) {
        tasks.add(() -> {
          for (int i = 0; i < 500; i++) {
            List<Candidate> tokens = search(dictionary, "ab");
            assertEquals(7, tokens.get(0).dictionaryCost());
            assertEquals(9, tokens.get(1).dictionaryCost());
            assertEquals(2, tokens.size());
            assertEquals(List.of("ア"), tokens.get(0).morpheme().getReadings());
            assertEquals(List.of("イ"), tokens.get(1).morpheme().getPronunciations());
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
    SenDictionary dictionary = fixture(ByteOrder.BIG_ENDIAN, 0, 1, 1,
        basic, readings, pronunciations, false);
    Morpheme decoded = search(dictionary, "a").get(0).morpheme();
    assertEquals(basic, decoded.getBasicForm());
    assertEquals(readings, decoded.getReadings());
    assertEquals(pronunciations, decoded.getPronunciations());
  }

  @Test
  public void decodesLongCompactKatakanaAndDifferentPronunciation() throws Exception {
    SenDictionary dictionary = fixture(ByteOrder.BIG_ENDIAN, 0, 1, 1, "",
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
    SenDictionary dictionary = fixture(ByteOrder.BIG_ENDIAN, 0, 255, 2, "",
        List.of(), List.of(), true);
    List<Candidate> one = search(dictionary, "a");
    assertEquals(255, one.size());
    List<Candidate> exactBoundary = search(fixture(ByteOrder.BIG_ENDIAN, 0, 255, 1, "",
        List.of(), List.of(), true), "ab");
    assertEquals(256, exactBoundary.size());
    List<Candidate> both = search(dictionary, "ab");
    assertEquals(257, both.size());
    for (int i = 0; i < 257; i++) {
      assertEquals(i + 10, both.get(i).dictionaryCost());
    }
    assertTrue(search(dictionary, "z").isEmpty());
  }

  @Test
  public void preservesLittleEndianAndNonzeroBufferPositions() throws Exception {
    for (ByteOrder order : List.of(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
      SenDictionary dictionary = fixture(order, 7, 2, 1, "基本",
          List.of("よみ", "べつ"), List.of("はつおん", "べつ"), false);
      assertEquals(10, dictionary.getBOSToken().dictionaryCost());
      assertEquals(11, dictionary.getEOSToken().dictionaryCost());
      assertEquals(12, dictionary.getUnknownToken().dictionaryCost());
      List<Candidate> tokens = search(dictionary, "ab");
      assertEquals(3, tokens.size());
      assertEquals(12, tokens.get(2).dictionaryCost());
      Morpheme decoded = tokens.get(2).morpheme();
      assertEquals("基本", decoded.getBasicForm());
      assertEquals(List.of("よみ", "べつ"), decoded.getReadings());
      assertEquals(List.of("はつおん", "べつ"), decoded.getPronunciations());
      Candidate empty = new Candidate(null, (short) 0, (short) 0, (short) 0, (short) 0, 0, 0, 0);
      assertEquals(23, dictionary.getCost(empty, empty, empty));
    }
  }

  private static SenDictionary fixture(ByteOrder order, int padding, int firstCount,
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
    SenDictionary dictionary = new com.github.lucene_gosen.dictionary.ipadic.SenDictionary(costs, pos, tokens, trie,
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

  private static List<Candidate> search(SenDictionary dictionary, String text) {
    return dictionary.commonPrefixSearch(new CharIterator() {
      private int index;
      public boolean hasNext() { return index < text.length(); }
      public char next() { return text.charAt(index++); }
    });
  }

  private static SenDictionary dictionary() throws Exception {
    ByteArrayOutputStream posBytes = new ByteArrayOutputStream();
    DataOutputStream pos = new DataOutputStream(posBytes);
    writeMorpheme(pos, "ア");
    int secondIndex = posBytes.size();
    writeMorpheme(pos, "イ");
    ByteArrayOutputStream tokenBytes = new ByteArrayOutputStream();
    DataOutputStream tokens = new DataOutputStream(tokenBytes);
    for (int i = 0; i < 3; i++) SenToken.write(tokens, new SenToken());
    SenToken a = new SenToken();
    a.cost = 7;
    a.length = 1;
    SenToken.write(tokens, a);
    SenToken b = new SenToken();
    b.cost = 9;
    b.length = 2;
    b.partOfSpeechIndex = secondIndex;
    SenToken.write(tokens, b);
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
    SenDictionary dictionary = new com.github.lucene_gosen.dictionary.ipadic.SenDictionary(costs, posBuffer, tokenBuffer, trieBuffer,
        posIndex, new String[]{"*"}, new String[]{"*"});
    assertEquals(0, costs.position());
    assertEquals(0, tokenBuffer.position());
    posIndex[0] = "changed";
    posBuffer.position(posBuffer.limit());
    tokenBuffer.position(tokenBuffer.limit());
    assertEquals("名詞", dictionary.readMorpheme(0).getPartOfSpeech());
    return dictionary;
  }

  private static void writeMorpheme(DataOutputStream out, String reading) throws Exception {
    for (int i = 0; i < 4; i++) DictionaryUtil.writeVInt(out, 0);
    DictionaryUtil.writeVInt(out, 2); // One compact katakana reading, same pronunciation.
    DictionaryUtil.writeVInt(out, reading.length() << 1);
    DictionaryUtil.writeKatakana(out, reading);
  }
}

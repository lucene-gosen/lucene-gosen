package com.github.lucene_gosen.core.dictionary;

import static org.junit.Assert.*;

import com.github.lucene_gosen.core.trie.CharIterator;
import com.github.lucene_gosen.core.trie.TrieBuilder;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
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

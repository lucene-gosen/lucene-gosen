package com.github.lucene_gosen.core.dictionary;

import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.dictionary.spi.DictionaryLoader;
import com.github.lucene_gosen.core.dictionary.spi.PartOfSpeechMapper;
import com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer;
import com.github.lucene_gosen.core.trie.CharIterator;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Proves the core can analyze an opened dictionary with no Sen storage. */
public class DictionarySpiTest {
  @Test
  public void openedInMemoryDictionarySupportsTextAndReader() throws Exception {
    PartOfSpeechMapper mapper = source -> new PartOfSpeech(List.of("名詞", source));
    Morpheme morpheme = new Morpheme(mapper.map("一般").label(), "*", "*", "字",
        List.of("ジ"), List.of("ジ"), null);
    Candidate boundary = new Candidate(null, (short) 0, (short) 0, (short) 0,
        (short) 0, 0, 0, 0);
    DictionaryLoader loader = () -> new Dictionary() {
      public Candidate getBOSToken() { return boundary; }
      public Candidate getEOSToken() { return boundary; }
      public Candidate getUnknownToken() { return boundary; }
      public int getCost(Candidate previous, Candidate left, Candidate right) {
        return right.dictionaryCost();
      }
      public List<Candidate> commonPrefixSearch(CharIterator iterator) {
        if (!iterator.hasNext() || iterator.next() != '字') return List.of();
        return List.of(new Candidate(morpheme, (short) 0, (short) 0, (short) 0,
            (short) 7, 0, 1, 1));
      }
    };
    Dictionary dictionary = loader.load();
    TextTokenizer tokenizer = new TextTokenizer(new JapaneseTokenizer(dictionary, "未知語", false));
    List<Token> text = tokenizer.tokenize("字字");
    assertEquals(2, text.size());
    assertEquals(List.of("字", "字"), text.stream().map(Token::surface).toList());
    assertEquals(List.of(7, 14), text.stream().map(Token::cost).toList());
    assertEquals(morpheme, text.get(0).morpheme());
    var cursor = tokenizer.tokenize(new StringReader("字字"));
    List<Token> streamed = new ArrayList<>();
    for (Token token; (token = cursor.next()) != null;) streamed.add(token);
    assertEquals(text, streamed);
    assertEquals(2, cursor.end());
  }

  @Test
  public void posHierarchyOwnsItsLevels() {
    List<String> levels = new ArrayList<>(List.of("名詞", "一般"));
    PartOfSpeech pos = new PartOfSpeech(levels);
    levels.clear();
    assertEquals("名詞-一般", pos.label());
    assertThrows(UnsupportedOperationException.class, () -> pos.levels().clear());
    assertThrows(NullPointerException.class, () -> new PartOfSpeech(null));
  }
}

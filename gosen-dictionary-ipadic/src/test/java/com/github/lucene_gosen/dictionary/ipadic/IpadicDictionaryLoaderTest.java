package com.github.lucene_gosen.dictionary.ipadic;

import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.dictionary.spi.DictionaryLoader;
import com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.*;

public class IpadicDictionaryLoaderTest {
  @Test
  public void bothDictionarySourcesOpenThroughSpi() throws Exception {
    for (String source : new String[]{"ipadic", "naist-chasen"}) {
      DictionaryLoader loader = new IpadicDictionaryLoader("dictionary/" + source
          + "/compiled-dictionaries/com/github/lucene_gosen/dictionary/ipadic");
      Dictionary dictionary = loader.load();
      TextTokenizer tokenizer = new TextTokenizer(new JapaneseTokenizer(dictionary, "未知語", false));
      assertFalse(tokenizer.tokenize("東京都に行きました。").isEmpty());
      assertEquals(tokenizer.tokenize("東京都"),
          SenFactory.getTextTokenizer("dictionary/" + source
              + "/compiled-dictionaries/com/github/lucene_gosen/dictionary/ipadic", false)
              .tokenize("東京都"));
    }
  }

  @Test
  public void posMappingPreservesAllLegacyLabels() throws Exception {
    var properties = new java.util.Properties();
    try (var stream = IpadicDictionaryLoader.class.getResourceAsStream("pos-translations.properties")) {
      assertNotNull(stream);
      properties.load(new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
    }
    var mapper = new IpadicPartOfSpeechMapper();
    assertEquals(89, properties.size());
    for (String label : properties.stringPropertyNames()) assertEquals(label, mapper.map(label).label());
    assertEquals(java.util.List.of("名詞", "固有名詞", "地域", "一般"),
        mapper.map("名詞-固有名詞-地域-一般").levels());
    assertEquals("未知語", mapper.map("未知語").label());
  }

  @Test
  public void missingAndTruncatedSourcesReportIoFailure() throws Exception {
    Path directory = Files.createTempDirectory("gosen-loader");
    try {
      DictionaryLoader loader = new IpadicDictionaryLoader(directory.toString());
      assertThrows(IOException.class, loader::load);
      try (var header = new DataOutputStream(Files.newOutputStream(directory.resolve("header.sen")))) {
        header.writeInt(8);
      }
      Files.write(directory.resolve("connectionCost.sen"), new byte[2]);
      assertThrows(java.io.EOFException.class, loader::load);
    } finally {
      Files.deleteIfExists(directory.resolve("header.sen"));
      Files.deleteIfExists(directory.resolve("connectionCost.sen"));
      Files.delete(directory);
    }
  }
}

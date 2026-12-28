package com.github.lucene_gosen.dictionary.ipadic;

import com.github.lucene_gosen.core.TextTokenizer;
import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.dictionary.spi.DictionaryLoader;
import com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer;
import java.io.DataOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class IpadicDictionaryLoaderTest {
  @Test
  public void missingClasspathDictionariesReportIoFailure() throws Exception {
    // The adapter's normal test classpath contains no compiled .sen resources.
    assertNull(IpadicDictionaryLoader.class.getResource("header.sen"));
    for (String directory : new String[]{null, "   "}) {
      FileNotFoundException missing = assertThrows(FileNotFoundException.class,
          () -> new IpadicDictionaryLoader(directory).load());
      assertTrue(missing.getMessage().contains("header.sen"));
      UncheckedIOException wrapped = assertThrows(UncheckedIOException.class,
          () -> SenFactory.getTextTokenizer(directory, false));
      assertTrue(wrapped.getCause() instanceof FileNotFoundException);
      assertEquals(missing.getMessage(), wrapped.getCause().getMessage());
    }
  }

  @Test
  public void classpathDictionariesLoadAndTokenizeForNullAndBlankDirectories() throws Exception {
    String text = "東京都に行きました。";
    String dictionaryPath = "dictionary/ipadic/compiled-dictionaries/";
    List<?> expected = SenFactory.getTextTokenizer(dictionaryPath
        + "com/github/lucene_gosen/dictionary/ipadic", false).tokenize(text);
    assertFalse(expected.isEmpty());
    // The platform parent cannot supply application classes. This loader defines
    // the adapter itself, so Class.getResourceAsStream sees its dictionary URL.
    // A normal parent-first child of the test loader would not achieve this.
    URL[] urls = {
        IpadicDictionaryLoader.class.getProtectionDomain().getCodeSource().getLocation(),
        // The POS resources of the module; Gradle has them in a separate directory here.
        Path.of(IpadicDictionaryLoader.class.getResource("pos-translations.properties").toURI())
            .resolve("../../../../../..").normalize().toUri().toURL(),
        Dictionary.class.getProtectionDomain().getCodeSource().getLocation(),
        Path.of(dictionaryPath).toUri().toURL()
    };
    try (URLClassLoader isolated = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
      Class<?> loaderClass = isolated.loadClass(IpadicDictionaryLoader.class.getName());
      Class<?> factoryClass = isolated.loadClass(SenFactory.class.getName());
      Class<?> dictionaryClass = isolated.loadClass(Dictionary.class.getName());
      Class<?> tokenizerClass = isolated.loadClass(JapaneseTokenizer.class.getName());
      Class<?> tokenizerInterface = isolated.loadClass(
          "com.github.lucene_gosen.core.dictionary.Tokenizer");
      Class<?> textTokenizerClass = isolated.loadClass(TextTokenizer.class.getName());
      assertSame(isolated, loaderClass.getClassLoader());
      assertNotNull(loaderClass.getResource("header.sen"));
      Object previous = null;
      for (String directory : new String[]{null, "   "}) {
        Object loader = loaderClass.getConstructor(String.class).newInstance(directory);
        Object dictionary = loaderClass.getMethod("load").invoke(loader);
        Object tokenizer = tokenizerClass.getConstructor(dictionaryClass, String.class, boolean.class)
            .newInstance(dictionary, "未知語", false);
        Object direct = textTokenizerClass.getConstructor(tokenizerInterface).newInstance(tokenizer);
        assertTokenization(expected, text, textTokenizerClass, direct);
        Object factoryTokenizer = factoryClass.getMethod("getTextTokenizer", String.class, boolean.class)
            .invoke(null, directory, false);
        assertTokenization(expected, text, textTokenizerClass, factoryTokenizer);
        if (previous != null) assertNotSame(previous, factoryTokenizer);
        previous = factoryTokenizer;
      }
      // Both inputs must use the same normalized dictionary cache key.
      var cacheField = factoryClass.getDeclaredField("dictionaries");
      cacheField.setAccessible(true);
      Map<?, ?> cache = (Map<?, ?>) cacheField.get(null);
      assertEquals(1, cache.size());
      assertTrue(cache.containsKey(""));
    }
  }

  /** The .sen files are visible only to a child of the loader that has this module. */
  @Test
  public void dictionaryInChildClassLoader() throws Exception {
    String dictionaryPath = "dictionary/ipadic/compiled-dictionaries/";
    String text = "東京都に行きました。";
    URL[] urls = {Path.of(dictionaryPath).toUri().toURL()};
    try (URLClassLoader child = new URLClassLoader(urls, IpadicDictionaryLoader.class.getClassLoader())) {
      Dictionary dictionary = IpadicDictionaryLoader.fromClasspath(child).load();
      assertEquals(SenFactory.getTextTokenizer(dictionaryPath
              + "com/github/lucene_gosen/dictionary/ipadic", false).tokenize(text),
          new TextTokenizer(new JapaneseTokenizer(dictionary, "未知語", false)).tokenize(text));
    }
    assertThrows(FileNotFoundException.class, () -> IpadicDictionaryLoader.fromClasspath().load());
    assertThrows(NullPointerException.class, () -> IpadicDictionaryLoader.fromClasspath(null));
  }

  private static void assertTokenization(List<?> expected, String text,
      Class<?> tokenizerClass, Object tokenizer) throws Exception {
    List<?> actual = (List<?>) tokenizerClass.getMethod("tokenize", CharSequence.class).invoke(tokenizer, text);
    // Compare values across loaders; Token.equals cannot accept the other loader's class.
    assertEquals(expected.size(), actual.size());
    for (int i = 0; i < expected.size(); i++) {
      Object expectedToken = expected.get(i);
      Object actualToken = actual.get(i);
      for (String accessor : new String[]{"surface", "cost", "start", "length", "sentenceStart"}) {
        assertEquals(accessor, expectedToken.getClass().getMethod(accessor).invoke(expectedToken),
            actualToken.getClass().getMethod(accessor).invoke(actualToken));
      }
      Object expectedMorpheme = expectedToken.getClass().getMethod("morpheme").invoke(expectedToken);
      Object actualMorpheme = actualToken.getClass().getMethod("morpheme").invoke(actualToken);
      for (String accessor : new String[]{"partOfSpeech", "conjugationalType", "conjugationalForm",
          "basicForm", "readings", "pronunciations", "additionalInformation"}) {
        assertEquals(accessor, expectedMorpheme.getClass().getMethod(accessor).invoke(expectedMorpheme),
            actualMorpheme.getClass().getMethod(accessor).invoke(actualMorpheme));
      }
    }
  }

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

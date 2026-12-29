package com.github.lucene_gosen.lucene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.github.lucene_gosen.core.SenTestUtil;
import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.filter.stream.CompositeTokenFilter;
import com.github.lucene_gosen.core.tokenizers.ja.JapaneseTokenizer;
import com.github.lucene_gosen.dictionary.ipadic.IpadicDictionaryLoader;
import com.github.lucene_gosen.dictionary.ipadic.IpadicPartOfSpeechMapper;
import com.github.lucene_gosen.dictionary.ipadic.SenFactory;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.core.StopFilter;
import org.junit.Test;

/**
 * Analysis and display labels when the dictionary is in a class loader that gosen-lucene cannot
 * see, as with plugins of a search server:
 *
 * <pre>
 * platform - libraries (Lucene, gosen-core, gosen-lucene) - dictionary (IPADIC module and data) - application
 * </pre>
 *
 * The loaders use the class path entries of this test, so no JAR has to be built.
 */
public class ClassLoaderIsolationTest {
  private static final String RESOURCES = "com/github/lucene_gosen/dictionary/ipadic/";

  /** The application. It is compiled normally but runs in the isolated loaders. */
  public static final class Application implements Supplier<List<String>> {
    @Override
    public List<String> get() {
      try {
        Dictionary dictionary = new IpadicDictionaryLoader(null).load();
        JapaneseTokenizer tokenizer = new JapaneseTokenizer(dictionary,
            new IpadicPartOfSpeechMapper().map(SenFactory.unknownPOS), false);
        return reflect(new GosenTokenizer(numbers(), tokenizer),
            new GosenAnalyzer(CharArraySet.EMPTY_SET, Set.of(), CharArraySet.EMPTY_SET, tokenizer));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    static CompositeTokenFilter numbers() throws IOException {
      CompositeTokenFilter filter = new CompositeTokenFilter();
      filter.readRules(new BufferedReader(new StringReader("名詞-数 名詞-数")));
      return filter;
    }

    /** All reflected attributes of each token, first of the tokenizer and then of the analyzer. */
    static List<String> reflect(GosenTokenizer tokenizer, GosenAnalyzer analyzer) throws IOException {
      String text = "東京でxyzを１２冊買った。";
      List<String> result = new ArrayList<>();
      tokenizer.setReader(new StringReader(text));
      try (tokenizer; analyzer; TokenStream analyzed = analyzer.tokenStream("f", text)) {
        for (TokenStream stream : List.of(tokenizer, analyzed)) {
          stream.reset();
          while (stream.incrementToken()) {
            StringBuilder token = new StringBuilder();
            stream.reflectWith((type, key, value) -> token.append(key).append('=').append(value).append(';'));
            result.add(token.toString());
          }
          stream.end();
        }
      }
      return result;
    }
  }

  @Test
  public void dictionaryOnlyInChildOfLucene() throws Exception {
    URL[] libraries = {location(Analyzer.class), location(StopFilter.class), location(Dictionary.class),
        location(GosenTokenizer.class)};
    URL[] dictionary = {location(IpadicDictionaryLoader.class),
        root(IpadicPartOfSpeechMapper.class, "pos-translations.properties"),
        Path.of("dictionary/ipadic/compiled-dictionaries/").toUri().toURL()};
    try (URLClassLoader parent = new URLClassLoader(libraries, ClassLoader.getPlatformClassLoader());
        URLClassLoader child = new URLClassLoader(dictionary, parent);
        URLClassLoader application = new URLClassLoader(new URL[] {location(Application.class)}, child)) {
      // Check the arrangement itself.
      assertSame(parent, application.loadClass(GosenTokenizer.class.getName()).getClassLoader());
      assertSame(child, application.loadClass(IpadicDictionaryLoader.class.getName()).getClassLoader());
      assertThrows(ClassNotFoundException.class, () -> parent.loadClass(IpadicDictionaryLoader.class.getName()));
      assertNull(parent.getResource(RESOURCES + "pos-translations.properties"));
      assertNull(parent.getResource(RESOURCES + "header.sen"));

      Class<?> type = application.loadClass(Application.class.getName());
      assertSame(application, type.getClassLoader());
      List<?> actual = (List<?>) ((Supplier<?>) type.getConstructor().newInstance()).get();

      // The same as with one class loader, through the usual entry point.
      assertEquals(Application.reflect(new GosenTokenizer(Application.numbers(), SenTestUtil.IPADIC_DIR, false),
          new GosenAnalyzer(CharArraySet.EMPTY_SET, Set.of(), CharArraySet.EMPTY_SET, SenTestUtil.IPADIC_DIR)), actual);
      String all = actual.toString();
      for (String label : List.of("noun-proper-place-misc", "unknown", "noun-numeric", "verb-main", "symbol-period")) {
        assertTrue(label + " in " + all, all.contains("partOfSpeech (en)=" + label + ";"));
      }
    }
  }

  private static URL location(Class<?> type) {
    return type.getProtectionDomain().getCodeSource().getLocation();
  }

  /** Class path entry of a resource. An IDE has classes and resources in separate directories. */
  private static URL root(Class<?> owner, String name) throws IOException {
    String url = owner.getResource(name).toString();
    url = url.substring(0, url.length() - (RESOURCES + name).length());
    return Path.of(java.net.URI.create(url.startsWith("jar:") ? url.substring(4, url.length() - 2) : url)).toUri().toURL();
  }
}

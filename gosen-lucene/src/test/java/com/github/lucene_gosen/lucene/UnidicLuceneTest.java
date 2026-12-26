package com.github.lucene_gosen.lucene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.github.lucene_gosen.core.dictionary.Sentence;
import com.github.lucene_gosen.core.dictionary.Token;
import com.github.lucene_gosen.core.dictionary.Tokenizer;
import com.github.lucene_gosen.core.filter.StreamFilter;
import com.github.lucene_gosen.dictionary.unidic.UnidicDictionaryLoader;
import com.github.lucene_gosen.dictionary.unidic.UnidicStopTags;
import com.github.lucene_gosen.dictionary.unidic.UnidicTestDictionary;
import com.github.lucene_gosen.dictionary.unidic.UnidicTokenizer;
import com.github.lucene_gosen.lucene.tokenAttributes.BasicFormAttribute;

import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The Lucene classes with an opened UniDic dictionary (small and generated). */
public class UnidicLuceneTest {
  @ClassRule
  public static final TemporaryFolder TEMPORARY = new TemporaryFolder();
  private static Tokenizer tokenizer;

  @BeforeClass
  public static void load() throws IOException {
    Path built = TEMPORARY.newFolder().toPath();
    UnidicTestDictionary.build(TEMPORARY.newFolder().toPath(), built);
    tokenizer = new UnidicTokenizer(UnidicDictionaryLoader.fromDirectory(built).load(), false);
  }

  /** Term, start and end offset, and basic form of each token. */
  private static List<String> tokens(TokenStream stream) throws IOException {
    CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
    OffsetAttribute offset = stream.addAttribute(OffsetAttribute.class);
    BasicFormAttribute basic = stream.addAttribute(BasicFormAttribute.class);
    List<String> result = new ArrayList<>();
    stream.reset();
    while (stream.incrementToken()) {
      result.add(term + " " + offset.startOffset() + "-" + offset.endOffset() + " " + basic.getBasicForm());
    }
    stream.end();
    return result;
  }

  private static GosenAnalyzer analyzer() {
    return new GosenAnalyzer(CharArraySet.EMPTY_SET, UnidicStopTags.getDefault(), CharArraySet.EMPTY_SET, tokenizer);
  }

  /** Marks the first character as ignored and removes periods. */
  private static final class TestFilter implements StreamFilter {
    @Override
    public void preProcess(Sentence sentence) {
      sentence.setBreakingIgnoreSpan(0, (short) 1);
    }

    @Override
    public List<Token> postProcess(List<Token> tokens) {
      return tokens.stream().filter(token -> !token.getSurface().equals("。")).toList();
    }
  }

  @Test
  public void streamFilterIsApplied() throws IOException {
    List<GosenTokenizer> streams = List.of(
        new GosenTokenizer(new TestFilter(), tokenizer),
        new GosenTokenizer(TokenStream.DEFAULT_TOKEN_ATTRIBUTE_FACTORY, new TestFilter(), tokenizer));
    for (GosenTokenizer stream : streams) {
      try (stream) {
        stream.setReader(new StringReader("xこれ走ら。"));
        assertEquals(List.of("これ 1-3 これ", "走ら 3-5 走る"), tokens(stream));
      }
    }
    try (GosenTokenizer stream = new GosenTokenizer(null, tokenizer)) {
      stream.setReader(new StringReader("これ走ら。"));
      assertEquals(List.of("これ 0-2 これ", "走ら 2-4 走る", "。 4-5 。"), tokens(stream));
    }
  }

  @Test
  public void nullTokenizerIsRejected() {
    Tokenizer none = null;
    for (var constructor : List.<org.junit.function.ThrowingRunnable>of(
        () -> new GosenTokenizer(null, none),
        () -> new GosenTokenizer(TokenStream.DEFAULT_TOKEN_ATTRIBUTE_FACTORY, null, none),
        () -> new GosenAnalyzer(CharArraySet.EMPTY_SET, UnidicStopTags.getDefault(), CharArraySet.EMPTY_SET, none))) {
      assertEquals("tokenizer", assertThrows(NullPointerException.class, constructor).getMessage());
    }
  }

  /** The term is kept both for the word "*" and for unknown words, whose basic form is "*". */
  @Test
  public void asteriskInTextIsKept() throws IOException {
    GosenTokenizer source = new GosenTokenizer(null, tokenizer);
    try (TokenStream stream = new GosenBasicFormFilter(source)) {
      source.setReader(new StringReader("2*3走ら"));
      assertEquals(List.of("2 0-1 *", "* 1-2 *", "3 2-3 *", "走る 3-5 走る"), tokens(stream));
    }
  }

  @Test
  public void analyzerCanBeSharedByThreads() throws Exception {
    List<String> texts = List.of("これ走ら。", "アイウ山川", "2*3 Lucene", "テスト一二山a");
    int threads = 8;
    CyclicBarrier start = new CyclicBarrier(threads);
    try (GosenAnalyzer analyzer = analyzer();
        GosenAnalyzer single = analyzer();
        ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      List<List<String>> expected = new ArrayList<>();
      for (String text : texts) {
        try (TokenStream stream = single.tokenStream("f", text)) {
          expected.add(tokens(stream));
        }
      }
      assertEquals(List.of("これ 0-2 これ", "走る 2-4 走る"), expected.get(0));
      List<Future<?>> results = new ArrayList<>();
      for (int t = 0; t < threads; t++) {
        int first = t;
        results.add(executor.submit(() -> {
          start.await(30, TimeUnit.SECONDS);
          for (int i = first; i < first + 2000; i++) {
            try (TokenStream stream = analyzer.tokenStream("f", texts.get(i % texts.size()))) {
              assertEquals(expected.get(i % texts.size()), tokens(stream));
            }
          }
          return null;
        }));
      }
      for (Future<?> result : results) result.get();
    }
  }
}

package com.github.lucene_gosen.dictionary.ipadic;

import com.github.lucene_gosen.core.dictionary.PartOfSpeech;
import com.github.lucene_gosen.core.dictionary.spi.PartOfSpeechMapper;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

/** Lossless mapping of IPADIC and NAIST-Chasen hierarchical POS labels. */
public final class IpadicPartOfSpeechMapper implements PartOfSpeechMapper {
  /**
   * Keeps all levels of the label and adds its English label from
   * {@code pos-translations.properties}.
   *
   * @param source IPADIC or NAIST-Chasen label
   * @return the part of speech; {@link PartOfSpeech#englishLabel()} is null for a label that
   *     is not in the resource
   */
  @Override
  public PartOfSpeech map(String source) {
    return new PartOfSpeech(List.of(source.split("-", -1)), "*", "*",
        EnglishLabels.ENTRIES.getProperty(source));
  }

  /**
   * Relates a label to the UniDic hierarchy, down to the deepest level that is known
   * from the label alone. The table is {@code unidic-pos.tsv}; it also has the reason
   * for each partial or missing entry. Analysis results do not use it.
   *
   * <p>Four results are provisional: they are the main category, but some words with the
   * label belong to another one. The return value does not show this, and these entries may
   * change:
   * <ul>
   *   <li>{@code 助動詞} gives 助動詞; some uses of ない are 形容詞-非自立可能
   *   <li>{@code 動詞-接尾} gives 助動詞; がる is 接尾辞-動詞的
   *   <li>{@code 接頭詞-数接続} gives 接頭辞; some words are 副詞 or 名詞
   *   <li>{@code 名詞-非自立-副詞可能} gives 名詞-普通名詞; some words are 助詞 or 接尾辞
   * </ul>
   *
   * @param source IPADIC or NAIST-Chasen label, for example {@code 名詞-サ変接続}
   * @return the UniDic category, possibly only its upper levels or provisional; empty if
   *     the label is unknown or no counterpart has been chosen. It has no English label.
   */
  public Optional<PartOfSpeech> mapToUnidic(String source) {
    return Optional.ofNullable(UnidicTable.ENTRIES.get(source));
  }

  private static InputStream open(String resource) throws IOException {
    // Through this class, so that the module may be in any class loader.
    InputStream in = IpadicPartOfSpeechMapper.class.getResourceAsStream(resource);
    if (in == null) throw new FileNotFoundException("IPADIC POS resource not found: " + resource);
    return in;
  }

  private static final class EnglishLabels {
    static final Properties ENTRIES = new Properties();
    static {
      try (var in = new InputStreamReader(open("pos-translations.properties"), StandardCharsets.UTF_8)) {
        ENTRIES.load(in);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  private static final class UnidicTable {
    private static final String RESOURCE = "unidic-pos.tsv";
    static final Map<String, PartOfSpeech> ENTRIES = new HashMap<>();
    static {
      try (var in = new BufferedReader(new InputStreamReader(open(RESOURCE), StandardCharsets.UTF_8))) {
        for (String line; (line = in.readLine()) != null;) {
          if (line.isEmpty() || line.startsWith("#")) continue;
          String[] fields = line.split("\t", -1);
          if (!fields[1].isEmpty()) ENTRIES.put(fields[0], new PartOfSpeech(List.of(fields[1].split("-"))));
        }
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }
}

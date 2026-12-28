package com.github.lucene_gosen.lucene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.DataInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.github.lucene_gosen.core.SenTestUtil;
import com.github.lucene_gosen.core.dictionary.PartOfSpeech;
import com.github.lucene_gosen.dictionary.ipadic.IpadicPartOfSpeechMapper;
import com.github.lucene_gosen.dictionary.unidic.UnidicStopTags;
import org.junit.Test;

/** The table from IPADIC to UniDic categories, checked against both sets of labels. */
public class IpadicToUnidicPartOfSpeechTest {
  private final IpadicPartOfSpeechMapper mapper = new IpadicPartOfSpeechMapper();

  private static List<String> lines(Class<?> owner, String name) throws IOException {
    try (InputStream in = owner.getResourceAsStream(name)) {
      return List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\r?\n"));
    }
  }

  private static Map<String, String[]> table() throws IOException {
    Map<String, String[]> rows = new TreeMap<>();
    for (String line : lines(IpadicPartOfSpeechMapper.class, "unidic-pos.tsv")) {
      if (!line.startsWith("#")) {
        assertEquals(line, null, rows.put(line.split("\t")[0], line.split("\t", -1)));
      }
    }
    return rows;
  }

  /** A repackaged JAR without the resource: the error names the missing file. */
  @Test
  public void missingResourcesAreNamed() throws Exception {
    Map<String, String> owners = Map.of(
        IpadicPartOfSpeechMapper.class.getName() + "$UnidicTable", "unidic-pos.tsv",
        IpadicPartOfSpeechMapper.class.getName() + "$EnglishLabels", "pos-translations.properties",
        UnidicStopTags.class.getName(), "stoptags_unidic.txt");
    URL[] urls = {codeSource(PartOfSpeech.class), codeSource(IpadicPartOfSpeechMapper.class), codeSource(UnidicStopTags.class)};
    try (URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader()) {
      @Override
      public URL getResource(String name) {
        return owners.values().stream().anyMatch(name::endsWith) ? null : super.getResource(name);
      }
    }) {
      for (Map.Entry<String, String> owner : owners.entrySet()) {
        Throwable cause = assertThrows(ExceptionInInitializerError.class,
            () -> Class.forName(owner.getKey(), true, loader)).getCause();
        assertTrue(String.valueOf(cause), cause instanceof UncheckedIOException);
        assertTrue(String.valueOf(cause.getCause()), cause.getCause() instanceof FileNotFoundException);
        assertTrue(cause.getCause().getMessage(), cause.getCause().getMessage().contains(owner.getValue()));
      }
    }
  }

  private static URL codeSource(Class<?> type) {
    return type.getProtectionDomain().getCodeSource().getLocation();
  }

  @Test
  public void everyIpadicLabelIsListed() throws IOException {
    Set<String> listed = table().keySet();
    for (String directory : List.of(SenTestUtil.IPADIC_DIR, SenTestUtil.NAIST_CHASEN_DIR)) {
      try (DataInputStream in = new DataInputStream(Files.newInputStream(Path.of(directory, "posIndex.sen")))) {
        for (int n = in.readChar(); n > 0; n--) {
          String label = in.readUTF();
          assertTrue(label, listed.contains(label));
          // The lossless mapping used for analysis is not affected by the table.
          assertEquals(label, mapper.map(label).label());
        }
      }
    }
  }

  @Test
  public void targetsAreUnidicCategories() throws IOException {
    Set<String> categories = new HashSet<>(), leaves = new HashSet<>();
    for (String line : lines(UnidicStopTags.class, "stoptags_unidic.txt")) {
      if (!line.matches("#?[^# ]+")) continue;
      String label = line.replace("#", "");
      leaves.add(label);
      for (int i = label.indexOf('-'); i > 0; i = label.indexOf('-', i + 1)) categories.add(label.substring(0, i));
      categories.add(label);
    }
    for (String[] row : table().values()) {
      String name = String.join(" ", row);
      switch (row[2]) {
        case "undecided" -> {
          assertTrue(name, row[1].isEmpty() && !row[3].isEmpty());
          assertTrue(name, mapper.mapToUnidic(row[0]).isEmpty());
        }
        case "exact", "coarse", "provisional" -> {
          assertTrue(name, categories.contains(row[1]));
          assertEquals(name, row[1], mapper.mapToUnidic(row[0]).orElseThrow().label());
          if (row[2].equals("exact")) assertTrue(name, leaves.contains(row[1]));
          else assertFalse(name, row.length < 4);
        }
        default -> throw new AssertionError(name);
      }
    }
  }

  @Test
  public void examples() {
    assertEquals(new PartOfSpeech(List.of("名詞", "普通名詞", "サ変可能")),
        mapper.mapToUnidic("名詞-サ変接続").orElseThrow());
    assertEquals("動詞", mapper.mapToUnidic("動詞-自立").orElseThrow().label());
    assertTrue(mapper.mapToUnidic("名詞-形容動詞語幹").isEmpty());
    assertTrue(mapper.mapToUnidic("no such label").isEmpty());
  }
}

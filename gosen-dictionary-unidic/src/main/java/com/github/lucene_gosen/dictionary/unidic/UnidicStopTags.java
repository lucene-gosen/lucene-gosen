package com.github.lucene_gosen.dictionary.unidic;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Default part-of-speech stop tags for UniDic. */
public final class UnidicStopTags {
  private static final String RESOURCE = "stoptags_unidic.txt";
  private static final Set<String> DEFAULT = read();

  /** The active tags of {@code stoptags_unidic.txt} in this package.
   * @return immutable set of part-of-speech labels
   */
  public static Set<String> getDefault() { return DEFAULT; }

  private static Set<String> read() {
    try (var in = UnidicStopTags.class.getResourceAsStream(RESOURCE)) {
      if (in == null) throw new FileNotFoundException("UniDic stop tags resource not found: " + RESOURCE);
      var tags = new LinkedHashSet<String>();
      for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\r?\n"))
        if (!line.isBlank() && !line.startsWith("#")) tags.add(line.strip());
      return Collections.unmodifiableSet(tags);
    } catch (IOException e) { throw new UncheckedIOException(e); }
  }
  private UnidicStopTags() {}
}

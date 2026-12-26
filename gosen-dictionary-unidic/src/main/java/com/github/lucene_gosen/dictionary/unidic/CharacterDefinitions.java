package com.github.lucene_gosen.dictionary.unidic;

import java.io.IOException;
import java.util.*;

/** Internal char.def model with the semantics of MeCab 0.996. */
final class CharacterDefinitions {
  /** Category of a character. The settings are those of the first category listed
   * for the character; types is the set of all of them.
   */
  record Category(String name, boolean invoke, boolean group, int length, int types) {
    boolean isKindOf(Category other) { return (types & other.types) != 0; }
  }
  private final Category[] table = new Category[0x10000];
  private final Set<String> names;

  CharacterDefinitions(String text) throws IOException {
    var categories = new LinkedHashMap<String, Category>();
    record Range(int low, int high, List<String> names) {}
    var ranges = new ArrayList<Range>();
    for (String raw : text.split("\r?\n")) {
      int comment = raw.indexOf('#');
      String line = (comment < 0 ? raw : raw.substring(0, comment)).strip();
      if (line.isEmpty()) continue;
      String[] fields = line.split("\\s+");
      if (fields[0].startsWith("0x")) {
        if (fields.length < 2) throw new IOException("Invalid char.def range: " + raw);
        String[] bounds = fields[0].split("\\.\\.", -1);
        int low = codeUnit(bounds[0]), high = bounds.length == 1 ? low : codeUnit(bounds[1]);
        if (bounds.length > 2 || low > high) throw new IOException("Invalid char.def range: " + raw);
        ranges.add(new Range(low, high, List.of(fields).subList(1, fields.length)));
      } else {
        if (fields.length != 4 || categories.size() == 31) throw new IOException("Invalid char.def category: " + raw);
        int length = Binary.integer(fields[3]);
        if (length < 0) throw new IOException("Invalid char.def category: " + raw);
        var category = new Category(fields[0], flag(fields[1]), flag(fields[2]), length, 1 << categories.size());
        if (categories.put(fields[0], category) != null) throw new IOException("Duplicate char.def category: " + raw);
      }
    }
    names = Collections.unmodifiableSet(categories.keySet());
    Arrays.fill(table, combine(categories, List.of("DEFAULT")));
    // A later range replaces an earlier one, as in MeCab.
    for (var range : ranges) Arrays.fill(table, range.low, range.high + 1, combine(categories, range.names));
  }
  private static boolean flag(String text) throws IOException {
    int value = Binary.integer(text);
    if (value != 0 && value != 1) throw new IOException("Invalid char.def flag: " + text);
    return value == 1;
  }
  private static int codeUnit(String text) throws IOException {
    // parseInt would accept a sign.
    if (!text.startsWith("0x") || text.startsWith("+", 2) || text.startsWith("-", 2))
      throw new IOException("Invalid char.def code: " + text);
    int value;
    try { value = Integer.parseInt(text.substring(2), 16); }
    catch (NumberFormatException e) { throw new IOException("Invalid char.def code: " + text, e); }
    if (value > 0xFFFF) throw new IOException("Invalid char.def code: " + text);
    return value;
  }
  private static Category combine(Map<String, Category> categories, List<String> names) throws IOException {
    int types = 0;
    for (String name : names) {
      var category = categories.get(name);
      if (category == null) throw new IOException("Undefined char.def category: " + name);
      types |= category.types;
    }
    var first = categories.get(names.get(0));
    return new Category(first.name, first.invoke, first.group, first.length, types);
  }
  Set<String> names() { return names; }
  /** MeCab looks up characters outside the BMP as U+0000. */
  Category get(int codePoint) { return table[codePoint > 0xFFFF ? 0 : codePoint]; }
}

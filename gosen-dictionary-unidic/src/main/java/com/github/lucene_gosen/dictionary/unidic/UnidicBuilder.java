package com.github.lucene_gosen.dictionary.unidic;

import com.github.lucene_gosen.core.trie.TrieBuilder;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Build a versioned UniDic data directory from an extracted full distribution.
 * Format v1 assumes unidic-cwj-202512: 29 feature columns, orth equal to surface,
 * and distribution notices in license/BSD, license/COPYING and README.md.
 */
public final class UnidicBuilder {
  static final List<String> SOURCES = List.of("lex.csv", "matrix.bin", "model.def", "feature.def",
      "dicrc", "left-id.def", "right-id.def", "char.def", "unk.def", "license/BSD", "license/COPYING", "README.md");
  // UniDic CSV feature columns, excluding orth. POS/cType/cForm are grouped separately.
  private static final int[] COLUMNS = {7, 10, 6, 20, 9, 12};

  /** Output must be empty, so a failed build cannot silently mix dictionary versions.
   * @param source extracted full distribution directory
   * @param output empty output directory (created if absent)
   * @param version UniDic version recorded in metadata
   * @throws IOException if source data are invalid, IDs exceed signed short range, or I/O fails
   */
  public static void build(Path source, Path output, String version) throws IOException {
    if (version.isBlank() || version.contains("\n") || version.contains("\r")) throw new IOException("Invalid UniDic version");
    for (String name : SOURCES) if (!Files.isRegularFile(source.resolve(name))) throw new IOException("Missing source: " + name);
    var config = new Properties();
    try (var in = Files.newBufferedReader(source.resolve("dicrc"))) { config.load(in); }
    if (Binary.integer(config.getProperty("cost-factor", "").strip()) != 700)
      throw new IOException("Format v1 requires dicrc cost-factor = 700");
    Files.createDirectories(output);
    try (var files = Files.list(output)) {
      if (files.findAny().isPresent()) throw new IOException("Output directory must be empty: " + output);
    }
    ConnectionCosts connections = ConnectionCosts.build(source);
    connections.write(output);
    lexicon(source, output, connections.leftSize(), connections.rightSize());
    unknown(source, output, connections.leftSize(), connections.rightSize());
    Files.copy(source.resolve("char.def"), output.resolve("char.def"));
    Files.createDirectory(output.resolve("license"));
    for (String name : List.of("BSD", "COPYING")) Files.copy(source.resolve("license/" + name), output.resolve("license/" + name));
    Files.copy(source.resolve("README.md"), output.resolve("license/README.md"));
    try (var out = Binary.output(output, "metadata.bin")) {
      Binary.string(out, version);
      out.writeInt(SOURCES.size());
      for (String name : SOURCES) { Binary.string(out, name); Binary.string(out, sha256(source.resolve(name))); }
    }
  }
  private static int pool(Map<String, Integer> strings, String value) {
    return strings.computeIfAbsent(value, k -> strings.size());
  }
  private static void lexicon(Path source, Path output, int leftSize, int rightSize) throws IOException {
    var strings = new LinkedHashMap<String, Integer>();
    var poses = new LinkedHashMap<List<String>, Integer>();
    var surfaces = new TreeMap<String, List<Integer>>();
    int count = 0;
    try (var entries = Binary.output(output, "entries.bin"); var features = Binary.output(output, "features.bin");
         var in = Files.newBufferedReader(source.resolve("lex.csv"))) {
      entries.writeInt(0); features.writeInt(0);
      String line;
      while ((line = in.readLine()) != null) {
        var row = Binary.csv(line);
        if (row.size() < 25 || row.get(0).isEmpty()) throw new IOException("Invalid lex.csv row " + (count + 1));
        int left = Binary.id(row.get(1)), right = Binary.id(row.get(2));
        if (left >= leftSize || right >= rightSize) throw new IOException("Lexicon ID outside matrix");
        int cost = Binary.integer(row.get(3));
        if (cost < Short.MIN_VALUE || cost > Short.MAX_VALUE) throw new IOException("Lexical cost exceeds short range");
        if (!row.get(0).equals(row.get(12))) throw new IOException("orth differs from surface at row " + (count + 1));
        surfaces.computeIfAbsent(row.get(0), k -> new ArrayList<>()).add(count);
        entries.writeShort(left); entries.writeShort(right); entries.writeShort(cost); entries.writeInt(count);
        var pos = List.copyOf(row.subList(4, 10));
        features.writeInt(poses.computeIfAbsent(pos, k -> poses.size()));
        for (int col : COLUMNS) features.writeInt(pool(strings, row.get(4 + col)));
        count++;
      }
    }
    if (count == 0) throw new IOException("Empty lexicon");
    // Group entries by sorted surface. The aligned feature row is an implicit reference,
    // and each surface only needs a start offset (no per-entry permutation table).
    var rawEntries = ByteBuffer.wrap(Files.readAllBytes(output.resolve("entries.bin")));
    byte[] rawFeatures = Files.readAllBytes(output.resolve("features.bin"));
    try (var entries = Binary.output(output, "entries.bin"); var features = Binary.output(output, "features.bin")) {
      entries.writeInt(count); features.writeInt(count);
      for (var ids : surfaces.values()) for (int id : ids) {
        int at = 12 + id * 10;
        entries.writeShort(rawEntries.getShort(at)); entries.writeShort(rawEntries.getShort(at + 2));
        entries.writeShort(rawEntries.getShort(at + 4));
        features.write(rawFeatures, 12 + id * 28, 28);
      }
    }
    try (var out = Binary.output(output, "strings.bin")) {
      out.writeInt(strings.size());
      for (String value : strings.keySet()) Binary.string(out, value);
    }
    try (var out = Binary.output(output, "pos.bin")) {
      out.writeInt(poses.size());
      for (var pos : poses.keySet()) for (String value : pos) Binary.string(out, value);
    }
    String[] keys = surfaces.keySet().toArray(String[]::new);
    new TrieBuilder(keys, null, keys.length).build(output.resolve("trie.bin").toString());
    try (var out = Binary.output(output, "index.bin")) {
      out.writeInt(keys.length); out.writeInt(count);
      int offset = 0;
      for (var ids : surfaces.values()) { out.writeInt(offset); offset += ids.size(); }
      out.writeInt(offset);
    }
  }
  private static void unknown(Path source, Path output, int leftSize, int rightSize) throws IOException {
    // Preserve all source feature columns for 4-2; unknown definitions have fewer columns than lex.csv.
    for (String line : Files.readAllLines(source.resolve("unk.def"))) {
      if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
      var row = Binary.csv(line);
      if (row.size() < 4 || Binary.id(row.get(1)) >= leftSize || Binary.id(row.get(2)) >= rightSize)
        throw new IOException("Unknown-word ID outside matrix");
      int cost = Binary.integer(row.get(3));
      if (cost < Short.MIN_VALUE || cost > Short.MAX_VALUE) throw new IOException("Unknown lexical cost exceeds short range");
    }
    Files.copy(source.resolve("unk.def"), output.resolve("unk.def"));
  }
  private static String sha256(Path path) throws IOException {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      try (var in = Files.newInputStream(path)) {
        byte[] bytes = new byte[128 * 1024];
        int n;
        while ((n = in.read(bytes)) != -1) digest.update(bytes, 0, n);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
  }
  /** Command-line builder.
   * @param args source directory, output directory, UniDic version
   * @throws IOException if building fails
   */
  public static void main(String[] args) throws IOException {
    if (args.length != 3) throw new IllegalArgumentException("Usage: UnidicBuilder SOURCE OUTPUT UNIDIC_VERSION");
    long start = System.nanoTime();
    build(Path.of(args[0]), Path.of(args[1]), args[2]);
    System.out.printf(Locale.ROOT, "Built UniDic in %.3f s%n", (System.nanoTime() - start) / 1e9);
  }
  private UnidicBuilder() {}
}

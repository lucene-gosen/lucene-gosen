package com.github.lucene_gosen.dictionary.unidic;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Internal format API with no compatibility guarantee.
 * Minimal format reader; deliberately does not implement the analyzer Dictionary SPI.
 */
final class UnidicData {
  /** Lexical entry; featureId is its aligned row in features.bin.
   * @param leftId following-word connection ID
   * @param rightId preceding-word connection ID
   * @param cost lexical cost
   * @param featureId aligned feature row
   */
  record Entry(int leftId, int rightId, short cost, int featureId) {}
  /** Standard retained UniDic features; literal asterisks are preserved.
   * @param partOfSpeech four POS levels
   * @param cType conjugation type
   * @param cForm conjugation form
   * @param lemma lexical lemma, including any English gloss
   * @param orthBase base orthography
   * @param lForm lemma reading
   * @param kana kana reading
   * @param pron pronunciation
   * @param goshu word origin
   */
  record Features(List<String> partOfSpeech, String cType, String cForm, String lemma,
                         String orthBase, String lForm, String kana, String pron, String goshu) {}
  /** Source provenance.
   * @param unidicVersion declared source version
   * @param sourceSha256 immutable source-relative filename to SHA-256 map
   */
  record Metadata(String unidicVersion, Map<String, String> sourceSha256) {}
  /** One matched surface and its homographs.
   * @param endOffset exclusive UTF-16 offset in input text
   * @param entryIds immutable entry IDs in CSV homograph order
   */
  record Match(int endOffset, List<Integer> entryIds) {}
  private final Path directory;
  private final IntBuffer trie;
  private final int[] offsets;
  private final int entryCount;
  private final ByteBuffer entries, features;
  private final String[] strings;
  private final String[][] pos;
  private final Metadata metadata;
  private final ConnectionCosts connections;

  /** Read an entire built dictionary directory into heap memory.
   * @param directory one complete builder output directory
   * @throws IOException if a file is missing, unreadable, or has an unsupported format
   */
  UnidicData(Path directory) throws IOException {
    this.directory = directory;
    try (var in = Binary.input(directory, "metadata.bin")) {
      String version = Binary.string(in);
      int count = in.readInt();
      if (count != UnidicBuilder.SOURCES.size()) throw new IOException("Invalid source hash count");
      var hashes = new LinkedHashMap<String, String>();
      for (int i = 0; i < count; i++) hashes.put(Binary.string(in), Binary.string(in));
      Binary.end(in);
      metadata = new Metadata(version, Collections.unmodifiableMap(hashes));
    }
    long trieSize = Files.size(directory.resolve("trie.bin"));
    if (trieSize == 0 || trieSize % 4 != 0 || trieSize > Integer.MAX_VALUE)
      throw new IOException("Invalid trie size");
    trie = ByteBuffer.wrap(Files.readAllBytes(directory.resolve("trie.bin"))).asIntBuffer();
    try (var in = Binary.input(directory, "index.bin")) {
      int count = in.readInt(), n = in.readInt();
      if (count < 1 || n < count || n > (Integer.MAX_VALUE - 12) / 28
          || count > (Files.size(directory.resolve("index.bin")) - 20) / 4) throw new IOException("Invalid entry index");
      offsets = new int[count + 1]; entryCount = n;
      for (int i = 0; i <= count; i++) offsets[i] = in.readInt();
      if (offsets[0] != 0 || offsets[count] != n) throw new IOException("Invalid entry offsets");
      for (int i = 1; i <= count; i++) if (offsets[i] < offsets[i - 1] || offsets[i] > n) throw new IOException("Invalid entry offsets");
      if (in.read() != -1) throw new IOException("Trailing index data");
    }
    entries = table(directory, "entries.bin", 6, entryCount);
    features = table(directory, "features.bin", 28, entryCount);
    try (var in = Binary.input(directory, "strings.bin")) {
      strings = new String[Binary.count(in, (Files.size(directory.resolve("strings.bin")) - 12) / 4)];
      for (int i = 0; i < strings.length; i++) strings[i] = Binary.string(in);
      Binary.end(in);
    }
    try (var in = Binary.input(directory, "pos.bin")) {
      pos = new String[Binary.count(in, (Files.size(directory.resolve("pos.bin")) - 12) / 24)][6];
      for (var row : pos) for (int i = 0; i < 6; i++) row[i] = Binary.string(in);
      Binary.end(in);
    }
    for (int row = 0; row < entryCount; row++) {
      int at = row * 28;
      int group = features.getInt(at);
      if (group < 0 || group >= pos.length) throw new IOException("Invalid POS reference");
      for (int i = 1; i < 7; i++) {
        int id = features.getInt(at + i * 4);
        if (id < 0 || id >= strings.length) throw new IOException("Invalid string reference");
      }
    }
    connections = ConnectionCosts.read(directory);
  }
  private static ByteBuffer table(Path directory, String name, int width, int count) throws IOException {
    try (var in = Binary.input(directory, name)) {
      if (in.readInt() != count) throw new IOException("Invalid table count: " + name);
      byte[] bytes = in.readAllBytes();
      if (bytes.length != (long) width * count) throw new IOException("Invalid table length: " + name);
      return ByteBuffer.wrap(bytes).asReadOnlyBuffer();
    }
  }
  /** Return immutable source provenance.
   * @return immutable source provenance
   */
  Metadata metadata() { return metadata; }
  /** Return weight-based connection representation.
   * @return weight-based connection representation
   */
  ConnectionCosts connections() { return connections; }
  /** Return number of lexical entries.
   * @return number of lexical entries
   */
  int entryCount() { return entryCount; }
  /** Read the preserved character definitions.
   * @return verbatim UTF-8 character definitions
   * @throws IOException if reading fails
   */
  String characterDefinitions() throws IOException { return Files.readString(directory.resolve("char.def")); }
  /** Read the preserved unknown-word definitions.
   * @return verbatim UTF-8 unknown-word definitions
   * @throws IOException if reading fails
   */
  String unknownDefinitions() throws IOException { return Files.readString(directory.resolve("unk.def")); }
  /** Decode a lexical entry.
   * @param id entry ordinal from a lookup result
   * @return entry IDs, cost, and feature reference
   */
  Entry entry(int id) {
    int p = Objects.checkIndex(id, entryCount()) * 6;
    return new Entry(entries.getShort(p), entries.getShort(p + 2), entries.getShort(p + 4), id);
  }
  /** Decode selected features.
   * @param featureId feature reference from an entry
   * @return immutable selected feature values
   */
  Features features(int featureId) {
    int p = Objects.checkIndex(featureId, entryCount()) * 28;
    var group = pos[features.getInt(p)];
    String[] values = new String[6];
    for (int i = 0; i < 6; i++) values[i] = strings[features.getInt(p + 4 + i * 4)];
    return new Features(List.of(group[0], group[1], group[2], group[3]), group[4], group[5],
        values[0], values[1], values[2], values[3], values[4], values[5]);
  }
  private List<Integer> ids(int key) {
    var result = new ArrayList<Integer>();
    for (int i = offsets[key]; i < offsets[key + 1]; i++) result.add(i);
    return List.copyOf(result);
  }
  /** UTF-16 end offsets, including all homographs in source CSV order.
   * @param text input text
   * @param offset starting UTF-16 offset
   * @return matches in increasing prefix length
   */
  List<Match> commonPrefixes(CharSequence text, int offset) {
    Objects.checkFromToIndex(offset, text.length(), text.length());
    var result = new ArrayList<Match>();
    int base = trie.get(0);
    for (int i = offset; i < text.length(); i++) {
      int node = base + text.charAt(i) + 1;
      if (node < 0 || 2L * node + 1 >= trie.limit() || trie.get(2 * node + 1) != base) break;
      base = trie.get(2 * node);
      if (base < 0 || 2L * base + 1 >= trie.limit()) break;
      int value = trie.get(2 * base);
      if (value < 0 && trie.get(2 * base + 1) == base) result.add(new Match(i + 1, ids(-value - 1)));
    }
    return List.copyOf(result);
  }
  /** Look up an exact surface form.
   * @param surface surface text
   * @return immutable homograph entry IDs, or an empty list
   */
  List<Integer> lookup(String surface) {
    for (var match : commonPrefixes(surface, 0)) if (match.endOffset == surface.length()) return match.entryIds;
    return List.of();
  }
}

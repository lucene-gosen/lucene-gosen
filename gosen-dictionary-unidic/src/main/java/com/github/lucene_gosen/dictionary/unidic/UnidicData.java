package com.github.lucene_gosen.dictionary.unidic;

import java.io.*;
import java.nio.*;
import java.util.*;
import com.github.lucene_gosen.core.trie.CharIterator;
import java.nio.charset.StandardCharsets;

/** Internal format API with no compatibility guarantee.
 * Lexicon, definitions and metadata; {@link UnidicDictionary} adds the analyzer view.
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
  private final String characterDefinitions, unknownDefinitions;
  private final IntBuffer trie;
  private final int[] offsets;
  private final int entryCount;
  private final ByteBuffer entries, features;
  private final String[] strings;
  private final String[][] pos;
  private final Metadata metadata;

  /** Read a built dictionary. Tables of a directory source stay memory-mapped.
   * @param source one complete builder output
   * @throws IOException if a file is missing, unreadable, or has an unsupported format
   */
  UnidicData(UnidicSource source) throws IOException {
    try (var in = Binary.input(source, "metadata.bin")) {
      String version = Binary.string(in);
      int count = in.readInt();
      if (count != UnidicBuilder.SOURCES.size()) throw new IOException("Invalid source hash count");
      var hashes = new LinkedHashMap<String, String>();
      for (int i = 0; i < count; i++) hashes.put(Binary.string(in), Binary.string(in));
      Binary.end(in);
      metadata = new Metadata(version, Collections.unmodifiableMap(hashes));
    }
    var rawTrie = source.table("trie.bin");
    if (rawTrie.limit() == 0 || rawTrie.limit() % 8 != 0) throw new IOException("Invalid trie size");
    trie = rawTrie.asIntBuffer();
    try (var in = Binary.input(source, "index.bin")) {
      int count = in.readInt(), n = in.readInt();
      if (count < 1 || n < count || n > (Integer.MAX_VALUE - 12) / 28
          || count > in.available() / 4) throw new IOException("Invalid entry index");
      offsets = new int[count + 1]; entryCount = n;
      for (int i = 0; i <= count; i++) offsets[i] = in.readInt();
      if (offsets[0] != 0 || offsets[count] != n) throw new IOException("Invalid entry offsets");
      for (int i = 1; i <= count; i++) if (offsets[i] < offsets[i - 1] || offsets[i] > n) throw new IOException("Invalid entry offsets");
      if (in.read() != -1) throw new IOException("Trailing index data");
    }
    entries = table(source, "entries.bin", 6, entryCount);
    features = table(source, "features.bin", 28, entryCount);
    try (var in = Binary.input(source, "strings.bin")) {
      strings = new String[Binary.count(in, in.available() / 4)];
      for (int i = 0; i < strings.length; i++) strings[i] = Binary.string(in);
      Binary.end(in);
    }
    try (var in = Binary.input(source, "pos.bin")) {
      pos = new String[Binary.count(in, in.available() / 24)][6];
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
    checkTrie();
    characterDefinitions = new String(source.bytes("char.def"), StandardCharsets.UTF_8);
    unknownDefinitions = new String(source.bytes("unk.def"), StandardCharsets.UTF_8);
  }
  private static ByteBuffer table(UnidicSource source, String name, int width, int count) throws IOException {
    var table = source.table(name);
    if (table.limit() != 12 + (long) width * count) throw new IOException("Invalid table length: " + name);
    if (table.getInt() != Binary.MAGIC || table.getInt() != Binary.VERSION) throw new IOException("Unsupported UniDic format: " + name);
    if (table.getInt() != count) throw new IOException("Invalid table count: " + name);
    return table.slice().asReadOnlyBuffer();
  }
  /** Check the structure written by TrieBuilder, so that a lookup never leaves the trie or
   * the index: node 0 is the root, a free node is 0/0, and every other node has the base of
   * its parent as check. A node holds its own base, or a surface if it is a terminal.
   */
  private void checkTrie() throws IOException {
    int nodes = trie.limit() / 2;
    var bases = new BitSet(nodes);
    var surfaces = new BitSet(offsets.length - 1);
    for (int node = 0; node < nodes; node++) {
      int value = trie.get(2 * node), check = trie.get(2 * node + 1);
      if (check < 0 || check >= nodes || (node == 0 && check != 0)) throw new IOException("Invalid trie check");
      if (node > 0 && check == 0 && value == 0) continue;
      if (node > 0 && value < 0) {
        int surface = -value - 1;
        if (check != node || surface >= offsets.length - 1 || surfaces.get(surface)) throw new IOException("Invalid trie terminal");
        surfaces.set(surface);
      } else {
        if (value < 1 || value >= nodes || bases.get(value)) throw new IOException(node == 0 ? "Invalid trie root" : "Invalid trie base");
        bases.set(value);
      }
    }
    if (surfaces.cardinality() != offsets.length - 1) throw new IOException("Trie does not cover the entry index");
    for (int node = 1; node < nodes; node++) {
      int check = trie.get(2 * node + 1);
      if (check == 0 ? trie.get(2 * node) != 0 : !bases.get(check)) throw new IOException("Trie node without a parent");
    }
  }
  /** Reject entries that would read outside the connection matrix. */
  void checkConnectionIds(int leftSize, int rightSize) throws IOException {
    for (int id = 0; id < entryCount; id++) {
      int left = entries.getShort(id * 6), right = entries.getShort(id * 6 + 2);
      if (left < 0 || left >= leftSize || right < 0 || right >= rightSize) throw new IOException("Entry ID outside matrix");
    }
  }
  /** Return immutable source provenance.
   * @return immutable source provenance
   */
  Metadata metadata() { return metadata; }
  /** Return number of lexical entries.
   * @return number of lexical entries
   */
  int entryCount() { return entryCount; }
  /** Read the preserved character definitions.
   * @return verbatim UTF-8 character definitions
   */
  String characterDefinitions() { return characterDefinitions; }
  /** Read the preserved unknown-word definitions.
   * @return verbatim UTF-8 unknown-word definitions
   */
  String unknownDefinitions() { return unknownDefinitions; }
  int partOfSpeechCount() { return pos.length; }
  /** POS levels 1-4, cType and cForm of a POS group. */
  List<String> partOfSpeech(int group) { return List.of(pos[group]); }
  /** POS group of a feature row. */
  int partOfSpeechGroup(int featureId) { return features.getInt(Objects.checkIndex(featureId, entryCount) * 28); }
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
  /** UTF-16 end offsets, including all homographs in source CSV order.
   * @param text input text
   * @param offset starting UTF-16 offset
   * @return matches in increasing prefix length
   */
  List<Match> commonPrefixes(CharSequence text, int offset) {
    Objects.checkFromToIndex(offset, text.length(), text.length());
    var result = new ArrayList<Match>();
    prefixes(new CharIterator() {
      int next = offset;
      @Override public boolean hasNext() { return next < text.length(); }
      @Override public char next() { return text.charAt(next++); }
    }, (length, from, to) -> {
      var ids = new ArrayList<Integer>();
      for (int id = from; id < to; id++) ids.add(id);
      result.add(new Match(offset + length, List.copyOf(ids)));
    });
    return List.copyOf(result);
  }
  /** Receives a matched length and its entries, the half-open range [from, to). */
  interface MatchConsumer { void accept(int length, int from, int to); }
  /** Report the surfaces that start at the iterator, in increasing length. */
  void prefixes(CharIterator text, MatchConsumer consumer) {
    int base = trie.get(0);
    for (int length = 1; text.hasNext(); length++) {
      long node = (long) base + text.next() + 1;
      if (node < 0 || 2 * node + 1 >= trie.limit() || trie.get((int) (2 * node + 1)) != base) break;
      base = trie.get((int) (2 * node));
      if (base < 0 || 2L * base + 1 >= trie.limit()) break;
      int value = trie.get(2 * base);
      if (value < 0 && trie.get(2 * base + 1) == base) consumer.accept(length, offsets[-value - 1], offsets[-value]);
    }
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

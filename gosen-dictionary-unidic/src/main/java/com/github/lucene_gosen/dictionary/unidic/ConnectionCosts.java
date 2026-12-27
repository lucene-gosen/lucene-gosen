package com.github.lucene_gosen.dictionary.unidic;

import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntFunction;
import java.util.regex.*;
import java.util.stream.IntStream;

/** Internal format API with no compatibility guarantee.
 * Lossless weight representation. Arguments are preceding right ID, following left ID.
 */
final class ConnectionCosts {
  private final int rightSize, leftSize;
  private final List<Template> templates;
  private final short[] bos;
  private final int lookupSize;
  private static final Pattern FIELD = Pattern.compile("%([LR])(\\??)\\[(\\d+)\\]");

  private record Template(char[] right, char[] left, int[] starts, char[] columns, double[] weights) {}
  private record Projection(char[] ids, Map<String, Integer> keys) {}
  private record SourceTemplate(String name, Projection right, Projection left, TreeMap<Long, Double> weights) {}

  private ConnectionCosts(int rightSize, int leftSize, List<Template> templates, short[] bos) {
    this.rightSize = rightSize; this.leftSize = leftSize; this.templates = templates; this.bos = bos;
    int largest = 0;
    for (var t : templates) for (char id : t.left) largest = Math.max(largest, id);
    lookupSize = largest + 1;
  }
  /** Return number of preceding-word right IDs, including BOS.
   * @return number of preceding-word right IDs, including BOS
   */
  int rightSize() { return rightSize; }
  /** Return number of following-word left IDs, including EOS.
   * @return number of following-word left IDs, including EOS
   */
  int leftSize() { return leftSize; }

  static ConnectionCosts build(Path source) throws IOException {
    // MeCab %L is the preceding node (right-id.def); %R is the following node (left-id.def).
    var right = ids(source.resolve("right-id.def"));
    var left = ids(source.resolve("left-id.def"));
    var sources = new ArrayList<SourceTemplate>();
    var byName = new HashMap<String, List<SourceTemplate>>();
    for (String line : Files.readAllLines(source.resolve("feature.def"))) {
      if (!line.startsWith("BIGRAM")) continue;
      String text = line.substring(6).strip();
      String[] parts = text.split("/", -1);
      if (parts.length != 2 || !parts[0].contains(":")) throw new IOException("Invalid BIGRAM template: " + text);
      String name = parts[0].substring(0, parts[0].indexOf(':'));
      var t = new SourceTemplate(name, project(parts[0], right, 'L'), project(parts[1], left, 'R'), new TreeMap<>());
      sources.add(t);
      byName.computeIfAbsent(name, k -> new ArrayList<>()).add(t);
    }
    if (sources.isEmpty()) throw new IOException("No BIGRAM templates");
    try (var in = Files.newBufferedReader(source.resolve("model.def"))) {
      String line;
      while ((line = in.readLine()) != null) {
        int tab = line.indexOf('\t'), colon = line.indexOf(':', tab + 1);
        if (tab < 0 || colon < 0) continue;
        var matches = byName.get(line.substring(tab + 1, colon));
        if (matches == null) continue;
        String key = line.substring(tab + 1);
        int slash = key.indexOf('/');
        if (slash < 0) throw new IOException("Invalid model key: " + key);
        for (var t : matches) {
          Integer r = t.right.keys.get(key.substring(0, slash));
          Integer l = t.left.keys.get(key.substring(slash + 1));
          if (r != null && l != null) {
            double weight = Binary.decimal(line.substring(0, tab));
            if (!Double.isFinite(weight)) throw new IOException("Non-finite weight");
            if (t.weights.put(((long) r << 32) | l, weight) != null) throw new IOException("Duplicate model key: " + key);
          }
        }
      }
    }
    var templates = new ArrayList<Template>();
    for (var t : sources) {
      int[] starts = new int[t.right.keys.size() + 2];
      char[] columns = new char[t.weights.size()];
      double[] weights = new double[columns.length];
      int index = 0;
      for (var e : t.weights.entrySet()) {
        int r = (int) (e.getKey() >>> 32);
        starts[r + 1]++;
        columns[index] = (char) (long) e.getKey(); weights[index++] = e.getValue();
      }
      for (int i = 1; i < starts.length; i++) starts[i] += starts[i - 1];
      templates.add(new Template(t.right.ids, t.left.ids, starts, columns, weights));
    }
    short[] bos = new short[left.size()];
    try (var ch = FileChannel.open(source.resolve("matrix.bin"))) {
      matrixHeader(ch, right.size(), left.size());
      var cell = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN);
      for (int l = 0; l < bos.length; l++) {
        readFully(ch, cell, 4L + 2L * right.size() * l);
        bos[l] = cell.getShort();
      }
    }
    return new ConnectionCosts(right.size(), left.size(), templates, bos);
  }
  private static List<List<String>> ids(Path path) throws IOException {
    var rows = new ArrayList<List<String>>();
    for (String line : Files.readAllLines(path)) {
      int space = line.indexOf(' ');
      if (space < 0 || Binary.id(line.substring(0, space)) != rows.size()) throw new IOException("Non-contiguous ID table: " + path);
      var fields = new ArrayList<>(Binary.csv(line.substring(space + 1)));
      while (fields.size() < 15) fields.add("*");
      rows.add(fields);
    }
    if (rows.isEmpty()) throw new IOException("Empty ID table: " + path);
    return rows;
  }
  private static Projection project(String template, List<List<String>> rows, char side) throws IOException {
    var keys = new LinkedHashMap<String, Integer>();
    char[] ids = new char[rows.size()];
    for (int i = 0; i < ids.length; i++) {
      var m = FIELD.matcher(template);
      var key = new StringBuilder();
      boolean absent = false;
      while (m.find()) {
        if (m.group(1).charAt(0) != side) throw new IOException("Wrong template side: " + template);
        int column = Binary.integer(m.group(3));
        if (column >= rows.get(i).size()) throw new IOException("Missing template field: " + template);
        String value = rows.get(i).get(column);
        if (!m.group(2).isEmpty() && value.equals("*")) absent = true;
        m.appendReplacement(key, Matcher.quoteReplacement(value));
      }
      m.appendTail(key);
      if (!absent) {
        int id = keys.computeIfAbsent(key.toString(), k -> keys.size() + 1);
        if (id > Character.MAX_VALUE) throw new IOException("Too many projected features");
        ids[i] = (char) id;
      }
    }
    return new Projection(ids, keys);
  }
  private static short cost(double sum) {
    return (short) Math.max(-32767, Math.min(32767, (int) (-700 * sum)));
  }
  /** Expand a single row, preserving template summation order and double precision.
   * @param rightId preceding word's right ID (0 is BOS)
   * @return a new array indexed by following left ID
   */
  short[] expandRow(int rightId) {
    Objects.checkIndex(rightId, rightSize);
    if (rightId == 0) return bos.clone();
    double[] sums = new double[leftSize];
    double[] lookup = new double[lookupSize];
    for (var t : templates) {
      int id = t.right[rightId];
      if (id == 0) continue;
      int begin = t.starts[id], end = t.starts[id + 1];
      if (begin == end) continue;
      for (int i = begin; i < end; i++) lookup[t.columns[i]] = t.weights[i];
      for (int l = 0; l < leftSize; l++) sums[l] += lookup[t.left[l]];
      for (int i = begin; i < end; i++) lookup[t.columns[i]] = 0;
    }
    short[] row = new short[leftSize];
    for (int l = 0; l < leftSize; l++) row[l] = cost(sums[l]);
    return row;
  }
  /** Return a cell without allocating a dense matrix.
   * @param rightId preceding word's right ID
   * @param leftId following word's left ID
   * @return reconstructed connection cost
   */
  short get(int rightId, int leftId) {
    Objects.checkIndex(rightId, rightSize); Objects.checkIndex(leftId, leftSize);
    if (rightId == 0) return bos[leftId];
    double sum = 0;
    for (var t : templates) {
      int id = t.right[rightId], target = t.left[leftId];
      if (id == 0 || target == 0) continue;
      int found = Arrays.binarySearch(t.columns, t.starts[id], t.starts[id + 1], (char) target);
      if (found >= 0) sum += t.weights[found];
    }
    return cost(sum);
  }
  /** Dense rows, used to verify the format. Approximately 1 GiB for CWJ 202512.
   * @return new dense rows indexed by right ID, then left ID
   */
  short[][] expand() {
    short[][] rows = new short[rightSize][];
    IntStream.range(0, rightSize).parallel().forEach(r -> rows[r] = expandRow(r));
    return rows;
  }
  /** Expand without storing equal rows and columns twice. IDs whose weighted
   * features are the same have equal costs, so duplicates are found before expanding.
   * @return matrix with the same cells as {@link #expand()}
   */
  ConnectionMatrix expandShared() {
    // The BOS row is stored separately from the weights, so it is part of a column's
    // identity and is never shared with another row.
    // A feature without any weight adds nothing, exactly like an absent feature (0).
    var weightedLeft = new ArrayList<BitSet>();
    for (var t : templates) {
      var used = new BitSet();
      for (char column : t.columns) used.set(column);
      weightedLeft.add(used);
    }
    char[] columnOf = new char[leftSize], rowOf = new char[rightSize];
    int[] columns = distinct(columnOf, l -> {
      char[] key = new char[templates.size() + 1];
      for (int t = 0; t < templates.size(); t++) {
        char id = templates.get(t).left[l];
        key[t] = weightedLeft.get(t).get(id) ? id : 0;
      }
      key[templates.size()] = (char) bos[l];
      return new String(key);
    });
    int[] rows = distinct(rowOf, r -> {
      if (r == 0) return "";
      char[] key = new char[templates.size()];
      for (int t = 0; t < key.length; t++) {
        var template = templates.get(t);
        char id = template.right[r];
        key[t] = template.starts[id] < template.starts[id + 1] ? id : 0;
      }
      return new String(key);
    });
    short[][] costs = new short[rows.length][];
    IntStream.range(0, rows.length).parallel().forEach(i -> {
      short[] row = expandRow(rows[i]), stored = new short[columns.length];
      for (int c = 0; c < stored.length; c++) stored[c] = row[columns[c]];
      costs[i] = stored;
    });
    return new ConnectionMatrix(rowOf, columnOf, costs);
  }
  /** Fill the group of every ID and return the first ID of each group. */
  private static int[] distinct(char[] groupOf, IntFunction<String> key) {
    var groups = new HashMap<String, Integer>();
    int[] first = new int[groupOf.length];
    for (int id = 0; id < groupOf.length; id++) {
      Integer group = groups.putIfAbsent(key.apply(id), groups.size());
      if (group == null) first[group = groups.size() - 1] = id;
      groupOf[id] = (char) (int) group;
    }
    return Arrays.copyOf(first, groups.size());
  }
  /** Verify every cell against the source MeCab matrix using bounded batches of rows.
   * @param matrix source matrix.bin path
   * @return number of unequal cells
   * @throws IOException if source dimensions do not match or reading fails
   */
  long verify(Path matrix) throws IOException {
    try (var ch = FileChannel.open(matrix)) {
      matrixHeader(ch, rightSize, leftSize);
      long bad = 0;
      for (int first = 0; first < rightSize; first += 1024) {
        int count = Math.min(1024, rightSize - first);
        short[][] rows = new short[count][];
        final int start = first;
        IntStream.range(0, count).parallel().forEach(r -> rows[r] = expandRow(start + r));
        var column = ByteBuffer.allocate(2 * count).order(ByteOrder.LITTLE_ENDIAN);
        for (int l = 0; l < leftSize; l++) {
          readFully(ch, column, 4L + 2L * ((long) l * rightSize + first));
          for (int r = 0; r < count; r++) if (rows[r][l] != column.getShort()) bad++;
        }
      }
      return bad;
    }
  }
  private static void readFully(FileChannel ch, ByteBuffer buffer, long position) throws IOException {
    buffer.clear();
    while (buffer.hasRemaining()) {
      int n = ch.read(buffer, position + buffer.position());
      if (n < 0) throw new EOFException("Truncated matrix.bin");
    }
    buffer.flip();
  }
  private static void matrixHeader(FileChannel ch, int right, int left) throws IOException {
    var header = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
    readFully(ch, header, 0);
    if (header.getChar() != right || header.getChar() != left || ch.size() != 4L + 2L * right * left)
      throw new IOException("matrix.bin dimensions do not match IDs");
  }
  /** Compare an already expanded matrix with all cells of the dense source.
   * @param matrix source matrix.bin path
   * @param rows dense rows from {@link #expand()}
   * @return number of unequal cells
   * @throws IOException if source dimensions do not match or reading fails
   */
  long verifyExpanded(Path matrix, short[][] rows) throws IOException {
    if (rows.length != rightSize) throw new IllegalArgumentException("Wrong row count");
    for (short[] row : rows) if (row.length != leftSize) throw new IllegalArgumentException("Wrong column count");
    try (var ch = FileChannel.open(matrix)) {
      matrixHeader(ch, rightSize, leftSize);
      var column = ByteBuffer.allocate(2 * rightSize).order(ByteOrder.LITTLE_ENDIAN);
      long bad = 0;
      for (int l = 0; l < leftSize; l++) {
        readFully(ch, column, 4L + 2L * rightSize * l);
        for (int r = 0; r < rightSize; r++) if (rows[r][l] != column.getShort()) bad++;
      }
      return bad;
    }
  }
  void write(Path directory) throws IOException {
    try (var out = Binary.output(directory, "connections.bin")) {
      out.writeInt(rightSize); out.writeInt(leftSize); out.writeInt(templates.size());
      for (var t : templates) {
        for (char id : t.right) out.writeChar(id);
        for (char id : t.left) out.writeChar(id);
        out.writeInt(t.starts.length);
        for (int start : t.starts) out.writeInt(start);
        out.writeInt(t.columns.length);
        for (char col : t.columns) out.writeChar(col);
        for (double weight : t.weights) out.writeDouble(weight);
      }
    }
    try (var out = Binary.output(directory, "bos.bin")) {
      out.writeInt(bos.length);
      for (short value : bos) out.writeShort(value);
    }
  }
  /** Read weights and the BOS row.
   * @param source built dictionary
   * @return decoded connection representation
   * @throws IOException if the format is unsupported, malformed, or unreadable
   */
  static ConnectionCosts read(UnidicSource source) throws IOException {
    int nr, nl;
    var templates = new ArrayList<Template>();
    try (var in = Binary.input(source, "connections.bin")) {
      nr = in.readInt(); nl = in.readInt(); int count = in.readInt();
      if (nr < 1 || nr > 32768 || nl < 1 || nl > 32768 || count < 1 || count > 10000) throw new IOException("Invalid connection dimensions");
      for (int q = 0; q < count; q++) {
        char[] right = new char[nr], left = new char[nl];
        for (int i = 0; i < nr; i++) right[i] = in.readChar();
        for (int i = 0; i < nl; i++) left[i] = in.readChar();
        int size = in.readInt();
        if (size < 2 || size > 65537) throw new IOException("Invalid feature dimensions");
        int[] starts = new int[size];
        for (int i = 0; i < size; i++) starts[i] = in.readInt();
        int n = in.readInt();
        if (n < 0 || n > in.available() / 10) throw new IOException("Invalid weight count");
        char[] columns = new char[n]; double[] weights = new double[n];
        for (int i = 0; i < n; i++) columns[i] = in.readChar();
        for (int i = 0; i < n; i++) weights[i] = in.readDouble();
        if (starts[0] != 0 || starts[size - 1] != n) throw new IOException("Invalid weight offsets");
        for (int i = 1; i < size; i++) if (starts[i] < starts[i - 1] || starts[i] > n) throw new IOException("Invalid weight offsets");
        for (char id : right) if (id + 1 >= size) throw new IOException("Invalid projected ID");
        int lookupSize = 1;
        for (char id : left) lookupSize = Math.max(lookupSize, id + 1);
        for (int row = 0; row + 1 < size; row++) {
          int previous = 0;
          for (int i = starts[row]; i < starts[row + 1]; i++) {
            if (columns[i] == 0 || columns[i] >= lookupSize || columns[i] <= previous)
              throw new IOException("Invalid weight column");
            if (!Double.isFinite(weights[i])) throw new IOException("Non-finite weight");
            previous = columns[i];
          }
        }
        templates.add(new Template(right, left, starts, columns, weights));
      }
      if (in.read() != -1) throw new IOException("Trailing connection data");
    }
    short[] bos = new short[nl];
    try (var in = Binary.input(source, "bos.bin")) {
      if (in.readInt() != nl) throw new IOException("Invalid BOS length");
      for (int i = 0; i < nl; i++) bos[i] = in.readShort();
      if (in.read() != -1) throw new IOException("Trailing BOS data");
    }
    return new ConnectionCosts(nr, nl, templates, bos);
  }
}

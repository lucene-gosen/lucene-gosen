package com.github.lucene_gosen.dictionary.unidic;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.Arrays;

/** Internal expanded connection costs. Equal rows and equal columns are stored
 * once; every (right ID, left ID) cell has the value of the dense matrix.
 */
final class ConnectionMatrix {
  static final String FILE = "connections-dense.bin";
  private final char[] rowOf, columnOf;
  private final int width;
  /** Exactly one of the two is set: heap rows, or one mapped row-major table. */
  private final short[][] rows;
  private final ShortBuffer mapped;

  ConnectionMatrix(char[] rowOf, char[] columnOf, short[][] rows) {
    this.rowOf = rowOf; this.columnOf = columnOf; this.rows = rows;
    width = rows[0].length; mapped = null;
  }
  private ConnectionMatrix(char[] rowOf, char[] columnOf, int width, ShortBuffer mapped) {
    this.rowOf = rowOf; this.columnOf = columnOf; this.width = width; this.mapped = mapped; rows = null;
  }
  int rightSize() { return rowOf.length; }
  int leftSize() { return columnOf.length; }
  int storedRows() { return rows != null ? rows.length : mapped.limit() / width; }
  int storedColumns() { return width; }
  boolean isMapped() { return mapped != null; }

  /** Cost between a preceding word's right ID and a following word's left ID. */
  short get(int rightId, int leftId) {
    int row = rowOf[rightId], column = columnOf[leftId];
    return rows != null ? rows[row][column] : mapped.get(row * width + column);
  }

  /** The digest of metadata.bin ties the file to the build it was expanded from. */
  private static byte[] digest(byte[] metadata) {
    try { return MessageDigest.getInstance("SHA-256").digest(metadata); }
    catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
  }

  void write(Path directory, byte[] metadata) throws IOException {
    if (2L * storedRows() * width + 1024 + 2L * (rowOf.length + columnOf.length) > Integer.MAX_VALUE)
      throw new IOException("Expanded matrix exceeds 2 GiB");
    try (var out = Binary.output(directory, FILE)) {
      out.write(digest(metadata));
      out.writeInt(rowOf.length); out.writeInt(columnOf.length);
      out.writeInt(storedRows()); out.writeInt(width);
      for (char row : rowOf) out.writeChar(row);
      for (char column : columnOf) out.writeChar(column);
      byte[] buffer = new byte[2 * width];
      for (int r = 0; r < storedRows(); r++) {
        var shorts = ByteBuffer.wrap(buffer).asShortBuffer();
        if (rows != null) shorts.put(rows[r]); else shorts.put(mapped.slice(r * width, width));
        out.write(buffer);
      }
    }
  }

  static ConnectionMatrix map(UnidicSource source, byte[] metadata) throws IOException {
    ByteBuffer in = source.table(FILE);
    try {
      if (in.getInt() != Binary.MAGIC || in.getInt() != Binary.VERSION) throw new IOException("Unsupported UniDic format: " + FILE);
      byte[] expected = new byte[32]; in.get(expected);
      if (!Arrays.equals(expected, digest(metadata))) throw new IOException(FILE + " belongs to a different dictionary build");
      int right = in.getInt(), left = in.getInt(), height = in.getInt(), width = in.getInt();
      if (right < 1 || right > 32768 || left < 1 || left > 32768 || height < 1 || height > right || width < 1 || width > left)
        throw new IOException("Invalid connection dimensions");
      char[] rowOf = references(in, right, height), columnOf = references(in, left, width);
      if (in.remaining() != 2L * height * width) throw new IOException("Invalid length: " + FILE);
      return new ConnectionMatrix(rowOf, columnOf, width, in.slice().asShortBuffer());
    } catch (BufferUnderflowException e) { throw new IOException("Truncated " + FILE, e); }
  }
  private static char[] references(ByteBuffer in, int count, int limit) throws IOException {
    char[] result = new char[count];
    for (int i = 0; i < count; i++) if ((result[i] = in.getChar()) >= limit) throw new IOException("Invalid matrix reference");
    return result;
  }
}

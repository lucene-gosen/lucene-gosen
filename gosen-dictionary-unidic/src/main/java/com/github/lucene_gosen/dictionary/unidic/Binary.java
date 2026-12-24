package com.github.lucene_gosen.dictionary.unidic;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Internal versioned, big-endian codec. */
final class Binary {
  static final int VERSION = 1;
  static DataOutputStream output(Path directory, String name) throws IOException {
    var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(directory.resolve(name))));
    try {
      out.writeInt(0x55444943); // UDIC
      out.writeInt(VERSION);
      return out;
    } catch (Throwable e) {
      try { out.close(); } catch (Throwable close) { e.addSuppressed(close); }
      throw e;
    }
  }
  static DataInputStream input(Path directory, String name) throws IOException {
    var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(directory.resolve(name))));
    try {
      if (in.readInt() != 0x55444943 || in.readInt() != VERSION)
        throw new IOException("Unsupported UniDic format: " + name);
      return in;
    } catch (Throwable e) {
      try { in.close(); } catch (Throwable close) { e.addSuppressed(close); }
      throw e;
    }
  }
  static int integer(String text) throws IOException {
    try { return Integer.parseInt(text); }
    catch (NumberFormatException e) { throw new IOException("Invalid integer: " + text, e); }
  }
  static double decimal(String text) throws IOException {
    try { return Double.parseDouble(text); }
    catch (NumberFormatException e) { throw new IOException("Invalid weight: " + text, e); }
  }
  static int count(DataInputStream in, long maximum) throws IOException {
    int count = in.readInt();
    if (count < 0 || count > maximum) throw new IOException("Invalid record count: " + count);
    return count;
  }
  static void end(DataInputStream in) throws IOException {
    if (in.read() != -1) throw new IOException("Trailing binary data");
  }
  static void string(DataOutputStream out, String value) throws IOException {
    byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
    out.writeInt(bytes.length);
    out.write(bytes);
  }
  static String string(DataInputStream in) throws IOException {
    int length = in.readInt();
    if (length < 0 || length > 16 * 1024 * 1024) throw new IOException("Invalid string length");
    byte[] bytes = in.readNBytes(length);
    if (bytes.length != length) throw new EOFException();
    return new String(bytes, StandardCharsets.UTF_8);
  }
  /** RFC 4180 fields, including escaped quotes; one dictionary record per line. */
  static List<String> csv(String line) throws IOException {
    var fields = new ArrayList<String>();
    var value = new StringBuilder();
    boolean quoted = false, closed = false;
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (quoted) {
        if (c == '"') {
          if (i + 1 < line.length() && line.charAt(i + 1) == '"') { value.append('"'); i++; }
          else { quoted = false; closed = true; }
        } else value.append(c);
      } else if (c == ',') {
        fields.add(value.toString()); value.setLength(0); closed = false;
      } else if (c == '"' && value.isEmpty() && !closed) quoted = true;
      else if (closed || c == '"') throw new IOException("Malformed CSV: " + line);
      else value.append(c);
    }
    if (quoted) throw new IOException("Unclosed CSV quote");
    fields.add(value.toString());
    return fields;
  }
  static int id(String text) throws IOException {
    try {
      int value = Integer.parseInt(text);
      if (value < 0 || value > Short.MAX_VALUE) throw new IOException("ID exceeds signed short range: " + text);
      return value;
    } catch (NumberFormatException e) { throw new IOException("Invalid ID: " + text, e); }
  }
  private Binary() {}
}

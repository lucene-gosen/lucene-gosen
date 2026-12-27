package com.github.lucene_gosen.dictionary.unidic;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** Internal access to the files of one built dictionary. */
interface UnidicSource {
  /** Read a whole file into heap memory. */
  byte[] bytes(String name) throws IOException;
  /** Random-access data; memory-mapped when the source is a directory. */
  ByteBuffer table(String name) throws IOException;
  boolean exists(String name);

  static UnidicSource directory(Path directory) {
    return new UnidicSource() {
      @Override public byte[] bytes(String name) throws IOException { return Files.readAllBytes(directory.resolve(name)); }
      @Override public ByteBuffer table(String name) throws IOException {
        // The mapping stays valid after the channel is closed.
        try (var channel = FileChannel.open(directory.resolve(name))) {
          if (channel.size() > Integer.MAX_VALUE) throw new IOException("File too large to map: " + name);
          return channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
        }
      }
      @Override public boolean exists(String name) { return Files.isRegularFile(directory.resolve(name)); }
    };
  }

  static UnidicSource classpath(ClassLoader loader, String prefix) {
    return new UnidicSource() {
      @Override public byte[] bytes(String name) throws IOException {
        try (var in = loader.getResourceAsStream(prefix + name)) {
          if (in == null) throw new FileNotFoundException("UniDic dictionary resource not found: " + prefix + name);
          return in.readAllBytes();
        }
      }
      @Override public ByteBuffer table(String name) throws IOException { return ByteBuffer.wrap(bytes(name)).asReadOnlyBuffer(); }
      @Override public boolean exists(String name) { return loader.getResource(prefix + name) != null; }
    };
  }
}

package com.github.lucene_gosen.dictionary.unidic;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Prepares a directory whose connection matrix can be memory-mapped. */
public final class UnidicExpander {
  /** Copy a built dictionary and add the expanded matrix.
   * @param dictionary output directory of {@link UnidicBuilder}
   * @param output empty output directory (created if absent)
   * @throws IOException if the dictionary is invalid or I/O fails
   */
  public static void expand(Path dictionary, Path output) throws IOException {
    // Expanding is expensive, so reject the output directory first.
    Files.createDirectories(output);
    try (var existing = Files.list(output)) {
      if (existing.findAny().isPresent()) throw new IOException("Output directory must be empty: " + output);
    }
    var source = UnidicSource.directory(dictionary);
    var matrix = ConnectionCosts.read(source).expandShared();
    List<Path> files;
    try (var paths = Files.walk(dictionary)) { files = paths.filter(Files::isRegularFile).toList(); }
    for (Path file : files) {
      Path target = output.resolve(dictionary.relativize(file).toString());
      Files.createDirectories(target.getParent());
      Files.copy(file, target);
    }
    matrix.write(output, source.bytes("metadata.bin"));
  }
  /** Command-line entry point.
   * @param args dictionary directory, output directory
   * @throws IOException if expansion fails
   */
  public static void main(String[] args) throws IOException {
    if (args.length != 2) throw new IllegalArgumentException("Usage: UnidicExpander DICTIONARY OUTPUT");
    expand(Path.of(args[0]), Path.of(args[1]));
  }
  private UnidicExpander() {}
}

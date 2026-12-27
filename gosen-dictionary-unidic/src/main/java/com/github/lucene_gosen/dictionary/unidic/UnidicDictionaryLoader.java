package com.github.lucene_gosen.dictionary.unidic;

import com.github.lucene_gosen.core.dictionary.spi.DictionaryLoader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/** Loads a dictionary made by {@link UnidicBuilder}.
 *
 * <p>The connection matrix is expanded into heap memory while loading, unless the
 * source is a directory prepared by {@link UnidicExpander}, whose matrix is
 * memory-mapped. The costs are the same in both cases.
 */
public final class UnidicDictionaryLoader implements DictionaryLoader {
  private static final String RESOURCES = "com/github/lucene_gosen/dictionary/unidic/data/";
  private final UnidicSource source;

  private UnidicDictionaryLoader(UnidicSource source) { this.source = source; }

  /** Read the data JAR from the class path of this class.
   * @return a loader for the data JAR
   */
  public static UnidicDictionaryLoader fromClasspath() {
    return fromClasspath(UnidicDictionaryLoader.class.getClassLoader());
  }
  /** Read the data JAR visible to a class loader.
   * @param loader class loader that finds the data JAR
   * @return a loader for the data JAR
   */
  public static UnidicDictionaryLoader fromClasspath(ClassLoader loader) {
    return new UnidicDictionaryLoader(UnidicSource.classpath(Objects.requireNonNull(loader), RESOURCES));
  }
  /** Read a directory. Files are memory-mapped and must not change while the
   * dictionary is in use.
   * @param directory output of {@link UnidicExpander} or {@link UnidicBuilder}
   * @return a loader for the directory
   */
  public static UnidicDictionaryLoader fromDirectory(Path directory) {
    return new UnidicDictionaryLoader(UnidicSource.directory(Objects.requireNonNull(directory)));
  }

  /** Open a new dictionary. Loading is expensive, so share the result.
   * @throws IOException if a file is missing, unreadable, or not a consistent dictionary
   */
  @Override
  public UnidicDictionary load() throws IOException {
    var data = new UnidicData(source);
    var matrix = source.exists(ConnectionMatrix.FILE)
        ? ConnectionMatrix.map(source, source.bytes("metadata.bin"))
        : ConnectionCosts.read(source).expandShared();
    return new UnidicDictionary(data, matrix);
  }
}

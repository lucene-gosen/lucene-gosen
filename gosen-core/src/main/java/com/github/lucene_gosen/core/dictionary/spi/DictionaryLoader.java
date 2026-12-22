package com.github.lucene_gosen.core.dictionary.spi;

import com.github.lucene_gosen.core.dictionary.Dictionary;
import java.io.IOException;

/** Loads CSV, binary or other source data into an opened core dictionary.
 * Source configuration belongs to each implementation, not to this contract.
 */
@FunctionalInterface
public interface DictionaryLoader {
  /** Returns a dictionary supporting concurrent reads; no source streams escape. */
  Dictionary load() throws IOException;
}

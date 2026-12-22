# M2 step 1: API changes for the M5 migration guide

Base: `2e5e32d` (PR #54 merged). All changes below are source/binary incompatible
unless described as additions. No deprecated package shims are supplied.

## Runtime modules and model boundary

- Add `gosen-dictionary-ipadic` alongside `gosen-core` and `gosen-lucene` for
  IPADIC or NAIST-Chasen. Its production dependency is only `gosen-core`.
  `gosen-lucene` has an implementation dependency on the adapter. Core production
  configurations have no adapter or Lucene dependency; core tests use the adapter.
- `com.github.lucene_gosen.core.dictionary.Dictionary` becomes an abstract opened
  model. Its seven-buffer/index constructor is removed. Its five public methods
  retain signatures: `getBOSToken()`, `getEOSToken()`, `getUnknownToken()`,
  `getCost(Candidate, Candidate, Candidate)`, `commonPrefixSearch(CharIterator)`.
  Custom implementations must provide these methods and support concurrent reads,
  immutable results and the documented iterator/order contract.
- The old concrete implementation and seven-argument buffer/index constructor
  move to `com.github.lucene_gosen.dictionary.ipadic.SenDictionary`. Buffer
  position, byte order, index ownership and search ordering contracts are retained.
- Remove `Morpheme(Dictionary, int)`: a core morpheme no longer accepts a storage
  pointer. Use the decoded `Candidate.morpheme()` returned by dictionary lookup,
  or a value constructor. Other Morpheme constructors/accessors are unchanged.

## SPI additions (exactly two interfaces)

- `com.github.lucene_gosen.core.dictionary.spi.DictionaryLoader`:
  `Dictionary load() throws IOException`. Each implementation configures its own
  CSV/binary/resource source; the interface contains no filename, buffer layout,
  directory or Sen assumption.
- `com.github.lucene_gosen.core.dictionary.spi.PartOfSpeechMapper`:
  `PartOfSpeech map(String source)`. Implementations translate source labels into
  a common hierarchy.
- Add `com.github.lucene_gosen.core.dictionary.PartOfSpeech(List<String> levels)`:
  immutable record, generated record methods and `String label()` (hyphen-joined
  legacy display). It copies levels and rejects null lists/elements. This step
  preserves source vocabulary; linguistic equivalence/granularity across UniDic
  and IPADIC remains a later design decision. Existing `Morpheme.partOfSpeech()`
  and Lucene attributes remain strings with unchanged values.
- Add `IpadicDictionaryLoader(String directory)` implementing `DictionaryLoader`.
  Null/blank loads classpath resources from the adapter package. Explicit paths
  point directly to six `.sen` files. Each load opens a fresh immutable dictionary
  and closes source streams before returning. Missing sources and inconsistent
  buffer lengths raise `IOException` (including FileNotFoundException/EOFException).
- Add `IpadicPartOfSpeechMapper()` implementing `PartOfSpeechMapper`; maps
  IPADIC/NAIST-Chasen hyphen-delimited hierarchy without losing label information.
  SenDictionary applies it once when opening the POS index.

## Factory changes

`com.github.lucene_gosen.core.SenFactory` moves to
`com.github.lucene_gosen.dictionary.ipadic.SenFactory` and becomes final.

- Retain public `unknownPOS`, `getTextTokenizer(String, boolean)` and deprecated
  `getStringTagger(String, boolean)`, with identical results and independent
  analyzer state. No public factory constructor existed before or after this step.
- Remove public `getInstance(String)` and factory identity/singleton semantics.
  The adapter privately caches opened immutable dictionaries for these convenience
  methods; applications managing dictionary lifetime should use the loader.
- Former package-private `getViterbi(String, boolean)` and
  `getReadingProcessor(String, boolean)` become public in the adapter package.
- Loader I/O failures through convenience methods are now `UncheckedIOException`
  instead of a generic RuntimeException wrapper. Missing classpath resources also
  take this I/O failure path.
- Core-only callers construct `TextTokenizer(new JapaneseTokenizer(dictionary,
  unknownLabel, tokenizeUnknownKatakana))` with an opened model. No factory or
  format selection is needed inside the analysis engine.

## Relocated compiler and utility APIs

All public/protected members retain signatures and behavior in the new package;
update imports, reflective names and CLI main class names. Package-private types
move with their implementation.

| Old name under `com.github.lucene_gosen.core` | New name under `com.github.lucene_gosen.dictionary.ipadic` |
| --- | --- |
| `compiler.IpadicPreprocessor` | `compiler.IpadicPreprocessor` |
| `compiler.DictionaryBuilder` | `compiler.DictionaryBuilder` |
| `compiler.SenToken` | `compiler.SenToken` |
| `compiler.StringCTokenTuple` | `compiler.StringCTokenTuple` |
| `compiler.VirtualTupleList` | `compiler.VirtualTupleList` |
| `compiler.CostMatrixBuilder` (package-private) | `compiler.CostMatrixBuilder` |
| `tools.DictionaryCompiler` | `tools.DictionaryCompiler` |
| `tools.DictionaryPreprocessor` | `tools.DictionaryPreprocessor` |
| `tools.CompoundWordTableCompiler` | `tools.CompoundWordTableCompiler` |
| `dictionary.DictionaryUtil` | `DictionaryUtil` |

The compilation algorithms and binary encoding are unchanged.

## Resources and packaging

- Generated/classpath dictionary resources move from
  `com/github/lucene_gosen/core/*.sen` to
  `com/github/lucene_gosen/dictionary/ipadic/*.sen`. Adjust explicit paths to
  generated dictionaries. Existing external directories continue to work by
  pointing at their actual six files; `.sen` bytes have not changed.
- `pos-translations.properties` keeps its absolute lookup path
  `/com/github/lucene_gosen/dictionary/ipadic/pos-translations.properties` and
  exact bytes. Ownership moves from dictionary build sources and the temporary
  Lucene resources bridge to the IPADIC runtime jar/sources jar. Lucene jars
  contain no duplicate. Fixed lookup is intentionally retained until M2 step 5.
- Root jar, dictionary-classifier jars, sources/Javadoc jars and dist include the
  adapter. Separate runtime jars exclude compiled dictionary data as before.
  Lucene version and publication scheme are unchanged.

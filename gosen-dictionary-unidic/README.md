# UniDic dictionary (M2 step 4)

This module builds UniDic data and analyzes text with it. The code JAR contains no
UniDic data.

## Analyzing text

```java
// Load once and share: the dictionary and the tokenizer are immutable.
UnidicDictionary dictionary = UnidicDictionaryLoader.fromClasspath().load();
UnidicTokenizer tokenizer = new UnidicTokenizer(dictionary, false);

List<Token> tokens = new TextTokenizer(tokenizer).tokenize("これはテストだ");
Analyzer analyzer = new GosenAnalyzer(stopwords, UnidicStopTags.getDefault(),
    CharArraySet.EMPTY_SET, tokenizer);
```

| Source | Loader | Matrix | Java heap kept | Load time |
| --- | --- | --- | ---: | ---: |
| Data JAR | `fromClasspath()` or `fromClasspath(ClassLoader)` | expanded on the heap | about 805 MB | 1.5 s |
| Output of `compileUnidic` | `fromDirectory(Path)` | expanded on the heap | about 805 MB | 1.5 s |
| Output of `expandUnidic` | `fromDirectory(Path)` | memory-mapped file (758 MB) | about 48 MB | 0.15 s |

Expanding on the heap worked with `-Xmx900m` and failed with `-Xmx700m`; allow at least
1 GB plus the needs of the application. The mapped file uses the page cache instead.
Measured with CWJ 202512, JDK 21, Apple M4 Pro. Files of a directory source must not change
while the dictionary is open.

`Morpheme` holds: `basicForm` = `orthBase` (f[10]), `readings` = `kana` (f[20]),
`pronunciations` = `pron` (f[9]), and `lemma` (f[7]), `orthBase`, `lForm` (f[6]), `kana`,
`pron` as separate values. Features without a value are empty. Unknown words have a part of
speech from `unk.def`, basicForm `*`, and no other features. `goshu` is stored in the
dictionary but not exposed.

Unknown words follow MeCab 0.996: `char.def` decides when they are made and how characters
are grouped, up to 25 characters (MeCab ignores `max-grouping-size` in `dicrc`). With
`tokenizeUnknownKatakana = true`, unknown katakana become words of one character, and only
where no dictionary word starts, like the same option for IPADIC.

Differences from MeCab:

- gosen analyzes sentence by sentence, MeCab line by line.
- CR is skipped. MeCab makes an unknown word from it.
- Vertical tab (U+000B) becomes a `補助記号-空白` token. MeCab skips it.
- 9 emoticons of the lexicon contain U+0020. They are not found, because a word cannot
  contain a skipped character.
- If two paths have exactly the same cost, another one may be chosen. In 30,000 generated
  lines this changed the segmentation of 850: 848 in runs of kanji or katakana, mostly unknown
  words, and 2 with ordinary words (`まで` instead of `ま/で`). The total costs were equal in all.

## Building

Use JDK 21 and an extracted **full unidic-cwj-202512** distribution. The builder
reads `lex.csv`, `matrix.bin`, `model.def`, `feature.def`, `left-id.def`,
`right-id.def`, `dicrc`, `char.def`, `unk.def`, `license/BSD`, `license/COPYING`, and
`README.md`. It never opens or expands the 8 GB `matrix.def`. No data download
occurs in this module. The source directory is read-only.

```sh
./gradlew :gosen-dictionary-unidic:compileUnidic \
  -PunidicSource=/path/to/full/unidic
./gradlew :gosen-dictionary-unidic:dictionaryJar \
  -PunidicSource=/path/to/full/unidic
./gradlew :gosen-dictionary-unidic:expandUnidic \
  -PunidicSource=/path/to/full/unidic
```

All tasks rebuild `gosen-dictionary-unidic/build/dictionary`. `expandUnidic` also creates
`build/dictionary-expanded`, a copy with the expanded matrix. `dictionaryJar` also
creates `build/libs/gosen-dictionary-unidic-data-unidic-cwj-202512.jar`, a separate
data artifact, with resources under
`com/github/lucene_gosen/dictionary/unidic/data/` and the license files of the
distribution under `META-INF/licenses/unidic/`. Use `-PunidicVersion=...` to
record a different source version label; it does not enable other source layouts.
There is no publication task yet. All generated
data stay under ignored build directories. The code JAR contains no dictionary.

The main class can also be called directly:

```text
com.github.lucene_gosen.dictionary.unidic.UnidicBuilder SOURCE OUTPUT UNIDIC_VERSION
com.github.lucene_gosen.dictionary.unidic.UnidicExpander DICTIONARY OUTPUT
```

For these APIs, OUTPUT must be empty; failed builds must be removed before retrying.
The Gradle task clears only its own build output before each invocation. Builds
are deterministic, including JAR entry order and timestamps. Source timestamps,
absolute paths, and build dates are not embedded. A changed source file changes
its SHA-256 in metadata. IDs in lexicon, unknown definitions, and ID tables must
be in 0..32767; lexicon and unknown IDs must also fit the matrix dimensions.

## Format version 1

Format v1 assumes the unidic-cwj-202512 layout: 29 feature columns,
`orth == surface`, and notices at `license/BSD`, `license/COPYING`, and
`README.md`. Other distribution layouts are not supported. The builder requires
`dicrc` to declare `cost-factor = 700`; this validates the reconstruction scale,
not arbitrary edits to individual non-BOS matrix cells. Full cell equality is
checked by the opt-in real-data test.

Except for the raw trie and preserved UTF-8 source files, binary files begin with
big-endian int32 magic `0x55444943` (`UDIC`) and int32 version `1`. Integers,
UTF-16 chars, float64 weights, and int16 costs are big-endian. Strings are int32
UTF-8 byte length followed by bytes (no Java modified UTF-8). Counts exclude
headers. The metadata version governs the whole file set, including the trie.
All files must come from the same build.

| File | Layout and role |
| --- | --- |
| `trie.bin` | Existing core `TrieBuilder` UTF-16 double-array layout: interleaved int32 base/check; terminal values identify sorted surfaces. No per-file header. |
| `index.bin` | int32 surface count S, entry count E, then S+1 int32 entry offsets. A surface's entries are the contiguous half-open range between adjacent offsets. |
| `entries.bin` | int32 E, then E records of int16 left ID, right ID, lexical cost. Entries are grouped in UTF-16 surface sort order; homographs retain CSV order. Entry ordinal is the implicit feature-row reference. |
| `features.bin` | int32 E, then E records of seven int32 values: POS group, lemma, orthBase, lForm, kana, pron, goshu. The six lexical values reference `strings.bin`. |
| `pos.bin` | int32 group count, then six strings per group: POS levels 1–4, cType, cForm. Groups are deduplicated. |
| `strings.bin` | int32 string count, then deduplicated UTF-8 strings in first occurrence order. `*` is preserved. |
| `connections.bin` | int32 right-ID count, left-ID count, template count. Per template, in source order: right-ID→feature char array, left-ID→feature char array, int32 offset count, int32 offsets, int32 weight count, char column IDs, float64 weights. Offsets form CSR rows indexed by projected right feature; column IDs are sorted within each row. Feature 0 means absent. |
| `bos.bin` | int32 left-ID count followed by int16 dense BOS row (preceding right ID 0). |
| `char.def` | Verbatim UTF-8 category declarations and character ranges, retaining invoke/group/length settings. Parsed when loading. |
| `unk.def` | Verbatim UTF-8 unknown-word definitions, after builder ID/cost validation. Parsed when loading. |
| `metadata.bin` | UniDic version string, int32 source count, then pairs of source-relative filename and SHA-256 hex string. Format version is in the binary header. |
| `connections-dense.bin` | Only in the output of `expandUnidic`. SHA-256 of `metadata.bin` (32 bytes), int32 right-ID count, left-ID count, stored rows H, stored columns W, right-ID→row char array, left-ID→column char array, then H×W int16 costs by row. Rows and columns with equal costs are stored once: 20,978 × 18,054 instead of 24,082 × 21,375. |
| `license/BSD`, `license/COPYING`, `license/README.md` | Verbatim distribution notices, version, and attribution; upstream has no AUTHORS file. |

`f[n]` is zero-based after the first four columns (surface, leftId, rightId,
cost), so its zero-based CSV column is `4 + n`. The retained CSV feature columns
are f[0..7], f[9], f[10], f[12], f[20]. In
particular, **pron=f[9], orthBase=f[10], kana=f[20]**. The CSV and model ID
feature layouts differ; model templates are applied only to the ID definitions.
`orth` (f[8]) is checked against the surface and omitted. Other CSV columns are
outside the standard feature set selected for this format.

Connection orientation is `(precedingWord.rightId, followingWord.leftId)`.
The source MeCab matrix is little-endian: two uint16 dimensions (right count,
left count), followed by int16 cells at `4 + 2*(leftId*rightCount + rightId)`.
Version 1 uses CWJ's cost factor 700, sums weights in template order in float64,
multiplies by -700, truncates toward zero, and clamps to [-32767,32767]. Optional
`%L?[n]` / `%R?[n]` fields containing `*` suppress the entire projection. Short
ID feature rows are padded with `*` through column 14, matching the prototype.
Only weights reachable from the ID projections are retained. BOS is always read
from `matrix.bin`; a manually edited non-BOS matrix cell cannot be represented
by this format. No override table is included.

The classes that read the format are package-private, with no compatibility guarantee.
Loading checks file sizes, the trie structure and all references between the files, so that
analysis never reads outside a table. There is no checksum: changed costs or strings that are
still valid are not detected. The builder and full-data test use `-Xmx3g`.

## Validation

```sh
./gradlew test
./gradlew test -Dunidic.source=/path/to/full/unidic \
  -Dunidic.dictionary=$PWD/gosen-dictionary-unidic/build/dictionary-expanded
```

Normal tests use tiny generated fixtures. The opt-in tests are skipped unless their
property is set. `unidic.dictionary` enables the comparison with the MeCab reference; see
`gosen-lucene/src/test/resources/golden/README.md`. `unidic.source` builds a temporary dictionary, reads it,
expands all rows, compares **all 514,752,750 cells** with `matrix.bin`, compares the
matrices used for analysis (heap and mapped) with the same cells, and checks
every lexical entry's IDs, cost, and retained features against `lex.csv`. It
reports timings, byte size, heap sampled every 5 ms, and post-GC retained heap
with the dense matrix kept alive. No real data or generated binaries are committed.

Validated on 2026-12-26 with full CWJ 202512, JDK 21, Apple M4 Pro (12 logical CPUs),
`-Xmx3g`: 514,752,750 cells, zero mismatches; 1,027,505 lexical rows and all retained fields
match. Build 7.4 s, dense expansion 1.5 s, full matrix comparison 1.8 s; one warm-machine
run, not a cross-platform benchmark. The 14-file output totals 97,286,598 bytes, including
15,172,728 bytes for `trie.bin`; the reproducible data JAR is 40,146,901 bytes. It is larger than step 2's 36.2 MB prototype
because this implementation reuses the existing core trie and uses straightforward int32
feature references/offsets instead of all prototype-specific packing and surface-equality
flags.

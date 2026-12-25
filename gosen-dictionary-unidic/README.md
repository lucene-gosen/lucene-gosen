# UniDic dictionary builder (M2 step 4-1)

This module builds and reads UniDic data. Analyzer SPI integration belongs to step
4-2. It does not change IPADIC or add UniDic data to the code JAR.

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
```

Both tasks rebuild `gosen-dictionary-unidic/build/dictionary`. The second also
creates `build/libs/gosen-dictionary-unidic-data-unidic-cwj-202512.jar`, a separate
data artifact, with resources under
`com/github/lucene_gosen/dictionary/unidic/data/`. Use `-PunidicVersion=...` to
record a different source version label; it does not enable other source layouts.
There is no publication task yet. All generated
data stay under ignored build directories. The code JAR contains no dictionary.

The main class can also be called directly:

```text
com.github.lucene_gosen.dictionary.unidic.UnidicBuilder SOURCE OUTPUT UNIDIC_VERSION
```

For this API, OUTPUT must be empty; failed builds must be removed before retrying.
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
| `char.def` | Verbatim UTF-8 category declarations and character ranges, retaining invoke/group/length settings. Parsing and unknown-word behavior belong to 4-2. |
| `unk.def` | Verbatim UTF-8 unknown-word definitions, after builder ID/cost validation. All feature columns are preserved for 4-2. |
| `metadata.bin` | UniDic version string, int32 source count, then pairs of source-relative filename and SHA-256 hex string. Format version is in the binary header. |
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

`UnidicData` and `ConnectionCosts` are package-private internal format APIs,
with no compatibility guarantee; the step 4-2 loader can share their package.
`UnidicData` reads the directory and exposes entries, selected features, exact
lookup, common-prefix lookup with UTF-16 end offsets, raw character/unknown
sources, metadata, and `ConnectionCosts`. `get(rightId,leftId)` returns an
individual reconstructed cell; `expandRow` and `expand` materialize dense costs.
`expand()` uses the common ForkJoinPool and needs about 1 GiB just for the CWJ
matrix; the builder and full-data test use `-Xmx3g`. The minimal reader loads
lexical tables into heap. Resource-JAR loading and external mmap loader paths
are for 4-2; this directory reader does not implement the analyzer `Dictionary`.

## Validation

```sh
./gradlew test
./gradlew test -Dunidic.source=/path/to/full/unidic
```

Normal tests use tiny generated fixtures. One opt-in test is skipped unless the
property is set. With real data it builds a temporary dictionary, reads it,
expands all rows, compares **all 514,752,750 cells** with `matrix.bin`, and checks
every lexical entry's IDs, cost, and retained features against `lex.csv`. It
reports timings, byte size, heap sampled every 5 ms, and post-GC retained heap
with the dense matrix kept alive. No real data or generated binaries are committed.

Validated on 2026-12-24 with full CWJ 202512, JDK 21.0.11, Apple M4 Pro
(12 logical CPUs), `-Xmx3g`: 514,752,750 cells, zero mismatches; 1,027,505
lexical rows and all retained fields match. Build 7.263 s, read 0.240 s, dense
expansion 1.666 s, full matrix comparison 0.348 s. Sampled build heap peak
886,861,880 bytes; read/expand/verify peak 1,523,838,456 bytes; post-GC heap
including dense matrix and lexical reader 1,193,118,232 bytes. These are one
warm-machine run, not cross-platform benchmarks. The 14-file output totals
97,286,561 bytes; the reproducible data JAR is 40,146,982 bytes. It is larger
than step 2's 36.2 MB prototype because this implementation reuses the existing
core trie and uses straightforward int32 feature references/offsets instead of
all prototype-specific packing and surface-equality flags. Two independent
full builds produced identical bytes for every file and the data JAR.

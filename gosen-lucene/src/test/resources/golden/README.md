# Golden tokenization tests

Snapshot of the current tokenizer output, checked by
`com.github.lucene_gosen.lucene.GoldenTokenizationTest`. Its purpose is to detect
**any** change in the analysis output during refactoring. It records the current
behaviour as-is; it does not claim that the output is linguistically correct.

## Layout

```
golden/
  corpus.txt                          input sentences shared by all dictionaries
  <dictionary>/katakana-compat.golden.txt   tokenizeUnknownKatakana = false
  <dictionary>/katakana-split.golden.txt    tokenizeUnknownKatakana = true
  unidic/mecab-reference.golden.txt         MeCab + UniDic reference output (see below)
```

Snapshot dictionaries: `ipadic`, `naist-chasen`. `unidic` is different: it is not gosen
output but the MeCab reference that `UnidicGoldenTest` compares gosen with. Do not
regenerate it from gosen (`GOSEN_GOLDEN_UPDATE` does not touch it).

Each case in an expected file looks like:

```
=== <case-id>
input: <escaped input>
finalOffset: <offset reported by TokenStream.end()>
tokens: <count>
<index>	<surface>	<start>	<end>	<partOfSpeech>	<basicForm>	<conjType>	<conjForm>	[<readings>]	[<pronunciations>]	<cost>	<S|->
```

`cost` is the per-token value of `CostAttribute`; `S` marks `SentenceStartAttribute`.

## Regenerating (ipadic, naist-chasen)

Only when an output change is intended. Regeneration never happens in a normal run.

```
GOSEN_GOLDEN_UPDATE=true ./gradlew :gosen-lucene:test --tests 'com.github.lucene_gosen.lucene.GoldenTokenizationTest' --rerun
git diff gosen-lucene/src/test/resources/golden/
```

(From an IDE: `-Dgosen.golden.update=true`.) On a failing normal run the actual
output is written to `build/golden-actual/<dictionary>/` for `diff -u`.

## UniDic reference (`unidic/`)

Made with MeCab 0.996 and unidic-cwj-202512, one file for the whole corpus. There are no
katakana compat/split variants because MeCab has no such option.

### Column mapping

`f[n]` is the n-th field (from 0) of the UniDic feature CSV.

| Column | Source |
|---|---|
| `partOfSpeech` | `f[0]`-`f[3]` (pos1-pos4) joined with `-`, without `*` levels |
| `basicForm` | `f[7]` lemma, verbatim (`テスト-test`, `此れ`) |
| `conjugationalType`, `conjugationalForm` | `f[4]` cType, `f[5]` cForm; `*` if not inflected |
| `readings` | `f[20]` kana: reading of the surface form. Not `f[6]` lForm, which is the reading of the lemma (`走ら`: kana `ハシラ`, lForm `ハシル`) |
| `pronunciations` | `f[9]` pron: pronunciation of the surface form |
| `cost` | `%pw`, the word cost of the entry |

- UniDic has one reading per entry, so the lists have at most one element. A `*` (no
  reading, most symbols) becomes `[]`.
- `basicForm` records the lemma only to check the dictionary lookup. `BasicFormAttribute`
  returns `f[10]` orthBase instead: loanword lemmas carry an English gloss (`テスト-test`,
  `アメリカ-America`) and others differ in script from the surface (`これ`: `此れ`), which would
  break `GosenBasicFormFilter` and `GosenKatakanaStemFilter`. The lemma is in `Morpheme`.
- Unknown words keep the part of speech MeCab chose from `unk.def`. They have no further
  features: `basicForm` is `*` and both lists are `[]`. No known word in the dictionary has
  the lemma `*`.
- `conjugationalType` and `conjugationalForm` of unknown words are `*`, also from `unk.def`.
  The IPADIC files have `<null>` there, and the part of speech `未知語`.
- `cost` does **not** mean the same as in the other files. There it is `CostAttribute`,
  i.e. connection cost + word cost (`%pn` in MeCab). `%pw` was chosen because `%pn` depends on
  where a sentence starts and ends: MeCab analyzes a whole line, gosen also splits within a
  line (`BreakIterator`), so the values would differ at those boundaries. `Token` and
  `CostAttribute` do not expose the word cost alone; the test records it during lookup.

### Comparing gosen with the reference

`UnidicGoldenTest` needs a dictionary built from the full distribution (see
`gosen-dictionary-unidic/README.md`) and is skipped without it:

```
./gradlew :gosen-dictionary-unidic:expandUnidic -PunidicSource=<full unidic-cwj-202512>
./gradlew :gosen-lucene:test --tests '*UnidicGoldenTest' \
  -Dunidic.dictionary=$PWD/gosen-dictionary-unidic/build/dictionary-expanded
```

- Line by line, the input unit of MeCab: every column except `S` must be equal, for every case.
- As a `Reader`, split into sentences by gosen: every column is compared, and the differences
  must be exactly those listed in `SENTENCE_DIFFERENCES` of the test.
- CR tokens of the reference are left out in both, because gosen skips CR.

### Offsets, blanks and sentence starts

- Offsets are UTF-16 code units, converted from the byte offsets reported by MeCab
  (`%ps`, `%pe`). An emoji outside the BMP has length 2.
- MeCab reads one line at a time, so LF separates inputs. LF, U+0020 and TAB produce no
  token but count in the offsets. The script fails if any other character is missing.
- CR and U+3000 are tokens, as in the MeCab output (CR is an unknown `補助記号-一般`).
- `S` is not MeCab information. It marks the first token of the input, and the first token
  after a token ending in one of `。｡！？!?`; further such marks and blank tokens in between
  still belong to the previous sentence. This is an approximation of the `BreakIterator`
  used by gosen and can differ from it.

### Regenerating

Only by hand, with Python 3.9+ and MeCab 0.996 (`brew install mecab`); the build and the
tests never run this. Download the dictionary from NINJAL and extract it to an empty directory:

- https://clrd.ninjal.ac.jp/unidic_archive/2512/unidic-cwj-202512.zip (696,086,447 bytes, 1.3 GB extracted)
- SHA-256 `d94216b589d15d05c408ed59abc5259086703ebbac14e225b5314e4cd106c4db`

```
# compare the committed file with MeCab (writes nothing)
python3 gosen-lucene/src/test/scripts/generate-unidic-golden.py --dicdir <extracted dir>
# overwrite it
python3 gosen-lucene/src/test/scripts/generate-unidic-golden.py --dicdir <extracted dir> --write
```

The script checks the MeCab version and the SHA-256 of the dictionary files, and ignores
the local `mecabrc`. Run it after adding a corpus case.

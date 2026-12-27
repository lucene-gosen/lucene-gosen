# M2 step 4-2: API changes for the M5 migration guide

Base: `dadf34e` (PR #58 merged). IPADIC and NAIST-Chasen analysis results are unchanged.

## Changed

- `com.github.lucene_gosen.core.dictionary.Morpheme` has five more record components after
  `additionalInformation`: `lemma`, `orthBase`, `lForm`, `kana`, `pron` (all `String`), with
  the getters `getLemma()`, `getOrthBase()`, `getLForm()`, `getKana()`, `getPron()`.
  - They are never null. They are empty for IPADIC, NAIST-Chasen, unknown words and morphemes
    made by filters such as `CompositeTokenFilter`. The constructor turns null into "".
  - The three existing constructors remain, source and binary compatible.
  - `equals` and `hashCode` include the new components. `toString()` is unchanged.
  - Record deconstruction patterns with seven components no longer compile.
- `com.github.lucene_gosen.core.dictionary.PartOfSpeech` has two more components,
  `conjugationalType` and `conjugationalForm`, both `*` if there is none. The constructor
  with only `levels` remains. `label()` is unchanged and excludes the conjugation. `equals`,
  `hashCode` and `toString()` include the new components.

## Added

- `IpadicPartOfSpeechMapper.mapToUnidic(String)`: `Optional<PartOfSpeech>`, the UniDic category
  of an IPADIC or NAIST-Chasen label, from the resource `unidic-pos.tsv`. It returns only the
  upper levels where the label does not decide the lower ones, and is empty where there is no
  single counterpart. `map(String)` and all analysis results keep the IPADIC labels.

  Four entries are **provisional**. They give the main category, but some words with the label
  belong to another one. The return value does not show this, and the entries may change:

  | IPADIC label | Provisional result | Exceptions |
  | --- | --- | --- |
  | `助動詞` | `助動詞` | some uses of ない are `形容詞-非自立可能` |
  | `動詞-接尾` | `助動詞` | がる is `接尾辞-動詞的` |
  | `接頭詞-数接続` | `接頭辞` | some words are `副詞` or `名詞` |
  | `名詞-非自立-副詞可能` | `名詞-普通名詞` | some words are `助詞` or `接尾辞` |

- `GosenTokenizer(StreamFilter, core.dictionary.Tokenizer)`,
  `GosenTokenizer(AttributeFactory, StreamFilter, core.dictionary.Tokenizer)` and
  `GosenAnalyzer(CharArraySet, Set<String>, CharArraySet, core.dictionary.Tokenizer)`: use any
  opened dictionary. The tokenizer must not be null (`NullPointerException`). The analyzer
  shares it between threads.
- Module `gosen-dictionary-unidic`, package `com.github.lucene_gosen.dictionary.unidic`:
  - `UnidicDictionaryLoader implements DictionaryLoader`: `fromClasspath()`,
    `fromClasspath(ClassLoader)`, `fromDirectory(Path)`
  - `UnidicDictionary extends Dictionary`, with `version()`
  - `UnidicTokenizer extends Tokenizer`: unknown words from `char.def` and `unk.def`.
    `JapaneseTokenizer` has the IPADIC rules and must not be used with UniDic.
  - `UnidicPartOfSpeechMapper implements PartOfSpeechMapper`: input is four or six UniDic
    columns separated by commas
  - `UnidicStopTags.getDefault()` and the resource `stoptags_unidic.txt`
  - `UnidicExpander`: makes a directory with a memory-mapped connection matrix

`gosen-lucene` has no runtime dependency on `gosen-dictionary-unidic`. `GosenTokenizerFactory`
still opens only IPADIC and NAIST-Chasen.

## Moving an index from IPADIC to UniDic

An index must be rebuilt, because the terms change:

| | IPADIC | UniDic |
| --- | --- | --- |
| `PartOfSpeechAttribute` | `名詞-サ変接続` | `名詞-普通名詞-サ変可能` |
| `BasicFormAttribute` | `*` if equal to the surface | always orthBase; `*` for unknown words |
| `ReadingsAttribute`, `PronunciationsAttribute` | zero or more values | zero or one value; none for most symbols |
| Unknown words | `未知語`, conjugation null | ordinary POS from `unk.def`, conjugation `*` |
| Stop tags | `GosenAnalyzer.getDefaultStopTags()` | `UnidicStopTags.getDefault()` |

Custom stop tags, keep tags and `compositePOS` rules must be written for the UniDic labels.

## Packaging

The UniDic data JAR has its license files under `META-INF/licenses/unidic/` instead of
`com/github/lucene_gosen/dictionary/unidic/data/license/`.

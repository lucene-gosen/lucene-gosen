# M2 step 5: API changes for the M5 migration guide

Base: `b9f01e3` (PR #63 merged). Tokens, POS tags, readings and costs are unchanged. The only
differences are in the English POS label that `reflectWith` shows, listed below.

## Removed

- `com.github.lucene_gosen.lucene.ToStringUtil.getPOSTranslation(String)`. It read a resource of
  the IPADIC module from `gosen-lucene`, which failed when the dictionary was in another class
  loader. Replacement, in the IPADIC module:

  ```java
  new IpadicPartOfSpeechMapper().map("名詞-一般").englishLabel() // noun-common; null if unknown
  ```

  Unlike the old method, `map` does not accept null. The conjugation and romanization methods of
  `ToStringUtil` remain.

  `gosen-lucene` depends on `gosen-dictionary-ipadic` through `implementation`, not `api`. Code
  that compiled against `gosen-lucene` alone must therefore add its own dependency on
  `gosen-dictionary-ipadic` to use `IpadicPartOfSpeechMapper`.

## Changed

- `core.dictionary.PartOfSpeech` has a fourth component, `englishLabel` (`String`), **null if there
  is no label**. The constructors without it remain and give null.
- `core.dictionary.Morpheme` has a 13th component, `partOfSpeechEnglishLabel` (`String`, null if
  there is no label), with the getter `getPartOfSpeechEnglishLabel()`. All existing constructors
  remain and give null.
- In both records, `equals` and `hashCode` ignore the label, because it is only for display. A
  `Morpheme` from the dictionary is still equal to one made with the old constructors.
  `Morpheme.toString()` is unchanged; `PartOfSpeech.toString()` includes the label.
- Record deconstruction patterns with the old number of components no longer compile.
- `IpadicPartOfSpeechMapper.map(String)` sets the label. `mapToUnidic(String)` does not.
- The IPADIC module now needs its own `pos-translations.properties` to load a dictionary. A
  repackaged JAR without the file fails with an `ExceptionInInitializerError` that names it
  (`NoClassDefFoundError` on later attempts). Before, only `reflectWith` failed.
- The message of the `FileNotFoundException` for a missing class path dictionary has the full
  resource name.

## Added

- `IpadicDictionaryLoader.fromClasspath()` and `fromClasspath(ClassLoader)`, like
  `UnidicDictionaryLoader`. The class loader must not be null. The constructor with a directory
  remains; null or blank is the same as `fromClasspath()`.
- `Tokenizer(Dictionary, PartOfSpeech, boolean)` and
  `JapaneseTokenizer(Dictionary, PartOfSpeech, boolean)`: unknown words get the English label of the
  given part of speech. Its conjugation is not used. The constructors with a `String` remain. A
  literal `null` as the second argument is now ambiguous and needs a cast.
- `Morpheme.withPartOfSpeechEnglishLabel(String)`.

## English label in `reflectWith`

`PartOfSpeechAttribute` reflects `partOfSpeech (en)` from the `Morpheme`. The key is always there;
the value is null if there is no label. A tag given only as a string has no label:

| Source of the token | Label |
| --- | --- |
| IPADIC or NAIST-Chasen word | as before |
| Unknown word, through `SenFactory`, `GosenTokenizerFactory` or `dictionaryDir` | as before (`unknown`) |
| Unknown word, `JapaneseTokenizer` with a `String` tag | none; was `unknown` for `未知語` |
| Merged by `CompositeTokenFilter` | that of a merged token with the same tag as the result; otherwise none, even if IPADIC has the tag |
| Made by `CompoundWordFilter`, `CommentFilter` or a custom filter without a label | none; was the label of the tag if IPADIC has it |
| UniDic | none |

UniDic tokens showed an IPADIC label where the tag happened to have the same name. In
unidic-cwj-202512 this affected 14 of 54 tags: `副詞`, `助動詞`, `接続詞`, `連体詞`, `記号-一般`,
`助詞-係助詞`, `助詞-副助詞`, `助詞-接続助詞`, `助詞-格助詞`, `助詞-終助詞`, `名詞-固有名詞-一般`,
`名詞-固有名詞-人名-一般`, `名詞-固有名詞-人名-姓`, `名詞-固有名詞-人名-名`.

## Dictionary in a child class loader

`gosen-lucene` works without the IPADIC module in its own class loader if the application opens the
dictionary and uses a constructor with a core `Tokenizer`.

The code below refers to `IpadicDictionaryLoader`, `IpadicPartOfSpeechMapper` and `SenFactory`
directly, so it must itself run in a class loader where the IPADIC module is visible: the child or
one below it. It cannot run in the parent, whichever class loader it passes to `fromClasspath`.

```java
Dictionary dictionary = IpadicDictionaryLoader.fromClasspath().load();
Tokenizer tokenizer = new JapaneseTokenizer(dictionary,
    new IpadicPartOfSpeechMapper().map(SenFactory.unknownPOS), false);
new GosenAnalyzer(stopwords, stoptags, stemExclusionSet, tokenizer);
```

How to open the dictionary depends on where the `.sen` files are:

| `.sen` files | Call |
| --- | --- |
| Visible to the class loader of the IPADIC module, for example both in the same child | `fromClasspath()` |
| Only in yet another class loader, as a JAR with just the dictionary data | `fromClasspath(classLoader)`, with that class loader |

The argument only selects where the `.sen` files are read from. It does not make the classes of the
IPADIC module visible to the caller.

The constructors with a `dictionaryDir`, the no-argument constructor of `GosenAnalyzer`, and
`GosenTokenizerFactory` use `SenFactory`, so they still need the IPADIC module to be visible from
`gosen-lucene`.

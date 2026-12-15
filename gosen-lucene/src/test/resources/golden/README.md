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
```

Current dictionaries: `ipadic`, `naist-chasen`. Reserved for later: `unidic`
(add `check("unidic", <compiled dir>, false|true)` to the test and regenerate).

Each case in an expected file looks like:

```
=== <case-id>
input: <escaped input>
finalOffset: <offset reported by TokenStream.end()>
tokens: <count>
<index>	<surface>	<start>	<end>	<partOfSpeech>	<basicForm>	<conjType>	<conjForm>	[<readings>]	[<pronunciations>]	<cost>	<S|->
```

`cost` is the per-token value of `CostAttribute`; `S` marks `SentenceStartAttribute`.

## Regenerating

Only when an output change is intended. Regeneration never happens in a normal run.

```
GOSEN_GOLDEN_UPDATE=true ./gradlew :gosen-lucene:test --tests 'com.github.lucene_gosen.lucene.GoldenTokenizationTest' --rerun
git diff gosen-lucene/src/test/resources/golden/
```

(From an IDE: `-Dgosen.golden.update=true`.) On a failing normal run the actual
output is written to `build/golden-actual/<dictionary>/` for `diff -u`.

## Requirements

* Java 21 or later (tested with JDK 21)
* Apache Lucene / Solr 10.x

## Download from Maven Central

* group id : com.github.lucene-gosen
* artifact id : lucene-gosen

There are three types of jar files:

* lucene-gosen-\<version>.jar : Only java library, not include dictionary.
* lucene-gosen-\<version>-ipadic.jar : Java library with IPA dictionary.
* lucene-gosen-\<version>-naist-chasen.jar : Java library with Naist Chasen dictionary

## Installation With Apache Solr 10.x:

1. Download jar file from Maven Central Repository
2. Create <your_solr_home>/<collection_dir>/lib and put this jar file in it.
3. Copy stopwords_ja.txt and stoptags_ja.txt into <your_solr_home>/<collection_dir>/conf/lang
4. Add "text_ja_gosen" fieldtype: see example/schema.xml.snippet for example configuration.

Please refer to `example/` for an example japanese configuration with comments explaining
   what the various configuration options are.

## Installation with Apache Lucene 10.x:

### Using Maven

The following 10.4.0 snippet describes the pre-M1 release layout, not the
separate M1 modules. It is not evidence that 10.4.0 has been published to Maven
Central; build from source if the artifact is unavailable.

Add dependency to pom.xml.

```
    <dependencies>
        <dependency>
            <groupId>com.github.lucene-gosen</groupId>
            <artifactId>lucene-gosen</artifactId>
            <version>10.4.0</version>
            <classifier>ipadic</classifier>
        </dependency>
        ...
    </dependencies>
```

### Non Maven project

1. Download jar file from Maven Central Repository
2. Add this jar file to your classpath, and use GosenAnalyzer, or make your own analyzer from
   the various filters. Its recommended you extend Analyzer to make any custom analyzer!

## Build

You can build the project using Gradle. And you should use `gradlew` command.

Build only jar file without dictionary

```
$ ./gradlew jar
```

Build jar file with IPA dictionary

```
$ ./gradlew jarWithIpadic
```

Build jar file with Naist Chasen dictionary

```
$ ./gradlew jarWithNaistChasen
```

Please note that you should modify the following line in `gradle.properties` if you want to target a different Lucene version.

```
luceneVersion = 10.4.0
```

## Module layout (source builds)

* `gosen-core`: JDK 21 only at runtime; packages `com.github.lucene_gosen.core.*`.
* `gosen-dictionary-ipadic`: core only; Sen binary loading, IPADIC/NAIST-Chasen
  preprocessing, compilation and POS mapping; packages
  `com.github.lucene_gosen.dictionary.ipadic.*`.
* `gosen-dictionary-unidic`: core only; UniDic builder, loader, unknown words and stop
  tags; package `com.github.lucene_gosen.dictionary.unidic`. It is not part of the combined
  jars, and the UniDic data are built separately. See
  [gosen-dictionary-unidic/README.md](gosen-dictionary-unidic/README.md).
* `gosen-lucene`: core, the IPADIC adapter, Lucene 10.4.0 and icu4j; packages
  `com.github.lucene_gosen.lucene.*`, including all analysis factories.

Build the separate libraries with `./gradlew :gosen-core:jar :gosen-dictionary-ipadic:jar :gosen-lucene:jar`.
The jars are under each module's `build/libs/`. Use all three jars with the Lucene
adapter. These separate jars do not bundle a compiled dictionary or runtime dependencies.
The dictionary adapter jar and sources jar own IPADIC's
`pos-translations.properties`. The adapter reads it and puts the English label into
each `PartOfSpeech`, so the dictionary adapter may be in a child class loader of
`gosen-lucene`. In that arrangement, open the dictionary yourself and use the constructors of
`GosenTokenizer` and `GosenAnalyzer` that take a core `Tokenizer`; those with a `dictionaryDir`,
and `GosenTokenizerFactory`, need the adapter in the class loader of `gosen-lucene`.
Also provide compiled dictionary resources (IPADIC or NAIST Chasen) under
`com/github/lucene_gosen/dictionary/ipadic/` on the classpath, or configure an explicit
`dictionaryDir` pointing to the directory containing the `.sen` files. Add
icu4j 77.1 and the Lucene dependencies declared in `gosen-lucene/build.gradle`
to the runtime classpath when installing jars manually.

The root `jar`, dictionary jar and `dist` tasks retain combined library
outputs under `build/libs/`. The Maven Central coordinates above describe the
previously published release.

Java imports and Solr factory class references must use the new packages.
For example, use `com.github.lucene_gosen.lucene.GosenTokenizerFactory` in a
Solr schema. Analysis SPI registration is not included in this step.
Compiled dictionary resources now live under `com/github/lucene_gosen/dictionary/ipadic/`;
update explicit dictionary directory paths accordingly. The `.sen` format is unchanged.

The core API accepts an opened, format-independent `Dictionary` and supports
both text and Reader input. Import `DictionaryLoader` from
`com.github.lucene_gosen.core.dictionary.spi`, the model from
`com.github.lucene_gosen.core.dictionary`, `JapaneseTokenizer` from
`com.github.lucene_gosen.core.tokenizers.ja`, and `IpadicDictionaryLoader`
and `IpadicPartOfSpeechMapper` from `com.github.lucene_gosen.dictionary.ipadic`:

```java
DictionaryLoader loader = new IpadicDictionaryLoader(dictionaryDir);
Dictionary dictionary = loader.load();
TextTokenizer tokenizer = new TextTokenizer(
    new JapaneseTokenizer(dictionary, new IpadicPartOfSpeechMapper().map("未知語"), false));
List<Token> snapshot = tokenizer.tokenize("東京都"); // owned, unmodifiable list
TokenCursor cursor = tokenizer.tokenize(reader);    // caller owns the Reader
for (Token token; (token = cursor.next()) != null; ) {
  System.out.println(token.getSurface());
}
int finalOffset = cursor.end();
```

`IpadicDictionaryLoader.fromClasspath(classLoader)` reads the compiled dictionary through
the given class loader.

`Token` is an immutable result containing a `Morpheme`, surface, UTF-16 range,
accumulated Viterbi cost and sentence-start flag. Retained tokens survive later
analysis and cursor resets. Use constructors or `at(start, sentenceStart)` to
create replacement values instead of setters. Overloads taking a reuse list
still return the list selected by the filter chain; use the returned value.

`StreamFilter.postProcess` may return an unmodifiable replacement list. A null
result is treated as an empty list before the next filter is applied. In-memory
`TextTokenizer` overloads do not declare checked `IOException`; I/O failures from
custom `Tokenizer` implementations are wrapped in `UncheckedIOException`. Reader
cursors and legacy `StringTagger.analyze` retain checked `IOException` propagation.

`TokenCursor`, used directly by the Lucene adapter, retains Unicode sentence
boundaries, the 4096-character buffer, and `next`, `reset`, and `end`.
`StringTagger` and `StreamTagger2` are deprecated compatibility facades.
`StreamTagger` retains its distinct legacy 256-character Reader behavior,
including its empty-buffer handling, and is also deprecated.

The mutable `Node` API and `CToken` dictionary results have been removed.
Dictionary and tokenizer searches return ordered immutable `Candidate` values
referencing the same decoded `Morpheme` model; path costs and predecessors belong
to the lattice. Fixed-length Sen storage entries are confined to the compiler
and dictionary loader as `com.github.lucene_gosen.dictionary.ipadic.compiler.SenToken`. A full migration guide is planned
for M5.

Run all tests, including golden snapshots, with `./gradlew test`.

M2 step 1 API changes are listed in [docs/m2-step1-api-changes.md](docs/m2-step1-api-changes.md),
those of M2 step 4-2 (UniDic) in [docs/m2-step4-2-api-changes.md](docs/m2-step4-2-api-changes.md),
and those of M2 step 5 (class loaders) in [docs/m2-step5-api-changes.md](docs/m2-step5-api-changes.md).

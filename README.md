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

## M1 module layout (source builds)

* `gosen-core`: JDK 21 only at runtime; packages `com.github.lucene_gosen.core.*`.
* `gosen-lucene`: core, Lucene 10.4.0 and icu4j; packages
  `com.github.lucene_gosen.lucene.*`, including all analysis factories.

Build the separate libraries with `./gradlew :gosen-core:jar :gosen-lucene:jar`.
The jars are under each module's `build/libs/`. Use both jars with the Lucene
adapter. These separate jars do not bundle a compiled dictionary or runtime dependencies.
As a temporary M1 bridge, the `gosen-lucene` jar and sources jar include IPADIC's
`pos-translations.properties` for English POS display labels. M2 will remove this
bundling together with the bridge.
Also provide compiled dictionary resources (IPADIC or NAIST Chasen) under
`com/github/lucene_gosen/core/` on the classpath, or configure an explicit
`dictionaryDir` pointing to the directory containing the `.sen` files. Add
icu4j 77.1 and the Lucene dependencies declared in `gosen-lucene/build.gradle`
to the runtime classpath when installing jars manually.

The root `jar`, dictionary jar and `dist` tasks retain combined library
outputs under `build/libs/`. The Maven Central coordinates above describe the
previously published release.

Java imports and Solr factory class references must use the new packages.
For example, use `com.github.lucene_gosen.lucene.GosenTokenizerFactory` in a
Solr schema. Analysis SPI registration is not included in this step.
Compiled dictionary resources now live under `com/github/lucene_gosen/core/`;
update explicit dictionary directory paths accordingly. The `.sen` format is unchanged.

`StreamTagger` retains its legacy 256-character reader behavior and stream
filters. `StreamTagger2`, used by the Lucene tokenizer, uses Unicode sentence
boundaries with a 4096-character buffer and exposes `next`, `reset`, and `end`.
They are distinct APIs, not drop-in replacements. A full migration guide is
planned for M5.

Run all tests, including golden snapshots, with `./gradlew test`.

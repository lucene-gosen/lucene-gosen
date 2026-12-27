package com.github.lucene_gosen.dictionary.unidic;

import com.github.lucene_gosen.core.dictionary.Candidate;
import com.github.lucene_gosen.core.dictionary.Dictionary;
import com.github.lucene_gosen.core.dictionary.Morpheme;
import com.github.lucene_gosen.core.dictionary.PartOfSpeech;
import com.github.lucene_gosen.core.trie.CharIterator;
import java.io.IOException;
import java.util.*;

/** Opened UniDic dictionary. Immutable and safe for concurrent use.
 *
 * <p>Analyze text with {@link UnidicTokenizer}, which applies the unknown-word
 * definitions of the dictionary. In each {@link Morpheme}, basicForm is orthBase,
 * readings has kana and pronunciations has pron.
 */
public final class UnidicDictionary extends Dictionary {
  private final UnidicData data;
  private final ConnectionMatrix matrix;
  private final CharacterDefinitions characters;
  private final Map<String, List<Candidate>> unknown = new HashMap<>();
  private final PartOfSpeech[] partsOfSpeech;
  private final String[] labels;
  private final Candidate bos = new Candidate(null, (short) 0, (short) 0, (short) 0, (short) 0, 0, 0, 0);

  UnidicDictionary(UnidicData data, ConnectionMatrix matrix) throws IOException {
    this.data = data; this.matrix = matrix;
    data.checkConnectionIds(matrix.leftSize(), matrix.rightSize());
    var mapper = new UnidicPartOfSpeechMapper();
    partsOfSpeech = new PartOfSpeech[data.partOfSpeechCount()];
    labels = new String[partsOfSpeech.length];
    for (int i = 0; i < labels.length; i++) {
      partsOfSpeech[i] = mapper.map(data.partOfSpeech(i));
      labels[i] = partsOfSpeech[i].label();
    }
    characters = new CharacterDefinitions(data.characterDefinitions());
    for (String line : data.unknownDefinitions().split("\r?\n")) {
      if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
      var row = Binary.csv(line);
      if (row.size() < 10) throw new IOException("Invalid unk.def row: " + line);
      int left = Binary.id(row.get(1)), right = Binary.id(row.get(2)), cost = Binary.integer(row.get(3));
      if (left >= matrix.leftSize() || right >= matrix.rightSize() || cost != (short) cost)
        throw new IOException("Invalid unk.def row: " + line);
      var pos = mapper.map(row.subList(4, 10));
      var morpheme = new Morpheme(pos.label(), pos.conjugationalType(), pos.conjugationalForm(),
          "*", List.of(), List.of(), null);
      unknown.computeIfAbsent(row.get(0), k -> new ArrayList<>())
          .add(new Candidate(morpheme, (short) 0, (short) right, (short) left, (short) cost, 0, 0, 0));
    }
    for (String name : characters.names())
      if (!unknown.containsKey(name)) throw new IOException("unk.def has no entry for " + name);
  }

  /** Version label recorded when the dictionary was built.
   * @return for example {@code unidic-cwj-202512}
   */
  public String version() { return data.metadata().unidicVersion(); }

  ConnectionMatrix matrix() { return matrix; }
  CharacterDefinitions characters() { return characters; }
  /** Unknown-word templates in unk.def order. */
  List<Candidate> unknown(CharacterDefinitions.Category category) { return unknown.get(category.name()); }

  @Override public Candidate getBOSToken() { return bos; }
  @Override public Candidate getEOSToken() { return bos; }
  /** First template of the DEFAULT category. {@link UnidicTokenizer} selects by character instead. */
  @Override public Candidate getUnknownToken() { return unknown.get("DEFAULT").get(0); }

  @Override
  public int getCost(Candidate previous, Candidate left, Candidate right) {
    return matrix.get(left.rcAttr1(), right.lcAttr()) + right.dictionaryCost();
  }

  /** Matches by increasing length; homographs keep the order of lex.csv. */
  @Override
  public List<Candidate> commonPrefixSearch(CharIterator iterator) {
    var result = new ArrayList<Candidate>();
    data.prefixes(iterator, (length, from, to) -> {
      for (int id = from; id < to; id++) result.add(candidate(id, length));
    });
    return Collections.unmodifiableList(result);
  }

  private Candidate candidate(int id, int length) {
    int group = data.partOfSpeechGroup(id);
    var pos = partsOfSpeech[group];
    var f = data.features(id);
    String kana = value(f.kana()), pron = value(f.pron());
    var morpheme = new Morpheme(labels[group], pos.conjugationalType(), pos.conjugationalForm(),
        f.orthBase(), kana.isEmpty() ? List.of() : List.of(kana), pron.isEmpty() ? List.of() : List.of(pron), null,
        value(f.lemma()), f.orthBase(), value(f.lForm()), kana, pron);
    var entry = data.entry(id);
    return new Candidate(morpheme, (short) 0, (short) entry.rightId(), (short) entry.leftId(), entry.cost(),
        0, length, length);
  }
  private static String value(String feature) { return feature.equals("*") ? "" : feature; }
}

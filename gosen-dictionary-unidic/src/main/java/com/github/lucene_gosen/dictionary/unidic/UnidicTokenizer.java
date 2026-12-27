package com.github.lucene_gosen.dictionary.unidic;

import com.github.lucene_gosen.core.dictionary.Candidate;
import com.github.lucene_gosen.core.dictionary.SentenceIterator;
import com.github.lucene_gosen.core.dictionary.Tokenizer;
import java.util.*;

/** Looks up UniDic words and makes unknown words from char.def and unk.def in the
 * same way as MeCab 0.996. Immutable; one instance can serve many
 * {@link com.github.lucene_gosen.core.TextTokenizer}s and threads.
 *
 * <p>Space, TAB, LF and CR never become tokens. MeCab would make an unknown word
 * from CR.
 */
public final class UnidicTokenizer extends Tokenizer {
  /** MeCab's default for the characters that may follow the first one in a group.
   * It does not read the max-grouping-size of the dictionary's dicrc.
   */
  private static final int MAX_GROUPING = 24;
  private final UnidicDictionary dictionary;

  /**
   * @param dictionary opened UniDic dictionary
   * @param tokenizeUnknownKatakana false follows the KATAKANA settings of char.def, as
   *     MeCab does. True makes unknown words of one character from katakana, and only
   *     where no dictionary word starts, like the same option for IPADIC.
   */
  public UnidicTokenizer(UnidicDictionary dictionary, boolean tokenizeUnknownKatakana) {
    super(dictionary, dictionary.getUnknownToken().morpheme().partOfSpeech(), tokenizeUnknownKatakana);
    this.dictionary = dictionary;
  }

  /** Unknown word for a reading constraint, based on the category of the first character. */
  @Override
  public Candidate getUnknownCandidate(char[] surface, int start, int length, int span) {
    var category = dictionary.characters().get(Character.codePointAt(surface, start));
    return dictionary.unknown(category).get(0).at(start, length, span);
  }

  @Override
  public List<Candidate> lookup(SentenceIterator iterator, char[] surface) {
    int origin = iterator.origin(), skipped = iterator.skippedCharCount();
    // Order matters: among equal costs, the lattice prefers the candidate listed first.
    // MeCab also prefers the first dictionary entry, and known words to unknown words.
    var result = new ArrayList<Candidate>();
    for (var match : dictionary.commonPrefixSearch(iterator))
      result.add(match.at(origin, match.length(), match.length() + skipped));

    iterator.rewindToOrigin();
    if (!iterator.hasNext()) return result;
    var characters = dictionary.characters();
    var first = characters.get(next(iterator));
    boolean split = isTokenizeUnknownKatakan() && first.name().equals("KATAKANA");
    if (!result.isEmpty() && (split || !first.invoke())) return result;

    // Categories and end positions of the characters that decide the unknown words.
    int limit = split ? 1 : Math.max(MAX_GROUPING, first.length()) + 2;
    var categories = new CharacterDefinitions.Category[limit];
    int[] ends = new int[limit];
    categories[0] = first;
    ends[0] = length(surface, origin);
    int count = 1;
    while (count < limit && iterator.hasNext()) {
      categories[count] = characters.get(next(iterator));
      ends[count] = ends[count - 1] + length(surface, origin + ends[count - 1]);
      count++;
    }

    int grouped = -1;
    if (first.group() && !split) {
      int last = 0;
      while (last + 1 < count && categories[last].isKindOf(categories[last + 1])) last++;
      if (last <= MAX_GROUPING) {
        add(result, first, origin, ends[last], skipped);
        grouped = last;
      }
    }
    for (int i = 0; i < first.length() && !split; i++) {
      if (i == grouped) break; // same word as the group
      add(result, first, origin, ends[i], skipped);
      if (i + 1 == count || !first.isKindOf(categories[i + 1])) break;
    }
    if (result.isEmpty()) add(result, first, origin, ends[0], skipped);
    return result;
  }

  private void add(List<Candidate> result, CharacterDefinitions.Category category, int origin, int length, int skipped) {
    for (var template : dictionary.unknown(category)) result.add(template.at(origin, length, length + skipped));
  }
  private static int length(char[] surface, int index) {
    return Character.charCount(Character.codePointAt(surface, index));
  }
  /** Next code point; an unpaired surrogate is returned as it is. */
  private static int next(SentenceIterator iterator) {
    char high = iterator.next();
    if (Character.isHighSurrogate(high) && iterator.hasNext() && Character.isLowSurrogate(iterator.current()))
      return Character.toCodePoint(high, iterator.next());
    return high;
  }
}

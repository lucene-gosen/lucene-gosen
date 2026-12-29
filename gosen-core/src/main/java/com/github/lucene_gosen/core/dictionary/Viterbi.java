/*
 * Copyright (C) 2002-2007
 * Taku Kudoh <taku-ku@is.aist-nara.ac.jp>
 * Takashi Okamoto <tora@debian.org>
 * Matt Francis <asbel@neosheffield.co.uk>
 * 
 * This library is free software; you can redistribute it and/or modify it under
 * the terms of the GNU Lesser General Public License as published by the Free
 * Software Foundation; either version 2.1 of the License, or any later version.
 * 
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more
 * details.
 * 
 * You should have received a copy of the GNU Lesser General Public License
 * along with this library; if not, write to the Free Software Foundation, Inc.,
 * 59 Temple Place, Suite 330, Boston, MA 02111-1307 USA
 * 
 */

package com.github.lucene_gosen.core.dictionary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * An implementation of the Viterbi algorithm used to find the most likely
 * sequence of morphemes comprising a sentence
 * 
 * <p><b>Thread Safety</b>: Objects of this class are <b>NOT</b> thread safe and
 * should not be accessed simultaneously by multiple threads. Multiple analyzers
 * can share an opened dictionary, keeping its storage independent of analyzer state.
 */
public class Viterbi {
  
  /**
   * The Tokenizer used to decompose the sentence into prospective morphemes
   */
  private final Tokenizer tokenizer;
  
  /** Connect candidates in lookup order; bucket order and <= preserve tie breaking. */
  private void calculateConnectionCosts(Lattice lattice, int position, int limit,
      List<Candidate> candidates, Sentence sentence) throws IOException {
    for (Candidate candidate : candidates) {
      Lattice.Entry best = null;
      int bestCost = Integer.MAX_VALUE;
      List<Lattice.Entry> predecessors = lattice.endingAt(position);
      for (int i = predecessors.size() - 1; i >= 0; i--) {
        Lattice.Entry left = predecessors.get(i);
        int cost = left.cost + tokenizer.getDictionary().getCost(
            left.previousCandidate(), left.node, candidate);
        if (cost <= bestCost) {
          best = left;
          bestCost = cost;
        }
      }
      Lattice.Entry connected = lattice.add(position + candidate.span(), candidate, best, bestCost);
      if (candidate.rcAttr2() != 0) {
        expandRcAttr2Successors(lattice, position, limit, connected, sentence);
      }
    }
  }

  /**
   * Retain the extra predecessor context for rcAttr2 by expanding one successor
   * layer immediately. This is deliberately not recursive. The origin-count
   * rewind and equality guard reproduce the legacy iterator behavior, including
   * skipped characters and reading constraints.
   */
  private void expandRcAttr2Successors(Lattice lattice, int position, int limit,
      Lattice.Entry left, Sentence sentence) throws IOException {
    SentenceIterator iterator = sentence.iterator();
    int end = position + left.node.span();
    if (end == limit) {
      return;
    }
    int origin = 0;
    for (int i = 0; i <= end; i++) {
      if (iterator.hasNextOrigin()) {
        origin = iterator.nextOrigin();
      }
    }
    if (end != origin) {
      return;
    }
    for (Candidate candidate : lookup(iterator, sentence.getCharacters(), sentence.getReadingConstraint(end))) {
      // The lattice owns each forced connection cost; candidates can be shared.
      int cost = left.cost + tokenizer.getDictionary().getCost(left.previousCandidate(), left.node, candidate);
      lattice.add(end + candidate.span(), candidate, left, cost);
    }
  }

  /**
   * Looks up potential candidates from the current origin of the given
   * SentenceIterator
   *
   * @param iterator The iterator to search from
   * @param surface The underlying character array
   * @param constraint The reading constraint to apply
   * @return Candidates in tokenizer lookup order
   * @throws IOException
   */
  private List<Candidate> lookup(SentenceIterator iterator, char[] surface, Reading constraint) throws IOException {
    List<Candidate> candidates = lookupCandidates(iterator, surface);
    if (constraint == null) {
      return candidates;
    }
    List<Candidate> filtered = new ArrayList<>();
    for (Candidate node : candidates) {
      if (node.length() == constraint.length && node.morpheme().getReadings().contains(constraint.text)) {
        filtered.add(node);
      }
    }
    if (!filtered.isEmpty()) {
      return filtered;
    }
    Candidate unknownNode = tokenizer.getUnknownCandidate(surface, iterator.origin(), constraint.length,
        constraint.length + iterator.skippedCharCount());
    // Same conjugation as other unknown words of the dictionary: null for IPADIC, "*" for UniDic.
    Morpheme unknown = unknownNode.morpheme();
    unknownNode = unknownNode.withMorpheme(new Morpheme(
        unknown.getPartOfSpeech(), unknown.getConjugationalType(), unknown.getConjugationalForm(), "*",
        new String[] { constraint.text }, new String[0], unknown.getAdditionalInformation())
        .withPartOfSpeechEnglishLabel(unknown.getPartOfSpeechEnglishLabel()));
    return List.of(unknownNode);
  }

  private List<Candidate> lookupCandidates(SentenceIterator iterator, char[] surface) throws IOException {
    return tokenizer.lookup(iterator, surface);
  }

  /**
   * Gets the possible tokens from a Sentence at a given position. Any reading
   * constraints on the Sentence are ignored
   *
   * @param sentence The Sentence to search within
   * @param position The position to search at
   * @return A list of possible Tokens
   * @throws IOException
   */
  public List<Token> getPossibleTokens(Sentence sentence, int position) throws IOException {
    String sentenceString = new String(sentence.getCharacters());
    List<Token> tokenList = new ArrayList<Token>();
    for (Candidate node : lookupCandidates(sentence.unconstrainedIterator(position), sentence.getCharacters())) {
      tokenList.add(node.toToken(sentenceString, 0));
    }

    return tokenList;
  }
  
  /**
   * Analyses a sentence to find the most likely sequence of morphemes
   *
   * @param sentence The sentence to analyse
   * @return The most likely list of morphemes
   * @throws IOException
   */
  public List<Token> getBestTokens(Sentence sentence, List<Token> reuse) throws IOException {
    SentenceIterator iterator = sentence.iterator();
    int length = iterator.length();
    char[] surface = sentence.getCharacters();
    
    Lattice lattice = new Lattice(length, tokenizer.getBOSCandidate(), tokenizer.getEOSCandidate());
    while (iterator.hasNextOrigin()) {
      int position = iterator.nextOrigin();
      int base = position - iterator.skippedCharCount();
      if (!lattice.endingAt(base).isEmpty()) {
        calculateConnectionCosts(lattice, base, length,
            lookup(iterator, surface, sentence.getReadingConstraint(position)), sentence);
      }
    }
    for (int position = length; position >= 0; position--) {
      if (!lattice.endingAt(position).isEmpty()) {
        calculateConnectionCosts(lattice, position, length, List.of(lattice.eos), sentence);
        break;
      }
    }
    String sentenceString = new String(sentence.getCharacters());
    List<Token> tokenList = reuse;
    tokenList.clear();
    for (Lattice.Entry entry : lattice.bestPath()) {
      tokenList.add(entry.node.toToken(sentenceString, entry.cost));
    }

    return tokenList;
  }
  
  /** @deprecated use {@link #getBestTokens(Sentence, List)} instead */
  @Deprecated
  public List<Token> getBestTokens(Sentence sentence) throws IOException {
    return getBestTokens(sentence, new ArrayList<Token>());
  }
  
  /**
   * Creates a Viterbi instance using the given Tokenizer
   * 
   * @param tokenizer The Tokenizer to use
   */
  public Viterbi(Tokenizer tokenizer) {
    this.tokenizer = tokenizer;
  }
}

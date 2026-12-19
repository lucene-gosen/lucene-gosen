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
 * should not be accessed simultaneously by multiple threads. Note that creating
 * additional instances using {@link com.github.lucene_gosen.core.SenFactory} is relatively
 * cheap in both memory and time
 */
public class Viterbi {
  
  /**
   * The Tokenizer used to decompose the sentence into prospective morphemes
   */
  private final Tokenizer tokenizer;
  
  /** Connect candidates in lookup order; bucket order and <= preserve tie breaking. */
  private void calculateConnectionCosts(Lattice lattice, int position, int limit,
      List<Node> candidates, Sentence sentence) throws IOException {
    for (Node candidate : candidates) {
      Lattice.Entry best = null;
      int bestCost = Integer.MAX_VALUE;
      List<Lattice.Entry> predecessors = lattice.endingAt(position);
      for (int i = predecessors.size() - 1; i >= 0; i--) {
        Lattice.Entry left = predecessors.get(i);
        int cost = left.cost + tokenizer.getDictionary().getCost(
            left.previousNode(), left.node, candidate);
        if (cost <= bestCost) {
          best = left;
          bestCost = cost;
        }
      }
      Lattice.Entry connected = lattice.add(position + candidate.span, candidate, best, bestCost);
      if (candidate.rcAttr2 != 0) {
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
    int end = position + left.node.span;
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
    for (Node candidate : lookup(iterator, sentence.getCharacters(), sentence.getReadingConstraint(end))) {
      // Each forced connection owns its token cost, independently of normal lookup.
      Node successor = candidate.clone();
      int cost = left.cost + tokenizer.getDictionary().getCost(left.previousNode(), left.node, successor);
      lattice.add(end + successor.span, successor, left, cost);
    }
  }

  /**
   * Looks up potential Nodes from the current origin of the given
   * SentenceIterator
   *
   * @param iterator The iterator to search from
   * @param surface The underlying character array
   * @param constraint The reading constraint to apply
   * @return Candidates in tokenizer lookup order
   * @throws IOException
   */
  private List<Node> lookup(SentenceIterator iterator, char[] surface, Reading constraint) throws IOException {
    List<Node> candidates = lookupCandidates(iterator, surface);
    if (constraint == null) {
      return candidates;
    }
    List<Node> filtered = new ArrayList<>();
    for (Node node : candidates) {
      if (node.length == constraint.length && node.morpheme.getReadings().contains(constraint.text)) {
        filtered.add(node);
      }
    }
    if (!filtered.isEmpty()) {
      return filtered;
    }
    Node unknownNode = tokenizer.getUnknownNode(surface, iterator.origin(), constraint.length,
        constraint.length + iterator.skippedCharCount());
    unknownNode.morpheme = new Morpheme(unknownNode.morpheme.getPartOfSpeech(), null, null, "*",
        new String[] { constraint.text }, new String[0], unknownNode.morpheme.getAdditionalInformation());
    return List.of(unknownNode);
  }

  /** Adapt the existing tokenizer chain at the boundary; lattice state uses lists. */
  private List<Node> lookupCandidates(SentenceIterator iterator, char[] surface) throws IOException {
    List<Node> candidates = new ArrayList<>();
    for (Node node = tokenizer.lookup(iterator, surface); node != null; node = node.rnext) {
      candidates.add(node);
    }
    return candidates;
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
    for (Node node : lookupCandidates(sentence.unconstrainedIterator(position), sentence.getCharacters())) {
      tokenList.add(new Token(sentenceString, node));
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
    
    Lattice lattice = new Lattice(length, tokenizer.getBOSNode(), tokenizer.getEOSNode());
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
    for (Node node : lattice.bestPath()) {
      tokenList.add(new Token(sentenceString, node));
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

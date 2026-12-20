/*
 * Copyright (C) 2006-2007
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

import java.util.Objects;

/**
 * Immutable analysis result: decoded morpheme, surface, UTF-16 range and
 * accumulated Viterbi cost. Reader cursors return relocated copies.
 *
 * Equality deliberately ignores sentenceStart, as in the former mutable API.
 */
public record Token(String surface, int cost, int start, int length,
    Morpheme morpheme, boolean sentenceStart) {

  public Token(String surface, int cost, int start, int length, Morpheme morpheme) {
    this(surface, cost, start, length, morpheme, false);
  }

  public Token(String surface, Node node) {
    this(surface.substring(node.start, node.start + node.length),
        node.cost, node.start, node.length, node.morpheme);
  }

  public String getSurface() { return surface; }
  public int getCost() { return cost; }
  public int getStart() { return start; }
  public int getLength() { return length; }
  public Morpheme getMorpheme() { return morpheme; }
  public boolean isSentenceStart() { return sentenceStart; }
  public int end() { return start + length; }

  public Token at(int start, boolean sentenceStart) {
    return new Token(surface, cost, start, length, morpheme, sentenceStart);
  }

  @Override
  public boolean equals(Object object) {
    return object instanceof Token other
        && Objects.equals(surface, other.surface) && cost == other.cost
        && start == other.start && length == other.length
        && Objects.equals(morpheme, other.morpheme);
  }

  @Override
  public int hashCode() {
    return Objects.hash(surface, cost, start, length, morpheme);
  }

  @Override
  public String toString() { return surface; }
}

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

/**
 * Immutable placement and connection metadata for a decoded Morpheme.
 * Contains no path state or links; Lattice entries own predecessor and cost.
 * Dictionary entries have start zero and span equal to length until placed.
 */
public record Candidate(Morpheme morpheme, short rcAttr2, short rcAttr1,
    short lcAttr, short dictionaryCost, int start, int length, int span) {

  public Candidate at(int start, int length, int span) {
    return new Candidate(morpheme, rcAttr2, rcAttr1, lcAttr, dictionaryCost,
        start, length, span);
  }

  public Candidate withMorpheme(Morpheme morpheme) {
    return new Candidate(morpheme, rcAttr2, rcAttr1, lcAttr, dictionaryCost,
        start, length, span);
  }

  public Candidate withDictionaryCost(short cost) {
    return new Candidate(morpheme, rcAttr2, rcAttr1, lcAttr, cost, start, length, span);
  }

  public Token toToken(String surface, int cost) {
    return new Token(surface.substring(start, start + length), cost, start, length, morpheme);
  }
}

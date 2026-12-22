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

import com.github.lucene_gosen.core.trie.CharIterator;
import java.util.List;

/**
 * An opened dictionary, independent of its source or storage format.
 * Implementations must support concurrent reads and return immutable candidates.
 * The owner keeps storage available for the lifetime of the dictionary.
 */
public abstract class Dictionary {
  /** Immutable beginning-of-sentence connection metadata. */
  public abstract Candidate getBOSToken();
  /** Immutable end-of-sentence connection metadata. */
  public abstract Candidate getEOSToken();
  /** Immutable unknown-word connection metadata. */
  public abstract Candidate getUnknownToken();
  /** Connection cost including the right candidate's dictionary cost. */
  public abstract int getCost(Candidate previous, Candidate left, Candidate right);
  /**
   * Fully decoded immutable matches in dictionary order. Advances the iterator
   * by the longest match; empty results contain no sentinel entries.
   */
  public abstract List<Candidate> commonPrefixSearch(CharIterator iterator);
}

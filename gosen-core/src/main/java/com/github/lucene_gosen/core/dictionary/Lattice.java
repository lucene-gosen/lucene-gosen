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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Per-analysis end-position buckets and explicit best-predecessor states. */
final class Lattice {
  static final class Entry {
    final Node node;
    final Entry previous;
    final int cost;

    Entry(Node node, Entry previous, int cost) {
      this.node = node;
      this.previous = previous;
      this.cost = cost;
    }

    Node previousNode() {
      return previous == null ? null : previous.node;
    }
  }

  private final List<List<Entry>> endings;
  private final Entry bos;
  final Node eos;
  private Entry end;

  Lattice(int length, Node bosNode, Node eosNode) {
    endings = new ArrayList<>(length + 1);
    for (int i = 0; i <= length; i++) {
      endings.add(new ArrayList<>());
    }
    // The dictionary's three-node cost calculation needs the extra BOS context.
    Entry context = new Entry(bosNode.prev, null, 0);
    bos = new Entry(bosNode, context, bosNode.cost);
    eos = eosNode;
    endings.get(0).add(bos);
    // Preserve the legacy initialization even for an empty sentence.
    endings.get(length).clear();
  }

  List<Entry> endingAt(int position) {
    return endings.get(position);
  }

  Entry add(int position, Node node, Entry previous, int cost) {
    Entry entry = new Entry(node, previous, cost);
    node.cost = cost; // Token exposes the accumulated cost.
    endings.get(position).add(entry);
    if (node == eos) {
      end = entry;
    }
    return entry;
  }

  List<Node> bestPath() {
    List<Node> path = new ArrayList<>();
    Entry entry = end == null ? null : end.previous;
    while (entry != null && entry != bos) {
      path.add(entry.node);
      entry = entry.previous;
    }
    // A disconnected EOS never produced a BOS-to-EOS path in the old lattice.
    if (entry != bos) {
      return List.of();
    }
    Collections.reverse(path);
    return path;
  }
}

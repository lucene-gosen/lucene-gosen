package com.github.lucene_gosen.core.dictionary;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LatticeTest {
  @Test
  public void preservesInsertionOrderAndIndependentPredecessorStates() {
    Node bos = new Node();
    bos.prev = new Node();
    Node eos = new Node();
    Lattice lattice = new Lattice(3, bos, eos);
    Lattice.Entry beginning = lattice.endingAt(0).get(0);
    assertSame(bos.prev, beginning.previousNode());
    Node first = new Node();
    Node second = new Node();
    Lattice.Entry a = lattice.add(1, first, beginning, 12);
    Lattice.Entry b = lattice.add(1, second, beginning, 12);
    assertEquals(List.of(a, b), lattice.endingAt(1));
    Node successor = new Node();
    Lattice.Entry continued = lattice.add(2, successor, a, 19);
    lattice.add(3, eos, continued, 23);
    assertEquals(List.of(first, successor), lattice.bestPath());
    assertEquals(19, successor.cost);
    assertNull(first.prev);
    assertNull(first.next);
    assertNull(first.lnext);
  }

  @Test
  public void preservesEmptySentenceInitialization() {
    Lattice lattice = new Lattice(0, new Node(), new Node());
    assertTrue(lattice.endingAt(0).isEmpty());
    assertTrue(lattice.bestPath().isEmpty());
  }

  @Test
  public void connectedEosWithoutMorphemesHasEmptyPath() {
    Node eos = new Node();
    Lattice lattice = new Lattice(2, new Node(), eos);
    lattice.add(0, eos, lattice.endingAt(0).get(0), 0);
    assertTrue(lattice.bestPath().isEmpty());
  }
  @Test
  public void disconnectedEosWithNullPredecessorHasEmptyPath() {
    Node eos = new Node();
    Lattice lattice = new Lattice(2, new Node(), eos);
    lattice.add(2, eos, null, 0);
    assertTrue(lattice.bestPath().isEmpty());
  }

  @Test
  public void disconnectedEosDiscardsUnattachedIntermediatePath() {
    Node eos = new Node();
    Lattice lattice = new Lattice(2, new Node(), eos);
    Lattice.Entry unattached = lattice.add(1, new Node(), null, 0);
    lattice.add(2, eos, unattached, 0);
    assertTrue(lattice.bestPath().isEmpty());
  }
}

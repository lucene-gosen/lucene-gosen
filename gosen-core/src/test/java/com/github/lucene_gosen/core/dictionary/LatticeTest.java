package com.github.lucene_gosen.core.dictionary;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LatticeTest {
  @Test
  public void preservesInsertionOrderAndIndependentPredecessorStates() {
    Candidate bos = candidate();
    Candidate eos = candidate();
    Lattice lattice = new Lattice(3, bos, eos);
    Lattice.Entry beginning = lattice.endingAt(0).get(0);
    assertSame(bos, beginning.previousCandidate());
    Candidate first = candidate();
    Candidate second = candidate();
    Lattice.Entry a = lattice.add(1, first, beginning, 12);
    Lattice.Entry b = lattice.add(1, second, beginning, 12);
    assertEquals(List.of(a, b), lattice.endingAt(1));
    Candidate successor = candidate();
    Lattice.Entry continued = lattice.add(2, successor, a, 19);
    lattice.add(3, eos, continued, 23);
    assertEquals(List.of(a, continued), lattice.bestPath());
    assertEquals(19, continued.cost);
    // Sharing a candidate across paths must not overwrite an earlier path cost.
    lattice.add(2, successor, b, 99);
    assertEquals(19, continued.cost);
    assertSame(successor, continued.node);
  }

  @Test
  public void preservesEmptySentenceInitialization() {
    Lattice lattice = new Lattice(0, candidate(), candidate());
    assertTrue(lattice.endingAt(0).isEmpty());
    assertTrue(lattice.bestPath().isEmpty());
  }

  @Test
  public void connectedEosWithoutMorphemesHasEmptyPath() {
    Candidate eos = candidate();
    Lattice lattice = new Lattice(2, candidate(), eos);
    lattice.add(0, eos, lattice.endingAt(0).get(0), 0);
    assertTrue(lattice.bestPath().isEmpty());
  }
  @Test
  public void disconnectedEosWithNullPredecessorHasEmptyPath() {
    Candidate eos = candidate();
    Lattice lattice = new Lattice(2, candidate(), eos);
    lattice.add(2, eos, null, 0);
    assertTrue(lattice.bestPath().isEmpty());
  }

  @Test
  public void disconnectedEosDiscardsUnattachedIntermediatePath() {
    Candidate eos = candidate();
    Lattice lattice = new Lattice(2, candidate(), eos);
    Lattice.Entry unattached = lattice.add(1, candidate(), null, 0);
    lattice.add(2, eos, unattached, 0);
    assertTrue(lattice.bestPath().isEmpty());
  }
  private Candidate candidate() {
    return new Candidate(null, (short) 0, (short) 0, (short) 0, (short) 0, 0, 0, 0);
  }
}

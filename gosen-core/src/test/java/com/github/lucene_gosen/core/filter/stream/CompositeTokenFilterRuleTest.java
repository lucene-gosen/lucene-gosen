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

package com.github.lucene_gosen.core.filter.stream;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

/**
 * Unit tests for the package-private {@link CompositeTokenFilter.Rule} inner class.
 *
 * <p>The integration tests in {@code CompositeTokenFilterTest} exercise the rule
 * loading and matching pipeline; this class covers the individual Rule methods
 * ({@code getPartOfSpeech}, {@code contains}, {@code remove}, {@code toString})
 * that would otherwise remain uncovered.
 */
public class CompositeTokenFilterRuleTest {

  private CompositeTokenFilter.Rule makeRule(String partOfSpeech, String... members) {
    Set<String> ruleSet = new HashSet<>();
    for (String m : members) {
      ruleSet.add(m);
    }
    return new CompositeTokenFilter.Rule(ruleSet, partOfSpeech);
  }

  @Test
  public void testGetPartOfSpeech() {
    CompositeTokenFilter.Rule rule = makeRule("名詞-数", "名詞-数", "名詞-数記号");
    assertEquals("名詞-数", rule.getPartOfSpeech());
  }

  @Test
  public void testContainsReturnsTrueForMember() {
    CompositeTokenFilter.Rule rule = makeRule("名詞-数", "名詞-数", "名詞-数記号");
    assertTrue(rule.contains("名詞-数"));
    assertTrue(rule.contains("名詞-数記号"));
  }

  @Test
  public void testContainsReturnsFalseForNonMember() {
    CompositeTokenFilter.Rule rule = makeRule("名詞-数", "名詞-数");
    assertFalse(rule.contains("動詞"));
  }

  @Test
  public void testRemoveDeletesMember() {
    CompositeTokenFilter.Rule rule = makeRule("名詞-数", "名詞-数", "名詞-数記号");
    rule.remove("名詞-数記号");
    assertFalse(rule.contains("名詞-数記号"));
    assertTrue(rule.contains("名詞-数"));
  }

  @Test
  public void testRemoveNonExistentIsNoOp() {
    CompositeTokenFilter.Rule rule = makeRule("名詞-数", "名詞-数");
    rule.remove("存在しない");
    assertTrue(rule.contains("名詞-数"));
  }

  @Test
  public void testToStringContainsPartOfSpeech() {
    CompositeTokenFilter.Rule rule = makeRule("名詞-数", "名詞-数");
    String s = rule.toString();
    assertNotNull(s);
    assertTrue("toString should start with partOfSpeech", s.startsWith("名詞-数"));
  }

  @Test
  public void testToStringContainsMember() {
    CompositeTokenFilter.Rule rule = makeRule("名詞-数", "名詞-数記号");
    String s = rule.toString();
    assertTrue("toString should list the member POS", s.contains("名詞-数記号"));
  }

  @Test
  public void testToStringMultipleMembers() {
    CompositeTokenFilter.Rule rule = makeRule("X", "A", "B", "C");
    String s = rule.toString();
    String[] parts = s.split(" ");
    assertEquals("X", parts[0]);
    assertEquals("one POS label and three members", 4, parts.length);
    assertEquals(Set.of("A", "B", "C"),
        new HashSet<>(java.util.Arrays.asList(parts).subList(1, parts.length)));
  }
}

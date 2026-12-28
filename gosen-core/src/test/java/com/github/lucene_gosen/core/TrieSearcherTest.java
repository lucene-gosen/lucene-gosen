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

package com.github.lucene_gosen.core;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.util.NoSuchElementException;

import com.github.lucene_gosen.core.trie.CharIterator;
import com.github.lucene_gosen.core.trie.TrieBuilder;
import com.github.lucene_gosen.core.trie.TrieSearcher;

import static org.junit.Assert.*;
import org.junit.Test;

/**
 * Test for TrieSearcher
 */
public class TrieSearcherTest {
  
  /**
   * Tests basic TrieSearcher functionality
   *
   * @throws Exception 
   */
  @Test
  public void testCharIterator() throws Exception {
    String[] keys = new String[] {
        "a",
        "ab",
        "abc",
        "c",
        "cd",
        "cde",
        "q",
        "qw",
        "qwe",
        "qwer",
        "qwert",
        "qwerty",
        "qwertyu"
    };
    
    int[] values = new int[] {
        101,
        201,
        301,
        401,
        501,
        601,
        701,
        801,
        901,
        1001,
        1101,
        1201,
        1301,
    };
    
    TrieBuilder builder = new TrieBuilder(keys, values, 13);
    File tempFile = Files.createTempFile("tst", null).toFile();
    IntBuffer intBuffer;
    try {
      builder.build(tempFile.getAbsolutePath());
      intBuffer = ByteBuffer.wrap(Files.readAllBytes(tempFile.toPath())).asIntBuffer();
    } finally {
      Files.deleteIfExists(tempFile.toPath());
    }

    final String testString = "qwerty";
    CharIterator iterator = new CharIterator() {
      int i = 0;
      
      public boolean hasNext() {
        return this.i < testString.length();
      }
      
      public char next() throws NoSuchElementException {
        char nextChar = testString.charAt(this.i);
        this.i++;
        return nextChar;
      }
    };
    
    int[] results = new int[256];
    int count = TrieSearcher.commonPrefixSearch(intBuffer, iterator, results);
    
    assertEquals (6, count);
    for (int i = 0; i < 6; i++) {
      assertEquals (values[i + 6], results[i]);
    }
  }

  @Test
  public void grownTrieCanBeDeletedWhileBuilderIsReachable() throws Exception {
    // Expand while inserting the second key, after the first key and its value exist.
    assertGrownTrieCanBeDeleted(new String[]{"a", "b\uffff"}, new int[]{17, 23});
  }

  @Test
  public void grownTrieWithSeveralSiblingsCanBeDeletedWhileBuilderIsReachable() throws Exception {
    // The first sibling fits; the last sibling forces the construction buffer to expand.
    assertGrownTrieCanBeDeleted(new String[]{"a", "ba", "b\uffff"}, new int[]{17, 23, 29});
  }

  @Test
  public void doesNotGrowWhenLastSiblingFitsAtCapacityBoundary() throws Exception {
    // begin + the last sibling's code == 10239, the last valid initial node.
    String[] keys = {"a", "\u27fd"};
    int[] values = {17, 23};
    TrieBuilder builder = new TrieBuilder(keys, values, keys.length);
    var file = Files.createTempFile("boundary-trie", ".trie");
    try {
      builder.build(file.toString());
      assertEquals(1024L * 10 * 8, Files.size(file));
      IntBuffer data = ByteBuffer.wrap(Files.readAllBytes(file)).asIntBuffer();
      assertEquals(1, data.get(10239 * 2 + 1));
      for (int i = 0; i < keys.length; i++) {
        final String key = keys[i];
        int[] results = new int[2];
        CharIterator chars = new CharIterator() {
          int index;
          public boolean hasNext() { return index < key.length(); }
          public char next() { return key.charAt(index++); }
        };
        assertEquals(1, TrieSearcher.commonPrefixSearch(data, chars, results));
        assertEquals(values[i], results[0]);
      }
    } finally {
      Files.deleteIfExists(file);
    }
  }

  @Test
  public void growsWhenFirstSiblingReachesCapacity() throws Exception {
    // code + 1 == 10240: position reaches the first node beyond capacity.
    assertGrownTrieCanBeDeleted(new String[]{"\u27fe"}, new int[]{17});
  }

  @Test
  public void growsWhenLastSiblingReachesCapacity() throws Exception {
    // position fits, but begin + the last sibling's code == 10240.
    assertGrownTrieCanBeDeleted(new String[]{"a", "\u27fe"}, new int[]{17, 23});
  }

  private void assertGrownTrieCanBeDeleted(String[] keys, int[] values) throws Exception {
    TrieBuilder builder = new TrieBuilder(keys, values, keys.length);
    var file = Files.createTempFile("grown-trie", ".trie");
    try {
      builder.build(file.toString());
      assertTrue(Files.size(file) > 1024 * 10 * 8);
      IntBuffer data = ByteBuffer.wrap(Files.readAllBytes(file)).asIntBuffer();
      for (int i = 0; i < keys.length; i++) {
        final String key = keys[i];
        int[] results = new int[2];
        CharIterator chars = new CharIterator() {
          int index;
          public boolean hasNext() { return index < key.length(); }
          public char next() { return key.charAt(index++); }
        };
        assertEquals(1, TrieSearcher.commonPrefixSearch(data, chars, results));
        assertEquals(values[i], results[0]);
      }
      Files.delete(file);
      java.lang.ref.Reference.reachabilityFence(builder);
    } finally {
      Files.deleteIfExists(file);
    }
  }

  @Test
  public void failedBuildReleasesOutputFile() throws Exception {
    TrieBuilder builder = new TrieBuilder(new String[]{"b", "a"}, null, 2);
    var file = Files.createTempFile("failed-trie", ".trie");
    try {
      assertThrows(RuntimeException.class, () -> builder.build(file.toString()));
      assertEquals(0L, Files.size(file));
      Files.delete(file);
      java.lang.ref.Reference.reachabilityFence(builder);
    } finally {
      Files.deleteIfExists(file);
    }
  }

}

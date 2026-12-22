package com.github.lucene_gosen.dictionary.ipadic.compiler;

import static org.junit.Assert.*;

import java.io.IOException;
import org.junit.Test;

public class VirtualTupleListTest {
  @Test
  public void sortsEmptyList() throws Exception {
    try (VirtualTupleList list = new VirtualTupleList()) {
      list.sort();
      assertEquals(0, list.size());
    }
  }

  @Test
  public void roundTripsSingleTuple() throws Exception {
    SenToken token = new SenToken();
    token.rcAttr2 = 1;
    token.rcAttr1 = 2;
    token.lcAttr = 3;
    token.length = 4;
    token.cost = -5;
    token.partOfSpeechIndex = 123456;
    try (VirtualTupleList list = new VirtualTupleList()) {
      list.add("単語", token);
      list.sort();
      assertEquals(1, list.size());
      StringCTokenTuple tuple = list.get(0);
      assertEquals("単語", tuple.key);
      assertEquals(token.rcAttr2, tuple.value.rcAttr2);
      assertEquals(token.rcAttr1, tuple.value.rcAttr1);
      assertEquals(token.lcAttr, tuple.value.lcAttr);
      assertEquals(token.length, tuple.value.length);
      assertEquals(token.cost, tuple.value.cost);
      assertEquals(token.partOfSpeechIndex, tuple.value.partOfSpeechIndex);
    }
  }

  @Test
  public void sortsReverseAndDuplicateKeysIncludingEmptyString() throws Exception {
    String[] keys = {"c", "b", "b", "a", ""};
    try (VirtualTupleList list = new VirtualTupleList()) {
      for (int i = 0; i < keys.length; i++) {
        SenToken token = new SenToken();
        token.partOfSpeechIndex = i;
        list.add(keys[i], token);
      }
      list.sort();
      assertEquals(5, list.size());
      int[] expectedOrder = {4, 3, 1, 2, 0};
      for (int i = 0; i < expectedOrder.length; i++) {
        StringCTokenTuple tuple = list.get(i);
        assertEquals(keys[expectedOrder[i]], tuple.key);
        assertEquals(expectedOrder[i], tuple.value.partOfSpeechIndex);
      }
    }
  }

  @Test
  public void closeFlushesAndClosesOutput() throws Exception {
    VirtualTupleList list = new VirtualTupleList();
    try {
      list.add("buffered", new SenToken());
    } finally {
      list.close();
    }
    assertThrows(IOException.class, list::sort);
    list.close();
  }
}

package com.github.lucene_gosen.dictionary.ipadic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import org.junit.Test;

public class DictionaryUtilTest {
  /** The smallest and largest value of each encoded length. */
  @Test
  public void variableLengthIntegersAtLengthBoundaries() throws Exception {
    int[][] ranges = {{0, 0x7F}, {0x80, 0x3FFF}, {0x4000, 0x1FFFFF}, {0x200000, 0xFFFFFFF},
        {0x10000000, Integer.MAX_VALUE}};
    for (int i = 0; i < ranges.length; i++) {
      for (int value : ranges[i]) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DictionaryUtil.writeVInt(new DataOutputStream(bytes), value);
        assertEquals(i + 1, bytes.size());
        ByteBuffer buffer = ByteBuffer.wrap(bytes.toByteArray());
        assertEquals(value, DictionaryUtil.readVInt(buffer));
        assertFalse(buffer.hasRemaining());
      }
    }
  }
}

/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.github.lucene_gosen.lucene;

import com.github.lucene_gosen.core.SenTestUtil;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import com.github.lucene_gosen.lucene.GosenTokenizer;
import org.apache.lucene.tests.util.LuceneTestCase;
import org.junit.Test;

import java.io.StringReader;
import java.util.HashMap;

import static org.apache.lucene.tests.analysis.BaseTokenStreamTestCase.assertTokenStreamContents;

public class TestGosenPunctuationFilterFactory extends LuceneTestCase {

  @Test
  public void testBogusArgments() throws Exception{
    try{
      new GosenPunctuationFilterFactory(new HashMap<String, String>() {{
        put("bogusArg", "bogusValue");
      }});
      fail();
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("Unknown parameters"));
    }
  }

  @Test
  public void testLegacyArgument() throws Exception {
    try {
      new GosenPunctuationFilterFactory(new HashMap<String, String>() {{
        put("enablePositionIncrements", "true");
      }});
      fail();
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("enablePositionIncrements"));
    }
  }

  @Test
  public void testCreate() throws Exception {
    GosenPunctuationFilterFactory factory = new GosenPunctuationFilterFactory(new HashMap<>());
    Tokenizer tokenizer = new GosenTokenizer(null, SenTestUtil.IPADIC_DIR, false);
    tokenizer.setReader(new StringReader("私は学生です。"));
    TokenStream stream = factory.create(tokenizer);
    assertNotNull(stream);
    assertTokenStreamContents(stream, new String[]{"私", "は", "学生", "です"});
  }
}

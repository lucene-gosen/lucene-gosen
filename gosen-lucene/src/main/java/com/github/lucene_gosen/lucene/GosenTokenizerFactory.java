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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Map;

import com.github.lucene_gosen.core.filter.stream.CompositeTokenFilter;

import com.github.lucene_gosen.lucene.GosenTokenizer;
import org.apache.lucene.analysis.TokenizerFactory;
import org.apache.lucene.util.AttributeFactory;
import org.apache.lucene.util.IOUtils;
import org.apache.lucene.util.ResourceLoader;
import org.apache.lucene.util.ResourceLoaderAware;

/**
 * Factory for {@link GosenTokenizer}.
 * <pre class="prettyprint" >
 * &lt;fieldType name="text_ja" class="solr.TextField"&gt;
 *   &lt;analyzer&gt;
 *     &lt;tokenizer class="com.github.lucene_gosen.lucene.GosenTokenizerFactory"
 *       compositePOS="compositePOS.txt"
 *       dictionaryDir="/opt/dictionary"
 *       tokenizeUnknownKatakana="false / true" /&gt;
 *   &lt;/analyzer&gt;
 * &lt;/fieldType&gt;</pre>
 */
public class GosenTokenizerFactory extends TokenizerFactory implements ResourceLoaderAware {
  
  private CompositeTokenFilter compositeTokenFilter;
  private String dictionaryDir;

  private final String compositePosFile;
  private final String dirVal;
  private final boolean tokenizeUnknownKatakana;

  /**
   * Create a new GosenTokenizerFactory
   * @param args
   */
  public GosenTokenizerFactory(Map<String,String> args) {
    super(args);

    compositePosFile = get(args, "compositePOS");
    dirVal = get(args, "dictionaryDir");
    tokenizeUnknownKatakana = getBoolean(args, "tokenizeUnknownKatakana", false);

    if (!args.isEmpty()){
      throw new IllegalArgumentException("Unknown parameters: " + args);
    }
  }

  @Override
  public void inform(ResourceLoader loader) throws IOException {
    if(compositePosFile != null){
      compositeTokenFilter = new CompositeTokenFilter();
      InputStreamReader isr = null;
      BufferedReader reader = null;
      try{
        isr = new InputStreamReader(loader.openResource(compositePosFile), "UTF-8");
        reader = new BufferedReader(isr);
        compositeTokenFilter.readRules(reader);
      }
      catch(IOException e){
        throw new RuntimeException(e);
      }
      finally {
        try {
          IOUtils.close(reader, isr);
        } catch(IOException e) {
          throw new RuntimeException(e);
        }
      }
    }
    if (dirVal != null) {
      // absolute path or relative path
      dictionaryDir = dirVal;
    }
  }

  @Override
  public GosenTokenizer create(AttributeFactory factory) {
    return new GosenTokenizer(factory, compositeTokenFilter, dictionaryDir, tokenizeUnknownKatakana);
  }
}

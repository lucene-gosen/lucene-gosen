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

import org.apache.lucene.analysis.TokenStream;
import com.github.lucene_gosen.lucene.GosenKatakanaStemFilter;
import org.apache.lucene.analysis.TokenFilterFactory;

import java.util.Map;

/** 
 * Factory for {@link GosenKatakanaStemFilter}.
 * <pre class="prettyprint" >
 * &lt;fieldType name="text_ja" class="solr.TextField"&gt;
 *   &lt;analyzer&gt;
 *     &lt;tokenizer class="com.github.lucene_gosen.lucene.GosenTokenizerFactory"/&gt;
 *     &lt;filter class="com.github.lucene_gosen.lucene.GosenKatakanaStemFilterFactory"/&gt;
 *   &lt;/analyzer&gt;
 * &lt;/fieldType&gt;</pre>
 */
public class GosenKatakanaStemFilterFactory extends TokenFilterFactory {

  public GosenKatakanaStemFilterFactory(Map<String, String> args) {
    super(args);
    if (!args.isEmpty()) {
      throw new IllegalArgumentException("Unknown parameters: " + args);
    }
  }

  public TokenStream create(TokenStream stream) {
    return new GosenKatakanaStemFilter(stream);
  }
}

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

package com.github.lucene_gosen.core;

import java.io.IOException;
import java.io.Reader;
import com.github.lucene_gosen.core.dictionary.Token;

/**
 * Compatibility facade retaining the standard 4096-character Reader behavior.
 * @deprecated use TextTokenizer.tokenize(Reader) and TokenCursor.
 */
@Deprecated
public final class StreamTagger2 {
  private final TokenCursor cursor;

  public StreamTagger2(StringTagger tagger, Reader input) {
    cursor = tagger.tokenize(input);
  }

  public Token next() throws IOException { return cursor.next(); }
  public void reset() throws IOException { cursor.reset(); }
  public void reset(Reader input) throws IOException { cursor.reset(input); }
  public int end() throws IOException { return cursor.end(); }
}

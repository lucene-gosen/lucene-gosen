/*
 * Copyright (C) 2002-2007
 * Takashi Okamoto <tora@debian.org>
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

package com.github.lucene_gosen.core.dictionary;

import java.util.Arrays;
import java.util.List;

/**
 * Immutable, thread-safe, fully decoded morpheme data. Part of speech uses
 * hyphen-separated ChaSen POS categories; basicForm is "*" when unchanged.
 * Readings and pronunciations must be non-null and contain no null elements;
 * both are defensively copied into unmodifiable lists.
 */
public record Morpheme(String partOfSpeech, String conjugationalType,
    String conjugationalForm, String basicForm, List<String> readings,
    List<String> pronunciations, String additionalInformation) {

  public Morpheme {
    readings = List.copyOf(readings);
    pronunciations = List.copyOf(pronunciations);
  }

  public Morpheme(String partOfSpeech, String conjugationalType,
      String conjugationalForm, String basicForm, String[] readings,
      String[] pronunciations, String additionalInformation) {
    this(partOfSpeech, conjugationalType, conjugationalForm, basicForm,
        Arrays.asList(readings), Arrays.asList(pronunciations), additionalInformation);
  }

  /** Reads all data immediately, retaining no reference to the dictionary. */
  public Morpheme(Dictionary dictionary, int partOfSpeechIndex) {
    this(dictionary.readMorpheme(partOfSpeechIndex));
  }

  private Morpheme(Morpheme morpheme) {
    this(morpheme.partOfSpeech, morpheme.conjugationalType,
        morpheme.conjugationalForm, morpheme.basicForm, morpheme.readings,
        morpheme.pronunciations, morpheme.additionalInformation);
  }

  public Morpheme() {
    this(null, null, null, null, List.of(), List.of(), null);
  }

  public String getPartOfSpeech() { return partOfSpeech; }
  public String getConjugationalType() { return conjugationalType; }
  public String getConjugationalForm() { return conjugationalForm; }
  public String getBasicForm() { return basicForm; }
  public List<String> getReadings() { return readings; }
  public List<String> getPronunciations() { return pronunciations; }
  public String getAdditionalInformation() { return additionalInformation; }

  @Override
  public String toString() {
    
    StringBuilder partOfSpeechData = new StringBuilder();
    String[] parts = partOfSpeech == null ? new String[0] : partOfSpeech.split("-");
    for (int i = 0; i < 4; i++) {
      if (i < parts.length) {
        partOfSpeechData.append(parts[i]);
      } else {
        partOfSpeechData.append("*");
      }
      partOfSpeechData.append(",");
      
    }
    
    partOfSpeechData.append(conjugationalType);
    partOfSpeechData.append(",");
    partOfSpeechData.append(conjugationalForm);
    partOfSpeechData.append(",");
    partOfSpeechData.append(basicForm);
    partOfSpeechData.append(",");
    partOfSpeechData.append((readings.size() > 0) ? readings.get(0) : "null");
    partOfSpeechData.append(",");
    partOfSpeechData.append((pronunciations.size() > 0) ? pronunciations.get(0) : "null");
    return partOfSpeechData.toString();
  }

}

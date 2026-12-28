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
import java.util.Objects;

/**
 * Immutable, thread-safe, fully decoded morpheme data. Part of speech uses
 * dictionary-provided POS labels; basicForm is "*" when unchanged.
 * Readings and pronunciations must be non-null and contain no null elements;
 * both are defensively copied into unmodifiable lists.
 *
 * <p>lemma, orthBase, lForm, kana and pron hold UniDic features. They are never
 * null: a dictionary without the feature (IPADIC, NAIST-Chasen), an unknown word
 * or a feature without a value has the empty string.
 *
 * @param partOfSpeech POS label of the dictionary
 * @param conjugationalType conjugation type
 * @param conjugationalForm conjugation form
 * @param basicForm base form in the orthography of the text; orthBase for UniDic
 * @param readings readings of the surface form
 * @param pronunciations pronunciations of the surface form
 * @param additionalInformation free-form data attached by filters
 * @param lemma lexeme, possibly with a gloss (UniDic lemma, e.g. "テスト-test")
 * @param orthBase base form in the orthography of the text (UniDic orthBase)
 * @param lForm reading of the lexeme (UniDic lForm)
 * @param kana reading of the surface form (UniDic kana)
 * @param pron pronunciation of the surface form (UniDic pron)
 * @param partOfSpeechEnglishLabel {@link PartOfSpeech#englishLabel()} of the part of speech;
 *     null if there is none. It is for display only, so {@code equals}, {@code hashCode}
 *     and {@code toString} ignore it.
 */
public record Morpheme(String partOfSpeech, String conjugationalType,
    String conjugationalForm, String basicForm, List<String> readings,
    List<String> pronunciations, String additionalInformation,
    String lemma, String orthBase, String lForm, String kana, String pron,
    String partOfSpeechEnglishLabel) {

  public Morpheme {
    readings = List.copyOf(readings);
    pronunciations = List.copyOf(pronunciations);
    lemma = lemma == null ? "" : lemma;
    orthBase = orthBase == null ? "" : orthBase;
    lForm = lForm == null ? "" : lForm;
    kana = kana == null ? "" : kana;
    pron = pron == null ? "" : pron;
  }

  /** Morpheme without an English part-of-speech label. */
  public Morpheme(String partOfSpeech, String conjugationalType,
      String conjugationalForm, String basicForm, List<String> readings,
      List<String> pronunciations, String additionalInformation,
      String lemma, String orthBase, String lForm, String kana, String pron) {
    this(partOfSpeech, conjugationalType, conjugationalForm, basicForm, readings,
        pronunciations, additionalInformation, lemma, orthBase, lForm, kana, pron, null);
  }

  /** Morpheme without UniDic features. */
  public Morpheme(String partOfSpeech, String conjugationalType,
      String conjugationalForm, String basicForm, List<String> readings,
      List<String> pronunciations, String additionalInformation) {
    this(partOfSpeech, conjugationalType, conjugationalForm, basicForm,
        readings, pronunciations, additionalInformation, "", "", "", "", "");
  }

  /** Morpheme without UniDic features. */
  public Morpheme(String partOfSpeech, String conjugationalType,
      String conjugationalForm, String basicForm, String[] readings,
      String[] pronunciations, String additionalInformation) {
    this(partOfSpeech, conjugationalType, conjugationalForm, basicForm,
        Arrays.asList(readings), Arrays.asList(pronunciations), additionalInformation);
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
  public String getLemma() { return lemma; }
  public String getOrthBase() { return orthBase; }
  public String getLForm() { return lForm; }
  public String getKana() { return kana; }
  public String getPron() { return pron; }
  public String getPartOfSpeechEnglishLabel() { return partOfSpeechEnglishLabel; }

  /**
   * Changes only the English part-of-speech label.
   *
   * @param label the new label, or null for none
   * @return a morpheme that is equal to this one
   */
  public Morpheme withPartOfSpeechEnglishLabel(String label) {
    return new Morpheme(partOfSpeech, conjugationalType, conjugationalForm, basicForm, readings,
        pronunciations, additionalInformation, lemma, orthBase, lForm, kana, pron, label);
  }

  @Override
  public boolean equals(Object object) {
    return object instanceof Morpheme other
        && Objects.equals(partOfSpeech, other.partOfSpeech)
        && Objects.equals(conjugationalType, other.conjugationalType)
        && Objects.equals(conjugationalForm, other.conjugationalForm)
        && Objects.equals(basicForm, other.basicForm)
        && readings.equals(other.readings) && pronunciations.equals(other.pronunciations)
        && Objects.equals(additionalInformation, other.additionalInformation)
        && lemma.equals(other.lemma) && orthBase.equals(other.orthBase)
        && lForm.equals(other.lForm) && kana.equals(other.kana) && pron.equals(other.pron);
  }

  @Override
  public int hashCode() {
    return Objects.hash(partOfSpeech, conjugationalType, conjugationalForm, basicForm, readings,
        pronunciations, additionalInformation, lemma, orthBase, lForm, kana, pron);
  }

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

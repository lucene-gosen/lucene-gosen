package com.github.lucene_gosen.dictionary.unidic;

import java.io.IOException;
import java.nio.*;
import java.nio.file.*;
import java.util.Arrays;

/** Small generated UniDic dictionary for tests. */
public final class UnidicTestDictionary {
  /** Build the dictionary. IDs 1 to 4; 3 and 4 have equal costs. All connection costs
   * are 0 except 1 -> 2 (-70).
   * @param source empty directory for the source files
   * @param output empty directory for the built dictionary
   */
  public static void build(Path source, Path output) throws IOException {
    Files.createDirectory(source.resolve("license"));
    Files.writeString(source.resolve("license/BSD"), "BSD\n");
    Files.writeString(source.resolve("license/COPYING"), "COPYING\n");
    Files.writeString(source.resolve("README.md"), "README\n");
    Files.writeString(source.resolve("dicrc"), "cost-factor = 700\n");
    Files.writeString(source.resolve("char.def"), """
        # name invoke group length
        DEFAULT  0 1 0  # comment
        SPACE    0 1 0
        KANJI    0 0 2
        ALPHA    1 1 0
        KATAKANA 1 1 3
        NUMBER   0 1 0
        0x0020 SPACE
        0x0030..0x0039 NUMBER
        0x0041..0x005A ALPHA
        0x0061..0x007A ALPHA
        0x30A1..0x30FF KATAKANA
        0x4E00..0x9FA5 KANJI
        0x4E00 NUMBER KANJI
        0x4E8C NUMBER KANJI
        """);
    Files.writeString(source.resolve("unk.def"), """
        DEFAULT,1,1,3000,補助記号,一般,*,*,*,*
        SPACE,1,1,3000,補助記号,空白,*,*,*,*
        KANJI,1,1,5000,名詞,普通名詞,一般,*,*,*
        KANJI,1,1,6000,名詞,固有名詞,一般,*,*,*
        ALPHA,1,1,4000,名詞,普通名詞,一般,*,*,*
        KATAKANA,1,1,4000,名詞,普通名詞,一般,*,*,*
        NUMBER,1,1,4000,名詞,数詞,*,*,*,*
        """);
    Files.writeString(source.resolve("feature.def"), "BIGRAM A:%L[0]/%R[0]\n");
    String ids = "0 BOS/EOS\n1 N\n2 V\n3 X\n4 Y\n";
    Files.writeString(source.resolve("right-id.def"), ids);
    Files.writeString(source.resolve("left-id.def"), ids);
    Files.writeString(source.resolve("model.def"), "0.1\tA:N/V\n");
    var matrix = ByteBuffer.allocate(4 + 2 * 25).order(ByteOrder.LITTLE_ENDIAN);
    matrix.putShort((short) 5).putShort((short) 5);
    for (int l = 0; l < 5; l++) for (int r = 0; r < 5; r++) matrix.putShort((short) (r == 1 && l == 2 ? -70 : 0));
    Files.write(source.resolve("matrix.bin"), matrix.array());
    Files.writeString(source.resolve("lex.csv"),
        row("走ら", 2, 100, "動詞,一般,*,*,五段-ラ行,未然形-一般", "ハシル", "走る", "ハシラ", "走る", "ハシラ")
        + row("これ", 1, 100, "代名詞,*,*,*,*,*", "コレ", "此れ", "コレ", "これ", "コレ")
        + row("これ", 1, 100, "感動詞,一般,*,*,*,*", "コレ", "これ-second", "コレ", "これ", "コレ")
        + row("。", 1, 100, "補助記号,句点,*,*,*,*", "*", "。", "*", "。", "*")
        + row("テスト", 1, 100, "名詞,普通名詞,サ変可能,*,*,*", "テスト", "テスト-test", "テスト", "テスト", "テスト")
        // Like the entry of unidic-cwj: orthBase is the character "*", not a missing value.
        + row("*", 1, 100, "補助記号,一般,*,*,*,*", "*", "＊", "*", "*", "*")
        + row("a", 1, 9000, "記号,文字,*,*,*,*", "エー", "Ａ", "エー", "a", "エー"));
    UnidicBuilder.build(source, output, "fixture");
  }
  /** Copy the files of a dictionary, except one that gets other contents. Tests of damaged
   * files must use a new copy each time: Windows does not allow writing to a file that is
   * still memory-mapped, and a mapping lasts until it is garbage collected.
   * @param dictionary built or expanded dictionary, not changed
   * @param output empty directory
   * @param name file to replace
   * @param contents new contents of the file
   */
  public static void copyWith(Path dictionary, Path output, String name, byte[] contents) throws IOException {
    try (var files = Files.list(dictionary)) {
      for (Path file : files.filter(Files::isRegularFile).toList())
        if (!file.endsWith(name)) Files.copy(file, output.resolve(file.getFileName()));
    }
    Files.write(output.resolve(name), contents, StandardOpenOption.CREATE_NEW);
  }
  private static String row(String surface, int id, int cost, String pos, String lForm, String lemma,
      String pron, String orthBase, String kana) {
    String[] f = new String[29]; Arrays.fill(f, "*");
    System.arraycopy(pos.split(","), 0, f, 0, 6);
    f[6] = lForm; f[7] = lemma; f[8] = surface; f[9] = pron; f[10] = orthBase; f[20] = kana;
    return surface + "," + id + "," + id + "," + cost + "," + String.join(",", f) + "\n";
  }
  private UnidicTestDictionary() {}
}

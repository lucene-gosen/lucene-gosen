package com.github.lucene_gosen.dictionary.unidic;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class UnidicBuilderTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();

  private Path fixture() throws IOException {
    Path p = temporary.newFolder().toPath();
    Files.createDirectory(p.resolve("license"));
    Files.writeString(p.resolve("license/BSD"), "BSD license fixture\n");
    Files.writeString(p.resolve("license/COPYING"), "COPYING fixture\n");
    Files.writeString(p.resolve("README.md"), "fixture version\n");
    Files.writeString(p.resolve("char.def"), "DEFAULT 1 1 0\n0x0000..0xFFFF DEFAULT\n");
    Files.writeString(p.resolve("unk.def"), "DEFAULT,1,1,-3,名詞,普通名詞,一般,*,*,*\n");
    Files.writeString(p.resolve("feature.def"), "BIGRAM A:%L[0]/%R[0]\nBIGRAM B:%L?[1]/%R?[1]\nBIGRAM C:%L[2]/%R[2]\n");
    Files.writeString(p.resolve("right-id.def"), "0 BOS/EOS,*,*\n1 N,x,a\n2 V,*,b\n");
    Files.writeString(p.resolve("left-id.def"), "0 BOS/EOS,*,*\n1 N,x,a\n2 V,*,b\n");
    // Decimal weights detect float32 loss, summation order, truncation and saturation.
    Files.writeString(p.resolve("model.def"), "charset: UTF-8\n\n0.001428571428\tA:N/N\n0.2\tA:N/V\n-100\tA:V/N\n100\tA:V/V\n0.0000000000001\tB:x/x\n0.0000000000001\tC:a/a\n9\tA:unreachable/N\n");
    var matrix = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
    matrix.putShort((short) 3).putShort((short) 3);
    short[][] rows = {{7, 8, 9}, {0, 0, -140}, {0, 32767, -32767}};
    for (int l = 0; l < 3; l++) for (int r = 0; r < 3; r++) matrix.putShort(rows[r][l]);
    Files.write(p.resolve("matrix.bin"), matrix.array());
    Files.writeString(p.resolve("lex.csv"), row("あ", "lemma", 1) + row("あ", "lemma2", 2)
        + row("あい", "lemma3", 1) + row("𠮷", "lemma4", 1) + row("\"a,\"\"b\"", "lemma5", 1));
    return p;
  }
  private static String row(String surface, String lemma, int id) {
    String[] f = new String[29]; Arrays.fill(f, "*");
    f[0] = "名詞"; f[1] = "普通名詞"; f[2] = "一般"; f[4] = "ctype"; f[5] = "cform";
    f[6] = "lForm"; f[7] = lemma; f[8] = surface; f[9] = "pron"; f[10] = "orthBase";
    f[12] = "和"; f[20] = "kana";
    return surface + "," + id + "," + id + ",-123," + String.join(",", f) + "\n";
  }
  @Test public void roundTripAndDeterminism() throws Exception {
    Path source = fixture(), one = temporary.newFolder().toPath(), two = temporary.newFolder().toPath();
    UnidicBuilder.build(source, one, "fixture"); UnidicBuilder.build(source, two, "fixture");
    try (var paths = Files.walk(one)) {
      for (Path p : paths.filter(Files::isRegularFile).toList())
        assertArrayEquals(one.relativize(p).toString(), Files.readAllBytes(p), Files.readAllBytes(two.resolve(one.relativize(p))));
    }
    var data = new UnidicData(one);
    assertEquals(5, data.entryCount());
    assertEquals(List.of(1, 2), data.lookup("あ"));
    assertEquals(List.of(3), data.lookup("あい"));
    assertEquals(List.of(4), data.lookup("𠮷"));
    assertEquals(List.of(0), data.lookup("a,\"b"));
    assertTrue(data.lookup("missing").isEmpty());
    assertEquals(List.of(new UnidicData.Match(2, List.of(1, 2)), new UnidicData.Match(3, List.of(3))), data.commonPrefixes("xあい!", 1));
    var entry = data.entry(1);
    assertEquals(1, entry.leftId()); assertEquals(1, entry.rightId()); assertEquals(-123, entry.cost());
    var f = data.features(entry.featureId());
    assertEquals(List.of("名詞", "普通名詞", "一般", "*"), f.partOfSpeech());
    assertEquals("ctype", f.cType()); assertEquals("cform", f.cForm());
    assertEquals("lemma", f.lemma()); assertEquals("orthBase", f.orthBase()); assertEquals("lForm", f.lForm());
    assertEquals("kana", f.kana()); assertEquals("pron", f.pron()); assertEquals("和", f.goshu());
    assertEquals("lemma2", data.features(data.entry(2).featureId()).lemma());
    assertEquals("fixture", data.metadata().unidicVersion());
    assertEquals(UnidicBuilder.SOURCES.size(), data.metadata().sourceSha256().size());
    assertTrue(data.metadata().sourceSha256().get("lex.csv").matches("[0-9a-f]{64}"));
    assertEquals(Files.readString(source.resolve("char.def")), data.characterDefinitions());
    assertEquals(Files.readString(source.resolve("unk.def")), data.unknownDefinitions());
    assertArrayEquals(Files.readAllBytes(source.resolve("README.md")), Files.readAllBytes(one.resolve("license/README.md")));
  }
  @Test public void weightsBosAndDenseExpansion() throws Exception {
    Path source = fixture(), output = temporary.newFolder().toPath();
    UnidicBuilder.build(source, output, "fixture");
    var matrix = ConnectionCosts.read(output);
    short[][] expected = {{7, 8, 9}, {0, 0, -140}, {0, 32767, -32767}};
    short[][] actual = matrix.expand();
    for (int r = 0; r < 3; r++) {
      assertArrayEquals(expected[r], actual[r]);
      for (int l = 0; l < 3; l++) assertEquals(expected[r][l], matrix.get(r, l));
    }
    assertEquals(0, matrix.verify(source.resolve("matrix.bin")));
    byte[] bytes = Files.readAllBytes(source.resolve("matrix.bin")); bytes[6] ^= 1;
    Files.write(source.resolve("matrix.bin"), bytes);
    assertEquals(1, matrix.verify(source.resolve("matrix.bin")));
  }
  @Test public void signedShortIdBounds() throws Exception {
    assertEquals(32767, Binary.id("32767"));
    for (String value : List.of("32768", "-1", "not-an-id")) {
      try { Binary.id(value); fail(value); } catch (IOException expected) { /* rejected */ }
    }
    for (String name : List.of("lex.csv", "unk.def", "left-id.def", "right-id.def")) {
      Path source = fixture();
      if (name.endsWith("id.def")) Files.writeString(source.resolve(name), "32768 N,*,*\n");
      else Files.writeString(source.resolve(name), Files.readString(source.resolve(name)).replaceFirst(",1,1,", ",32768,1,"));
      try { UnidicBuilder.build(source, temporary.newFolder().toPath(), "fixture"); fail(name); }
      catch (IOException expected) { assertTrue(expected.getMessage(), expected.getMessage().contains("signed short")); }
    }
  }
  @Test public void invalidInputAndVersionAreRejected() throws Exception {
    Path source = fixture(), output = temporary.newFolder().toPath();
    Files.writeString(output.resolve("old-data"), "old");
    assertThrows(IOException.class, () -> UnidicBuilder.build(source, output, "fixture"));
    Files.delete(source.resolve("model.def"));
    assertThrows(IOException.class, () -> UnidicBuilder.build(source, temporary.newFolder().toPath(), "fixture"));
    Path valid = fixture(), built = temporary.newFolder().toPath();
    UnidicBuilder.build(valid, built, "fixture");
    byte[] bytes = Files.readAllBytes(built.resolve("metadata.bin")); bytes[7] = 99;
    Files.write(built.resolve("metadata.bin"), bytes);
    assertThrows(IOException.class, () -> new UnidicData(built));
  }
  @Test public void csvEscapesAndMalformedQuotes() throws Exception {
    assertEquals(List.of("", "a,b", "a\"b", ""), Binary.csv(",\"a,b\",\"a\"\"b\","));
    for (String bad : List.of("\"open", "a\"b", "\"a\"b")) assertThrows(IOException.class, () -> Binary.csv(bad));
  }
}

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
    Files.writeString(p.resolve("dicrc"), "cost-factor = 700\n");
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
    var data = data(one);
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
    var matrix = ConnectionCosts.read(UnidicSource.directory(output));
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
    assertThrows(IOException.class, () -> data(built));
  }
  @Test public void csvEscapesAndMalformedQuotes() throws Exception {
    assertEquals(List.of("", "a,b", "a\"b", ""), Binary.csv(",\"a,b\",\"a\"\"b\","));
    for (String bad : List.of("\"open", "a\"b", "\"a\"b")) assertThrows(IOException.class, () -> Binary.csv(bad));
  }
  @Test public void truncatedHeadersAreRejected() throws Exception {
    Path directory = temporary.newFolder().toPath();
    byte[] header = ByteBuffer.allocate(8).putInt(0x55444943).putInt(Binary.VERSION).array();
    for (int n = 0; n < 8; n++) {
      Files.write(directory.resolve("header.bin"), Arrays.copyOf(header, n));
      assertThrows(IOException.class, () -> Binary.input(UnidicSource.directory(directory), "header.bin"));
      Files.delete(directory.resolve("header.bin"));
    }
  }
  @Test public void lexicalCostAndDimensionBoundaries() throws Exception {
    for (String name : List.of("lex.csv", "unk.def")) {
      for (String cost : List.of("-32768", "32767", "-32769", "32768", "bad")) {
        Path source = fixture(), output = temporary.newFolder().toPath();
        String original = Files.readString(source.resolve(name));
        Files.writeString(source.resolve(name), original.replace(name.equals("lex.csv") ? ",-123," : ",-3,", "," + cost + ","));
        if (cost.equals("-32768") || cost.equals("32767")) {
          UnidicBuilder.build(source, output, "fixture");
          if (name.equals("lex.csv")) assertEquals(Integer.parseInt(cost), data(output).entry(0).cost());
        } else assertThrows(IOException.class, () -> UnidicBuilder.build(source, output, "fixture"));
      }
      for (String ids : List.of(",3,1,", ",1,3,")) {
        Path source = fixture();
        Files.writeString(source.resolve(name), Files.readString(source.resolve(name)).replace(",1,1,", ids));
        assertThrows(IOException.class, () -> UnidicBuilder.build(source, temporary.newFolder().toPath(), "fixture"));
      }
    }
  }
  @Test public void utf16OrderingAndLookupEdges() throws Exception {
    Path source = fixture(), output = temporary.newFolder().toPath();
    Files.writeString(source.resolve("lex.csv"), row("\uFF01", "bmp", 1) + row("𠮷", "pair", 1)
        + row("a", "prefix", 1) + row("ab", "longer", 1) + row("xyz", "leaf", 1));
    UnidicBuilder.build(source, output, "fixture");
    var data = data(output);
    assertEquals(List.of(3), data.lookup("𠮷"));
    assertEquals(List.of(4), data.lookup("\uFF01"));
    assertEquals(List.of(new UnidicData.Match(3, List.of(3))), data.commonPrefixes("x𠮷!", 1));
    for (String text : List.of("", "z", "abc", "x", "xy", "\uD842")) assertTrue(data.lookup(text).isEmpty());
    assertTrue(data.commonPrefixes("xy!", 0).isEmpty());
    assertTrue(data.commonPrefixes("", 0).isEmpty());
    assertTrue(data.commonPrefixes("ab", 2).isEmpty());
    assertEquals(List.of(new UnidicData.Match(1, List.of(0)), new UnidicData.Match(2, List.of(1))), data.commonPrefixes("abc", 0));
    assertThrows(IndexOutOfBoundsException.class, () -> data.commonPrefixes("a", -1));
    assertThrows(IndexOutOfBoundsException.class, () -> data.commonPrefixes("a", 2));
  }
  @Test public void sourceNumbersAndCostFactorAreValidated() throws Exception {
    for (String factor : List.of("699", "bad", "")) {
      Path source = fixture();
      Files.writeString(source.resolve("dicrc"), "cost-factor = " + factor);
      assertThrows(IOException.class, () -> UnidicBuilder.build(source, temporary.newFolder().toPath(), "fixture"));
    }
    Path source = fixture();
    Files.writeString(source.resolve("model.def"), "bad\tA:N/N\n");
    assertThrows(IOException.class, () -> ConnectionCosts.build(source));
    Files.writeString(source.resolve("feature.def"), "BIGRAM A:%L[999999999999]/%R[0]\n");
    assertThrows(IOException.class, () -> ConnectionCosts.build(source));
  }
  private static UnidicData data(Path directory) throws IOException { return new UnidicData(UnidicSource.directory(directory)); }
  private static void putInt(Path file, int offset, int value) throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    ByteBuffer.wrap(bytes).putInt(offset, value);
    Files.write(file, bytes);
  }
  @Test public void corruptTablesAreRejected() throws Exception {
    Path source = fixture(), output = temporary.newFolder().toPath();
    UnidicBuilder.build(source, output, "fixture");
    for (String name : List.of("metadata.bin", "index.bin", "entries.bin", "features.bin", "strings.bin", "pos.bin", "connections.bin", "bos.bin")) {
      Path file = output.resolve(name);
      byte[] original = Files.readAllBytes(file);
      Files.write(file, new byte[]{1}, StandardOpenOption.APPEND);
      assertThrows(name, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(output).load());
      Files.write(file, original);
      Files.write(file, Arrays.copyOf(original, original.length - 1));
      assertThrows(name, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(output).load());
      Files.write(file, original);
    }
    for (String name : List.of("index.bin", "strings.bin", "pos.bin")) {
      Path file = output.resolve(name);
      byte[] original = Files.readAllBytes(file);
      for (int value : new int[]{-1, Integer.MAX_VALUE}) {
        putInt(file, 8, value);
        assertThrows(name, IOException.class, () -> UnidicDictionaryLoader.fromDirectory(output).load());
      }
      Files.write(file, original);
    }
    Path features = output.resolve("features.bin");
    byte[] original = Files.readAllBytes(features);
    for (int offset : new int[]{12, 16}) for (int value : new int[]{-1, Integer.MAX_VALUE}) {
      putInt(features, offset, value);
      assertThrows(IOException.class, () -> UnidicDictionaryLoader.fromDirectory(output).load());
      Files.write(features, original);
    }
    Path trie = output.resolve("trie.bin");
    for (byte[] bytes : List.of(new byte[0], new byte[3], new byte[8])) {
      Files.write(trie, bytes);
      assertThrows(IOException.class, () -> UnidicDictionaryLoader.fromDirectory(output).load());
    }
  }
  @Test public void referencesThatWouldFailDuringLookupAreRejected() throws Exception {
    Path output = temporary.newFolder().toPath();
    UnidicBuilder.build(fixture(), output, "fixture");
    Path entries = output.resolve("entries.bin");
    byte[] original = Files.readAllBytes(entries);
    for (int ids : new int[]{0x7FFF0001, 0x00017FFF, 0xFFFF0001}) { // left ID, right ID
      putInt(entries, 12, ids);
      assertThrows(IOException.class, () -> UnidicDictionaryLoader.fromDirectory(output).load());
      Files.write(entries, original);
    }
    byte[] nodes = Files.readAllBytes(output.resolve("trie.bin"));
    var ints = ByteBuffer.wrap(nodes);
    int terminal = 0;
    while (ints.getInt(terminal) >= 0) terminal += 8;
    ints.putInt(terminal, -1000);
    Files.write(output.resolve("trie.bin"), nodes);
    assertThrows(IOException.class, () -> UnidicDictionaryLoader.fromDirectory(output).load());
  }
  @Test public void corruptConnectionWeightsAreRejected() throws Exception {
    Path source = fixture(), output = temporary.newFolder().toPath();
    UnidicBuilder.build(source, output, "fixture");
    Path file = output.resolve("connections.bin");
    byte[] original = Files.readAllBytes(file);
    var buffer = ByteBuffer.wrap(original);
    int starts = buffer.getInt(32), weightCountAt = 36 + 4 * starts;
    int count = buffer.getInt(weightCountAt), columnsAt = weightCountAt + 4;
    for (int value : new int[]{0, 65535}) {
      byte[] bytes = original.clone(); ByteBuffer.wrap(bytes).putChar(columnsAt, (char) value);
      Files.write(file, bytes);
      assertThrows(IOException.class, () -> ConnectionCosts.read(UnidicSource.directory(output)));
    }
    byte[] duplicate = original.clone();
    ByteBuffer.wrap(duplicate).putChar(columnsAt + 2, buffer.getChar(columnsAt));
    Files.write(file, duplicate);
    assertThrows(IOException.class, () -> ConnectionCosts.read(UnidicSource.directory(output)));
    for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
      byte[] bytes = original.clone(); ByteBuffer.wrap(bytes).putDouble(columnsAt + 2 * count, value);
      Files.write(file, bytes);
      assertThrows(IOException.class, () -> ConnectionCosts.read(UnidicSource.directory(output)));
    }
  }

}

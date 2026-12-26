package com.github.lucene_gosen.dictionary.unidic;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.lang.ref.Reference;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

/** Opt-in validation; no download and no dependency on real data in ordinary CI. */
public class RealUnidicTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  @Test public void everyCellMatchesSource() throws Exception {
    String source = System.getProperty("unidic.source");
    Assume.assumeTrue("Enable with -Dunidic.source=/path/to/full/unidic", source != null);
    try (var probe = new HeapProbe()) {
      Path output = temporary.newFolder().toPath();
      long start = System.nanoTime();
      UnidicBuilder.build(Path.of(source), output, "unidic-cwj-202512");
      long built = System.nanoTime(), buildPeak = probe.peak.get();
      System.gc(); probe.peak.set(0);
      var files = UnidicSource.directory(output);
      var data = new UnidicData(files);
      var connections = ConnectionCosts.read(files);
      long loaded = System.nanoTime();
      short[][] dense = connections.expand();
      long expanded = System.nanoTime();
      long mismatches = connections.verifyExpanded(Path.of(source).resolve("matrix.bin"), dense);
      long verified = System.nanoTime();
      long expansionPeak = probe.peak.get();
      System.gc();
      long heap = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
      long bytes = 0;
      try (var paths = Files.walk(output)) {
        for (Path p : paths.filter(Files::isRegularFile).toList()) bytes += Files.size(p);
      }
      System.out.printf(Locale.ROOT, "REAL UNIDIC cells=%d mismatches=%d bytes=%d build=%.3fs read=%.3fs expand=%.3fs verify=%.3fs buildHeapPeak=%d expansionHeapPeak=%d retainedHeap=%d%n",
          (long) connections.rightSize() * connections.leftSize(), mismatches, bytes,
          (built-start)/1e9, (loaded-built)/1e9, (expanded-loaded)/1e9, (verified-expanded)/1e9,
          buildPeak, expansionPeak, heap);
      Reference.reachabilityFence(dense);
      assertEquals(0, mismatches);
      assertEquals(1027505, data.entryCount());
      assertFalse(data.lookup("日本").isEmpty());
      verifyLexicon(Path.of(source), data);
      // The matrix used for analysis, on the heap and memory-mapped, has the same cells.
      var shared = connections.expandShared();
      assertEquals(0, differences(dense, shared));
      Path expandedFiles = temporary.newFolder().toPath();
      shared.write(expandedFiles, files.bytes("metadata.bin"));
      var mapped = ConnectionMatrix.map(UnidicSource.directory(expandedFiles), files.bytes("metadata.bin"));
      assertEquals(0, differences(dense, mapped));
      System.out.printf("REAL UNIDIC shared matrix rows=%d columns=%d mismatches=0 (heap and mapped)%n",
          shared.storedRows(), shared.storedColumns());
      verifyStopTags(data);
    }
  }
  private static long differences(short[][] dense, ConnectionMatrix matrix) {
    assertEquals(dense.length, matrix.rightSize());
    assertEquals(dense[0].length, matrix.leftSize());
    return java.util.stream.IntStream.range(0, dense.length).parallel().mapToLong(r -> {
      long bad = 0;
      for (int l = 0; l < dense[r].length; l++) if (dense[r][l] != matrix.get(r, l)) bad++;
      return bad;
    }).sum();
  }
  /** stoptags_unidic.txt lists every POS of the lexicon and of the unknown words. */
  private static void verifyStopTags(UnidicData data) throws Exception {
    var used = new TreeSet<String>();
    var mapper = new UnidicPartOfSpeechMapper();
    for (int i = 0; i < data.partOfSpeechCount(); i++) used.add(mapper.map(data.partOfSpeech(i)).label());
    for (String line : data.unknownDefinitions().split("\n")) used.add(mapper.map(Binary.csv(line).subList(4, 10)).label());
    var listed = new TreeSet<String>();
    try (var in = UnidicStopTags.class.getResourceAsStream("stoptags_unidic.txt")) {
      for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n"))
        if (line.matches("#?[^# ]+")) listed.add(line.replace("#", ""));
    }
    assertEquals(used, listed);
  }
  private static void verifyLexicon(Path source, UnidicData data) throws Exception {
    var seen = new HashMap<String, Integer>();
    int count = 0;
    try (var in = Files.newBufferedReader(source.resolve("lex.csv"))) {
      String line;
      while ((line = in.readLine()) != null) {
        var row = Binary.csv(line);
        String surface = row.get(0);
        int ordinal = seen.merge(surface, 1, Integer::sum) - 1;
        var entry = data.entry(data.lookup(surface).get(ordinal));
        assertEquals(Integer.parseInt(row.get(1)), entry.leftId());
        assertEquals(Integer.parseInt(row.get(2)), entry.rightId());
        assertEquals(Integer.parseInt(row.get(3)), entry.cost());
        var f = new UnidicData.Features(List.copyOf(row.subList(4, 8)), row.get(8), row.get(9),
            row.get(11), row.get(14), row.get(10), row.get(24), row.get(13), row.get(16));
        assertEquals(surface, f, data.features(entry.featureId()));
        count++;
      }
    }
    assertEquals(data.entryCount(), count);
    System.out.printf("REAL UNIDIC lexicon rows=%d surfaces=%d all retained features and IDs match%n", count, seen.size());
  }
  private static final class HeapProbe implements AutoCloseable {
    final AtomicLong peak = new AtomicLong();
    final AtomicBoolean running = new AtomicBoolean(true);
    final Thread thread = new Thread(() -> {
      while (running.get()) {
        var runtime = Runtime.getRuntime();
        peak.accumulateAndGet(runtime.totalMemory() - runtime.freeMemory(), Math::max);
        try { Thread.sleep(5); } catch (InterruptedException e) { return; }
      }
    }, "heap-sampler");
    HeapProbe() { thread.setDaemon(true); thread.start(); }
    public void close() throws InterruptedException { running.set(false); thread.interrupt(); thread.join(); }
  }
}

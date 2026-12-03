package io.documentnode.epub4j.domain;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

public class EpubResourceProviderTest {

  private Path folder;
  private Path file;

  @Before
  public void setUp() throws IOException {
    folder = Files.createTempDirectory("provider");
    file = folder.resolve("book.epub");
    writeZip(file, "first");
  }

  @After
  public void tearDown() throws IOException {
    try (java.util.stream.Stream<Path> files = Files.list(folder)) {
      files.forEach(path -> path.toFile().delete());
    }
    Files.deleteIfExists(folder);
  }

  /** A zip with OEBPS/a.html and OEBPS/b.html holding the given text. */
  private static void writeZip(Path target, String text) throws IOException {
    try (OutputStream out = Files.newOutputStream(target);
        ZipOutputStream zip = new ZipOutputStream(out)) {
      for (String name : new String[] {"OEBPS/a.html", "OEBPS/b.html"}) {
        zip.putNextEntry(new ZipEntry(name));
        zip.write((name + ":" + text).getBytes(StandardCharsets.UTF_8));
      }
    }
  }

  /**
   * Replaces the file with a new one holding the given text. It's a new
   * file, not the old one overwritten, so a zip that is still open keeps
   * reading the old one.
   */
  private void replaceFile(String text) throws IOException {
    Path replacement = folder.resolve("replacement.epub");
    writeZip(replacement, text);
    Files.move(replacement, file, StandardCopyOption.REPLACE_EXISTING);
  }

  private static String read(EpubResourceProvider provider, String href)
      throws IOException {
    try (InputStream in = provider.getResourceStream(href)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  /** Windows can't replace a file that is open. */
  private static void assumeOpenFilesCanBeReplaced() {
    Assume.assumeFalse(
        System.getProperty("os.name").toLowerCase().startsWith("windows"));
  }

  @Test
  public void testReadsEntries() throws IOException {
    try (EpubResourceProvider provider =
        new EpubResourceProvider(file.toString())) {
      Assert.assertEquals("OEBPS/a.html:first", read(provider, "OEBPS/a.html"));
      Assert.assertEquals("OEBPS/b.html:first", read(provider, "OEBPS/b.html"));
    }
  }

  @Test(expected = IllegalStateException.class)
  public void testMissingEntry() throws IOException {
    try (EpubResourceProvider provider =
        new EpubResourceProvider(file.toString())) {
      provider.getResourceStream("OEBPS/missing.html");
    }
  }

  /**
   * The file is opened once and kept open: reads after it was replaced
   * still see the file as it was when first read.
   */
  @Test
  public void testKeepsFileOpenBetweenReads() throws IOException {
    assumeOpenFilesCanBeReplaced();
    try (EpubResourceProvider provider =
        new EpubResourceProvider(file.toString())) {
      read(provider, "OEBPS/a.html");

      replaceFile("second");

      Assert.assertEquals("OEBPS/b.html:first", read(provider, "OEBPS/b.html"));
    }
  }

  /** After close() the next read opens the file again. */
  @Test
  public void testReopensAfterClose() throws IOException {
    assumeOpenFilesCanBeReplaced();
    try (EpubResourceProvider provider =
        new EpubResourceProvider(file.toString())) {
      read(provider, "OEBPS/a.html");
      provider.close();

      replaceFile("second");

      Assert.assertEquals("OEBPS/a.html:second",
          read(provider, "OEBPS/a.html"));
    }
  }

  /** Streams handed out before close() can't be read after it. */
  @Test(expected = IOException.class)
  public void testStreamsFailAfterClose() throws IOException {
    EpubResourceProvider provider = new EpubResourceProvider(file.toString());
    try (InputStream in = provider.getResourceStream("OEBPS/a.html")) {
      provider.close();
      in.read();
    }
  }

  @Test
  public void testCloseTwice() throws IOException {
    EpubResourceProvider provider = new EpubResourceProvider(file.toString());
    read(provider, "OEBPS/a.html");
    provider.close();
    provider.close();
  }

  /** Several threads can read from one provider at the same time. */
  @Test
  public void testReadsFromSeveralThreads() throws Exception {
    ExecutorService executor = Executors.newFixedThreadPool(8);
    try (EpubResourceProvider provider =
        new EpubResourceProvider(file.toString())) {
      List<Future<String>> results = new ArrayList<>();
      for (int i = 0; i < 200; i++) {
        String href = i % 2 == 0 ? "OEBPS/a.html" : "OEBPS/b.html";
        results.add(executor.submit(() -> read(provider, href)));
      }
      for (int i = 0; i < results.size(); i++) {
        String href = i % 2 == 0 ? "OEBPS/a.html" : "OEBPS/b.html";
        Assert.assertEquals(href + ":first", results.get(i).get());
      }
    } finally {
      executor.shutdownNow();
    }
  }
}

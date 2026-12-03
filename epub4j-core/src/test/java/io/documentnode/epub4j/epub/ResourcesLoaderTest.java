package io.documentnode.epub4j.epub;

import io.documentnode.epub4j.domain.*;
import io.documentnode.epub4j.util.IOUtil;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.io.inputstream.ZipInputStream;
import net.lingala.zip4j.model.FileHeader;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

public class ResourcesLoaderTest {

  private static final String encoding = "UTF-8";
  private static String testBookFilename;

  @BeforeClass
  public static void setUpClass() throws IOException {
    File testBook = File.createTempFile("testBook", ".epub");
    OutputStream out = new FileOutputStream(testBook);
    IOUtil.copy(
        ResourcesLoaderTest.class.getResourceAsStream("/testbook1.epub"),
        out);
    out.close();

    ResourcesLoaderTest.testBookFilename = testBook.getAbsolutePath();
  }

  @AfterClass
  public static void tearDownClass() {
    //noinspection ResultOfMethodCallIgnored
    new File(testBookFilename).delete();
  }

  /**
   * Loads the Resources from a ZipInputStream
   */
  @Test
  public void testLoadResources_ZipInputStream() throws IOException {
    // given
    ZipInputStream zipInputStream = new ZipInputStream(
        new FileInputStream(new File(testBookFilename)));

    // when
    Resources resources = ResourcesLoader
        .loadResources(zipInputStream, encoding);

    // then
    verifyResources(resources);
  }

  /**
   * Loads the Resources from a zero length file, using ZipInputStream<br/>
   * See <a href="https://github.com/psiegman/epublib/issues/122">Issue #122 Infinite loop</a>.
   */
  @Test(expected = ZipException.class)
  public void testLoadResources_ZipInputStream_WithZeroLengthFile()
      throws IOException {
    // given
    ZipInputStream zipInputStream = new ZipInputStream(
        this.getClass().getResourceAsStream("/zero_length_file.epub"));

    // when
    ResourcesLoader.loadResources(zipInputStream, encoding);
  }

  /**
   * Loads the Resources from a file that is not a valid zip, using ZipInputStream<br/>
   * See <a href="https://github.com/psiegman/epublib/issues/122">Issue #122 Infinite loop</a>.
   */
  @Test
  public void testLoadResources_ZipInputStream_WithInvalidFile()
      throws IOException {
    // given
    ZipInputStream zipInputStream = new ZipInputStream(
        this.getClass().getResourceAsStream("/not_a_zip.epub"));

    // when
    Resources resources = ResourcesLoader.loadResources(zipInputStream, encoding);

    // then
    Assert.assertEquals(0, resources.getAll().size());
  }

  /**
   * Loads the Resources from a ZipFile
   */
  @Test
  public void testLoadResources_ZipFile() throws IOException {
    // given
    ZipFile zipFile = new ZipFile(testBookFilename);

    // when
    Resources resources = ResourcesLoader.loadResources(zipFile, encoding);

    // then
    verifyResources(resources);
  }

  /**
   * Loads all Resources lazily from a ZipFile
   */
  @Test
  public void testLoadResources_ZipFile_lazy_all() throws IOException {
    // given
    ZipFile zipFile = new ZipFile(testBookFilename);

    // when
    Resources resources = ResourcesLoader.loadResources(zipFile, encoding,
        Arrays.asList(MediaTypes.mediaTypes));

    // then
    verifyResources(resources);
    Assert.assertEquals(Resource.class,
        resources.getById("container").getClass());
    Assert.assertEquals(LazyResource.class,
        resources.getById("book1").getClass());
  }

  /**
   * Loads the Resources from a ZipFile, some of them lazily.
   */
  @Test
  public void testLoadResources_ZipFile_partial_lazy() throws IOException {
    // given
    ZipFile zipFile = new ZipFile(testBookFilename);

    // when
    Resources resources = ResourcesLoader.loadResources(zipFile, encoding,
        Collections.singletonList(MediaTypes.CSS));

    // then
    verifyResources(resources);
    Assert.assertEquals(Resource.class,
        resources.getById("container").getClass());
    Assert.assertEquals(LazyResource.class,
        resources.getById("book1").getClass());
    Assert
        .assertEquals(Resource.class, resources.getById("chapter1").getClass());
  }

  /**
   * Explicit directory entries ("OEBPS/") carry no data and must not become
   * resources.
   */
  @Test
  public void testLoadResources_ZipFile_skipsDirectoryEntries()
      throws IOException {
    File zip = File.createTempFile("withDirectories", ".epub");
    try {
      try (ZipOutputStream out = new ZipOutputStream(
          new FileOutputStream(zip))) {
        addEntry(out, "META-INF/", null);
        addEntry(out, "META-INF/container.xml", "<container/>");
        addEntry(out, "OEBPS/", null);
        addEntry(out, "OEBPS/text/", null);
        addEntry(out, "OEBPS/text/chapter1.html", "<html/>");
      }
      for (List<MediaType> lazyTypes : Arrays.asList(
          Collections.<MediaType>emptyList(),
          Arrays.asList(MediaTypes.mediaTypes))) {
        Resources resources = ResourcesLoader.loadResources(
            new ZipFile(zip), encoding, lazyTypes);

        List<String> hrefs = new ArrayList<>(resources.getAllHrefs());
        Collections.sort(hrefs);
        Assert.assertEquals(Arrays.asList("META-INF/container.xml",
            "OEBPS/text/chapter1.html"), hrefs);
        Assert.assertArrayEquals("<html/>".getBytes(encoding),
            resources.getByHref("OEBPS/text/chapter1.html").getData());
      }
    } finally {
      zip.delete();
    }
  }

  /**
   * The uncompressed size in a zip's headers is only a hint.
   * wrong_size_in_header.epub is a small, valid EPUB except that its central
   * directory claims 2 GB for OEBPS/chapter1.html, which holds 152 bytes (as
   * a corrupt or hostile file might): loading must not allocate that much or
   * lose the entry's data, eagerly or lazily, and the book still reads.
   */
  @Test
  public void testLoadResources_ZipFile_ignoresWrongSizeInHeader()
      throws IOException {
    File zip = File.createTempFile("wrongSize", ".epub");
    try {
      try (InputStream in = getClass().getResourceAsStream(
          "/wrong_size_in_header.epub")) {
        Files.copy(in, zip.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      for (List<MediaType> lazyTypes : Arrays.asList(
          Collections.<MediaType>emptyList(),
          Arrays.asList(MediaTypes.mediaTypes))) {
        Resources resources = ResourcesLoader.loadResources(
            new ZipFile(zip), encoding, lazyTypes);
        byte[] chapter = resources.getByHref("OEBPS/chapter1.html").getData();
        Assert.assertEquals(152, chapter.length);
        Assert.assertTrue(new String(chapter, encoding)
            .contains("<p>small</p>"));
      }
      try (ZipFile zipFile = new ZipFile(zip)) {
        Book book = new EpubReader().readEpubLazy(zipFile, encoding);
        Assert.assertEquals("Wrong size in header", book.getTitle());
        Assert.assertEquals(152,
            book.getSpine().getResource(0).getData().length);
      }
    } finally {
      zip.delete();
    }
  }

  /**
   * An entry name that isn't valid UTF-8 (here ISO-8859-1 without the UTF-8
   * flag) can't be opened by java.util.zip.ZipFile; loading must fall back to
   * zip4j and still read every entry.
   */
  @Test
  public void testLoadResources_ZipFile_fallsBackForNonUtf8EntryNames()
      throws IOException {
    File zip = File.createTempFile("nonUtf8Names", ".epub");
    try {
      try (ZipOutputStream out = new ZipOutputStream(
          new FileOutputStream(zip), StandardCharsets.ISO_8859_1)) {
        addEntry(out, "META-INF/container.xml", "<container/>");
        addEntry(out, "OEBPS/caf\u00e9.html", "<html>caf\u00e9</html>");
      }

      Resources resources = ResourcesLoader.loadResources(new ZipFile(zip),
          encoding);

      Assert.assertEquals(2, resources.size());
      Assert.assertArrayEquals("<container/>".getBytes(encoding),
          resources.getByHref("META-INF/container.xml").getData());
      Resource chapter = null;
      for (Resource resource : resources.getAll()) {
        if (resource.getHref().startsWith("OEBPS/caf")) {
          chapter = resource;
        }
      }
      Assert.assertNotNull("entry with non-UTF-8 name not loaded", chapter);
      Assert.assertArrayEquals("<html>caf\u00e9</html>".getBytes(encoding),
          chapter.getData());
    } finally {
      zip.delete();
    }
  }

  /**
   * The resources loaded from a ZipFile (java.util.zip for plain archives)
   * must match what the zip4j library itself reads from the same archive:
   * the same entries, with the same bytes, eager and lazy.
   */
  @Test
  public void testLoadResources_ZipFile_matchesZip4j() throws IOException {
    File mixed = createMixedArchive();
    try {
      for (String file : Arrays.asList(testBookFilename,
          mixed.getAbsolutePath())) {
        Map<String, byte[]> expected = readWithZip4j(file);
        for (List<MediaType> lazyTypes : Arrays.asList(
            Collections.<MediaType>emptyList(),
            Collections.singletonList(MediaTypes.CSS),
            Arrays.asList(MediaTypes.mediaTypes))) {
          Resources resources = ResourcesLoader.loadResources(
              new ZipFile(file), encoding, lazyTypes);
          assertSameContent(file, expected, resources);
        }
        try (ZipInputStream in = new ZipInputStream(
            new FileInputStream(file))) {
          assertSameContent(file, expected,
              ResourcesLoader.loadResources(in, encoding));
        }
      }
    } finally {
      mixed.delete();
    }
  }

  /** Every file entry and its bytes, read with the zip4j library. */
  private static Map<String, byte[]> readWithZip4j(String file)
      throws IOException {
    Map<String, byte[]> entries = new TreeMap<>();
    try (ZipFile zipFile = new ZipFile(file)) {
      for (FileHeader header : zipFile.getFileHeaders()) {
        if (header.isDirectory()) {
          continue;
        }
        try (InputStream in = zipFile.getInputStream(header)) {
          entries.put(header.getFileName(), IOUtil.toByteArray(in));
        }
      }
    }
    return entries;
  }

  private static void assertSameContent(String file,
      Map<String, byte[]> expected, Resources resources) throws IOException {
    Assert.assertEquals(file, expected.keySet(),
        new TreeSet<>(resources.getAllHrefs()));
    for (Map.Entry<String, byte[]> entry : expected.entrySet()) {
      Resource resource = resources.getByHref(entry.getKey());
      Assert.assertArrayEquals(file + " " + entry.getKey(), entry.getValue(),
          resource.getData());
      Assert.assertEquals(file + " " + entry.getKey(),
          entry.getValue().length, resource.getSize());
    }
  }

  /**
   * An archive with the kinds of entries real epubs contain: a stored
   * mimetype, deflated text, incompressible binary data, an empty file,
   * nested folders and explicit directory entries.
   */
  private static File createMixedArchive() throws IOException {
    File zip = File.createTempFile("mixedEntries", ".epub");
    byte[] mimetype = "application/epub+zip".getBytes(encoding);
    byte[] binary = new byte[200 * 1024];
    new Random(42).nextBytes(binary);
    StringBuilder chapter = new StringBuilder();
    for (int i = 0; i < 5000; i++) {
      chapter.append("<p>Paragraph ").append(i).append("</p>\n");
    }
    try (ZipOutputStream out = new ZipOutputStream(
        new FileOutputStream(zip))) {
      ZipEntry stored = new ZipEntry("mimetype");
      stored.setMethod(ZipEntry.STORED);
      stored.setSize(mimetype.length);
      CRC32 crc = new CRC32();
      crc.update(mimetype);
      stored.setCrc(crc.getValue());
      out.putNextEntry(stored);
      out.write(mimetype);
      out.closeEntry();
      addEntry(out, "META-INF/", null);
      addEntry(out, "META-INF/container.xml", "<container/>");
      addEntry(out, "OEBPS/", null);
      addEntry(out, "OEBPS/text/chapter1.html", chapter.toString());
      addEntry(out, "OEBPS/styles/book.css", "p { margin: 0; }");
      addEntry(out, "OEBPS/empty.html", "");
      out.putNextEntry(new ZipEntry("OEBPS/images/noise.png"));
      out.write(binary);
      out.closeEntry();
    }
    return zip;
  }

  private static void addEntry(ZipOutputStream out, String name,
      String content) throws IOException {
    out.putNextEntry(new ZipEntry(name));
    if (content != null) {
      out.write(content.getBytes(encoding));
    }
    out.closeEntry();
  }

  private void verifyResources(Resources resources) throws IOException {
    Assert.assertNotNull(resources);
    Assert.assertEquals(12, resources.getAll().size());
    List<String> allHrefs = new ArrayList<>(resources.getAllHrefs());
    Collections.sort(allHrefs);

    Resource resource;
    byte[] expectedData;

    // container
    resource = resources.getByHref(allHrefs.get(0));
    Assert.assertEquals("container", resource.getId());
    Assert.assertEquals("META-INF/container.xml", resource.getHref());
    Assert.assertNull(resource.getMediaType());
    Assert.assertEquals(230, resource.getData().length);

    // book1.css
    resource = resources.getByHref(allHrefs.get(1));
    Assert.assertEquals("book1", resource.getId());
    Assert.assertEquals("OEBPS/book1.css", resource.getHref());
    Assert.assertEquals(MediaTypes.CSS, resource.getMediaType());
    Assert.assertEquals(74, resource.getData().length);
    expectedData = IOUtil
        .toByteArray(this.getClass().getResourceAsStream("/book1/book1.css"));
    Assert.assertArrayEquals(expectedData, resource.getData());

    // chapter1
    resource = resources.getByHref(allHrefs.get(2));
    Assert.assertEquals("chapter1", resource.getId());
    Assert.assertEquals("OEBPS/chapter1.html", resource.getHref());
    Assert.assertEquals(MediaTypes.XHTML, resource.getMediaType());
    Assert.assertEquals(5100, resource.getData().length);
    expectedData = IOUtil.toByteArray(
        this.getClass().getResourceAsStream("/book1/chapter1.html"));
    Assert.assertArrayEquals(expectedData, resource.getData());
  }
}

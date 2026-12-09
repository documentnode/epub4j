package io.documentnode.epub4j.epub;

import io.documentnode.epub4j.domain.Author;
import io.documentnode.epub4j.domain.Book;
import io.documentnode.epub4j.domain.GuideReference;
import io.documentnode.epub4j.domain.Identifier;
import io.documentnode.epub4j.domain.LazyResource;
import io.documentnode.epub4j.domain.Resource;
import io.documentnode.epub4j.domain.TOCReference;
import io.documentnode.epub4j.util.CollectionUtil;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import org.junit.Assert;
import org.junit.Test;

public class EpubWriterTest {

  @Test
  public void testBook1() throws IOException {
    // create test book
    Book book = createTestBook();

    // write book to byte[]
    byte[] bookData = writeBookToByteArray(book);
    FileOutputStream fileOutputStream = new FileOutputStream("foo.zip");
    fileOutputStream.write(bookData);
    fileOutputStream.flush();
    fileOutputStream.close();
    Assert.assertNotNull(bookData);
    Assert.assertTrue(bookData.length > 0);

    // read book from byte[]
    Book readBook = new EpubReader()
        .readEpub(new ByteArrayInputStream(bookData));

    // assert book values are correct
    Assert.assertEquals(book.getMetadata().getTitles(),
        readBook.getMetadata().getTitles());
    Assert.assertEquals(Identifier.Scheme.ISBN,
        CollectionUtil.first(readBook.getMetadata().getIdentifiers())
            .getScheme());
    Assert.assertEquals(
        CollectionUtil.first(book.getMetadata().getIdentifiers()).getValue(),
        CollectionUtil.first(readBook.getMetadata().getIdentifiers())
            .getValue());
    Assert.assertEquals(CollectionUtil.first(book.getMetadata().getAuthors()),
        CollectionUtil.first(readBook.getMetadata().getAuthors()));
    Assert.assertEquals(1,
        readBook.getGuide().getGuideReferencesByType(GuideReference.COVER)
            .size());
    Assert.assertEquals(5, readBook.getSpine().size());
    Assert.assertNotNull(book.getCoverPage());
    Assert.assertNotNull(book.getCoverImage());
    Assert.assertEquals(4, readBook.getTableOfContents().size());

  }

  /**
   * Test for a very old bug where epub4j would throw a NullPointerException
   * when writing a book with a cover that has no id.
   *
   * @throws IOException
   * @throws FileNotFoundException
   */
  @Test
  public void testWritingBookWithCoverWithNullId()
      throws FileNotFoundException, IOException {
    Book book = new Book();
    book.getMetadata().addTitle("Epub test book 1");
    book.getMetadata().addAuthor(new Author("Joe", "Tester"));
    InputStream is = this.getClass().getResourceAsStream("/book1/cover.png");
    book.setCoverImage(new Resource(is, "cover.png"));
    // Add Chapter 1
    InputStream is1 = this.getClass()
        .getResourceAsStream("/book1/chapter1.html");
    book.addSection("Introduction", new Resource(is1, "chapter1.html"));

    EpubWriter epubWriter = new EpubWriter();
    epubWriter.write(book, new FileOutputStream("testbook1.epub"));
  }

  private Book createTestBook() throws IOException {
    Book book = new Book();

    book.getMetadata().addTitle("EPUB4J test book 1");
    book.getMetadata().addTitle("test2");

    book.getMetadata()
        .addIdentifier(new Identifier(Identifier.Scheme.ISBN, "987654321"));
    book.getMetadata().addAuthor(new Author("Joe", "Tester"));
    book.setCoverPage(
        new Resource(this.getClass().getResourceAsStream("/book1/cover.html"),
            "cover.html"));
    book.setCoverImage(
        new Resource(this.getClass().getResourceAsStream("/book1/cover.png"),
            "cover.png"));
    book.addSection("Chapter 1", new Resource(
        this.getClass().getResourceAsStream("/book1/chapter1.html"),
        "chapter1.html"));
    book.addResource(
        new Resource(this.getClass().getResourceAsStream("/book1/book1.css"),
            "book1.css"));
    TOCReference chapter2 = book.addSection("Second chapter", new Resource(
        this.getClass().getResourceAsStream("/book1/chapter2.html"),
        "chapter2.html"));
    book.addResource(new Resource(this.getClass().getResourceAsStream(
        "/book1/flowers.jpg"), "flowers.jpg"));
    book.addSection(chapter2, "Chapter 2 section 1", new Resource(
        this.getClass().getResourceAsStream("/book1/chapter2_1.html"),
        "chapter2_1.html"));
    book.addSection("Chapter 3", new Resource(
        this.getClass().getResourceAsStream("/book1/chapter3.html"),
        "chapter3.html"));
    return book;
  }

  private byte[] writeBookToByteArray(Book book) throws IOException {
    EpubWriter epubWriter = new EpubWriter();

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    epubWriter.write(book, out);
    return out.toByteArray();
  }
//
//	  public static void writeEpub(BookDTO dto) throws IOException{
//	        Book book = new Book();
//	       
//	        Resource coverImg = new Resource(new FileInputStream(ResourceBundle.getBundle("info.pxdev.pfi.webclient.resources.Config").getString("COVER_DIR")+dto.getCoverFileName()),dto.getCoverFileName());
//	               
//	        book.getMetadata().addTitle(dto.getTitle());
//	       
//	        if(dto.getIdentifier().getType().getName().equals("ISBN"))
//	            book.getMetadata().addIdentifier(new Identifier(Identifier.Scheme.ISBN, dto.getIdentifier().getIdentifier()));
//	        else
//	            book.getMetadata().addIdentifier(new Identifier(Identifier.Scheme.UUID, dto.getIdentifier().getIdentifier()));
//	       
//	        book.getMetadata().addAuthor(new Author(dto.getCreator().getName(), dto.getCreator().getLastName()));
//	        book.getMetadata().addPublisher(dto.getPublisher());
//	        book.getMetadata().addDate(new Date(dto.getLastModified()));
//	        book.getMetadata().addDescription(dto.getDescription());
//	        book.getMetadata().addType("TEXT");
//	        book.getMetadata().setLanguage(dto.getLanguage());
//	        book.getMetadata().setCoverImage(coverImg);
//	        book.getMetadata().setFormat(MediaTypes.EPUB.getName());
//	       
//	        for(BookSubCategoryDTO subject : dto.getSubjects()){
//	            book.getMetadata().getSubjects().add(subject.getName());   
//	        }
//	        for(BookContributorDTO contrib : dto.getContributors()){
//	            Author contributor = new Author(contrib.getName(), contrib.getLastName());
//	            contributor.setRelator(Relator.byCode(contrib.getType().getShortName()));
//	            book.getMetadata().addContributor(contributor);
//	        }
//	       
//	       
//	        book.setCoverImage(coverImg);
//	        for(BookChapterDTO chapter : dto.getChapters()){
//	            Resource aux = new Resource(HTMLGenerator.generateChapterHtmlStream(dto,chapter), "chapter"+chapter.getNumber()+".html");
//	            book.addSection(chapter.getTitle(), aux );
//	        }
//	       
//	        EpubWriter writer = new EpubWriter();
//	        FileOutputStream output = new FileOutputStream(ResourceBundle.getBundle("info.pxdev.pfi.webclient.resources.Config").getString("HTML_CHAPTERS")+dto.getId_book()+"\\test.epub");
//	       
//	        try {
//	            writer.write(book, output);
//	        } catch (XMLStreamException e) {
//	            // TODO Auto-generated catch block
//	            e.printStackTrace();
//	        } catch (FactoryConfigurationError e) {
//	            // TODO Auto-generated catch block
//	            e.printStackTrace();
//	        }
//	    }

  /**
   * A book read lazily can be written back over its own file: its
   * resources are copied from the original while writing, not loaded into
   * memory, and read from the new file afterwards, where they've moved
   * from EPUB/ to OEBPS/.
   */
  @Test
  public void testWriteOverFileReadLazily() throws IOException {
    Path folder = Files.createTempDirectory("overwrite");
    File file = folder.resolve("book.epub").toFile();
    try {
      try (InputStream in = getClass().getResourceAsStream(
          "/testbook1_epub_folder.epub")) {
        Files.copy(in, file.toPath());
      }
      Book expected = new EpubReader().readEpub(
          getClass().getResourceAsStream("/testbook1.epub"));

      try (Book book = new EpubReader().readEpubLazy(file, "UTF-8")) {
        new EpubWriter().write(book, file);

        for (int i = 0; i < book.getSpine().size(); i++) {
          LazyResource chapter =
              (LazyResource) book.getSpine().getResource(i);
          Assert.assertFalse("not loaded by writing", chapter.isInitialized());
          Assert.assertArrayEquals(expected.getSpine().getResource(i).getData(),
              chapter.getData());
        }
      }

      Book written = new EpubReader().readEpub(Files.newInputStream(
          file.toPath()));
      Assert.assertEquals(expected.getTitle(), written.getTitle());
      Assert.assertEquals(expected.getSpine().size(), written.getSpine().size());
      for (int i = 0; i < expected.getSpine().size(); i++) {
        Assert.assertArrayEquals(expected.getSpine().getResource(i).getData(),
            written.getSpine().getResource(i).getData());
      }
      try (ZipFile zip = new ZipFile(file)) {
        Assert.assertNotNull(zip.getEntry("OEBPS/content.opf"));
        Assert.assertNotNull(zip.getEntry("OEBPS/chapter1.html"));
        Assert.assertNull(zip.getEntry("EPUB/chapter1.html"));
      }
      try (Stream<Path> files = Files.list(folder)) {
        Assert.assertEquals("no temporary file left", 1, files.count());
      }
    } finally {
      try (Stream<Path> files = Files.list(folder)) {
        files.forEach(path -> path.toFile().delete());
      }
      folder.toFile().delete();
    }
  }

  /** Writing to another file doesn't load the lazy resources needlessly. */
  @Test
  public void testWriteToOtherFileKeepsBookLazy() throws IOException {
    Path folder = Files.createTempDirectory("lazyWrite");
    File source = folder.resolve("source.epub").toFile();
    File target = folder.resolve("target.epub").toFile();
    try {
      try (InputStream in = getClass().getResourceAsStream("/testbook1.epub")) {
        Files.copy(in, source.toPath());
      }
      try (Book book = new EpubReader().readEpubLazy(source, "UTF-8")) {
        new EpubWriter().write(book, target);

        boolean stillLazy = false;
        for (Resource resource : book.getResources().getAll()) {
          stillLazy |= resource instanceof LazyResource
              && !((LazyResource) resource).isInitialized();
        }
        Assert.assertTrue(stillLazy);
      }
      Assert.assertTrue(target.length() > 0);
    } finally {
      source.delete();
      target.delete();
      folder.toFile().delete();
    }
  }

  /**
   * Resources are written from getInputStream(), so a subclass that only
   * overrides that is written with its content.
   */
  @Test
  public void testWritesResourceFromGetInputStream() throws IOException {
    Book book = new Book();
    book.getMetadata().addTitle("Streamed");
    book.addResource(new Resource("extra/x.html") {
      @Override
      public InputStream getInputStream() {
        return new ByteArrayInputStream("<html>streamed</html>".getBytes());
      }
    });
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new EpubWriter().write(book, out);

    byte[] written = null;
    try (ZipInputStream zip = new ZipInputStream(
        new ByteArrayInputStream(out.toByteArray()))) {
      for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
        if (entry.getName().equals("OEBPS/extra/x.html")) {
          written = zip.readAllBytes();
        }
      }
    }
    Assert.assertArrayEquals("<html>streamed</html>".getBytes(), written);
  }

  /** A book with one chapter whose content can't be read. */
  private static Book bookWithUnreadableChapter(InputStream content) {
    Book book = new Book();
    book.getMetadata().addTitle("Broken");
    book.addSection("Chapter 1", new Resource("chapter1.html") {
      @Override
      public InputStream getInputStream() throws IOException {
        if (content == null) {
          throw new IOException("can't open");
        }
        return content;
      }
    });
    return book;
  }

  /** Gives a few bytes, then fails, like a file that breaks mid-read. */
  private static InputStream failingAfterSomeBytes() {
    return new InputStream() {
      private int left = 10;

      @Override
      public int read() throws IOException {
        if (left-- > 0) {
          return 'x';
        }
        throw new IOException("broken while reading");
      }
    };
  }

  /**
   * Writing to a file fails when a resource can't be read, whether opening
   * it fails or reading it fails partway, and the file keeps its contents.
   */
  @Test
  public void testWriteToFileFailsOnUnreadableResource() throws IOException {
    Path folder = Files.createTempDirectory("unreadable");
    Path file = folder.resolve("book.epub");
    try {
      try (InputStream in = getClass().getResourceAsStream("/testbook1.epub")) {
        Files.copy(in, file);
      }
      byte[] original = Files.readAllBytes(file);

      for (Book broken : Arrays.asList(bookWithUnreadableChapter(null),
          bookWithUnreadableChapter(failingAfterSomeBytes()))) {
        try {
          new EpubWriter().write(broken, file.toFile());
          Assert.fail("wrote a book with an unreadable resource");
        } catch (IOException e) {
          Assert.assertTrue(e.getMessage(),
              e.getMessage().contains("chapter1.html"));
        }
        Assert.assertArrayEquals("file unchanged", original,
            Files.readAllBytes(file));
        try (Stream<Path> files = Files.list(folder)) {
          Assert.assertEquals("no temporary file left", 1, files.count());
        }
      }
    } finally {
      try (Stream<Path> files = Files.list(folder)) {
        files.forEach(path -> path.toFile().delete());
      }
      folder.toFile().delete();
    }
  }

  /**
   * Writing to a stream fails when a resource can't be read, whether opening
   * it fails or reading it fails partway.
   */
  @Test
  public void testWriteToStreamFailsOnUnreadableResource() {
    for (Book broken : Arrays.asList(bookWithUnreadableChapter(null),
        bookWithUnreadableChapter(failingAfterSomeBytes()))) {
      try {
        new EpubWriter().write(broken, new ByteArrayOutputStream());
        Assert.fail("wrote a book with an unreadable resource");
      } catch (IOException e) {
        Assert.assertTrue(e.getMessage(),
            e.getMessage().contains("chapter1.html"));
      }
    }
  }

  /** A resource without data fails the write, naming the resource. */
  @Test
  public void testWriteFailsOnResourceWithoutData() {
    Book book = new Book();
    book.getMetadata().addTitle("Empty");
    book.addResource(new Resource("empty", null, "empty.html",
        io.documentnode.epub4j.domain.MediaTypes.XHTML));
    try {
      new EpubWriter().write(book, new ByteArrayOutputStream());
      Assert.fail("wrote a resource without data");
    } catch (IOException e) {
      Assert.assertTrue(e.getMessage(), e.getMessage().contains("empty.html"));
    }
  }

  /**
   * A resource that is in the book under two hrefs is written once, under
   * its own href, and listed once in the manifest.
   */
  @Test
  public void testWritesResourceUnderTwoHrefsOnce() throws IOException {
    Book book = new Book();
    book.getMetadata().addTitle("Alias");
    Resource chapter = new Resource("<html/>".getBytes(), "a.html");
    book.getResources().add(chapter);
    book.getResources().getResourceMap().put("alias.html", chapter);
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    new EpubWriter().write(book, out);

    int entries = 0;
    boolean aliasWritten = false;
    String opf = null;
    try (ZipInputStream zip = new ZipInputStream(
        new ByteArrayInputStream(out.toByteArray()))) {
      for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
        if (entry.getName().equals("OEBPS/a.html")) {
          entries++;
        } else if (entry.getName().equals("OEBPS/alias.html")) {
          aliasWritten = true;
        } else if (entry.getName().endsWith(".opf")) {
          opf = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
        }
      }
    }
    Assert.assertEquals(1, entries);
    Assert.assertFalse("alias.html isn't written", aliasWritten);
    Assert.assertNotNull(opf);
    Assert.assertEquals(1, opf.split("href=\"a.html\"", -1).length - 1);
    Assert.assertFalse(opf.contains("alias.html"));
  }

  /** Two different resources with the same href fail the write. */
  @Test
  public void testWriteFailsOnTwoResourcesWithSameHref() {
    Book book = new Book();
    book.getMetadata().addTitle("Conflict");
    book.getResources().add(new Resource("<p>a</p>".getBytes(), "a.html"));
    book.getResources().getResourceMap().put("b.html",
        new Resource("<p>b</p>".getBytes(), "a.html"));
    try {
      new EpubWriter().write(book, new ByteArrayOutputStream());
      Assert.fail("wrote two resources with the same href");
    } catch (DuplicateHrefException e) {
      Assert.assertEquals("a.html", e.getHref());
    } catch (IOException e) {
      throw new AssertionError("Unexpected IOException", e);
    }
  }

  /**
   * A resource whose href is changed to one another resource has fails the
   * write, instead of one of them being lost.
   */
  @Test
  public void testWriteFailsAfterSetHrefToTakenHref() {
    Book book = new Book();
    book.getMetadata().addTitle("Conflict");
    book.getResources().add(new Resource("<p>a</p>".getBytes(), "a.html"));
    Resource b = book.getResources().add(
        new Resource("<p>b</p>".getBytes(), "b.html"));

    b.setHref("a.html");

    try {
      new EpubWriter().write(book, new ByteArrayOutputStream());
      Assert.fail("wrote two resources with the same href");
    } catch (DuplicateHrefException e) {
      Assert.assertEquals("a.html", e.getHref());
    } catch (IOException e) {
      throw new AssertionError("Unexpected IOException", e);
    }
  }
}

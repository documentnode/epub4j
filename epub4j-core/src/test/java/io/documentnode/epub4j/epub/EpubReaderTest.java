package io.documentnode.epub4j.epub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.IOException;

import net.lingala.zip4j.ZipFile;
import org.junit.Test;

import io.documentnode.epub4j.domain.Book;
import io.documentnode.epub4j.domain.LazyResource;
import io.documentnode.epub4j.domain.Resource;
import io.documentnode.epub4j.domain.MediaTypes;

public class EpubReaderTest {

	@Test
	public void testCover_only_cover() throws IOException {
		Book book = new Book();

		book.setCoverImage(new Resource(this.getClass().getResourceAsStream(
				"/book1/cover.png"), "cover.png"));

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		(new EpubWriter()).write(book, out);
		byte[] epubData = out.toByteArray();
		Book readBook = new EpubReader().readEpub(new ByteArrayInputStream(
				epubData));
		assertNotNull(readBook.getCoverImage());
	}

	@Test
	public void testCover_cover_one_section() throws IOException {
		Book book = new Book();

		book.setCoverImage(new Resource(this.getClass().getResourceAsStream(
				"/book1/cover.png"), "cover.png"));
		book.addSection("Introduction", new Resource(this.getClass()
				.getResourceAsStream("/book1/chapter1.html"), "chapter1.html"));
		book.generateSpineFromTableOfContents();

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		(new EpubWriter()).write(book, out);
		byte[] epubData = out.toByteArray();
		Book readBook = new EpubReader().readEpub(new ByteArrayInputStream(
				epubData));
		assertNotNull(readBook.getCoverPage());
		assertEquals(1, readBook.getSpine().size());
		assertEquals(1, readBook.getTableOfContents().size());
	}

	@Test
	public void testReadEpub_opf_ncx_docs() throws IOException {
		Book book = new Book();

		book.setCoverImage(new Resource(this.getClass().getResourceAsStream(
				"/book1/cover.png"), "cover.png"));
		book.addSection("Introduction", new Resource(this.getClass()
				.getResourceAsStream("/book1/chapter1.html"), "chapter1.html"));
		book.generateSpineFromTableOfContents();

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		(new EpubWriter()).write(book, out);
		byte[] epubData = out.toByteArray();
		Book readBook = new EpubReader().readEpub(new ByteArrayInputStream(
				epubData));
		assertNotNull(readBook.getCoverPage());
		assertEquals(1, readBook.getSpine().size());
		assertEquals(1, readBook.getTableOfContents().size());
		assertNotNull(readBook.getOpfResource());
		assertNotNull(readBook.getNcxResource());
		assertEquals(MediaTypes.NCX, readBook.getNcxResource()
				.getMediaType());
	}

	/**
	 * A book read lazily from a file is the only thing to close: its
	 * resources load while it's open, and closing it releases the file.
	 */
	@Test
	public void testReadEpubLazyFromFile() throws IOException {
		File file = File.createTempFile("lazy", ".epub");
		try {
			Files.copy(getClass().getResourceAsStream("/testbook1.epub"),
					file.toPath(), StandardCopyOption.REPLACE_EXISTING);

			try (Book book = new EpubReader().readEpubLazy(file, "UTF-8")) {
				assertNotNull(book.getTitle());
				Resource chapter = book.getSpine().getResource(0);
				assertTrue(chapter.getData().length > 0);
			}

			assertTrue("nothing holds the file", file.delete());
		} finally {
			file.delete();
		}
	}

	/**
	 * readEpub loads every resource into memory: once it returns, the book
	 * no longer needs its file, even after the file is deleted.
	 */
	@Test
	public void testReadEpubFromZipFileLoadsEverything() throws IOException {
		File file = testBookFile();
		Book book;
		try (ZipFile zipFile = new ZipFile(file)) {
			book = new EpubReader().readEpub(zipFile);
		}
		assertTrue(file.delete());

		assertAllInMemory(book);
	}

	/** The same for a book read from a stream. */
	@Test
	public void testReadEpubFromStreamLoadsEverything() throws IOException {
		File file = testBookFile();
		Book book;
		try (InputStream in = new FileInputStream(file)) {
			book = new EpubReader().readEpub(in);
		}
		assertTrue(file.delete());

		assertAllInMemory(book);
	}

	private File testBookFile() throws IOException {
		File file = File.createTempFile("eager", ".epub");
		file.deleteOnExit();
		Files.copy(getClass().getResourceAsStream("/testbook1.epub"),
				file.toPath(), StandardCopyOption.REPLACE_EXISTING);
		return file;
	}

	private static void assertAllInMemory(Book book) throws IOException {
		assertNotNull(book.getTitle());
        assertFalse(book.getSpine().isEmpty());
		assertFalse(book.getResources().isEmpty());
		for (Resource resource : book.getResources().getAll()) {
			assertFalse(resource.getHref() + " is lazy",
					resource instanceof LazyResource);
			assertNotNull(resource.getHref() + " has no data",
					resource.getData());
		}
		assertTrue(book.getSpine().getResource(0).getData().length > 0);
	}
}

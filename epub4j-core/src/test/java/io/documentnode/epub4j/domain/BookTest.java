package io.documentnode.epub4j.domain;

import io.documentnode.epub4j.epub.EpubReader;
import io.documentnode.epub4j.epub.EpubWriter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

public class BookTest {

	@Test
	public void testGetContents1() {
		Book book = new Book();
		Resource resource1 = new Resource("id1", "Hello, world !".getBytes(), "chapter1.html", MediaTypes.XHTML);
		book.getSpine().addResource(resource1);
		book.getTableOfContents().addSection(resource1, "My first chapter");
		Assert.assertEquals(1, book.getContents().size());
	}

	@Test
	public void testGetContents2() {
		Book book = new Book();
		Resource resource1 = new Resource("id1", "Hello, world !".getBytes(), "chapter1.html", MediaTypes.XHTML);
		book.getSpine().addResource(resource1);
		Resource resource2 = new Resource("id1", "Hello, world !".getBytes(), "chapter2.html", MediaTypes.XHTML);
		book.getTableOfContents().addSection(resource2, "My first chapter");
		Assert.assertEquals(2, book.getContents().size());
	}

	@Test
	public void testGetContents3() {
		Book book = new Book();
		Resource resource1 = new Resource("id1", "Hello, world !".getBytes(), "chapter1.html", MediaTypes.XHTML);
		book.getSpine().addResource(resource1);
		Resource resource2 = new Resource("id1", "Hello, world !".getBytes(), "chapter2.html", MediaTypes.XHTML);
		book.getTableOfContents().addSection(resource2, "My first chapter");
		book.getGuide().addReference(new GuideReference(resource2, GuideReference.FOREWORD, "The Foreword"));
		Assert.assertEquals(2, book.getContents().size());
	}

	@Test
	public void testGetContents4() {
		Book book = new Book();
		
		Resource resource1 = new Resource("id1", "Hello, world !".getBytes(), "chapter1.html", MediaTypes.XHTML);
		book.getSpine().addResource(resource1);
		
		Resource resource2 = new Resource("id1", "Hello, world !".getBytes(), "chapter2.html", MediaTypes.XHTML);
		book.getTableOfContents().addSection(resource2, "My first chapter");

		Resource resource3 = new Resource("id1", "Hello, world !".getBytes(), "foreword.html", MediaTypes.XHTML);
		book.getGuide().addReference(new GuideReference(resource3, GuideReference.FOREWORD, "The Foreword"));

		Assert.assertEquals(3, book.getContents().size());
	}

	/** Writes an epub with one chapter, chapter1.html, holding the text. */
	private static void writeEpub(Path target, String text) throws IOException {
		Book book = new Book();
		book.getMetadata().addTitle("Close test");
		book.addSection("Chapter 1", new Resource(
				("<html><body><p>" + text + "</p></body></html>")
						.getBytes(StandardCharsets.UTF_8), "chapter1.html"));
		try (OutputStream out = Files.newOutputStream(target)) {
			new EpubWriter().write(book, out);
		}
	}

	/** Reads the resource's data without keeping it in the resource. */
	private static String read(Resource resource) throws IOException {
		try (InputStream in = resource.getInputStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/**
	 * A lazily read book keeps its file open until close(); after that it
	 * opens the file again when a lazy resource is read. Replacing the file
	 * shows which one it reads: a file that's still open keeps its old
	 * contents.
	 */
	@Test
	public void testCloseReleasesFile() throws IOException {
		Assume.assumeFalse("Windows can't replace a file that is open",
				System.getProperty("os.name").toLowerCase().startsWith("windows"));
		Path folder = Files.createTempDirectory("close");
		Path file = folder.resolve("book.epub");
		Path replacement = folder.resolve("replacement.epub");
		try {
			writeEpub(file, "first");
			writeEpub(replacement, "second");

			try (Book book = new EpubReader().readEpubLazy(file.toFile(),
					"UTF-8")) {
				Resource chapter = book.getResources().getByHref("chapter1.html");
				Assert.assertTrue(chapter instanceof LazyResource);
				Assert.assertTrue(read(chapter).contains("first"));

				Files.move(replacement, file, StandardCopyOption.REPLACE_EXISTING);
				Assert.assertTrue("still open", read(chapter).contains("first"));

				book.close();
				Assert.assertTrue("opened again", read(chapter).contains("second"));
			}
		} finally {
			Files.deleteIfExists(replacement);
			Files.deleteIfExists(file);
			Files.deleteIfExists(folder);
		}
	}

	/** Closing a book that holds no file does nothing, also twice. */
	@Test
	public void testCloseBookWithoutFile() throws IOException {
		Book book = new Book();
		Resource chapter = new Resource("id1", "Hello".getBytes(),
				"chapter1.html", MediaTypes.XHTML);
		book.addSection("Chapter 1", chapter);

		book.close();
		book.close();

		Assert.assertArrayEquals("Hello".getBytes(), chapter.getData());
	}

	/** close() leaves providers it didn't create to whoever created them. */
	@Test
	public void testCloseLeavesOtherProvidersOpen() throws IOException {
		class SharedProvider implements LazyResourceProvider, java.io.Closeable {
			boolean closed;

			@Override
			public InputStream getResourceStream(String href) {
				return new ByteArrayInputStream("Hello".getBytes());
			}

			@Override
			public void close() {
				closed = true;
			}
		}
		SharedProvider provider = new SharedProvider();
		Book book = new Book();
		book.addResource(new LazyResource(provider, "chapter1.html"));

		book.close();

		Assert.assertFalse(provider.closed);
	}
}

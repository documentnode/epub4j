package io.documentnode.epub4j.epub;

import io.documentnode.epub4j.domain.Book;
import io.documentnode.epub4j.domain.MediaTypes;
import io.documentnode.epub4j.domain.Resource;
import io.documentnode.epub4j.util.IOUtil;
import io.documentnode.minilog.Logger;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.xmlpull.v1.XmlSerializer;

/**
 * Generates an epub file. Not thread-safe, single use object.
 *
 * @author paul
 */
public class EpubWriter {

  private final static Logger log = Logger.create(EpubWriter.class);

  // package
  static final String EMPTY_NAMESPACE_PREFIX = "";

  private static final int WRITE_BUFFER_SIZE = 64 * 1024;

  /** The folder for the package document and resources in the epub. */
  private static final String CONTENT_FOLDER = "OEBPS/";

  private BookProcessor bookProcessor = BookProcessor.IDENTITY_BOOKPROCESSOR;

  public EpubWriter() {
    this(BookProcessor.IDENTITY_BOOKPROCESSOR);
  }


  public EpubWriter(BookProcessor bookProcessor) {
    this.bookProcessor = bookProcessor;
  }


  /**
   * Writes the book to the stream.
   *
   * @param book the book
   * @param out where to write it
   * @throws IOException if writing fails, or a resource can't be read; the
   * stream then holds an incomplete book
   */
  public void write(Book book, OutputStream out) throws IOException {
    book = processBook(book);
    // The deflater writes in small chunks; buffer them so an unbuffered target
    // (e.g. a FileOutputStream) doesn't get a system call per chunk.
    ZipOutputStream resultStream = new ZipOutputStream(
        new BufferedOutputStream(out, WRITE_BUFFER_SIZE));
    writeMimeType(resultStream);
    writeContainer(resultStream);
    initTOCResource(book);
    writeResources(book, resultStream);
    writePackageDocument(book, resultStream);
    resultStream.close();
  }

  /**
   * Writes the book to the file. It is written to a temporary file in the
   * same folder first and moved into place when complete, so a failed write
   * leaves no partial file behind and doesn't damage an existing one. A
   * resource that can't be read fails the write with an exception, so the
   * file is never replaced by an incomplete book.
   * <p>
   * The file may also be the one the book was read from with
   * {@link EpubReader#readEpubLazy}; the book's lazy resources keep working
   * after it is overwritten.
   *
   * @param book the book
   * @param file where to write it
   * @throws IOException if writing fails, or a resource can't be read; the
   * file is then left as it was
   */
  public void write(Book book, File file) throws IOException {
    Path target = file.toPath().toAbsolutePath();
    Path temporary = Files.createTempFile(target.getParent(),
        target.getFileName().toString(), ".tmp");
    try {
      try (OutputStream out = Files.newOutputStream(temporary)) {
        write(book, out);
      }
      // a file that's open can't be replaced on Windows
      book.releaseFile(file);
      try {
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
      }
      book.relocateLazyResources(file, CONTENT_FOLDER);
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  private Book processBook(Book book) {
    if (bookProcessor != null) {
      book = bookProcessor.processBook(book);
    }
    return book;
  }

  private void initTOCResource(Book book) {
    Resource tocResource;
    try {
      tocResource = NCXDocument.createNCXResource(book);
      Resource currentTocResource = book.getSpine().getTocResource();
      if (currentTocResource != null) {
        book.getResources().remove(currentTocResource.getHref());
      }
      book.getSpine().setTocResource(tocResource);
      book.getResources().add(tocResource);
    } catch (Exception ex) {
      log.error(
          "Error writing table of contents: "
              + ex.getClass().getName() + ": " + ex.getMessage(), ex);
    }
  }


  /**
   * Writes each resource once, under its own href. Other hrefs a resource is
   * in the book under aren't written, and are logged.
   *
   * @throws DuplicateHrefException if two different resources have the same
   * href
   */
  private void writeResources(Book book, ZipOutputStream resultStream)
      throws IOException {
    Map<String, Resource> written = new HashMap<>();
    for (Map.Entry<String, Resource> entry
        : book.getResources().getResourceMap().entrySet()) {
      Resource resource = entry.getValue();
      if (!entry.getKey().equals(resource.getHref())) {
        log.warn("Not writing " + entry.getKey() + ": the resource there is "
            + "written under its own href, " + resource.getHref());
      }
      Resource previous = written.putIfAbsent(resource.getHref(), resource);
      if (previous == null) {
        writeResource(resource, resultStream);
      } else if (previous != resource) {
        throw new DuplicateHrefException(resource.getHref());
      }
    }
  }

  /**
   * Writes the resource to the resultStream.
   *
   * @param resource
   * @param resultStream
   * @throws IOException
   */
  private void writeResource(Resource resource, ZipOutputStream resultStream)
      throws IOException {
    if (resource == null) {
      return;
    }
    try {
      resultStream.putNextEntry(
          new ZipEntry(CONTENT_FOLDER + resource.getHref()));
      try (InputStream inputStream = resource.getInputStream()) {
        IOUtil.copy(inputStream, resultStream);
      }
    } catch (Exception e) {
      throw new IOException(
          "Could not write resource " + resource.getHref(), e);
    }
  }


  private void writePackageDocument(Book book, ZipOutputStream resultStream)
      throws IOException {
    resultStream.putNextEntry(new ZipEntry(CONTENT_FOLDER + "content.opf"));
    XmlSerializer xmlSerializer = EpubProcessorSupport
        .createXmlSerializer(resultStream);
    PackageDocumentWriter.write(this, xmlSerializer, book);
    xmlSerializer.flush();
//		String resultAsString = result.toString();
//		resultStream.write(resultAsString.getBytes(Constants.ENCODING));
  }

  /**
   * Writes the META-INF/container.xml file.
   *
   * @param resultStream
   * @throws IOException
   */
  private void writeContainer(ZipOutputStream resultStream) throws IOException {
    resultStream.putNextEntry(new ZipEntry("META-INF/container.xml"));
    Writer out = new OutputStreamWriter(resultStream);
    out.write("<?xml version=\"1.0\"?>\n");
    out.write(
        "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">\n");
    out.write("\t<rootfiles>\n");
    out.write("\t\t<rootfile full-path=\"" + CONTENT_FOLDER
        + "content.opf\" media-type=\"application/oebps-package+xml\"/>\n");
    out.write("\t</rootfiles>\n");
    out.write("</container>");
    out.flush();
  }

  /**
   * Stores the mimetype as an uncompressed file in the ZipOutputStream.
   *
   * @param resultStream
   * @throws IOException
   */
  private void writeMimeType(ZipOutputStream resultStream) throws IOException {
    ZipEntry mimetypeZipEntry = new ZipEntry("mimetype");
    mimetypeZipEntry.setMethod(ZipEntry.STORED);
    byte[] mimetypeBytes = MediaTypes.EPUB.getName().getBytes();
    mimetypeZipEntry.setSize(mimetypeBytes.length);
    mimetypeZipEntry.setCrc(calculateCrc(mimetypeBytes));
    resultStream.putNextEntry(mimetypeZipEntry);
    resultStream.write(mimetypeBytes);
  }

  private long calculateCrc(byte[] data) {
    CRC32 crc = new CRC32();
    crc.update(data);
    return crc.getValue();
  }

  String getNcxId() {
    return "ncx";
  }

  String getNcxHref() {
    return "toc.ncx";
  }

  String getNcxMediaType() {
    return MediaTypes.NCX.getName();
  }

  public BookProcessor getBookProcessor() {
    return bookProcessor;
  }


  public void setBookProcessor(BookProcessor bookProcessor) {
    this.bookProcessor = bookProcessor;
  }

}

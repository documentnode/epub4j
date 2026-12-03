package io.documentnode.epub4j.util;

import io.documentnode.epub4j.Constants;
import io.documentnode.epub4j.domain.MediaType;
import io.documentnode.epub4j.domain.MediaTypes;
import io.documentnode.epub4j.domain.Resource;
import io.documentnode.epub4j.epub.EpubProcessorSupport;
import net.lingala.zip4j.io.inputstream.ZipInputStream;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.LocalFileHeader;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;
import java.io.*;

/**
 * Various resource utility methods
 *
 * @author paul
 */
public class ResourceUtil {

  public static Resource createResource(File file) throws IOException {
    if (file == null) {
      return null;
    }
    MediaType mediaType = MediaTypes.determineMediaType(file.getName());
    byte[] data = IOUtil.toByteArray(new FileInputStream(file));
    Resource result = new Resource(data, mediaType);
    return result;
  }


  /**
   * Creates a resource with as contents a html page with the given title.
   *
   * @param title
   * @param href
   * @return a resource with as contents a html page with the given title.
   */
  public static Resource createResource(String title, String href) {
    String content =
        "<html><head><title>" + title + "</title></head><body><h1>" + title
            + "</h1></body></html>";
    return new Resource(null, content.getBytes(), href, MediaTypes.XHTML,
        Constants.CHARACTER_ENCODING);
  }

  /**
   * Creates a resource out of the given zipEntry and zipInputStream.
   *
   * @param zipEntry
   * @param zipInputStream
   * @return a resource created out of the given zipEntry and zipInputStream.
   * @throws IOException
   */
  public static Resource createResource(LocalFileHeader zipEntry,
                                        ZipInputStream zipInputStream) throws IOException {
    return new Resource(zipInputStream, zipEntry.getFileName());

  }
  public static Resource createResource(FileHeader zipEntry,
                                        ZipInputStream zipInputStream) throws IOException {
    return new Resource(zipInputStream, zipEntry.getFileName());

  }

  /**
   * Converts a given string from given input character encoding to the requested output character encoding.
   *
   * @param inputEncoding
   * @param outputEncoding
   * @param input
   * @return the string from given input character encoding converted to the requested output character encoding.
   * @throws UnsupportedEncodingException
   */
  public static byte[] recode(String inputEncoding, String outputEncoding,
      byte[] input) throws UnsupportedEncodingException {
    return new String(input, inputEncoding).getBytes(outputEncoding);
  }

  /**
   * Gets the contents of the Resource as an InputSource in a null-safe manner.
   *
   */
  public static InputSource getInputSource(Resource resource)
      throws IOException {
    if (resource == null) {
      return null;
    }
    Reader reader = resource.getReader();
    if (reader == null) {
      return null;
    }
    InputSource inputSource = new InputSource(reader);
    return inputSource;
  }


  /**
   * One DocumentBuilder per thread: creating a builder is expensive and
   * builders are not thread-safe, but they can be reused after reset().
   */
  private static final ThreadLocal<DocumentBuilder> THREAD_DOCUMENT_BUILDER =
      new ThreadLocal<>();

  /**
   * Reads parses the xml therein and returns the result as a Document
   */
  public static Document getAsDocument(Resource resource)
      throws SAXException, IOException, ParserConfigurationException {
    DocumentBuilder documentBuilder = threadDocumentBuilder();
    try {
      return getAsDocument(resource, documentBuilder);
    } finally {
      releaseThreadDocumentBuilder(documentBuilder);
    }
  }

  /**
   * This thread's reusable DocumentBuilder, with a fresh epub4j
   * EntityResolver, which looks up DTDs in epub4j's classpath only.
   */
  private static DocumentBuilder threadDocumentBuilder() {
    DocumentBuilder result = THREAD_DOCUMENT_BUILDER.get();
    if (result == null) {
      result = EpubProcessorSupport.createDocumentBuilder();
      if (result == null) {
        return null;
      }
      THREAD_DOCUMENT_BUILDER.set(result);
    } else {
      // the resolver keeps state (the previous location), so use a new one
      result.setEntityResolver(EpubProcessorSupport.getEntityResolver());
    }
    return result;
  }

  /**
   * Resets the builder after use, so the thread doesn't keep references to
   * the last parsed input or to epub4j's resolver. That matters for
   * long-lived pooled threads, and for plugin systems that unload epub4j's
   * class loader. The builder is only used again through
   * {@link #threadDocumentBuilder()}, which gives it a new resolver.
   */
  private static void releaseThreadDocumentBuilder(
      DocumentBuilder documentBuilder) {
    if (documentBuilder == null) {
      return;
    }
    try {
      documentBuilder.reset();
      documentBuilder.setEntityResolver(null);
    } catch (RuntimeException e) {
      // a builder in an unknown state must not be reused
      THREAD_DOCUMENT_BUILDER.remove();
    }
  }

  /**
   * Reads the given resources inputstream, parses the xml therein and returns the result as a Document
   *
   * @param resource
   * @param documentBuilder
   * @return the document created from the given resource
   * @throws UnsupportedEncodingException
   * @throws SAXException
   * @throws IOException
   * @throws ParserConfigurationException
   */
  public static Document getAsDocument(Resource resource,
      DocumentBuilder documentBuilder)
      throws UnsupportedEncodingException, SAXException, IOException, ParserConfigurationException {
    InputSource inputSource = getInputSource(resource);
    if (inputSource == null) {
      return null;
    }
    Document result = documentBuilder.parse(inputSource);
    return result;
  }
}

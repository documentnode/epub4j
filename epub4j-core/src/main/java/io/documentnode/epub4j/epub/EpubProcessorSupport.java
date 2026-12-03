package io.documentnode.epub4j.epub;

import io.documentnode.epub4j.Constants;
import io.documentnode.minilog.Logger;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UnsupportedEncodingException;
import java.io.Writer;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.kxml2.io.KXmlSerializer;
import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xmlpull.v1.XmlSerializer;

/**
 * Various low-level support methods for reading/writing epubs.
 *
 * @author paul.siegmann
 *
 */
public class EpubProcessorSupport {

  private static final Logger log = Logger.create(EpubProcessorSupport.class);

  protected static DocumentBuilderFactory documentBuilderFactory;

  static {
    init();
  }

  static class EntityResolverImpl implements EntityResolver {

    private String previousLocation;

    @Override
    public InputSource resolveEntity(String publicId, String systemId)
        throws SAXException, IOException {
      String resourcePath;
      if (systemId.startsWith("http:")) {
        URL url = new URL(systemId);
        resourcePath = DTD_FOLDER + url.getHost() + url.getPath();
        previousLocation = resourcePath
            .substring(0, resourcePath.lastIndexOf('/'));
      } else {
        resourcePath =
            previousLocation + systemId.substring(systemId.lastIndexOf('/'));
      }

      byte[] dtd = loadCachedResource(resourcePath);
      if (dtd == null) {
        throw new RuntimeException(
            "remote resource is not cached : [" + systemId
                + "] cannot continue");
      }

      InputSource result = new InputSource(new ByteArrayInputStream(dtd));
      result.setPublicId(publicId);
      result.setSystemId(systemId);
      return result;
    }
  }

  /** The classpath folder of the DTDs bundled with epub4j. */
  private static final String DTD_FOLDER = "dtd/";

  /**
   * Most DTDs kept in {@link #RESOLVED_RESOURCES}. epub4j bundles 50; the
   * cap is for paths that still reach the same file under another name,
   * e.g. in another letter case on a case-insensitive file system.
   */
  private static final int MAX_CACHED_RESOURCES = 64;

  /**
   * DTDs bundled with epub4j, read from the classpath once, by normalized
   * path. Holds at most about {@link #MAX_CACHED_RESOURCES}; DTDs past that
   * are read from the classpath each time.
   */
  private static final Map<String, byte[]> RESOLVED_RESOURCES =
      new ConcurrentHashMap<>();

  private static byte[] loadCachedResource(String resourcePath)
      throws IOException {
    String path = normalizeDtdPath(resourcePath);
    if (path == null) {
      return null;
    }
    byte[] cached = RESOLVED_RESOURCES.get(path);
    if (cached == null) {
      try (InputStream in = EpubProcessorSupport.class.getClassLoader()
          .getResourceAsStream(path)) {
        if (in == null) {
          // not bundled: don't remember it, so odd DOCTYPEs can't grow the map
          return null;
        }
        cached = in.readAllBytes();
      }
      // threads adding at the same time can each pass the check, so the
      // map can go over the cap by a few entries, but not grow without limit
      if (RESOLVED_RESOURCES.size() < MAX_CACHED_RESOURCES) {
        RESOLVED_RESOURCES.putIfAbsent(path, cached);
      }
    }
    return cached;
  }

  /**
   * The path with "." and ".." segments resolved and empty segments
   * dropped, so each file has one path, or null if it leaves
   * {@link #DTD_FOLDER}. The path comes from the document's DOCTYPE, so it
   * can't be trusted: from a directory classpath, ".." would reach other
   * files, and a backslash is a separator on Windows.
   */
  private static String normalizeDtdPath(String resourcePath) {
    if (resourcePath.indexOf('\\') >= 0) {
      return null;
    }
    Deque<String> segments = new ArrayDeque<>();
    for (String segment : resourcePath.split("/")) {
      if (segment.equals("..")) {
        if (segments.isEmpty()) {
          return null;
        }
        segments.removeLast();
      } else if (!segment.isEmpty() && !segment.equals(".")) {
        segments.addLast(segment);
      }
    }
    String path = String.join("/", segments);
    return path.startsWith(DTD_FOLDER) ? path : null;
  }

  /**
   * One DocumentBuilder per thread: creating a builder is expensive and
   * builders are not thread-safe, but they can be reused after reset().
   */
  private static final ThreadLocal<DocumentBuilder> THREAD_DOCUMENT_BUILDER =
      new ThreadLocal<>();


  private static void init() {
    EpubProcessorSupport.documentBuilderFactory = DocumentBuilderFactory
        .newInstance();
    documentBuilderFactory.setNamespaceAware(true);
    documentBuilderFactory.setValidating(false);
  }

  public static XmlSerializer createXmlSerializer(OutputStream out)
      throws UnsupportedEncodingException {
    return createXmlSerializer(
        new OutputStreamWriter(out, Constants.CHARACTER_ENCODING));
  }

  public static XmlSerializer createXmlSerializer(Writer out) {
    XmlSerializer result = null;
    try {
      /*
       * Disable XmlPullParserFactory here before it doesn't work when
       * building native image using GraalVM
       */
      // XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
      // factory.setValidating(true);
      // result = factory.newSerializer();

      result = new KXmlSerializer();
      result.setFeature(
          "http://xmlpull.org/v1/doc/features.html#indent-output", true);
      result.setOutput(out);
    } catch (Exception e) {
      log.error(
          "When creating XmlSerializer: " + e.getClass().getName() + ": " + e
              .getMessage());
    }
    return result;
  }

  /**
   * Gets an EntityResolver that loads dtd's and such from the epub4j classpath.
   * In order to enable the loading of relative urls the given EntityResolver contains the previousLocation.
   * Because of a new EntityResolver is created every time this method is called.
   * Fortunately the EntityResolver created uses up very little memory per instance.
   *
   * @return an EntityResolver that loads dtd's and such from the epub4j classpath.
   */
  public static EntityResolver getEntityResolver() {
    return new EntityResolverImpl();
  }

  public DocumentBuilderFactory getDocumentBuilderFactory() {
    return documentBuilderFactory;
  }

  /**
   * Returns this thread's reusable DocumentBuilder, with a fresh epub4j
   * EntityResolver. Use it for a single parse on this thread, then pass it to
   * {@link #releaseThreadDocumentBuilder(DocumentBuilder)}.
   *
   * @return a DocumentBuilder that looks up dtd's and schema's from epub4j's classpath.
   */
  public static DocumentBuilder getThreadDocumentBuilder() {
    DocumentBuilder result = THREAD_DOCUMENT_BUILDER.get();
    if (result == null) {
      result = createDocumentBuilder();
      if (result == null) {
        return null;
      }
      THREAD_DOCUMENT_BUILDER.set(result);
    } else {
      // the resolver keeps state (the previous location), so use a new one
      result.setEntityResolver(getEntityResolver());
    }
    return result;
  }

  /**
   * Resets a builder from {@link #getThreadDocumentBuilder()} after use, so
   * the thread doesn't keep references to the last parsed input or to
   * epub4j's resolver. That matters for long-lived pooled threads, and for
   * plugin systems that unload epub4j's class loader.
   *
   * @param documentBuilder the builder to release, may be null
   */
  public static void releaseThreadDocumentBuilder(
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

  public static DocumentBuilder createDocumentBuilder() {
    DocumentBuilder result = null;
    try {
      result = documentBuilderFactory.newDocumentBuilder();
      result.setEntityResolver(getEntityResolver());
    } catch (ParserConfigurationException e) {
      log.error(e.getMessage());
    }
    return result;
  }
}

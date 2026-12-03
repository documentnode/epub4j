package io.documentnode.epub4j.epub;

import io.documentnode.epub4j.domain.*;
import io.documentnode.epub4j.util.CollectionUtil;
import io.documentnode.epub4j.util.IOUtil;
import io.documentnode.minilog.Logger;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.io.inputstream.ZipInputStream;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.LocalFileHeader;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;

/**
 * Loads Resources from inputStreams, ZipFiles, etc
 *
 * @author paul
 */
public class ResourcesLoader {

  private static final Logger log = Logger.create(ResourcesLoader.class);

  /**
   * Loads the entries of the zipFile as resources.
   * <p>
   * The MediaTypes that are in the lazyLoadedTypes will not get their
   * contents loaded, but are stored as references to entries into the
   * ZipFile and are loaded on demand by the Resource system.</p>
   *
   * <p>Plain (unencrypted, non-split) archives are read through a single
   * {@link java.util.zip.ZipFile}, which opens the file once and reads every
   * entry into an array sized from its header (only a hint, see
   * {@link IOUtil#toByteArray(InputStream, long)}). zip4j opens the file
   * again for every entry, which is much slower for books with many
   * chapters. Encrypted or
   * split archives, and archives whose entry names the JDK can't decode,
   * still go through zip4j.</p>
   *
   * <p>How the two readers compare:</p>
   * <ul>
   * <li>Both readers check CRCs of the resources they load, and throw a
   * {@link net.lingala.zip4j.exception.ZipException} for an entry whose
   * data doesn't match. Lazy resources aren't checked when they are loaded
   * later, as before.</li>
   * <li>Unless a charset is set (below), entry names stored without the
   * zip's UTF-8 flag are decoded as UTF-8 by the JDK reader, so a UTF-8
   * name stored without the flag, as many EPUB tools write them, matches
   * its href in the manifest. zip4j decodes such names as CP437, so
   * <code>OEBPS/caf&eacute;.html</code> comes back as
   * <code>OEBPS/caf&#x251C;&#x2310;.html</code>. If even one name isn't
   * valid UTF-8, the whole archive is read by zip4j, and all its names
   * without the flag are decoded as CP437.</li>
   * <li>A charset set with {@code ZipFile.setCharset} is used by both
   * readers, and by the lazy resources, to decode names stored without the
   * flag.</li>
   * </ul>
   *
   * @param zipFile
   * @param defaultHtmlEncoding
   * @param lazyLoadedTypes
   * @return
   * @throws IOException
   */
  public static Resources loadResources(ZipFile zipFile,
      String defaultHtmlEncoding,
      List<MediaType> lazyLoadedTypes) throws IOException {

    if (canUseJdkZip(zipFile)) {
      try {
        return loadResourcesWithJdkZip(zipFile.getFile(), zipFile.getCharset(),
            defaultHtmlEncoding,
            lazyLoadedTypes);
      } catch (ZipException | IllegalArgumentException e) {
        // e.g. entry names that are not valid UTF-8; zip4j is more lenient
        log.debug("Falling back to zip4j for " + zipFile.getFile() + ": "
            + e.getMessage());
      }
    }
    return loadResourcesWithZip4j(zipFile, defaultHtmlEncoding,
        lazyLoadedTypes);
  }

  private static boolean canUseJdkZip(ZipFile zipFile) {
    try {
      File file = zipFile.getFile();
      return file != null && file.isFile()
          && !zipFile.isEncrypted() && !zipFile.isSplitArchive();
    } catch (IOException e) {
      return false;
    }
  }

  /**
   * @param charset decodes entry names stored without the zip's UTF-8 flag,
   * as zip4j would with the charset set on its ZipFile
   */
  private static Resources loadResourcesWithJdkZip(File file, Charset charset,
      String defaultHtmlEncoding, List<MediaType> lazyLoadedTypes)
      throws IOException {
    Resources result = new Resources();
    LazyResourceProvider resourceProvider = null;

    try (java.util.zip.ZipFile jdkZip =
        new java.util.zip.ZipFile(file, charset)) {
      Enumeration<? extends ZipEntry> entries = jdkZip.entries();
      while (entries.hasMoreElements()) {
        ZipEntry zipEntry = entries.nextElement();
        if (zipEntry.isDirectory()) {
          continue;
        }
        String href = zipEntry.getName();

        Resource resource;
        if (shouldLoadLazy(href, lazyLoadedTypes)) {
          if (resourceProvider == null) {
            resourceProvider =
                new EpubResourceProvider(file.getAbsolutePath(), charset);
          }
          resource = new LazyResource(resourceProvider, zipEntry.getSize(),
              href);
        } else {
          try (CheckedInputStream in = new CheckedInputStream(
              jdkZip.getInputStream(zipEntry), new CRC32())) {
            byte[] data = IOUtil.toByteArray(in, zipEntry.getSize());
            verifyCrc(zipEntry, in.getChecksum().getValue());
            resource = new Resource(null, data, href,
                MediaTypes.determineMediaType(href));
          }
        }
        addResource(result, resource, defaultHtmlEncoding);
      }
    }
    return result;
  }

  /**
   * The JDK's ZipFile doesn't check CRCs; zip4j does. Throws what zip4j
   * throws if the entry's data, all of which was read, doesn't match its CRC.
   */
  private static void verifyCrc(ZipEntry entry, long crc) throws IOException {
    if (entry.getCrc() != -1 && entry.getCrc() != crc) {
      throw new ZipException(
          "Reached end of entry, but crc verification failed for "
              + entry.getName());
    }
  }

  private static Resources loadResourcesWithZip4j(ZipFile zipFile,
      String defaultHtmlEncoding, List<MediaType> lazyLoadedTypes)
      throws IOException {
    LazyResourceProvider resourceProvider =
        new EpubResourceProvider(zipFile.getFile().getAbsolutePath());

    Resources result = new Resources();
    List<FileHeader> entries = zipFile.getFileHeaders();

    for (FileHeader zipEntry : entries) {

      if (zipEntry == null || zipEntry.isDirectory()) {
        continue;
      }

      String href = zipEntry.getFileName();

      Resource resource;

      if (shouldLoadLazy(href, lazyLoadedTypes)) {
        resource = new LazyResource(resourceProvider,
            zipEntry.getUncompressedSize(), href);
      } else {
        // zip4j opens the file for every entry stream: always close it
        try (InputStream in = zipFile.getInputStream(zipEntry)) {
          resource = new Resource(null,
              IOUtil.toByteArray(in, zipEntry.getUncompressedSize()),
              href, MediaTypes.determineMediaType(href));
        }
      }
      addResource(result, resource, defaultHtmlEncoding);
    }

    return result;
  }

  private static void addResource(Resources result, Resource resource,
      String defaultHtmlEncoding) {
    if (resource.getMediaType() == MediaTypes.XHTML) {
      resource.setInputEncoding(defaultHtmlEncoding);
    }
    result.add(resource);
  }

  /**
   * Whether the given href will load a mediaType that is in the
   * collection of lazilyLoadedMediaTypes.
   *
   * @param href
   * @param lazilyLoadedMediaTypes
   * @return Whether the given href will load a mediaType that is
   * in the collection of lazilyLoadedMediaTypes.
   */
  private static boolean shouldLoadLazy(String href,
      Collection<MediaType> lazilyLoadedMediaTypes) {
    if (CollectionUtil.isEmpty(lazilyLoadedMediaTypes)) {
      return false;
    }
    MediaType mediaType = MediaTypes.determineMediaType(href);
    return lazilyLoadedMediaTypes.contains(mediaType);
  }

  /**
   * Loads all entries from the ZipInputStream as Resources.
   *
   * Loads the contents of all ZipEntries into memory.
   * Is fast, but may lead to memory problems when reading large books
   * on devices with small amounts of memory.
   *
   * @param zipInputStream
   * @param defaultHtmlEncoding
   * @return
   * @throws IOException
   */
  public static Resources loadResources(ZipInputStream zipInputStream,
      String defaultHtmlEncoding) throws IOException {
    Resources result = new Resources();
    LocalFileHeader zipEntry;
    do {
      // get next valid zipEntry
      zipEntry = getNextZipEntry(zipInputStream);
      if ((zipEntry == null) || zipEntry.isDirectory()) {
        continue;
      }

      // store resource. The local header size is only a hint: it may be 0
      // when the entry uses a data descriptor, or wrong in a corrupt file;
      // toByteArray reads what the entry actually holds.
      String href = zipEntry.getFileName();
      Resource resource = new Resource(null,
          IOUtil.toByteArray(zipInputStream, zipEntry.getUncompressedSize()),
          href, MediaTypes.determineMediaType(href));
      addResource(result, resource, defaultHtmlEncoding);
    } while (zipEntry != null);

    return result;
  }


  private static LocalFileHeader getNextZipEntry(ZipInputStream zipInputStream)
      throws IOException {
    try {
      return zipInputStream.getNextEntry();
    } catch (IOException e) {
      //see <a href="https://github.com/psiegman/epublib/issues/122">Issue #122 Infinite loop</a>.
      //when reading a file that is not a real zip archive or a zero length file, zipInputStream.getNextEntry()
      //throws an exception and does not advance, so loadResources enters an infinite loop
      log.error("Invalid or damaged zip file.", e);
      throw e;
    }
  }

  /**
   * Loads all entries from the ZipInputStream as Resources.
   *
   * Loads the contents of all ZipEntries into memory.
   * Is fast, but may lead to memory problems when reading large books
   * on devices with small amounts of memory.
   *
   * @param zipFile
   * @param defaultHtmlEncoding
   * @return
   * @throws IOException
   */
  public static Resources loadResources(ZipFile zipFile,
      String defaultHtmlEncoding) throws IOException {
    return loadResources(zipFile, defaultHtmlEncoding, Collections.emptyList());
  }
}

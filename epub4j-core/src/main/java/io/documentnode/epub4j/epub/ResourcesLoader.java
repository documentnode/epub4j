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
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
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
   *
   * The MediaTypes that are in the lazyLoadedTypes will not get their
   * contents loaded, but are stored as references to entries into the
   * ZipFile and are loaded on demand by the Resource system.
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
        return loadResourcesWithJdkZip(zipFile.getFile(), defaultHtmlEncoding,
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

  private static Resources loadResourcesWithJdkZip(File file,
      String defaultHtmlEncoding, List<MediaType> lazyLoadedTypes)
      throws IOException {
    Resources result = new Resources();
    LazyResourceProvider resourceProvider = null;

    try (java.util.zip.ZipFile jdkZip = new java.util.zip.ZipFile(file)) {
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
            resourceProvider = new EpubResourceProvider(file.getAbsolutePath());
          }
          resource = new LazyResource(resourceProvider, zipEntry.getSize(),
              href);
        } else {
          try (InputStream in = jdkZip.getInputStream(zipEntry)) {
            resource = new Resource(null,
                IOUtil.toByteArray(in, zipEntry.getSize()), href,
                MediaTypes.determineMediaType(href));
          }
        }
        addResource(result, resource, defaultHtmlEncoding);
      }
    }
    return result;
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

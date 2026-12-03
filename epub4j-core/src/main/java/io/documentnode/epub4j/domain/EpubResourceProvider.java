package io.documentnode.epub4j.domain;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Loads lazy resources from an epub file.
 *
 * <p>The zip file is opened on first use and kept open, so loading many lazy
 * resources doesn't re-open the file and re-parse its central directory for
 * every one of them. {@link ZipFile} is safe to use from several threads.
 * The file is closed by {@link #close()}, or by the JDK once this provider
 * (and therefore the books using it) is no longer reachable. A later access
 * after {@link #close()} opens the file again.</p>
 *
 * @author jake, Snowy
 */
public class EpubResourceProvider implements LazyResourceProvider, Closeable {

  private final String epubFilename;
  /** Guarded by {@code this}. */
  private ZipFile zipFile;

  /**
   * @param epubFilename the file name for the epub we're created from.
   */
  public EpubResourceProvider(String epubFilename) {
    this.epubFilename = epubFilename;
  }

  private synchronized ZipFile zipFile() throws IOException {
    if (zipFile == null) {
      zipFile = new ZipFile(epubFilename);
    }
    return zipFile;
  }

  // The ZipFile is shared by all lazy resources and owned by this provider;
  // it's closed in close(), not here.
  @SuppressWarnings("resource")
  @Override
  public InputStream getResourceStream(String href) throws IOException {
    ZipFile file = zipFile();
    ZipEntry zipEntry = file.getEntry(href);
    if (zipEntry == null) {
      throw new IllegalStateException(
          "Cannot find entry " + href + " in epub file " + epubFilename);
    }
    return file.getInputStream(zipEntry);
  }

  /** Whether this provider reads from the given file. */
  boolean readsFrom(File file) {
    try {
      return Files.isSameFile(Paths.get(epubFilename), file.toPath());
    } catch (IOException e) {
      return false; // one of them doesn't exist
    }
  }

  /**
   * Closes the underlying zip file. Streams obtained earlier can no longer be
   * read afterwards.
   */
  @Override
  public void close() throws IOException {
    ZipFile file;
    synchronized (this) {
      file = zipFile;
      zipFile = null;
    }
    if (file != null) {
      file.close();
    }
  }
}

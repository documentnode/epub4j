package io.documentnode.epub4j.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.StringWriter;
import java.io.Writer;
import java.util.Arrays;

/**
 * Most of the functions herein are re-implementations of the ones in
 * apache io IOUtils.
 *
 * The reason for re-implementing this is that the functions are fairly simple
 * and using my own implementation saves the inclusion of a 200Kb jar file.
 */
public class IOUtil {

  public static final int IO_COPY_BUFFER_SIZE = 1024 * 4;

  /**
   * Gets the contents of the Reader as a byte[], with the given character encoding.
   *
   * @param in
   * @param encoding
   * @return the contents of the Reader as a byte[], with the given character encoding.
   * @throws IOException
   */
  public static byte[] toByteArray(Reader in, String encoding)
      throws IOException {
    StringWriter out = new StringWriter();
    copy(in, out);
    out.flush();
    return out.toString().getBytes(encoding);
  }

  /**
   * Returns the contents of the InputStream as a byte[]
   *
   * @param in
   * @return the contents of the InputStream as a byte[]
   * @throws IOException
   */
  public static byte[] toByteArray(InputStream in) throws IOException {
    ByteArrayOutputStream result = new ByteArrayOutputStream();
    copy(in, result);
    result.flush();
    return result.toByteArray();
  }

  /**
   * Reads data from the InputStream, using the specified buffer size.
   *
   * @param in the stream to read data from
   * @param size the expected number of bytes, only a hint
   * @return the contents of the stream
   * @throws IOException if reading fails
   * @deprecated use {@link #toByteArray(InputStream, long)}, which this
   *     calls; it no longer returns null when memory runs out
   */
  @Deprecated
  public static byte[] toByteArray(InputStream in, int size)
      throws IOException {
    return toByteArray(in, (long) size);
  }

  /**
   * The largest buffer {@link #toByteArray(InputStream, long)} allocates up
   * front from a size hint. Larger entries are read into a growing buffer,
   * so a wrong size can't make it allocate more than this before any data
   * has been read.
   */
  static final int MAX_PREALLOCATION = 16 * 1024 * 1024;

  /**
   * Reads the whole stream. The expected size, e.g. from a zip entry's
   * header, is only a hint: when it's plausible the data is read straight
   * into an array of that size, but what's returned is always what the
   * stream holds, whether the hint was too small or too large. A hint above
   * {@link #MAX_PREALLOCATION}, from a corrupt or hostile file, doesn't make
   * it allocate more than that up front.
   *
   * @param in the stream to read data from
   * @param sizeHint the expected number of bytes; zero or negative if
   *     unknown
   * @return the contents of the stream
   * @throws IOException if reading fails
   */
  public static byte[] toByteArray(InputStream in, long sizeHint)
      throws IOException {
    if (sizeHint <= 0 || sizeHint > MAX_PREALLOCATION) {
      return in.readAllBytes();
    }
    byte[] buffer = new byte[(int) sizeHint];
    int read = in.readNBytes(buffer, 0, buffer.length);
    if (read < buffer.length) {
      return Arrays.copyOf(buffer, read); // the hint was too large
    }
    int next = in.read();
    if (next < 0) {
      return buffer; // the hint was right
    }
    // the hint was too small: read the rest
    ByteArrayOutputStream result =
        new ByteArrayOutputStream(buffer.length + IO_COPY_BUFFER_SIZE);
    result.write(buffer);
    result.write(next);
    in.transferTo(result);
    return result.toByteArray();
  }

  /**
   * if totalNrRead &lt; 0 then totalNrRead is returned, if
   * (nrRead + totalNrRead) &lt; Integer.MAX_VALUE then nrRead + totalNrRead
   * is returned, -1 otherwise.
   *
   * @param nrRead
   * @param totalNrNread
   * @return if totalNrRead &lt; 0 then totalNrRead is returned, if
   *    (nrRead + totalNrRead) &lt; Integer.MAX_VALUE then nrRead + totalNrRead
   *    is returned, -1 otherwise.
   */
  protected static int calcNewNrReadSize(int nrRead, int totalNrNread) {
    if (totalNrNread < 0) {
      return totalNrNread;
    }
    if (totalNrNread > (Integer.MAX_VALUE - nrRead)) {
      return -1;
    } else {
      return (totalNrNread + nrRead);
    }
  }

  /**
   * Copies the contents of the InputStream to the OutputStream.
   *
   * @param in
   * @param out
   * @return the nr of bytes read, or -1 if the amount &gt; Integer.MAX_VALUE
   * @throws IOException
   */
  public static int copy(InputStream in, OutputStream out)
      throws IOException {
    byte[] buffer = new byte[IO_COPY_BUFFER_SIZE];
    int readSize = -1;
    int result = 0;
    while ((readSize = in.read(buffer)) >= 0) {
      out.write(buffer, 0, readSize);
      result = calcNewNrReadSize(readSize, result);
    }
    out.flush();
    return result;
  }

  /**
   * Copies the contents of the Reader to the Writer.
   *
   * @param in
   * @param out
   * @return the nr of characters read, or -1 if the amount &gt; Integer.MAX_VALUE
   * @throws IOException
   */
  public static int copy(Reader in, Writer out) throws IOException {
    char[] buffer = new char[IO_COPY_BUFFER_SIZE];
    int readSize = -1;
    int result = 0;
    while ((readSize = in.read(buffer)) >= 0) {
      out.write(buffer, 0, readSize);
      result = calcNewNrReadSize(readSize, result);
    }
    out.flush();
    return result;
  }
}

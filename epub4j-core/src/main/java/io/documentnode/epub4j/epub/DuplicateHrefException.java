package io.documentnode.epub4j.epub;

import java.io.IOException;
import java.io.Serial;

/**
 * Thrown when a book can't be written because two different resources have
 * the same href.
 */
public class DuplicateHrefException extends IOException {

  @Serial
  private static final long serialVersionUID = 1L;

  private final String href;

  public DuplicateHrefException(String href) {
    super("Two resources have the href " + href);
    this.href = href;
  }

  public String getHref() {
    return href;
  }
}

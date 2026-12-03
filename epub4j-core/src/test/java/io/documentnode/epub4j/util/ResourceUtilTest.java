package io.documentnode.epub4j.util;

import io.documentnode.epub4j.domain.Resource;
import java.nio.charset.StandardCharsets;
import org.junit.Assert;
import org.junit.Test;
import org.w3c.dom.Document;

public class ResourceUtilTest {

  private static Resource xhtmlWithDoctype(String systemId) {
    String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
        + "<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.0 Strict//EN\" \""
        + systemId + "\">\n"
        + "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>"
        + "<p>caf&eacute;</p></body></html>";
    return new Resource(xml.getBytes(StandardCharsets.UTF_8), "page.html");
  }

  /** The bundled DTD, with the entities it includes, is used. */
  @Test
  public void testGetAsDocument_resolvesBundledDtd() throws Exception {
    Document document = ResourceUtil.getAsDocument(xhtmlWithDoctype(
        "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd"));

    Assert.assertEquals("café",
        document.getElementsByTagName("p").item(0).getTextContent());
  }

  /** Paths with ".", ".." or "//" in them find the same bundled DTD. */
  @Test
  public void testGetAsDocument_resolvesDtdPathVariants() throws Exception {
    String[] systemIds = {
        "http://www.w3.org/TR/xhtml1/DTD/../DTD/xhtml1-strict.dtd",
        "http://www.w3.org/TR/xhtml1/DTD/./xhtml1-strict.dtd",
        "http://www.w3.org/TR/xhtml1//DTD/xhtml1-strict.dtd",
    };
    for (String systemId : systemIds) {
      Document document =
          ResourceUtil.getAsDocument(xhtmlWithDoctype(systemId));
      Assert.assertEquals(systemId, "café",
          document.getElementsByTagName("p").item(0).getTextContent());
    }
  }

  /** A DOCTYPE can't make epub4j load other files from its classpath. */
  @Test
  public void testGetAsDocument_refusesPathOutsideDtdFolder() {
    String systemId =
        "http://x/../../io/documentnode/epub4j/util/ResourceUtil.class";
    try {
      ResourceUtil.getAsDocument(xhtmlWithDoctype(systemId));
      Assert.fail("loaded " + systemId);
    } catch (Exception e) {
      Assert.assertTrue(e.toString(), e.getMessage().contains("not cached"));
    }
  }

  /**
   * A DOCTYPE pointing at a local file is refused, also the second time on
   * the same thread, when the thread's builder is reused.
   */
  @Test
  public void testGetAsDocument_refusesFileDtdOnEveryParse() {
    for (int i = 0; i < 2; i++) {
      try {
        ResourceUtil.getAsDocument(xhtmlWithDoctype("file:///etc/hostname"));
        Assert.fail("loaded a file:// DTD, parse " + (i + 1));
      } catch (Exception e) {
        Assert.assertTrue(e.toString(), e.getMessage().contains("not cached"));
      }
    }
  }
}

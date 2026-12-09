package io.documentnode.epub4j.domain;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Representation of a Book.
 *
 * All resources of a Book (html, css, xml, fonts, images) are represented
 * as Resources. See getResources() for access to these.<br/>
 * A Book as 3 indexes into these Resources, as per the epub specification.<br/>
 * <dl>
 * <dt>Spine</dt>
 * <dd>these are the Resources to be shown when a user reads the book from
 * start to finish.</dd>
 * <dt>Table of Contents<dt>
 * <dd>The table of contents. Table of Contents references may be in a
 * different order and contain different Resources than the spine, and often do.
 * <dt>Guide</dt>
 * <dd>The Guide has references to a set of special Resources like the
 * cover page, the Glossary, the copyright page, etc.
 * </dl>
 * <p/>
 * The complication is that these 3 indexes may and usually do point to
 * different pages.
 * A chapter may be split up in 2 pieces to fit it in to memory. Then the
 * spine will contain both pieces, but the Table of Contents only the first.
 *
 * The Content page may be in the Table of Contents, the Guide, but not
 * in the Spine.
 * Etc.
 * <p/>
 *
 * Please see the illustration at: doc/schema.svg
 *
 * @author paul
 * @author jake
 */
public class Book implements Serializable, Closeable {

  private static final long serialVersionUID = 2068355170895770100L;

  private Resources resources = new Resources();
  private Metadata metadata = new Metadata();
  private Spine spine = new Spine();
  private TableOfContents tableOfContents = new TableOfContents();
  private Guide guide = new Guide();
  private Resource opfResource;
  private Resource ncxResource;
  private Resource coverImage;

  public TOCReference addSection(
      TOCReference parentSection, String sectionTitle, Resource resource) {
    return addSection(parentSection, sectionTitle, resource, null);
  }

  /**
   * Adds the resource to the table of contents of the book as a child
   * section of the given parentSection
   *
   * @param parentSection
   * @param sectionTitle
   * @param resource
   * @param fragmentId
   * @return The table of contents
   */
  public TOCReference addSection(
      TOCReference parentSection, String sectionTitle, Resource resource,
      String fragmentId) {
    getResources().add(resource);
    if (spine.findFirstResourceById(resource.getId()) < 0) {
      spine.addSpineReference(new SpineReference(resource));
    }
    return parentSection.addChildSection(
        new TOCReference(sectionTitle, resource, fragmentId));
  }

  public TOCReference addSection(String title, Resource resource) {
    return addSection(title, resource, null);
  }

  /**
   * Adds a resource to the book's set of resources, table of contents and
   * if there is no resource with the id in the spine also adds it to the spine.
   *
   * @param title
   * @param resource
   * @param fragmentId
   * @return The table of contents
   */
  public TOCReference addSection(
      String title, Resource resource, String fragmentId) {
    getResources().add(resource);
    TOCReference tocReference = tableOfContents
        .addTOCReference(new TOCReference(title, resource, fragmentId));
    if (spine.findFirstResourceById(resource.getId()) < 0) {
      spine.addSpineReference(new SpineReference(resource));
    }
    return tocReference;
  }

  public void generateSpineFromTableOfContents() {
    Spine spine = new Spine(tableOfContents);

    // in case the tocResource was already found and assigned
    spine.setTocResource(this.spine.getTocResource());

    this.spine = spine;
  }

  /**
   * The Book's metadata (titles, authors, etc)
   *
   * @return The Book's metadata (titles, authors, etc)
   */
  public Metadata getMetadata() {
    return metadata;
  }

  public void setMetadata(Metadata metadata) {
    this.metadata = metadata;
  }


  public void setResources(Resources resources) {
    this.resources = resources;
  }


  public Resource addResource(Resource resource) {
    return resources.add(resource);
  }

  /**
   * The collection of all images, chapters, sections, xhtml files,
   * stylesheets, etc that make up the book.
   *
   * @return The collection of all images, chapters, sections, xhtml files,
   *    stylesheets, etc that make up the book.
   */
  public Resources getResources() {
    return resources;
  }


  /**
   * The sections of the book that should be shown if a user reads the book
   * from start to finish.
   *
   * @return The Spine
   */
  public Spine getSpine() {
    return spine;
  }


  public void setSpine(Spine spine) {
    this.spine = spine;
  }


  /**
   * The Table of Contents of the book.
   *
   * @return The Table of Contents of the book.
   */
  public TableOfContents getTableOfContents() {
    return tableOfContents;
  }


  public void setTableOfContents(TableOfContents tableOfContents) {
    this.tableOfContents = tableOfContents;
  }

  /**
   * The book's cover page as a Resource.
   * An XHTML document containing a link to the cover image.
   *
   * @return The book's cover page as a Resource
   */
  public Resource getCoverPage() {
    Resource coverPage = guide.getCoverPage();
    if (coverPage == null) {
      coverPage = spine.getResource(0);
    }
    return coverPage;
  }


  public void setCoverPage(Resource coverPage) {
    if (coverPage == null) {
      return;
    }
    if (!resources.containsByHref(coverPage.getHref())) {
      resources.add(coverPage);
    }
    guide.setCoverPage(coverPage);
  }

  /**
   * Gets the first non-blank title from the book's metadata.
   *
   * @return the first non-blank title from the book's metadata.
   */
  public String getTitle() {
    return getMetadata().getFirstTitle();
  }


  /**
   * The book's cover image.
   *
   * @return The book's cover image.
   */
  public Resource getCoverImage() {
    return coverImage;
  }

  public void setCoverImage(Resource coverImage) {
    if (coverImage == null) {
      return;
    }
    if (!resources.containsByHref(coverImage.getHref())) {
      resources.add(coverImage);
    }
    this.coverImage = coverImage;
  }

  /**
   * The guide; contains references to special sections of the book like
   * colophon, glossary, etc.
   *
   * @return The guide; contains references to special sections of the book
   * like colophon, glossary, etc.
   */
  public Guide getGuide() {
    return guide;
  }

  /**
   * All Resources of the Book that can be reached via the Spine, the
   * TableOfContents or the Guide.
   * <p/>
   * Consists of a list of "reachable" resources:
   * <ul>
   * <li>The coverpage</li>
   * <li>The resources of the Spine that are not already in the result</li>
   * <li>The resources of the Table of Contents that are not already in the
   * result</li>
   * <li>The resources of the Guide that are not already in the result</li>
   * </ul>
   * To get all html files that make up the epub file use
   * {@link #getResources()}
   * @return All Resources of the Book that can be reached via the Spine,
   * the TableOfContents or the Guide.
   */
  public List<Resource> getContents() {
    Map<String, Resource> result = new LinkedHashMap<String, Resource>();
    addToContentsResult(getCoverPage(), result);

    for (SpineReference spineReference : getSpine().getSpineReferences()) {
      addToContentsResult(spineReference.getResource(), result);
    }

    for (Resource resource : getTableOfContents().getAllUniqueResources()) {
      addToContentsResult(resource, result);
    }

    for (GuideReference guideReference : getGuide().getReferences()) {
      addToContentsResult(guideReference.getResource(), result);
    }

    return new ArrayList<Resource>(result.values());
  }

  private static void addToContentsResult(Resource resource,
      Map<String, Resource> allReachableResources) {
    if (resource != null && (!allReachableResources
        .containsKey(resource.getHref()))) {
      allReachableResources.put(resource.getHref(), resource);
    }
  }

  public Resource getOpfResource() {
    return opfResource;
  }

  public void setOpfResource(Resource opfResource) {
    this.opfResource = opfResource;
  }

  public void setNcxResource(Resource ncxResource) {
    this.ncxResource = ncxResource;
  }

  public Resource getNcxResource() {
    return ncxResource;
  }

  /**
   * Closes the epub files held open for this book's lazily loaded resources
   * (see {@code EpubReader#readEpubLazy}). Books that were read fully into
   * memory hold no files, so this does nothing for them.
   *
   * <p>The book stays usable: a lazy resource read after closing opens the
   * file again. Without calling this, the file is closed when the book is
   * garbage collected, which can take a long time in a busy application.</p>
   *
   * <p>Only epub4j's own {@link EpubResourceProvider}s are closed. They open
   * their file again when used, so closing one shared with another book
   * doesn't break that book. Other {@link LazyResourceProvider}s are left
   * to whoever created them.</p>
   *
   * @throws IOException if closing one of the files fails
   */
  @Override
  public void close() throws IOException {
    closeAll(providersOf(lazyResources()));
  }

  /**
   * Releases the epub file this book reads lazy resources from, e.g. so it
   * can be replaced. The next lazy read opens it again. Does nothing for
   * other files.
   *
   * @param file the epub file
   * @throws IOException if closing the file fails
   */
  public void releaseFile(File file) throws IOException {
    closeAll(providersOf(lazyResourcesFrom(file)));
  }

  /**
   * Changes where the book's lazy resources look for their data inside the
   * epub file, for when the file was replaced by one that keeps the
   * resources in another folder. Afterwards each lazy resource read from the
   * file reads the entry {@code folder + href}.
   * <p>
   * For example, a book read lazily from a file with its chapters in
   * {@code EPUB/} and written back to that file in {@code OEBPS/} must read
   * {@code OEBPS/chapter1.html} instead of {@code EPUB/chapter1.html}.
   * <p>
   * Resources already in memory, and lazy resources from other files, are
   * not changed.
   *
   * @param file the epub file the lazy resources read from
   * @param folder the folder in the epub that now holds the resources,
   *     e.g. "OEBPS/"
   */
  public void relocateLazyResources(File file, String folder) {
    for (LazyResource resource : lazyResourcesFrom(file)) {
      if (resource != opfResource) {
        resource.originalHref = folder + resource.getHref();
      }
    }
  }

  /** The book's lazy resources, each once. */
  private List<LazyResource> lazyResources() {
    List<Resource> all = new ArrayList<>(resources.getAll());
    all.add(opfResource);
    all.add(ncxResource);
    all.add(coverImage);
    Set<LazyResource> result =
        Collections.newSetFromMap(new IdentityHashMap<>());
    for (Resource resource : all) {
      if (resource instanceof LazyResource) {
        result.add((LazyResource) resource);
      }
    }
    return new ArrayList<>(result);
  }

  /** The book's lazy resources that read their data from the file. */
  private List<LazyResource> lazyResourcesFrom(File file) {
    List<LazyResource> result = new ArrayList<>();
    for (LazyResource resource : lazyResources()) {
      LazyResourceProvider provider = resource.getResourceProvider();
      if (provider instanceof EpubResourceProvider
          && ((EpubResourceProvider) provider).readsFrom(file)) {
        result.add(resource);
      }
    }
    return result;
  }

  /** The providers the lazy resources load from, each once. */
  private static Set<LazyResourceProvider> providersOf(
      List<LazyResource> lazyResources) {
    Set<LazyResourceProvider> providers =
        Collections.newSetFromMap(new IdentityHashMap<>());
    for (LazyResource resource : lazyResources) {
      if (resource.getResourceProvider() != null) {
        providers.add(resource.getResourceProvider());
      }
    }
    return providers;
  }

  /**
   * Closes the {@link EpubResourceProvider}s among the providers. Tries all
   * of them, then throws the first failure with the others suppressed.
   */
  private static void closeAll(Set<LazyResourceProvider> providers)
      throws IOException {
    IOException failure = null;
    for (LazyResourceProvider provider : providers) {
      if (provider instanceof EpubResourceProvider) {
        try {
          ((EpubResourceProvider) provider).close();
        } catch (IOException e) {
          if (failure == null) {
            failure = e;
          } else {
            failure.addSuppressed(e);
          }
        }
      }
    }
    if (failure != null) {
      throw failure;
    }
  }
}

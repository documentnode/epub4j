package io.documentnode.epub4j.domain;

import io.documentnode.epub4j.Constants;
import io.documentnode.epub4j.util.StringUtil;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * All the resources that make up the book.
 * XHTML files, images and epub xml documents must be here.
 *
 * @author paul
 *
 */
public class Resources implements Serializable {

  private static final long serialVersionUID = 2450876953383871451L;
  private static final String IMAGE_PREFIX = "image_";
  private static final String ITEM_PREFIX = "item_";
  private int lastId = 1;

  private Map<String, Resource> resources = new HashMap<>();

  /**
   * Index of resources by id, so id lookups don't scan every resource.
   *
   * <p>Every change to {@link #resources} goes through this class (the
   * getters hand out views that pass changes back to it), so the index is
   * updated along with it. Each resource in the collection also tells it when its id
   * changes ({@link #idChanged(Resource, String)}). What still isn't seen is
   * {@code Resource.setHref(...)} on a resource that was already added, so
   * every hit is checked against the href map too, and a stale one triggers
   * a rebuild.</p>
   */
  private transient Map<String, Resource> idIndex;
  /** Set once two resources shared an id; removals then rebuild the index. */
  private transient boolean duplicateIds;
  /**
   * Resources that are in {@link #resources} under more than one href, with
   * the number of hrefs beyond the first. A resource stays indexed until its
   * last href is removed.
   */
  private transient Map<Resource, Integer> extraHrefs;

  /**
   * Adds a resource to the resources.
   *
   * Fixes the resources id and href if necessary.
   *
   * @param resource
   * @return the newly added resource
   */
  public Resource add(Resource resource) {
    fixResourceHref(resource);
    fixResourceId(resource);
    putResource(resource);
    return resource;
  }

  private void putResource(Resource resource) {
    putResource(resource.getHref(), resource);
  }

  /** Puts the resource at the href, and indexes it. */
  void putResource(String href, Resource resource) {
    boolean alreadyIn = resource.isIdIndexedBy(this);
    Resource previous = this.resources.put(href, resource);
    if (previous == resource) {
      return;
    }
    if (previous != null) {
      forget(previous);
    }
    if (alreadyIn) {
      // the same resource under another href
      countExtraHref(resource);
    } else {
      resource.addIdIndex(this);
    }
    indexResource(resource, previous);
  }

  /** Counts one more href for a resource that is already in the collection. */
  private void countExtraHref(Resource resource) {
    if (extraHrefs == null) {
      extraHrefs = new IdentityHashMap<>();
    }
    extraHrefs.merge(resource, 1, Integer::sum);
  }

  /**
   * Called when one href of the resource was taken out of
   * {@link #resources}. Stops indexing the resource if that was its last
   * href.
   */
  void forget(Resource removed) {
    Integer extra = extraHrefs == null ? null : extraHrefs.get(removed);
    if (extra != null) {
      if (extra == 1) {
        extraHrefs.remove(removed);
      } else {
        extraHrefs.put(removed, extra - 1);
      }
      return;
    }
    removed.removeIdIndex(this);
    removeFromIdIndex(removed);
  }

  /** Removes all resources. */
  void clear() {
    stopIndexingAll();
    resources.clear();
    idIndex = null;
    extraHrefs = null;
  }

  /**
   * Updates the id index for a resource of this collection whose id was
   * changed from {@code previousId}; called by {@link Resource#setId}.
   */
  void idChanged(Resource resource, String previousId) {
    if (idIndex == null) {
      return; // built from the current ids when first needed
    }
    if (duplicateIds) {
      rebuildIdIndex();
      return;
    }
    if (previousId != null && idIndex.get(previousId) == resource) {
      idIndex.remove(previousId);
    }
    String id = resource.getId();
    if (StringUtil.isNotBlank(id)) {
      Resource other = idIndex.putIfAbsent(id, resource);
      if (other != null && other != resource) {
        duplicateIds = true;
      }
    }
  }

  /**
   * Adds the resource to the id index. If another resource (other than the
   * one it replaced) already had that id, remembers that ids are duplicated.
   */
  private void indexResource(Resource resource, Resource replaced) {
    if (StringUtil.isBlank(resource.getId())) {
      return;
    }
    Resource other = idIndex().put(resource.getId(), resource);
    if (other != null && other != resource && other != replaced) {
      duplicateIds = true;
    }
  }

  /**
   * Takes a resource that is no longer in the href map out of the id index.
   */
  private void removeFromIdIndex(Resource resource) {
    if (duplicateIds) {
      // another resource may share its id, and the index may not point at
      // that one: only a full rebuild finds it again
      rebuildIdIndex();
      return;
    }
    String id = resource.getId();
    Map<String, Resource> index = idIndex();
    if (id != null && index.get(id) == resource) {
      index.remove(id);
    }
  }

  /**
   * Returns the id index, building it on first use (it isn't serialized).
   */
  private Map<String, Resource> idIndex() {
    if (idIndex == null) {
      rebuildIdIndex();
    }
    return idIndex;
  }

  private void rebuildIdIndex() {
    duplicateIds = false;
    Map<String, Resource> index = new HashMap<>();
    for (Resource resource : resources.values()) {
      String id = resource.getId();
      if (StringUtil.isNotBlank(id)) {
        // keep the first one, like the old linear scan did
        // one resource under several hrefs isn't a duplicate
        Resource first = index.putIfAbsent(id, resource);
        if (first != null && first != resource) {
          duplicateIds = true;
        }
      }
    }
    idIndex = index;
  }

  /**
   * Looks up a resource by id in the index and checks that the hit is still
   * valid (still in this collection, still has that id).
   */
  private Resource lookupId(String id) {
    Resource resource = idIndex().get(id);
    if (resource == null || isStillIndexedAs(resource, id)) {
      return resource;
    }
    // stale entry: someone changed the href after adding it
    rebuildIdIndex();
    return idIndex.get(id);
  }

  /** Whether the resource still has this id and is still in this collection. */
  private boolean isStillIndexedAs(Resource resource, String id) {
    return id.equals(resource.getId())
        && resources.get(resource.getHref()) == resource;
  }

  /**
   * Checks the id of the given resource and changes to a unique identifier if it isn't one already.
   *
   * @param resource
   */
  public void fixResourceId(Resource resource) {
    String resourceId = resource.getId();

    // first try and create a unique id based on the resource's href
    if (StringUtil.isBlank(resource.getId())) {
      resourceId = StringUtil.substringBeforeLast(resource.getHref(), '.');
      resourceId = StringUtil.substringAfterLast(resourceId, '/');
    }

    resourceId = makeValidId(resourceId, resource);

    // check if the id is unique. if not: create one from scratch
    if (StringUtil.isBlank(resourceId) || containsId(resourceId)) {
      resourceId = createUniqueResourceId(resource);
    }
    resource.setId(resourceId);
  }

  /**
   * Check if the id is a valid identifier. if not: prepend with valid identifier
   *
   * @param resource
   * @return a valid id
   */
  private String makeValidId(String resourceId, Resource resource) {
    if (StringUtil.isNotBlank(resourceId) && !Character
        .isJavaIdentifierStart(resourceId.charAt(0))) {
      resourceId = getResourceItemPrefix(resource) + resourceId;
    }
    return resourceId;
  }

  private String getResourceItemPrefix(Resource resource) {
    String result;
    if (MediaTypes.isBitmapImage(resource.getMediaType())) {
      result = IMAGE_PREFIX;
    } else {
      result = ITEM_PREFIX;
    }
    return result;
  }

  /**
   * Creates a new resource id that is guaranteed to be unique for this set of Resources
   *
   * @param resource
   * @return a new resource id that is guaranteed to be unique for this set of Resources
   */
  private String createUniqueResourceId(Resource resource) {
    int counter = lastId;
    if (counter == Integer.MAX_VALUE) {
      if (resources.size() == Integer.MAX_VALUE) {
        throw new IllegalArgumentException(
            "Resources contains " + Integer.MAX_VALUE
                + " elements: no new elements can be added");
      } else {
        counter = 1;
      }
    }
    String prefix = getResourceItemPrefix(resource);
    String result = prefix + counter;
    while (containsId(result)) {
      result = prefix + (++counter);
    }
    lastId = counter;
    return result;
  }

  /**
   * Whether the map of resources already contains a resource with the given id.
   *
   * @param id
   * @return Whether the map of resources already contains a resource with the given id.
   */
  public boolean containsId(String id) {
    if (StringUtil.isBlank(id)) {
      return false;
    }
    return lookupId(id) != null;
  }

  /**
   * Gets the resource with the given id.
   *
   * @param id
   * @return null if not found
   */
  public Resource getById(String id) {
    if (StringUtil.isBlank(id)) {
      return null;
    }
    return lookupId(id);
  }

  /**
   * Remove the resource with the given href.
   *
   * @param href
   * @return the removed resource, null if not found
   */
  public Resource remove(String href) {
    Resource removed = resources.remove(href);
    if (removed != null) {
      forget(removed);
    }
    return removed;
  }

  private void fixResourceHref(Resource resource) {
    if (StringUtil.isNotBlank(resource.getHref())
        && !resources.containsKey(resource.getHref())) {
      return;
    }
    if (StringUtil.isBlank(resource.getHref())) {
      if (resource.getMediaType() == null) {
        throw new IllegalArgumentException(
            "Resource must have either a MediaType or a href");
      }
      int i = 1;
      String href = createHref(resource.getMediaType(), i);
      while (resources.containsKey(href)) {
        href = createHref(resource.getMediaType(), (++i));
      }
      resource.setHref(href);
    }
  }

  private String createHref(MediaType mediaType, int counter) {
    if (MediaTypes.isBitmapImage(mediaType)) {
      return "image_" + counter + mediaType.getDefaultExtension();
    } else {
      return "item_" + counter + mediaType.getDefaultExtension();
    }
  }


  public boolean isEmpty() {
    return resources.isEmpty();
  }

  /**
   * The number of resources
   * @return The number of resources
   */
  public int size() {
    return resources.size();
  }

  /**
   * The resources that make up this book.
   * Resources can be xhtml pages, images, xml documents, etc.
   *
   * @return The resources, by href. Changes to the map change this
   * collection.
   */
  public Map<String, Resource> getResourceMap() {
    return new ResourceMap(this);
  }

  /**
   * The resources by href, for {@link ResourceMap} to read. Changes must go
   * through this class.
   */
  Map<String, Resource> byHref() {
    return resources;
  }

  /**
   * @return All resources. Removing from them removes from this collection.
   */
  public Collection<Resource> getAll() {
    return getResourceMap().values();
  }


  /**
   * Whether there exists a resource with the given href
   * @param href
   * @return Whether there exists a resource with the given href
   */
  public boolean containsByHref(String href) {
    if (StringUtil.isBlank(href)) {
      return false;
    }
    return resources.containsKey(
        StringUtil.substringBefore(href, Constants.FRAGMENT_SEPARATOR_CHAR));
  }

  /**
   * Sets the collection of Resources to the given collection of resources
   *
   * @param resources
   */
  public void set(Collection<Resource> resources) {
    clear();
    addAll(resources);
  }

  /**
   * Adds all resources from the given Collection of resources to the existing collection.
   *
   * @param resources
   */
  public void addAll(Collection<Resource> resources) {
    for (Resource resource : resources) {
      fixResourceHref(resource);
      putResource(resource);
    }
  }

  /**
   * Sets the collection of Resources to the given collection of resources
   *
   * @param resources A map with as keys the resources href and as values the Resources
   */
  public void set(Map<String, Resource> resources) {
    stopIndexingAll();
    this.resources = new HashMap<>(resources);
    this.idIndex = null;
    startIndexingAll();
  }

  private void stopIndexingAll() {
    for (Resource resource : this.resources.values()) {
      resource.removeIdIndex(this);
    }
  }

  /** Indexes every resource, counting those under more than one href. */
  private void startIndexingAll() {
    extraHrefs = null;
    for (Resource resource : this.resources.values()) {
      if (resource.isIdIndexedBy(this)) {
        countExtraHref(resource);
      } else {
        resource.addIdIndex(this);
      }
    }
  }

  /** Has the resources tell this collection about id changes again. */
  private void readObject(ObjectInputStream in)
      throws IOException, ClassNotFoundException {
    in.defaultReadObject();
    startIndexingAll();
  }


  /**
   * First tries to find a resource with as id the given idOrHref, if that
   * fails it tries to find one with the idOrHref as href.
   *
   * @param idOrHref
   * @return the found Resource
   */
  public Resource getByIdOrHref(String idOrHref) {
    Resource resource = getById(idOrHref);
    if (resource == null) {
      resource = getByHref(idOrHref);
    }
    return resource;
  }


  /**
   * Gets the resource with the given href.
   * If the given href contains a fragmentId then that fragment id will be ignored.
   *
   * @param href
   * @return null if not found.
   */
  public Resource getByHref(String href) {
    if (StringUtil.isBlank(href)) {
      return null;
    }
    href = StringUtil.substringBefore(href, Constants.FRAGMENT_SEPARATOR_CHAR);
    Resource result = resources.get(href);
    return result;
  }

  /**
   * Gets the first resource (random order) with the give mediatype.
   *
   * Useful for looking up the table of contents as it's supposed to be the only resource with NCX mediatype.
   *
   * @param mediaType
   * @return the first resource (random order) with the give mediatype.
   */
  public Resource findFirstResourceByMediaType(MediaType mediaType) {
    return findFirstResourceByMediaType(resources.values(), mediaType);
  }

  /**
   * Gets the first resource (random order) with the give mediatype.
   *
   * Useful for looking up the table of contents as it's supposed to be the only resource with NCX mediatype.
   *
   * @param mediaType
   * @return the first resource (random order) with the give mediatype.
   */
  public static Resource findFirstResourceByMediaType(
      Collection<Resource> resources, MediaType mediaType) {
    for (Resource resource : resources) {
      if (resource.getMediaType() == mediaType) {
        return resource;
      }
    }
    return null;
  }

  /**
   * All resources that have the given MediaType.
   *
   * @param mediaType
   * @return All resources that have the given MediaType.
   */
  public List<Resource> getResourcesByMediaType(MediaType mediaType) {
    List<Resource> result = new ArrayList<Resource>();
    if (mediaType == null) {
      return result;
    }
    for (Resource resource : getAll()) {
      if (resource.getMediaType() == mediaType) {
        result.add(resource);
      }
    }
    return result;
  }

  /**
   * All Resources that match any of the given list of MediaTypes
   *
   * @param mediaTypes
   * @return All Resources that match any of the given list of MediaTypes
   */
  public List<Resource> getResourcesByMediaTypes(MediaType[] mediaTypes) {
    List<Resource> result = new ArrayList<Resource>();
    if (mediaTypes == null) {
      return result;
    }

    // this is the fastest way of doing this according to
    // http://stackoverflow.com/questions/1128723/in-java-how-can-i-test-if-an-array-contains-a-certain-value
    List<MediaType> mediaTypesList = Arrays.asList(mediaTypes);
    for (Resource resource : getAll()) {
      if (mediaTypesList.contains(resource.getMediaType())) {
        result.add(resource);
      }
    }
    return result;
  }


  /**
   * All resource hrefs
   *
   * @return All resource hrefs. Removing from them removes from this
   * collection.
   */
  public Collection<String> getAllHrefs() {
    return getResourceMap().keySet();
  }
}

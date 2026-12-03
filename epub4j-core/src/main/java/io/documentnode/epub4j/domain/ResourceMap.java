package io.documentnode.epub4j.domain;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Objects;
import java.util.Set;

/**
 * A live view of the resources of a {@link Resources}, by href. It can be
 * changed like a map, through it or through its entries, keys and values;
 * each change goes through the {@link Resources}, so its id index stays up to
 * date.
 */
class ResourceMap extends AbstractMap<String, Resource> {

  private final Resources resources;

  ResourceMap(Resources resources) {
    this.resources = resources;
  }

  @Override
  public int size() {
    return resources.byHref().size();
  }

  @Override
  public boolean containsKey(Object href) {
    return resources.byHref().containsKey(href);
  }

  @Override
  public Resource get(Object href) {
    return resources.byHref().get(href);
  }

  @Override
  public Resource put(String href, Resource resource) {
    Objects.requireNonNull(resource, "resource");
    Resource previous = resources.byHref().get(href);
    resources.putResource(href, resource);
    return previous;
  }

  @Override
  public Resource remove(Object href) {
    return href instanceof String ? resources.remove((String) href) : null;
  }

  @Override
  public void clear() {
    resources.clear();
  }

  @Override
  public Set<Entry<String, Resource>> entrySet() {
    return new EntrySet();
  }

  private class EntrySet extends AbstractSet<Entry<String, Resource>> {

    @Override
    public int size() {
      return resources.byHref().size();
    }

    @Override
    public void clear() {
      resources.clear();
    }

    @Override
    public Iterator<Entry<String, Resource>> iterator() {
      Iterator<Entry<String, Resource>> entries =
          resources.byHref().entrySet().iterator();
      return new Iterator<>() {
          private Entry<String, Resource> last;

          @Override
          public boolean hasNext() {
              return entries.hasNext();
          }

          @Override
          public Entry<String, Resource> next() {
              last = entries.next();
              return new ResourceEntry(resources, last);
          }

          @Override
          public void remove() {
              if (last == null) {
                  throw new IllegalStateException();
              }
              entries.remove();
              resources.forget(last.getValue());
              last = null;
          }
      };
    }
  }
}

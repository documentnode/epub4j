package io.documentnode.epub4j.domain;

import java.util.Map;
import java.util.Objects;

/**
 * An entry of a {@link ResourceMap}. Setting its value goes through the
 * {@link Resources}, so its id index stays up to date.
 */
class ResourceEntry implements Map.Entry<String, Resource> {

  private final Resources resources;
  private final Map.Entry<String, Resource> entry;

  ResourceEntry(Resources resources, Map.Entry<String, Resource> entry) {
    this.resources = resources;
    this.entry = entry;
  }

  @Override
  public String getKey() {
    return entry.getKey();
  }

  @Override
  public Resource getValue() {
    return entry.getValue();
  }

  @Override
  public Resource setValue(Resource resource) {
    Objects.requireNonNull(resource, "resource");
    Resource previous = entry.getValue();
    // replacing the value of an existing key doesn't disturb iteration
    resources.putResource(entry.getKey(), resource);
    return previous;
  }

  @Override
  public boolean equals(Object other) {
    if (!(other instanceof Map.Entry<?, ?> that)) {
      return false;
    }
      return Objects.equals(getKey(), that.getKey())
        && Objects.equals(getValue(), that.getValue());
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(getKey()) ^ Objects.hashCode(getValue());
  }

  @Override
  public String toString() {
    return getKey() + "=" + getValue();
  }
}

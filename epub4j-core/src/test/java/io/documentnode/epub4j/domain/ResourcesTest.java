package io.documentnode.epub4j.domain;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.Assert;
import org.junit.Test;

public class ResourcesTest {
	
	@Test
	public void testGetResourcesByMediaType1() {
		Resources resources = new Resources();
		resources.add(new Resource("foo".getBytes(), MediaTypes.XHTML));
		resources.add(new Resource("bar".getBytes(), MediaTypes.XHTML));
		Assert.assertEquals(0, resources.getResourcesByMediaType(MediaTypes.PNG).size());
		Assert.assertEquals(2, resources.getResourcesByMediaType(MediaTypes.XHTML).size());
		Assert.assertEquals(2, resources.getResourcesByMediaTypes(new MediaType[] {
        MediaTypes.XHTML}).size());
	}

	@Test
	public void testGetResourcesByMediaType2() {
		Resources resources = new Resources();
		resources.add(new Resource("foo".getBytes(), MediaTypes.XHTML));
		resources.add(new Resource("bar".getBytes(), MediaTypes.PNG));
		resources.add(new Resource("baz".getBytes(), MediaTypes.PNG));
		Assert.assertEquals(2, resources.getResourcesByMediaType(MediaTypes.PNG).size());
		Assert.assertEquals(1, resources.getResourcesByMediaType(MediaTypes.XHTML).size());
		Assert.assertEquals(1, resources.getResourcesByMediaTypes(new MediaType[] {
        MediaTypes.XHTML}).size());
		Assert.assertEquals(3, resources.getResourcesByMediaTypes(new MediaType[] {
        MediaTypes.XHTML, MediaTypes.PNG}).size());
		Assert.assertEquals(3, resources.getResourcesByMediaTypes(new MediaType[] {
        MediaTypes.CSS, MediaTypes.XHTML, MediaTypes.PNG}).size());
	}

	/** A resource renamed after it was added is found by its new id only. */
	@Test
	public void testGetByIdAfterIdChange() {
		Resources resources = new Resources();
		Resource chapter = resources.add(new Resource("a", "1".getBytes(),
				"chapter.xhtml", MediaTypes.XHTML));
		resources.add(new Resource("other", "2".getBytes(), "other.xhtml",
				MediaTypes.XHTML));

		chapter.setId("b");

		Assert.assertSame(chapter, resources.getById("b"));
		Assert.assertTrue(resources.containsId("b"));
		Assert.assertNull(resources.getById("a"));
		Assert.assertFalse(resources.containsId("a"));
		Assert.assertSame(chapter, resources.getByIdOrHref("b"));
	}

	/** A new resource can take the id an existing one gave up. */
	@Test
	public void testIdReusedAfterIdChange() {
		Resources resources = new Resources();
		Resource first = resources.add(new Resource("a", "1".getBytes(),
				"first.xhtml", MediaTypes.XHTML));
		first.setId("b");

		Resource second = resources.add(new Resource("a", "2".getBytes(),
				"second.xhtml", MediaTypes.XHTML));

		Assert.assertEquals("the freed id isn't taken", "a", second.getId());
		Assert.assertSame(second, resources.getById("a"));
		Assert.assertSame(first, resources.getById("b"));
	}

	/**
	 * Renaming to an id another resource has, then removing one of them,
	 * leaves the other findable.
	 */
	@Test
	public void testDuplicateIdAfterIdChange() {
		Resources resources = new Resources();
		Resource first = resources.add(new Resource("a", "1".getBytes(),
				"first.xhtml", MediaTypes.XHTML));
		Resource second = resources.add(new Resource("b", "2".getBytes(),
				"second.xhtml", MediaTypes.XHTML));

		second.setId("a");
		Resource found = resources.getById("a");
		Assert.assertTrue(found == first || found == second);
		Assert.assertNull(resources.getById("b"));

		resources.remove("first.xhtml");
		Assert.assertSame(second, resources.getById("a"));
		resources.remove("second.xhtml");
		Assert.assertNull(resources.getById("a"));
	}

	/** Renaming a resource that was removed doesn't affect the collection. */
	@Test
	public void testIdChangeAfterRemove() {
		Resources resources = new Resources();
		Resource chapter = resources.add(new Resource("a", "1".getBytes(),
				"chapter.xhtml", MediaTypes.XHTML));
		resources.remove("chapter.xhtml");

		chapter.setId("b");

		Assert.assertNull(resources.getById("a"));
		Assert.assertNull(resources.getById("b"));
	}

	/** A resource in two collections is found by its new id in both. */
	@Test
	public void testIdChangeInTwoCollections() {
		Resources one = new Resources();
		Resources two = new Resources();
		Resource chapter = new Resource("a", "1".getBytes(), "chapter.xhtml",
				MediaTypes.XHTML);
		one.add(chapter);
		two.add(chapter);

		chapter.setId("b");

		Assert.assertSame(chapter, one.getById("b"));
		Assert.assertSame(chapter, two.getById("b"));
		Assert.assertNull(one.getById("a"));
		Assert.assertNull(two.getById("a"));
	}

	/** Id changes are still seen after the collection was serialized. */
	@Test
	public void testIdChangeAfterSerialization() throws Exception {
		Resources resources = new Resources();
		resources.add(new Resource("a", "1".getBytes(), "chapter.xhtml",
				MediaTypes.XHTML));
		Resources copy = serializedCopy(resources);
		Resource chapter = copy.getByHref("chapter.xhtml");
		Assert.assertSame(chapter, copy.getById("a"));

		chapter.setId("b");

		Assert.assertSame(chapter, copy.getById("b"));
		Assert.assertNull(copy.getById("a"));
	}

	private static Resources serializedCopy(Resources resources)
			throws IOException, ClassNotFoundException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(resources);
		}
		try (ObjectInputStream in = new ObjectInputStream(
				new ByteArrayInputStream(bytes.toByteArray()))) {
			return (Resources) in.readObject();
		}
	}
}

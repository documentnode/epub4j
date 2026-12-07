package io.documentnode.epub4j.domain;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import io.documentnode.epub4j.epub.EpubWriter;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

	/** A removed resource's id is free again. */
	@Test
	public void testRemoveFreesId() {
		Resources resources = new Resources();
		resources.add(new Resource("a", "1".getBytes(), "chapter.xhtml",
				MediaTypes.XHTML));

		resources.remove("chapter.xhtml");

		Assert.assertNull(resources.getById("a"));
		Assert.assertFalse(resources.containsId("a"));
	}

	/**
	 * A resource added at the href of another replaces it in the index too,
	 * and renaming the replaced one no longer affects the collection.
	 */
	@Test
	public void testReplaceAtSameHref() {
		Resources resources = new Resources();
		Resource old = resources.add(new Resource("a", "1".getBytes(),
				"chapter.xhtml", MediaTypes.XHTML));
		Resource replacement = resources.add(new Resource("b", "2".getBytes(),
				"chapter.xhtml", MediaTypes.XHTML));

		Assert.assertSame(replacement, resources.getById("b"));
		Assert.assertNull(resources.getById("a"));

		old.setId("c");
		Assert.assertNull(resources.getById("c"));
		Assert.assertSame(replacement, resources.getById("b"));
	}

	/** set(Collection) replaces the index, and drops the old resources. */
	@Test
	public void testSetCollection() {
		Resources resources = new Resources();
		Resource old = resources.add(new Resource("a", "1".getBytes(),
				"old.xhtml", MediaTypes.XHTML));
		Resource added = new Resource("b", "2".getBytes(), "new.xhtml",
				MediaTypes.XHTML);

		resources.set(Collections.singletonList(added));

		Assert.assertNull(resources.getById("a"));
		Assert.assertSame(added, resources.getById("b"));
		old.setId("c");
		Assert.assertNull(resources.getById("c"));
		added.setId("d");
		Assert.assertSame(added, resources.getById("d"));
		Assert.assertNull(resources.getById("b"));
	}

	/** set(Map) replaces the index, and drops the old resources. */
	@Test
	public void testSetMap() {
		Resources resources = new Resources();
		Resource old = resources.add(new Resource("a", "1".getBytes(),
				"old.xhtml", MediaTypes.XHTML));
		Resource added = new Resource("b", "2".getBytes(), "new.xhtml",
				MediaTypes.XHTML);

		resources.set(Collections.singletonMap("new.xhtml", added));

		Assert.assertNull(resources.getById("a"));
		Assert.assertSame(added, resources.getById("b"));
		old.setId("c");
		Assert.assertNull(resources.getById("c"));
		added.setId("d");
		Assert.assertSame(added, resources.getById("d"));
		Assert.assertNull(resources.getById("b"));
	}

	/**
	 * addAll keeps ids as they are, even duplicates: removing the resource
	 * that's found leaves the other findable.
	 */
	@Test
	public void testDuplicateIdsFromAddAll() {
		Resources resources = new Resources();
		Resource first = new Resource("a", "1".getBytes(), "first.xhtml",
				MediaTypes.XHTML);
		Resource second = new Resource("a", "2".getBytes(), "second.xhtml",
				MediaTypes.XHTML);
		resources.addAll(Arrays.asList(first, second));

		Resource found = resources.getById("a");
		Assert.assertTrue(found == first || found == second);

		resources.remove(found.getHref());
		Assert.assertSame(found == first ? second : first,
				resources.getById("a"));
	}

	/**
	 * A resource whose href changes after it was added is still found by
	 * its id: it's still in the collection, under the href it was added
	 * with.
	 */
	@Test
	public void testGetByIdAfterHrefChange() {
		Resources resources = new Resources();
		Resource chapter = resources.add(new Resource("a", "1".getBytes(),
				"chapter.xhtml", MediaTypes.XHTML));

		chapter.setHref("moved.xhtml");

		Assert.assertSame(chapter, resources.getById("a"));
		Assert.assertSame(chapter, resources.getByHref("chapter.xhtml"));
	}

	/** Every resource of a large collection is found by its own id. */
	@Test
	public void testManyResources() {
		Resources resources = new Resources();
		List<Resource> added = new ArrayList<>();
		for (int i = 0; i < 2000; i++) {
			// the same id for all: add() makes each one unique
			added.add(resources.add(new Resource("chapter", "x".getBytes(),
					"chapter" + i + ".xhtml", MediaTypes.XHTML)));
		}

		Set<String> ids = new HashSet<>();
		for (Resource resource : added) {
			Assert.assertTrue("unique id", ids.add(resource.getId()));
			Assert.assertSame(resource, resources.getById(resource.getId()));
		}
	}

	private static Resources twoChapters() {
		Resources resources = new Resources();
		resources.add(new Resource("a", "1".getBytes(), "a.xhtml",
				MediaTypes.XHTML));
		resources.add(new Resource("b", "2".getBytes(), "b.xhtml",
				MediaTypes.XHTML));
		return resources;
	}

	/** The views follow changes made to the collection afterwards. */
	@Test
	public void testViewsAreLive() {
		Resources resources = twoChapters();
		Map<String, Resource> map = resources.getResourceMap();
		Collection<Resource> all = resources.getAll();
		Collection<String> hrefs = resources.getAllHrefs();

		Resource c = resources.add(new Resource("c", "3".getBytes(), "c.xhtml",
				MediaTypes.XHTML));

		Assert.assertEquals(3, map.size());
		Assert.assertSame(c, map.get("c.xhtml"));
		Assert.assertTrue(all.contains(c));
		Assert.assertTrue(hrefs.contains("c.xhtml"));
	}

	/** A resource put into the map is found by its id. */
	@Test
	public void testPutIntoMap() {
		Resources resources = twoChapters();
		Resource old = resources.getByHref("a.xhtml");
		Resource c = new Resource("c", "3".getBytes(), "c.xhtml",
				MediaTypes.XHTML);
		Resource replacement = new Resource("d", "4".getBytes(), "a.xhtml",
				MediaTypes.XHTML);

		Assert.assertNull(resources.getResourceMap().put("c.xhtml", c));
		Assert.assertSame(old,
				resources.getResourceMap().put("a.xhtml", replacement));

		Assert.assertSame(c, resources.getById("c"));
		Assert.assertSame(replacement, resources.getById("d"));
		Assert.assertNull(resources.getById("a"));
		old.setId("e");
		Assert.assertNull("no longer in the collection", resources.getById("e"));
		c.setId("f");
		Assert.assertSame("renames are seen", c, resources.getById("f"));
	}

	/** Each way of removing through the views takes the id out. */
	@Test
	public void testRemoveThroughViews() {
		Resources resources = twoChapters();
		resources.getResourceMap().remove("a.xhtml");
		Assert.assertNull(resources.getById("a"));

		resources = twoChapters();
		resources.getAll().remove(resources.getByHref("a.xhtml"));
		Assert.assertNull(resources.getById("a"));

		resources = twoChapters();
		resources.getAllHrefs().remove("a.xhtml");
		Assert.assertNull(resources.getById("a"));

		resources = twoChapters();
		resources.getAll().removeIf(resource -> resource.getId().equals("a"));
		Assert.assertNull(resources.getById("a"));

		resources = twoChapters();
		Resource removed = null;
		for (Iterator<Resource> it = resources.getAll().iterator();
				it.hasNext(); ) {
			Resource resource = it.next();
			if (resource.getId().equals("a")) {
				it.remove();
				removed = resource;
			}
		}
		Assert.assertNull(resources.getById("a"));
		Assert.assertSame(resources.getByHref("b.xhtml"), resources.getById("b"));
		Assert.assertEquals(1, resources.size());
		removed.setId("c");
		Assert.assertNull("no longer in the collection", resources.getById("c"));
	}

	/** Clearing through the views empties the index too. */
	@Test
	public void testClearThroughViews() {
		Resources resources = twoChapters();
		Resource a = resources.getByHref("a.xhtml");
		resources.getResourceMap().clear();
		Assert.assertTrue(resources.isEmpty());
		Assert.assertNull(resources.getById("a"));
		a.setId("c");
		Assert.assertNull(resources.getById("c"));

		resources = twoChapters();
		resources.getAll().clear();
		Assert.assertTrue(resources.isEmpty());
		Assert.assertNull(resources.getById("b"));
	}

	/** Replacing a resource through a map entry updates the index. */
	@Test
	public void testSetValueOfEntry() {
		Resources resources = twoChapters();
		Resource replacement = new Resource("c", "3".getBytes(), "a.xhtml",
				MediaTypes.XHTML);

		for (Map.Entry<String, Resource> entry
				: resources.getResourceMap().entrySet()) {
			if (entry.getKey().equals("a.xhtml")) {
				entry.setValue(replacement);
			}
		}

		Assert.assertSame(replacement, resources.getByHref("a.xhtml"));
		Assert.assertSame(replacement, resources.getById("c"));
		Assert.assertNull(resources.getById("a"));
	}

	/** Like the map's own values and keys, they can't be added to. */
	@Test(expected = UnsupportedOperationException.class)
	public void testCannotAddToValues() {
		twoChapters().getAll().add(new Resource("c", "3".getBytes(), "c.xhtml",
				MediaTypes.XHTML));
	}

	/** a resource renamed after it was added to a book is found. */
	@Test
	public void testGetByIdAfterRenameInBook() {
		Book book = new Book();
		Resource resource = new Resource("<html/>".getBytes(), "text/a.html");
		book.addResource(resource);

		resource.setId("renamed");

		Assert.assertSame(resource, book.getResources().getById("renamed"));
		Assert.assertTrue(book.getResources().containsId("renamed"));
	}

	/**
	 * fixResourceId on a resource that is already in the collection
	 * (as CoverPageBookProcessor does) gives it a new id that is found.
	 */
	@Test
	public void testFixResourceIdOnMember() {
		Book book = new Book();
		Resource cover = new Resource("<html/>".getBytes(), "text/cover.html");
		book.addResource(cover);
		Assert.assertEquals("cover", cover.getId());

		book.getResources().fixResourceId(cover);

		Assert.assertEquals("item_1", cover.getId());
		Assert.assertSame(cover, book.getResources().getById("item_1"));
		Assert.assertNull(book.getResources().getById("cover"));
	}

	/**
	 * an id taken by renaming is not given to a resource added
	 * later, so the written OPF has no duplicate manifest ids.
	 */
	@Test
	public void testNoDuplicateIdAfterRename() throws IOException {
		Book book = new Book();
		Resource first = new Resource("<html/>".getBytes(), "text/a.html");
		book.addResource(first);
		first.setId("chapter");

		Resource second = book.addResource(
				new Resource("<html/>".getBytes(), "other/chapter.html"));

		Assert.assertEquals("item_1", second.getId());
		ByteArrayOutputStream epub = new ByteArrayOutputStream();
		new EpubWriter().write(book, epub);
		String opf = null;
		try (ZipInputStream zip = new ZipInputStream(
				new ByteArrayInputStream(epub.toByteArray()))) {
			for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
				if (entry.getName().endsWith(".opf")) {
					opf = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
				}
			}
		}
		Assert.assertNotNull(opf);
		Assert.assertEquals(1, opf.split("id=\"chapter\"", -1).length - 1);
	}

	/** A collection with one resource, id "a", at a.html and at alias.html. */
	private static Resources withAlias() {
		Resources resources = new Resources();
		Resource chapter = resources.add(new Resource("a", "1".getBytes(),
				"a.html", MediaTypes.XHTML));
		resources.getResourceMap().put("alias.html", chapter);
		return resources;
	}

	/** Asserts the resource at a.html is found by its id, also after a rename. */
	private static void assertStillIndexed(Resources resources) {
		Resource chapter = resources.getByHref("a.html");
		Assert.assertSame(chapter, resources.getById("a"));
		chapter.setId("b");
		Assert.assertSame(chapter, resources.getById("b"));
		Assert.assertNull(resources.getById("a"));
	}

	/**
	 * A resource under two hrefs stays indexed when one of them is removed,
	 * whichever way it is removed.
	 */
	@Test
	public void testRemovingOneOfTwoHrefsKeepsResourceIndexed() {
		Resources resources = withAlias();
		resources.getResourceMap().remove("alias.html");
		assertStillIndexed(resources);

		resources = withAlias();
		resources.getResourceMap().put("alias.html", new Resource("other",
				"2".getBytes(), "alias.html", MediaTypes.XHTML));
		assertStillIndexed(resources);
		Assert.assertNotNull(resources.getById("other"));

		resources = withAlias();
		for (Iterator<String> it = resources.getAllHrefs().iterator();
				it.hasNext(); ) {
			if (it.next().equals("alias.html")) {
				it.remove();
			}
		}
		assertStillIndexed(resources);
	}

	/** Once its last href is removed, the resource is no longer indexed. */
	@Test
	public void testRemovingBothHrefsUnindexesResource() {
		Resources resources = withAlias();
		Resource chapter = resources.getByHref("a.html");

		resources.getResourceMap().remove("alias.html");
		resources.getResourceMap().remove("a.html");

		Assert.assertNull(resources.getById("a"));
		chapter.setId("b");
		Assert.assertNull(resources.getById("b"));
	}

	/** The count of hrefs per resource survives serialization. */
	@Test
	public void testTwoHrefsAfterSerialization() throws Exception {
		Resources copy = serializedCopy(withAlias());
		Assert.assertSame(copy.getByHref("a.html"),
				copy.getByHref("alias.html"));

		copy.getResourceMap().remove("alias.html");

		assertStillIndexed(copy);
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

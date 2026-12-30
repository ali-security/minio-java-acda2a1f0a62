/*
 * MinIO Java SDK for Amazon S3 Compatible Cloud Storage,
 * (C) 2026 MinIO, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.minio;

import static com.google.common.collect.Maps.immutableEntry;

import com.google.common.collect.BiMap;
import com.google.common.collect.HashBiMap;
import com.google.common.collect.ImmutableBiMap;
import com.google.common.collect.ImmutableList;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;
import java.util.Set;
import org.junit.Assert;
import org.junit.Test;

/**
 * Ported from Guava HashBiMapTest (google/guava@7cd44b3, CVE-2026-118042): a HashBiMap that has
 * switched to its hash-flooding-resistant implementation must keep the same iteration order,
 * inverse view and entry semantics as a regular one, and entry.setValue / replaceAll must be able
 * to trigger that switch. HashBiMap's flooding hooks are package-private, so they are invoked
 * reflectively.
 */
public class GuavaHashBiMapTest {
  private static Method hashBiMapMethod(String name) throws Exception {
    Method method = HashBiMap.class.getDeclaredMethod(name);
    method.setAccessible(true);
    return method;
  }

  private static boolean isUsingHashFloodingResistance(HashBiMap<?, ?> map) throws Exception {
    return (Boolean) hashBiMapMethod("isUsingHashFloodingResistance").invoke(map);
  }

  private static <K, V> HashBiMap<K, V> createFloodingResistantBiMap() throws Exception {
    HashBiMap<K, V> flooded = HashBiMap.create();
    hashBiMapMethod("convertToHashFloodingResistantImplementation").invoke(flooded);
    Assert.assertTrue(isUsingHashFloodingResistance(flooded));
    return flooded;
  }

  private static <K, V> List<HashBiMap<K, V>> createBiMaps() throws Exception {
    return ImmutableList.of(
        HashBiMap.<K, V>create(), GuavaHashBiMapTest.<K, V>createFloodingResistantBiMap());
  }

  private static void assertEntriesInOrder(
      Collection<? extends Entry<?, ?>> actual, Entry<?, ?>... expected) {
    Assert.assertEquals(Arrays.asList(expected), new ArrayList<Entry<?, ?>>(actual));
  }

  private static void assertEntriesInOrder(
      Collection<? extends Entry<?, ?>> actual, Collection<? extends Entry<?, ?>> expected) {
    Assert.assertEquals(new ArrayList<Entry<?, ?>>(expected), new ArrayList<Entry<?, ?>>(actual));
  }

  @Test
  public void biMapEntrySetIteratorRemove() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "one");
      Set<Entry<Integer, String>> entries = map.entrySet();
      Iterator<Entry<Integer, String>> iterator = entries.iterator();
      Entry<Integer, String> entry = iterator.next();
      entry.setValue("two"); // changes the iterator's current entry value
      Assert.assertEquals("two", map.get(1));
      Assert.assertEquals(Integer.valueOf(1), map.inverse().get("two"));
      iterator.remove(); // removes the updated entry
      Assert.assertTrue(map.isEmpty());
    }
  }

  @Test
  public void insertionOrder() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);
      assertEntriesInOrder(
          map.entrySet(),
          immutableEntry("foo", 1),
          immutableEntry("bar", 2),
          immutableEntry("quux", 3));
    }
  }

  @Test
  public void insertionOrderAfterRemoveFirst() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);

      map.remove("foo");
      assertEntriesInOrder(map.entrySet(), immutableEntry("bar", 2), immutableEntry("quux", 3));
    }
  }

  @Test
  public void insertionOrderAfterRemoveMiddle() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);

      map.remove("bar");
      assertEntriesInOrder(map.entrySet(), immutableEntry("foo", 1), immutableEntry("quux", 3));
    }
  }

  @Test
  public void insertionOrderAfterRemoveLast() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);

      map.remove("quux");
      assertEntriesInOrder(map.entrySet(), immutableEntry("foo", 1), immutableEntry("bar", 2));
    }
  }

  @Test
  public void insertionOrderAfterForcePut() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);

      map.forcePut("quux", 1);
      assertEntriesInOrder(map.entrySet(), immutableEntry("bar", 2), immutableEntry("quux", 1));
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry(2, "bar"), immutableEntry(1, "quux"));
    }
  }

  @Test
  public void insertionOrderAfterInverseForcePut() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);

      map.inverse().forcePut(1, "quux");
      assertEntriesInOrder(map.entrySet(), immutableEntry("bar", 2), immutableEntry("quux", 1));
    }
  }

  @Test
  public void inverseInsertionOrderAfterInverse() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("bar", 2);
      map.put("quux", 1);

      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry(2, "bar"), immutableEntry(1, "quux"));
    }
  }

  @Test
  public void inverseInsertionOrderAfterInverseForcePut() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);

      map.inverse().forcePut(1, "quux");
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry(2, "bar"), immutableEntry(1, "quux"));
    }
  }

  @Test
  public void inverseInsertionOrderAfterInverseForcePutPresentKey() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("foo", 1);
      map.put("bar", 2);
      map.put("quux", 3);
      map.put("nab", 4);

      map.inverse().forcePut(4, "bar");
      assertEntriesInOrder(
          map.entrySet(),
          immutableEntry("foo", 1),
          immutableEntry("bar", 4),
          immutableEntry("quux", 3));
      assertEntriesInOrder(
          map.inverse().entrySet(),
          immutableEntry(1, "foo"),
          immutableEntry(4, "bar"),
          immutableEntry(3, "quux"));
    }
  }

  @Test
  public void inverseEntrySetValueNewKey() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "a");
      map.put(2, "b");
      Iterator<Entry<String, Integer>> inverseEntryItr = map.inverse().entrySet().iterator();
      Entry<String, Integer> entry = inverseEntryItr.next();
      entry.setValue(3);
      Assert.assertEquals(immutableEntry("b", 2), inverseEntryItr.next());
      Assert.assertFalse(inverseEntryItr.hasNext());
      assertEntriesInOrder(map.entrySet(), immutableEntry(2, "b"), immutableEntry(3, "a"));
    }
  }

  @Test
  public void inverseIterationOrderAfterUpdate() throws Exception {
    for (BiMap<String, String> map : GuavaHashBiMapTest.<String, String>createBiMaps()) {
      map.put("a", "1");
      map.put("b", "2");
      map.put("c", "3");
      map.put("a", "4");

      assertEntriesInOrder(
          map.entrySet(),
          immutableEntry("a", "4"),
          immutableEntry("b", "2"),
          immutableEntry("c", "3"));

      assertEntriesInOrder(
          map.inverse().entrySet(),
          immutableEntry("4", "a"),
          immutableEntry("2", "b"),
          immutableEntry("3", "c"));
    }
  }

  @Test
  public void inverseReplaceAllIterationOrder() throws Exception {
    for (BiMap<String, String> map : GuavaHashBiMapTest.<String, String>createBiMaps()) {
      map.put("bar", "2");
      map.put("quux", "1");

      map.inverse().replaceAll((v, k) -> k + v);

      assertEntriesInOrder(
          map.entrySet(), immutableEntry("bar2", "2"), immutableEntry("quux1", "1"));
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry("2", "bar2"), immutableEntry("1", "quux1"));
    }
  }

  @Test
  public void entrySetSetValueAfterRemove() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "a");
      map.put(2, "b");
      map.put(3, "c");

      Iterator<Entry<Integer, String>> it = map.entrySet().iterator();
      Entry<Integer, String> first = it.next();
      it.remove();
      Assert.assertThrows(IllegalStateException.class, () -> first.setValue("x"));
      Assert.assertThrows(IllegalStateException.class, () -> first.setValue("a"));

      Entry<Integer, String> second = it.next();
      map.remove(2);
      Assert.assertThrows(IllegalStateException.class, () -> second.setValue("y"));
      map.put(2, "b");
      Assert.assertThrows(IllegalStateException.class, () -> second.setValue("y"));

      assertEntriesInOrder(map.entrySet(), immutableEntry(3, "c"), immutableEntry(2, "b"));
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry("c", 3), immutableEntry("b", 2));
    }
  }

  @Test
  public void inverseEntrySetSetValueAfterRemove() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "a");
      map.put(2, "b");
      map.put(3, "c");

      Iterator<Entry<String, Integer>> it = map.inverse().entrySet().iterator();
      Entry<String, Integer> first = it.next();
      it.remove();
      Assert.assertThrows(IllegalStateException.class, () -> first.setValue(10));
      Assert.assertThrows(IllegalStateException.class, () -> first.setValue(1));

      Entry<String, Integer> second = it.next();
      map.inverse().remove("b");
      Assert.assertThrows(IllegalStateException.class, () -> second.setValue(20));
      map.put(2, "b");
      Assert.assertThrows(IllegalStateException.class, () -> second.setValue(20));

      assertEntriesInOrder(map.entrySet(), immutableEntry(3, "c"), immutableEntry(2, "b"));
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry("c", 3), immutableEntry("b", 2));
    }
  }

  @Test
  public void entrySetNullKeyAfterRemoveOther() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "a");
      map.put(null, "b");
      Iterator<Entry<Integer, String>> iterator = map.entrySet().iterator();
      iterator.next();
      Entry<Integer, String> nullEntry = iterator.next();
      map.remove(1);
      Assert.assertEquals("b", nullEntry.getValue());
      Assert.assertEquals("b", nullEntry.setValue("c"));
      Assert.assertEquals("c", nullEntry.getValue());
      Assert.assertEquals(Collections.singletonMap(null, "c"), map);
    }
  }

  @Test
  public void inverseEntrySetNullKeyAfterRemoveOther() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "a");
      map.put(2, null);
      Iterator<Entry<String, Integer>> iterator = map.inverse().entrySet().iterator();
      iterator.next();
      Entry<String, Integer> nullEntry = iterator.next();
      map.remove(1);
      Assert.assertEquals(Integer.valueOf(2), nullEntry.getValue());
      Assert.assertEquals(Integer.valueOf(2), nullEntry.setValue(3));
      Assert.assertEquals(Integer.valueOf(3), nullEntry.getValue());
      Assert.assertEquals(Collections.singletonMap(3, null), map);
    }
  }

  @Test
  public void inversePutConcurrentModificationException() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "a");
      map.put(2, "b");
      Iterator<Entry<Integer, String>> iterator = map.entrySet().iterator();
      map.inverse().put("a", 3);
      Assert.assertThrows(ConcurrentModificationException.class, () -> iterator.next());
    }
  }

  @Test
  public void inverseForcePutConcurrentModificationException() throws Exception {
    for (BiMap<Integer, String> map : GuavaHashBiMapTest.<Integer, String>createBiMaps()) {
      map.put(1, "a");
      map.put(2, "b");
      Iterator<Entry<Integer, String>> iterator = map.entrySet().iterator();
      map.inverse().forcePut("a", 3);
      Assert.assertThrows(ConcurrentModificationException.class, () -> iterator.next());
    }
  }

  @Test
  public void inverseForcePutPredecessorMoved() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("a", 1);
      map.put("b", 2);
      map.put("c", 3);
      map.remove("a");
      map.inverse().forcePut(4, "c");
      assertEntriesInOrder(map.entrySet(), immutableEntry("b", 2), immutableEntry("c", 4));
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry(2, "b"), immutableEntry(4, "c"));
    }
  }

  @Test
  public void inverseForcePutPresentValueAndKeyPredecessorWasEntryAndMoved() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("a", 1);
      map.put("b", 2);
      map.put("c", 3);
      map.put("d", 4);
      map.remove("a");
      map.inverse().forcePut(3, "d");
      assertEntriesInOrder(map.entrySet(), immutableEntry("b", 2), immutableEntry("d", 3));
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry(2, "b"), immutableEntry(3, "d"));
    }
  }

  @Test
  public void inverseForcePutPresentValueAndKeySuccessorWasEntryAndMoved() throws Exception {
    for (BiMap<String, Integer> map : GuavaHashBiMapTest.<String, Integer>createBiMaps()) {
      map.put("a", 1);
      map.put("b", 2);
      map.put("c", 3);
      map.put("d", 4);
      map.remove("a");
      map.inverse().forcePut(3, "b");
      assertEntriesInOrder(map.entrySet(), immutableEntry("b", 3), immutableEntry("d", 4));
      assertEntriesInOrder(
          map.inverse().entrySet(), immutableEntry(3, "b"), immutableEntry(4, "d"));
    }
  }

  @Test
  public void entrySetSetValueTriggersFlooding() throws Exception {
    HashBiMap<Integer, Object> map = HashBiMap.create();
    for (int i = 0; i < 20; i++) {
      map.put(i, "orig-" + i);
    }
    Assert.assertFalse(isUsingHashFloodingResistance(map));

    for (Iterator<Entry<Integer, Object>> it = map.entrySet().iterator(); it.hasNext(); ) {
      Entry<Integer, Object> entry = it.next();
      int key = entry.getKey();
      Assert.assertEquals("orig-" + key, entry.setValue(new ConstantHashObject(key)));
      if (key == 15) {
        it.remove();
        Assert.assertThrows(IllegalStateException.class, () -> entry.setValue("after-remove"));
      }
    }
    Assert.assertTrue(isUsingHashFloodingResistance(map));

    ImmutableBiMap.Builder<Integer, Object> expectedBuilder = ImmutableBiMap.builder();
    for (int i = 0; i < 20; i++) {
      if (i != 15) {
        expectedBuilder.put(i, new ConstantHashObject(i));
      }
    }
    ImmutableBiMap<Integer, Object> expected = expectedBuilder.buildOrThrow();
    assertEntriesInOrder(map.entrySet(), expected.entrySet());
    assertEntriesInOrder(map.inverse().entrySet(), expected.inverse().entrySet());
  }

  @Test
  public void inverseEntrySetSetValueTriggersFlooding() throws Exception {
    HashBiMap<Object, Integer> map = HashBiMap.create();
    for (int i = 0; i < 20; i++) {
      map.put("orig-" + i, i);
    }
    Assert.assertFalse(isUsingHashFloodingResistance(map));

    for (Iterator<Entry<Integer, Object>> it = map.inverse().entrySet().iterator();
        it.hasNext(); ) {
      Entry<Integer, Object> entry = it.next();
      int value = entry.getKey();
      Assert.assertEquals("orig-" + value, entry.setValue(new ConstantHashObject(value)));
      if (value == 15) {
        it.remove();
        Assert.assertThrows(IllegalStateException.class, () -> entry.setValue("after-remove"));
      }
    }
    Assert.assertTrue(isUsingHashFloodingResistance(map));

    ImmutableBiMap.Builder<Object, Integer> expectedBuilder = ImmutableBiMap.builder();
    for (int i = 0; i < 20; i++) {
      if (i != 15) {
        expectedBuilder.put(new ConstantHashObject(i), i);
      }
    }
    ImmutableBiMap<Object, Integer> expected = expectedBuilder.buildOrThrow();
    assertEntriesInOrder(map.entrySet(), expected.entrySet());
    assertEntriesInOrder(map.inverse().entrySet(), expected.inverse().entrySet());
  }

  @Test
  public void replaceAllTriggersFloodingAndThrows() throws Exception {
    HashBiMap<Integer, Object> map = HashBiMap.create();
    for (int i = 0; i < 20; i++) {
      map.put(i, "orig-" + i);
    }
    ImmutableBiMap<Integer, Object> expected = ImmutableBiMap.copyOf(map);
    Assert.assertFalse(isUsingHashFloodingResistance(map));

    Assert.assertThrows(
        IllegalStateException.class,
        () ->
            map.replaceAll(
                (k, v) -> {
                  if (k < 15) {
                    return new ConstantHashObject(k);
                  }
                  throw new IllegalStateException();
                }));
    Assert.assertTrue(isUsingHashFloodingResistance(map));
    assertEntriesInOrder(map.entrySet(), expected.entrySet());
    assertEntriesInOrder(map.inverse().entrySet(), expected.inverse().entrySet());
  }

  @Test
  public void replaceAllTriggersFloodingAndDuplicateValue() throws Exception {
    HashBiMap<Integer, Object> map = HashBiMap.create();
    for (int i = 0; i < 20; i++) {
      map.put(i, "orig-" + i);
    }
    ImmutableBiMap<Integer, Object> expected = ImmutableBiMap.copyOf(map);
    Assert.assertFalse(isUsingHashFloodingResistance(map));

    Assert.assertThrows(
        IllegalArgumentException.class,
        () ->
            map.replaceAll(
                (k, v) -> {
                  if (k < 15) {
                    return new ConstantHashObject(k);
                  }
                  return new ConstantHashObject(0);
                }));
    Assert.assertTrue(isUsingHashFloodingResistance(map));
    assertEntriesInOrder(map.entrySet(), expected.entrySet());
    assertEntriesInOrder(map.inverse().entrySet(), expected.inverse().entrySet());
  }

  @Test
  public void inverseReplaceAllTriggersFloodingAndThrows() throws Exception {
    HashBiMap<Object, Integer> map = HashBiMap.create();
    for (int i = 0; i < 20; i++) {
      map.put("orig-" + i, i);
    }
    ImmutableBiMap<Object, Integer> expected = ImmutableBiMap.copyOf(map);
    Assert.assertFalse(isUsingHashFloodingResistance(map));

    BiMap<Integer, Object> inverse = map.inverse();
    Assert.assertThrows(
        IllegalStateException.class,
        () ->
            inverse.replaceAll(
                (v, k) -> {
                  if (v < 15) {
                    return new ConstantHashObject(v);
                  }
                  throw new IllegalStateException();
                }));
    Assert.assertTrue(isUsingHashFloodingResistance(map));
    assertEntriesInOrder(map.entrySet(), expected.entrySet());
    assertEntriesInOrder(map.inverse().entrySet(), expected.inverse().entrySet());
  }

  @Test
  public void inverseReplaceAllTriggersFloodingAndDuplicateKey() throws Exception {
    HashBiMap<Object, Integer> map = HashBiMap.create();
    for (int i = 0; i < 20; i++) {
      map.put("orig-" + i, i);
    }
    ImmutableBiMap<Object, Integer> expected = ImmutableBiMap.copyOf(map);
    Assert.assertFalse(isUsingHashFloodingResistance(map));

    BiMap<Integer, Object> inverse = map.inverse();
    Assert.assertThrows(
        IllegalArgumentException.class,
        () ->
            inverse.replaceAll(
                (v, k) -> {
                  if (v < 15) {
                    return new ConstantHashObject(v);
                  }
                  return new ConstantHashObject(0);
                }));
    Assert.assertTrue(isUsingHashFloodingResistance(map));
    assertEntriesInOrder(map.entrySet(), expected.entrySet());
    assertEntriesInOrder(map.inverse().entrySet(), expected.inverse().entrySet());
  }

  private static final class ConstantHashObject {
    final int id;

    ConstantHashObject(int id) {
      this.id = id;
    }

    @Override
    public int hashCode() {
      return 0;
    }

    @Override
    public boolean equals(Object obj) {
      return obj instanceof ConstantHashObject && this.id == ((ConstantHashObject) obj).id;
    }

    @Override
    public String toString() {
      return "ConstantHashObject(" + id + ")";
    }
  }
}

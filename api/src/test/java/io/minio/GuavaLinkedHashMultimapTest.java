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

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import org.junit.Assert;
import org.junit.Test;

/**
 * Ported from Guava LinkedHashMultimapTest (google/guava@7cd44b3, CVE-2026-118042): a
 * LinkedHashMultimap value set keeps its open hash table while values hash well, switches to its
 * hash-flooding-resistant implementation once a bucket floods, and keeps full set semantics and
 * insertion order after the switch. The value-set internals are package-private, so they are
 * reached reflectively.
 */
public class GuavaLinkedHashMultimapTest {
  private static Method findMethod(Class<?> type, String name, Class<?>... parameterTypes)
      throws NoSuchMethodException {
    for (Class<?> c = type; c != null; c = c.getSuperclass()) {
      try {
        Method method = c.getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        return method;
      } catch (NoSuchMethodException e) {
        // keep looking in the superclass
      }
    }
    throw new NoSuchMethodException(type.getName() + "." + name);
  }

  /** Returns multimap.backingMap().get(key), the key's LinkedHashMultimap.ValueSet. */
  private static Object valueSet(LinkedHashMultimap<?, ?> multimap, Object key) throws Exception {
    Map<?, ?> backingMap =
        (Map<?, ?>) findMethod(multimap.getClass(), "backingMap").invoke(multimap);
    Object valueSet = backingMap.get(key);
    Assert.assertNotNull(valueSet);
    return valueSet;
  }

  /** Returns valueSet.delegateOrNull(): non-null once hash flooding has been detected. */
  private static Object delegateOrNull(Object valueSet) throws Exception {
    return findMethod(valueSet.getClass(), "delegateOrNull").invoke(valueSet);
  }

  @Test
  public void valueSetHashTableExpansion() throws Exception {
    Class<?> hashing = Class.forName("com.google.common.collect.Hashing");
    Method needsResizing = findMethod(hashing, "needsResizing", int.class, int.class, double.class);
    Field loadFactorField = LinkedHashMultimap.class.getDeclaredField("VALUE_SET_LOAD_FACTOR");
    loadFactorField.setAccessible(true);
    double valueSetLoadFactor = loadFactorField.getDouble(null);

    LinkedHashMultimap<String, Integer> multimap = LinkedHashMultimap.create();
    for (int z = 1; z <= 100; z++) {
      multimap.put("a", z);
      Object valueSet = valueSet(multimap, "a");
      Assert.assertEquals(z, ((Set<?>) valueSet).size());
      Object[] hashTable =
          (Object[]) findMethod(valueSet.getClass(), "hashTableArray").invoke(valueSet);
      Assert.assertNotNull(hashTable);
      Assert.assertFalse(
          (Boolean)
              needsResizing.invoke(
                  null, ((Set<?>) valueSet).size(), hashTable.length, valueSetLoadFactor));
    }
  }

  @Test
  public void valueSetWithFloodingResistance() throws Exception {
    LinkedHashMultimap<String, Object> multimap = LinkedHashMultimap.create();
    List<Entry<String, Object>> expectedEntries = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      Assert.assertTrue(multimap.put("a", new ConstantHashObject(i)));
      expectedEntries.add(immutableEntry("a", new ConstantHashObject(i)));
      if (i == 3) {
        Assert.assertTrue(multimap.put("b", "x"));
        expectedEntries.add(immutableEntry("b", "x"));
      }
    }
    Assert.assertNotNull(
        "colliding values must switch the value set to its flooding-resistant implementation",
        delegateOrNull(valueSet(multimap, "a")));
    Assert.assertNull(delegateOrNull(valueSet(multimap, "b")));

    Assert.assertFalse(multimap.put("a", new ConstantHashObject(7)));
    Assert.assertEquals(21, multimap.size());
    Assert.assertEquals(20, multimap.get("a").size());
    for (int i = 0; i < 20; i++) {
      Assert.assertTrue(multimap.containsEntry("a", new ConstantHashObject(i)));
      Assert.assertTrue(multimap.get("a").contains(new ConstantHashObject(i)));
    }
    Assert.assertFalse(multimap.containsEntry("a", new ConstantHashObject(20)));
    Assert.assertFalse(multimap.containsEntry("b", new ConstantHashObject(0)));
    Assert.assertEquals(expectedEntries, new ArrayList<>(multimap.entries()));

    Assert.assertTrue(multimap.remove("a", new ConstantHashObject(5)));
    Assert.assertFalse(multimap.remove("a", new ConstantHashObject(5)));
    Assert.assertFalse(multimap.containsEntry("a", new ConstantHashObject(5)));
    expectedEntries.remove(immutableEntry("a", new ConstantHashObject(5)));
    Assert.assertEquals(expectedEntries, new ArrayList<>(multimap.entries()));

    Iterator<Object> iterator = multimap.get("a").iterator();
    Assert.assertEquals(new ConstantHashObject(0), iterator.next());
    iterator.remove();
    Assert.assertFalse(multimap.containsEntry("a", new ConstantHashObject(0)));
    expectedEntries.remove(immutableEntry("a", new ConstantHashObject(0)));
    Assert.assertEquals(expectedEntries, new ArrayList<>(multimap.entries()));

    Assert.assertTrue(multimap.put("a", new ConstantHashObject(5)));
    expectedEntries.add(immutableEntry("a", new ConstantHashObject(5)));
    Assert.assertEquals(expectedEntries, new ArrayList<>(multimap.entries()));
    Assert.assertEquals(19, multimap.get("a").size());

    Multimap<String, Object> copy = LinkedHashMultimap.create(multimap);
    Assert.assertEquals(multimap, copy);
    Assert.assertEquals(expectedEntries, new ArrayList<>(copy.entries()));

    Collection<Object> removed = multimap.removeAll("a");
    Assert.assertEquals(19, removed.size());
    Assert.assertFalse(multimap.containsKey("a"));
    Assert.assertEquals(
        Collections.<Entry<String, Object>>singletonList(immutableEntry("b", "x")),
        new ArrayList<>(multimap.entries()));

    for (int i = 0; i < 20; i++) {
      multimap.put("c", new ConstantHashObject(i));
    }
    Object valueSet = valueSet(multimap, "c");
    Assert.assertNotNull(delegateOrNull(valueSet));
    multimap.get("c").clear();
    Assert.assertTrue(((Set<?>) valueSet).isEmpty());
    Assert.assertFalse(((Set<?>) valueSet).contains(new ConstantHashObject(3)));
    Assert.assertFalse(multimap.containsKey("c"));
    Assert.assertTrue(multimap.put("c", new ConstantHashObject(3)));
    Assert.assertTrue(multimap.containsEntry("c", new ConstantHashObject(3)));
    Assert.assertEquals(2, multimap.size());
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

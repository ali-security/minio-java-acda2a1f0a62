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

import com.google.common.collect.BiMap;
import com.google.common.collect.HashBiMap;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Lists;
import com.google.common.collect.SetMultimap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.IntToDoubleFunction;
import org.junit.Assert;
import org.junit.Test;

/**
 * Ported from Guava HashBiMapFloodingTest, LinkedHashMultimapFloodingTest and
 * AbstractHashFloodingTest (google/guava@7cd44b3, CVE-2026-118042): building or querying a
 * HashBiMap or LinkedHashMultimap from keys/values that all share one hash code must cost O(n log
 * n) / O(log n) calls to equals, hashCode and compareTo, not O(n^2) / O(n).
 */
public class GuavaHashFloodingTest {
  private static final IntToDoubleFunction N_LOG_N = n -> n * Math.log(n);
  private static final IntToDoubleFunction LOG_N = Math::log;

  /** A holder of counters for calls to hashCode, equals, and compareTo. */
  private static final class CallsCounter {
    long hashCode;
    long equals;
    long compareTo;

    long total() {
      return hashCode + equals + compareTo;
    }

    void zero() {
      hashCode = 0;
      equals = 0;
      compareTo = 0;
    }
  }

  /** An object whose hashCode, equals and compareTo calls are counted. */
  private static final class CountsHashCodeAndEquals
      implements Comparable<CountsHashCodeAndEquals> {
    private final String delegateString;
    private final CallsCounter counter;

    CountsHashCodeAndEquals(String delegateString, CallsCounter counter) {
      this.delegateString = delegateString;
      this.counter = counter;
    }

    @Override
    public int hashCode() {
      counter.hashCode++;
      return delegateString.hashCode();
    }

    @Override
    public boolean equals(Object other) {
      counter.equals++;
      return other instanceof CountsHashCodeAndEquals
          && delegateString.equals(((CountsHashCodeAndEquals) other).delegateString);
    }

    @Override
    public int compareTo(CountsHashCodeAndEquals o) {
      counter.compareTo++;
      return delegateString.compareTo(o.delegateString);
    }

    @Override
    public String toString() {
      return delegateString;
    }
  }

  /** Builds a collection from a list of keys (or values). */
  private interface Construction<T> {
    T create(List<?> keys);
  }

  /** Runs a single query against a collection. */
  private interface QueryOp<T> {
    void apply(T collection, Object query);
  }

  /**
   * Returns a list of objects with the same hash code, of size 2^power, counting calls to equals,
   * hashCode, and compareTo in counter.
   */
  private static List<CountsHashCodeAndEquals> createAdversarialInput(
      int power, CallsCounter counter) {
    String str1 = "Aa";
    String str2 = "BB";
    Assert.assertEquals(str1.hashCode(), str2.hashCode());
    List<String> haveSameHashes2 = Arrays.asList(str1, str2);
    List<CountsHashCodeAndEquals> result = new ArrayList<>();
    for (List<String> strs : Lists.cartesianProduct(Collections.nCopies(power, haveSameHashes2))) {
      result.add(new CountsHashCodeAndEquals(String.join("", strs), counter));
    }
    Assert.assertEquals(1 << power, result.size());
    Assert.assertEquals(
        result.get(0).delegateString.hashCode(),
        result.get(result.size() - 1).delegateString.hashCode());
    return result;
  }

  private static <T> void assertResistsHashFloodingInConstruction(
      Map<String, Construction<T>> constructions, IntToDoubleFunction constructionAsymptotics) {
    CallsCounter smallCounter = new CallsCounter();
    List<CountsHashCodeAndEquals> haveSameHashesSmall = createAdversarialInput(10, smallCounter);
    int smallSize = haveSameHashesSmall.size();

    CallsCounter largeCounter = new CallsCounter();
    List<CountsHashCodeAndEquals> haveSameHashesLarge = createAdversarialInput(15, largeCounter);
    int largeSize = haveSameHashesLarge.size();

    for (Map.Entry<String, Construction<T>> pathway : constructions.entrySet()) {
      smallCounter.zero();
      pathway.getValue().create(haveSameHashesSmall);
      long smallOps = smallCounter.total();

      largeCounter.zero();
      pathway.getValue().create(haveSameHashesLarge);
      long largeOps = largeCounter.total();

      double ratio = (double) largeOps / smallOps;
      // allow up to 2x wobble in the constant factors
      double limit =
          2
              * constructionAsymptotics.applyAsDouble(largeSize)
              / constructionAsymptotics.applyAsDouble(smallSize);
      Assert.assertTrue(
          String.format(
              "%s: ratio of equals/hashCode/compareTo operations to build with %s entries versus"
                  + " %s entries was %s (%s vs %s ops), expected at most %s",
              pathway.getKey(), largeSize, smallSize, ratio, largeOps, smallOps, limit),
          ratio <= limit);
    }
  }

  private static <T> void assertResistsHashFloodingOnQuery(
      Map<String, Construction<T>> constructions, Map<String, QueryOp<T>> queries) {
    CallsCounter smallCounter = new CallsCounter();
    List<CountsHashCodeAndEquals> haveSameHashesSmall = createAdversarialInput(10, smallCounter);
    int smallSize = haveSameHashesSmall.size();

    CallsCounter largeCounter = new CallsCounter();
    List<CountsHashCodeAndEquals> haveSameHashesLarge = createAdversarialInput(15, largeCounter);
    int largeSize = haveSameHashesLarge.size();

    for (Map.Entry<String, QueryOp<T>> query : queries.entrySet()) {
      for (Map.Entry<String, Construction<T>> pathway : constructions.entrySet()) {
        long worstSmallOps =
            getWorstCaseOps(
                smallCounter, haveSameHashesSmall, query.getValue(), pathway.getValue());
        long worstLargeOps =
            getWorstCaseOps(
                largeCounter, haveSameHashesLarge, query.getValue(), pathway.getValue());

        double ratio = (double) worstLargeOps / worstSmallOps;
        // allow up to 2x wobble in the constant factors
        double limit = 2 * LOG_N.applyAsDouble(largeSize) / LOG_N.applyAsDouble(smallSize);
        Assert.assertTrue(
            String.format(
                "%s on %s: ratio of equals/hashCode/compareTo operations to query with %s entries"
                    + " versus %s entries was %s (%s vs %s ops), expected at most %s",
                query.getKey(),
                pathway.getKey(),
                largeSize,
                smallSize,
                ratio,
                worstLargeOps,
                worstSmallOps,
                limit),
            ratio <= limit);
      }
    }
  }

  private static <T> long getWorstCaseOps(
      CallsCounter counter,
      List<CountsHashCodeAndEquals> haveSameHashes,
      QueryOp<T> query,
      Construction<T> pathway) {
    T collection = pathway.create(haveSameHashes);
    long worstOps = 0;
    for (Object o : haveSameHashes) {
      counter.zero();
      query.apply(collection, o);
      worstOps = Math.max(worstOps, counter.total());
    }
    return worstOps;
  }

  private static Map<String, Construction<BiMap<Object, Object>>> hashBiMapConstructions() {
    return ImmutableMap.<String, Construction<BiMap<Object, Object>>>builder()
        .put(
            "HashBiMap.put(key)",
            keys -> {
              BiMap<Object, Object> biMap = HashBiMap.create();
              for (Object key : keys) {
                biMap.put(key, new Object());
              }
              return biMap;
            })
        .put(
            "HashBiMap.put(value)",
            values -> {
              BiMap<Object, Object> biMap = HashBiMap.create();
              for (Object value : values) {
                biMap.put(new Object(), value);
              }
              return biMap;
            })
        .put(
            "HashBiMap.put(keyAndValue)",
            keysAndValues -> {
              BiMap<Object, Object> biMap = HashBiMap.create();
              for (Object keyAndValue : keysAndValues) {
                biMap.put(keyAndValue, keyAndValue);
              }
              return biMap;
            })
        .put(
            "HashBiMap.replaceAll",
            values -> {
              BiMap<Object, Object> biMap = HashBiMap.create();
              for (int i = 0; i < values.size(); i++) {
                biMap.put(new Object(), new Object());
              }
              Iterator<?> valuesIterator = values.iterator();
              biMap.replaceAll((k, v) -> valuesIterator.next());
              return biMap;
            })
        .put(
            "HashBiMap.inverse.replaceAll",
            keys -> {
              BiMap<Object, Object> biMap = HashBiMap.create();
              for (int i = 0; i < keys.size(); i++) {
                biMap.put(new Object(), new Object());
              }
              Iterator<?> keysIterator = keys.iterator();
              biMap.inverse().replaceAll((v, k) -> keysIterator.next());
              return biMap;
            })
        .put(
            "HashBiMap.entrySet.setValue",
            values -> {
              BiMap<Object, Object> biMap = HashBiMap.create();
              for (int i = 0; i < values.size(); i++) {
                biMap.put(new Object(), new Object());
              }
              Iterator<?> valuesIterator = values.iterator();
              for (Map.Entry<Object, Object> entry : biMap.entrySet()) {
                entry.setValue(valuesIterator.next());
              }
              return biMap;
            })
        .put(
            "HashBiMap.inverse.entrySet.setValue",
            keys -> {
              BiMap<Object, Object> biMap = HashBiMap.create();
              for (int i = 0; i < keys.size(); i++) {
                biMap.put(new Object(), new Object());
              }
              Iterator<?> keysIterator = keys.iterator();
              for (Map.Entry<Object, Object> entry : biMap.inverse().entrySet()) {
                entry.setValue(keysIterator.next());
              }
              return biMap;
            })
        .build();
  }

  private static Map<String, QueryOp<BiMap<Object, Object>>> hashBiMapQueries() {
    return ImmutableMap.<String, QueryOp<BiMap<Object, Object>>>builder()
        .put(
            "BiMap.get",
            (biMap, key) -> {
              Object unused = biMap.get(key);
            })
        .put(
            "BiMap.inverse.get",
            (biMap, value) -> {
              Object unused = biMap.inverse().get(value);
            })
        .build();
  }

  private static Map<String, Construction<SetMultimap<Object, Object>>>
      linkedHashMultimapConstructions() {
    return ImmutableMap.<String, Construction<SetMultimap<Object, Object>>>builder()
        .put(
            "LinkedHashMultimap.put(key)",
            keys -> {
              SetMultimap<Object, Object> multimap = LinkedHashMultimap.create();
              for (Object key : keys) {
                multimap.put(key, new Object());
              }
              return multimap;
            })
        .put(
            "LinkedHashMultimap.put(value)",
            values -> {
              SetMultimap<Object, Object> multimap = LinkedHashMultimap.create();
              for (Object value : values) {
                multimap.put("key", value);
              }
              return multimap;
            })
        .build();
  }

  private static Map<String, QueryOp<SetMultimap<Object, Object>>> linkedHashMultimapQueries() {
    return ImmutableMap.<String, QueryOp<SetMultimap<Object, Object>>>builder()
        .put(
            "SetMultimap.containsKey",
            (multimap, key) -> {
              boolean unused = multimap.containsKey(key);
            })
        .put(
            "SetMultimap.get.contains",
            (multimap, value) -> {
              boolean unused = multimap.get("key").contains(value);
            })
        .build();
  }

  @Test
  public void hashBiMapResistsHashFloodingInConstruction() {
    assertResistsHashFloodingInConstruction(hashBiMapConstructions(), N_LOG_N);
  }

  @Test
  public void hashBiMapResistsHashFloodingOnQuery() {
    assertResistsHashFloodingOnQuery(hashBiMapConstructions(), hashBiMapQueries());
  }

  @Test
  public void linkedHashMultimapResistsHashFloodingInConstruction() {
    assertResistsHashFloodingInConstruction(linkedHashMultimapConstructions(), N_LOG_N);
  }

  @Test
  public void linkedHashMultimapResistsHashFloodingOnQuery() {
    assertResistsHashFloodingOnQuery(
        linkedHashMultimapConstructions(), linkedHashMultimapQueries());
  }
}

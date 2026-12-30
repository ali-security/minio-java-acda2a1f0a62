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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.junit.Assert;
import org.junit.Test;
import org.xerial.snappy.Snappy;
import org.xerial.snappy.SnappyError;
import org.xerial.snappy.SnappyErrorCode;
import org.xerial.snappy.SnappyInputStream;
import org.xerial.snappy.SnappyOutputStream;

/**
 * Ported from snappy-java SnappyBoundsCheckTest (xerial/snappy-java@2d7ca71): typed array ranges
 * and compressed sizes must be validated before they reach the native code.
 */
public class SnappyBoundsCheckTest {
  private static byte[] compressedInts(int count) throws Exception {
    ByteArrayOutputStream compressed = new ByteArrayOutputStream();
    SnappyOutputStream out = new SnappyOutputStream(compressed);
    out.write(new int[count]);
    out.close();
    return compressed.toByteArray();
  }

  // https://github.com/xerial/snappy-java/issues/671
  @Test
  public void maxCompressedLengthOverflow() throws Exception {
    // 32 + n + n / 6 is Integer.MAX_VALUE for n = 1840700242
    Assert.assertEquals(Integer.MAX_VALUE, Snappy.maxCompressedLength(1840700242));
    try {
      Snappy.maxCompressedLength(1840700243);
      Assert.fail("expected SnappyError");
    } catch (SnappyError e) {
      Assert.assertEquals(SnappyErrorCode.TOO_LARGE_INPUT, e.errorCode);
    }
  }

  @Test(expected = IllegalArgumentException.class)
  public void maxCompressedLengthOfNegativeSize() throws Exception {
    Snappy.maxCompressedLength(-1);
  }

  @Test(expected = IllegalArgumentException.class)
  public void arrayCopyOutOfRange() throws Exception {
    Snappy.arrayCopy(new int[4], 0, 17, new byte[100], 0);
  }

  // https://github.com/xerial/snappy-java/issues/513
  @Test(expected = IllegalArgumentException.class)
  public void outputStreamRawWriteOutOfRange() throws Exception {
    SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
    out.rawWrite(new int[4], 0, 1024);
  }

  @Test(expected = IndexOutOfBoundsException.class)
  public void outputStreamWriteTypedArrayOutOfRange() throws Exception {
    SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
    out.write(new long[4], 2, 3);
  }

  @Test(expected = SnappyError.class)
  public void elementRangeWithOverflowingByteSize() throws Throwable {
    // a long[] range whose byte offset overflows int; called directly to avoid allocating a 2GB
    // array. Snappy.checkElementRange is package-private, so it is invoked reflectively.
    Method checkElementRange =
        Snappy.class.getDeclaredMethod(
            "checkElementRange", int.class, int.class, int.class, int.class);
    checkElementRange.setAccessible(true);
    int length = Integer.MAX_VALUE / 8 + 2;
    try {
      checkElementRange.invoke(null, length, length - 1, 1, 8);
    } catch (InvocationTargetException e) {
      throw e.getCause();
    }
  }

  @Test(expected = IndexOutOfBoundsException.class)
  public void outputStreamWriteBytesOutOfRange() throws Exception {
    SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
    out.write(new byte[10], 5, 10);
  }

  @Test(expected = IndexOutOfBoundsException.class)
  public void inputStreamReadTypedArrayOutOfRange() throws Exception {
    SnappyInputStream in = new SnappyInputStream(new ByteArrayInputStream(compressedInts(100)));
    in.read(new int[10], 5, 10);
  }

  @Test(expected = IllegalArgumentException.class)
  public void inputStreamRawReadOutOfRange() throws Exception {
    SnappyInputStream in = new SnappyInputStream(new ByteArrayInputStream(compressedInts(100)));
    in.rawRead(new int[10], 0, 400);
  }

  // Every typed write(T[], off, len) variant must reject an element range outside the array,
  // including an offset whose byte offset (off * elementSize) wraps around to a valid int.
  @Test
  public void outputStreamWriteEveryTypedArrayOutOfRange() throws Exception {
    SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
    int[][] ranges = {{2, 3}, {-1, 2}, {0, -1}, {5, 0}};
    for (int[] r : ranges) {
      try {
        out.write(new long[4], r[0], r[1]);
        Assert.fail("long[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        out.write(new double[4], r[0], r[1]);
        Assert.fail("double[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        out.write(new float[4], r[0], r[1]);
        Assert.fail("float[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        out.write(new int[4], r[0], r[1]);
        Assert.fail("int[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        out.write(new short[4], r[0], r[1]);
        Assert.fail("short[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        out.write(new byte[4], r[0], r[1]);
        Assert.fail("byte[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
    }
    try {
      // (1 << 29) * 8 wraps to byte offset 0
      out.write(new long[4], 1 << 29, 1);
      Assert.fail("long[] offset wrapping to byte offset 0");
    } catch (IndexOutOfBoundsException e) {
      // expected
    }
    try {
      // (1 << 30) * 4 wraps to byte offset 0
      out.write(new int[4], 1 << 30, 1);
      Assert.fail("int[] offset wrapping to byte offset 0");
    } catch (IndexOutOfBoundsException e) {
      // expected
    }
  }

  // Every typed read(T[], off, len) variant must reject an element range outside the array,
  // including an offset whose byte offset (off * elementSize) wraps around to a valid int.
  @Test
  public void inputStreamReadEveryTypedArrayOutOfRange() throws Exception {
    SnappyInputStream in = new SnappyInputStream(new ByteArrayInputStream(compressedInts(100)));
    int[][] ranges = {{5, 10}, {-1, 2}, {0, -1}, {11, 0}};
    for (int[] r : ranges) {
      try {
        in.read(new long[10], r[0], r[1]);
        Assert.fail("long[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        in.read(new double[10], r[0], r[1]);
        Assert.fail("double[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        in.read(new float[10], r[0], r[1]);
        Assert.fail("float[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        in.read(new int[10], r[0], r[1]);
        Assert.fail("int[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        in.read(new short[10], r[0], r[1]);
        Assert.fail("short[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
      try {
        in.read(new byte[10], r[0], r[1]);
        Assert.fail("byte[] range " + r[0] + "," + r[1]);
      } catch (IndexOutOfBoundsException e) {
        // expected
      }
    }
    try {
      // (1 << 29) * 8 wraps to byte offset 0
      in.read(new long[10], 1 << 29, 1);
      Assert.fail("long[] offset wrapping to byte offset 0");
    } catch (IndexOutOfBoundsException e) {
      // expected
    }
    try {
      // (1 << 30) * 4 wraps to byte offset 0
      in.read(new int[10], 1 << 30, 1);
      Assert.fail("int[] offset wrapping to byte offset 0");
    } catch (IndexOutOfBoundsException e) {
      // expected
    }
  }

  // rawCompress sizes its output buffer from maxCompressedLength, so a valid input still compresses
  // and an input range outside the array is rejected before the native call.
  @Test
  public void rawCompressRanges() throws Exception {
    byte[] input = new byte[1000];
    byte[] compressed = Snappy.rawCompress(input, input.length);
    Assert.assertTrue(compressed.length <= Snappy.maxCompressedLength(input.length));
    byte[] output = new byte[Snappy.maxCompressedLength(input.length)];
    int size = Snappy.rawCompress(input, 0, input.length, output, 0);
    Assert.assertEquals(compressed.length, size);
    try {
      Snappy.rawCompress(new int[4], 17);
      Assert.fail("expected IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      // expected
    }
    try {
      Snappy.rawCompress(input, 0, input.length, new byte[10], 0);
      Assert.fail("expected IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      // expected
    }
  }
}

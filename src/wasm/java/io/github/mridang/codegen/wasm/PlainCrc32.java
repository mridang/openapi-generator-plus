package io.github.mridang.codegen.wasm;

import com.oracle.svm.core.annotate.Alias;
import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import java.util.zip.CRC32;

/**
 * A CRC-32 in plain Java. The JVM computes it in native code, which the WebAssembly backend of GraalVM 25 does not
 * have. The time zones of the Java class library are read with one, so without it {@code SimpleDateFormat} fails,
 * swagger-models takes the failure for a wrong date, and the examples of {@code format: date} go missing.
 */
final class PlainCrc32 {

    private static final int POLYNOMIAL = 0xEDB88320;

    private PlainCrc32() {
    }

    /**
     * Adds bytes to a checksum.
     *
     * @param crc the checksum so far
     * @param bytes the bytes
     * @param from the first one to add
     * @param length how many to add
     * @return the new checksum
     */
    static int update(int crc, byte[] bytes, int from, int length) {
        int value = ~crc;
        for (int i = from; i < from + length; i++) {
            value ^= bytes[i] & 0xFF;
            for (int bit = 0; bit < 8; bit++) {
                value = (value >>> 1) ^ (POLYNOMIAL & -(value & 1));
            }
        }
        return ~value;
    }
}

/** Computes the checksum with {@link PlainCrc32}. */
@TargetClass(CRC32.class)
final class TargetCrc32 {

    @Alias private int crc;

    @Substitute
    public void update(int value) {
        crc = PlainCrc32.update(crc, new byte[] {(byte) value}, 0, 1);
    }

    @Substitute
    public void update(byte[] bytes, int from, int length) {
        crc = PlainCrc32.update(crc, bytes, from, length);
    }
}

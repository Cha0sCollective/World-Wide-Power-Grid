package offline;

import org.junit.jupiter.api.Test;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ReadOnlyBufferException;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OrderedTrialBuffersTest {
    private static final int ROWS = 5;
    private static final int[] EMPTY = {};

    private static OwnedPointEngine model() {
        var wire = new OwnedPointEngine.WireSeed(
                new int[]{2, 2, 1}, new int[]{3, 3, 4}, new boolean[]{false, true, true}, 0, 0, 0);
        var transistor = new OwnedPointEngine.Point(true, new double[]{1e16, -1e16, 1, 0, 0},
                EMPTY, EMPTY, new int[]{0, 1, 2, 3, 4}, new int[]{2, 2, 2}, new int[]{0, 1, 2},
                0, 0, Collections.nCopies(5, wire), ROWS);
        var diode = new OwnedPointEngine.Point(false, new double[]{3, 0, 0}, EMPTY, EMPTY, EMPTY,
                new int[]{2, 4}, new int[]{0, 0}, 1, 2, List.of(wire), ROWS);
        return new OwnedPointEngine(ROWS, List.of(transistor, diode));
    }

    @Test void emitsOrderedRowColumnValueCommandsInEitherByteOrder() {
        try (var model = model()) {
            for (var order : List.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
                var actual = ByteBuffer.allocate(1 + 16 * 3).order(order);
                var expected = ByteBuffer.allocate(actual.capacity()).order(order);
                actual.position(1);
                expected.position(1);
                model.points[0].wires[0].stamp(0.125, actual, model);
                expected.putInt(2).putInt(3).putDouble(0.125);
                expected.putInt(2).putInt(3).putDouble(-0.125);
                expected.putInt(1).putInt(4).putDouble(-0.125);
                assertEquals(expected.position(), actual.position());
                assertArrayEquals(expected.array(), actual.array());
            }
        }
    }

    @Test void accumulatesCurrentOnSharedRowsInDeviceAndTerminalOrder() {
        try (var model = model()) {
            var bytes = ByteBuffer.allocateDirect(ROWS * Double.BYTES).order(ByteOrder.nativeOrder());
            var values = bytes.asDoubleBuffer();
            values.put(0, -0.0);
            values.put(2, 1);
            values.put(4, 10);
            bytes.position(2).limit(5);
            model.residualNative(bytes);
            // Row 2 sees 1 - 1e16 - (-1e16) - 1 - 3. Combining contributions would lose the cancellation.
            assertEquals(-4.0, values.get(2));
            assertEquals(13.0, values.get(4));
            assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(values.get(0)));
            assertEquals(2, bytes.position());
            assertEquals(5, bytes.limit());
        }
    }

    @Test void refusesIncompleteOrReadOnlyCurrentBuffersBeforeWriting() {
        try (var model = model()) {
            var truncated = ByteBuffer.allocate(ROWS * Double.BYTES - 1);
            var full = ByteBuffer.allocate(ROWS * Double.BYTES);
            byte[] before = truncated.array().clone();
            assertThrows(BufferUnderflowException.class, () -> model.residualNative(truncated));
            assertArrayEquals(before, truncated.array());
            assertThrows(BufferUnderflowException.class, () -> model.residualNative(truncated.asReadOnlyBuffer()));
            assertThrows(ReadOnlyBufferException.class, () -> model.residualNative(full.asReadOnlyBuffer()));
            assertArrayEquals(new byte[full.capacity()], full.array());
        }
    }
}

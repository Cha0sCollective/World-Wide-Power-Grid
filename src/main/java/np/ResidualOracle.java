package np;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import java.util.function.Consumer;

/** Diagnostic only: compare original and numerical callbacks on the same native bytes. */
public final class ResidualOracle {
    private final long owner = Thread.currentThread().threadId();
    // Both snapshots resize atomically; a failed allocation cannot leave a partial pair.
    private byte[] scratch = new byte[0];
    private boolean active;

    private record Cursor(int position, int limit, ByteOrder order) {
        static Cursor capture(ByteBuffer buffer) {
            return new Cursor(buffer.position(), buffer.limit(), buffer.order());
        }
        void restore(ByteBuffer buffer) {
            buffer.limit(buffer.capacity()).position(position).limit(limit).order(order);
        }
        boolean matches(ByteBuffer buffer) {
            return position == buffer.position() && limit == buffer.limit() && order == buffer.order();
        }
    }

    private static void copyOut(ByteBuffer buffer, byte[] target, int offset) {
        buffer.duplicate().clear().get(target, offset, buffer.capacity());
    }
    private static void restore(ByteBuffer buffer, byte[] bytes, int offset, Cursor cursor) {
        buffer.duplicate().clear().put(bytes, offset, buffer.capacity());
        cursor.restore(buffer);
    }

    public void compare(ByteBuffer buffer, Runnable original, Consumer<ByteBuffer> numerical) {
        Objects.requireNonNull(buffer); Objects.requireNonNull(original); Objects.requireNonNull(numerical);
        if (Thread.currentThread().threadId() != owner) throw new IllegalStateException("Wrong residual oracle owner");
        if (active) throw new IllegalStateException("Reentrant residual oracle");
        if (!buffer.isDirect() || buffer.isReadOnly() || buffer.capacity() == 0 || buffer.capacity() % 8 != 0)
            throw new IllegalArgumentException("Expected a writable native residual vector");
        int size = buffer.capacity(), required = Math.multiplyExact(size, 2);
        if (scratch.length != required) scratch = new byte[required];
        Cursor input = Cursor.capture(buffer);
        copyOut(buffer, scratch, 0);
        active = true;
        try {
            try {
                original.run();
            } catch (RuntimeException | Error failure) {
                restore(buffer, scratch, 0, input);
                throw failure;
            }
            Cursor output = Cursor.capture(buffer);
            copyOut(buffer, scratch, size);
            restore(buffer, scratch, 0, input);
            try {
                numerical.accept(buffer);
                if (!output.matches(buffer)) throw new IllegalStateException("Point oracle residual cursor differs");
                ByteBuffer actual = buffer.duplicate().clear();
                for (int i = 0; i < size; i++) {
                    if (actual.get(i) != scratch[size + i])
                        throw new IllegalStateException("Point oracle residual byte differs at " + i + " (row " + i / 8 + ")");
                }
            } catch (RuntimeException | Error failure) {
                // A diagnostic failure cannot leave a partially compared trial in native memory.
                restore(buffer, scratch, size, output);
                throw failure;
            }
        } finally {
            active = false;
        }
    }
}

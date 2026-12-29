package np;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import offline.NativePointOwner;
import org.patryk3211.powergrid.electricity.sim.solver.NativeMNA;
import org.cha0scollective.wwpg.bridge.NativeBootstrap;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.solver.JavaMNA;

/** One bounded proposal within the existing iteration allowance. Never decides convergence. */
public final class LateTrial {
    public static final int ITERATION = 128;
    private LateTrial() {}

    // Both pinned native builds expose this pair. Only the live solver can issue a trial.
    private static native int checkpoint(NativeMNA owner, double[] initial);
    private static native boolean debit(NativeMNA owner, int spent, boolean offered);

    public static void offerNative(NativeMNA owner, ByteBuffer state, NativePointOwner packed) {
        ElectricalNetwork net = owner.network;
        var scope = PointScope.scheduledOwner(net);
        int rows = net.size();
        if (scope == null || PointScope.ORACLE || !NativeBootstrap.isSupportedPlatform()
                || rows <= 0 || rows > LateDirection.MAX_ROWS || net.innerHooks.isEmpty()
                || !state.isDirect() || state.isReadOnly() || state.capacity() != rows * Double.BYTES
                || !(net instanceof ElectricalNetworkAccessor pg) || pg.wwpg$solver() != owner) return;
        // Unsupported hooks retain their normal PG privileges, including the
        // ability to change the trial. Never enroll them in the native protocol.
        var input = LateInputs.read(net);
        if (input == null || packed != null && !packed.canSeed(input.transistors())) return;
        double[] start = new double[rows];
        int budget = checkpoint(owner, start);
        if (budget == 0) return;
        var result = LateDirection.solve(input.linear(), input.rhs(), start, input.parts(), budget);
        var x = result.point();
        if (!debit(owner, result.spent(), x != null)) throw new IllegalStateException("Lost native trial");
        scope.recordLate(result.spent(), x != null);
        if (x == null) return;

        // Pinned models only. This callback owns the buffer until it returns.
        var target = state.duplicate().clear().order(ByteOrder.nativeOrder()).asDoubleBuffer();
        if (packed == null) input.seed(x);
        else packed.seed(input.transistors(), x);
        target.put(x);
    }

    public static double[] startJava(JavaMNA owner, double[] start, double[] state, int rows) {
        ElectricalNetwork net = owner.network;
        var scope = PointScope.scheduledOwner(net);
        if (scope == null) return null;
        if (PointScope.ORACLE || rows < 1 || rows > LateDirection.MAX_ROWS || net.innerHooks.isEmpty()
                || net.innerHooks.size() > LateDirection.MAX_DEVICES || net.size() != rows) return null;
        if (start == null || start.length != rows) start = new double[rows];
        System.arraycopy(state, 0, start, 0, rows);
        return start;
    }

    public record Attempt(int spent, boolean offered) {}

    public static Attempt offerJava(JavaMNA owner, int limit, double[] start, double[] state) {
        ElectricalNetwork net = owner.network;
        var scope = PointScope.scheduledOwner(net);
        if (scope == null || limit <= ITERATION + 2 || start == null || start.length != net.size()
                || !(net instanceof ElectricalNetworkAccessor pg) || pg.wwpg$solver() != owner) return null;
        var input = LateInputs.read(net);
        if (input == null) return null;
        int budget = Math.min(67, limit - ITERATION - 2);
        var result = LateDirection.solve(input.linear(), input.rhs(), start, input.parts(), budget);
        var x = result.point();
        scope.recordLate(result.spent(), x != null);
        if (x != null) {
            System.arraycopy(x, 0, state, 0, x.length);
            input.seed(x);
        }
        return new Attempt(result.spent(), x != null);
    }
}

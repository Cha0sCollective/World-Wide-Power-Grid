package np;

import java.util.List;
import org.patryk3211.powergrid.electricity.sim.special.PNJunctionWire;

/**
 * Private, bounded proposal for an already validated transistor network. The linear
 * block excludes the five stamps of each transistor. RHS includes the original
 * source and history terms. Only the caller can accept and publish the result.
 */
final class LateDirection {
    record Device(int c, int b, int e, double saturation, double resistance,
                  double forward, double reverse, int sign) {
        boolean valid(int n) {
            return c >= 0 && c < n && b >= 0 && b < n && e >= 0 && e < n
                    && c != b && c != e && b != e && (sign == 1 || sign == -1)
                    && forward > 0 && forward <= 1 && reverse >= .5 && reverse <= 1
                    && saturation > 0 && resistance > 0
                    && Double.isFinite(Math.log(saturation * resistance / VT))
                    && Double.isFinite(criticalVoltage());
        }

        double criticalVoltage() {
            return VT * Math.log(VT / (Math.sqrt(2.) * saturation));
        }
    }

    /** A null point declines the handoff. Always charge spent, including failed factorizations. */
    record Result(double[] point, int spent, double norm) {}

    static final int MAX_ROWS = 128;
    static final int MAX_DEVICES = 64;
    private static final double VT = .025;
    private static final double INITIAL = .003;
    private static final double TARGET = 5e-9;
    private static final double STATE_LIMIT = 1e4;

    private final int n;
    private final double[][] linear, jacobian;
    private final double[] rhs, x, delta;
    private final List<Device> parts;

    private LateDirection(double[][] linear, double[] rhs, double[] start, List<Device> parts) {
        this.linear = linear;
        this.rhs = rhs;
        this.parts = parts;
        n = start.length;
        x = start.clone();
        jacobian = new double[n][n];
        delta = new double[n];
    }

    static Result solve(double[][] linear, double[] rhs, double[] start, List<Device> parts, int budget) {
        if (budget <= 0 || linear == null || rhs == null || start == null || parts == null
                || start.length == 0 || start.length > MAX_ROWS || parts.isEmpty() || parts.size() > MAX_DEVICES
                || linear.length != start.length || rhs.length != start.length)
            return new Result(null, 0, Double.POSITIVE_INFINITY);
        for (int i = 0; i < start.length; i++) {
            if (linear[i] == null || linear[i].length != start.length || !Double.isFinite(rhs[i])
                    || !(Math.abs(start[i]) < STATE_LIMIT))
                return new Result(null, 0, Double.POSITIVE_INFINITY);
        }
        for (Device p : parts)
            if (p == null || !p.valid(start.length)) return new Result(null, 0, Double.POSITIVE_INFINITY);
        return new LateDirection(linear, rhs, start, parts).search(budget);
    }

    private Result search(int budget) {
        double g = INITIAL;
        int spent = 0;
        double norm = Double.POSITIVE_INFINITY;
        while (true) {
            norm = assemble(g);
            if (!Double.isFinite(norm)) break;
            if (norm < 1e-6 && g != 0) {
                g = 0;
                norm = assemble(0);
                if (!Double.isFinite(norm)) break;
            }
            if (norm < TARGET) return new Result(x, spent, norm);

            // Check the point reached by the last allowed factor before stopping.
            // Never start another direction when its cost would exceed the limit.
            if (spent >= budget) break;
            ++spent;
            if (!factorAndSolve()) break;
            double f = 0;
            for (Device p : parts) {
                double vc = p.criticalVoltage();
                f = Math.max(f, p.sign * (delta[p.b] - delta[p.e]) / Math.max(.05, vc - p.sign * (x[p.b] - x[p.e])));
                f = Math.max(f, p.sign * (delta[p.b] - delta[p.c]) / Math.max(.05, vc - p.sign * (x[p.b] - x[p.c])));
            }
            if (!Double.isFinite(f)) break;
            if (f > 1 && g > 0 && g < 4 * INITIAL) {
                g = Math.min(4 * INITIAL, g * 2);
                continue;
            }
            if (f < .3 && g > 0) g = Math.max(.5 * g, .5 * INITIAL * Math.min(1., norm / .001));
            double alpha = 1. / Math.max(1., f);
            for (int i = 0; i < n; i++) {
                x[i] += delta[i] * alpha;
                if (!(Math.abs(x[i]) < STATE_LIMIT)) return new Result(null, spent, norm);
            }
        }
        return new Result(null, spent, norm);
    }

    /** Rebuild the direction matrix. The residual always uses the unmodified PG current law. */
    private double assemble(double penalty) {
        for (int i = 0; i < n; i++) {
            double value = rhs[i];
            for (int k = 0; k < n; k++) value -= linear[i][k] * x[k];
            delta[i] = value;
            System.arraycopy(linear[i], 0, jacobian[i], 0, n);
        }
        for (Device p : parts) {
            int c = p.c, b = p.b, e = p.e;
            double vbe = x[b] - x[e], vbc = x[b] - x[c];
            double z = Math.log(p.saturation * p.resistance / VT);
            double wbe = PNJunctionWire.WrightOmega4(z + (p.saturation * p.resistance + p.sign * vbe) / VT);
            double wbc = PNJunctionWire.WrightOmega4(z + (p.saturation * p.resistance + p.sign * vbc) / VT);
            double ebe = p.sign * (VT * wbe / p.resistance - p.saturation);
            double ebc = p.sign * (VT * wbc / p.resistance - p.saturation);
            double ge = Math.max(1e-8, wbe / (p.resistance * (1 + wbe)));
            double gc = Math.max(1e-8, wbc / (p.resistance * (1 + wbc)));
            double ic = ebe * p.forward - ebc, ie = ebc * p.reverse - ebe;
            double leak = NominalBjt.LEAKAGE_SIEMENS * (x[c] - x[e]);
            delta[c] -= ic + leak;
            delta[b] -= -ic - ie;
            delta[e] -= ie - leak;

            jacobian[c][c] += gc;
            jacobian[c][b] += ge * p.forward - gc;
            jacobian[c][e] -= ge * p.forward;
            jacobian[e][c] -= gc * p.reverse;
            jacobian[e][b] += gc * p.reverse - ge;
            jacobian[e][e] += ge;
            jacobian[b][c] -= gc * (1 - p.reverse);
            jacobian[b][b] += gc * (1 - p.reverse) + ge * (1 - p.forward);
            jacobian[b][e] -= ge * (1 - p.forward);
            stamp(b, e, penalty);
            stamp(c, e, NominalBjt.LEAKAGE_SIEMENS + penalty);
        }
        double norm = 0;
        for (double d : delta) norm = Math.max(norm, Math.abs(d));
        return norm;
    }

    private void stamp(int a, int b, double g) {
        jacobian[a][a] += g;
        jacobian[b][b] += g;
        jacobian[b][a] -= g;
        jacobian[a][b] -= g;
    }

    /** Partial pivoting in private storage. The next assembly overwrites every row. */
    private boolean factorAndSolve() {
        for (int k = 0; k < n; k++) {
            int pivot = k;
            for (int i = k + 1; i < n; i++)
                if (Math.abs(jacobian[i][k]) > Math.abs(jacobian[pivot][k])) pivot = i;
            if (jacobian[pivot][k] == 0 || !Double.isFinite(jacobian[pivot][k])) return false;
            if (pivot != k) {
                double[] row = jacobian[k];
                jacobian[k] = jacobian[pivot];
                jacobian[pivot] = row;
                double value = delta[k];
                delta[k] = delta[pivot];
                delta[pivot] = value;
            }
            for (int i = k + 1; i < n; i++) {
                if (jacobian[i][k] == 0) continue;
                double scale = jacobian[i][k] / jacobian[k][k];
                for (int j = k + 1; j < n; j++) jacobian[i][j] -= jacobian[k][j] * scale;
                delta[i] -= delta[k] * scale;
            }
        }
        for (int i = n - 1; i >= 0; i--) {
            for (int k = i + 1; k < n; k++) delta[i] -= jacobian[i][k] * delta[k];
            delta[i] /= jacobian[i][i];
            if (!Double.isFinite(delta[i])) return false;
        }
        return true;
    }
}

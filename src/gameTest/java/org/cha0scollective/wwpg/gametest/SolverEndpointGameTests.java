package org.cha0scollective.wwpg.gametest;

import java.util.List;
import java.util.Locale;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import np.PointScope;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.cha0scollective.wwpg.mixin.PgSolverStateAccessor;
import org.patryk3211.powergrid.config.CSolver;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.CurrentSourceWire;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.solver.IMNA;
import org.patryk3211.powergrid.electricity.sim.solver.IResidualAdder;
import org.patryk3211.powergrid.electricity.sim.solver.ISolverHook;

/** A private one-node PG network with a known electrical equation. */
@GameTestHolder("wwpg_coupled")
@PrefixGameTestTemplate(false)
public final class SolverEndpointGameTests {
    // Same defaults and float widening as PG 0.6.2 CSolver.
    private static final double ABS = 1e-7f, REL = 1e-14f, MIN = 1e-6f, ALPHA = .99f;
    private static final double G = 0x1p-20, K = 0x1p-4;

    // Source supplies I in parallel with G. The load adds k*V^2. Its tangent changes
    // the matrix by d(2*k*V), and contributes k*V^2 to the effective RHS.
    private static final class Row implements ISolverHook {
        final GameTestHelper h;
        final ElectricalNetwork network;
        final IMNA solver;
        final FloatingNode pin = new FloatingNode();
        final CurrentSourceWire source = new CurrentSourceWire(pin, null, G);
        double k, slope, intercept, last;
        int updates, residuals;
        boolean injectNaN;

        Row(GameTestHelper h, ElectricalNetwork network) {
            this.h = h;
            this.network = network;
            var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
            network.switchBackend(backend);
            solver = ((ElectricalNetworkAccessor) network).wwpg$solver();
            h.assertTrue(solver.type() == backend, "Requested solver unavailable");
            network.addNode(pin);
            network.addWire(source);
            network.innerHooks.add(this);
            solver.hooksChanged();
            network.prepare(1);
            h.assertTrue(!network.isDirty() && network.size() == 1 && pin.getIndex() == 0, "Bad test row");
        }

        @Override public List<IElectricNode> coupledNodes() { return List.of(pin); }

        @Override public void startIteration(int iteration) {
            last = value();
            double next = 2 * k * last;
            solver.jacobianAdd(0, 0, next - slope);
            slope = next;
            intercept = k * last * last;
            updates++;
        }

        @Override public void addResidual(IResidualAdder out) {
            out.add(0, injectNaN ? Double.NaN : -intercept);
            residuals++;
        }

        int credit() { return ((PgSolverStateAccessor) solver).wwpg$warmUpTicks(); }
        double value() { return solver.stateVector().get(0, 0); }
        double error(double v) { return Math.abs(G * v + k * v * v - source.getCurrent()); }

        void solve(String name, int cap, double alpha, double coefficient, double current) {
            k = coefficient;
            network.maxIterations = hasHooks -> cap;
            solver.setPrecision(ABS, REL, MIN, alpha);
            source.setCurrent(current);
            updates = residuals = 0;
            last = Double.NaN;
            try (var scope = PointScope.open(h.getLevel(), network)) {
                h.assertTrue(PointScope.scheduled(network), name + " missing audited server scope");
                network.singleTick();
            } finally {
                h.assertTrue(!PointScope.scheduled(network) && network.countUpdates, name + " leaked solve state");
            }
        }

        void accepted(String name) {
            double x = value();
            h.assertTrue(network.isConverged() && updates > 0 && residuals > 0
                    && Double.isFinite(x) && x == last && error(x) <= MIN,
                    name + " returned " + x + " V, last model " + last + " V, error " + error(x) + " A");
        }

        void linear(String name, int cap, double alpha) {
            solver.stateVector().set(0, 0, 0);
            solve(name, cap, alpha, 0, 4 * G);
            accepted(name);
            h.assertTrue(Math.abs(value() - 4) < 1e-9, name + " expected 4 V");
        }

        void recover(String name) {
            // Keep the live state, previous tangent, matrix and backend after failure.
            h.assertTrue(Double.isFinite(value()), name + " left nonfinite state");
            solve(name, 200, ALPHA, 0, 6 * G);
            accepted(name);
            h.assertTrue(Math.abs(value() - 6) < 1e-9, name + " expected 6 V");
        }

        void high(String name) {
            solver.stateVector().set(0, 0, 0);
            int before = credit();
            solve(name, 1, ALPHA, K, G);
            h.assertTrue(!network.isConverged() && credit() == before,
                    name + " accepted or consumed a warm-up step");
            h.assertTrue(updates >= 2 && residuals >= 2 && Double.isFinite(last) && error(last) > MIN,
                    name + " failed to exercise an out-of-tolerance trial");
        }

        void initialize() {
            // NativeMNA's Java state view only exists after entering its first solve.
            h.assertTrue(credit() == 1, "Initial warm-up missing");
            solve("initial", 200, ALPHA, 0, 0);
            h.assertTrue(!network.isConverged() && credit() == 0 && last == 0 && value() == 0,
                    "Initial numerical success did not hold publication");
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void solverGradesItsFinalTrialAndHoldsWarmup(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        try {
            var r = new Row(h, network);
            r.initialize();
            r.solver.stateVector().set(0, 0, .125);
            r.solve("stationary", 200, ALPHA, K, G / 8 + K / 64);
            r.accepted("stationary");
            h.assertTrue(r.value() == .125, "Stationary point moved");
            r.linear("cap low", 1, ALPHA);
            r.high("cap high");
            r.recover("recovery");
            r.solver.warmUp(1);
            r.high("warm high");
            r.solver.stateVector().set(0, 0, .125);
            r.solve("warm fixed", 200, ALPHA, K, G / 8 + K / 64);
            h.assertTrue(!network.isConverged() && r.credit() == 0 && r.last == .125 && r.value() == .125,
                    "Valid warm-up credit or hold lost");
            r.linear("post warm-up", 200, ALPHA);
        } finally {
            network.cleanup();
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void zeroIterationAndUndampedTrialsHaveDistinctMeaning(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        try {
            var r = new Row(h, network);
            r.initialize();
            r.linear("prior valid", 200, ALPHA);
            r.solve("zero iterations", 0, ALPHA, 0, 8 * G);
            h.assertTrue(!network.isConverged() && r.updates == 0 && r.residuals == 0
                    && Math.abs(r.value() - 4) < 1e-9, "Zero-work call reused acceptance or advanced the model");
            r.linear("undamped linear", 1, 0);
            r.solver.stateVector().set(0, 0, 0);
            r.solve("undamped nonlinear", 200, 0, K, G);
            r.accepted("undamped nonlinear");
            h.assertTrue(r.updates > 2 && r.value() > 0 && r.value() < .01,
                    "Undamped nonlinear trial skipped feedback");
        } finally {
            network.cleanup();
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void nonfiniteResidualInvalidatesAcceptanceAndRecovers(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        try {
            var r = new Row(h, network);
            r.initialize();
            r.linear("prior valid", 200, ALPHA);
            r.injectNaN = true;
            try {
                r.solve("nonfinite", 2, ALPHA, 0, 8 * G);
            } catch (IllegalStateException error) {
                String detail = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
                if (r.solver.type() == CSolver.SolverBackend.NATIVE
                        ? !detail.contains("info=-1004")
                        : !(detail.contains("nonfinite") || detail.contains("non-finite"))) throw error;
            } finally {
                r.injectNaN = false;
            }
            h.assertTrue(r.residuals > 0 && !network.isConverged() && r.credit() == 0,
                    "Invalid residual did not clear acceptance");
            r.recover("recovery on same owner");
        } finally {
            network.cleanup();
        }
        h.succeed();
    }
}

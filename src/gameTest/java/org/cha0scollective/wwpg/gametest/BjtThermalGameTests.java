package org.cha0scollective.wwpg.gametest;

import java.util.UUID;
import org.cha0scollective.wwpg.experimental.PlainWireBatch;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.solver.IOuterHook;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import np.PointScope;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.cha0scollective.wwpg.mixin.PgSolverStateAccessor;
import org.patryk3211.powergrid.circuits.thermal.ThermalBuilder;
import org.patryk3211.powergrid.config.CSolver;
import org.patryk3211.powergrid.electricity.base.ThermalBehaviour;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.patryk3211.powergrid.electricity.sim.special.SamplingWire;

@GameTestHolder("wwpg_coupled")
@PrefixGameTestTemplate(false)
public final class BjtThermalGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void failedTransistorTrialCannotHeatAfterSameTickRecovery(GameTestHelper h) {
        exercise(h, false); // Direct PG keeps its original power and waveform behavior.
        exercise(h, true);
        h.succeed();
    }

    private static void exercise(GameTestHelper h, boolean scheduled) {
        var net = new ElectricalNetwork(false);
        try {
            var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
            net.switchBackend(backend);
            var solver = ((ElectricalNetworkAccessor) net).wwpg$solver();
            h.assertTrue(solver.type() == backend, "Requested solver unavailable");
            var warm = (PgSolverStateAccessor) solver;
            var c = new FloatingNode();
            var b = new FloatingNode();
            var e = new FloatingNode();
            var vc = new VoltageSourceCoupling(c, null, 0f);
            var vb = new VoltageSourceCoupling(b, null, 0f);
            net.addNodes(c, b, e, vc, vb, new VoltageSourceCoupling(e, null, 0f));
            var q = new BJTWire(c, b, e, 5.47e-12, 20, .1, false);
            var probe = new SamplingWire(8, c, e);
            net.addWire(q);
            net.addWire(probe);
            net.setPrecision(1e-7f, 1e-14f, 1e-6f, .99f);

            // PG BJT component thermal parameters, with one continuous temperature history.
            float cooling = ThermalBehaviour.dissipationFactor(20, 125);
            var unit = new ThermalBuilder(new UUID(0, 1), 0).addHeatSource(q)
                    .setThermalMass(.01f).setMaxPower(20, 125).build();
            unit.setAmbientTemperature(20f);
            unit.setTemperature(20f);
            for (int failAt : new int[]{7, 15, -1}) {
                net.prepare(16);
                double heat = 0, measured = 0;
                for (int i = 0; i < 16; i++) {
                    String tag = (scheduled ? "scheduled" : "direct") + " rejection " + failAt + " step " + i;
                    boolean reject = i == failAt;
                    boolean startup = failAt == 7 && i == 0;
                    // The first Newton trial reaches the clamped voltages but still has the wrong junction current.
                    vc.setVoltage(reject ? 4 : 2 + i / 32.);
                    vb.setVoltage(reject ? .54 : .45);
                    net.maxIterations = hooks -> reject ? 1 : 200;
                    h.assertTrue(warm.wwpg$warmUpTicks() == (startup ? 1 : 0), tag + " warm-up state");
                    try (var scope = scheduled ? PointScope.open(h.getLevel(), net) : null) {
                        h.assertTrue(PointScope.scheduled(net) == scheduled, tag + " scope");
                        net.singleTick();
                    }
                    h.assertTrue(!PointScope.scheduled(net) && warm.wwpg$warmUpTicks() == 0
                            && net.isConverged() == (!startup && !reject), tag + " wrong solver outcome");
                    h.assertTrue(Math.abs(probe.samples[i] - vc.getVoltage()) < 1e-10, tag + " waveform shifted");
                    h.assertTrue(q.internalPower() > (reject ? .02 : .0001), tag + " missing powered trial");
                    if (!scheduled || !reject) {
                        heat += q.internalPower() / 16;
                        measured += probe.internalPower() / 16;
                    }
                    h.assertTrue(q.power() == heat && probe.power() == measured,
                            tag + " transistor " + q.power() + " vs " + heat + " W, probe " + probe.power() + " vs " + measured + " W");
                }
                // PG withholds the whole thermal tick when the final substep is unavailable.
                float prior = unit.getTemperature();
                float power = -cooling * (prior - 20f);
                power += heat;
                float expected = failAt == 15 ? prior : prior + power / 20f / .01f;
                unit.tick(1f);
                h.assertTrue(unit.getTemperature() == expected, "ThermalUnit after rejection " + failAt
                        + " was " + unit.getTemperature() + " C, expected " + expected + " C");
            }
        } finally {
            net.cleanup();
        }
    }

    // A callback after the solver is allowed to change state. The original decision
    // must still belong to the outer substep, even across a second solve on the same net.
    private static final class Source extends VoltageSourceCoupling implements IOuterHook {
        Runnable action;
        Source(FloatingNode node) { super(node, null, 0f, 4f); }
        @Override public void postUpperSolve() {
            var pending = action;
            action = null;
            if (pending != null) pending.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void rejectedPowerCannotReenterThroughBatchOrNestedSolve(GameTestHelper h) {
        var net = new ElectricalNetwork(false);
        try {
            var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
            net.switchBackend(backend);
            var solver = ((ElectricalNetworkAccessor) net).wwpg$solver();
            h.assertTrue(solver.type() == backend, "Requested solver unavailable");
            var a = new FloatingNode();
            var source = new Source(a);
            net.addNodes(a, source);
            var wire = new ElectricWire(8, a, null);
            net.addWire(wire);
            var stats = (PlainWireBatch.NetworkAccess) net;
            long expectedBatch = PlainWireBatch.ENABLED ? 1 : 0;
            net.prepare(16);
            try (var scope = PointScope.open(h.getLevel(), net)) {
                net.singleTick(); // numerical success during warm-up
                net.singleTick();
                h.assertTrue(wire.power() == .25 && stats.wwpg$batchedSteps() == expectedBatch, "Expected two 2 W samples");
                net.maxIterations = hooks -> 0;
                source.action = () -> {
                    h.assertTrue(!net.isConverged(), "Expected zero-budget rejection");
                    solver.zeroState();
                    solver.stateVector().set(a.getIndex(), 0, 4);
                    h.assertTrue(net.isConverged() && wire.internalPower() == 2, "Probe did not restore voltage");
                };
                net.singleTick();
                h.assertTrue(wire.power() == .25 && stats.wwpg$batchedSteps() == expectedBatch,
                        "Upper callback reintroduced rejected power via batch: " + wire.power());
                source.action = () -> {
                    h.assertTrue(!net.isConverged(), "Expected rejection before nested solve");
                    net.maxIterations = hooks -> 200;
                    net.singleTick();
                    h.assertTrue(net.isConverged() && wire.power() == .375, "Nested live solve lost its sample");
                };
                net.singleTick();
                h.assertTrue(wire.power() == .375 && stats.wwpg$batchedSteps() == 2 * expectedBatch,
                        "Outer rejected contribution counted again: " + wire.power());
                net.singleTick();
                h.assertTrue(wire.power() == .5 && stats.wwpg$batchedSteps() == 3 * expectedBatch, "Next tick did not recover");
                net.maxIterations = hooks -> 0;
                var stop = new IllegalStateException("intentional post-solve interruption");
                source.action = () -> { throw stop; };
                try {
                    net.singleTick();
                    h.fail("Callback exception was swallowed");
                } catch (IllegalStateException ex) {
                    if (ex != stop) throw ex;
                }
                wire.postMicroTick();
                h.assertTrue(wire.power() == .625, "Rejected state escaped the interrupted call");
            }
            h.succeed();
        } finally {
            net.cleanup();
        }
    }

}

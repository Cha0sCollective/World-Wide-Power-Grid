package org.cha0scollective.wwpg.gametest;

import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import np.PointScope;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.patryk3211.powergrid.config.CSolver;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;

/** Detect tiny missing transistor stamps through measured current in the live solver. */
@GameTestHolder("wwpg_coupled")
@PrefixGameTestTemplate(false)
public final class BjtStampGameTests {
    private static final double IS = 5.47e-12;
    private static final int STEPS = 24;

    private static final class Cell {
        final FloatingNode c = new FloatingNode(), b = new FloatingNode(), e = new FloatingNode();
        final VoltageSourceCoupling vc = new VoltageSourceCoupling(c, null, 0f);
        final VoltageSourceCoupling vb = new VoltageSourceCoupling(b, null, 0f);
        final VoltageSourceCoupling ve = new VoltageSourceCoupling(e, null, 0f);
        final boolean rampBE;
        final AbstractElectricWire ramp, fixed;
        double first, previous;

        Cell(ElectricalNetwork net, boolean rampBE) {
            this.rampBE = rampBE;
            net.addNodes(c, b, e, vc, vb, ve);
            var transistor = new BJTWire(c, b, e, IS, 20, .1, false);
            net.addWire(transistor);
            var cb = ((ElectricalNetworkAccessor) net).wwpg$wires().stream()
                    .filter(w -> w.getNode1() == c && w.getNode2() == b).findFirst().orElseThrow();
            ramp = rampBE ? transistor : cb;
            fixed = rampBE ? cb : transistor;
        }

        void drive(int i) {
            // Hold one junction at its floor while moving the other by ~0.24–0.38 nS per step.
            boolean sweep = i <= STEPS;
            vc.setVoltage(sweep && rampBE ? 1 : 0);
            ve.setVoltage(sweep && !rampBE ? 1 : 0);
            vb.setVoltage(sweep ? .100 + .0005 * i : STEPS - i);
        }

        void observe(GameTestHelper h, String arm, int i, boolean scheduled) {
            String tag = arm + (rampBE ? " BE " : " BC ") + i;
            h.assertTrue(Math.abs(b.getVoltage() - vb.getVoltage()) < 1e-10
                    && Math.abs(c.getVoltage() - vc.getVoltage()) < 1e-10
                    && Math.abs(e.getVoltage() - ve.getVoltage()) < 1e-10, tag + " clamp voltage");
            h.assertTrue(fixed.conductance() == ElectricalNetwork.G_MIN, tag + " opposite junction moved");
            if (i <= STEPS) {
                double g = ramp.conductance();
                if (i == 0) first = g;
                else h.assertTrue(g > previous && g - previous < 1e-9, tag + " missing tiny slope change");
                previous = g;
                return;
            }

            // First reverse to -1 V to restore both floors, then force a new linear solve at -2 V.
            // Under both reverse biases the two junction currents are -IS to double precision.
            h.assertTrue(ramp.conductance() == ElectricalNetwork.G_MIN && previous - first > 6e-9,
                    tag + " insufficient accumulated change or incomplete return to the floor");
            if (i == STEPS + 1) return;
            // Unscheduled PG omits the rising increments, then applies the full return delta.
            // The lost slope appears at one source and its gain-scaled image at the other.
            double lost = scheduled ? 0 : 2 * (previous - first);
            double expectedC = -IS / 21 + (rampBE ? -20. / 21 * lost : lost);
            double expectedE = -IS / 3 + (rampBE ? lost : -2. / 3 * lost);
            h.assertTrue(Math.abs(vc.getCurrent() - expectedC) < 1e-13
                    && Math.abs(ve.getCurrent() - expectedE) < 1e-13
                    && Math.abs(vb.getCurrent() + expectedC + expectedE) < 1e-13,
                    tag + " C/E/B currents " + vc.getCurrent() + "/" + ve.getCurrent() + "/" + vb.getCurrent()
                            + " A, expected C/E " + expectedC + "/" + expectedE + " A");
        }
    }

    private static void exercise(GameTestHelper h, String arm, boolean scheduled, boolean fallback, int count) {
        var net = new ElectricalNetwork(false);
        try {
            var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
            net.switchBackend(backend);
            var solver = ((ElectricalNetworkAccessor) net).wwpg$solver();
            h.assertTrue(solver.type() == backend, arm + " requested solver unavailable");
            var cells = new Cell[count];
            for (int k = 0; k < count; k++) cells[k] = new Cell(net, k % 2 == 0);
            if (fallback) {
                // An unknown hook makes the Native owner decline this entire network.
                net.innerHooks.add(() -> List.of(cells[0].b));
                solver.hooksChanged();
            }
            // Resolve even the 3.33 nA residual of a one-volt reverse step.
            // Normal game precision can legitimately stop at the first linear prediction.
            net.setPrecision(1e-14, 1e-15, 1e-13, .99f);
            net.prepare(32);
            h.assertTrue(!net.isDirty() && net.size() == 6 * count, arm + " bad layout");
            boolean owner = scheduled && backend == CSolver.SolverBackend.NATIVE && PointScope.ENABLED && !fallback;
            long start = PointScope.substeps;
            for (int i = -1; i <= STEPS + 2; i++) {
                if (i >= 0) for (var cell : cells) cell.drive(i);
                try (var scope = scheduled ? PointScope.open(h.getLevel(), net) : null) {
                    h.assertTrue(PointScope.scheduled(net) == scheduled, arm + " wrong scope");
                    net.singleTick();
                }
                h.assertTrue(!PointScope.scheduled(net) && net.countUpdates && !net.isDirty()
                        && net.isConverged() == (i >= 0), arm + " invalid warm-up or solve at " + i);
                if (i >= 0) for (var cell : cells) cell.observe(h, arm, i, scheduled);
            }
            h.assertTrue(PointScope.substeps - start == (owner ? STEPS + 4 : 0), arm + " wrong owner path");
            if (owner && !PointScope.ORACLE && Boolean.parseBoolean(System.getProperty("wwpg.pivot3", "true"))) {
                var engine = read(read(solver, "np$owner"), "engine");
                var stamps = read(engine, "stamps");
                h.assertTrue(count == 2 ? stamps == null : stamps != null && (long) read(stamps, "batches") > 0,
                        arm + " expected Native stamp path was not exercised");
            }
        } finally {
            net.cleanup();
        }
    }

    private static Object read(Object target, String name) {
        try {
            for (var field : target.getClass().getDeclaredFields()) {
                if (!field.getName().endsWith(name)) continue;
                field.setAccessible(true);
                return field.get(target);
            }
            throw new NoSuchFieldException(name);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void tinyBjtChangesReachScheduledCallbacksOnly(GameTestHelper h) {
        exercise(h, "scheduled callbacks", true, true, 2);
        exercise(h, "direct PG", false, false, 2);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void tinyBjtChangesReachSmallAndBatchedNetworks(GameTestHelper h) {
        exercise(h, "12 rows", true, false, 2);
        exercise(h, "36 rows", true, false, 6);
        h.succeed();
    }
}

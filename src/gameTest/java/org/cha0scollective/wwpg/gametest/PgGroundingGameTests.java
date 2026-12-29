package org.cha0scollective.wwpg.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.patryk3211.powergrid.collections.ModdedConfigs;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.TransformerCoupling;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;

/** Use the matrix_ownership batch's selected backend and the actual transformed PG classes. */
@GameTestHolder("wwpg_matrix_ownership")
@PrefixGameTestTemplate(false)
public final class PgGroundingGameTests {
    private static ElectricalNetwork circuit(boolean automatic) {
        var backend = ModdedConfigs.server().electricity.solver.solverBackend.get();
        var network = new ElectricalNetwork(automatic, backend::create);
        network.warmUp(-1);
        return network;
    }

    private static void solve(GameTestHelper h, ElectricalNetwork network) {
        network.calculate(16);
        h.assertTrue(network.isConverged(), "Ground reference solve failed");
    }

    private static void near(GameTestHelper h, double actual, double expected, String stage) {
        h.assertTrue(Math.abs(actual - expected) < 1e-6, stage + " expected " + expected + ", got " + actual);
    }

    @GameTest(template = "empty", batch = "matrix_ownership", timeoutTicks = 60)
    public static void groundedResistanceUpdatesEitherEndpoint(GameTestHelper h) {
        for (boolean first : new boolean[]{false, true}) {
            var n = circuit(false);
            try {
                var p = new FloatingNode();
                n.addNodes(p, new VoltageSourceCoupling(p, null, 1f, 5f));
                var load = first ? new ElectricWire(4, null, p) : new ElectricWire(4, p, null);
                n.addWire(load);
                solve(h, n);
                near(h, p.getVoltage(), 4, "Initial load");
                var access = (ElectricalNetworkAccessor) n;
                int prior = access.wwpg$conductanceUpdates();
                load.setResistance(9);
                h.assertTrue(!n.isDirty() && access.wwpg$conductanceUpdates() == prior + 1,
                        "A resistance change must update the existing matrix once");
                solve(h, n);
                near(h, p.getVoltage(), 4.5, "Changed load");
                load.remove();
                solve(h, n);
                near(h, p.getVoltage(), 5, "Disconnected");
                n.addWire(load);
                solve(h, n);
                near(h, p.getVoltage(), 4.5, "Reconnected");
            } finally {
                n.cleanup();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "matrix_ownership", timeoutTicks = 60)
    public static void movingTransformerReturnReplacesOldGround(GameTestHelper h) {
        var n = circuit(false);
        try {
            var p = new FloatingNode();
            var a = new FloatingNode();
            var b = new FloatingNode();
            n.addNodes(p, new VoltageSourceCoupling(p, null, 0f, 5f), a, b, TransformerCoupling.create(1f, p, a, b));
            var initial = new ElectricWire(10, a, null);
            n.addWire(initial);
            solve(h, n);
            near(h, b.getVoltage(), -5, "Initial secondary");
            initial.remove();
            var moved = new ElectricWire(10, b, null);
            n.addWire(moved);
            solve(h, n);
            near(h, a.getVoltage(), 5, "Unreferenced end");
            near(h, b.getVoltage(), 0, "Grounded end");
            near(h, moved.current(), 0, "Only return on the secondary");
        } finally {
            n.cleanup();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "matrix_ownership", timeoutTicks = 60)
    public static void automaticReferenceFollowsFirstAndLastGround(GameTestHelper h) {
        var n = circuit(true);
        try {
            var p = new FloatingNode();
            var q = new FloatingNode();
            n.addNodes(p, q, new VoltageSourceCoupling(p, q, 1f, 5f));
            solve(h, n);
            near(h, q.getVoltage(), 0, "Automatic reference");
            var ground = new ElectricWire(10, p, null);
            n.addWire(ground);
            solve(h, n);
            near(h, p.getVoltage(), 0, "First explicit ground");
            near(h, q.getVoltage(), -5, "Prior automatic reference released");
            ground.remove();
            solve(h, n);
            near(h, q.getVoltage(), 0, "Automatic reference restored");
            near(h, p.getVoltage(), 5, "Last explicit ground released");
        } finally {
            n.cleanup();
        }
        h.succeed();
    }
}

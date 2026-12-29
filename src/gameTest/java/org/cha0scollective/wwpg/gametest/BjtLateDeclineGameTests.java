package org.cha0scollective.wwpg.gametest;

import java.util.List;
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
import org.patryk3211.powergrid.electricity.sim.solver.ISolverHook;

@GameTestHolder("wwpg_coupled")
@PrefixGameTestTemplate(false)
public final class BjtLateDeclineGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void unsupportedHookKeepsItsOwnVoltageLimitAtIteration128(GameTestHelper h) {
        var net = new ElectricalNetwork(false);
        try {
            var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
            net.switchBackend(backend);
            var solver = ((ElectricalNetworkAccessor) net).wwpg$solver();
            h.assertTrue(solver.type() == backend, "Requested solver unavailable");
            var pin = new FloatingNode();
            var source = new CurrentSourceWire(pin, null, 1.);
            net.addNode(pin);
            net.addWire(source);

            // Synthetic third-party limiter. An undamped iteration normally solves to 1 V.
            // Hold at 0 V through iteration 128, then allow the next ordinary solve to finish.
            var limiter = new ISolverHook() {
                int calls, atCutoff;
                @Override public List<IElectricNode> coupledNodes() { return List.of(pin); }
                @Override public void startIteration(int i) {
                    ++calls;
                    if (i == 128) {
                        ++atCutoff;
                        h.assertTrue(solver.stateVector().get(0, 0) == 1., "Lost ordinary trial");
                    }
                    if (i <= 128) solver.stateVector().set(0, 0, 0.);
                }
            };
            net.innerHooks.add(limiter);
            solver.hooksChanged();
            net.prepare(32);
            solver.setPrecision(1e-7, 0., 1e-6, 0.);
            try (var scope = PointScope.open(h.getLevel(), net)) {
                net.singleTick();
                h.assertTrue(!net.isConverged() && ((PgSolverStateAccessor) solver).wwpg$warmUpTicks() == 0,
                        "Initial warm-up was not held");
            }
            source.setCurrent(1.);
            for (int limit : new int[] {129, 130, 131}) {
                String tag = backend + " cap " + limit;
                net.maxIterations = hasHooks -> limit;
                limiter.calls = limiter.atCutoff = 0;
                try (var scope = PointScope.open(h.getLevel(), net)) {
                    h.assertTrue(PointScope.scheduled(net), tag + " missing scheduled owner");
                    net.singleTick();
                    h.assertTrue(scope.lateSpent() == 0 && !scope.lateOffered(), tag + " unauthorized search");
                }
                boolean accepted = limit >= 130;
                // Initial iteration-zero evaluation plus one callback per attempted factorization.
                h.assertTrue(limiter.calls == (accepted ? 131 : 130) && limiter.atCutoff == 1,
                        tag + " skipped or duplicated hooks, calls=" + limiter.calls);
                h.assertTrue(net.countUpdates && !PointScope.scheduled(net) && net.isConverged() == accepted
                        && solver.stateVector().get(0, 0) == (accepted ? 1. : 0.), tag + " wrong final state");
            }
        } finally {
            net.cleanup();
        }
        h.succeed();
    }
}

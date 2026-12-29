package org.cha0scollective.wwpg.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import np.PointScope;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.cha0scollective.wwpg.mixin.PgSolverStateAccessor;
import org.cha0scollective.wwpg.mixin.LateCapacitorAccess;
import org.patryk3211.powergrid.config.CSolver;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.GraphedElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.solver.IAdmittanceAdder;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.patryk3211.powergrid.electricity.sim.special.CapacitorWire;
import org.patryk3211.powergrid.electricity.sim.special.PNJunctionWire;

/** Original device fixtures. Exact PG models only, with no extra solver hooks. */
@GameTestHolder("wwpg_coupled")
@PrefixGameTestTemplate(false)
public final class BjtLateSearchGameTests {
    private static final double IS = 5.47e-12;
    private static final Field LAST = field(BJTWire.class, "lastIter"), BC = field(BJTWire.class, "prevCollector"),
            BE = field(BJTWire.class, "prevEmitter"), SHUNT = field(BJTWire.class, "collectorEmitterR"),
            STORED = field(CapacitorWire.class, "V");

    private static Field field(Class<?> owner, String name) {
        try {
            var f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }

    private record Transistor(BJTWire q, FloatingNode c, FloatingNode b, double beta) {}
    private record Pair(FloatingNode left, FloatingNode right) {}
    private static final class Board {
        final ElectricalNetwork net;
        final List<Transistor> parts = new ArrayList<>();
        final List<AbstractElectricWire> passive = new ArrayList<>();
        final List<Pair> outputs = new ArrayList<>();
        final List<VoltageSourceCoupling> sources = new ArrayList<>();
        final FloatingNode ground, rail, input;

        Board(ElectricalNetwork net, boolean oscillator) {
            this(net, oscillator, 0);
        }

        Board(ElectricalNetwork net, boolean oscillator, float referenceProbe) {
            this.net = net;
            if (referenceProbe != 0) {
                // The first floating row is deliberately different from the first supply return.
                // A real PG source to null makes the reference measurable without counting as a rod.
                rail = node(); ground = node(); input = node();
                source(new VoltageSourceCoupling(ground, null, 200f, referenceProbe));
                source(new VoltageSourceCoupling(rail, ground, .01f, 0));
                source(new VoltageSourceCoupling(input, ground, .01f, 0));
            } else {
                ground = node(); rail = node(); input = node();
                source(ground); source(rail); source(input);
            }
            if (oscillator) {
                for (int k = 0; k < 7; k++) {
                    FloatingNode l = node(), r = node(), bl = node(), br = node();
                    resistor(1000, rail, l); resistor(1000, rail, r);
                    resistor(33000, rail, bl); resistor(39000, rail, br);
                    wire(new CapacitorWire(1e-6, l, br)); wire(new CapacitorWire(1e-6, r, bl));
                    transistor(l, bl, 100); transistor(r, br, 100);
                    resistor(4700, input, bl);
                    outputs.add(new Pair(l, r));
                }
                return;
            }
            FloatingNode prior = input;
            for (int k = 0; k < 33; k++) {
                FloatingNode b = node(), c = node();
                resistor(2000, prior, b); resistor(1000, rail, c);
                transistor(c, b, 20); prior = c;
            }
            FloatingNode base = node(), watch = node();
            resistor(100000, base, ground); resistor(10000, rail, watch); transistor(watch, base, 20);
            FloatingNode l = node(), r = node(), bl = node(), br = node(), pulse = node(), set = node(), clear = node();
            source(set); source(clear);
            transistor(l, bl, 100); transistor(r, br, 100);
            resistor(1000, rail, l); resistor(1000, rail, r);
            resistor(22000, r, bl); resistor(22000, l, br);
            resistor(4700, set, bl); resistor(4700, clear, br);
            wire(new CapacitorWire(2.2 * 1e-6, watch, pulse)); resistor(220, pulse, br);
            outputs.add(new Pair(l, r));
        }

        FloatingNode node() { var n = new FloatingNode(); net.addNode(n); return n; }
        void source(FloatingNode n) {
            source(new VoltageSourceCoupling(n, null, n == ground ? 0f : .01f, 0));
        }
        void source(VoltageSourceCoupling s) {
            net.addNode(s); sources.add(s);
        }
        void wire(AbstractElectricWire w) { net.addWire(w); passive.add(w); }
        void resistor(double r, FloatingNode a, FloatingNode b) { wire(new ElectricWire(r, a, b)); }
        void transistor(FloatingNode c, FloatingNode b, int beta) {
            var q = new BJTWire(c, b, ground, IS, beta, .1, false);
            net.addWire(q); parts.add(new Transistor(q, c, b, beta));
        }

        void drive(boolean oscillator, int i, int n) {
            sources.get(1).setVoltage(oscillator ? 12 : 5);
            if (oscillator) sources.get(2).setVoltage(i < n / 4 ? 12 : 0);
            else {
                sources.get(3).setVoltage(i < n / 2 || i / n == 12 ? 5 : 0);
                sources.get(4).setVoltage(i / n == 11 ? 5 : 0);
                sources.get(2).setVoltage(i >= n ? 5 : 0);
            }
        }

        // PG's intrinsic terminal law evaluated at the returned voltages, independent of trial stamps.
        double junction(double v) {
            return .025 * PNJunctionWire.WrightOmega4(Math.log(IS * .1 / .025) + (IS * .1 + v) / .025) / .1 - IS;
        }

        double check(GameTestHelper h, String tag, int iteration) throws IllegalAccessException {
            return check(h, tag, iteration, 0, 0);
        }

        double check(GameTestHelper h, String tag, int iteration, double referenceG, double railG)
                throws IllegalAccessException {
            double[] imbalance = new double[net.size()];
            imbalance[ground.getIndex()] = referenceG * ground.getVoltage();
            imbalance[rail.getIndex()] = railG * rail.getVoltage();
            for (var s : sources) {
                double voltage = s.getPositive().getVoltage() - s.getResistance() * s.getCurrent();
                if (s.getNegative() != null) {
                    voltage -= s.getNegative().getVoltage();
                    imbalance[s.getNegative().getIndex()] -= s.getCurrent();
                }
                h.assertTrue(Math.abs(voltage - s.getVoltage()) < 1e-10, tag + " source constraint");
                imbalance[s.getPositive().getIndex()] += s.getCurrent();
            }
            for (var w : passive) {
                double current = w.current();
                imbalance[w.getNode1().getIndex()] += current;
                imbalance[w.getNode2().getIndex()] -= current;
                if (w instanceof CapacitorWire cap)
                    h.assertTrue(Math.abs(STORED.getDouble(cap) - .99999 * cap.potentialDifference()) < 1e-12,
                            tag + " capacitor history");
            }
            for (var t : parts) {
                double bc = t.b.getVoltage() - t.c.getVoltage(), be = t.b.getVoltage() - ground.getVoltage();
                h.assertTrue(LAST.getInt(t.q) == iteration && Math.abs(BC.getDouble(t.q) - bc) < 1e-10
                        && Math.abs(BE.getDouble(t.q) - be) < 1e-10, tag + " stale limiter reference");
                h.assertTrue(((AbstractElectricWire) SHUNT.get(t.q)).conductance() == 1e-6
                        && Double.isFinite(t.q.internalPower()) && Double.isFinite(t.q.power()), tag + " shunt or heat");
                double e = junction(be), c = junction(bc);
                double ic = e * (t.beta / (t.beta + 1)) - c, ie = c * (t.beta / (t.beta + 10)) - e;
                double leak = (t.c.getVoltage() - ground.getVoltage()) * 1e-6;
                imbalance[t.c.getIndex()] += ic + leak;
                imbalance[ground.getIndex()] += ie - leak;
                imbalance[t.b.getIndex()] -= ie + ic;
            }
            double peak = 0;
            for (double current : imbalance) peak = Math.max(peak, Math.abs(current));
            h.assertTrue(peak <= 2e-7, tag + " raw terminal imbalance " + peak + " A");
            return peak;
        }

        void outputs(GameTestHelper h, String tag, boolean oscillator, int i, int n) {
            double v = rail.getVoltage() - ground.getVoltage();
            h.assertTrue(Math.abs(v - (oscillator ? 12 : 5)) < .01, tag + " supply");
            for (var p : outputs) {
                double l = p.left.getVoltage() - ground.getVoltage(), r = p.right.getVoltage() - ground.getVoltage();
                if (oscillator && n == 16) {
                    h.assertTrue(Math.abs(l) < .2 && Math.abs(r) < .2, tag + " lost dual saturation");
                } else if (oscillator ? i >= 14 : i >= n) {
                    // Allow ambiguous latch startup. The oscillator has a 24-sample cycle at 32.
                    boolean high = oscillator ? (i - 14) % 24 < 7 : i / n < 12;
                    h.assertTrue((high ? l - r : r - l) > .4 * v, tag + " wrong collector state " + l + "/" + r);
                }
            }
        }
    }

    // Keep the entire latch at the same differential drive. A nonzero voltage on the
    // first floating row exposes the 1000 S fallback as a measurable 0.244140625 A.
    private static final double COMMON = 0x1p-12;

    private static Object readInputs(ElectricalNetwork net) {
        try {
            var read = Class.forName("np.LateInputs").getDeclaredMethod("read", ElectricalNetwork.class);
            read.setAccessible(true);
            return read.invoke(null, net);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    // Inspect the actual late proposal on the warm-up step, when capacitor
    // history is held. This remains deterministic even if PG finishes early.
    private static void checkReferenceStamp(GameTestHelper h, Board board, String tag) {
        var inputs = readInputs(board.net);
        h.assertTrue(inputs != null, tag + " missing reference input");
        try {
            var get = inputs.getClass().getDeclaredMethod("linear");
            get.setAccessible(true);
            var linear = (double[][]) get.invoke(inputs);
            int row = board.ground.getIndex();
            // Only the 100 kΩ base resistor and the reference touch this
            // diagonal. Transistor terms are assembled separately.
            h.assertTrue(row == 0 && linear[row][row] == 1000.0 + 1.0 / 100000,
                    tag + " misplaced automatic stamp " + linear[row][row]);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void run(GameTestHelper h, boolean oscillator, int n) {
        run(h, oscillator, n, new ElectricalNetwork(false), 0);
    }

    private static void run(GameTestHelper h, boolean oscillator, int n, ElectricalNetwork net, double common) {
        boolean fallback = net instanceof GraphedElectricalNetwork;
        try {
            var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
            net.switchBackend(backend);
            var solver = ((ElectricalNetworkAccessor) net).wwpg$solver();
            h.assertTrue(solver.type() == backend, "Requested solver unavailable");
            net.setPrecision(1e-7f, 1e-14f, 1e-6f, .99f);
            var board = new Board(net, oscillator);
            h.assertTrue(net.size() == (oscillator ? 34 : 83), "Wrong circuit dimensions");
            String name = backend + (oscillator ? " RC " : fallback ? " graph latch " : " latch ") + n;
            CapacitorWire pulse = null;
            if (fallback) {
                h.assertTrue(!oscillator && board.sources.stream().allMatch(s -> s.getNegative() == null),
                        name + " requires only sources to null");
                pulse = (CapacitorWire) board.passive.stream().filter(CapacitorWire.class::isInstance)
                        .findFirst().orElseThrow();
                for (var s : board.sources) s.setVoltage(common);
            }
            double peakEnergy = 0;
            int offers = 0, peakWork = 0;
            double peakError = 0;
            for (int i = -n; i < (oscillator ? 6 : 14) * n; i++) {
                String tag = name + " step " + i;
                if (i % n == 0) net.prepare(n);
                if (i >= 0) {
                    board.drive(oscillator, i, n);
                    if (fallback) for (int j = 1; j < board.sources.size(); ++j) {
                        var s = board.sources.get(j);
                        s.setVoltage(s.getVoltage() + common);
                    }
                }
                double before = fallback ? STORED.getDouble(pulse) : 0;
                h.assertTrue(net.getDeltaTime() == .05f / n && net.maxIterations.apply(true) == 200, tag + " settings");
                int spent;
                boolean offered;
                try (var scope = PointScope.open(h.getLevel(), net)) {
                    h.assertTrue(PointScope.scheduled(net), tag + " scope");
                    net.singleTick();
                    if (fallback && i == -n) checkReferenceStamp(h, board, tag);
                    spent = scope.lateSpent();
                    offered = scope.lateOffered();
                }
                h.assertTrue(!PointScope.scheduled(net) && !net.isDirty() && net.countUpdates
                        && net.isConverged() == (i != -n) && ((PgSolverStateAccessor) solver).wwpg$warmUpTicks() == 0,
                        tag + " rejected or failed warm-up, spent=" + spent + " offered=" + offered);
                int iteration = LAST.getInt(board.parts.getFirst().q);
                int work = iteration + 1 + spent;
                h.assertTrue(iteration >= 0 && iteration < 200 && spent >= 0 && spent <= 200 && work <= 200,
                        tag + " iteration " + iteration + " plus private solves " + spent);
                if (offered) {
                    h.assertTrue(i >= 0 && iteration == 128 && net.isConverged(), tag + " invalid handoff");
                    if (spent > 0) offers++;
                }
                peakWork = Math.max(peakWork, work);
                var state = solver.stateVector();
                for (int j = 0; j < net.size(); j++)
                    h.assertTrue(Double.isFinite(state.get(j, 0)), tag + " nonfinite solver row " + j);
                if (i < 0) continue;
                peakError = Math.max(peakError, board.check(h, tag, iteration, fallback ? 1000 : 0, 0));
                if (fallback) {
                    h.assertTrue(board.ground.getIndex() == 0 && net.getLeafs().isEmpty()
                            && ((ElectricalNetworkAccessor) net).wwpg$groundCount() == 0
                            && Math.abs(board.ground.getVoltage() - common) < 1e-10, tag + " wrong reference");
                    if (i == n / 2) {
                        System.out.println("WWPG_GRAPH_EDGE " + tag + " common=" + common + " last=" + iteration
                                + " spent=" + spent + " offered=" + offered + " peakKclA=" + peakError);
                        // Either circuit can converge before iteration 128. Then
                        // no private solve may have run. Enforce the handoff if reached.
                        boolean early = iteration < 128 && spent == 0 && !offered;
                        h.assertTrue((offered && spent > 0) || early, tag + " missing latch handoff");
                    }
                    // PG 0.6.2 uses backward Euler and then stores 0.99999 of the terminal voltage.
                    // Check the current against the previous sample, including at the handoff.
                    double c = 2.2 * 1e-6, v = pulse.potentialDifference(), saved = STORED.getDouble(pulse);
                    double chargeWork = pulse.current() * net.getDeltaTime() * (before + v) * .5;
                    double loss = .5 * c * (v * v - saved * saved);
                    double energy = .5 * c * saved * saved;
                    h.assertTrue(Math.abs(pulse.current() - c * (v - before) / net.getDeltaTime()) < 1e-12
                            && Math.abs(energy - .5 * c * before * before - chargeWork + loss) < 1e-15,
                            tag + " inconsistent pulse current or stored energy");
                    peakEnergy = Math.max(peakEnergy, energy);
                }
                board.outputs(h, tag, oscillator, i, n);
            }
            if (fallback) h.assertTrue(peakEnergy > 1e-6, name + " pulse capacitor did not charge");
            if (oscillator && n == 32) h.assertTrue(offers > 0, name + " never exercised the late solver");
            System.out.println("WWPG_LATE " + name + " handoffsWithWork=" + offers + " maxWorkBound=" + peakWork
                    + " maxRawKclA=" + peakError);
        } catch (IllegalAccessException failure) {
            throw new AssertionError(failure);
        } finally {
            net.cleanup();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lateSearchPreservesCapacitiveLatch(GameTestHelper h) {
        run(h, false, 16);
        run(h, false, 32);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void graphLatchUsesTheFirstFloatingReferenceWhenSourcesReturnToNull(GameTestHelper h) {
        for (int n : new int[]{16, 32}) {
            run(h, false, n, new GraphedElectricalNetwork(true), COMMON);
            run(h, false, n, new GraphedElectricalNetwork(true), 0);
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lateSearchPreservesSevenRcPairs(GameTestHelper h) {
        run(h, true, 16);
        run(h, true, 32);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void failedLateSearchDebitsTheOriginalBudgetAndHoldsHistory(GameTestHelper h) {
        for (int cap : new int[]{130, 131, 133}) {
            var net = new ElectricalNetwork(false);
            try {
                var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
                net.switchBackend(backend);
                var solver = ((ElectricalNetworkAccessor) net).wwpg$solver();
                h.assertTrue(solver.type() == backend, "Requested solver unavailable");
                net.setPrecision(1e-7f, 1e-14f, 1e-6f, .99f);
                var board = new Board(net, true);
                String tag = backend + " RC cap " + cap;
                for (int i = -32; i < 21; i++) {
                    if (i % 32 == 0) net.prepare(32);
                    if (i >= 0) board.drive(true, i, 32);
                    try (var scope = PointScope.open(h.getLevel(), net)) {
                        net.singleTick();
                        h.assertTrue(net.isConverged() == (i != -32), tag + " setup " + i);
                    }
                }
                var q = board.parts.getFirst().q;
                var capacitor = (CapacitorWire) board.passive.get(4);
                double heat = q.power(), stored = STORED.getDouble(capacitor);
                board.drive(true, 21, 32);
                net.maxIterations = hasHooks -> cap;
                try (var scope = PointScope.open(h.getLevel(), net)) {
                    h.assertTrue(PointScope.scheduled(net), tag + " missing scheduled owner");
                    net.singleTick();
                    int last = LAST.getInt(q);
                    // 129th ordinary factor + private attempts + one reserved ordinary factor.
                    h.assertTrue(!scope.lateOffered() && scope.lateSpent() == cap - 130 && last == 129
                            && last + 1 + scope.lateSpent() == cap,
                            tag + " last=" + last + " private=" + scope.lateSpent());
                }
                h.assertTrue(!net.isConverged() && !PointScope.scheduled(net) && net.countUpdates
                        && ((PgSolverStateAccessor) solver).wwpg$warmUpTicks() == 0,
                        tag + " accepted a failed search or leaked solve state");
                h.assertTrue(q.power() == heat && STORED.getDouble(capacitor) == stored,
                        tag + " rejected sample changed heat or storage");
            } catch (IllegalAccessException error) {
                throw new AssertionError(error);
            } finally {
                net.cleanup();
            }
        }
        h.succeed();
    }

    // Reproduce a one-substep increase from 1 Ã‚ÂµS to 1 mS using actual PG resistors.
    // No special solver flag, forced internal state, or change to the device law.
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void observeCrossCoupledLatchWithBriefCollectorLoads(GameTestHelper h) {
        double[] reference = null;
        for (int arm = 0; arm < 4; arm++) {
            var net = new ElectricalNetwork(false);
            try {
                var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
                net.switchBackend(backend);
                var solver = ((ElectricalNetworkAccessor) net).wwpg$solver();
                h.assertTrue(solver.type() == backend, "Missing requested solver");
                net.setPrecision(1e-7f, 1e-14f, 1e-6f, .99f);
                var b = new Board(net, false);
                var shunts = new ArrayList<ElectricWire>();
                for (var q : b.parts) {
                    var shunt = new ElectricWire(1e12, q.c, b.ground);
                    b.wire(shunt);
                    shunts.add(shunt);
                }
                var cap = (CapacitorWire) b.passive.stream().filter(CapacitorWire.class::isInstance).findFirst().orElseThrow();
                var latch = b.outputs.getFirst();
                double worst = 0, gap = 0;
                String tag = backend + " collector load arm " + arm;
                for (int i = -32; i < 448; ++i) {
                    if (i % 32 == 0) net.prepare(32);
                    if (i >= 0) b.drive(false, i, 32);
                    if (i == 32 || i == 33) {
                        for (int k = 0; k < shunts.size(); k++) {
                            // Bit 0 selects the sense collector, bit 1 all remaining collectors.
                            if ((arm & (k == 33 ? 1 : 2)) != 0)
                                shunts.get(k).setResistance(i == 32 ? 1. / (.001 - 1e-6) : 1e12);
                        }
                    }
                    int spent;
                    try (var scope = PointScope.open(h.getLevel(), net)) {
                        net.singleTick();
                        spent = scope.lateSpent();
                    }
                    h.assertTrue(net.isConverged() == (i != -32), tag + " convergence " + i);
                    if (i < 0) continue;
                    int it = LAST.getInt(b.parts.getFirst().q);
                    h.assertTrue(it + 1 + spent <= 200, tag + " factor budget " + i);
                    worst = Math.max(worst, b.check(h, tag + " step " + i, it));
                    double history = STORED.getDouble(cap);
                    if (i == 31) {
                        var x = new double[net.size() + 1];
                        for (int k = 0; k < net.size(); k++) x[k] = solver.stateVector().get(k,0);
                        x[net.size()] = history;
                        if (reference == null) reference = x;
                        for (int k = 0; k < x.length; k++) gap = Math.max(gap, Math.abs(reference[k] - x[k]));
                        h.assertTrue(gap <= 2e-6, tag + " precondition " + gap);
                    }
                    if (i == 31 || i == 32 || i == 33 || i == 351 || i == 383 || i == 447) {
                        System.out.println("WWPG_SHUNT " + backend + " " + arm + " " + i + " " + gap + " "
                                + latch.left.getVoltage() + " " + latch.right.getVoltage() + " "
                                + b.parts.get(33).c.getVoltage() + " " + b.parts.get(35).b.getVoltage() + " "
                                + cap.current() + " " + history + " " + worst + " " + it + " " + spent);
                    }
                }
            } catch (IllegalAccessException error) {
                throw new AssertionError(error);
            } finally {
                net.cleanup();
            }
        }
        h.succeed();
    }

    private static List<Double> capacitorHistory(Board b) {
        var values = new ArrayList<Double>();
        for (var wire : b.passive) if (wire instanceof CapacitorWire) {
            var cap = (LateCapacitorAccess) wire;
            values.add(cap.np$voltage());
            values.add(cap.np$previousCurrent());
        }
        return values;
    }

    private static boolean referenceStep(GameTestHelper h, Board b, PointScope scope, int i,
                                         boolean hold, double g, double railG, String tag) throws IllegalAccessException {
        var solver = ((ElectricalNetworkAccessor) b.net).wwpg$solver();
        var credit = (PgSolverStateAccessor) solver;
        var before = hold ? capacitorHistory(b) : null;
        h.assertTrue(PointScope.scheduled(b.net) && credit.wwpg$warmUpTicks() == (hold ? 1 : 0), tag + " preparation");
        if (i >= 0) b.drive(true, i, 32);
        b.net.singleTick();
        int last = LAST.getInt(b.parts.getFirst().q);
        h.assertTrue(!b.net.isDirty() && b.net.countUpdates && b.net.isConverged() == !hold
                && credit.wwpg$warmUpTicks() == 0 && last >= 0 && last + 1 + scope.lateSpent() <= 200,
                tag + " rejected, incomplete or over budget, last=" + last + " spent=" + scope.lateSpent());
        if (scope.lateOffered()) h.assertTrue(last == 128, tag + " wrong handoff iteration");
        if (hold) {
            h.assertTrue(before.size() == 28 && before.equals(capacitorHistory(b)), tag + " advanced stored charge");
            return false;
        }
        if (i < 0) return false;
        // Both supplies return locally. Only the probe and the two reference stamps reach earth.
        double supply = b.rail.getVoltage() - b.ground.getVoltage();
        double expected = (b.sources.getFirst().getVoltage() - 200 * railG * supply) / (1 + 200 * (g + railG));
        h.assertTrue(Math.abs(b.ground.getVoltage() - expected) < 1e-7,
                tag + " ground " + b.ground.getVoltage() + " expected " + expected);
        b.check(h, tag, last, g, railG);
        b.outputs(h, tag, true, i, 32);
        return scope.lateOffered() && scope.lateSpent() > 0 && i >= 21 && (i - 21) % 24 == 0;
    }

    /** Real PG graph and switched-rod branch. The 20-tick block soil scan is outside this fixture. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void graphReferenceAndRodChangesPreservePoweredRcEdges(GameTestHelper h) {
        var control = new GraphedElectricalNetwork(true);
        var net = new GraphedElectricalNetwork(true);
        var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
        try {
            for (var n : List.of(control, net)) {
                n.switchBackend(backend);
                n.setPrecision(1e-7f, 1e-14f, 1e-6f, .99f);
                h.assertTrue(((ElectricalNetworkAccessor) n).wwpg$solver().type() == backend
                        && n.maxIterations.apply(true) == 200, "Wrong solver or iteration budget");
            }
            var fixed = new Board(control, true, 3);
            var live = new Board(net, true, 5);
            var rod = new SwitchedWire(1f, live.ground, null, false);
            int accepted = 0;
            for (int tick = -1; tick <= 5; ++tick) {
                // One unpowered warm-up tick, then the rail stays at 12 V for all six stages.
                switch (tick) {
                    case 1 -> net.addWire(rod);
                    case 2 -> { rod.setResistance(200); rod.setState(true); }
                    case 3 -> rod.setResistance(100);
                    case 4 -> rod.setState(false);
                    case 5 -> net.removeWire(rod);
                }
                boolean member = tick >= 1 && tick <= 4, on = tick == 2 || tick == 3;
                boolean rebuild = tick == -1 || tick == 1 || tick == 5;
                double g = !member ? 1000 : !on ? 5e-9 : tick == 2 ? .005 : .01;
                String phase = backend + " graph tick " + tick;
                h.assertTrue(net.isDirty() == rebuild && rod.getNetwork() == (member ? net : null)
                        && rod.getState() == on && ((ElectricalNetworkAccessor) net).wwpg$groundCount() == (member ? 1 : 0),
                        phase + " wrong membership or rebuild");
                control.prepare(32);
                net.prepare(32);
                h.assertTrue(net.size() == 34 && control.size() == 34 && net.getLeafs().isEmpty()
                        && control.getLeafs().isEmpty(), phase + " unexpected graph reduction");
                boolean referenceEdge = false, liveEdge = false;
                for (int j = 0; j < 32; ++j) {
                    String tag = phase + " sample " + j;
                    boolean hold = rebuild && j == 0;
                    try (var outer = PointScope.open(h.getLevel(), control)) {
                        referenceEdge |= referenceStep(h, fixed, outer, 32 * tick + j, tick == -1 && j == 0,
                                1000, 0, tag + " control");
                        int spent = outer.lateSpent();
                        boolean offered = outer.lateOffered();
                        double prior = fixed.rail.getVoltage();
                        try (var child = PointScope.open(h.getLevel(), net)) {
                            h.assertTrue(!PointScope.scheduled(control), tag + " stale parent");
                            liveEdge |= referenceStep(h, live, child, tick < 0 ? j - 32 : accepted, hold, g, 0, tag);
                            if (member && !hold) {
                                double current = on ? g * live.ground.getVoltage() : 0;
                                h.assertTrue(rod.conductance() == g && Math.abs(rod.current() - current) < 1e-12,
                                        tag + " wrong rod stamp or public current");
                            }
                        }
                        h.assertTrue(PointScope.scheduled(control) && !PointScope.scheduled(net)
                                && outer.lateSpent() == spent && outer.lateOffered() == offered
                                && fixed.rail.getVoltage() == prior, tag + " changed sibling circuit");
                    }
                    if (tick >= 0 && !hold) ++accepted;
                }
                h.assertTrue(tick < 0 || referenceEdge && liveEdge,
                        phase + " missing powered handoff at the 21+24k edge, control=" + referenceEdge + " live=" + liveEdge);
            }
            h.assertTrue(!PointScope.scheduled(control) && !PointScope.scheduled(net), "Leaked graph owner");
        } catch (IllegalAccessException error) {
            throw new AssertionError(error);
        } finally {
            net.cleanup();
            control.cleanup();
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void twoRodGraphRetainsItsSurvivingReferenceAndRcPhase(GameTestHelper h) {
        var net = new GraphedElectricalNetwork(true);
        try {
            var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
            net.switchBackend(backend);
            net.setPrecision(1e-7f, 1e-14f, 1e-6f, .99f);
            var pg = (ElectricalNetworkAccessor) net;
            h.assertTrue(pg.wwpg$solver().type() == backend && net.maxIterations.apply(true) == 200,
                    "Wrong solver or iteration budget");
            var b = new Board(net, true, 5);
            var low = new SwitchedWire(100f, b.ground, null, true);
            var high = new SwitchedWire(400f, null, b.rail, false); // Reversed to check signed current.
            net.addWire(low);
            int accepted = 0;
            for (int tick = -1; tick <= 6; ++tick) {
                switch (tick) {
                    case 1 -> net.addWire(high);
                    case 2 -> high.setState(true);
                    case 3 -> { low.setState(false); high.setState(false); }
                    case 4 -> high.setState(true);
                    case 5 -> net.removeWire(low);
                    case 6 -> net.removeWire(high);
                }
                boolean hasLow = tick < 5, hasHigh = tick >= 1 && tick <= 5;
                boolean lowOn = tick < 3, highOn = tick == 2 || tick == 4 || tick == 5;
                // A second ground changes the existing matrix incrementally. Even two OFF
                // rods suppress the automatic reference and stamp their physical leakage.
                double g = hasLow ? (lowOn ? .01 : 5e-9) : hasHigh ? 0 : 1000;
                double railG = hasHigh ? (highOn ? .0025 : 5e-9) : 0;
                boolean rebuild = tick == -1 || tick == 6;
                String phase = backend + " two rods tick " + tick;
                h.assertTrue(net.isDirty() == rebuild && low.getNetwork() == (hasLow ? net : null)
                        && high.getNetwork() == (hasHigh ? net : null)
                        && pg.wwpg$groundCount() == (hasLow ? 1 : 0) + (hasHigh ? 1 : 0),
                        phase + " wrong membership or rebuild");
                net.prepare(32);
                h.assertTrue(net.size() == 34 && net.getLeafs().isEmpty(), phase + " unexpected graph reduction");
                boolean edge = false;
                for (int j = 0; j < 32; ++j) {
                    String tag = phase + " sample " + j;
                    boolean hold = j == 0 && (rebuild || tick == 1 || tick == 5);
                    try (var scope = PointScope.open(h.getLevel(), net)) {
                        edge |= referenceStep(h, b, scope, tick < 0 ? j - 32 : accepted, hold, g, railG, tag);
                    }
                    if (tick < 0 || hold) continue;
                    ++accepted;
                    if (hasLow) h.assertTrue(low.getState() == lowOn && low.conductance() == g
                            && Math.abs(low.current() - (lowOn ? g * b.ground.getVoltage() : 0)) < 1e-12,
                            tag + " return rod state or current");
                    if (hasHigh) h.assertTrue(high.getState() == highOn && high.conductance() == railG
                            && Math.abs(high.current() + (highOn ? railG * b.rail.getVoltage() : 0)) < 1e-12,
                            tag + " supply rod state or current");
                }
                h.assertTrue(!PointScope.scheduled(net) && (tick < 0 || edge),
                        phase + " missing powered handoff at the 21+24k edge or leaked owner");
            }
        } catch (IllegalAccessException error) {
            throw new AssertionError(error);
        } finally {
            net.cleanup();
        }
        h.succeed();
    }

    /** A sub-nS change can move two weak earth references by tenths of a volt.
     * This deliberately tiny synthetic load is a guard check, not a soil model. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lateRecoveryRequiresAReconstructablePassiveStamp(GameTestHelper h) {
        var net = new GraphedElectricalNetwork(true);
        var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
        try {
            net.switchBackend(backend);
            net.setPrecision(1e-7f, 1e-14f, 1e-6f, .99f);
            var rail = new FloatingNode();
            var common = new FloatingNode();
            var base = new FloatingNode();
            var source = new VoltageSourceCoupling(rail, common, .01f, 0);
            net.addNodes(rail, common, base, source);
            var rod = new SwitchedWire(1f, common, null, false);
            net.addWire(rod);
            net.addWire(new SwitchedWire(1f, rail, null, false));
            var resistor = new ElectricWire(1000, base, common);
            net.addWire(resistor);
            net.addWire(new BJTWire(rail, base, common, IS, 100, .1, false));
            net.prepare(32);
            try (var scope = PointScope.open(h.getLevel(), net)) {
                net.singleTick();
                net.singleTick();
                h.assertTrue(net.isConverged() && readInputs(net) != null, "Missing clean weak-ground input");
                // Switching this rod adds only 0.556 nS. The first 12 V drive
                // must use the same reference as a fresh build of the circuit.
                rod.setResistance(180e6);
                rod.setState(true);
                source.setVoltage(12);
                net.singleTick();
                double voltage = rail.getVoltage() - common.getVoltage();
                double asWired = -voltage * 5e-9 / (5e-9 + rod.conductance());
                boolean declined = readInputs(net) == null;
                System.out.println("WWPG_WEAK_GROUND " + backend + " actual=" + common.getVoltage()
                        + " fromWire=" + asWired + " differential=" + voltage + " declined=" + declined);
                h.assertTrue(net.isConverged() && Math.abs(voltage - 12) < 1e-5
                        && Math.abs(asWired + .5 * voltage) > .30
                        && Math.abs(common.getVoltage() - asWired) < 1e-5 && !declined,
                        "Switched earth did not use its new conductance");
                // An ordinary two-terminal passive edit below PG's threshold
                // still takes PG's path. Refuse reconstruction until a full rebuild.
                double small = 1 / 1000.0005 - resistor.conductance();
                h.assertTrue(Math.abs(small) > 0 && Math.abs(small) < 1e-9, "Wrong test delta");
                resistor.setResistance(1000.0005);
                h.assertTrue(!net.isDirty() && readInputs(net) == null, "Reassembled a stale passive stamp");
                net.setDirty();
                net.prepare(32);
                net.singleTick();
                net.singleTick();
                double idle = common.getVoltage();
                boolean active = net.isConverged(), restored = readInputs(net) != null;
                System.out.println("WWPG_WEAK_REBUILD " + backend + " common=" + idle + " rail=" + rail.getVoltage()
                        + " converged=" + active + " eligible=" + restored + " target=" + asWired);
                source.setVoltage(6);
                net.singleTick();
                double half = common.getVoltage();
                source.setVoltage(12);
                net.singleTick();
                System.out.println("WWPG_WEAK_STEP " + backend + " half=" + half + " full=" + common.getVoltage()
                        + " converged=" + net.isConverged() + " eligible=" + (readInputs(net) != null));
                h.assertTrue(net.isConverged() && Math.abs(half - .5 * asWired) < 1e-5
                        && Math.abs(common.getVoltage() - asWired) < 1e-5 && readInputs(net) != null,
                        "External drive did not match the reassembled matrix");
                h.assertTrue(active && Math.abs(idle - asWired) < 1e-5 && restored, "Rebuild did not restore accurate inputs");
                // Separate the physical stamp from the solver's absolute residual tolerance.
                // Restore both OFF rods under load, then switch just one with a fixed supply.
                rod.setState(false);
                source.setVoltage(6);
                net.singleTick();
                source.setVoltage(12);
                net.singleTick();
                double bothOff = common.getVoltage();
                h.assertTrue(net.isConverged() && Math.abs(bothOff + 6) < 1e-5, "Two weak returns");
                rod.setState(true);
                for (int k = 0; k < 32; ++k) net.singleTick();
                double idleOn = common.getVoltage();
                double span = rail.getVoltage() - idleOn;
                double error = Math.abs(idleOn * rod.conductance() + rail.getVoltage() * 5e-9);
                System.out.println("WWPG_WEAK_FIXED " + backend + " off=" + bothOff + " on=" + idleOn
                        + " ideal=" + asWired + " span=" + span + " imbalanceA=" + error);
                h.assertTrue(net.isConverged() && Math.abs(span - voltage) < 1e-5
                        && idleOn >= bothOff - 1e-5 && idleOn <= asWired + 1e-5
                        && error <= Math.abs(bothOff * (rod.conductance() - 5e-9)) + 1e-13,
                        "Fixed supply or ground imbalance worsened");
                source.setVoltage(6);
                net.singleTick();
                h.assertTrue(net.isConverged() && Math.abs(common.getVoltage() - .5 * asWired) < 1e-5,
                        "Reactivated drive lost its switched reference");
                net.alterConductanceMatrix(rail.getIndex(), rail.getIndex(), 1e-5);
                h.assertTrue(readInputs(net) == null, "Accepted an external change missing from the wires");
            }
            // PG cleanup detaches the solver before the last wire callbacks.
            // Both switched grounds still belong to the network during this interval.
            net.cleanup();
            h.assertTrue(!net.isDirty() && rod.getNetwork() == net
                    && ((ElectricalNetworkAccessor) net).wwpg$solver() == null, "Wrong teardown state");
            rod.setState(false);
            h.assertTrue(!rod.getState() && rod.getNetwork() == net, "Detached switch");
            net.removeWire(rod);
            h.assertTrue(!rod.getState() && rod.getNetwork() == null, "Failed ground teardown");
        } finally {
            net.cleanup();
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lateRecoveryRejectsInterruptedOrEditedAssembly(GameTestHelper h) {
        var net = new ElectricalNetwork(true);
        var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
        try {
            net.switchBackend(backend);
            var state = (PointScope.PassiveStamps) net;
            var a = new FloatingNode();
            var b = new FloatingNode();
            net.addNodes(a, b, new VoltageSourceCoupling(a, b, 1f, 1));
            var marker = new IllegalStateException("test interruption");
            var probe = new ElectricWire(10, a, b) {
                boolean edit, interrupt;
                @Override public void stamp(IAdmittanceAdder add, double g) {
                    super.stamp(add, g);
                    if (edit || interrupt) {
                        h.assertTrue(!state.np$canReassemble(), "Trusted partial matrix");
                        if (interrupt) throw marker;
                        net.alterConductanceMatrix(a.getIndex(), a.getIndex(), 1e-6);
                    }
                }
            };
            net.addWire(probe);
            net.prepare(16);
            h.assertTrue(state.np$canReassemble(), "Failed initial assembly");
            probe.edit = true;
            net.setDirty();
            net.prepare(16);
            h.assertTrue(!state.np$canReassemble(), "Lost an external edit during assembly");
            probe.edit = false;
            net.setDirty();
            net.prepare(16);
            h.assertTrue(state.np$canReassemble(), "Expected clean assembly");
            probe.interrupt = true;
            net.setDirty();
            try {
                net.prepare(16);
                throw new AssertionError("Lost assembly failure");
            } catch (IllegalStateException error) {
                if (error != marker) throw error;
            }
            h.assertTrue(!state.np$canReassemble(), "Trusted interrupted assembly");
            probe.interrupt = false;
            net.setDirty();
            net.prepare(16);
            h.assertTrue(state.np$canReassemble(), "Failed assembly recovery");
        } finally {
            net.cleanup();
        }
        h.succeed();
    }
}

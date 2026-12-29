package org.cha0scollective.wwpg.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.patryk3211.powergrid.config.CSolver;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.patryk3211.powergrid.electricity.sim.special.CompoundWire;
import org.patryk3211.powergrid.electricity.sim.node.CurrentSourceWire;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.special.PentodeWire;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.patryk3211.powergrid.circuits.components.Components;
import org.patryk3211.powergrid.electricity.GlobalElectricNetworks;
import org.patryk3211.powergrid.electricity.WorldNetworks;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Reproduces the native three-node stamp reached when an assembly stops ticking. */
@GameTestHolder("wwpg_coupled")
@PrefixGameTestTemplate(false)
public final class CoupledNodeRemovalGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void nonlinearIncrementalGuardsFollowCurrentTerminalsAndRecovery(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        network.switchBackend(CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE")));
        network.warmUp(-1);
        try {
            var collector = new FloatingNode(); var emitter = new FloatingNode(); var base = new FloatingNode();
            network.addNodes(collector, emitter, base);
            network.addWire(new ElectricWire(.005, emitter, null));
            network.addWire(new ElectricWire(50, collector, emitter));
            supply(network, collector, emitter, 12); supply(network, base, emitter, 0);
            var bjt = new BJTWire(collector, base, emitter, 1e-12, 100, .01, false);
            network.addWire(bjt); network.prepare(16);
            var wires = nonlinearParts(bjt);
            var access = (org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor) network;
            for (var wire : wires) {
                network.setDirty(); network.prepare(16);
                int before = access.wwpg$conductanceUpdates();
                network.updateConductance(wire, 1);
                h.assertTrue(!network.isDirty() && access.wwpg$conductanceUpdates() == before + 1,
                        "A healthy native nonlinear stamp was lost");
                // Even a zero change must detect a departed terminal before PG's no-op branch.
                for (var node : wire.coupledNodes()) {
                    int index = node.getIndex(); before = access.wwpg$conductanceUpdates();
                    node.assignIndex(-1); network.updateConductance(wire, 0);
                    h.assertTrue(network.isDirty() && access.wwpg$conductanceUpdates() == before,
                            "A zero update bypassed a native nonlinear terminal");
                    node.assignIndex(index); network.prepare(16);
                }
            }
            network.makeLeaf(base, emitter); network.prepare(16);
            for (var wire : wires) {
                boolean held = wire.coupledNodes().contains(base);
                int before = access.wwpg$conductanceUpdates(); network.updateConductance(wire, 1);
                h.assertTrue(!network.isDirty() && access.wwpg$conductanceUpdates() == before + (held ? 0 : 1),
                        "Native nonlinear leaf ownership changed");
                network.setDirty(); network.prepare(16);
            }
            network.removeLeaf(base); network.prepare(16);
            for (int i = 0; i < 16; i++) network.singleTick();
            BoardComponentGameTests.near(h, collector.getVoltage() - emitter.getVoltage(), 12, .01,
                    "Native nonlinear guard recovery changed the powered circuit");
            h.assertTrue(network.isConverged(), "Native nonlinear circuit did not recover");
        } finally { network.cleanup(); }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void incrementalGuardsPreserveCustomGroundAndReplacedEndpoints(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        network.switchBackend(CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE")));
        network.warmUp(-1);
        try {
            var positive = new FloatingNode(); var negative = new FloatingNode(); var control = new FloatingNode();
            network.addNodes(positive, negative, control);
            network.addWire(new ElectricWire(.005, negative, null));
            network.addWire(new ElectricWire(50, positive, negative));
            supply(network, positive, negative, 12); supply(network, control, negative, 1);
            var known = new CompoundWire.ConductanceWire(positive, negative);
            network.addWire(known); network.prepare(16);
            known.setNode1(control); network.prepare(16);
            int originalIndex = positive.getIndex(); positive.assignIndex(-1);
            var access = (org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor) network;
            int before = access.wwpg$conductanceUpdates(); network.updateConductance(known, 1);
            h.assertTrue(!network.isDirty() && access.wwpg$conductanceUpdates() == before + 1,
                    "An old endpoint was retained after native wire replacement");
            positive.assignIndex(originalIndex); network.setDirty(); network.prepare(16);
            var extra = new FloatingNode();
            var customConductance = new CompoundWire.ConductanceWire(positive, negative) {
                @Override public java.util.Collection<org.patryk3211.powergrid.electricity.sim.node.IElectricNode> coupledNodes() {
                    return java.util.List.of(extra, positive, negative);
                }
            };
            var customBjt = new BJTWire(positive, control, negative, 1e-12, 100, .01, false) {
                @Override public java.util.Collection<org.patryk3211.powergrid.electricity.sim.node.IElectricNode> coupledNodes() {
                    return java.util.List.of(extra, positive, control, negative);
                }
            };
            for (var wire : java.util.List.of(customConductance, customBjt)) {
                before = access.wwpg$conductanceUpdates(); network.updateConductance(wire, 0);
                h.assertTrue(network.isDirty() && access.wwpg$conductanceUpdates() == before,
                        "Custom native wire terminals were bypassed");
                network.prepare(16);
            }
            // Isolated 5 A source with a 1 S return. Adding 0.25 S gives 4 V and 1 A.
            var tap = new FloatingNode();
            network.addNode(tap);
            var source = new CurrentSourceWire(tap, null, 1.0);
            source.setCurrent(5);
            network.addWire(source);
            network.prepare(16);
            for (boolean reversed : new boolean[]{false, true}) {
                var load = reversed ? new CompoundWire.ConductanceWire(null, tap)
                        : new CompoundWire.ConductanceWire(tap, null);
                network.addWire(load);
                before = access.wwpg$conductanceUpdates();
                load.setConductance(.25);
                load.setConductance(.25);
                h.assertTrue(!network.isDirty() && access.wwpg$conductanceUpdates() == before + 1,
                        "Grounded conductance change must stamp once, ignoring the repeated value");
                network.calculate(16);
                h.assertTrue(network.isConverged(), "Grounded load did not converge");
                BoardComponentGameTests.near(h, tap.getVoltage(), 4, 1e-6, "Grounded load voltage");
                BoardComponentGameTests.near(h, load.current(), reversed ? -1 : 1, 1e-6, "Signed ground current");
                BoardComponentGameTests.near(h, load.internalPower(), 4, 1e-6, "Grounded load power");
                before = access.wwpg$conductanceUpdates();
                load.remove();
                h.assertTrue(!network.isDirty() && access.wwpg$conductanceUpdates() == before + 1,
                        "Grounded load removal must subtract its stamp once");
                network.calculate(16);
                h.assertTrue(network.isConverged(), "Open circuit did not converge");
                BoardComponentGameTests.near(h, tap.getVoltage(), 5, 1e-6, "Voltage after ground load removal");

                extra.assignIndex(tap.getIndex());
                var stale = reversed ? new CompoundWire.ConductanceWire(null, extra)
                        : new CompoundWire.ConductanceWire(extra, null);
                before = access.wwpg$conductanceUpdates();
                network.updateConductance(stale, .25);
                h.assertTrue(network.isDirty() && access.wwpg$conductanceUpdates() == before,
                        "Foreign ground endpoint reused an occupied index");
                network.prepare(16);
            }
            before = access.wwpg$conductanceUpdates();
            boolean rejected = false;
            try { network.updateConductance(new CompoundWire.ConductanceWire(null, null), 1); }
            catch (NullPointerException expected) { rejected = true; }
            h.assertTrue(rejected && !network.isDirty() && access.wwpg$conductanceUpdates() == before,
                    "Two absent endpoints must be rejected without changing the matrix");
        } finally { network.cleanup(); }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void scheduledBjtLeakageFollowsOnlyTheCurrentNetwork(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        var other = new ElectricalNetwork(false);
        var backend = CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE"));
        try {
            network.switchBackend(backend);
            network.warmUp(-1);
            var c = new FloatingNode(); var b = new FloatingNode(); var e = new FloatingNode();
            network.addNodes(c, b, e);
            network.addWire(new ElectricWire(.005, e, null));
            network.addWire(new ElectricWire(10000, b, e));
            network.addWire(new ElectricWire(10000, c, e));
            supply(network, c, e, 12);
            var q = new BJTWire(c, b, e, 1e-12, 100, .1, false);
            var custom = new BJTWire(c, b, e, 1e-12, 100, .1, false) {};
            network.addWire(q);
            network.addWire(custom);
            network.prepare(16);
            var branch = nonlinearParts(q).get(2);
            var customBranch = nonlinearParts(custom).get(2);
            h.assertTrue(q instanceof np.NominalBjt, "Audited PG transistor callback missing");
            q.startIteration(101);
            h.assertTrue(branch.conductance() == .001, "Direct PG behavior changed");
            try (var ignored = np.PointScope.open(h.getLevel(), network)) {
                for (int i : new int[]{101, 100, 101, 101, 199}) {
                    q.startIteration(i);
                    h.assertTrue(branch.conductance() == 1e-6, "Transient load on late iteration " + i);
                }
                custom.startIteration(101);
                h.assertTrue(customBranch.conductance() == .001, "Custom transistor was modified");
                try (var nested = np.PointScope.open(h.getLevel(), other)) {
                    q.startIteration(101);
                    h.assertTrue(branch.conductance() == .001, "Other network captured this transistor");
                }
                q.startIteration(101);
                h.assertTrue(branch.conductance() == 1e-6, "Failed to resume parent network");
            }
            q.startIteration(101);
            h.assertTrue(branch.conductance() == .001, "Leaked schedule into direct PG");
            h.succeed();
        } finally {
            other.cleanup();
            network.cleanup();
        }
    }

    private static java.util.List<AbstractElectricWire> nonlinearParts(BJTWire bjt) {
        var result = new java.util.ArrayList<AbstractElectricWire>(); result.add(bjt);
        try {
            for (var name : java.util.List.of("collectorBase", "collectorEmitterR", "collectorEmitter", "emitterCollector")) {
                var field = BJTWire.class.getDeclaredField(name); field.setAccessible(true);
                result.add((AbstractElectricWire) field.get(bjt));
            }
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
        return result;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void incrementalThirdTerminalChecksFollowLeafChangesAndRebuilds(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        network.switchBackend(CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE")));
        network.warmUp(-1);
        try {
            var positive = new FloatingNode(); var negative = new FloatingNode(); var control = new FloatingNode();
            network.addNodes(positive, negative, control);
            network.addWire(new ElectricWire(.005, negative, null));
            network.addWire(new ElectricWire(1, control, negative));
            supply(network, positive, negative, 12);
            var stamps = new AtomicInteger();
            var load = new ElectricWire(10, positive, negative) {
                @Override public java.util.Collection<org.patryk3211.powergrid.electricity.sim.node.IElectricNode> coupledNodes() {
                    return java.util.List.of(positive, negative, control);
                }
                @Override public void stamp(org.patryk3211.powergrid.electricity.sim.solver.IAdmittanceAdder add, double change) {
                    stamps.incrementAndGet(); super.stamp(add, change);
                }
            };
            network.addWire(load); network.prepare(16); network.singleTick();
            BoardComponentGameTests.near(h, load.current(), 12.0/10.001, .00001, "Initial three-terminal load");
            int before = stamps.get(); load.setResistance(20);
            h.assertTrue(stamps.get() == before + 1, "Empty leaf map lost a live incremental stamp");
            network.singleTick();
            BoardComponentGameTests.near(h, load.current(), 12.0/20.001, .00001, "Updated three-terminal load");
            network.makeLeaf(control, negative); network.prepare(16);
            before = stamps.get(); load.setResistance(30);
            h.assertTrue(stamps.get() == before, "A reduced third terminal reached an incremental stamp");
            network.removeLeaf(control); network.prepare(16); network.singleTick();
            BoardComponentGameTests.near(h, load.current(), 12.0/30.001, .00001, "Load after third-terminal restoration");
            before = stamps.get(); int controlIndex = control.getIndex();
            control.assignIndex(-1); network.updateConductance(load, 1);
            h.assertTrue(network.isDirty() && stamps.get() == before,
                    "A departed third terminal was not held for the full rebuild");
            // Repair the injected stale index before rebuilding; leaving a node
            // unassigned deliberately asks PG to discard its stale wires.
            control.assignIndex(controlIndex);
            network.prepare(16); network.singleTick();
            BoardComponentGameTests.near(h, load.current(), 12.0/30.001, .00001, "Load after stale-index rebuild");
        } finally { network.cleanup(); }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void customNetworkLeafOverrideStillGuardsThirdTerminal(GameTestHelper h) {
        var control = new FloatingNode();
        var network = new ElectricalNetwork(false) {
            @Override public boolean isLeaf(org.patryk3211.powergrid.electricity.sim.node.IElectricNode node) {
                return node == control || super.isLeaf(node);
            }
        };
        network.switchBackend(CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE")));
        network.warmUp(-1);
        try {
            var positive = new FloatingNode(); var negative = new FloatingNode();
            network.addNodes(positive, negative, control);
            network.addWire(new ElectricWire(10, positive, negative));
            network.addWire(new ElectricWire(.005, negative, null));
            supply(network, positive, negative, 12);
            var stamps = new AtomicInteger();
            var load = new ElectricWire(10, positive, negative) {
                @Override public java.util.Collection<org.patryk3211.powergrid.electricity.sim.node.IElectricNode> coupledNodes() {
                    return java.util.List.of(positive, negative, control);
                }
                @Override public void stamp(org.patryk3211.powergrid.electricity.sim.solver.IAdmittanceAdder add, double change) {
                    stamps.incrementAndGet(); super.stamp(add, change);
                }
            };
            // No leaf-map entry exists: the override alone must hold the stamp.
            network.prepare(16);
            h.assertTrue(!network.isDirty(), "Custom network must be ready for an incremental update");
            network.updateConductance(load, 1);
            h.assertTrue(stamps.get() == 0, "Empty-map shortcut bypassed a custom network's leaf override");
            var nativeBjt = new BJTWire(control, positive, negative, 1e-12, 100, .01, false);
            var access = (org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor) network;
            int before = access.wwpg$conductanceUpdates();
            for (var wire : nonlinearParts(nativeBjt)) network.updateConductance(wire, 1);
            h.assertTrue(access.wwpg$conductanceUpdates() == before && !network.isDirty(),
                    "Exact native nonlinear types bypassed a custom network's leaf override");
        } finally { network.cleanup(); }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void poweredPentodeRemovalWithReducedControlNodeKeepsRemainingCircuitValid(GameTestHelper h) {
        var network = new ElectricalNetwork(false);
        network.switchBackend(CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE")));
        network.warmUp(-1);
        try {
            var cathode = new FloatingNode(); var anode = new FloatingNode();
            var grid = new FloatingNode(); var screen = new FloatingNode();
            network.addNodes(cathode, anode, grid, screen);
            network.addWire(new ElectricWire(.005, cathode, null));
            supply(network, anode, cathode, 100);
            supply(network, grid, cathode, 0);
            supply(network, screen, cathode, 100);
            var tube = new PentodeWire(8, 6000, 4500, 48, 12, 1.35f, .1f,
                    cathode, anode, grid, screen);
            network.addWire(tube);
            for (int i = 0; i < 80; i++) { network.prepare(16); for (int j = 0; j < 16; j++) network.singleTick(); }
            h.assertTrue(tube.current() > .001, "Removal control must begin with a conducting native pentode");
            network.makeLeaf(grid, cathode);
            network.prepare(16);
            h.assertTrue(network.isLeaf(grid) && grid.getIndex() == -1 && !network.isDirty()
                            && cathode.getIndex() >= 0 && anode.getIndex() >= 0,
                    "The control terminal must be reduced while both plate stamp terminals remain in the matrix");
            // PG's full rebuild skips every stamp touching this leaf. Incremental subtraction must do the same.
            tube.remove();
            h.assertTrue(tube.getNetwork() == null, "Native compound removal retained the parent network");
            for (int i = 0; i < 4; i++) { network.prepare(16); for (int j = 0; j < 16; j++) network.singleTick(); }
            BoardComponentGameTests.near(h, anode.getVoltage() - cathode.getVoltage(), 100, .1,
                    "Remaining supply after reduced-grid pentode removal");
            network.removeLeaf(grid);
            var replacement = new PentodeWire(8, 6000, 4500, 48, 12, 1.35f, .1f,
                    cathode, anode, grid, screen);
            network.addWire(replacement);
            for (int i = 0; i < 80; i++) { network.prepare(16); for (int j = 0; j < 16; j++) network.singleTick(); }
            h.assertTrue(replacement.current() > .001 && !network.isLeaf(grid),
                    "Restoring a native control terminal failed to restore tube conduction");
            h.assertTrue(((org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor) network).wwpg$solver().type()
                            == CSolver.SolverBackend.valueOf(System.getProperty("wwpg.test.backend", "NATIVE")),
                    "Native tube regression ran a different backend");
            org.cha0scollective.wwpg.WorldWidePowerGrid.LOGGER.info("COUPLED_NODE_REMOVAL_PASSED: backend={}, reducedControl=true, replacementCurrent={}",
                    System.getProperty("wwpg.test.backend"), replacement.current());
        } finally { network.cleanup(); }
        h.assertTrue(org.cha0scollective.wwpg.bridge.SolverAudit.ceeAttempts() == 0, "CEE attempted a second solve");
        h.succeed();
    }
    private static void supply(ElectricalNetwork network, FloatingNode positive, FloatingNode negative, double volts) {
        var source = new CurrentSourceWire(positive, negative, 1000);
        source.setCurrent(volts * 1000);
        network.addWire(source);
    }

    @GameTest(template = "empty", timeoutTicks = 3000)
    public static void mixedPentodeAssemblySurvivesFiveActualChunkCyclesAndColdRestart(GameTestHelper h) throws java.io.IOException {
        var level = h.getLevel();
        var origin = new BlockPos(120000, 62, 60000);
        var center = new ChunkPos(origin);
        var snapshot = Path.of("pentode-before-restart.nbt");
        boolean restore = System.getProperty("wwpg.test.restartPhase", "SETUP").equals("VERIFY");
        force(h, center, true);
        BoardFixture[] fixture = {new BoardFixture(h, Components.PENTODE.get(), p -> {}, origin, restore)};
        var schematic = restore ? NbtIo.readCompressed(snapshot, NbtAccounter.unlimitedHeap()) : null;
        if (restore) h.assertTrue(schematic.equals(fixture[0].board.getSchematic().serializeNbt(level.registryAccess())),
                "Cold restart changed native pentode identities, settings or traces before first solve");
        var unloads = new AtomicInteger();
        Consumer<ChunkEvent.Unload> listener = e -> {
            if (e.getLevel() == level && e.getChunk().getPos().equals(center)) unloads.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Unload.class, listener);
        Set<WorldNetworks.PartId> ids = new HashSet<>();
        var sequence = h.startSequence().thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(center.toLong()),
                "Waiting for pentode wire entities")).thenExecute(() -> {
            if (restore) return;
            var f = fixture[0]; f.connect();
            ShowroomTools.scroll(h, f.supply(2), 100000); f.resistance(2, 10000);
            ShowroomTools.scroll(h, f.supply(3), 6000); f.resistance(3, .01); f.resistance(4, .01);
            ShowroomTools.scroll(h, f.supply(5), 100000); f.resistance(5, 1000);
        }).thenIdle(70).thenWaitUntil(() -> h.assertTrue(fixture[0].current() > .0001,
                "Mixed pentode must conduct before unloading")).thenExecute(() -> {
            ids.addAll(wireIds(h, fixture[0]));
            h.assertTrue(ids.size() == 12, "Expected two native PG wires for each of six pentode pads");
        });
        for (int cycle = 1; cycle <= 5; cycle++) {
            int pass = cycle;
            net.minecraft.nbt.CompoundTag[] before = {null};
            sequence.thenExecute(() -> {
                before[0] = fixture[0].board.getSchematic().serializeNbt(level.registryAccess());
                level.getDataStorage().save(); level.getChunkSource().save(true); force(h, center, false);
            }).thenIdle(330).thenWaitUntil(() -> {
                level.getChunkSource().tick(() -> true, true);
                h.assertTrue(level.getChunkSource().getChunkNow(center.x, center.z) == null && unloads.get() >= pass,
                        "Waiting for actual nonlinear assembly unload " + pass);
            }).thenExecute(() -> {
                DelayedEntityLoads.hold(level, center, 60); force(h, center, true);
                fixture[0] = new BoardFixture(h, Components.PENTODE.get(), p -> {}, origin, true);
                h.assertTrue(before[0].equals(fixture[0].board.getSchematic().serializeNbt(level.registryAccess())),
                        "Actual nonlinear unload changed native identities or design before resumed solving");
            }).thenIdle(20).thenExecute(() -> h.assertTrue(!level.areEntitiesLoaded(center.toLong()),
                    "Nonlinear cycle did not exercise delayed wire loading"))
                    .thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(center.toLong()), "Waiting for restored pentode wires"))
                    .thenIdle(70).thenWaitUntil(() -> h.assertTrue(fixture[0].current() > .0001,
                            "Actual nonlinear unload failed to restore mixed tube conduction"))
                    .thenExecute(() -> {
                        h.assertTrue(ids.equals(wireIds(h, fixture[0])), "Nonlinear assembly reload changed or duplicated PG wire identities");
                        org.cha0scollective.wwpg.WorldWidePowerGrid.LOGGER.info("PENTODE_ACTUAL_CYCLE: backend={}, cycle={}, unloads={}, current={}",
                                System.getProperty("wwpg.test.backend"), pass, unloads.get(), fixture[0].current());
                    });
        }
        sequence.thenExecute(() -> {
            try { NbtIo.writeCompressed(fixture[0].board.getSchematic().serializeNbt(level.registryAccess()), snapshot); }
            catch (java.io.IOException error) { throw new IllegalStateException(error); }
            NeoForge.EVENT_BUS.unregister(listener); force(h, center, false); DynamicGameTests.audit(h);
        }).thenSucceed();
    }
    private static void force(GameTestHelper h, ChunkPos center, boolean value) {
        for (int x = center.x - 1; x <= center.x + 1; x++) for (int z = center.z - 1; z <= center.z + 1; z++) {
            h.getLevel().setChunkForced(x, z, value);
            if (value) h.getLevel().getChunk(x, z);
        }
    }
    private static Set<WorldNetworks.PartId> wireIds(GameTestHelper h, BoardFixture f) {
        var ids = new HashSet<WorldNetworks.PartId>();
        var world = GlobalElectricNetworks.getWorldNetworks(h.getLevel());
        for (int pad : f.pads()) {
            var parts = world.findConnectedWires(new BlockWireEndpoint(f.boardPosition, f.port(pad)));
            if (parts != null) for (var p : parts) ids.add(p.persistentOwnerId);
            var feed = world.findConnectedWires(new BlockWireEndpoint(f.supply(pad), 1));
            if (feed != null) for (var p : feed) ids.add(p.persistentOwnerId);
        }
        return ids;
    }
}

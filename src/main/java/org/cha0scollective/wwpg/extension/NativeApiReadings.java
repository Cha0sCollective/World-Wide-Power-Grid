package org.cha0scollective.wwpg.extension;

import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.cha0scollective.wwpg.experimental.SolvedRows;
import org.cha0scollective.wwpg.api.MeasurementStatus;
import org.cha0scollective.wwpg.api.NodeResult;
import org.cha0scollective.wwpg.api.TickContext;
import org.cha0scollective.wwpg.api.VoltageMeasurement;
import org.cha0scollective.wwpg.wiring.Terminals;
import org.cha0scollective.wwpg.wiring.LineVoltages;
import org.patryk3211.powergrid.collections.ModdedConfigs;
import org.patryk3211.powergrid.electricity.GlobalElectricNetworks;
import org.patryk3211.powergrid.electricity.WorldNetworks;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;
import org.patryk3211.powergrid.electricity.base.ElectricBlock;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.deviceconnector.BridgeElectricBehaviour;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.sim.special.TransmissionLine;
import org.patryk3211.powergrid.electricity.transformer.TransformerMediumBlock;
import org.patryk3211.powergrid.electricity.transformer.TransformerMediumBlockEntity;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;

import java.util.*;

/** Read-only terminal snapshots from the existing PG schedule, including native devices. */
public final class NativeApiReadings {
    private static final Map<ServerLevel, NativeApiReadings> WORLDS = new IdentityHashMap<>();
    private static final Object EARTH_REFERENCE = new Object();
    private enum GeometryScope { OWNER, SNAPSHOT, LEVEL, TROUGH_EXTENSION, PANEL_EXTENSION }
    private static final ClassValue<GeometryScope> GEOMETRY_SCOPE = new ClassValue<>() {
        @Override protected GeometryScope computeValue(Class<?> type) {
            if (type.getName().startsWith("com.nolanbaker.pgmodernized.")) return modernizedGeometry(type);
            if (!type.getName().startsWith("org.patryk3211.powergrid.")) return GeometryScope.OWNER;
            try {
                boolean inherited = type.getMethod("terminalCount").getDeclaringClass() == ElectricBlock.class
                        && type.getMethod("terminal", BlockState.class, int.class).getDeclaringClass() == ElectricBlock.class
                        && type.getMethod("terminalIndexAt", BlockState.class, net.minecraft.world.phys.Vec3.class)
                                .getDeclaringClass() == IElectric.class;
                return inherited ? GeometryScope.SNAPSHOT : GeometryScope.OWNER;
            } catch (ReflectiveOperationException | SecurityException error) { return GeometryScope.OWNER; }
        }
    };

    private static GeometryScope modernizedGeometry(Class<?> type) {
        var mods = net.neoforged.fml.ModList.get();
        if (mods == null
                || mods.getModContainerById("powergrid_modernized")
                        .filter(mod -> "0.142.0".equals(mod.getModInfo().getVersion().toString())).isEmpty()
                || mods.getModContainerById("powergrid")
                        .filter(mod -> "0.6.2".equals(mod.getModInfo().getVersion().toString())).isEmpty())
            return GeometryScope.OWNER;

        return switch (type.getName()) {
            // Only these blocks use immutable geometry determined by the block state.
            case "com.nolanbaker.pgmodernized.conduit.ChasewayBlock",
                 "com.nolanbaker.pgmodernized.device.gear.GearCellBlock",
                 "com.nolanbaker.pgmodernized.conduit.ConduitBoxBlock",
                 "com.nolanbaker.pgmodernized.conduit.CeilingConduitBoxBlock",
                 "com.nolanbaker.pgmodernized.device.breaker.BreakerPanelBlock",
                 "com.nolanbaker.pgmodernized.conduit.trough.WireTroughBlock" -> GeometryScope.LEVEL;
            case "com.nolanbaker.pgmodernized.conduit.trough.WireTroughExtensionBlockEntity" -> GeometryScope.TROUGH_EXTENSION;
            case "com.nolanbaker.pgmodernized.device.breaker.PanelExtensionBlockEntity",
                 "com.nolanbaker.pgmodernized.device.controls.ControlsExtensionBlockEntity" -> GeometryScope.PANEL_EXTENSION;
            default -> GeometryScope.OWNER;
        };
    }

    private final ServerLevel level;
    private final WorldNetworks world;
    private TickContext context;
    private int serverTick;
    private FrameTable frames = new FrameTable(), previousFrames = new FrameTable();
    private final Map<BlockPos, Owner> owners = new HashMap<>();
    // Bounded by the registered block states. Never retain positions, nodes,
    // owners or readings here. Dropped with the recorder on world replacement.
    private final Map<BlockState, IntSet> modernizedIds = new IdentityHashMap<>();
    private final Map<ElectricalNetwork, NetworkSamples> networks = new IdentityHashMap<>();
    private final Map<ElectricalNetwork, Object> references = new IdentityHashMap<>();
    private ReferenceGroups referenceGroups = new ReferenceGroups();
    private final Map<TransmissionLine, LineFrame> lines = new IdentityHashMap<>();
    private boolean finished;

    record Key(BlockPos pos, int nativeId) {
        Key { pos = pos.immutable(); }
    }

    private NativeApiReadings(ServerLevel level, TickContext context) {
        this.level = level;
        this.context = context;
        serverTick = level.getServer().getTickCount();
        world = GlobalElectricNetworks.getWorldNetworks((LevelAccessor) level);
    }

    /** Run after all native preTick topology/matrix preparation and before the first solve. */
    public static void prepare(ServerLevel level, TickContext context) {
        var recorder = WORLDS.get(level);
        if (recorder == null || recorder.world != GlobalElectricNetworks.getWorldNetworks((LevelAccessor)level)) {
            recorder = new NativeApiReadings(level, context);
            WORLDS.put(level, recorder);
        } else {
            recorder.context = context;
            recorder.serverTick = level.getServer().getTickCount();
            var scratch = recorder.previousFrames;
            recorder.previousFrames = recorder.frames;
            recorder.frames = scratch;
            recorder.frames.clear(); recorder.owners.clear(); recorder.networks.clear();
            recorder.references.clear(); recorder.lines.clear();
            recorder.referenceGroups = new ReferenceGroups(); recorder.finished = false;
        }
        if (recorder.world != null) recorder.snapshot(recorder.previousFrames);
    }

    private void snapshot(FrameTable previous) {
        // PG's inherited geometry is shared only within this preparation pass.
        var nativeTerminals = new IdentityHashMap<BlockState, IntSet>();
        // A native explicit ground gives a shared reference. Otherwise unrelated
        // floating circuits retain distinct solver references.
        var bridge = org.cha0scollective.wwpg.bridge.Bridges.get(level);
        var grounded = bridge.physicalReferenceNetworks(world.subnetworks);
        for (var network : world.subnetworks) references.put(network, grounded.contains(network) ? EARTH_REFERENCE : network);
        for (var line : world.transmissionLines.values()) {
            var first = line.getNode1().getNetwork();
            var second = line.getNode2().getNetwork();
            if (first != null && second != null) unite(first, second);
        }
        for (var entry : List.copyOf(world.globalExternalNodes.entrySet())) {
            if (!(entry.getKey() instanceof BlockWireEndpoint endpoint)) continue;
            Owner owner;
            try { owner = owners.computeIfAbsent(endpoint.getPos(), pos -> owner(pos, nativeTerminals)); }
            catch (RuntimeException | LinkageError error) {
                var state = Terminals.loadedState(level, endpoint.getPos());
                var entity = ApiTerminals.loadedBlockEntity(level, endpoint.getPos());
                var invalid = new Frame(new Key(endpoint.getPos(), endpoint.getTerminal()), entry.getValue(), state.getBlock(),
                        entity == null ? state.getBlock() : entity, context.substeps());
                invalid.unavailable(MeasurementStatus.ISOLATED, "Terminal geometry is invalid: " + error.getClass().getSimpleName());
                frames.add(endpoint, invalid); continue;
            }
            if (owner == null) continue;
            var state = owner.state;
            Object anchor = owner.entity == null ? state.getBlock() : owner.entity;
            var frame = previous.bind(frames.ordered.size(), endpoint.getPos(), endpoint.getTerminal(),
                    entry.getValue(), state.getBlock(), anchor, context.substeps());
            frames.add(endpoint, frame);
            try {
                if (owner.nativeIds != null) {
                    if (!owner.nativeIds.contains(endpoint.getTerminal()) && !ownsNativeTerminal(owner, endpoint, frame.node)) {
                        frame.unavailable(MeasurementStatus.NOT_READY, "Native terminal is unavailable"); continue;
                    }
                } else if (owner.ceeIds != null) {
                    if (!owner.ceeIds.contains(endpoint.getTerminal())) {
                        frame.unavailable(MeasurementStatus.NOT_READY, "CEE terminal is unavailable"); continue;
                    }
                    var isolation = bridge.isolatedTerminalReason(endpoint.getPos(), endpoint.getTerminal());
                    if (isolation.isPresent()) {
                        frame.unavailable(MeasurementStatus.ISOLATED, isolation.get()); continue;
                    }
                } else if (!ownsNativeTerminal(owner, endpoint, frame.node)) {
                    var api = owner.api;
                    if (api == null || api.ownerChanged() || api.terminalDefinition(endpoint.getTerminal()) == null) {
                        frame.unavailable(MeasurementStatus.NOT_READY, "Extension terminal is unavailable"); continue;
                    }
                    frame.extension = true;
                }
                var network = frame.node.getNetwork();
                if (org.cha0scollective.wwpg.bridge.RestorationCoordinator.paused(network)) {
                    frame.unavailable(MeasurementStatus.NOT_READY, "Circuit is restoring its chunks and wires"); continue;
                }
                if (network != null) {
                    frame.reference = reference(network);
                    samples(network).direct.add(frame);
                } else {
                    var line = world.findLineMiddle(frame.node);
                    if (line == null || line.getNode1().getNetwork() == null || line.getNode2().getNetwork() == null) {
                        frame.unavailable(MeasurementStatus.NOT_READY, "Terminal is not in a prepared circuit"); continue;
                    }
                    var first = line.getNode1().getNetwork();
                    var second = line.getNode2().getNetwork();
                    var lineFrame = lines.get(line);
                    if (lineFrame == null) {
                        lineFrame = new LineFrame(line, samples(first), samples(second));
                        lines.put(line, lineFrame);
                    }
                    frame.fraction = lineFrame.fractions.getOrDefault(frame.node, 1d);
                    if (org.cha0scollective.wwpg.bridge.RestorationCoordinator.paused(first) || org.cha0scollective.wwpg.bridge.RestorationCoordinator.paused(second)) {
                        frame.unavailable(MeasurementStatus.NOT_READY, "Circuit is restoring its chunks and wires"); continue;
                    }
                    frame.reference = reference(first);
                    if (lineFrame.frames.isEmpty()) {
                        lineFrame.first.lines.add(lineFrame);
                        if (lineFrame.second != lineFrame.first) lineFrame.second.lines.add(lineFrame);
                    }
                    lineFrame.frames.add(frame);
                }
            } catch (RuntimeException | LinkageError error) {
                frame.unavailable(MeasurementStatus.ISOLATED, "Terminal geometry is invalid: " + error.getClass().getSimpleName());
            }
        }
    }
    private NetworkSamples samples(ElectricalNetwork network) {
        return networks.computeIfAbsent(network, NetworkSamples::new);
    }

    private record Owner(BlockState state, BlockEntity entity, IntSet nativeIds, IntSet ceeIds, ApiElectric api) { }

    /** Battery/generator controllers own nodes exposed physically by a proxy elsewhere. */
    private static boolean ownsNativeTerminal(Owner owner, BlockWireEndpoint endpoint, OwnedFloatingNode node) {
        if (!(owner.entity instanceof ElectricBlockEntity entity)) return false;
        var behaviour = entity.getElectricBehaviour();
        // Only the actual native owner qualifies; never traverse a proxy or
        // initialize a connector merely to collect a controller's samples.
        return behaviour != null && behaviour.getClass() == ElectricBehaviour.class
                && behaviour.hasTerminal(endpoint.getTerminal()) && behaviour.getTerminal(endpoint.getTerminal()) == node;
    }
    private Owner owner(BlockPos pos, Map<BlockState, IntSet> nativeTerminals) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        long chunkPos = ChunkPos.asLong(pos);
        if (chunk == null || !level.getChunkSource().isPositionTicking(chunkPos) || !level.areEntitiesLoaded(chunkPos)) return null;
        var state = chunk.getBlockState(pos);
        var entity = chunk.getBlockEntity(pos, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK);
        if (state.hasBlockEntity() && entity == null) return null;
        var nativePg = entity instanceof IElectric electricEntity ? electricEntity
                : state.getBlock() instanceof IElectric electricBlock ? electricBlock : null;
        IntSet nativeIds = null, ceeIds = null;
        if (nativePg != null) {
            nativeIds = nativeTerminalIds(nativePg, state, geometryCache(nativePg, state, nativeTerminals));
        } else if (state.getBlock() instanceof ElectricalDeviceBlock<?> cee) {
            ceeIds = ceeTerminalIds(cee, level, pos, state);
        }
        return new Owner(state, entity, nativeIds, ceeIds, ApiTerminals.existing(level, pos));
    }

    private static IntSet ceeTerminalIds(ElectricalDeviceBlock<?> block, ServerLevel level, BlockPos pos, BlockState state) {
        var prepared = org.cha0scollective.wwpg.experimental.CeeStateGeometry.snapshot(block, level, pos, state);
        if (prepared != null) return prepared.nativeIds();
        var ids = new IntOpenHashSet();
        for (int id : block.getNodePositions(level, pos, state).keySet())
            if (block.isNodeAccessible(level, pos, state, id)) ids.add(id);
        return ids;
    }

    private Map<BlockState, IntSet> geometryCache(IElectric electric, BlockState state, Map<BlockState, IntSet> snapshot) {
        if (electric != state.getBlock()) return null;
        var scope = GEOMETRY_SCOPE.get(electric.getClass());
        if (scope == GeometryScope.LEVEL) return modernizedIds;
        if (scope == GeometryScope.SNAPSHOT) return snapshot;
        return null;
    }

    private static IntSet nativeTerminalIds(IElectric electric, BlockState state, Map<BlockState, IntSet> prepared) {
        if (prepared == null) return readNativeTerminalIds(electric, state);
        return prepared.computeIfAbsent(state, key -> {
            var ids = readNativeTerminalIds(electric, key);
            if (GEOMETRY_SCOPE.get(electric.getClass()) != GeometryScope.LEVEL) return ids;
            ids.trim(); // Hundreds of slots can map to very few exposed IDs.
            return IntSets.unmodifiable(ids);
        });
    }

    private static IntOpenHashSet readNativeTerminalIds(IElectric electric, BlockState state) {
        int count = electric.terminalCount();
        if (electric instanceof BlockEntity && count > 0) {
            var scope = GEOMETRY_SCOPE.get(electric.getClass());
            if (scope == GeometryScope.TROUGH_EXTENSION && count == TROUGH_SLOTS)
                return troughTerminalIds(electric, state);
            if (scope == GeometryScope.PANEL_EXTENSION)
                return panelTerminalIds(electric, state, count);
        }
        var ids = new IntOpenHashSet(Math.max(0, count));
        for (int local = 0; local < count; local++) {
            var placement = electric.terminal(state, local);
            if (placement != null) ids.add(electric.terminalIndexAt(state, placement.getOrigin()));
        }
        return ids;
    }

    // Modernized 0.142.0 exposes exactly one section, including non-null hidden slots.
    // Each terminal() walks back to the head. Snapshot placements for this lookup only,
    // never across owners or ticks, since editing the row can change the section number.
    private static final int TROUGH_SECTION = 26 * (1 + 24); // hubs and conductor landings
    private static final int TROUGH_SLOTS = 6 * TROUGH_SECTION;

    static IntOpenHashSet troughTerminalIds(IElectric electric, BlockState state) {
        for (int base = 0; base < TROUGH_SLOTS; base += TROUGH_SECTION) {
            var first = electric.terminal(state, base);
            if (first == null) continue;
            var section = new ITerminalPlacement[TROUGH_SECTION];
            section[0] = first;
            for (int i = 1; i < section.length; i++) section[i] = electric.terminal(state, base + i);
            return firstHits(section, base);
        }
        return new IntOpenHashSet();
    }

    // Panel and control extensions also walk back to their head, but their slots
    // can be sparse and interleaved. Preserve the original indices, including gaps.
    static IntOpenHashSet panelTerminalIds(IElectric electric, BlockState state, int count) {
        var placements = new ITerminalPlacement[count];
        for (int i = 0; i < count; i++) placements[i] = electric.terminal(state, i);
        return firstHits(placements, 0);
    }

    // These exact extensions inherit PG's first-hit terminalIndexAt. More than one
    // placement can match an origin, and a miss contributes -1 just as in PG.
    private static IntOpenHashSet firstHits(ITerminalPlacement[] placements, int base) {
        var ids = new IntOpenHashSet();
        for (var placement : placements) {
            if (placement == null) continue;
            var point = placement.getOrigin();
            int hit = -1;
            for (int i = 0; i < placements.length; i++) {
                if (placements[i] != null && placements[i].check(point)) {
                    hit = base + i;
                    break;
                }
            }
            ids.add(hit);
        }
        return ids;
    }

    private Object reference(ElectricalNetwork network) { return referenceGroups.root(references.getOrDefault(network, network)); }
    private void unite(ElectricalNetwork first, ElectricalNetwork second) {
        referenceGroups.unite(reference(first), reference(second), EARTH_REFERENCE);
    }

    /** Called once after each final network solution; never called for nonlinear trial iterations. */
    public static void after(ServerLevel level, ElectricalNetwork network) {
        var recorder = WORLDS.get(level);
        if (recorder == null || recorder.finished) return;
        var samples = recorder.samples(network);
        int step = samples.steps++;
        boolean converged = network.isConverged();
        if (samples.hold == Hold.INITIAL_WARMUP && step > 0 && !converged) samples.hold = Hold.UNAVAILABLE;
        boolean accepted = converged && samples.hold == Hold.NONE;
        var rows = accepted ? SolvedRows.open(network) : null;
        for (var frame : samples.direct) {
            if (rows != null) {
                double voltage = rows.read(frame.node);
                if (!Double.isNaN(voltage)) {
                    frame.sample(step, voltage, true);
                    continue;
                }
                rows = null; // A custom getter may replace or release the solver.
            }
            if (frame.node.getNetwork() != network) frame.unavailable(MeasurementStatus.NOT_READY, "Terminal network changed during solve");
            else frame.sample(step, frame.node.getVoltage(), accepted);
        }
        // Mid-line voltages depend on both ends. Wait until both containing
        // networks have accepted the same substep before interpolating.
        for (var line : samples.lines) {
            int next = line.count;
            boolean ready = line.first.steps == next + 1 && line.second.steps == next + 1;
            if (ready) {
                boolean valid = line.first.network.isConverged() && line.first.hold == Hold.NONE
                        && (line.second == line.first || line.second.network.isConverged() && line.second.hold == Hold.NONE);
                double first = line.line.getNode1().getVoltage();
                double second = line.line.getNode2().getVoltage();
                for (var frame : line.frames)
                    frame.sample(next, first * (1 - frame.fraction) + second * frame.fraction, valid);
                ++line.count;
            }
        }
    }

    /** PG storage and meters must also honor late bridge rejection and whole-frame abort. */
    public static boolean acceptedTick(ServerLevel level, ElectricalNetwork network) {
        var recorder = WORLDS.get(level);
        return recorder == null || recorder.completed(network, Hold.NONE);
    }

    /** Only the scheduler can confirm that PG solved the first sample numerically.
     * All later samples must be accepted and any other hold takes precedence. */
    public static boolean confirmedBatteryWarmup(ServerLevel level, ElectricalNetwork network, int count) {
        var recorder = WORLDS.get(level);
        return recorder != null && count > 1 && recorder.context.substeps() == count
                && recorder.completed(network, Hold.INITIAL_WARMUP);
    }

    private boolean completed(ElectricalNetwork network, Hold expected) {
        var samples = networks.get(network);
        return finished && serverTick == level.getServer().getTickCount()
                && samples != null && samples.hold == expected && samples.steps == context.substeps();
    }

    /** Reject a whole tick if later bridge validation invalidates an earlier network sample. */
    public static void invalidate(ServerLevel level, ElectricalNetwork network) {
        failedFrame(level, network, Hold.UNAVAILABLE);
    }
    static void warmingUp(ServerLevel level, ElectricalNetwork network) {
        failedFrame(level, network, Hold.INITIAL_WARMUP);
    }
    private static void failedFrame(ServerLevel level, ElectricalNetwork network, Hold hold) {
        unavailable(level, network, hold, MeasurementStatus.SOLVE_FAILED,
                "Containing circuit did not produce an accepted solution");
    }
    public static void defer(ServerLevel level,ElectricalNetwork network) {
        unavailable(level,network,Hold.UNAVAILABLE,MeasurementStatus.NOT_READY,"Circuit is restoring its chunks and wires");
    }
    private static void unavailable(ServerLevel level, ElectricalNetwork network, Hold hold, MeasurementStatus status, String detail) {
        var recorder = WORLDS.get(level);
        if (recorder == null || network == null) return;
        var samples = recorder.samples(network);
        samples.hold = samples.hold == Hold.NONE && samples.steps == 0 ? hold : Hold.UNAVAILABLE;
        for (var frame : samples.direct)
            frame.unavailable(status,detail);
        for (var line : samples.lines)
            for (var frame : line.frames)
                frame.unavailable(status,detail);
    }

    /** Publish only complete current-tick waveforms. Call after all failure validation. */
    public static void finish(ServerLevel level) {
        var recorder = WORLDS.get(level);
        if (recorder == null) return;
        for (var frame : recorder.frames.values()) {
            if (frame.status != null) continue;
            if (frame.count != recorder.context.substeps()) frame.unavailable(MeasurementStatus.NOT_READY, "Incomplete electrical timestep");
        }
        recorder.finished = true;
    }

    /** An earlier dimension may already have finished before this frame was aborted. */
    public static void abortFrame(ServerLevel level) {
        var recorder = WORLDS.get(level);
        if (recorder != null) recorder.finished = false;
    }

    public static VoltageMeasurement readTerminal(ServerLevel level, BlockPos pos, int nativeId) {
        Objects.requireNonNull(level, "level"); Objects.requireNonNull(pos, "pos");
        if (nativeId < 0) throw new IllegalArgumentException("Native terminal ID must be nonnegative");
        var recorder = WORLDS.get(level);
        if (recorder == null) return unavailable(level, "No current terminal snapshot");
        var frame = recorder.frameAt(pos, nativeId);
        var invalid = recorder.check(frame);
        return invalid == null ? new VoltageMeasurement(recorder.context, MeasurementStatus.VALID, Optional.of(frame.result), "") : invalid;
    }

    public static VoltageMeasurement readVoltageBetween(ServerLevel level, BlockPos posA, int idA, BlockPos posB, int idB) {
        Objects.requireNonNull(level, "level"); Objects.requireNonNull(posA, "posA"); Objects.requireNonNull(posB, "posB");
        if (idA < 0 || idB < 0) throw new IllegalArgumentException("Native terminal IDs must be nonnegative");
        var recorder = WORLDS.get(level);
        if (recorder == null) return unavailable(level, "No current terminal snapshot");
        var first = recorder.frameAt(posA, idA);
        var second = recorder.frameAt(posB, idB);
        var invalid = recorder.check(first); if (invalid != null) return invalid;
        invalid = recorder.check(second); if (invalid != null) return invalid;
        if (first.reference != second.reference)
            return VoltageMeasurement.unavailable(recorder.context, MeasurementStatus.NOT_READY, "Terminals do not share an electrical reference");
        try {
            return new VoltageMeasurement(recorder.context, MeasurementStatus.VALID,
                    Optional.of(difference(first.values, second.values)), "");
        } catch (RuntimeException error) {
            return VoltageMeasurement.unavailable(recorder.context, MeasurementStatus.SOLVE_FAILED, "Invalid differential voltage samples");
        }
    }

    /** Resolve a physical native proxy to an already captured canonical node. No alias cache or graph changes. */
    private Frame frameAt(BlockPos pos, int nativeId) {
        var direct = frames.get(new Key(pos, nativeId));
        if (direct != null && (!(direct.node.endpoint instanceof BlockWireEndpoint endpoint)
                || endpoint.getPos().equals(pos) && endpoint.getTerminal() == nativeId)) return direct;
        try { return proxyFrame(pos, nativeId); }
        catch (RuntimeException | LinkageError error) { return null; }
    }

    private Frame proxyFrame(BlockPos pos, int nativeId) {
        if (!ApiTerminals.ready(level, pos) || ApiTerminals.pendingRemoval(level, pos)) return null;
        var state = Terminals.loadedState(level, pos);
        var nativePg = Terminals.nativePg(level, pos);
        if (nativePg == null || !readNativeTerminalIds(nativePg, state).contains(nativeId)) return null;
        if (!(ApiTerminals.loadedBlockEntity(level, pos) instanceof ElectricBlockEntity entity)) return null;
        var behaviour = entity.getElectricBehaviour();
        if (behaviour == null && state.getBlock().getClass() == TransformerMediumBlock.class
                && entity instanceof TransformerMediumBlockEntity) {
            // PG exposes terminals on upper parts 2/3, but their already-built
            // electrical behaviour belongs to lower part 0. Do not call PG's
            // world lookup here: its controller may be in an unloaded chunk.
            int part = state.getValue(TransformerMediumBlock.PART);
            if (part != 2 && part != 3) return null;
            var axis = state.getValue(TransformerMediumBlock.HORIZONTAL_AXIS);
            var controllerPos = pos.below().relative(axis, part == 3 ? -1 : 0);
            if (!ApiTerminals.ready(level, controllerPos) || ApiTerminals.pendingRemoval(level, controllerPos)
                    || !(ApiTerminals.loadedBlockEntity(level, controllerPos) instanceof TransformerMediumBlockEntity controller))
                return null;
            var controllerState = controller.getBlockState();
            if (controllerState.getBlock() != state.getBlock() || !controller.isMain()
                    || controllerState.getValue(TransformerMediumBlock.HORIZONTAL_AXIS) != axis) return null;
            behaviour = controller.getElectricBehaviour();
        }
        if (behaviour instanceof BridgeElectricBehaviour) {
            // Bridge.getTerminal lazily constructs FE handlers and can destroy
            // an uninitialized connector. Read its existing native target only.
            if (!(state.getBlock() instanceof DeviceConnectorBlock)) return null;
            var target = pos.relative(state.getValue(DeviceConnectorBlock.FACING));
            if (!ApiTerminals.ready(level, target) || ApiTerminals.pendingRemoval(level, target)
                    || !(ApiTerminals.loadedBlockEntity(level, target) instanceof ElectricBlockEntity main)) return null;
            behaviour = main.getElectricBehaviour();
            if (behaviour instanceof BridgeElectricBehaviour) return null;
        }
        if (behaviour == null || !behaviour.hasTerminal(nativeId)) return null;
        var node = behaviour.getTerminal(nativeId);
        if (node == null || !(node.endpoint instanceof BlockWireEndpoint canonical)) return null;
        var frame = frames.get(new Key(canonical.getPos(), canonical.getTerminal()));
        return frame != null && frame.node == node ? frame : null;
    }

    private VoltageMeasurement check(Frame frame) {
        if (!finished || serverTick != level.getServer().getTickCount()) return unavailable(level, "No current completed electrical timestep");
        if (frame == null || !ApiTerminals.ready(level, frame.key.pos()) || ApiTerminals.pendingRemoval(level,frame.key.pos()))
            return unavailable(level, "Terminal or chunk is not ready, or its previous owner is awaiting retirement");
        var state = Terminals.loadedState(level, frame.key.pos());
        var entity = ApiTerminals.loadedBlockEntity(level, frame.key.pos());
        Object anchor = entity == null ? state.getBlock() : entity;
        if (frame.block != state.getBlock() || frame.anchor != anchor
                || world.globalExternalNodes.get(new BlockWireEndpoint(frame.key.pos(), frame.key.nativeId())) != frame.node)
            return unavailable(level, "Terminal owner changed after the electrical snapshot");
        if (frame.extension) {
            var snapshot = ApiCircuits.results(level, frame.key.pos());
            if (snapshot.status() != MeasurementStatus.VALID)
                return VoltageMeasurement.unavailable(context, snapshot.status(), snapshot.detail());
        }
        if (frame.status != null) return VoltageMeasurement.unavailable(context, frame.status, frame.detail);
        if (frame.result == null) {
            try { frame.result = summarize(frame.values); }
            catch (RuntimeException error) {
                frame.unavailable(MeasurementStatus.SOLVE_FAILED, "Invalid voltage samples");
                return VoltageMeasurement.unavailable(context, frame.status, frame.detail);
            }
        }
        if (frame.result == null) return unavailable(level, "No accepted terminal readings");
        return null;
    }

    private static VoltageMeasurement unavailable(ServerLevel level, String detail) {
        return VoltageMeasurement.unavailable(new TickContext(level.getGameTime(), .05,
                Math.max(1, ModdedConfigs.server().electricity.solver.multiTicks.get())), MeasurementStatus.NOT_READY, detail);
    }

    /** Pure waveform reduction is shared with regression tests; no solver state is read here. */
    static NodeResult summarize(double[] values) {
        if (values.length == 0) throw new IllegalArgumentException("No voltage samples");
        double mean = 0, rms = 0;
        for (double value : values) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Nonfinite voltage sample");
            mean += value / values.length;
            rms = Math.hypot(rms, value / Math.sqrt(values.length));
        }
        return new NodeResult(values[values.length - 1], mean, rms);
    }

    static NodeResult difference(double[] first, double[] second) {
        if (first.length != second.length) throw new IllegalArgumentException("Voltage waveforms do not share a timestep");
        var differential = new double[first.length];
        for (int i = 0; i < differential.length; ++i) differential[i] = first[i] - second[i];
        return summarize(differential);
    }

    public static void unload(ServerLevel level) { WORLDS.remove(level); }
    public static void clear() { WORLDS.clear(); }

    /** One tick's sample ownership and progress, rebuilt after native topology preparation. */
    private enum Hold { NONE, INITIAL_WARMUP, UNAVAILABLE }

    private static final class NetworkSamples {
        final ElectricalNetwork network;
        final List<Frame> direct = new ArrayList<>();
        final List<LineFrame> lines = new ArrayList<>();
        int steps;
        Hold hold = Hold.NONE;
        NetworkSamples(ElectricalNetwork network) { this.network = network; }
    }

    private static final class LineFrame {
        final TransmissionLine line;
        final NetworkSamples first, second;
        final Map<OwnedFloatingNode, Double> fractions;
        final List<Frame> frames = new ArrayList<>();
        int count;
        LineFrame(TransmissionLine line, NetworkSamples first, NetworkSamples second) {
            this.line = line; this.first = first; this.second = second;
            fractions = LineVoltages.sample(
                    line.segments.stream().map(segment -> new LineVoltages.Segment<>(segment.getNode2(), segment.getResistance())).toList(),
                    line.getNode1(), line.getNode2(), 0, 1, line.getResistance());
        }
    }


    /** Keep every waveform. Build the lookup by physical terminal only on a query,
     * a changed traversal order or a custom endpoint that might alias a standard one. */
    static final class FrameTable {
        private final ArrayList<Frame> ordered = new ArrayList<>();
        private Map<Key, Frame> index;

        void clear() {
            ordered.clear();
            index = null;
        }

        void add(BlockWireEndpoint endpoint, Frame frame) {
            // Custom positions include MutableBlockPos. Two endpoint objects can then
            // resolve to the same terminal even before the first query.
            if (endpoint.getClass() != BlockWireEndpoint.class || endpoint.getPos().getClass() != BlockPos.class)
                byKey();
            ordered.add(frame);
            // An earlier, reentrant query may already have materialized the index.
            if (index != null) index.put(frame.key, frame);
        }

        Frame bind(int position, BlockPos pos, int terminal, OwnedFloatingNode node, Block block,
                   Object anchor, int substeps) {
            // A slot is only a hint. Custom positions still take an immutable snapshot,
            // and an existing index is authoritative for aliases and reordered endpoints.
            var frame = index == null && position < ordered.size() ? ordered.get(position) : null;
            Key key;
            if (frame != null && pos.getClass() == BlockPos.class
                    && frame.key.nativeId == terminal && pos.equals(frame.key.pos)) {
                key = frame.key;
            } else {
                key = new Key(pos, terminal);
                frame = ordered.isEmpty() ? null : get(key);
            }
            if (frame == null || frame.node != node || frame.anchor != anchor
                    || frame.block != block || frame.values.length != substeps)
                return new Frame(key, node, block, anchor, substeps);
            frame.reset();
            return frame;
        }

        private Map<Key, Frame> byKey() {
            if (index == null) {
                index = HashMap.newHashMap(ordered.size());
                for (var frame : ordered) index.put(frame.key, frame);
            }
            return index;
        }

        Frame get(Key key) { return byKey().get(key); }
        Collection<Frame> values() { return index == null ? ordered : index.values(); }
    }

    static final class Frame {
        final Key key;
        final OwnedFloatingNode node;
        final Block block;
        final Object anchor;
        final double[] values;
        double fraction;
        Object reference;
        boolean extension;
        int count;
        MeasurementStatus status;
        String detail = "";
        NodeResult result;

        Frame(Key key, OwnedFloatingNode node, Block block, Object anchor, int substeps) {
            this.key = key; this.node = node; this.block = block; this.anchor = anchor; values = new double[substeps];
        }
        void reset() { reference = null; extension = false; count = 0; status = null; detail = ""; result = null; }
        void unavailable(MeasurementStatus status, String detail) { this.status = status; this.detail = ApiDiagnostics.detail(detail); result = null; }
        void sample(int step, double value, boolean accepted) {
            if (status != null) return;
            if (!accepted || !Double.isFinite(value)) {
                unavailable(MeasurementStatus.SOLVE_FAILED, "Containing circuit did not produce an accepted solution"); return;
            }
            if (step != count || count >= values.length) {
                unavailable(MeasurementStatus.NOT_READY, "Voltage samples arrived out of order"); return;
            }
            values[count++] = value;
        }
    }
}

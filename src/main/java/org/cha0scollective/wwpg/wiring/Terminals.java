package org.cha0scollective.wwpg.wiring;

import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.GlobalElectricNetworks;
import org.patryk3211.powergrid.electricity.WorldNetworks;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;

import java.util.*;

public final class Terminals {
    private Terminals() {}

    /** Only for adjacent reads of one position, before any block entity or mod callback. */
    public static boolean canReuseChunk(ServerLevel level, BlockPos pos, LevelChunk chunk) {
        return chunk != null && chunk.getClass() == LevelChunk.class && pos.getClass() == BlockPos.class
                && level.getClass() == ServerLevel.class && level.getChunkSource().getClass() == ServerChunkCache.class;
    }

    public static BlockState loadedState(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
        }
        return level.hasChunkAt(pos) ? level.getBlockState(pos) : Blocks.AIR.defaultBlockState();
    }

    public static IElectric nativePg(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        net.minecraft.world.level.block.entity.BlockEntity be;
        if (level instanceof ServerLevel server) {
            var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return null;
            be = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
        } else be = level.getBlockEntity(pos);
        if (be instanceof IElectric electric) return electric;
        var block = loadedState(level, pos).getBlock();
        return block instanceof IElectric electric ? electric : null;
    }

    public static CeeElectric cee(Level level, BlockPos pos) {
        var cache = TerminalCache.get(level);
        if (cache == null || !level.hasChunkAt(pos)) return null;
        var block = loadedState(level, pos).getBlock();
        if (!(block instanceof ElectricalDeviceBlock<?>)) return null;
        var map = cache.cee();
        var current = map.get(pos);
        if (current != null && (current.block() == block || current.updateNativeVariant(loadedState(level, pos)))) return current;
        var adapter = new CeeElectric(level, pos.immutable(), (ElectricalDeviceBlock<?>) block);
        map.put(pos.immutable(), adapter);
        return adapter;
    }

    /** Native PG and public extension terminals usable by CEE's wire tools. */
    public static IElectric pgCompatible(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server && !server.getServer().isSameThread()) return null;
        var electric = nativePg(level, pos);
        if (electric != null) org.cha0scollective.wwpg.extension.ApiTerminals.captureNativeReplacement(level, pos);
        return electric == null ? org.cha0scollective.wwpg.extension.ApiTerminals.get(level, pos) : electric;
    }

    /** Native models retain priority; extension discovery never prepares a circuit. */
    public static IElectric electric(Level level, BlockPos pos) {
        // PG deserializes wire endpoints on an IO worker. A null discovery
        // result preserves their native deferred-resolution flags; connection
        // assignment, compatibility holders, and SavedData wait for its tick.
        if (level instanceof ServerLevel server && !server.getServer().isSameThread()) return null;
        var electric = nativePg(level, pos);
        if (electric != null) {
            org.cha0scollective.wwpg.extension.ApiTerminals.captureNativeReplacement(level, pos);
            return electric;
        }
        var adapter = cee(level, pos);
        return adapter == null ? org.cha0scollective.wwpg.extension.ApiTerminals.get(level, pos) : adapter;
    }

    public static Vec3 pgLocalPosition(Level level, BlockPos pos, int id) {
        if (level instanceof ServerLevel server
                && server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
            // Saved CEE wires can ask for geometry after the owner unloads.
            // The sidecar retains stationary geometry without querying a capability.
            var cached = org.cha0scollective.wwpg.extension.ApiTerminals.existing(level, pos);
            var definition = cached == null ? null : cached.terminalDefinition(id);
            if (definition == null) return null;
            var point = definition.position();
            return new Vec3(point.x(), point.y(), point.z());
        }
        var electric = pgCompatible(level, pos);
        if (electric == null || id < 0) return null;
        var state = loadedState(level, pos);
        // A multiblock can expose two terminals locally while its controller
        // assigns IDs 2 and 3 to this part (PG's medium transformer).
        for (int local = 0; local < electric.terminalCount(); ++local) {
            var placement = electric.terminal(state, local);
            if (placement != null && electric.terminalIndexAt(state, placement.getOrigin()) == id)
                return placement.getOrigin();
        }
        return null;
    }

    public static InWorldNode closestPg(Level level, BlockPos pos, Vec3 clicked, double threshold) {
        var electric = pgCompatible(level, pos);
        if (electric == null) return null;
        if (electric instanceof org.cha0scollective.wwpg.extension.ApiElectric && level instanceof ServerLevel server
                && !org.cha0scollective.wwpg.extension.ApiTerminals.canWire(server,pos)) return null;
        InWorldNode found = null;
        double distance = threshold * threshold;
        for (int i = 0; i < electric.terminalCount(); ++i) {
            var state = loadedState(level, pos);
            var placement = electric.terminal(state, i);
            if (placement == null) continue;
            int id = electric.terminalIndexAt(state, placement.getOrigin());
            if (id < 0) continue;
            double d = placement.getOrigin().add(pos.getX(), pos.getY(), pos.getZ()).distanceToSqr(clicked);
            if (d <= distance) { distance = d; found = new InWorldNode(id, pos); }
        }
        return found;
    }

    public static void ensurePgNode(ServerLevel level, InWorldNode node) {
        if (node == null || pgLocalPosition(level, node.sourcePos(), node.id()) == null) return;
        var infrastructure = InfrastructureSavedData.load(level);
        if (!infrastructure.hasNode(node)) infrastructure.createNode(node);
    }

    public static void removePgNodes(ServerLevel level, BlockPos pos) {
        // ElectricBehaviour.remove runs after the world block state may already be air.
        InfrastructureSavedData.load(level).removeNodes(pos);
    }

    public static void refreshPgNodes(ServerLevel level, BlockPos pos) {
        var infrastructure = InfrastructureSavedData.load(level);
        var registered = infrastructure.getNodesAt(pos);
        if (registered == null || registered.isEmpty()) return;
        var electric = pgCompatible(level, pos);
        if (electric == null) return;
        boolean changed = !(electric instanceof org.cha0scollective.wwpg.extension.ApiElectric api) || api.geometryChanged();
        refreshPgNodes(level, pos, electric, registered, changed);
    }

    /** Safe API refresh already resolved its provider and captured pending geometry changes. */
    public static void refreshPgNodes(ServerLevel level, BlockPos pos,
            org.cha0scollective.wwpg.extension.ApiElectric electric, boolean geometryChanged) {
        var registered = InfrastructureSavedData.load(level).getNodesAt(pos);
        if (registered == null || registered.isEmpty()) return;
        refreshPgNodes(level, pos, electric, registered, geometryChanged);
    }

    private static void refreshPgNodes(ServerLevel level, BlockPos pos, IElectric electric,
            List<com.george_vi.electroenergetics.simulation.infrastructure.InWorldNodeData> registered, boolean changed) {
        var infrastructure = InfrastructureSavedData.load(level);
        var ids = new ArrayList<Integer>();
        var state = loadedState(level, pos);
        for (int local = 0; local < electric.terminalCount(); ++local) {
            var placement = electric.terminal(state, local);
            if (placement == null) continue;
            int id = electric.terminalIndexAt(state, placement.getOrigin());
            if (id < 0 || ids.contains(id)) continue;
            ids.add(id);
            var data = infrastructure.getNodeData(new InWorldNode(id, pos));
            changed |= data == null || !data.isValid() || !registered.contains(data)
                    || !data.node.toGlobalPos(placement.getOrigin(), level).equals(data.getGlobalPos());
        }
        // Native registration rebuilds the lazy facade for every CEE node,
        // even for unchanged IDs and geometry. It stores the current global
        // position, while a PG-only terminal's local cache may remain CENTER.
        // Compare that native authority without another terminal/topology cache.
        if (changed || registered.size() != ids.size()) infrastructure.registerOrUpdateNodes(pos, ids);
    }

    public static void refresh(Level level) {
        if (level instanceof ServerLevel server) org.cha0scollective.wwpg.extension.ApiTerminals.refresh(server);
        var cache = TerminalCache.get(level);
        if (cache == null || cache.cee().isEmpty()) return;
        cache.cee().entrySet().removeIf(e -> {
            var pos = e.getKey();
            if (!level.hasChunkAt(pos)) return false;
            BlockState observed = null;
            if (level instanceof ServerLevel server) {
                var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null) return false;
                if (canReuseChunk(server, pos, chunk)) observed = chunk.getBlockState(pos);
            }
            var adapter = e.getValue();
            var state = observed == null ? loadedState(level, pos) : observed;
            if (state.getBlock() != adapter.block()) {
                if (!adapter.updateNativeVariant(state)) {
                    adapter.behaviour().breakConnections();
                    return true;
                }
                observed = null; // Variant checks can invoke the block's device provider.
            }
            adapter.removeInvalidConnections(level, pos, observed);
            return false;
        });
    }
    public static void removeCee(Level level, BlockPos pos) {
        var cache = TerminalCache.get(level);
        if (level instanceof ServerLevel server) {
            var world = GlobalElectricNetworks.getWorldNetworks(level);
            // The sidecar may not exist yet when saved wire entities are still loading.
            var endpoints = world.globalExternalNodes.entrySet().stream()
                    .filter(e -> e.getKey() instanceof BlockWireEndpoint block && block.getPos().equals(pos)).toList();
            for (var e : endpoints) {
                var parts = world.findConnectedWires(e.getKey());
                if (parts != null) for (var part : List.copyOf(parts))
                    if (part.persistentOwnerId instanceof WorldNetworks.SimpleId id) RemovedWires.get(server).remember(id.id());
            }
            var adapter = cache == null ? null : cache.cee().remove(pos);
            if (adapter != null) adapter.behaviour().breakConnections();
            for (var e : endpoints) world.nodeHolderRemoved(e.getValue());
            return;
        }
        var adapter = cache == null ? null : cache.cee().remove(pos);
        if (adapter != null) adapter.behaviour().breakConnections();
    }
}

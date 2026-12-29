package org.cha0scollective.wwpg.gametest;

import com.george_vi.electroenergetics.CEEDataComponents;
import com.george_vi.electroenergetics.CEEItems;
import com.george_vi.electroenergetics.CEEWireTypes;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.cha0scollective.wwpg.WorldWidePowerGrid;
import org.cha0scollective.wwpg.bridge.Bridges;
import org.cha0scollective.wwpg.bridge.EndpointKey;
import org.cha0scollective.wwpg.bridge.PropertyCurrentSourceWire;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.cha0scollective.wwpg.wiring.Terminals;
import org.patryk3211.powergrid.collections.ModdedBlocks;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlock;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;

@GameTestHolder("wwpg_wires")
@PrefixGameTestTemplate(false)
public final class FactoryLightWireGameTests {
    private static final String BATCH = "wwpg_factory_light_wire";
    private static final String REVERSE = "wwpg_factory_light_wire_reverse";
    private static final BlockPos ROW = new BlockPos(1, 3, 1);

    @BeforeBatch(batch = BATCH)
    public static void configure(ServerLevel level) {
        DynamicGameTests.substeps(level);
    }

    @BeforeBatch(batch = REVERSE)
    public static void configureReverse(ServerLevel level) {
        DynamicGameTests.substeps(level);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void copperSpoolRejectsTheSameTerminalOnAJoinedFactoryLight(GameTestHelper h) {
        var endpoints = joinedLight(h.getLevel(), h.absolutePos(ROW));
        var level = h.getLevel();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var spool = CEEItems.COPPER_WIRE_SPOOL.asStack(2);
        player.setItemInHand(InteractionHand.MAIN_HAND, spool);

        h.runAtTickTime(20, () -> {
            var saved = InfrastructureSavedData.load(level);
            assertSharedTerminal(h, endpoints);
            useSpool(player, endpoints.first);
            h.assertTrue(endpoints.first.equals(spool.get(CEEDataComponents.SELECTED_NODE)),
                    "First connector was not selected");
            useSpool(player, endpoints.second);
            h.assertTrue(!saved.isConnected(endpoints.first, endpoints.second), "Spool saved a wire to the same electrical node");
            h.assertTrue(spool.getCount() == 2 && endpoints.first.equals(spool.get(CEEDataComponents.SELECTED_NODE)),
                    "Rejected placement consumed the spool or lost its first selection");

            var otherTerminal = new InWorldNode(1, endpoints.second.sourcePos());
            useSpool(player, otherTerminal);
            h.assertTrue(saved.isConnected(endpoints.first, otherTerminal) && spool.getCount() == 1,
                    "Spool did not retain normal placement to a different terminal");
        });
        h.runAtTickTime(40, h::succeed);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 110)
    public static void savedCopperSelfLinkCanReconnectAfterASplit(GameTestHelper h) {
        reconnectAfterSplit(h, true);
    }

    // A second simultaneous split could force a full rebuild and conceal a stale branch.
    @GameTest(template = "empty", batch = REVERSE, timeoutTicks = 110)
    public static void savedCopperSelfLinkCanReconnectWithProxyFirst(GameTestHelper h) {
        reconnectAfterSplit(h, false);
    }

    private static void reconnectAfterSplit(GameTestHelper h, boolean controllerFirst) {
        var level = h.getLevel();
        // WWPG orders endpoints by their position strings, independently of spool direction.
        // Only the disposable GameTest server may place fixtures outside the template.
        boolean fixed = level.getServer() instanceof GameTestServer;
        var row = fixed ? new BlockPos(controllerFirst ? 1042 : -1006, 64, 1025) : h.absolutePos(ROW);
        boolean forced = fixed && level.setChunkForced(row.getX() >> 4, row.getZ() >> 4, true);
        if (fixed) {
            // A full center chunk alone need not tick yet. Load its neighbors as well.
            for (int x = -1; x <= 1; ++x) for (int z = -1; z <= 1; ++z)
                level.getChunk((row.getX() >> 4) + x, (row.getZ() >> 4) + z);
        }
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(ChunkPos.asLong(row))
                && level.getChunkSource().isPositionTicking(ChunkPos.asLong(row)), "Waiting for fixture chunk at " + row))
                .thenExecute(() -> exerciseSpan(h, row, controllerFirst, fixed, forced));
    }

    private static void exerciseSpan(GameTestHelper h, BlockPos row, boolean controllerFirst,
                                     boolean fixed, boolean forced) {
        var level = h.getLevel();
        var endpoints = joinedLight(level, row);
        if (fixed) h.assertTrue((EndpointKey.of(endpoints.first).compareTo(EndpointKey.of(endpoints.second)) < 0)
                == controllerFirst, "Unexpected factory-light endpoint order");
        var source = row.south(4);
        var load = source.east(4);
        var feed = row.south(2);
        var target = feed.east(4);
        for (var pos : new BlockPos[]{source, load, feed, target})
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(source, ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.getDefaultState());
        level.setBlockAndUpdate(load, ModdedBlocks.CREATIVE_RESISTOR.getDefaultState());
        level.setBlockAndUpdate(feed, ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.getDefaultState());
        level.setBlockAndUpdate(target, ModdedBlocks.CREATIVE_RESISTOR.getDefaultState());

        h.runAfterDelay(5, () -> {
            assertSharedTerminal(h, endpoints);
            var saved = InfrastructureSavedData.load(level);
            Terminals.ensurePgNode(level, endpoints.first);
            Terminals.ensurePgNode(level, endpoints.second);
            // Place legacy data through CEE's saved infrastructure without the new item guard.
            saved.connect(endpoints.first, endpoints.second, CEEWireTypes.COPPER.get());
            ShowroomTools.pgSource(h, source, 20);
            ShowroomTools.resistance(h, load, 1000);
            ShowroomTools.pgSource(h, feed, 20);
            ShowroomTools.resistance(h, target, 1000);
            for (int pin = 0; pin < 2; ++pin) WiringGameTests.connect(h, source, pin, load, pin, false);
        });
        h.runAfterDelay(15, () -> {
            var bridge = Bridges.get(level);
            var saved = InfrastructureSavedData.load(level);
            h.assertTrue(saved.isConnected(endpoints.first, endpoints.second), "A legacy wire must remain in the save");
            h.assertTrue(bridge.branchIdentity(endpoints.first, endpoints.second) == null, "Same-node span acquired a solver stamp");
            assertPowered(h, load);
            level.setBlockAndUpdate(row.east(), Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(16, () -> {
            // An incomplete handoff may wait. It must never publish an unowned wire.
            if (Bridges.get(level).branchIdentity(endpoints.first, endpoints.second) != null)
                assertLiveSpan(h, endpoints);
        });
        h.runAfterDelay(23, () -> {
            // Adding a feed would itself force a rebuild. Check the unpowered span first.
            assertLiveSpan(h, endpoints);
            WiringGameTests.connect(h, feed, 0, endpoints.first.sourcePos(), 0, false);
            WiringGameTests.connect(h, endpoints.second.sourcePos(), 0, target, 0, false);
            WiringGameTests.connect(h, target, 1, feed, 1, false);
        });
        h.runAfterDelay(47, () -> {
            assertLiveSpan(h, endpoints);
            assertPowered(h, load);
            var saved = InfrastructureSavedData.load(level);
            double volts = loadVoltage(h, target);
            double amps = Math.abs(saved.ticker.lastResults.getCurrentThrough(endpoints.first, endpoints.second));
            BoardComponentGameTests.near(h, volts, 20, .05, "Load across split lights");
            BoardComponentGameTests.near(h, amps, volts / 1000, .00001, "Saved copper current");
            WorldWidePowerGrid.LOGGER.info("WWPG_FACTORY_SPAN: controllerFirst={}, loadV={}, copperA={}",
                    controllerFirst, volts, amps);
            saved.removeConnection(new InWorldNodeConnection(endpoints.first, endpoints.second));
            h.assertTrue(!saved.isConnected(endpoints.first, endpoints.second), "Could not remove the legacy span");
        });
        h.runAfterDelay(62, () -> {
            h.assertTrue(Bridges.get(level).branchIdentity(endpoints.first, endpoints.second) == null,
                    "Removing the saved wire left a solver branch");
            assertPowered(h, load);
            double disconnected = loadVoltage(h, target);
            BoardComponentGameTests.near(h, disconnected, 0, .01, "Load after cutting only the saved span");
            WorldWidePowerGrid.LOGGER.info("WWPG_FACTORY_CUT: controllerFirst={}, loadV={}", controllerFirst, disconnected);
            DynamicGameTests.audit(h);
            if (fixed) {
                for (var pos : new BlockPos[]{row.above(), row.east(2).above(), row, row.east(2),
                        feed, target, source, load, feed.below(), target.below(), source.below(), load.below()})
                    level.removeBlock(pos, false);
                if (forced) level.setChunkForced(row.getX() >> 4, row.getZ() >> 4, false);
            }
            h.succeed();
        });
    }

    private static void assertLiveSpan(GameTestHelper h, Endpoints pair) {
        var first = pgNode(h.getLevel(), pair.first);
        var second = pgNode(h.getLevel(), pair.second);
        h.assertTrue(first != null && second != null && first != second && first.getNetwork() != null
                        && first.getNetwork() == second.getNetwork(), "Split terminals must share a live PG network");
        var wires = ((ElectricalNetworkAccessor) first.getNetwork()).wwpg$wires();
        h.assertTrue(Bridges.get(h.getLevel()).branchIdentity(pair.first, pair.second) != null
                        && wires.stream().filter(w -> w instanceof PropertyCurrentSourceWire
                        && (w.getNode1() == first && w.getNode2() == second
                        || w.getNode1() == second && w.getNode2() == first)).count() == 1,
                "Expected exactly one active copper branch between the live lamp terminals");
    }

    private static Endpoints joinedLight(ServerLevel level, BlockPos row) {
        for (int x = 0; x < 3; ++x) {
            level.setBlockAndUpdate(row.east(x), ModdedBlocks.FACTORY_LIGHT.getDefaultState()
                    .setValue(FactoryLightBlock.HORIZONTAL_AXIS, Direction.Axis.X)
                    .setValue(FactoryLightBlock.PART, 4 + x));
        }
        var connector = ModdedBlocks.DEVICE_CONNECTOR.getDefaultState().setValue(DeviceConnectorBlock.FACING, Direction.DOWN);
        level.setBlockAndUpdate(row.above(), connector);
        level.setBlockAndUpdate(row.east(2).above(), connector);
        return new Endpoints(new InWorldNode(0, row.above()), new InWorldNode(0, row.east(2).above()));
    }

    private static void useSpool(Player player, InWorldNode node) {
        var position = node.getPosition(player.level());
        if (position == null) throw new IllegalStateException("Missing connector geometry for " + node);
        player.getMainHandItem().getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(position, Direction.UP, node.sourcePos(), false)));
    }

    private static OwnedFloatingNode pgNode(ServerLevel level, InWorldNode node) {
        return new BlockWireEndpoint(node.sourcePos(), node.id()).getNode(level);
    }

    private static void assertSharedTerminal(GameTestHelper h, Endpoints endpoints) {
        var level = h.getLevel();
        var first = pgNode(level, endpoints.first);
        var second = pgNode(level, endpoints.second);
        h.assertTrue(first != null && first == second, "Expected joined factory-light terminals at " + endpoints
                + ", got " + first + " and " + second);
    }

    private static void assertPowered(GameTestHelper h, BlockPos load) {
        BoardComponentGameTests.near(h, loadVoltage(h, load), 20, .05, "Healthy circuit next to the factory-light row");
    }

    private static double loadVoltage(GameTestHelper h, BlockPos load) {
        var positive = new BlockWireEndpoint(load, 0).getNode(h.getLevel());
        var negative = new BlockWireEndpoint(load, 1).getNode(h.getLevel());
        h.assertTrue(positive != null && negative != null, "Missing resistor terminal");
        return Math.abs(positive.getVoltage() - negative.getVoltage());
    }

    private record Endpoints(InWorldNode first, InWorldNode second) {}
}

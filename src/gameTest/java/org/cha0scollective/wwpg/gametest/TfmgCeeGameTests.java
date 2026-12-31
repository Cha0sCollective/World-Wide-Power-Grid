package org.cha0scollective.wwpg.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.patryk3211.powergrid.collections.ModdedBlocks;
import org.patryk3211.powergrid.collections.ModdedItems;
import org.patryk3211.powergrid.electricity.creative.CreativeSourceBlockEntity;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;
import org.patryk3211.powergrid.electricity.wire.HangingWireEntity;

/** Explicit optional-artifact regression; no TFMG classes or assets are bundled. */
@GameTestHolder("wwpg_tfmg")
@PrefixGameTestTemplate(false)
public final class TfmgCeeGameTests {
    private static final String[] LOADS = {"light_bulb", "traffic_light", "freezer", "polarizer", "electrode_holder"};
    private static BlockPos load(int i) { return new BlockPos(1 + i * 4, 2, 4); }
    private static BlockPos source(int i) { return new BlockPos(1 + i * 4, 2, 1); }

    @GameTest(template="empty", timeoutTicks=360)
    public static void switchArmControlsCeeAndPgWiredLoads(GameTestHelper h) {
        var switches = new BlockPos[8];
        var facings = new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        Object[] previous = new Object[switches.length];
        for (int i = 0; i < switches.length; i++) {
            var sw = switches[i] = new BlockPos(3 + 8 * (i % 4), 2, 4 + 12 * (i / 4));
            var facing = facings[i % 4];
            var src = sw.west(3).south(3); var bulb = sw.east(4).south(3); var motor = sw.relative(facing.getCounterClockWise());
            for (var p : new BlockPos[]{sw,sw.relative(facing),src,bulb,motor}) h.setBlock(p.below(), Blocks.STONE);
            placeSwitch(h, sw, facing);
            h.setBlock(src, ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.get());
            h.setBlock(bulb, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("tfmg:light_bulb")));
            h.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, facing.getClockWise()));
        }
        h.runAtTickTime(10, () -> {
            for (int i = 0; i < switches.length; i++) {
                var sw = switches[i];
                ((CreativeSourceBlockEntity) h.getBlockEntity(sw.west(3).south(3))).setValue(20);
                drive(h, sw, 0); switchWires(h, sw, i >= 4, true);
            }
        });
        h.runAtTickTime(25, () -> { for (var sw : switches) switchReading(h, sw, false); });
        h.runAtTickTime(30, () -> { for (var sw : switches) drive(h, sw, 64); });
        h.runAtTickTime(100, () -> {
            for (var sw : switches) {
                switchReading(h, sw, true);
                try { var other = h.getBlockEntity(companion(h, sw)); other.getClass().getField("angle").setFloat(other, 0); }
                catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            }
        });
        h.runAtTickTime(105, () -> { for (var sw : switches) switchReading(h, sw, true); });
        h.runAtTickTime(110, () -> { for (var sw : switches) drive(h, sw, -64); });
        h.runAtTickTime(180, () -> { for (var sw : switches) { switchReading(h, sw, false); drive(h, sw, 0); } });
        h.runAtTickTime(190, () -> {
            for (int i = 0; i < switches.length; i++) {
                var sw = switches[i]; previous[i] = h.getBlockEntity(sw);
                var facing = facings[i % 4];
                h.setBlock(sw, Blocks.AIR); h.setBlock(sw.relative(facing), Blocks.AIR); placeSwitch(h, sw, facing);
            }
        });
        h.runAtTickTime(200, () -> {
            for (int i = 0; i < switches.length; i++) { switchWires(h, switches[i], i >= 4, false); drive(h, switches[i], 64); }
        });
        h.runAtTickTime(280, () -> {
            for (int i = 0; i < switches.length; i++) {
                h.assertTrue(previous[i] != h.getBlockEntity(switches[i]), "Switch owner was not replaced");
                switchReading(h, switches[i], true);
            }
            System.out.println("TFMG_ACCEPT mechanical switch physical posts, four facings, single contact, CEE/PG wires and replacement");
            h.succeed();
        });
    }

    private static void placeSwitch(GameTestHelper h, BlockPos pos, Direction facing) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("tfmg:large_switch"));
        var main = (BooleanProperty) block.getStateDefinition().getProperty("is_main_part");
        h.assertTrue(main != null, "TFMG-CEE switch contract is missing");
        var state = block.defaultBlockState().setValue(main, true).setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        h.setBlock(pos, state); h.setBlock(pos.relative(facing), state.setValue(main, false));
    }
    private static Direction facing(GameTestHelper h, BlockPos sw) {
        return h.getLevel().getBlockState(h.absolutePos(sw)).getValue(BlockStateProperties.HORIZONTAL_FACING);
    }
    private static BlockPos companion(GameTestHelper h, BlockPos sw) { return sw.relative(facing(h, sw)); }
    private static void drive(GameTestHelper h, BlockPos sw, int speed) {
        int sign = facing(h, sw).getClockWise().getAxisDirection().getStep();
        ((SmartBlockEntity) h.getBlockEntity(sw.relative(facing(h, sw).getCounterClockWise()))).getBehaviour(ScrollValueBehaviour.TYPE).setValue(speed * sign);
    }
    private static void switchWires(GameTestHelper h, BlockPos sw, boolean pg, boolean includeReturn) {
        var src = h.absolutePos(sw.west(3).south(3)); var contact = h.absolutePos(sw); var bulb = h.absolutePos(sw.east(4).south(3));
        connect(h, src, 0, contact, 0, pg);
        connect(h, h.absolutePos(companion(h, sw)), 0, bulb, 0, pg);
        // Replacing the switch leaves this unrelated return wire intact.
        if (includeReturn) connect(h, bulb, 1, src, 1, pg);
    }
    private static void connect(GameTestHelper h, BlockPos a, int ai, BlockPos b, int bi, boolean pg) {
        if (!pg) { WiringGameTests.connect(h, a, ai, b, bi, false); return; }
        var level = h.getLevel();
        var player = new net.minecraft.world.entity.player.Player(level, a, 0,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "TFMG-wire-test")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return true; }
            @Override public void displayClientMessage(net.minecraft.network.chat.Component message, boolean overlay) {
                System.out.println("TFMG_WIRE " + message.getString());
            }
        };
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ModdedItems.WIRE.asStack(64));
        for (var endpoint : new BlockWireEndpoint[]{new BlockWireEndpoint(a, ai), new BlockWireEndpoint(b, bi)}) {
            var pos = endpoint.getPos(); var state = level.getBlockState(pos);
            var electric = org.patryk3211.powergrid.electricity.base.IElectric.getAt(level, pos);
            var terminal = electric.terminal(state, endpoint.getTerminal());
            // A PG wire's attachment origin can sit outside its clickable bounds.
            var local = terminal instanceof org.patryk3211.powergrid.electricity.base.IDecoratedTerminal decorated
                    ? decorated.getOutline().getCenter() : terminal.getOrigin();
            h.assertTrue(electric.terminalIndexAt(state, local) == endpoint.getTerminal(), "Fixture missed its PG terminal");
            player.setPos(pos.getCenter());
            var hit = new net.minecraft.world.phys.BlockHitResult(local.add(pos.getX(), pos.getY(), pos.getZ()), Direction.UP, pos, false);
            var context = new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            h.assertTrue(electric.onWire(state, context).consumesAction(), "PG wire placement failed at " + endpoint);
        }
    }
    private static void switchReading(GameTestHelper h, BlockPos sw, boolean closed) {
        try {
            var be = h.getBlockEntity(sw);
            float angle = be.getClass().getField("angle").getFloat(be);
            var bulb = h.getBlockEntity(sw.east(4).south(3));
            double voltage = bulb.getClass().getField("voltage").getDouble(bulb);
            h.assertTrue(closed ? angle == 0 : angle > 0, "Mechanical switch endpoint is wrong at " + sw + " facing " + facing(h, sw) + ": " + angle);
            if (closed) near(h, voltage, 20 * 400.0 / 401, .01, "Closed switch must have exactly one 1-ohm contact");
            else near(h, voltage, 0, .0001, "Open switch must disconnect its load");
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("TFMG-CEE switch contract changed", e); }
    }

    @GameTest(template="empty", timeoutTicks=280)
    public static void mixedWiresEmptyRefillAndReplacement(GameTestHelper h) {
        for (int i = 0; i < LOADS.length; i++) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("tfmg:" + LOADS[i]));
            h.assertTrue(!block.defaultBlockState().isAir(), "Install the verified TFMG-CEE fork for this opt-in test");
            h.setBlock(load(i).below(), Blocks.STONE);
            h.setBlock(source(i).below(), Blocks.STONE);
            h.setBlock(load(i), block);
            h.setBlock(source(i), ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.get());
        }
        h.runAtTickTime(10, () -> {
            inputs(h, true);
            for (int i = 0; i < LOADS.length; i++) {
                ((CreativeSourceBlockEntity) h.getBlockEntity(source(i))).setValue(20);
                wires(h, i);
            }
        });
        h.runAtTickTime(80, () -> powered(h));
        h.runAtTickTime(90, () -> inputs(h, false));
        h.runAtTickTime(120, () -> {
            for (int i = 0; i < 3; i++) reading(h, i, 20);
            for (int i = 3; i < 5; i++) {
                near(h, output(h, i, "voltage"), 0, .000001, "Empty device retained voltage");
                near(h, output(h, i, "amperage"), 0, .000001, "Empty device retained current");
            }
        });
        h.runAtTickTime(130, () -> inputs(h, true));
        h.runAtTickTime(165, () -> powered(h));
        Object[] oldOwner = new Object[1];
        h.runAtTickTime(180, () -> {
            oldOwner[0] = h.getBlockEntity(load(3));
            var state = h.getLevel().getBlockState(h.absolutePos(load(3)));
            h.setBlock(load(3), Blocks.AIR);
            h.setBlock(load(3), state);
        });
        h.runAtTickTime(190, () -> { inputs(h, true); wires(h, 3); });
        h.runAtTickTime(240, () -> {
            h.assertTrue(oldOwner[0] != h.getBlockEntity(load(3)), "Fixture did not replace the owner");
            powered(h);
            System.out.println("TFMG_ACCEPT mixed PG wires, empty/refill and owner replacement");
            h.succeed();
        });
    }

    private static void inputs(GameTestHelper h, boolean filled) {
        String[] items = {"magnetic_alloy_ingot", "graphite_electrode"};
        for (int i = 3; i < 5; i++) {
            try {
                var be = h.getBlockEntity(load(i));
                var inventory = (IItemHandlerModifiable) be.getClass().getField("inventory").get(be);
                inventory.setStackInSlot(0, filled ? BuiltInRegistries.ITEM.get(
                        ResourceLocation.parse("tfmg:" + items[i - 3])).getDefaultInstance() : ItemStack.EMPTY);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("TFMG-CEE inventory contract changed", e); }
        }
    }

    private static void wires(GameTestHelper h, int i) {
        for (int terminal = 0; terminal < 2; terminal++) {
            var wire = HangingWireEntity.create(h.getLevel(),
                    new BlockWireEndpoint(h.absolutePos(source(i)), terminal),
                    new BlockWireEndpoint(h.absolutePos(load(i)), terminal), ModdedItems.WIRE.asStack(), .015f);
            h.assertTrue(wire != null && h.getLevel().addFreshEntity(wire), "PG hanging wire was not placed");
        }
    }

    private static void powered(GameTestHelper h) { for (int i = 0; i < LOADS.length; i++) reading(h, i, 20); }
    private static void reading(GameTestHelper h, int i, double expected) {
        double v = output(h, i, "voltage"), a = output(h, i, "amperage");
        double resistance;
        try {
            var be = h.getBlockEntity(load(i));
            resistance = i == 1 ? 175 : ((Number) be.getClass().getMethod("resistance").invoke(be)).doubleValue();
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("TFMG-CEE resistance contract changed", e); }
        h.assertTrue(resistance > 0, "Powered fixture has no valid load");
        near(h, v, expected, .1, LOADS[i] + " voltage");
        near(h, a, v / resistance, .0001, LOADS[i] + " current");
    }
    private static double output(GameTestHelper h, int i, String name) {
        try { var be = h.getBlockEntity(load(i)); return be.getClass().getField(name).getDouble(be); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("TFMG-CEE output contract changed", e); }
    }
    private static void near(GameTestHelper h, double actual, double expected, double tolerance, String what) {
        h.assertTrue(Double.isFinite(actual) && Math.abs(actual - expected) <= tolerance, what + ": " + actual);
    }
}

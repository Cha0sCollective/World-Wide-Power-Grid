package org.cha0scollective.wwpg.gametest;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.patryk3211.powergrid.collections.ModdedBlocks;
import org.patryk3211.powergrid.electricity.contactor.ContactorBlockEntity;
import org.patryk3211.powergrid.electricity.creative.CreativeSourceBlockEntity;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.resistor.ResistorBlockEntity;

@GameTestHolder("wwpg_contactors")
@PrefixGameTestTemplate(false)
public final class PgContactorPulseGameTests {
    @GameTest(template = "empty", batch = "contactor_restore", timeoutTicks = 210)
    public static void oneTickPulsePowersBothPolesAfterLongIdle(GameTestHelper h) {
        var feed = new BlockPos(1, 2, 1);
        var coil = new BlockPos(1, 2, 4);
        var contact = new BlockPos(4, 2, 4);
        var load = new BlockPos(7, 2, 4);
        for (var p : List.of(feed, coil, contact, load)) h.setBlock(p.below(), Blocks.STONE);
        h.setBlock(feed, ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.get());
        h.setBlock(coil, ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.get());
        h.setBlock(contact, ModdedBlocks.CONTACTOR.get());
        h.setBlock(contact.above(), ModdedBlocks.DEVICE_CONNECTOR.getDefaultState()
                .setValue(DeviceConnectorBlock.FACING, Direction.DOWN));
        h.setBlock(load, ModdedBlocks.CREATIVE_RESISTOR.get());
        var level = h.getLevel();
        var s = h.absolutePos(feed);
        var c = h.absolutePos(coil);
        var p = h.absolutePos(contact);
        var l = h.absolutePos(load);
        h.runAtTickTime(5, () -> {
            ((CreativeSourceBlockEntity) level.getBlockEntity(s)).setValue(10);
            ((CreativeSourceBlockEntity) level.getBlockEntity(c)).setValue(29);
            ((ResistorBlockEntity) level.getBlockEntity(l)).setValue(100);
            for (int i = 0; i < 2; i++) {
                WiringGameTests.connect(h, c, i, p.above(), i, true);
                WiringGameTests.connect(h, s, i, p, 2 + 2 * i, true);
                WiringGameTests.connect(h, p, 3 + 2 * i, l, i, true);
            }
        });
        h.runAtTickTime(30, () -> {
            h.assertTrue(((ContactorBlockEntity) level.getBlockEntity(p)).getSignal() == 15, "Coil never closed");
            ((CreativeSourceBlockEntity) level.getBlockEntity(c)).setValue(18);
        });
        // PG retires open contacts after 100 ticks. Sample a whole number of cycles
        // after pickup so a normal one-tick delay through the load is harmless.
        int[] powered = {0};
        for (int i = 0; i < 24; i++) {
            int step = i;
            h.runAtTickTime(150 + i, () -> {
                if (step == 0) h.assertTrue(((ContactorBlockEntity) level.getBlockEntity(p)).getSignal() == 0,
                        "Contactor did not open");
                ((CreativeSourceBlockEntity) level.getBlockEntity(c)).setValue(step % 2 == 0 ? 29 : 18);
                if (step < 4) return;
                var nodes = ((ResistorBlockEntity) level.getBlockEntity(l)).getElectricBehaviour().getExternalNodes();
                double volts = Math.abs(nodes.get(0).getVoltage() - nodes.get(1).getVoltage());
                h.assertTrue(volts > 9.9 || volts < .01, "Unexpected contactor load voltage " + volts);
                if (volts > 9.9) powered[0]++;
            });
        }
        h.runAtTickTime(175, () -> {
            h.assertTrue(powered[0] == 10, "Expected ten powered load ticks, got " + powered[0]);
            DynamicGameTests.audit(h);
            h.succeed();
        });
    }
}

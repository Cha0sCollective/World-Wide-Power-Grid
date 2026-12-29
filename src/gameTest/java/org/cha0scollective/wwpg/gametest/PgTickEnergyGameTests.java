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
import org.patryk3211.powergrid.electricity.battery.MultiBlockBatteryEntity;
import org.patryk3211.powergrid.electricity.creative.CreativeSourceBlockEntity;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.gauge.EnergyMeterBlockEntity;
import org.patryk3211.powergrid.electricity.resistor.ResistorBlockEntity;

/** Real PG controllers with periodic loads that a last-sample calculation aliases. */
@GameTestHolder("wwpg_wire_power")
@PrefixGameTestTemplate(false)
public final class PgTickEnergyGameTests {
    private static final BlockPos SOURCE = new BlockPos(1, 2, 2);
    private static final BlockPos MID = new BlockPos(4, 2, 2);
    private static final BlockPos END = new BlockPos(7, 2, 2);

    @GameTest(template = "empty", batch = "wwpg_wire_power_world", timeoutTicks = 90)
    public static void batteryChargesAcrossBothHalvesOfRipple(GameTestHelper h) {
        for (var p : List.of(SOURCE, MID)) h.setBlock(p.below(), Blocks.STONE);
        h.setBlock(SOURCE, ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.get());
        h.setBlock(MID, ModdedBlocks.CREATIVE_RESISTOR.get());
        h.setBlock(END.below(), ModdedBlocks.BATTERY.get());
        h.setBlock(END, ModdedBlocks.DEVICE_CONNECTOR.getDefaultState()
                .setValue(DeviceConnectorBlock.FACING, Direction.DOWN));
        var source = h.absolutePos(SOURCE);
        var load = h.absolutePos(MID);
        var tap = h.absolutePos(END);
        var level = h.getLevel();
        h.runAtTickTime(5, () -> {
            var battery = (MultiBlockBatteryEntity) level.getBlockEntity(tap.below());
            battery.setEnergy(.8 * battery.getCapacity());
            ((CreativeSourceBlockEntity) level.getBlockEntity(source)).setValue(5, 60, 13.46f);
            ((ResistorBlockEntity) level.getBlockEntity(load)).setValue(2);
            WiringGameTests.connect(h, source, 0, load, 0, true);
            WiringGameTests.connect(h, load, 1, tap, 0, true);
            WiringGameTests.connect(h, source, 1, tap, 1, true);
        });
        h.runAtTickTime(6, () -> {
            var battery = (MultiBlockBatteryEntity) level.getBlockEntity(tap.below());
            // The initial PG warm-up masks the first numerical result. A complete
            // 50 ms frame still contains three AC cycles, including that sample.
            BoardComponentGameTests.near(h, battery.getEnergy() - .8 * battery.getCapacity(),
                    .295, .025, "First complete ripple frame in joules");
        });
        h.runAtTickTime(30, () -> {
            var battery = (MultiBlockBatteryEntity) level.getBlockEntity(tap.below());
            double start = battery.getEnergy();
            h.runAtTickTime(70, () -> {
                // Three full cycles per tick, 1 V net drive, about 2.1 ohms including internal R.
                BoardComponentGameTests.near(h, battery.getEnergy() - start, 11.8, .35, "Net battery charge in joules");
                DynamicGameTests.audit(h);
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "wwpg_wire_power_world", timeoutTicks = 90)
    public static void meterIntegratesSimultaneousAcVoltageAndCurrent(GameTestHelper h) {
        for (var p : List.of(SOURCE, MID, END)) h.setBlock(p.below(), Blocks.STONE);
        h.setBlock(SOURCE, ModdedBlocks.CREATIVE_VOLTAGE_SOURCE.get());
        h.setBlock(MID, ModdedBlocks.ENERGY_METER.get());
        h.setBlock(END, ModdedBlocks.CREATIVE_RESISTOR.get());
        var source = h.absolutePos(SOURCE);
        var tap = h.absolutePos(MID);
        var load = h.absolutePos(END);
        var level = h.getLevel();
        h.runAtTickTime(5, () -> {
            ((CreativeSourceBlockEntity) level.getBlockEntity(source)).setValue(6, 20, 0);
            ((ResistorBlockEntity) level.getBlockEntity(load)).setValue(2);
            ((EnergyMeterBlockEntity) level.getBlockEntity(tap)).setPrecise(true);
            WiringGameTests.connect(h, source, 0, tap, 0, true);
            WiringGameTests.connect(h, tap, 1, load, 0, true);
            WiringGameTests.connect(h, load, 1, source, 1, true);
            WiringGameTests.connect(h, tap, 2, source, 1, true);
        });
        h.runAtTickTime(30, () -> {
            var meter = (EnergyMeterBlockEntity) level.getBlockEntity(tap);
            double start = meter.getEnergy();
            h.runAtTickTime(70, () -> {
                // 6 V peak, 2 ohm load, two seconds. The meter and PG wires have small losses.
                BoardComponentGameTests.near(h, (meter.getEnergy() - start) * 3600, 17.7, .35, "AC meter joules");
                DynamicGameTests.audit(h);
                h.succeed();
            });
        });
    }
}

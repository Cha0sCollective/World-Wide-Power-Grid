package org.cha0scollective.wwpg.extension;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;

import static org.junit.jupiter.api.Assertions.*;

class NativeApiReadingsTest {
    @Test void differentialRmsUsesSimultaneousWaveformsRatherThanSubtractingRmsValues() {
        double[] first = {10, -10, 10, -10};
        double[] opposite = {-10, 10, -10, 10};
        assertEquals(10, NativeApiReadings.summarize(first).rmsVoltageVolts(), 1e-12);
        assertEquals(10, NativeApiReadings.summarize(opposite).rmsVoltageVolts(), 1e-12);
        var measurement = NativeApiReadings.difference(first, opposite);
        assertEquals(-20, measurement.lastVoltageVolts(), 1e-12);
        assertEquals(0, measurement.meanVoltageVolts(), 1e-12);
        assertEquals(20, measurement.rmsVoltageVolts(), 1e-12);
        assertEquals(0, NativeApiReadings.difference(first, first).rmsVoltageVolts(), 1e-12);
    }

    @Test void differentialDcPolarityIsAminusBWithUnsignedRms() {
        double[] positive = {12, 12, 12}, negative = {3, 3, 3};
        var forward = NativeApiReadings.difference(positive, negative);
        var reverse = NativeApiReadings.difference(negative, positive);
        assertEquals(9, forward.lastVoltageVolts(), 1e-12);
        assertEquals(9, forward.meanVoltageVolts(), 1e-12);
        assertEquals(-9, reverse.meanVoltageVolts(), 1e-12);
        assertEquals(9, reverse.rmsVoltageVolts(), 1e-12);
    }

    @Test void incompleteNonfiniteOrExtremeWaveformsCannotBecomeValidNumbers() {
        assertThrows(IllegalArgumentException.class, () -> NativeApiReadings.summarize(new double[0]));
        assertThrows(IllegalArgumentException.class,
                () -> NativeApiReadings.difference(new double[]{1}, new double[]{1, 2}));
        assertThrows(IllegalArgumentException.class, () -> NativeApiReadings.summarize(new double[]{Double.NaN}));
        assertThrows(IllegalArgumentException.class, () -> NativeApiReadings.summarize(new double[]{Double.POSITIVE_INFINITY}));
        assertThrows(IllegalArgumentException.class, () -> NativeApiReadings.summarize(new double[]{2e15}));
        assertEquals(1e15, NativeApiReadings.summarize(new double[]{1e15, 1e15}).rmsVoltageVolts(), 1);
    }

    @Test void troughEditsKeepPgFirstHitsAndDoNotRepeatHeadSearches() {
        record Pin(Vec3 origin, double radius) implements ITerminalPlacement {
            @Override public Vec3 getOrigin() { return origin; }
            @Override public boolean check(Vec3 point) { return origin.distanceTo(point) < radius; }
        }
        class Row implements IElectric {
            int section, calls;
            final Pin hidden = new Pin(Vec3.ZERO, 0.01);
            final Pin first = new Pin(new Vec3(1, 0, 0), 0.25);
            final Pin overlapped = new Pin(new Vec3(1.1, 0, 0), 0.01);
            final Pin missed = new Pin(new Vec3(2, 0, 0), 0);
            boolean covered;
            @Override public int terminalCount() { return 3900; }
            @Override public ITerminalPlacement terminal(BlockState state, int index) {
                calls++;
                if (index / 650 != section) return null;
                return switch (index % 650) {
                    case 0 -> covered ? hidden : first;
                    case 1 -> overlapped;
                    case 649 -> missed;
                    default -> hidden;
                };
            }
        }
        var row = new Row();
        for (int section : new int[]{5, 4, 3, 2, 1, 0, -1, 5}) {
            row.section = section;
            row.covered = !row.covered;
            var expected = new IntOpenHashSet();
            for (int i = 0; i < row.terminalCount(); i++) {
                var pin = row.terminal(null, i);
                if (pin != null) expected.add(row.terminalIndexAt(null, pin.getOrigin()));
            }
            row.calls = 0;
            assertEquals(expected, NativeApiReadings.troughTerminalIds(row, null));
            assertTrue(row.calls <= 655, "unexpected number of head searches " + row.calls);
        }
    }

    @Test void panelExtensionSamplesSparseSlotsOnceAndFollowsTheCurrentHead() {
        record Pin(Vec3 origin) implements ITerminalPlacement {
            @Override public Vec3 getOrigin() { return origin; }
            @Override public boolean check(Vec3 point) { return point.equals(origin); }
        }
        class Extension implements IElectric {
            int calls;
            int headSlot = 648;
            @Override public int terminalCount() { return headSlot < 0 ? 0 : 1072; }
            @Override public ITerminalPlacement terminal(BlockState state, int index) {
                calls++;
                if (index == headSlot || index == 1071) return new Pin(Vec3.ZERO);
                return index == 520 ? new Pin(new Vec3(1, 0, 0)) : null;
            }
        }
        var extension = new Extension();
        for (int slot : new int[]{648, -1, 46, 648}) {
            extension.headSlot = slot;
            extension.calls = 0;
            var ids = NativeApiReadings.panelTerminalIds(extension, null, extension.terminalCount());
            assertEquals(extension.terminalCount(), extension.calls);
            if (slot < 0) assertTrue(ids.isEmpty());
            else assertEquals(new IntOpenHashSet(new int[]{520, slot}), ids);
        }
    }
}

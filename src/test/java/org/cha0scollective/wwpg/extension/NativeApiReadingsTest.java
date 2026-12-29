package org.cha0scollective.wwpg.extension;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;
import org.junit.jupiter.api.Test;
import net.minecraft.core.BlockPos;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;
import org.cha0scollective.wwpg.extension.NativeApiReadings.Frame;
import org.cha0scollective.wwpg.extension.NativeApiReadings.FrameTable;
import org.cha0scollective.wwpg.extension.NativeApiReadings.Key;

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

    private static Frame frame(int id) {
        return new Frame(new Key(BlockPos.ZERO, id), null, null, new Object(), 16);
    }

    private static Frame bind(FrameTable table, int position, Frame expected) {
        return table.bind(position, expected.key.pos(), expected.key.nativeId(),
                expected.node, expected.block, expected.anchor, expected.values.length);
    }

    @Test void matchingSlotStartsANewWaveformButReusesItsKeyAndStorage() {
        var previous = new FrameTable();
        var old = frame(2);
        previous.add(new BlockWireEndpoint(BlockPos.ZERO, 2), old);
        old.sample(0, 8.5, true);
        old.sample(1, 0, false);
        assertNotNull(old.status);
        var next = previous.bind(0, new BlockPos(0, 0, 0), 2, null, null, old.anchor, 16);
        assertSame(old, next);
        assertEquals(0, next.count);
        assertNull(next.status);
        next.sample(0, -7.25, true);
        assertEquals(-7.25, next.values[0]);
        assertEquals(1, next.count);
    }

    @Test void aSlotCannotMaskReplacementDifferentPositionOrChangedSubsteps() {
        var previous = new FrameTable();
        var old = frame(2);
        previous.add(new BlockWireEndpoint(BlockPos.ZERO, 2), old);
        old.sample(0, 4, true);
        var owner = new Object();
        var replaced = previous.bind(0, BlockPos.ZERO, 2, null, null, owner, 16);
        assertNotSame(old, replaced);
        assertSame(owner, replaced.anchor);
        var wider = previous.bind(0, BlockPos.ZERO, 2, null, null, old.anchor, 32);
        assertNotSame(old, wider);
        assertEquals(32, wider.values.length);
        var moved = previous.bind(0, new BlockPos(7, 0, 0), 2, null, null, old.anchor, 16);
        assertNotSame(old, moved);
        assertEquals(7, moved.key.pos().getX());
        assertEquals(1, old.count);
    }

    @Test void mutableSourceIsSnapshottedEvenWhenTheSlotLooksRight() {
        var previous = new FrameTable();
        var old = frame(2);
        previous.add(new BlockWireEndpoint(BlockPos.ZERO, 2), old);
        var pos = new BlockPos.MutableBlockPos(0, 0, 0);
        assertSame(old, previous.bind(0, pos, 2, null, null, old.anchor, 16));
        pos.set(1, 0, 0);
        var moved = previous.bind(0, pos, 2, null, null, old.anchor, 16);
        pos.set(2, 0, 0);
        assertEquals(0, old.key.pos().getX());
        assertEquals(1, moved.key.pos().getX());
    }

    @Test void terminalLookupSupportsReorderingAppearanceAndRemoval() {
        var table = new FrameTable();
        var a = frame(0);
        var b = frame(1);
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 0), a);
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 1), b);
        assertSame(a, bind(table, 0, a));
        assertSame(b, bind(table, 0, b));
        assertSame(a, bind(table, 1, a));
        assertEquals(new Key(BlockPos.ZERO, 2), bind(table, 2, frame(2)).key);
        assertNull(table.get(new Key(BlockPos.ZERO, 2)));
        table.clear();
        assertNotSame(a, bind(table, 0, a));
        assertTrue(table.values().isEmpty());
    }

    @Test void queryDuringCollectionAlsoFindsLaterTerminalsAndReplacements() {
        var table = new FrameTable();
        var a = frame(0);
        var b = frame(1);
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 0), a);
        assertNull(table.get(b.key));
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 1), b);
        assertSame(b, table.get(b.key));
        var replacement = frame(0);
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 0) {}, replacement);
        assertSame(replacement, bind(table, 0, replacement));
        assertEquals(2, table.values().size());
        assertFalse(table.values().contains(a));
    }

    @Test void mutablePositionMayAliasAnOrdinaryEndpointBeforeTheFirstLookup() {
        var table = new FrameTable();
        var first = frame(0);
        var replacement = frame(0);
        var pos = new BlockPos.MutableBlockPos(1, 0, 0);
        var endpoint = new BlockWireEndpoint(pos, 0);
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 0), first);
        pos.set(0, 0, 0);
        assertEquals(first.key.pos(), endpoint.getPos());
        table.add(endpoint, replacement);
        assertSame(replacement, bind(table, 0, replacement));
        assertEquals(1, table.values().size());
    }

    @Test void readingTheOldTableBeforeAReorderPreservesEachKey() {
        var previous = new FrameTable();
        var first = frame(0);
        var second = frame(1);
        previous.add(new BlockWireEndpoint(BlockPos.ZERO, 0), first);
        previous.add(new BlockWireEndpoint(BlockPos.ZERO, 1), second);
        assertSame(first, previous.get(first.key));
        assertSame(second, bind(previous, 0, second));
        assertSame(first, bind(previous, 1, first));
        assertEquals(new Key(BlockPos.ZERO, 2), bind(previous, 2, frame(2)).key);
        assertNull(previous.get(new Key(BlockPos.ZERO, 2)));
    }

    @Test void aCustomAliasAlwaysUsesTheFinalBindingEvenBeforeAMeterRead() {
        var table = new FrameTable();
        var a = frame(0);
        var b = frame(0);
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 0) {}, a);
        table.add(new BlockWireEndpoint(BlockPos.ZERO, 0), b);
        assertSame(b, bind(table, 0, b));
        assertEquals(1, table.values().size());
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

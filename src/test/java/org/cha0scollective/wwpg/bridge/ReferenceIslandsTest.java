package org.cha0scollective.wwpg.bridge;

import org.junit.jupiter.api.Test;
import org.patryk3211.powergrid.electricity.sim.*;
import org.patryk3211.powergrid.electricity.sim.node.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ReferenceIslandsTest {
    @Test void physicalEarthOnPrimaryDoesNotSuppressSecondaryZero() {
        var network = new ElectricalNetwork(false);
        var primary = new FloatingNode();
        var primaryReturn = new FloatingNode();
        var secondary = new FloatingNode();
        var secondaryReturn = new FloatingNode();
        for (var node : List.of(primary, primaryReturn, secondary, secondaryReturn))
            network.addNode(node);
        var stamp = new TransformerStamp(network, primary, primaryReturn, secondary, secondaryReturn, 4.6);
        network.addNode(new VoltageSourceCoupling(primary, primaryReturn, 0));
        var earth = new ElectricWire(1, primaryReturn, null);
        var reference = new CurrentSourceWire(secondary, null, 1000);
        network.addWire(earth);
        network.addWire(reference);
        var windings = Map.of(stamp.coupling(),
                List.of(List.<IElectricNode>of(primary, primaryReturn), List.<IElectricNode>of(secondary, secondaryReturn)));
        var regions = ReferenceIslands.partition(network, List.of(earth, reference), Set.of(reference), windings);
        assertSame(regions.get(primary), regions.get(primaryReturn));
        assertSame(regions.get(secondary), regions.get(secondaryReturn));
        assertNotSame(regions.get(primary), regions.get(secondary));
        assertTrue(regions.get(primary).grounded);
        assertFalse(regions.get(secondary).grounded);

        var bond = new ElectricWire(1, primaryReturn, secondaryReturn);
        network.addWire(bond);
        regions = ReferenceIslands.partition(network, List.of(earth, reference, bond), Set.of(reference), windings);
        assertSame(regions.get(primary), regions.get(secondary));
        assertTrue(regions.get(secondary).grounded);
    }

    @Test void earthFollowsMergedRegionsAndIsRecomputedAfterSeparation() {
        var network = new ElectricalNetwork(false);
        var a = new FloatingNode();
        var b = new FloatingNode();
        var c = new FloatingNode();
        for (var node : List.of(a, b, c)) network.addNode(node);
        var earth = new ElectricWire(1, c, null);
        var bc = new ElectricWire(1, b, c);
        var ab = new ElectricWire(1, a, b);
        for (var wire : List.of(earth, bc, ab)) network.addWire(wire);

        // The grounded region becomes a child twice before the final lookup.
        var joined = ReferenceIslands.partition(network, List.of(earth, bc, ab), Set.of(), Map.of());
        assertSame(joined.get(a), joined.get(c));
        assertTrue(joined.get(a).grounded);

        network.removeWire(bc);
        var split = ReferenceIslands.partition(network, List.of(earth, ab), Set.of(), Map.of());
        assertSame(split.get(a), split.get(b));
        assertNotSame(split.get(a), split.get(c));
        assertFalse(split.get(a).grounded);
        assertTrue(split.get(c).grounded);
    }

    @Test void sharedTerminalAndNativeVoltageSourceJoinReferences() {
        var network = new ElectricalNetwork(false);
        var primary = new FloatingNode();
        var common = new FloatingNode();
        var secondary = new FloatingNode();
        var extra = new FloatingNode();
        for (var node : List.of(primary, common, secondary, extra)) network.addNode(node);
        var stamp = new TransformerStamp(network, primary, common, secondary, common, .5);
        network.addNode(new VoltageSourceCoupling(secondary, extra, 0));
        var windings = Map.of(stamp.coupling(),
                List.of(List.<IElectricNode>of(primary, common), List.<IElectricNode>of(secondary, common)));
        var regions = ReferenceIslands.partition(network, List.of(), Set.of(), windings);
        assertSame(regions.get(primary), regions.get(secondary));
        assertSame(regions.get(primary), regions.get(extra));
        assertFalse(regions.get(primary).grounded);

        network.addNode(new VoltageSourceCoupling(extra, null, 0));
        regions = ReferenceIslands.partition(network, List.of(), Set.of(), windings);
        assertTrue(regions.get(primary).grounded);
    }

    @Test void duplicateOrMissingRowDoesNotGroundAnUnrelatedRegion() {
        var network = new ElectricalNetwork(false);
        var first = new FloatingNode();
        var second = new FloatingNode();
        var third = new FloatingNode();
        for (var node : List.of(first, second, third)) network.addNode(node);
        var earth = new ElectricWire(1, first, null);
        var bond = new ElectricWire(1, second, third);
        for (int row : new int[] {first.getIndex(), -1, Integer.MAX_VALUE}) {
            second.assignIndex(row);
            var groups = ReferenceIslands.partition(network, List.of(earth, bond), Set.of(), Map.of());
            assertTrue(groups.get(first).grounded);
            assertFalse(groups.get(second).grounded);
            assertSame(groups.get(second), groups.get(third));
        }
    }

    @Test void subclassDefinesItsOwnCouplingsWithoutRequiringAnIndex() {
        var network = new ElectricalNetwork(false);
        var a = new FloatingNode();
        var b = new FloatingNode();
        var extra = new FloatingNode() {
            boolean ready;
            @Override public int getIndex() {
                if (ready) throw new AssertionError("custom node should use identity lookup");
                return super.getIndex();
            }
        };
        network.addNode(a);
        network.addNode(b);
        network.addNode(extra);
        var wire = new ElectricWire(1, a, b) {
            int calls;
            @Override public Collection<IElectricNode> coupledNodes() {
                calls++;
                return List.of(a, b, extra);
            }
        };
        extra.ready = true;
        var groups = ReferenceIslands.partition(network, List.of(wire), Set.of(), Map.of());
        assertEquals(1, wire.calls);
        assertSame(groups.get(a), groups.get(extra));
    }
}

package org.cha0scollective.wwpg.bridge;

import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.CurrentSourceWire;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.ICouplingNode;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.TransformerCoupling;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.special.CRSeriesWire;

import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds the regions that need their own voltage reference within a transformer network. */
final class ReferenceIslands {
    // One partition per preparation. No node identities or earth state survive a rebuild.
    static final class Region {
        private final IElectricNode member;
        private Region parent = this;
        boolean grounded;

        private Region(IElectricNode member) { this.member = member; }

        private Region root() {
            Region region = this;
            while (region.parent != region) {
                region.parent = region.parent.parent;
                region = region.parent;
            }
            return region;
        }
    }

    private final IdentityHashMap<IElectricNode, Region> regions;
    private final Region[] byRow;

    private ReferenceIslands(int size) {
        regions = new IdentityHashMap<>(size);
        byRow = new Region[size];
    }

    private Region region(IElectricNode node) {
        // PG 0.6.2 stores the index on the node. A row is only a lookup hint.
        // Identity stays authoritative even if a callback detaches or reorders nodes.
        if (node != null && (node.getClass() == FloatingNode.class || node.getClass() == OwnedFloatingNode.class)) {
            int row = node.getIndex();
            if (row >= 0 && row < byRow.length) {
                var saved = byRow[row];
                if (saved != null && saved.member == node) return saved;
                return byRow[row] = regions.computeIfAbsent(node, Region::new);
            }
        }
        return regions.computeIfAbsent(node, Region::new);
    }

    static Map<IElectricNode, Region> partition(ElectricalNetwork network,
            Collection<AbstractElectricWire> wires, Set<AbstractElectricWire> numericalReferences,
            Map<TransformerCoupling, List<List<IElectricNode>>> windings) {
        var groups = new ReferenceIslands(network.getNodes().size());
        for (var node : network.getNodes())
            if (node instanceof IElectricNode electric) groups.region(electric);
        for (var node : network.getLeafs()) groups.region(node);

        for (var wire : wires) {
            if (numericalReferences.contains(wire)) continue;
            groups.connectWire(network, wire);
            // PG omits earth from coupledNodes() for ordinary wires.
            var first = wire.getNode1();
            var second = wire.getNode2();
            if (wire.conductance() > 0 && (first == null || second == null)) {
                var connected = first == null ? second : first;
                if (connected != null && connected.getNetwork() == network) {
                    groups.region(connected).root().grounded = true;
                }
            }
        }
        for (var node : network.getNodes()) {
            if (!(node instanceof ICouplingNode coupling)) continue;
            var separate = windings.get(coupling);
            if (separate != null) {
                for (var winding : separate) groups.connect(network, winding, false);
            } else if (coupling instanceof VoltageSourceCoupling source) {
                groups.connect(network, Arrays.asList(source.getPositive(), source.getNegative()), true);
            } else {
                groups.connect(network, coupling.coupledNodes(), true);
            }
        }

        groups.regions.replaceAll((node, region) -> region.root());
        return groups.regions;
    }

    private void connectWire(ElectricalNetwork network, AbstractElectricWire wire) {
        // These exact PG and WWPG classes inherit AbstractElectricWire.coupledNodes().
        // For two live ends it builds List.of(node1, node2), independent of conductance.
        var type = wire.getClass();
        if (type == ElectricWire.class || type == PropertyCurrentSourceWire.class
                || type == CurrentSourceWire.class || type == SwitchedWire.class || type == CRSeriesWire.class) {
            var first = wire.getNode1();
            var second = wire.getNode2();
            if (first != null && second != null) {
                var group = join(network, null, first);
                join(network, group, second);
                return;
            }
        }
        // Keep PG's handling of null ends, including invalid input, and custom coupling callbacks.
        connect(network, wire.coupledNodes(), false);
    }

    private Region join(ElectricalNetwork network, Region first, IElectricNode node) {
        if (node.getNetwork() != network) return first;
        var next = region(node).root();
        if (first == null) return next;
        if (next != first) {
            next.parent = first;
            first.grounded |= next.grounded;
        }
        return first;
    }

    private void connect(ElectricalNetwork network, Collection<IElectricNode> nodes, boolean earth) {
        Region first = null;
        boolean hasEarth = false;
        for (var node : nodes) {
            if (node == null) hasEarth = true;
            else first = join(network, first, node);
        }
        if (earth && hasEarth && first != null) first.grounded = true;
    }
}

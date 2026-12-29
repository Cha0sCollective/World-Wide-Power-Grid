package org.cha0scollective.wwpg.bridge;

import com.george_vi.electroenergetics.simulation.electrical_properties.ElectricalProperties;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;

/** A persistent PG stamp. Parameter changes do not replace its nodes or wires. */
public final class LinearBranch {
    private final PropertyCurrentSourceWire norton;
    private final VoltageSourceCoupling voltage;
    private ElectricalProperties properties;

    public LinearBranch(ElectricalNetwork network, IElectricNode first, IElectricNode second,
                        ElectricalProperties properties, boolean voltageSource) {
        validate(properties);
        norton = new PropertyCurrentSourceWire(first, second, properties.conductance());
        network.addWire(norton);
        voltage = voltageSource ? new VoltageSourceCoupling(first, second, 0f) : null;
        if (voltage != null) network.addNode(voltage);
        update(properties);
    }

    public void update(ElectricalProperties properties) {
        validate(properties);
        this.properties = properties;
        double conductance = properties.conductance();
        if (Double.compare(norton.conductance(), conductance) != 0) norton.setConductance(conductance);
        // CEE injects into the second node; PG injects into the first.
        norton.setCurrent(-properties.currentSource());
        if (voltage != null) voltage.setVoltage(-properties.voltageSource());
    }

    public boolean hasVoltageSource() { return voltage != null; }
    void reconnect(org.patryk3211.powergrid.electricity.sim.NetworkGraph graph, IElectricNode first, IElectricNode second) {
        if (voltage != null) throw new IllegalStateException("Cannot move an ideal source");
        norton.reconnect(graph, first, second);
    }
    public ElectricalNetwork network() { return norton.getNode1().getNetwork(); }
    public boolean attached() {
        var owner = norton.getNetwork();
        return owner != null && norton.getNode1().getNetwork() == owner && norton.getNode2().getNetwork() == owner
                && (voltage == null || voltage.getNetwork() == owner);
    }
    public double current() {
        return norton.current() + properties.currentSource() + (voltage == null ? 0 : voltage.getCurrent());
    }
    public double current(double firstVoltage, double secondVoltage) {
        return (firstVoltage - secondVoltage) * norton.conductance() + properties.currentSource()
                + (voltage == null ? 0 : voltage.getCurrent());
    }
    public void remove() {
        norton.remove();
        if (voltage != null) voltage.remove();
    }
    public void remove(org.patryk3211.powergrid.electricity.sim.NetworkGraph graph) {
        OwnedWireRemoval.remove(norton,graph);
        if (voltage != null) {
            var recorded=voltage.getNetwork();
            var owner=norton.getNode1().getNetwork();
            if(recorded!=null){recorded.setDirty();recorded.removeNode(voltage);}
            if(owner!=null&&owner!=recorded){owner.setDirty();owner.removeNode(voltage);}
            graph.decouple(voltage);
        }
    }

    public static void validate(ElectricalProperties properties) {
        if (!Double.isFinite(properties.conductance()) || properties.conductance() < 0
                || !Double.isFinite(properties.currentSource()) || !Double.isFinite(properties.voltageSource()))
            throw new IllegalArgumentException("Invalid electrical parameters: " + properties);
    }
}

package np;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.cha0scollective.wwpg.mixin.LateBjtAccess;
import org.cha0scollective.wwpg.mixin.LateCapacitorAccess;
import org.cha0scollective.wwpg.mixin.LateNetworkAccess;
import org.cha0scollective.wwpg.bridge.RestorationCoordinator;
import org.cha0scollective.wwpg.mixin.BjtCrossWireAccessor;
import org.cha0scollective.wwpg.mixin.BjtWireAccessor;
import org.cha0scollective.wwpg.mixin.ElectricalNetworkAccessor;
import org.cha0scollective.wwpg.mixin.PgCompoundWireAccessor;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.GraphedElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.node.INode;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.VoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.solver.IAdmittanceAdder;
import org.patryk3211.powergrid.electricity.sim.solver.JavaMNA;
import org.patryk3211.powergrid.electricity.sim.solver.NativeMNA;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.patryk3211.powergrid.electricity.sim.special.CapacitorWire;
import org.patryk3211.powergrid.electricity.sim.special.CompoundWire;

/**
 * One synchronous proposal only. Call after PG has assembled this substep's RHS,
 * before the first inner hook of the selected iteration. Discard on return from
 * that callback. The caller owns the starting vector, budget and acceptance.
 */
record LateInputs(double[][] linear, double[] rhs, List<LateDirection.Device> parts,
                  List<BJTWire> transistors) {
    static LateInputs read(ElectricalNetwork network) {
        if (network == null || network.getClass() != ElectricalNetwork.class
                && network.getClass() != GraphedElectricalNetwork.class) return null;
        if (!(network instanceof PointScope.PassiveStamps stamps) || !stamps.np$canReassemble()
                || !(network instanceof LateNetworkAccess hooks)
                || !(network instanceof ElectricalNetworkAccessor pg)
                || !PointScope.scheduled(network) || network.isDirty() || RestorationCoordinator.paused(network))
            return null;
        int size = network.size(), steps = network.getMultiTick(), stamp = network.getStamp();
        if (size <= 0 || size > LateDirection.MAX_ROWS || network.innerHooks.isEmpty()
                || network.innerHooks.size() > LateDirection.MAX_DEVICES
                || !hooks.np$leaves().isEmpty() || !hooks.np$leafHooks().isEmpty()
                || steps != 16 && steps != 32 || network.getDeltaTime() != (double) (.05f / steps))
            return null;

        var solver = pg.wwpg$solver();
        if (solver == null || !(solver.getClass() == NativeMNA.class && ((NativeMNA) solver).network == network
                || solver.getClass() == JavaMNA.class && ((JavaMNA) solver).network == network)) return null;

        var input = new Assembly(network, size).collect(pg, hooks);
        if (network.getStamp() != stamp || network.getMultiTick() != steps || pg.wwpg$solver() != solver
                || network.size() != size || network.isDirty() || RestorationCoordinator.paused(network)
                || !PointScope.scheduled(network)) return null;
        return input;
    }

    void seed(double[] x) {
        for (int i = 0; i < parts.size(); ++i) {
            var p = parts.get(i);
            var q = (LateBjtAccess) transistors.get(i);
            q.np$seedEmitter(x[p.b()] - x[p.e()]);
            q.np$seedCollector(x[p.b()] - x[p.c()]);
        }
    }

    private static final class Assembly {
        final ElectricalNetwork network;
        final List<INode> nodes;
        final int ground;
        final int[] parent;
        final double[][] linear;
        final double[] rhs;
        final List<LateDirection.Device> devices = new ArrayList<>();
        final List<BJTWire> models = new ArrayList<>();

        Assembly(ElectricalNetwork network, int size) {
            this.network = network;
            nodes = network.getNodes();
            ground = size;
            parent = new int[size + 1];
            for (int i = 0; i <= size; ++i) parent[i] = i;
            linear = new double[size][size];
            rhs = new double[size];
        }

        private static boolean floating(INode node) {
            return node != null && (node.getClass() == FloatingNode.class || node.getClass() == OwnedFloatingNode.class);
        }

        private boolean assigned(INode node) {
            if (node.getNetwork() != network) return false;
            int row = node.getIndex();
            return row >= 0 && row < ground && nodes.get(row) == node;
        }

        private int terminal(IElectricNode node) {
            if (node == null) return ground;
            return floating(node) && assigned(node) ? node.getIndex() : -1;
        }

        // Connectivity only. Singular or inconsistent grounded constraints remain
        // the private solver's responsibility, followed by PG's full acceptance.
        private int root(int row) {
            while (parent[row] != row) row = parent[row];
            return row;
        }

        private void join(int first, int second) {
            parent[root(first)] = root(second);
        }

        LateInputs collect(ElectricalNetworkAccessor pg, LateNetworkAccess hooks) {
            if (nodes.size() != ground) return null;
            int sources = 0, firstFloating = -1;
            IElectricNode sourceReturn = null;
            for (int i = 0; i < ground; ++i) {
                var node = nodes.get(i);
                if (node == null) return null;
                if (node.getClass() == VoltageSourceCoupling.class) {
                    ++sources;
                    if (sourceReturn == null) sourceReturn = ((VoltageSourceCoupling) node).getNegative();
                } else {
                    if (!floating(node)) return null;
                    if (firstFloating < 0) firstFloating = i;
                }
                if (node.getNetwork() != network || node.getIndex() != i) return null;
            }
            var wires = pg.wwpg$wires();
            if (sources != hooks.np$couplings().size() || wires.size() != hooks.np$multiHooks().size()) return null;
            Set<AbstractElectricWire> nonlinear = Collections.newSetFromMap(new IdentityHashMap<>());
            for (var hook : network.innerHooks) {
                if (hook == null || hook.getClass() != BJTWire.class || !transistor((BJTWire) hook, nonlinear))
                    return null;
            }

            // Use the actual PG iteration order for both matrix passes. Its exact
            // resistor/capacitor stamp and source couple methods only call this adder.
            IAdmittanceAdder add = (row, column, value) -> linear[row][column] += value;
            int grounded = 0, capacitors = 0;
            for (var wire : wires) {
                if (wire == null || !hooks.np$multiHooks().contains(wire)) return null;
                if (nonlinear.remove(wire)) continue;
                boolean cap = wire.getClass() == CapacitorWire.class;
                boolean rod = wire.getClass() == SwitchedWire.class;
                if ((!cap && !rod && wire.getClass() != ElectricWire.class) || wire.getNetwork() != network)
                    return null;
                int first = terminal(wire.getNode1()), second = terminal(wire.getNode2());
                if (first < 0 || second < 0 || first == second) return null;
                // A switched ground still has PG's finite off conductance. Its
                // membership suppresses the automatic reference in either state.
                if (first == ground || second == ground) ++grounded;
                else if (rod) return null;
                if (cap) {
                    if (!(wire instanceof LateCapacitorAccess history) || !hooks.np$outerHooks().contains(wire)
                            || !Double.isFinite(history.np$capacitance()) || history.np$capacitance() <= 0)
                        return null;
                    ++capacitors;
                } else {
                    double r = ((ElectricWire) wire).getResistance();
                    if (!Double.isFinite(r) || r <= 0) return null;
                }
                double g = wire.conductance();
                if (!Double.isFinite(g) || g <= 0) return null;
                wire.stamp(add, g);
                join(first, second);
            }
            if (!nonlinear.isEmpty() || pg.wwpg$groundCount() != grounded
                    || hooks.np$outerHooks().size() != capacitors || pg.wwpg$sourceCount() != sources + capacitors
                    || hooks.np$residuals().size() != sources + capacitors) return null;

            for (var coupling : hooks.np$couplings()) {
                if (coupling == null || coupling.getClass() != VoltageSourceCoupling.class) return null;
                var source = (VoltageSourceCoupling) coupling;
                if (!assigned(source) || !Float.isFinite(source.getResistance()) || source.getResistance() < 0)
                    return null;
                int first = terminal(source.getPositive()), second = terminal(source.getNegative());
                if (first < 0 || first == ground || second < 0 || first == second) return null;
                source.couple(add);
                join(source.getIndex(), first);
                join(first, second);
            }

            // PG stamps this after the couplings. A source to null is not a
            // ground wire. Use node order, including when the rail was added first.
            // Current sources and transmission ports were excluded by the node checks.
            if (hooks.np$automaticReference() && grounded == 0) {
                int row = sourceReturn == null ? firstFloating : terminal(sourceReturn);
                if (row < 0) return null;
                add.add(row, row, 1000.0);
                join(row, ground);
            }

            for (var residual : hooks.np$residuals()) {
                if (residual == null) return null;
                if (residual.getClass() == VoltageSourceCoupling.class && hooks.np$couplings().contains(residual)) {
                    var source = (VoltageSourceCoupling) residual;
                    rhs[source.getIndex()] += source.getVoltage();
                } else if (residual.getClass() == CapacitorWire.class && wires.contains(residual)) {
                    var cap = (CapacitorWire) residual;
                    var history = (LateCapacitorAccess) cap;
                    // addStaticResidual mutates Ieq. Observe the already stamped
                    // value, in order, and decline stale or invalid history.
                    double eq = history.np$equivalentCurrent();
                    if (!Double.isFinite(eq) || eq != -cap.conductance() * history.np$voltage()
                            - history.np$previousCurrent()) return null;
                    if (cap.getNode1() != null) rhs[cap.getNode1().getIndex()] -= eq;
                    if (cap.getNode2() != null) rhs[cap.getNode2().getIndex()] += eq;
                } else return null;
            }
            for (int i = 0; i < ground; ++i) {
                if (root(i) != root(ground) || !Double.isFinite(rhs[i])) return null;
                for (double g : linear[i]) if (!Double.isFinite(g)) return null;
            }
            return new LateInputs(linear, rhs, List.copyOf(devices), List.copyOf(models));
        }

        private boolean transistor(BJTWire q, Set<AbstractElectricWire> nonlinear) {
            if (!(q instanceof LateBjtAccess model) || !(q instanceof BjtWireAccessor pins)
                    || !(q instanceof PgCompoundWireAccessor group) || !(q instanceof NominalBjt)
                    || q.getNetwork() != network || !nonlinear.add(q) || !Double.isFinite(q.conductance()))
                return false;
            var c = pins.wwpg$collector();
            var b = q.getNode1();
            var e = q.getNode2();
            var device = new LateDirection.Device(terminal(c), terminal(b), terminal(e),
                    model.np$saturation(), model.np$emitterResistance(), model.np$forwardGain(),
                    model.np$reverseGain(), model.np$sign());
            if (!device.valid(ground) || model.np$collectorResistance() != device.resistance()
                    || model.np$criticalVoltage() != device.criticalVoltage()
                    || model.np$omegaE() != Math.log(device.saturation() * device.resistance() / .025)
                    || model.np$omegaC() != model.np$omegaE()) return false;
            var children = group.wwpg$internalWires();
            if (children == null || children.size() != 4 || children.get(0) != model.np$collectorBaseWire()
                    || children.get(3) != model.np$leakageWire()
                    || !child(children.get(0), c, b, null, nonlinear)
                    || !child(children.get(1), c, e, b, nonlinear)
                    || !child(children.get(2), e, c, b, nonlinear)
                    || !child(children.get(3), c, e, null, nonlinear)) return false;
            join(device.c(), device.b());
            join(device.c(), device.e());
            devices.add(device);
            models.add(q);
            return true;
        }

        private boolean child(AbstractElectricWire wire, IElectricNode first, IElectricNode second,
                              IElectricNode base, Set<AbstractElectricWire> nonlinear) {
            if (wire == null) return false;
            if (base == null) {
                if (wire.getClass() != CompoundWire.ConductanceWire.class) return false;
            } else {
                // CrossWire is a private nested class in the pinned PG jar.
                if (!(wire instanceof BjtCrossWireAccessor cross)
                        || !wire.getClass().getName().equals(BJTWire.class.getName() + "$CrossWire")
                        || cross.wwpg$base() != base) return false;
            }
            return wire.getNetwork() == network && wire.getNode1() == first && wire.getNode2() == second
                    && Double.isFinite(wire.conductance()) && nonlinear.add(wire);
        }
    }
}

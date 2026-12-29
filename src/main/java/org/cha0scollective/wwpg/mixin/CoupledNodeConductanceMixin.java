package org.cha0scollective.wwpg.mixin;

import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.special.BJTWire;
import org.patryk3211.powergrid.electricity.sim.special.CompoundWire;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Match PG's full matrix rebuild when nonlinear stamps have more than two terminals. */
@Mixin(value = ElectricalNetwork.class, remap = false)
public abstract class CoupledNodeConductanceMixin {
    @Unique private static final Class<?> WWPG_BJT_CROSS = wwpg$crossWireType();

    @Unique private static Class<?> wwpg$crossWireType() {
        try {
            return Class.forName(BJTWire.class.getName() + "$CrossWire", false, BJTWire.class.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    @Inject(method = "updateConductance", at = @At("HEAD"), cancellable = true)
    private void wwpg$validateAllCoupledNodes(AbstractElectricWire wire, double change, CallbackInfo ci) {
        var network = (ElectricalNetwork) (Object) this;
        if (network.isDirty()) return;
        var type = wire.getClass();
        // These PG implementations construct a fresh terminal list on every call.
        // Snapshot the same current fields and retain their original visit order.
        // Exact classes only: subclasses may expose other coupled terminals.
        if (type == BJTWire.class || type == WWPG_BJT_CROSS) {
            var first = type == BJTWire.class
                    ? ((BjtWireAccessor) wire).wwpg$collector()
                    : ((BjtCrossWireAccessor) wire).wwpg$base();
            var a = wire.getNode1(); var b = wire.getNode2();
            if (first != null && a != null && b != null) {
                if (!wwpg$validNode(network, first) || !wwpg$validNode(network, a) || !wwpg$validNode(network, b)) ci.cancel();
                return;
            }
        } else if (type == CompoundWire.ConductanceWire.class) {
            var a = wire.getNode1(); var b = wire.getNode2();
            if (a != null || b != null) {
                if ((a != null && !wwpg$validNode(network, a)) || (b != null && !wwpg$validNode(network, b))) ci.cancel();
                return;
            }
        }
        // Preserve custom terminal collections and PG's null-input exceptions.
        for (var node : wire.coupledNodes()) {
            if (!wwpg$validNode(network, node)) { ci.cancel(); return; }
        }
    }

    @Unique private static boolean wwpg$validNode(ElectricalNetwork network, IElectricNode node) {
        // Leaf stamps are absent from PG's rebuilt matrix, including third terminals.
        if (network.isLeaf(node)) return false;
        if (node == null) return true;
        int index = node.getIndex();
        if (index < 0 || index >= network.size() || network.getNodes().get(index) != node) {
            network.setDirty();
            return false;
        }
        return true;
    }
}

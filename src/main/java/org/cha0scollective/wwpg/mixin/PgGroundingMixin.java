package org.cha0scollective.wwpg.mixin;

import org.objectweb.asm.Opcodes;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.node.INode;
import org.patryk3211.powergrid.electricity.sim.solver.IMNA;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** PG 0.6.2 represents a real connection to ground with one null endpoint. */
@Mixin(value = ElectricalNetwork.class, remap = false)
abstract class PgGroundingMixin {
    @Shadow protected abstract boolean hasNode(INode node);
    @Shadow public abstract void setDirty();
    @Shadow @Final private boolean addGMin;
    @Shadow private int groundReferenceCount;
    @Shadow private IMNA mna;
    @Shadow private double conductanceDelta;
    @Shadow private int conductanceUpdates;
    @Shadow public boolean countUpdates;

    // Keep PG's dirty, threshold and leaf checks and WWPG's coupled-node checks.
    // PG's next two tests assume both endpoints have indices, excluding ground.
    @Inject(method = "updateConductance", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lorg/patryk3211/powergrid/electricity/sim/ElectricalNetwork;hasNode(Lorg/patryk3211/powergrid/electricity/sim/node/INode;)Z"),
            cancellable = true)
    private void wwpg$updateGround(AbstractElectricWire wire, double change, CallbackInfo ci) {
        var a = wire.getNode1();
        var b = wire.getNode2();
        if (a != null && b != null) return;
        ci.cancel();
        // PG can detach its solver before the last switch or removal callback.
        if (mna == null || !hasNode(a != null ? a : b)) return;

        // Preserve the same rebuild thresholds as PG's two-terminal path.
        conductanceDelta += Math.abs(change);
        if (countUpdates) ++conductanceUpdates;
        wire.stamp(mna::jacobianAdd, change);
    }

    // Only a transition to or from zero explicit grounds changes the automatic
    // reference. Observe the successful membership change before PG stamps the wire.
    @Inject(method = "addWire", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lorg/patryk3211/powergrid/electricity/sim/ElectricalNetwork;groundReferenceCount:I",
            shift = At.Shift.AFTER))
    private void wwpg$firstExplicitGround(AbstractElectricWire wire, CallbackInfo ci) {
        if (addGMin && groundReferenceCount == 1) setDirty();
    }

    @Inject(method = "removeWire", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lorg/patryk3211/powergrid/electricity/sim/ElectricalNetwork;groundReferenceCount:I",
            shift = At.Shift.AFTER))
    private void wwpg$lastExplicitGround(AbstractElectricWire wire, CallbackInfo ci) {
        if (addGMin && groundReferenceCount == 0) setDirty();
    }
}

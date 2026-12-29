package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import np.PointScope;
import org.objectweb.asm.Opcodes;
import org.patryk3211.powergrid.electricity.sim.AbstractElectricWire;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = AbstractElectricWire.class, remap = false)
abstract class PgWirePowerMixin {
    @Shadow protected ElectricalNetwork network;

    // Guard just the write. Subclasses still sample, visit child wires and advance their cursors.
    @WrapWithCondition(method = "postMicroTick", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lorg/patryk3211/powergrid/electricity/sim/AbstractElectricWire;aggregatePower:D"))
    private boolean wwpg$acceptPower(AbstractElectricWire wire, double value) {
        return !PointScope.discardPower(network);
    }
}
